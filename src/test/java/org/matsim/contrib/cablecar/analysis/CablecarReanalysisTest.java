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
package org.matsim.contrib.cablecar.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.io.CablecarWriter;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.testcases.MatsimTestUtils;

/** K2: the files made from the events files of a grid run equal the live files byte for byte. */
class CablecarReanalysisTest {

	private static final List<String> OVER_ITERATION = List.of("cablecar_stats.csv", "cablecar_station_stats.csv",
			"cablecar_mode_shift.csv");

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void filesFromTheEventsFileEqualTheLiveFiles() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "run", "fixture-6seat.xml");
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 13, 0.0, 0.0, "fixed_");
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), "run");
		// the run does not write the specification yet; the reanalysis reads it as the run's cablecar.xml
		CablecarWriter.write((CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
				run.resolve("cablecar.xml").toString());
		assertThat(Files.list(run.resolve("ITERS/it.1")).map(p -> p.getFileName().toString()))
				.anyMatch(n -> n.startsWith("1.events.xml"));

		Path out = Path.of(utils.getOutputDirectory(), "re");
		CablecarReanalysis.reanalyse(run, List.of(0, 1), out);

		int compared = 0;
		for (String name : OVER_ITERATION) {
			assertSameBytes(run.resolve(name), out.resolve(name));
			compared++;
		}
		for (int it = 0; it <= 1; it++) {
			Path live = run.resolve("ITERS/it." + it);
			try (Stream<Path> files = Files.list(live)) {
				List<Path> csvAndJson = files.filter(p -> p.getFileName().toString().contains("cablecar_"))
						.filter(p -> !p.getFileName().toString().endsWith(".png")).toList();
				assertThat(csvAndJson).hasSizeGreaterThanOrEqualTo(10);
				for (Path file : csvAndJson) {
					assertSameBytes(file, out.resolve("it." + it).resolve(file.getFileName()));
					compared++;
				}
			}
		}
		assertThat(compared).isGreaterThanOrEqualTo(23);
	}

	private static void assertSameBytes(Path live, Path reanalysed) throws IOException {
		assertThat(reanalysed).as("re-analysed " + live.getFileName()).exists();
		assertThat(Files.mismatch(live, reanalysed)).as("first differing byte of " + live.getFileName()).isEqualTo(-1L);
	}
}
