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

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.HasPersonId;
import org.matsim.api.core.v01.events.HasVehicleId;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * A passenger service at a cable car stop (§7.4). {@link Kind#SERVICE_STARTED}: boarding or alighting started, with
 * its exact virtual start and end (§5.4). {@link Kind#DURATION_ASSIGNED}: a queue head did not board the cabin and
 * keeps the drawn duration for a later cabin; the virtual times are then undefined (NaN) and not written.
 */
public final class CablecarPassengerServiceEvent extends Event implements HasPersonId, HasVehicleId {

	public static final String EVENT_TYPE = "cablecarPassengerService";

	public static final String ATTRIBUTE_KIND = "kind";
	public static final String ATTRIBUTE_STOP = "stop";
	public static final String ATTRIBUTE_PROCESS = "process";
	public static final String ATTRIBUTE_VIRTUAL_START = "virtualStart";
	public static final String ATTRIBUTE_VIRTUAL_END = "virtualEnd";
	public static final String ATTRIBUTE_DURATION = "duration";

	public enum Kind {
		SERVICE_STARTED, DURATION_ASSIGNED
	}

	private final Kind kind;
	private final Id<Person> personId;
	private final Id<Vehicle> vehicleId;
	private final Id<TransitStopFacility> stopId;
	private final ServiceProcess process;
	private final double virtualStart;
	private final double virtualEnd;
	private final double duration;

	public CablecarPassengerServiceEvent(double time, Kind kind, Id<Person> personId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, ServiceProcess process, double virtualStart, double virtualEnd,
			double duration) {
		super(time);
		this.kind = kind;
		this.personId = personId;
		this.vehicleId = vehicleId;
		this.stopId = stopId;
		this.process = process;
		this.virtualStart = virtualStart;
		this.virtualEnd = virtualEnd;
		this.duration = duration;
	}

	@Override
	public String getEventType() {
		return EVENT_TYPE;
	}

	public Kind getKind() {
		return kind;
	}

	@Override
	public Id<Person> getPersonId() {
		return personId;
	}

	@Override
	public Id<Vehicle> getVehicleId() {
		return vehicleId;
	}

	public Id<TransitStopFacility> getStopId() {
		return stopId;
	}

	public ServiceProcess getProcess() {
		return process;
	}

	/** The exact virtual start; NaN for {@link Kind#DURATION_ASSIGNED}. */
	public double getVirtualStart() {
		return virtualStart;
	}

	/** The exact virtual end; NaN for {@link Kind#DURATION_ASSIGNED}. */
	public double getVirtualEnd() {
		return virtualEnd;
	}

	public double getDuration() {
		return duration;
	}

	@Override
	public Map<String, String> getAttributes() {
		Map<String, String> attr = super.getAttributes();
		attr.put(ATTRIBUTE_KIND, kind.name());
		attr.put(ATTRIBUTE_STOP, stopId.toString());
		attr.put(ATTRIBUTE_PROCESS, process.name());
		if (kind == Kind.SERVICE_STARTED) {
			attr.put(ATTRIBUTE_VIRTUAL_START, Double.toString(virtualStart));
			attr.put(ATTRIBUTE_VIRTUAL_END, Double.toString(virtualEnd));
		}
		attr.put(ATTRIBUTE_DURATION, Double.toString(duration));
		return attr;
	}
}
