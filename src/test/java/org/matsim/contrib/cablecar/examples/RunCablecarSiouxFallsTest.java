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
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;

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
			false, yaml.toString(), null, tmp.resolve("out").toString(), null, 0, List.of(), null));

		assertThat(config.scoring().getModes().get("car").getConstant()).isEqualTo(-0.19211930109292855);
		assertThat(config.scoring().getModes().get("pt").getConstant()).isEqualTo(-0.04074454530231969);
		assertThat(config.scoring().getModes().get("walk").getConstant()).isEqualTo(0.0);
	}

	@Test
	void noCablecarSkipsTheSupplyAndTheModule() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			true, null, null, tmp.resolve("out").toString(), null, 0, List.of(), null));
		config.plans().setInputFile(null);
		Scenario scenario = RunCablecarSiouxFalls.loadScenario(config, true, null);

		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
	}

	@Test
	void configOverridesApply() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			false, null, null, tmp.resolve("out").toString(), null, 0,
			List.of("--config:global.numberOfThreads=8", "--config:qsim.numberOfThreads=1"), null));

		assertThat(config.global().getNumberOfThreads()).isEqualTo(8);
		assertThat(config.qsim().getNumberOfThreads()).isEqualTo(1);
	}

	/** Item 8: the runner's output settings are defaults below the config file; a value the file sets wins. */
	@Test
	void theConfigFileWinsOverTheRunnersOutputSettings() throws IOException {
		Path file = tmp.resolve("own-config.xml");
		Files.writeString(file, String.join("\n", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
			"<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">", "<config>",
			"\t<module name=\"controller\">", "\t\t<param name=\"writeEventsInterval\" value=\"7\" />",
			"\t\t<param name=\"compressionType\" value=\"zst\" />",
			"\t\t<param name=\"overwriteFiles\" value=\"failIfDirectoryExists\" />", "\t</module>",
			"\t<module name=\"cablecar\">", "\t\t<param name=\"writeAnalysisInterval\" value=\"3\" />", "\t</module>", "</config>", ""));
		Config own = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(file.toString(), null, false, null, null,
			tmp.resolve("out").toString(), null, 2, List.of(), null));

		assertThat(own.controller().getWriteEventsInterval()).isEqualTo(7);
		assertThat(own.controller().getCompressionType()).isEqualTo(CompressionType.zst);
		assertThat(own.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.failIfDirectoryExists);
		assertThat(ConfigUtils.addOrGetModule(own, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(3);
		// what the file leaves out, the runner sets
		assertThat(own.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(own.controller().getLastIteration()).isEqualTo(2);
		assertThat(own.getContext().toString()).endsWith("own-config.xml");

		Config siouxFalls = RunCablecarSiouxFalls.createConfig(tmp.resolve("out").toString(), 0);
		assertThat(siouxFalls.controller().getWriteEventsInterval()).isEqualTo(50);
		assertThat(siouxFalls.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(ConfigUtils.addOrGetModule(siouxFalls, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(10);
		assertThat(siouxFalls.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.deleteDirectoryIfExists);
		assertThat(siouxFalls.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
	}

	@Test
	void outputIsGzipAndPrefixedByTheRunId() {
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(RunCablecarSiouxFalls.CONFIG.toString(), null,
			false, null, "plans.xml.gz", tmp.resolve("out").toString(), "007", 3, List.of(), null));

		assertThat(config.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
		assertThat(config.controller().getRunId()).isEqualTo("007");
		assertThat(config.plans().getInputFile()).isEqualTo("plans.xml.gz");
		assertThat(config.controller().getLastIteration()).isEqualTo(3);
	}

	@Test
	void theCapacityLearningOverrideReachesTheRaptorModule() {
		RunCablecarSiouxFalls.Options options = RunCablecarSiouxFalls.parse(new String[] {"run", "--config", "scenarios/siouxfalls/config.xml",
			"--output", "o", "--iterations", "1", "--config:swissRailRaptor.useCapacityConstraints=true"});

		Config config = RunCablecarSiouxFalls.createConfig(options);

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
	}

	@Test
	void parseReadsTheVectorOfThePtoptTool() {
		RunCablecarSiouxFalls.Options options = RunCablecarSiouxFalls.parse(new String[] {"run", "--config", "scenarios/siouxfalls/config.xml",
			"--yaml", "params/run7.yaml", "--output", "runs/007", "--runId", "007", "--iterations", "500",
			"--config:global.numberOfThreads=8", "--config:qsim.numberOfThreads=1", "--config:plans.inputPlansFile=runs/006/006.output_plans.xml.gz"});

		assertThat(options.configFile()).isEqualTo("scenarios/siouxfalls/config.xml");
		assertThat(options.yaml()).isEqualTo(Path.of("params/run7.yaml").toAbsolutePath().toString());
		assertThat(options.output()).isEqualTo("runs/007");
		assertThat(options.runId()).isEqualTo("007");
		assertThat(options.iterations()).isEqualTo(500);
		assertThat(options.noCablecar()).isFalse();
		assertThat(options.overrides()).containsExactly("--config:global.numberOfThreads=8", "--config:qsim.numberOfThreads=1",
			"--config:plans.inputPlansFile=runs/006/006.output_plans.xml.gz");
	}

	@Test
	void runIsIgnoredOnlyAtIndexZero() {
		assertThat(RunCablecarSiouxFalls.parse(new String[] {"run", "--output", "o", "--iterations", "1"}).output()).isEqualTo("o");
		assertThatThrownBy(() -> RunCablecarSiouxFalls.parse(new String[] {"--output", "o", "run", "--iterations", "1"}))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown argument run");
	}

	@Test
	void cablecarAndNoCablecarExcludeEachOther() {
		assertThatThrownBy(() -> RunCablecarSiouxFalls.parse(new String[] {"--cablecar", "c.xml", "--no-cablecar", "--output", "o", "--iterations", "1"}))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exclude each other");
	}

	@Test
	void relativePlansYamlAndCablecarPathsBecomeAbsolute() {
		RunCablecarSiouxFalls.Options options = RunCablecarSiouxFalls.parse(new String[] {"--plans", "p/plans.xml.gz", "--yaml", "y.yaml",
			"--cablecar", "c.xml", "--output", "o", "--iterations", "1"});

		assertThat(Path.of(options.plans())).isAbsolute().isEqualTo(Path.of("p/plans.xml.gz").toAbsolutePath());
		assertThat(Path.of(options.yaml())).isAbsolute();
		assertThat(Path.of(options.cablecarFile())).isAbsolute();
		Config config = RunCablecarSiouxFalls.createConfig(new RunCablecarSiouxFalls.Options(options.configFile(), options.cablecarFile(), false,
			null, options.plans(), "o", null, 1, List.of(), null));
		assertThat(Path.of(config.plans().getInputFile())).isAbsolute();
	}

	@Test
	void cablecarOptionReplacesTheFileOfTheConfigAndTheUsageNamesIt() {
		assertThat(RunCablecarSiouxFalls.USAGE).contains("--cablecar <file>");
		RunCablecarSiouxFalls.Options options = RunCablecarSiouxFalls.parse(new String[] {"--cablecar", "scenarios/siouxfalls/cablecar-6seat.xml",
			"--output", "o", "--iterations", "0"});

		Config config = RunCablecarSiouxFalls.createConfig(options);

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile())
			.isEqualTo(Path.of("scenarios/siouxfalls/cablecar-6seat.xml").toAbsolutePath().toString());
		assertThat(RunCablecarSiouxFalls.parse(new String[] {"--output", "o", "--iterations", "0"}).cablecarFile()).isNull();
	}

	@Test
	void noCablecarKeepsTheFare() {
		Config config = RunCablecarSiouxFalls.createConfig(RunCablecarSiouxFalls.parse(new String[] {"--no-cablecar", "--output", "o", "--iterations", "0"}));

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getFareParameters().getFare()).isEqualTo(1.5);
	}

	private static final List<String> BASE = List.of("--output", "o", "--iterations", "0");

	private static RunCablecarSiouxFalls.Options options(String... extra) {
		List<String> args = new java.util.ArrayList<>(List.of(extra));
		args.addAll(BASE);
		return RunCablecarSiouxFalls.parse(args.toArray(new String[0]));
	}

	private static java.util.Set<String> keptIds(Scenario scenario) {
		return scenario.getPopulation().getPersons().keySet().stream().map(Object::toString).collect(java.util.stream.Collectors.toSet());
	}

	@Test
	void theSampleKeepsAboutTheShareOfPersonsAndIsDeterministic() {
		RunCablecarSiouxFalls.Options options = options("--no-cablecar", "--sample", "0.1");
		assertThat(options.sample()).isEqualTo(0.1);
		Config config = RunCablecarSiouxFalls.createConfig(options);
		Scenario first = RunCablecarSiouxFalls.loadScenario(config, true, options.sample());
		Scenario second = RunCablecarSiouxFalls.loadScenario(RunCablecarSiouxFalls.createConfig(options), true, options.sample());
		Scenario all = RunCablecarSiouxFalls.loadScenario(RunCablecarSiouxFalls.createConfig(options("--no-cablecar")), true, null);

		assertThat(all.getPopulation().getPersons()).hasSize(84_110);
		assertThat(first.getPopulation().getPersons().size()).isBetween(8_411 - 100, 8_411 + 100);
		assertThat(keptIds(first)).isEqualTo(keptIds(second)).isSubsetOf(keptIds(all));
	}

	@Test
	void theDrawIsIndependentOfThePopulationOrder() {
		org.matsim.api.core.v01.population.Population forward = org.matsim.core.population.PopulationUtils.createPopulation(ConfigUtils.createConfig());
		org.matsim.api.core.v01.population.Population backward = org.matsim.core.population.PopulationUtils.createPopulation(ConfigUtils.createConfig());
		for (int i = 0; i < 2_000; i++) {
			forward.addPerson(forward.getFactory().createPerson(org.matsim.api.core.v01.Id.createPersonId("p" + i)));
			backward.addPerson(backward.getFactory().createPerson(org.matsim.api.core.v01.Id.createPersonId("p" + (1_999 - i))));
		}
		RunCablecarSiouxFalls.keepSample(forward, 0.25, 4711L);
		RunCablecarSiouxFalls.keepSample(backward, 0.25, 4711L);

		assertThat(forward.getPersons().keySet()).isEqualTo(backward.getPersons().keySet());
		assertThat(forward.getPersons().size()).isBetween(400, 600);
	}

	@Test
	void busCapacitiesAreScaled() {
		RunCablecarSiouxFalls.Options options = options("--sample", "0.1");
		Config config = RunCablecarSiouxFalls.createConfig(options);
		config.plans().setInputFile(null);
		Scenario scaled = RunCablecarSiouxFalls.loadScenario(config, false, 0.1);
		Config plainConfig = RunCablecarSiouxFalls.createConfig(options());
		plainConfig.plans().setInputFile(null);
		Scenario plain = RunCablecarSiouxFalls.loadScenario(plainConfig, false, null);

		org.matsim.vehicles.VehicleType bus = scaled.getTransitVehicles().getVehicleTypes().get(
			org.matsim.api.core.v01.Id.create("Bus MAN NL323F", org.matsim.vehicles.VehicleType.class));
		assertThat(bus.getCapacity().getSeats()).isEqualTo(4);
		assertThat(bus.getCapacity().getStandingRoom()).isEqualTo(5);
		// the cable car types keep the real cabin capacity
		assertThat(plain.getTransitVehicles().getVehicleTypes().keySet()).hasSizeGreaterThan(1);
		for (org.matsim.vehicles.VehicleType type : plain.getTransitVehicles().getVehicleTypes().values()) {
			if (!type.getId().toString().equals("Bus MAN NL323F")) {
				org.matsim.vehicles.VehicleType other = scaled.getTransitVehicles().getVehicleTypes().get(type.getId());
				assertThat(other.getCapacity().getSeats()).isEqualTo(type.getCapacity().getSeats());
				assertThat(other.getCapacity().getStandingRoom()).isEqualTo(type.getCapacity().getStandingRoom());
			}
		}
	}

	@Test
	void aSampleSetsTheFactorsAndSwitchesCapacityLearningOff() {
		Config config = RunCablecarSiouxFalls.createConfig(options("--sample", "0.1", "--config:swissRailRaptor.useCapacityConstraints=false"));
		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.1);
		assertThat(config.qsim().getStorageCapFactor()).isEqualTo(0.1);
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.1);

		// no override: the sample alone turns capacity learning off and the validator has nothing to say
		Config plain = RunCablecarSiouxFalls.createConfig(options("--sample", "0.1"));
		assertThat(ConfigUtils.addOrGetModule(plain, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isFalse();
		assertThat(CablecarScenarioValidator.validateConfig(plain)).extracting(ValidationProblem::code).doesNotContain(Code.SAMPLE_SIZE);
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(plain)).isEmpty();
	}

	@Test
	void anExplicitCapacityLearningStaysAndTheValidatorRefusesIt() {
		Config config = RunCablecarSiouxFalls.createConfig(options("--sample", "0.1", "--config:swissRailRaptor.useCapacityConstraints=true"));

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
		assertThat(CablecarScenarioValidator.validateConfig(config)).extracting(ValidationProblem::code).contains(Code.SAMPLE_SIZE);
	}

	@Test
	void aSampleWorksWithoutACableCarAndRejectsValuesOutOfRange() {
		RunCablecarSiouxFalls.Options options = options("--no-cablecar", "--sample", "0.5");
		Config config = RunCablecarSiouxFalls.createConfig(options);
		config.plans().setInputFile(null);
		Scenario scenario = RunCablecarSiouxFalls.loadScenario(config, true, options.sample());

		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.5);
		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
		assertThat(scenario.getTransitVehicles().getVehicleTypes().values()).allSatisfy(t -> assertThat(t.getId().toString()).doesNotStartWith("cc"));
		for (String bad : List.of("0", "0.0005", "1.5", "-1")) {
			assertThatThrownBy(() -> options("--sample", bad)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--sample");
		}
		assertThat(RunCablecarSiouxFalls.USAGE).contains("--sample <f>");
	}
}
