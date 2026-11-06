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
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.testing.AnalysisFiles.stationsRow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.sample.PopulationSample;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.testing.AnalysisFiles.StationRow;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.testcases.MatsimTestUtils;

/**
 * The sample mechanism on the grid (design 11.4): the same queue line, demand and seed at 100 % and at 25 %. At 25 % a keyed quarter of the
 * persons rides, each with three companions, so the station load has to come out the same within the sampling noise.
 */
class GridSampleTest {

	private static final int PERSONS = 2_000;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void aQuarterSampleReproducesTheStationLoad() {
		StationRow full = run("full", 1.0);
		StationRow quarter = run("quarter", 0.25);

		// the demand exceeds the capacity of the line, so a queue builds up: that is what the sample has to reproduce
		assertThat(full.boardings()).isLessThan(PERSONS);
		assertThat(full.maxWaiting()).isGreaterThan(100);
		// boardings include the companions
		assertThat((double) quarter.boardings()).isCloseTo(full.boardings(), within(0.1 * full.boardings()));
		assertThat(quarter.waitMean()).isCloseTo(full.waitMean(), within(Math.max(0.2 * full.waitMean(), 5.0)));
		assertThat((double) quarter.maxWaiting()).isCloseTo(full.maxWaiting(), within(0.2 * full.maxWaiting()));
	}

	/** {@code PERSONS} travelers from A to B, thinned to the share f, on the queue line; the row of station A. */
	private StationRow run(String name, double f) {
		String directory = utils.getOutputDirectory() + name;
		Config config = CreateCablecarGridExample.createConfig(directory, "fixture-6seat-long.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(f);
		config.qsim().setFlowCapFactor(f);
		config.qsim().setStorageCapFactor(f);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", PERSONS, 0.0, 0.0, "fixed_");
		// Poisson-like demand: every person leaves at a uniform time of the first 3,000 s, keyed on the person's number, so the thinned
		// population is a thinning of the same demand (regular arrivals would make the quarter sample lumpier than the full one)
		for (int i = 0; i < PERSONS; i++) {
			Person person = scenario.getPopulation().getPersons().get(Id.createPersonId("fixed_" + i));
			((Activity) person.getSelectedPlan().getPlanElements().getFirst()).setEndTime(KeyedRandomDurationSource.uniform(config.global().getRandomSeed(), "departure|" + i) * 3_000);
		}
		PopulationSample.keep(scenario.getPopulation(), f, config.global().getRandomSeed());
		SimulationRun.run(scenario, new CablecarModule());
		return stationsRow(directory + "/ITERS/it.0/0.cablecar_stations.csv", "A", "AB");
	}
}
