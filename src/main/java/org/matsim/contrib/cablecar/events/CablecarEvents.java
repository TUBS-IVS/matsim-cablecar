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
		CablecarPassengerServiceEvent.Kind kind = CablecarPassengerServiceEvent.Kind
				.valueOf(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_KIND, event));
		boolean started = kind == CablecarPassengerServiceEvent.Kind.SERVICE_STARTED;
		return new CablecarPassengerServiceEvent(event.getTime(), kind,
				Id.create(required(a, HasPersonId.ATTRIBUTE_PERSON, event), Person.class),
				Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
				Id.create(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
				ServiceProcess.valueOf(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_PROCESS, event)),
				started ? Double.parseDouble(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_START, event))
						: Double.NaN,
				started ? Double.parseDouble(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_END, event))
						: Double.NaN,
				Double.parseDouble(required(a, CablecarPassengerServiceEvent.ATTRIBUTE_DURATION, event)));
	}

	private static CablecarStopVisitClosedEvent stopVisitClosed(GenericEvent event) {
		Map<String, String> a = event.getAttributes();
		return new CablecarStopVisitClosedEvent(event.getTime(),
				Id.create(required(a, HasVehicleId.ATTRIBUTE_VEHICLE, event), Vehicle.class),
				Id.create(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STOP, event), TransitStopFacility.class),
				Integer.parseInt(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_BOARDED, event)),
				Integer.parseInt(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_ALIGHTED, event)),
				Integer.parseInt(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_OCCUPANCY, event)),
				Integer.parseInt(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_STILL_WAITING, event)),
				CloseReason.valueOf(required(a, CablecarStopVisitClosedEvent.ATTRIBUTE_REASON, event)));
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
