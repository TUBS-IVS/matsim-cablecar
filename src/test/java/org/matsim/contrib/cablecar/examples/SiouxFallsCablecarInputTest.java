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

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.geometry.CoordUtils;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** Input test for the first cable car line of {@code scenarios/siouxfalls/cablecar.xml}. */
class SiouxFallsCablecarInputTest {

	@Test
	void addCablecarsPassesOnTheCopiedScenarioAndEveryStationHasABusStopWithinWalkingDistance() {
		Config config = RunCablecarSiouxFalls.createConfig("test/output/siouxfalls-input-test", 0);
		Scenario scenario = ScenarioUtils.loadScenario(config);

		CablecarSupplyBuilder.addCablecars(scenario);

		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		double walk = config.transitRouter().getMaxBeelineWalkConnectionDistance();
		assertThat(spec.stations()).hasSize(3);
		for (Station station : spec.stations()) {
			List<String> busStops = new ArrayList<>();
			for (TransitStopFacility stop : scenario.getTransitSchedule().getFacilities().values()) {
				if (stop.getId().toString().startsWith("cc_")) {
					continue;
				}
				double distance = CoordUtils.calcEuclideanDistance(stop.getCoord(),
					new org.matsim.api.core.v01.Coord(station.x(), station.y()));
				if (distance <= walk) {
					busStops.add(stop.getId() + " (" + Math.round(distance) + " m)");
				}
			}
			System.out.println("Station " + station.id() + " has bus stops within " + walk + " m: " + busStops);
			assertThat(busStops).as("bus stops within %.0f m of station %s", walk, station.id()).isNotEmpty();
		}
	}
}
