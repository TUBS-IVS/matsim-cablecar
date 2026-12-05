/* *********************************************************************** *
 * project: org.matsim.*
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 * copyright       : (C) 2026 by the members listed in the COPYING,        *
 *                   LICENSE and WARRANTY file.                            *
 * email           : info at matsim dot org                                *
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation; either version 2 of the License, or     *
 *   (at your option) any later version.                                   *
 *   See also COPYING, LICENSE and WARRANTY file                           *
 *                                                                         *
 * *********************************************************************** */

package org.matsim.contrib.cablecar.qsim;

import static org.matsim.contrib.cablecar.specification.CablecarSpecification.END_TOLERANCE;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.config.StochasticSharing;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.service.PassengerServiceTimeModel;
import org.matsim.contrib.cablecar.service.ServiceKey;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.vehicles.Vehicle;

/**
 * Stop service of one cabin visit (§5.2–§5.5). The cabin has one service channel. The handler is called at whole
 * seconds; services run on a continuous virtual clock ({@code channelFreeAt}) and are completed through the port
 * at the first call at or after their virtual end. While its boarding window is open, the cabin is registered at
 * the station, and the station assigns each queue head to the boarding cabin where it can start first (§5.5). An
 * optional sharing rule limits how far the cabin fills while the queue is short (§5.7), and an optional waiting area
 * limit lets a head who walks in from the outside queue start no earlier than its walk-in ends (§10.1).
 *
 * <p>The queue head is the first member of the station's queue who is not in service. The station builds that queue
 * from the facility's full waiting list, so a cabin in its closing call cannot miss a waiting person whom the engine's
 * candidate list, cut to the free seats at the start of the call, leaves out. At a sample size below 1 the queue holds
 * the agents' companions (§11.2). They board, take seats, ride and alight like persons, with their own keyed draws;
 * the engine's candidate list is only observed for first-seen times.
 */
public final class CablecarStopService implements BoardingCabin {

	private record InService(PassengerRef passenger, ServiceProcess process, double start, double end) {
	}

	/**
	 * A head that waits for a later cabin, because it does not fit or the sharing rule holds it; {@code walkingIn} if its
	 * walk-in alone keeps it out of this cabin (§10.1), which makes the close reason {@code WALK_IN} in either case.
	 */
	private record Deferred(PassengerRef head, double duration, boolean walkingIn) {
	}

	private final Id<Vehicle> vehicleId;
	private final String stationId;
	private final int capacity;
	private final VisitWindows windows;
	private final PassengerServiceTimeModel alightingModel;
	private final PassengerServiceTimeModel boardingModel;
	private final SharingRule sharingRule;
	private final StochasticSharing stochasticSharing;
	private final double visitLogOdds;
	private final CablecarStationState station;
	private final ServiceTimeRegistry registry;
	private final StopServicePort port;

	private final Deque<PassengerRef> alightQueue = new ArrayDeque<>();
	private boolean started;
	private boolean closed;
	private double channelFreeAt;
	private InService inService;
	private int boarded;
	private int alighted;
	/** Boardings this cabin started in this visit, for the queue pressure of the sharing rule (§5.7). */
	private int boardedThisVisit;
	/**
	 * The last head that declined this cabin under the sharing rule (§5.7), kept across calls until this cabin starts
	 * a boarding or a head is deferred instead; null otherwise.
	 */
	private Deferred held;

	public CablecarStopService(Id<Vehicle> vehicleId, String stationId, int capacity, VisitWindows windows,
			PassengerServiceTimeModel alightingModel, PassengerServiceTimeModel boardingModel, SharingRule sharingRule,
			CablecarStationState station, ServiceTimeRegistry registry, StopServicePort port) {
		this(vehicleId, stationId, capacity, windows, alightingModel, boardingModel, sharingRule, station, registry,
				port, null, 0);
	}

	CablecarStopService(Id<Vehicle> vehicleId, String stationId, int capacity, VisitWindows windows,
			PassengerServiceTimeModel alightingModel, PassengerServiceTimeModel boardingModel, SharingRule sharingRule,
			CablecarStationState station, ServiceTimeRegistry registry, StopServicePort port,
			StochasticSharing stochasticSharing, long seed) {
		this.vehicleId = vehicleId;
		this.stationId = stationId;
		this.capacity = capacity;
		this.windows = windows;
		this.alightingModel = alightingModel;
		this.boardingModel = boardingModel;
		this.sharingRule = sharingRule;
		this.stochasticSharing = windows.boards() && sharingRule == null ? stochasticSharing : null;
		if (this.stochasticSharing == null) {
			this.visitLogOdds = 0;
		} else {
			double u = KeyedRandomDurationSource.uniform(seed,
					"sharing|" + vehicleId + "|" + stationId + "|" + windows.arrival());
			this.visitLogOdds = Math.log(u) - Math.log1p(-u);
		}
		this.station = station;
		this.registry = registry;
		this.port = port;
		this.channelFreeAt = windows.arrival();
	}

	/** One call of the SBB driver. Returns 1.0 while the visit is open and 0.0 when the cabin may depart. */
	public double handle(double now, List<PassengerRef> leaving, List<PassengerRef> candidates) {
		if (closed) {
			throw new IllegalStateException("visit of " + vehicleId + " at " + stationId + " is already closed");
		}
		if (!started && now != windows.arrival()) {
			throw new IllegalStateException("first call for " + vehicleId + " at " + stationId + " at " + now
					+ " instead of the arrival " + windows.arrival());
		}
		station.observe(candidates, now);
		for (CablecarStationState.CompanionGroup g : station.observeWaitingList(port.waitingList(), now)) {
			port.companionsJoined(g.agent(), g.count(), g.position());
		}
		if (!started) {
			alightQueue.addAll(leaving);
			alightQueue.addAll(port.companionsLeaving());
			started = true;
			if (windows.boards()) {
				station.register(this);
			}
		}

		Deferred deferred = null;
		while (true) {
			if (inService != null && inService.end() <= now + END_TOLERANCE) {
				complete(now);
			}
			if (inService != null) {
				break;
			}
			if (!alightQueue.isEmpty()) {
				startAlighting(alightQueue.removeFirst());
				continue;
			}
			if (!windows.boards()) {
				break;
			}
			PassengerRef head = station.queueHead();
			if (head == null || !hasFreeSeat()) {
				break;
			}
			double d = registry.durationFor(key(head, ServiceProcess.BOARDING), boardingModel);
			double earliest = earliestStart(head);
			if (earliest == Double.POSITIVE_INFINITY) {
				// the head declines this cabin for now under the sharing rule (§5.7)
				held = new Deferred(head, d, stillWalkingIn(head, d));
				deferred = null;
			} else if (earliest + d > windows.boardingClose() + END_TOLERANCE) {
				// full fit (§5.3): the head does not fit this cabin
				deferred = new Deferred(head, d, stillWalkingIn(head, d));
				held = null;
			}
			Optional<BoardingCabin> chosen = station.chooseCabin(head, d);
			if (chosen.isEmpty() || chosen.get() != this) {
				// nobody behind the head starts; the head waits for the cabin chosen for it (§5.5)
				break;
			}
			double s = earliestStart(head);
			deferred = null;
			held = null;
			double inside = station.insideFrom(head);
			double seen = station.firstSeen(head);
			if (inside > seen) {
				port.walkedIn(head, seen, inside);
			}
			start(head, ServiceProcess.BOARDING, s, d);
			boardedThisVisit++;
			station.markInService(head, vehicleId);
			station.recordBoardingStart(head, s);
		}

		if (now >= windows.departure() && inService == null) {
			// a head that went to another cabin has its draw visible there already
			Deferred waitsWithDraw = deferred != null ? deferred : held;
			// Defensive for a deferred head: it is decided in this call, and nobody starts it later in this call.
			// A held head may stem from an earlier call and may since have boarded another cabin; there the guard
			// matters.
			if (waitsWithDraw != null && station.isQueued(waitsWithDraw.head())
					&& !station.isInService(waitsWithDraw.head())) {
				port.durationAssigned(waitsWithDraw.head(), ServiceProcess.BOARDING, waitsWithDraw.duration());
			}
			if (windows.boards()) {
				station.deregister(this);
			}
			int companions = port.companionsOnBoard();
			port.visitClosed(new VisitSummary(vehicleId, boarded, alighted, port.onBoard() + companions,
					port.waitingAtStop() + station.waitingCompanions(), reason(deferred), companions));
			closed = true;
			return 0.0;
		}
		return 1.0;
	}

	private void complete(double now) {
		PassengerRef p = inService.passenger();
		if (inService.process() == ServiceProcess.ALIGHTING) {
			if (!port.completeAlighting(p, now)) {
				throw new IllegalStateException("engine refused the alighting of " + p.personId() + " from "
						+ vehicleId + " at " + stationId + " at " + now);
			}
			alighted++;
		} else {
			if (!port.completeBoarding(p, now)) {
				throw new IllegalStateException("engine refused the boarding of " + p.personId() + " into "
						+ vehicleId + " at " + stationId + " at " + now);
			}
			station.release(p);
			boarded++;
		}
		registry.complete(key(p, inService.process()));
		inService = null;
	}

	private void startAlighting(PassengerRef p) {
		double d = registry.durationFor(key(p, ServiceProcess.ALIGHTING), alightingModel);
		double s = Math.max(channelFreeAt, windows.arrival());
		double e = s + d;
		if (e > windows.alightingClose() + END_TOLERANCE) {
			// §5.2: a passenger is never carried past the destination
			throw new IllegalStateException("alighting of person " + p.personId() + " from vehicle " + vehicleId
					+ " at stop " + stationId + " would end at " + e + ", after the alighting close "
					+ windows.alightingClose());
		}
		start(p, ServiceProcess.ALIGHTING, s, d);
	}

	@Override
	public Id<Vehicle> vehicleId() {
		return vehicleId;
	}

	@Override
	public double boardingClose() {
		return windows.boardingClose();
	}

	@Override
	public boolean hasFreeSeat() {
		return capacity - occupancy() > 0;
	}

	/**
	 * Everyone on board, through passengers and companions included, plus a boarding in progress (§5.7, §11.2). The
	 * engine counts real passengers only, so the companions come from the port.
	 */
	private int occupancy() {
		int reserved = inService != null && inService.process() == ServiceProcess.BOARDING ? 1 : 0;
		return port.onBoard() + port.companionsOnBoard() + reserved;
	}

	/**
	 * No start before the channel is free, the window opens or the head may start by the waiting area, which without a
	 * limit is the time the head was first seen (§5.3, §5.4, §10.1), and none before the station's previous boarding
	 * start, so virtual starts follow queue order across cabins (§5.5). Under a sharing rule the start is also no
	 * earlier than the first observed time at which the occupancy is below the fill limit of the queue pressure (§5.7);
	 * positive infinity while the rule keeps the head out.
	 */
	@Override
	public double earliestStart(PassengerRef head) {
		double s = Math.max(Math.max(channelFreeAt, windows.boardingOpen()),
				Math.max(station.eligibleFrom(head), station.lastBoardingStart()));
		if ((sharingRule == null && stochasticSharing == null) || belowFillLimit(s)) {
			return s;
		}
		if (stochasticSharing != null && stochasticSharing.getBeta() == 0) {
			return Double.POSITIVE_INFINITY;
		}
		for (double t : station.firstSeenTimesAbove(s)) {
			if (belowFillLimit(t)) {
				return t;
			}
		}
		return Double.POSITIVE_INFINITY;
	}

	/** Local step rules count this visit's starts; stochastic pressure counts only the queue behind the head. */
	private boolean belowFillLimit(double t) {
		if (stochasticSharing != null) {
			int behind = stochasticSharing.getBeta() == 0 ? 0 : station.waitingSeenBy(t) - 1;
			return stochasticSharing.accepts(occupancy(), capacity, behind, visitLogOdds);
		}
		int queuePressure = boardedThisVisit + station.waitingSeenBy(t);
		return occupancy() < FillLimit.of(sharingRule, queuePressure, capacity);
	}

	/** Whether the head walks in (§10.1) and the end of its walk-in alone leaves too little time for its service. */
	private boolean stillWalkingIn(PassengerRef head, double d) {
		double eligible = station.eligibleFrom(head);
		return eligible > station.firstSeen(head)
				&& eligible + d > windows.boardingClose() + END_TOLERANCE;
	}

	private void start(PassengerRef p, ServiceProcess process, double s, double d) {
		double e = s + d;
		inService = new InService(p, process, s, e);
		channelFreeAt = e;
		port.serviceStarted(new ServiceRecord(p, vehicleId, process, s, e, d));
	}

	private ServiceKey key(PassengerRef p, ServiceProcess process) {
		return new ServiceKey(p.personId(), p.legIndex(), stationId, process, p.companion());
	}

	private CloseReason reason(Deferred deferred) {
		if (!windows.boards()) {
			return CloseReason.TERMINUS;
		}
		if (port.onBoard() + port.companionsOnBoard() == capacity) {
			return CloseReason.FULL;
		}
		if (deferred != null && deferred.walkingIn() || deferred == null && held != null && held.walkingIn()) {
			return CloseReason.WALK_IN;
		}
		if (deferred != null) {
			return CloseReason.HEAD_DID_NOT_FIT;
		}
		if (held != null) {
			return CloseReason.SHARING_LIMIT;
		}
		return CloseReason.QUEUE_EMPTY;
	}
}
