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

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ScoringConfigGroup;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.vehicles.Vehicle;

/** Input test for the copied, calibrated Sioux Falls scenario in {@code scenarios/siouxfalls}. */
class SiouxFallsInputsTest {

	private static final Path CONFIG = Path.of("scenarios", "siouxfalls", "config.xml");

	@Test
	void copiedScheduleHasOneVehiclePerDeparture() {
		Scenario scenario = ScenarioUtils.loadScenario(ConfigUtils.loadConfig(CONFIG.toString()));

		int routes = 0;
		int departures = 0;
		Set<Id<Vehicle>> vehicleIds = new HashSet<>();
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				routes++;
				for (Departure departure : route.getDepartures().values()) {
					departures++;
					vehicleIds.add(departure.getVehicleId());
				}
			}
		}

		assertThat(routes).isEqualTo(10);
		assertThat(departures).isEqualTo(2040);
		assertThat(vehicleIds).hasSize(departures);
		assertThat(vehicleIds).allSatisfy(id -> assertThat(scenario.getTransitVehicles().getVehicles()).containsKey(id));
	}

	@Test
	void copiedConfigCarriesTheCalibratedConstants() {
		Config config = ConfigUtils.loadConfig(CONFIG.toString());
		ScoringConfigGroup scoring = config.scoring();

		assertThat(scoring.getModes().get("car").getConstant()).isEqualTo(-0.19211930109292855);
		assertThat(scoring.getModes().get("pt").getConstant()).isEqualTo(-0.04074454530231969);
		assertThat(scoring.getModes().get("walk").getConstant()).isEqualTo(0.0);

		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(1.0);
		assertThat(config.qsim().getStorageCapFactor()).isEqualTo(1.0);
		assertThat(config.qsim().getNumberOfThreads()).isEqualTo(1);
	}
}
