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
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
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
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.router.TripStructureUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.TransitRoute;

/**
 * The files committed in {@code scenarios/grid} are what the generator writes: the data files byte for byte, the config in the values
 * of the modules the generator sets, so that a MATSim version that adds or renames a parameter of its full config dump does not fail.
 */
class GridScenarioFilesTest {

	static final List<String> FILES = List.of("network.xml", "transitSchedule.xml", "transitVehicles.xml", "population.xml",
		"cablecar.xml");

	/**
	 * The modules of {@code config.xml} that the generator sets, compared parameter by parameter. Not {@code global}: the weekly build
	 * 2027.0-2026w45 reads its {@code insistingOnDeprecatedConfigVersion} differently, which the generator does not set.
	 */
	static final List<String> CONFIG_MODULES = List.of("cablecar", "SBBPt", "controller", "qsim", "transit", "transitRouter", "replanning",
		"plans", "network", "vehicles");

	@Test
	void theCommittedGridFilesEqualTheGenerator(@TempDir Path dir) throws IOException {
		CreateCablecarGridExample.writeScenario(dir, GridProfile.ROUTED);
		for (String name : FILES) {
			assertThat(text(dir.resolve(name))).as(name).isEqualTo(text(Path.of("scenarios", "grid", name)));
		}
		Config generated = load(dir.resolve("config.xml"));
		Config committed = load(Path.of("scenarios", "grid", "config.xml"));
		for (String module : CONFIG_MODULES) {
			assertThat(committed.getModules()).as("config.xml has the module %s", module).containsKey(module);
			assertThat(values(committed.getModules().get(module))).as("config.xml, module %s", module)
				.isEqualTo(values(generated.getModules().get(module)));
		}
	}

	private static Config load(Path file) {
		return ConfigUtils.loadConfig(file.toString(), new CablecarConfigGroup(), new SBBTransitConfigGroup());
	}

	/** The parameters of a module and, recursively, of its parameter sets, keyed by their path. */
	private static Map<String, String> values(ConfigGroup group) {
		Map<String, String> values = new TreeMap<>();
		collect(group, "", values);
		return values;
	}

	private static void collect(ConfigGroup group, String path, Map<String, String> values) {
		group.getParams().forEach((name, value) -> values.put(path + name, value));
		for (Map.Entry<String, ? extends Collection<? extends ConfigGroup>> sets : group.getParameterSets().entrySet()) {
			int i = 0;
			for (ConfigGroup set : sets.getValue()) {
				collect(set, path + sets.getKey() + "[" + i++ + "].", values);
			}
		}
	}

	@Test
	void theWrittenConfigLoadsAndValidates(@TempDir Path dir) {
		CreateCablecarGridExample.writeScenario(dir, GridProfile.LEARNING);
		Config config = ConfigUtils.loadConfig(dir.resolve("config.xml").toString(), new CablecarConfigGroup(), new SBBTransitConfigGroup(),
			new SwissRailRaptorConfigGroup());
		assertThat(config.controller().getLastIteration()).isEqualTo(10);
		// what makes the profile learn: capacity constraints in the raptor and replanning that reroutes
		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
		assertThat(config.replanning().getStrategySettings())
			.extracting(StrategySettings::getStrategyName, StrategySettings::getWeight)
			.containsExactlyInAnyOrder(tuple("BestScore", 0.8), tuple("ReRoute", 0.2));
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
