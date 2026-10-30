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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;

class RunCablecarSiouxFallsTest {

	@TempDir
	Path tmp;

	@Test
	void helpPrintsTheUsageAndDoesNotRun() throws Exception {
		Path output = tmp.resolve("must-not-exist");
		PrintStream original = System.out;
		ByteArrayOutputStream captured = new ByteArrayOutputStream();
		System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
		try {
			RunCablecarSiouxFalls.main(new String[] {"--help", "--output", output.toString(), "--iterations", "0"});
		} finally {
			System.setOut(original);
		}
		String text = captured.toString(StandardCharsets.UTF_8);
		assertThat(text).contains("--config").contains("--output").contains("--iterations");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void unknownArgumentFailsWithTheUsageAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		assertThatThrownBy(() -> RunCablecarSiouxFalls.main(new String[] {"--bogus", "--output", output.toString()}))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown argument --bogus")
			.hasMessageContaining("--output");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void yamlSetsTheModeConstants() throws Exception {
		Path yaml = tmp.resolve("run7.yaml");
		Files.writeString(yaml, String.join("\n",
			"scoring:",
			"  scoringParameters:",
			"  - modeParams:",
			"    - mode: car",
			"      constant: -0.19211930109292855",
			"    - mode: pt",
			"      constant: -0.04074454530231969",
			"    - mode: walk",
			"      constant: 0.0", ""));
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			false, yaml.toString(), null, tmp.resolve("out").toString(), null, 0, List.of()));

		assertThat(config.scoring().getModes().get("car").getConstant()).isEqualTo(-0.19211930109292855);
		assertThat(config.scoring().getModes().get("pt").getConstant()).isEqualTo(-0.04074454530231969);
		assertThat(config.scoring().getModes().get("walk").getConstant()).isEqualTo(0.0);
	}

	@Test
	void noCablecarSkipsTheSupplyAndTheModule() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			true, null, null, tmp.resolve("out").toString(), null, 0, List.of()));
		config.plans().setInputFile(null);
		Scenario scenario = RunCablecarSiouxFalls.loadScenario(config, true);

		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
	}

	@Test
	void configOverridesApply() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			false, null, null, tmp.resolve("out").toString(), null, 0,
			List.of("--config:global.numberOfThreads=8", "--config:qsim.numberOfThreads=1")));

		assertThat(config.global().getNumberOfThreads()).isEqualTo(8);
		assertThat(config.qsim().getNumberOfThreads()).isEqualTo(1);
	}

	@Test
	void outputIsGzipAndPrefixedByTheRunId() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			false, null, "plans.xml.gz", tmp.resolve("out").toString(), "007", 3, List.of()));

		assertThat(config.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
		assertThat(config.controller().getRunId()).isEqualTo("007");
		assertThat(config.plans().getInputFile()).isEqualTo("plans.xml.gz");
		assertThat(config.controller().getLastIteration()).isEqualTo(3);
	}
}
