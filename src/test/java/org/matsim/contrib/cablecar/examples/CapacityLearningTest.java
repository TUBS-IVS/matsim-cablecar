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

package org.matsim.contrib.cablecar.examples;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/**
 * T13: capacity learning of SwissRailRaptor. On MATSim 2026.0 it passes only with the workaround for
 * matsim-org/matsim-libs#5236 ({@code RaptorOccupancyFixModule}): the occupancy query cache skips the latestWaitStart
 * normalization there. The weekly-build CI job runs it against a newer MATSim version.
 */
class CapacityLearningTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario scenario;

	@Test
	void t13LeftBehindBoardsLaterAndRouterLearns() {
		CapacityLearningScenario run = CapacityLearningScenario.run(utils.getOutputDirectory(), true);
		scenario = run.scenario;
		RecordedEvents events = run.events;
		Map<Double, Double> boardingTimes = run.boardingTimes;

		assertThat(boardedVehicles(events.iteration(0), "fixed_0", "fixed_1", "fixed_2", "fixed_3", "fixed_4", "fixed_5"))
			.containsOnly(vehicleOfDepartureClosingAt("cc_AB", "A", t("07:00:00")));
		assertThat(boardedVehicles(events.iteration(0), "fixed_6"))
			.containsOnly(vehicleOfDepartureClosingAt("cc_AB", "A", t("07:00:12")));

		// Raptor queries in the ReplanningListener of iteration 1, where ReRoute would run
		assertThat(boardingTimes).containsOnlyKeys(t("06:59:56"), t("06:59:50"), t("07:29:55"));
		// all three are checked, so that a failure shows every symptom of the defect
		SoftAssertions.assertSoftly(softly -> {
			// learned: the cabin of 07:00:00 took waits up to 06:59:55 only
			softly.assertThat(boardingTimes.get(t("06:59:56"))).as("boarding time of the query at 06:59:56").isEqualTo(t("07:00:12"));
			softly.assertThat(boardingTimes.get(t("06:59:50"))).as("boarding time of the query at 06:59:50").isEqualTo(t("07:00:00"));
			// after the last observed boarder; fails on 2026.0 (#5236)
			softly.assertThat(boardingTimes.get(t("07:29:55"))).as("boarding time of the query at 07:29:55 (NaN: no route)")
				.isEqualTo(t("07:30:00"));
		});
	}

	private static double t(String time) {
		return CapacityLearningScenario.t(time);
	}

	private static List<Id<Vehicle>> boardedVehicles(List<Event> events, String... persons) {
		List<Id<Vehicle>> vehicles = new ArrayList<>();
		for (String person : persons) {
			List<Id<Vehicle>> own = events.stream().filter(PersonEntersVehicleEvent.class::isInstance)
				.map(PersonEntersVehicleEvent.class::cast)
				.filter(e -> e.getPersonId().toString().equals(person) && e.getVehicleId().toString().startsWith("cc_"))
				.map(PersonEntersVehicleEvent::getVehicleId).toList();
			assertThat(own).as("cable car boardings of " + person).hasSize(1);
			vehicles.addAll(own);
		}
		return vehicles;
	}

	/** The vehicle of the departure of the route whose departure from the station's stop is at {@code time}. */
	private Id<Vehicle> vehicleOfDepartureClosingAt(String routeId, String station, double time) {
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			TransitRoute route = line.getRoutes().get(Id.create(routeId, TransitRoute.class));
			if (route == null) {
				continue;
			}
			for (TransitRouteStop stop : route.getStops()) {
				if (!stop.getStopFacility().getId().toString().endsWith("_" + station)) {
					continue;
				}
				for (Departure d : route.getDepartures().values()) {
					if (d.getDepartureTime() + stop.getDepartureOffset().seconds() == time) {
						return d.getVehicleId();
					}
				}
			}
		}
		throw new IllegalStateException("No departure of " + routeId + " closing at " + station + " at " + time);
	}
}
