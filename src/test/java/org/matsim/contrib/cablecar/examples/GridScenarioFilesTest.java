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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample.GridProfile;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.TransitRoute;

/** The files committed in {@code scenarios/grid} are exactly what the generator writes. */
class GridScenarioFilesTest {

	static final List<String> FILES = List.of("config.xml", "network.xml", "transitSchedule.xml", "transitVehicles.xml",
		"population.xml", "cablecar.xml");

	@Test
	void theCommittedGridFilesEqualTheGenerator(@TempDir Path dir) throws IOException {
		CreateCablecarGridExample.writeScenario(dir, GridProfile.ROUTED);
		for (String name : FILES) {
			assertThat(text(dir.resolve(name))).as(name).isEqualTo(text(Path.of("scenarios", "grid", name)));
		}
	}

	@Test
	void theWrittenConfigLoadsAndValidates(@TempDir Path dir) {
		CreateCablecarGridExample.writeScenario(dir, GridProfile.LEARNING);
		Config config = ConfigUtils.loadConfig(dir.resolve("config.xml").toString(), new CablecarConfigGroup(), new SBBTransitConfigGroup());
		assertThat(config.controller().getLastIteration()).isEqualTo(10);
		Scenario scenario = ScenarioUtils.loadScenario(config);
		CablecarSupplyBuilder.addCablecars(scenario);   // throws on an invalid set-up
		assertThat(scenario.getPopulation().getPersons()).hasSize(100);
	}

	@Test
	void theFixedProfileWritesTravelersOnTheCablecarRoute(@TempDir Path dir) {
		CreateCablecarGridExample.writeScenario(dir, GridProfile.FIXED);
		Config config = ConfigUtils.loadConfig(dir.resolve("config.xml").toString(), new CablecarConfigGroup(), new SBBTransitConfigGroup());
		Scenario scenario = ScenarioUtils.loadScenario(config);
		CablecarSupplyBuilder.addCablecars(scenario);
		assertThat(scenario.getPopulation().getPersons()).hasSize(20);
		assertThat(scenario.getTransitSchedule().getTransitLines().values())
			.anyMatch(line -> line.getRoutes().containsKey(Id.create("cc_AC", TransitRoute.class)));
		for (Person person : scenario.getPopulation().getPersons().values()) {
			Leg leg = TripStructureUtils.getLegs(person.getSelectedPlan()).getFirst();
			assertThat(leg.getRoute().getRouteDescription()).contains("cc_AC");
		}
	}

	private static String text(Path p) throws IOException {
		return Files.readString(p).replace("\r\n", "\n");
	}
}
