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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** A drop-off only intermediate stop whose alighting close is longer than the next section (final review I1). */
class DropOffStopTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void everyDepartureIsOnScheduleAtADropOffOnlyStop() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "B", 3, Time.parseTime("07:00:00"), 3.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		TransitRoute route = scenario.getTransitSchedule().getTransitLines().values().stream()
			.flatMap(l -> l.getRoutes().values().stream()).filter(r -> r.getId().toString().equals("cc_AC")).findFirst().orElseThrow();
		List<VehicleDepartsAtFacilityEvent> departures = events.ofType(VehicleDepartsAtFacilityEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_")).toList();
		// 5 cabins, 3 stops each
		assertThat(departures).hasSize(15).allSatisfy(e ->
			assertThat(e.getTime()).isEqualTo(scheduled(route, e.getVehicleId(), e.getFacilityId())));
		assertThat(events.ofType(ActivityStartEvent.class).stream().filter(e -> e.getActType().equals("w"))).hasSize(3);
	}

	private static double scheduled(TransitRoute route, Id<Vehicle> vehicleId, Id<TransitStopFacility> facilityId) {
		for (Departure d : route.getDepartures().values()) {
			if (d.getVehicleId().equals(vehicleId)) {
				for (TransitRouteStop stop : route.getStops()) {
					if (stop.getStopFacility().getId().equals(facilityId)) {
						return d.getDepartureTime() + stop.getDepartureOffset().seconds();
					}
				}
			}
		}
		throw new IllegalStateException("No schedule entry for " + vehicleId + " at " + facilityId);
	}
}
