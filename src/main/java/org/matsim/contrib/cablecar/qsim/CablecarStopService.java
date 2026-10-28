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
import org.matsim.vehicles.Vehicle;

/**
 * Stop service of one cabin visit (§5.2–§5.5). The cabin has one service channel. The handler is called at whole
 * seconds; services run on a continuous virtual clock ({@code channelFreeAt}) and are completed through the port
 * at the first call at or after their virtual end. While its boarding window is open, the cabin is registered at
 * the station, and the station assigns each queue head to one of the boarding cabins (§5.5).
 */
public final class CablecarStopService implements BoardingCabin {

	private record InService(PassengerRef passenger, ServiceProcess process, double start, double end) {
	}

	private record Deferred(PassengerRef head, double duration) {
	}

	private final Id<Vehicle> vehicleId;
	private final String stationId;
	private final int capacity;
	private final VisitWindows windows;
	private final PassengerServiceTimeModel alightingModel;
	private final PassengerServiceTimeModel boardingModel;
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

	public CablecarStopService(Id<Vehicle> vehicleId, String stationId, int capacity, VisitWindows windows,
			PassengerServiceTimeModel alightingModel, PassengerServiceTimeModel boardingModel,
			CablecarStationState station, ServiceTimeRegistry registry, StopServicePort port) {
		this.vehicleId = vehicleId;
		this.stationId = stationId;
		this.capacity = capacity;
		this.windows = windows;
		this.alightingModel = alightingModel;
		this.boardingModel = boardingModel;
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
		if (!started) {
			alightQueue.addAll(leaving);
			started = true;
			if (windows.boards()) {
				station.register(this);
			}
		}

		Deferred deferred = null;
		while (true) {
			if (inService != null && inService.end() <= now) {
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
			if (earliestStart(head) + d > windows.boardingClose()) {
				// full fit (§5.3): the head does not fit this cabin
				deferred = new Deferred(head, d);
			}
			Optional<BoardingCabin> chosen = station.chooseCabin(head, d);
			if (chosen.isEmpty() || chosen.get() != this) {
				// nobody behind the head starts; the head waits for the cabin that closes first (§5.5)
				break;
			}
			double s = earliestStart(head);
			deferred = null;
			start(head, ServiceProcess.BOARDING, s, d);
			station.markInService(head.personId(), vehicleId);
			station.recordBoardingStart(s);
		}

		if (now >= windows.departure() && inService == null) {
			// a head that went to another cabin has its draw visible there already
			if (deferred != null && candidates.contains(deferred.head())
					&& !station.isInService(deferred.head().personId())) {
				port.durationAssigned(deferred.head(), ServiceProcess.BOARDING, deferred.duration());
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
		if (e > windows.alightingClose()) {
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
		int reserved = inService != null && inService.process() == ServiceProcess.BOARDING ? 1 : 0;
		return capacity - port.onBoard() - reserved > 0;
	}

	/**
	 * No start before the channel is free, the window opens or the head was first seen (§5.3, §5.4), and none
	 * before the station's previous boarding start, so virtual starts follow queue order across cabins (§5.5).
	 */
	@Override
	public double earliestStart(PassengerRef head) {
		return Math.max(Math.max(channelFreeAt, windows.boardingOpen()),
				Math.max(station.firstSeen(head.personId()), station.lastBoardingStart()));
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
		if (deferred != null) {
			return CloseReason.HEAD_DID_NOT_FIT;
		}
		return CloseReason.QUEUE_EMPTY;
	}
}
