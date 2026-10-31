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

package org.matsim.contrib.cablecar.events;

import java.util.Map;
import org.matsim.core.events.MatsimEventsReader;

import org.matsim.api.core.v01.events.GenericEvent;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.HasVehicleId;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * End of one cabin visit at a stop, sent once per visit when the cabin may depart (§7.4). {@code boarded},
 * {@code alighted}, {@code occupancy} and {@code stillWaiting} count companions as persons (§11.2);
 * {@code companionsOnBoard} is their share of the occupancy. It is written only by runs at a sample size below 1, so
 * the events of a 100 % run keep the attributes of v1; without it the share is 0.
 */
public final class CablecarStopVisitClosedEvent extends Event implements HasVehicleId {

	public static final String EVENT_TYPE = "cablecarStopVisitClosed";

	public static final String ATTRIBUTE_STOP = "stop";
	public static final String ATTRIBUTE_BOARDED = "boarded";
	public static final String ATTRIBUTE_ALIGHTED = "alighted";
	public static final String ATTRIBUTE_OCCUPANCY = "occupancy";
	public static final String ATTRIBUTE_STILL_WAITING = "stillWaiting";
	public static final String ATTRIBUTE_REASON = "reason";
	public static final String ATTRIBUTE_COMPANIONS_ON_BOARD = "companionsOnBoard";

	private final Id<Vehicle> vehicleId;
	private final Id<TransitStopFacility> stopId;
	private final int boarded;
	private final int alighted;
	private final int occupancy;
	private final int stillWaiting;
	private final CloseReason reason;
	private final int companionsOnBoard;
	/** Whether {@code companionsOnBoard} is written: only by runs at a sample size below 1. */
	private final boolean sampled;

	/** A visit of a run without companions (sample size 1); {@code companionsOnBoard} is 0 and not written. */
	public CablecarStopVisitClosedEvent(double time, Id<Vehicle> vehicleId, Id<TransitStopFacility> stopId,
			int boarded, int alighted, int occupancy, int stillWaiting, CloseReason reason) {
		this(time, vehicleId, stopId, boarded, alighted, occupancy, stillWaiting, reason, 0, false);
	}

	/** A visit of a run at a sample size below 1; {@code companionsOnBoard} is written. */
	public CablecarStopVisitClosedEvent(double time, Id<Vehicle> vehicleId, Id<TransitStopFacility> stopId,
			int boarded, int alighted, int occupancy, int stillWaiting, CloseReason reason, int companionsOnBoard) {
		this(time, vehicleId, stopId, boarded, alighted, occupancy, stillWaiting, reason, companionsOnBoard, true);
	}

	private CablecarStopVisitClosedEvent(double time, Id<Vehicle> vehicleId, Id<TransitStopFacility> stopId,
			int boarded, int alighted, int occupancy, int stillWaiting, CloseReason reason, int companionsOnBoard,
			boolean sampled) {
		super(time);
		this.sampled = sampled;
		this.vehicleId = vehicleId;
		this.stopId = stopId;
		this.boarded = boarded;
		this.alighted = alighted;
		this.occupancy = occupancy;
		this.stillWaiting = stillWaiting;
		this.reason = reason;
		this.companionsOnBoard = companionsOnBoard;
	}

	/** Companions on board when the cabin may depart, included in {@link #getOccupancy()}. */
	public int getCompanionsOnBoard() {
		return companionsOnBoard;
	}

	@Override
	public String getEventType() {
		return EVENT_TYPE;
	}

	@Override
	public Id<Vehicle> getVehicleId() {
		return vehicleId;
	}

	public Id<TransitStopFacility> getStopId() {
		return stopId;
	}

	public int getBoarded() {
		return boarded;
	}

	public int getAlighted() {
		return alighted;
	}

	/** Passengers on board when the cabin may depart, companions included. */
	public int getOccupancy() {
		return occupancy;
	}

	/** People waiting at the stop facility when the cabin may depart, companions included. */
	public int getStillWaiting() {
		return stillWaiting;
	}

	public CloseReason getReason() {
		return reason;
	}

	@Override
	public Map<String, String> getAttributes() {
		Map<String, String> attr = super.getAttributes();
		attr.put(ATTRIBUTE_STOP, stopId.toString());
		attr.put(ATTRIBUTE_BOARDED, Integer.toString(boarded));
		attr.put(ATTRIBUTE_ALIGHTED, Integer.toString(alighted));
		attr.put(ATTRIBUTE_OCCUPANCY, Integer.toString(occupancy));
		attr.put(ATTRIBUTE_STILL_WAITING, Integer.toString(stillWaiting));
		attr.put(ATTRIBUTE_REASON, reason.name());
		if (sampled) {
			attr.put(ATTRIBUTE_COMPANIONS_ON_BOARD, Integer.toString(companionsOnBoard));
		}
		return attr;
	}

	/**
	 * Builds the event again from a {@link GenericEvent} that {@link MatsimEventsReader} read from an events file, from the
	 * attributes {@link #getAttributes} writes.
	 *
	 * @throws IllegalArgumentException if an attribute is missing or cannot be read
	 */
	public static CablecarStopVisitClosedEvent convert(GenericEvent event) {
		Map<String, String> a = event.getAttributes();
		Id<Vehicle> vehicle = Id.create(EventAttributes.required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class);
		Id<TransitStopFacility> stop = Id.create(EventAttributes.required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STOP, event),
				TransitStopFacility.class);
		int boarded = EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_BOARDED, event, Integer::parseInt);
		int alighted = EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_ALIGHTED, event, Integer::parseInt);
		int occupancy = EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_OCCUPANCY, event, Integer::parseInt);
		int stillWaiting = EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STILL_WAITING, event, Integer::parseInt);
		CloseReason reason = EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_REASON, event, CloseReason::valueOf);
		// only runs below 100 % write companionsOnBoard (§11.2); without it there are no companions
		if (!a.containsKey(CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD)) {
			return new CablecarStopVisitClosedEvent(event.getTime(), vehicle, stop, boarded, alighted, occupancy,
					stillWaiting, reason);
		}
		return new CablecarStopVisitClosedEvent(event.getTime(), vehicle, stop, boarded, alighted, occupancy,
				stillWaiting, reason,
				EventAttributes.parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD, event, Integer::parseInt));
	}
}
