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
import org.matsim.api.core.v01.events.GenericEvent;
import org.matsim.api.core.v01.events.HasPersonId;
import org.matsim.api.core.v01.events.HasVehicleId;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.core.events.MatsimEventsReader;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * A passenger service at a cable car stop (§7.4). {@link Kind#SERVICE_STARTED}: boarding or alighting started, with
 * its exact virtual start and end (§5.4). {@link Kind#DURATION_ASSIGNED}: a queue head did not board the cabin and
 * keeps the drawn duration for a later cabin; the virtual times are then undefined (NaN) and not written.
 * {@link Kind#WALKED_IN}: a person who waited outside a full waiting area took a free place (§10.1), with the time the
 * person joined the outside queue and the virtual walk-in time; the service times and the duration are then undefined
 * (NaN) and not written. The vehicle is the cabin that boards the person.
 *
 * <p>At a sample size below 1 (§11.2), {@link Kind#COMPANIONS_JOINED} reports that an agent joined the queue with
 * {@code count} companions and stands at {@code position} (0 to count) of its group; the vehicle is the cabin whose
 * call observed it, and only kind, stop, process, count and position are written. The other kinds carry a companion
 * as person {@code <agentId>#c<k>} with the attribute {@code companionOf}, the agent's id. Companion events and
 * {@code COMPANIONS_JOINED} also carry {@code leg}, the agent's leg index: an agent may come back to a station while
 * companions of its earlier leg still wait there, so the id alone does not name the companion.
 */
public final class CablecarPassengerServiceEvent extends Event implements HasPersonId, HasVehicleId {

	public static final String EVENT_TYPE = "cablecarPassengerService";

	public static final String ATTRIBUTE_KIND = "kind";
	public static final String ATTRIBUTE_STOP = "stop";
	public static final String ATTRIBUTE_PROCESS = "process";
	public static final String ATTRIBUTE_VIRTUAL_START = "virtualStart";
	public static final String ATTRIBUTE_VIRTUAL_END = "virtualEnd";
	public static final String ATTRIBUTE_DURATION = "duration";
	public static final String ATTRIBUTE_OUTSIDE_SINCE = "outsideSince";
	public static final String ATTRIBUTE_VIRTUAL_TIME = "virtualTime";
	public static final String ATTRIBUTE_COUNT = "count";
	public static final String ATTRIBUTE_POSITION = "position";
	public static final String ATTRIBUTE_COMPANION_OF = "companionOf";
	public static final String ATTRIBUTE_LEG = "leg";

	public enum Kind {
		SERVICE_STARTED, DURATION_ASSIGNED, WALKED_IN, COMPANIONS_JOINED
	}

	private final Kind kind;
	private final Id<Person> personId;
	private final Id<Vehicle> vehicleId;
	private final Id<TransitStopFacility> stopId;
	private final ServiceProcess process;
	private final double virtualStart;
	private final double virtualEnd;
	private final double duration;
	private final double outsideSince;
	private final double virtualTime;
	private final int count;
	private final int position;
	private final Id<Person> companionOf;
	/** The agent's leg index for a companion or a group; -1 if not known, then not written. */
	private final int leg;

	public CablecarPassengerServiceEvent(double time, Kind kind, Id<Person> personId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, ServiceProcess process, double virtualStart, double virtualEnd,
			double duration) {
		this(time, kind, personId, vehicleId, stopId, process, virtualStart, virtualEnd, duration, Double.NaN,
				Double.NaN, -1, -1, null, -1);
	}

	private CablecarPassengerServiceEvent(double time, Kind kind, Id<Person> personId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, ServiceProcess process, double virtualStart, double virtualEnd,
			double duration, double outsideSince, double virtualTime, int count, int position, Id<Person> companionOf,
			int leg) {
		super(time);
		this.kind = kind;
		this.personId = personId;
		this.vehicleId = vehicleId;
		this.stopId = stopId;
		this.process = process;
		this.virtualStart = virtualStart;
		this.virtualEnd = virtualEnd;
		this.duration = duration;
		this.outsideSince = outsideSince;
		this.virtualTime = virtualTime;
		this.count = count;
		this.position = position;
		this.companionOf = companionOf;
		this.leg = leg;
	}

	/** A {@link Kind#WALKED_IN} event: the person waited outside from {@code outsideSince} to {@code virtualTime}. */
	public static CablecarPassengerServiceEvent walkedIn(double time, Id<Person> personId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, double outsideSince, double virtualTime) {
		return new CablecarPassengerServiceEvent(time, Kind.WALKED_IN, personId, vehicleId, stopId,
				ServiceProcess.BOARDING, Double.NaN, Double.NaN, Double.NaN, outsideSince, virtualTime, -1, -1, null, -1);
	}

	/** A {@link Kind#COMPANIONS_JOINED} event without a known leg (§11.2). */
	public static CablecarPassengerServiceEvent companionsJoined(double time, Id<Person> agentId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, int count, int position) {
		return companionsJoined(time, agentId, vehicleId, stopId, count, position, -1);
	}

	/**
	 * A {@link Kind#COMPANIONS_JOINED} event: the agent joined the queue on its leg {@code leg} with its companions
	 * (§11.2); -1 for an unknown leg.
	 */
	public static CablecarPassengerServiceEvent companionsJoined(double time, Id<Person> agentId, Id<Vehicle> vehicleId,
			Id<TransitStopFacility> stopId, int count, int position, int leg) {
		if (count < 1 || position < 0 || position > count) {
			throw new IllegalArgumentException("a group of " + count + " companions has no agent position " + position);
		}
		return new CablecarPassengerServiceEvent(time, Kind.COMPANIONS_JOINED, agentId, vehicleId, stopId,
				ServiceProcess.BOARDING, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, count, position, null,
				checkedLeg(leg));
	}

	/** This event for a companion of {@code agentId} without a known leg; the person id is then the companion's. */
	public CablecarPassengerServiceEvent withCompanionOf(Id<Person> agentId) {
		return withCompanionOf(agentId, -1);
	}

	/**
	 * This event for a companion of {@code agentId} on the agent's leg {@code leg}, -1 if unknown; the person id is
	 * then the companion's.
	 */
	public CablecarPassengerServiceEvent withCompanionOf(Id<Person> agentId, int leg) {
		if (kind == Kind.COMPANIONS_JOINED) {
			throw new IllegalStateException("a " + kind + " event belongs to the agent");
		}
		return new CablecarPassengerServiceEvent(getTime(), kind, personId, vehicleId, stopId, process, virtualStart,
				virtualEnd, duration, outsideSince, virtualTime, count, position, agentId, checkedLeg(leg));
	}

	private static int checkedLeg(int leg) {
		if (leg < -1) {
			throw new IllegalArgumentException("the leg index must be -1 (unknown) or more, but is " + leg);
		}
		return leg;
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

	/** NaN for {@link Kind#WALKED_IN}. */
	public double getDuration() {
		return duration;
	}

	/** When the person joined the outside queue; NaN unless {@link Kind#WALKED_IN}. */
	public double getOutsideSince() {
		return outsideSince;
	}

	/** The virtual time at which the person took a free place in the waiting area; NaN unless {@link Kind#WALKED_IN}. */
	public double getVirtualTime() {
		return virtualTime;
	}

	/** The number of companions; -1 unless {@link Kind#COMPANIONS_JOINED}. */
	public int getCount() {
		return count;
	}

	/** The agent's position in its group, 0 to {@link #getCount()}; -1 unless {@link Kind#COMPANIONS_JOINED}. */
	public int getPosition() {
		return position;
	}

	/** The agent of a companion; null for a real person. */
	public Id<Person> getCompanionOf() {
		return companionOf;
	}

	/** The agent's leg index of a companion or a group (§11.2); -1 for a real person or if not known. */
	public int getLeg() {
		return leg;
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
		if (kind == Kind.WALKED_IN) {
			attr.put(ATTRIBUTE_OUTSIDE_SINCE, Double.toString(outsideSince));
			attr.put(ATTRIBUTE_VIRTUAL_TIME, Double.toString(virtualTime));
		} else if (kind == Kind.COMPANIONS_JOINED) {
			attr.put(ATTRIBUTE_COUNT, Integer.toString(count));
			attr.put(ATTRIBUTE_POSITION, Integer.toString(position));
		} else {
			attr.put(ATTRIBUTE_DURATION, Double.toString(duration));
		}
		if (companionOf != null) {
			attr.put(ATTRIBUTE_COMPANION_OF, companionOf.toString());
		}
		if (leg >= 0) {
			attr.put(ATTRIBUTE_LEG, Integer.toString(leg));
		}
		return attr;
	}

	/**
	 * Builds the event again from a {@link GenericEvent} that {@link MatsimEventsReader} read from an events file, from the
	 * attributes {@link #getAttributes} writes.
	 *
	 * @throws IllegalArgumentException if an attribute is missing or cannot be read
	 */
	public static CablecarPassengerServiceEvent convert(GenericEvent event) {
		Map<String, String> a = event.getAttributes();
		CablecarPassengerServiceEvent.Kind kind = EventAttributes.parse(a,
				CablecarPassengerServiceEvent.ATTRIBUTE_KIND, event, CablecarPassengerServiceEvent.Kind::valueOf);
		String legText = a.get(CablecarPassengerServiceEvent.ATTRIBUTE_LEG);
		int leg = legText == null ? -1 : EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_LEG, event, Integer::parseInt);
		if (kind == CablecarPassengerServiceEvent.Kind.COMPANIONS_JOINED) {
			return CablecarPassengerServiceEvent.companionsJoined(event.getTime(),
					Id.create(EventAttributes.required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
					Id.create(EventAttributes.required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
					Id.create(EventAttributes.required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
					EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_COUNT, event, Integer::parseInt),
					EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_POSITION, event, Integer::parseInt), leg);
		}
		CablecarPassengerServiceEvent read = readPassengerService(event, a, kind);
		String companionOf = a.get(CablecarPassengerServiceEvent.ATTRIBUTE_COMPANION_OF);
		return companionOf == null ? read : read.withCompanionOf(Id.create(companionOf, Person.class), leg);
	}

	private static CablecarPassengerServiceEvent readPassengerService(GenericEvent event, Map<String, String> a,
			CablecarPassengerServiceEvent.Kind kind) {
		if (kind == CablecarPassengerServiceEvent.Kind.WALKED_IN) {
			return CablecarPassengerServiceEvent.walkedIn(event.getTime(),
					Id.create(EventAttributes.required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
					Id.create(EventAttributes.required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
					Id.create(EventAttributes.required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
					EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_OUTSIDE_SINCE, event, Double::parseDouble),
					EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_TIME, event, Double::parseDouble));
		}
		boolean started = kind == CablecarPassengerServiceEvent.Kind.SERVICE_STARTED;
		return new CablecarPassengerServiceEvent(event.getTime(), kind,
				Id.create(EventAttributes.required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
				Id.create(EventAttributes.required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
				Id.create(EventAttributes.required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
				EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_PROCESS, event, ServiceProcess::valueOf),
				started ? EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_START, event, Double::parseDouble)
						: Double.NaN,
				started ? EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_END, event, Double::parseDouble)
						: Double.NaN,
				EventAttributes.parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_DURATION, event, Double::parseDouble));
	}
}
