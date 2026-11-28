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

package org.matsim.contrib.cablecar.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Population;
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.examples.RunCablecar;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.vehicles.VehicleType;

/**
 * The population sample on the grid of {@link CreateCablecarGridExample}: 100 routed travelers, the bus type {@code bus} and the
 * pt-tutorial train type {@code 1}, both with 50 seats and 30 standing room. The scenario is built in the order of the runner: sample
 * and vehicle types first, then the cable car supply.
 */
class PopulationSampleTest {

	private static final int PERSONS = 100;
	private static final Id<VehicleType> BUS = Id.create("bus", VehicleType.class);
	private static final Id<VehicleType> TRAIN = Id.create("1", VehicleType.class);

	@TempDir
	Path tmp;

	private Config config(String name) {
		return CreateCablecarGridExample.createConfig(tmp.resolve(name).toString(), "grid-cablecar.xml");
	}

	/** The grid with {@link #PERSONS} routed travelers from A to C; with a sample f the persons and vehicle types as the runner draws them. */
	private Scenario scenario(String name, Double f, boolean noCablecar) {
		Config config = config(name);
		if (f != null) {
			PopulationSample.apply(config, f, noCablecar);
		}
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "routed_", PERSONS, new Coord(1050, 2010), new Coord(3900, 3010),
			6 * 3600, 4.0);
		if (f != null) {
			PopulationSample.keep(scenario.getPopulation(), f, config.global().getRandomSeed());
			PopulationSample.scaleVehicleTypes(scenario, f);
		}
		if (!noCablecar) {
			CablecarSupplyBuilder.addCablecars(scenario);
		}
		return scenario;
	}

	private static Set<String> keptIds(Scenario scenario) {
		return scenario.getPopulation().getPersons().keySet().stream().map(Object::toString).collect(Collectors.toSet());
	}

	@Test
	void theSampleKeepsAboutTheShareOfPersonsAndIsDeterministic() {
		Set<String> first = keptIds(scenario("first", 0.1, true));
		Set<String> second = keptIds(scenario("second", 0.1, true));
		Set<String> all = keptIds(scenario("all", null, true));

		assertThat(all).hasSize(PERSONS);
		// 10 expected, binomial standard deviation 3
		assertThat(first.size()).isBetween(10 - 6, 10 + 6);
		assertThat(first).isEqualTo(second).isSubsetOf(all);
	}

	@Test
	void theDrawIsIndependentOfThePopulationOrder() {
		Population forward = PopulationUtils.createPopulation(ConfigUtils.createConfig());
		Population backward = PopulationUtils.createPopulation(ConfigUtils.createConfig());
		for (int i = 0; i < 2_000; i++) {
			forward.addPerson(forward.getFactory().createPerson(Id.createPersonId("p" + i)));
			backward.addPerson(backward.getFactory().createPerson(Id.createPersonId("p" + (1_999 - i))));
		}
		PopulationSample.keep(forward, 0.25, 4711L);
		PopulationSample.keep(backward, 0.25, 4711L);

		assertThat(forward.getPersons().keySet()).isEqualTo(backward.getPersons().keySet());
		assertThat(forward.getPersons().size()).isBetween(400, 600);
	}

	@Test
	void busCapacitiesAreScaled() {
		Scenario scaled = scenario("scaled", 0.1, false);
		Scenario plain = scenario("plain", null, false);

		for (Id<VehicleType> id : List.of(BUS, TRAIN)) {
			VehicleType type = scaled.getTransitVehicles().getVehicleTypes().get(id);
			assertThat(type.getCapacity().getSeats()).as(id.toString()).isEqualTo(5);
			assertThat(type.getCapacity().getStandingRoom()).as(id.toString()).isEqualTo(3);
		}
		// the cable car types keep the real cabin capacity
		List<VehicleType> cabins = plain.getTransitVehicles().getVehicleTypes().values().stream()
			.filter(t -> t.getId().toString().startsWith(CablecarIds.PREFIX)).toList();
		assertThat(cabins).isNotEmpty();
		for (VehicleType type : cabins) {
			VehicleType other = scaled.getTransitVehicles().getVehicleTypes().get(type.getId());
			assertThat(other.getCapacity().getSeats()).isEqualTo(type.getCapacity().getSeats());
			assertThat(other.getCapacity().getStandingRoom()).isEqualTo(type.getCapacity().getStandingRoom());
		}
	}

	@Test
	void aSampleSetsTheFactorsAndSwitchesCapacityLearningOff() {
		Config config = config("factors");
		PopulationSample.apply(config, 0.1, false);
		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.1);
		assertThat(config.qsim().getStorageCapFactor()).isEqualTo(0.1);
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.1);

		// capacity learning on: the sample alone turns it off and the validator has nothing to say
		Config plain = config("learning");
		ConfigUtils.addOrGetModule(plain, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
		PopulationSample.apply(plain, 0.1, false);
		assertThat(ConfigUtils.addOrGetModule(plain, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isFalse();
		assertThat(CablecarScenarioValidator.validateConfig(plain)).extracting(ValidationProblem::code).doesNotContain(Code.SAMPLE_SIZE);
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(plain)).isEmpty();
	}

	@Test
	void anExplicitCapacityLearningStaysAndTheValidatorRefusesIt() {
		Config config = config("explicit");
		PopulationSample.apply(config, 0.1, false);
		// what a --config:swissRailRaptor.useCapacityConstraints=true override does after the sample
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
		assertThat(CablecarScenarioValidator.validateConfig(config)).extracting(ValidationProblem::code).contains(Code.SAMPLE_SIZE);
	}

	@Test
	void aSampleWorksWithoutACableCarAndRejectsValuesOutOfRange() {
		Scenario scenario = scenario("without", 0.5, true);

		assertThat(scenario.getConfig().qsim().getFlowCapFactor()).isEqualTo(0.5);
		assertThat(ConfigUtils.addOrGetModule(scenario.getConfig(), CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.5);
		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
		assertThat(scenario.getTransitVehicles().getVehicleTypes().values())
			.allSatisfy(t -> assertThat(t.getId().toString()).doesNotStartWith(CablecarIds.PREFIX));
		// the runner checks the range before it draws
		Path output = tmp.resolve("must-not-exist");
		for (String bad : List.of("0", "0.0005", "1.5", "-1")) {
			assertThatThrownBy(() -> MATSimApplication.execute(RunCablecar.class, "run", "--config", "scenarios/grid/config.xml",
				"--output", output.toString(), "--iterations", "0", "--sample", bad))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--sample");
		}
		assertThat(Files.exists(output)).isFalse();
	}
}
