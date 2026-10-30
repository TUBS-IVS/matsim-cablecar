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
import java.util.function.Function;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.GenericEvent;
import org.matsim.api.core.v01.events.HasPersonId;
import org.matsim.api.core.v01.events.HasVehicleId;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.core.events.MatsimEventsReader;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Reads the cable car events back from an events file (K2). {@link MatsimEventsReader} knows nothing about them and
 * hands them on as plain events, so an analysis of an events file would find nobody served. {@link #registerMappers}
 * adds a mapper for each type, which builds the event class again from the attributes the event writes.
 */
public final class CablecarEvents {

	private CablecarEvents() {
	}

	/** Registers the mappers of {@code cablecarPassengerService} and {@code cablecarStopVisitClosed}. */
	public static void registerMappers(MatsimEventsReader reader) {
		reader.addCustomEventMapper(CablecarPassengerServiceEvent.EVENT_TYPE, CablecarEvents::passengerService);
		reader.addCustomEventMapper(CablecarStopVisitClosedEvent.EVENT_TYPE, CablecarEvents::stopVisitClosed);
	}

	private static CablecarPassengerServiceEvent passengerService(GenericEvent event) {
		Map<String, String> a = event.getAttributes();
		CablecarPassengerServiceEvent.Kind kind = parse(a,
				CablecarPassengerServiceEvent.ATTRIBUTE_KIND, event, CablecarPassengerServiceEvent.Kind::valueOf);
		String legText = a.get(CablecarPassengerServiceEvent.ATTRIBUTE_LEG);
		int leg = legText == null ? -1 : parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_LEG, event, Integer::parseInt);
		if (kind == CablecarPassengerServiceEvent.Kind.COMPANIONS_JOINED) {
			return CablecarPassengerServiceEvent.companionsJoined(event.getTime(),
					Id.create(required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
					Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
					Id.create(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
					parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_COUNT, event, Integer::parseInt),
					parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_POSITION, event, Integer::parseInt), leg);
		}
		CablecarPassengerServiceEvent read = readPassengerService(event, a, kind);
		String companionOf = a.get(CablecarPassengerServiceEvent.ATTRIBUTE_COMPANION_OF);
		return companionOf == null ? read : read.withCompanionOf(Id.create(companionOf, Person.class), leg);
	}

	private static CablecarPassengerServiceEvent readPassengerService(GenericEvent event, Map<String, String> a,
			CablecarPassengerServiceEvent.Kind kind) {
		if (kind == CablecarPassengerServiceEvent.Kind.WALKED_IN) {
			return CablecarPassengerServiceEvent.walkedIn(event.getTime(),
					Id.create(required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
					Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
					Id.create(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
					parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_OUTSIDE_SINCE, event, Double::parseDouble),
					parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_TIME, event, Double::parseDouble));
		}
		boolean started = kind == CablecarPassengerServiceEvent.Kind.SERVICE_STARTED;
		return new CablecarPassengerServiceEvent(event.getTime(), kind,
				Id.create(required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
				Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
				Id.create(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
				parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_PROCESS, event, ServiceProcess::valueOf),
				started ? parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_START, event, Double::parseDouble)
						: Double.NaN,
				started ? parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_END, event, Double::parseDouble)
						: Double.NaN,
				parse(a, CablecarPassengerServiceEvent.ATTRIBUTE_DURATION, event, Double::parseDouble));
	}

	private static CablecarStopVisitClosedEvent stopVisitClosed(GenericEvent event) {
		Map<String, String> a = event.getAttributes();
		Id<Vehicle> vehicle = Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class);
		Id<TransitStopFacility> stop = Id.create(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STOP, event),
				TransitStopFacility.class);
		int boarded = parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_BOARDED, event, Integer::parseInt);
		int alighted = parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_ALIGHTED, event, Integer::parseInt);
		int occupancy = parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_OCCUPANCY, event, Integer::parseInt);
		int stillWaiting = parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STILL_WAITING, event, Integer::parseInt);
		CloseReason reason = parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_REASON, event, CloseReason::valueOf);
		// only runs below 100 % write companionsOnBoard (§11.2); without it there are no companions
		if (!a.containsKey(CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD)) {
			return new CablecarStopVisitClosedEvent(event.getTime(), vehicle, stop, boarded, alighted, occupancy,
					stillWaiting, reason);
		}
		return new CablecarStopVisitClosedEvent(event.getTime(), vehicle, stop, boarded, alighted, occupancy,
				stillWaiting, reason,
				parse(a, CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD, event, Integer::parseInt));
	}

	private static <T> T parse(Map<String, String> attributes, String name, GenericEvent event,
			Function<String, T> parser) {
		String value = required(attributes, name, event);
		try {
			return parser.apply(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("a " + event.getEventType() + " event at time " + event.getTime()
					+ " has the attribute " + name + " = '" + value + "', which cannot be read", e);
		}
	}

	private static String required(Map<String, String> attributes, String name, GenericEvent event) {
		String value = attributes.get(name);
		if (value == null) {
			throw new IllegalArgumentException("a " + event.getEventType() + " event at time " + event.getTime()
					+ " has no attribute " + name);
		}
		return value;
	}
}
