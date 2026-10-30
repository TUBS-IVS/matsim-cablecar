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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.events.CloseReason;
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
 */
public final class CablecarStopService implements BoardingCabin {

	/**
	 * Slack in seconds on every comparison of a service end with its close (K1). Sums of constant durations such as
	 * ten times 0.9 s carry rounding error of a few ulps, which must not refuse a service that fits on paper.
	 */
	public static final double END_TOLERANCE = 1e-9;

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
	/** Null at a stop without a sharing rule; the fill limit is then the capacity. */
	private final SharingRule sharingRule;
	private final CablecarStationState station;
	private final ServiceTimeRegistry registry;
	private final StopServicePort port;

	private final Deque<PassengerRef> alightQueue = new ArrayDeque<>();
	/** Persons who completed boarding in this visit; the engine's candidate list may still hold them in the same call. */
	private final Set<Id<Person>> boardedHere = new HashSet<>();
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
		this.vehicleId = vehicleId;
		this.stationId = stationId;
		this.capacity = capacity;
		this.windows = windows;
		this.alightingModel = alightingModel;
		this.boardingModel = boardingModel;
		this.sharingRule = sharingRule;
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
		station.observeWaitingList(port.waitingList(), now);
		if (!started) {
			alightQueue.addAll(leaving);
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
			PassengerRef head = queueHead(candidates);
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
			double seen = station.firstSeen(head.personId());
			if (inside > seen) {
				port.walkedIn(head, seen, inside);
			}
			start(head, ServiceProcess.BOARDING, s, d);
			boardedThisVisit++;
			station.markInService(head.personId(), vehicleId);
			station.recordBoardingStart(head, s);
		}

		if (now >= windows.departure() && inService == null) {
			// a head that went to another cabin has its draw visible there already
			Deferred waitsWithDraw = deferred != null ? deferred : held;
			// Defensive for a deferred head: it is decided in this call, and nobody starts it later in this call.
			// A held head may stem from an earlier call and may since have boarded another cabin; there the guard
			// matters.
			if (waitsWithDraw != null && candidates.contains(waitsWithDraw.head())
					&& !station.isInService(waitsWithDraw.head().personId())) {
				port.durationAssigned(waitsWithDraw.head(), ServiceProcess.BOARDING, waitsWithDraw.duration());
			}
			if (windows.boards()) {
				station.deregister(this);
			}
			port.visitClosed(new VisitSummary(vehicleId, boarded, alighted, port.onBoard(), port.waitingAtStop(),
					reason(deferred)));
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
			station.release(p.personId());
			boardedHere.add(p.personId());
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

	private PassengerRef queueHead(List<PassengerRef> candidates) {
		for (PassengerRef c : candidates) {
			if (!station.isInService(c.personId()) && !boardedHere.contains(c.personId())) {
				return c;
			}
		}
		return null;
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

	/** Everyone on board, through passengers included, plus a boarding in progress (§5.7). */
	private int occupancy() {
		int reserved = inService != null && inService.process() == ServiceProcess.BOARDING ? 1 : 0;
		return port.onBoard() + reserved;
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
		if (sharingRule == null || belowFillLimit(s)) {
			return s;
		}
		for (double t : station.firstSeenTimesAbove(s)) {
			if (belowFillLimit(t)) {
				return t;
			}
		}
		return Double.POSITIVE_INFINITY;
	}

	/** Queue pressure at {@code t}: boardings started in this visit plus people waiting, seen by t, not in service. */
	private boolean belowFillLimit(double t) {
		int queuePressure = boardedThisVisit + station.waitingSeenBy(t);
		return occupancy() < FillLimit.of(sharingRule, queuePressure, capacity);
	}

	/** Whether the head walks in (§10.1) and the end of its walk-in alone leaves too little time for its service. */
	private boolean stillWalkingIn(PassengerRef head, double d) {
		double eligible = station.eligibleFrom(head);
		return eligible > station.firstSeen(head.personId())
				&& eligible + d > windows.boardingClose() + END_TOLERANCE;
	}

	private void start(PassengerRef p, ServiceProcess process, double s, double d) {
		double e = s + d;
		inService = new InService(p, process, s, e);
		channelFreeAt = e;
		port.serviceStarted(new ServiceRecord(p, vehicleId, process, s, e, d));
	}

	private ServiceKey key(PassengerRef p, ServiceProcess process) {
		return new ServiceKey(p.personId(), p.legIndex(), stationId, process);
	}

	private CloseReason reason(Deferred deferred) {
		if (!windows.boards()) {
			return CloseReason.TERMINUS;
		}
		if (port.onBoard() == capacity) {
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
