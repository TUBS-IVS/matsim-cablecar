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
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.utils.eventsfilecomparison.ComparisonResult;
import org.matsim.utils.eventsfilecomparison.EventsFileComparator;

/**
 * A1 invariance (spec section 6.3): station times of 0, written out in the file, give the same events and scores as a
 * file without them. The run has door-to-door trips and feeder bus transfers, so the access walks and the transfers
 * into the cable car both take part.
 */
class StationTimeInvarianceTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void zeroStationTimesChangeNoEventOrScore() {
		Run without = run("without", false);
		Run zero = run("zero", true);

		assertThat(zero.cablecarFileText()).contains("accessSeconds=\"0\" egressSeconds=\"0\"");
		assertThat(without.cablecarFileText()).doesNotContain("accessSeconds");
		assertThat(zero.transferPairs()).isZero();
		assertThat(EventsFileComparator.compare(eventsFile(without.output(), 0), eventsFile(zero.output(), 0)))
			.isEqualTo(ComparisonResult.FILES_ARE_EQUAL);
		assertThat(EventsFileComparator.compare(eventsFile(without.output(), 1), eventsFile(zero.output(), 1)))
			.isEqualTo(ComparisonResult.FILES_ARE_EQUAL);
		assertThat(zero.scores()).isEqualTo(without.scores());
	}

	private record Run(String output, String cablecarFileText, int transferPairs, Map<String, Double> scores) {
	}

	private Run run(String name, boolean explicitZeros) {
		String output = utils.getOutputDirectory() + name + "/";
		Config config = CreateCablecarGridExample.createConfig(output, "grid-cablecar.xml");
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		Path file = Path.of(group.getCablecarFile());
		String text = read(file);
		if (explicitZeros) {
			text = text.replaceAll("<station id=\"([A-Z])\"", "<station id=\"$1\" accessSeconds=\"0\" egressSeconds=\"0\"");
			write(file, text);
		}
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		config.global().setRandomSeed(4711);
		config.replanning().clearStrategySettings();
		config.replanning().addStrategySettings(strategy("BestScore", 0.5));
		config.replanning().addStrategySettings(strategy("ReRoute", 0.5));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		Coord a = new Coord(1050, 2000);
		Coord c = new Coord(3900, 3000);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ac_", 30, a, c, Time.parseTime("07:30:00"), 2);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ca_", 30, c, a, Time.parseTime("07:30:00"), 2);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "xfer_", 7, new Coord(1010, 1010), c, Time.parseTime("07:28:00"), 3);
		int pairs = 0;
		var it = scenario.getTransitSchedule().getMinimalTransferTimes().iterator();
		while (it.hasNext()) {
			it.next();
			pairs++;
		}
		SimulationRun.run(scenario, new CablecarModule());
		Map<String, Double> scores = new TreeMap<>();
		for (Person person : scenario.getPopulation().getPersons().values()) {
			scores.put(person.getId().toString(), person.getSelectedPlan().getScore());
		}
		return new Run(output, text, pairs, scores);
	}

	private static String read(Path file) {
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void write(Path file, String text) {
		try {
			Files.writeString(file, text, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static StrategySettings strategy(String name, double weight) {
		StrategySettings settings = new StrategySettings();
		settings.setStrategyName(name);
		settings.setWeight(weight);
		return settings;
	}

	private static String eventsFile(String output, int iteration) {
		return output + "ITERS/it." + iteration + "/" + iteration + ".events.xml.zst";
	}
}
