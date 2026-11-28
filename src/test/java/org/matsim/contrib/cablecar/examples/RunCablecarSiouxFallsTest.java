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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Population;
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModel;
import org.matsim.contrib.cablecar.costs.CostParametersReader;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.vehicles.VehicleType;

/**
 * The command line of the MATSimApplication runner. Most tests go through {@link RunCablecarSiouxFallsProbe}, which runs the whole setup
 * of {@code MATSimApplication} and stops before the simulation.
 */
class RunCablecarSiouxFallsTest {

	private static final String SIOUX_FALLS = RunCablecarSiouxFalls.CONFIG.toString();

	@TempDir
	Path tmp;

	/** The {@code run} command, the required options and {@code extra}. */
	private static String[] args(String... extra) {
		List<String> args = new ArrayList<>(List.of("run", "--output", "o", "--iterations", "0"));
		args.addAll(List.of(extra));
		return args.toArray(new String[0]);
	}

	private static Config config(String... extra) {
		return RunCablecarSiouxFallsProbe.config(args(extra));
	}

	@Test
	void helpPrintsTheOptionsAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		PrintStream original = System.out;
		ByteArrayOutputStream captured = new ByteArrayOutputStream();
		System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
		int code;
		try {
			code = MATSimApplication.execute(RunCablecarSiouxFalls.class, "--help", "--output", output.toString(), "--iterations", "0");
		} finally {
			System.setOut(original);
		}
		String text = captured.toString(StandardCharsets.UTF_8);
		assertThat(code).isZero();
		assertThat(text).contains("--config", "--output", "--iterations", "--cablecar", "--no-cablecar", "--yaml", "--plans", "--runId",
			"--sample", "--config:", "run", "--output and --iterations are required", "deleteDirectoryIfExists", "writeAnalysisInterval");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void unknownArgumentFailsAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		assertThatThrownBy(() -> RunCablecarSiouxFalls.main(new String[] {"--bogus", "--output", output.toString(), "--iterations", "0"}))
			.isInstanceOf(RuntimeException.class)
			.hasMessageContaining("Unknown arguments")
			.hasMessageContaining("--bogus");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void outputAndIterationsAreRequired() {
		assertThatThrownBy(() -> RunCablecarSiouxFallsProbe.config("run", "--iterations", "0"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--output");
		assertThatThrownBy(() -> RunCablecarSiouxFallsProbe.config("run", "--output", "o"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--iterations");
	}

	@Test
	void theDefaultConfigIsSiouxFallsWithWhatTheCableCarNeeds() {
		Config config = config();

		assertThat(config.getContext().toString()).endsWith("scenarios/siouxfalls/config.xml");
		assertThat(config.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.SwissRailRaptor);
		assertThat(ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).getDeterministicServiceModes()).containsExactly("cablecar");
		assertThat(config.getModules().get(CablecarConfigGroup.GROUP_NAME)).isInstanceOf(CablecarConfigGroup.class);
		assertThat(config.getModules().get(SwissRailRaptorConfigGroup.GROUP)).isInstanceOf(SwissRailRaptorConfigGroup.class);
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
		Config config = config("--yaml", yaml.toString());

		assertThat(config.scoring().getModes().get("car").getConstant()).isEqualTo(-0.19211930109292855);
		assertThat(config.scoring().getModes().get("pt").getConstant()).isEqualTo(-0.04074454530231969);
		assertThat(config.scoring().getModes().get("walk").getConstant()).isEqualTo(0.0);
	}

	@Test
	void noCablecarSkipsTheSupply() {
		Scenario scenario = RunCablecarSiouxFallsProbe.scenario(false, args("--no-cablecar"));

		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
	}

	@Test
	void theCableCarSupplyIsAdded() {
		Scenario scenario = RunCablecarSiouxFallsProbe.scenario(false, args());

		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNotNull();
	}

	@Test
	void configOverridesApply() {
		Config config = config("--config:global.numberOfThreads=8", "--config:qsim.numberOfThreads=1");

		assertThat(config.global().getNumberOfThreads()).isEqualTo(8);
		assertThat(config.qsim().getNumberOfThreads()).isEqualTo(1);
	}

	/** The runner adds {@code cablecar} to the service modes of the file and keeps a routing algorithm the file names; the log says so. */
	@Test
	void theRunnerExtendsTheServiceModesOfTheFileAndKeepsItsRoutingAlgorithm() throws IOException {
		Path file = tmp.resolve("sbb-config.xml");
		Files.writeString(file, String.join("\n", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
			"<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">", "<config>",
			"\t<module name=\"SBBPt\">", "\t\t<param name=\"deterministicServiceModes\" value=\"rail\" />", "\t</module>",
			"\t<module name=\"transit\">", "\t\t<param name=\"routingAlgorithmType\" value=\"SwissRailRaptor\" />", "\t</module>",
			"</config>", ""));
		List<String> messages = new ArrayList<>();
		Config own;
		try (InfoCapture capture = new InfoCapture(messages)) {
			own = RunCablecarSiouxFallsProbe.config("run", "--config", file.toString(), "--output", tmp.resolve("out").toString(),
				"--iterations", "0");
		}

		assertThat(ConfigUtils.addOrGetModule(own, SBBTransitConfigGroup.class).getDeterministicServiceModes())
			.containsExactlyInAnyOrder("rail", "cablecar");
		assertThat(own.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.SwissRailRaptor);
		assertThat(messages).anySatisfy(m -> assertThat(m).contains("deterministic service modes").contains("rail"));
		assertThat(messages).noneMatch(m -> m.contains("routingAlgorithmType"));

		// a file that names another routing algorithm keeps it, with a warning
		Path dijkstra = tmp.resolve("dijkstra-config.xml");
		Files.writeString(dijkstra, Files.readString(file).replace("SwissRailRaptor", "DijkstraBased"));
		messages.clear();
		try (InfoCapture capture = new InfoCapture(messages)) {
			own = RunCablecarSiouxFallsProbe.config("run", "--config", dijkstra.toString(), "--output", tmp.resolve("out").toString(),
				"--iterations", "0");
		}
		assertThat(own.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.DijkstraBased);
		assertThat(messages).anySatisfy(m -> assertThat(m).contains("routingAlgorithmType").contains("DijkstraBased"));

		// a file that lists no service mode: only cablecar, and nothing to log about the list
		messages.clear();
		try (InfoCapture capture = new InfoCapture(messages)) {
			config();
		}
		assertThat(messages).noneMatch(m -> m.contains("deterministic service modes"));
	}

	/** Collects the INFO messages that {@link RunCablecarSiouxFalls} logs. */
	private static final class InfoCapture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

		InfoCapture(List<String> messages) {
			super("runnerInfoCapture", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			context.getConfiguration().addAppender(this);
			context.getConfiguration().getLoggerConfig(RunCablecarSiouxFalls.class.getName()).addAppender(this, Level.INFO, null);
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			context.getConfiguration().getLoggerConfig(RunCablecarSiouxFalls.class.getName()).removeAppender(getName());
			context.updateLoggers();
			stop();
		}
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
		Config own = RunCablecarSiouxFallsProbe.config("run", "--config", file.toString(), "--output", tmp.resolve("out").toString(),
			"--iterations", "2");

		assertThat(own.controller().getWriteEventsInterval()).isEqualTo(7);
		assertThat(own.controller().getCompressionType()).isEqualTo(CompressionType.zst);
		assertThat(own.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.failIfDirectoryExists);
		assertThat(ConfigUtils.addOrGetModule(own, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(3);
		// what the file leaves out, the runner sets
		assertThat(own.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(own.controller().getLastIteration()).isEqualTo(2);
		assertThat(own.getContext().toString()).endsWith("own-config.xml");

		Config siouxFalls = config();
		assertThat(siouxFalls.controller().getWriteEventsInterval()).isEqualTo(50);
		assertThat(siouxFalls.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(ConfigUtils.addOrGetModule(siouxFalls, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(10);
		assertThat(siouxFalls.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.deleteDirectoryIfExists);
		assertThat(siouxFalls.controller().getCompressionType()).isEqualTo(CompressionType.gzip);

		// the static helper of the input tests builds the same config
		Config helper = RunCablecarSiouxFalls.createConfig(tmp.resolve("out").toString(), 0);
		assertThat(helper.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
		assertThat(helper.controller().getOutputDirectory()).isEqualTo(tmp.resolve("out").toString());
		assertThat(helper.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.SwissRailRaptor);
	}

	@Test
	void outputIsGzipAndPrefixedByTheRunId() {
		Config config = RunCablecarSiouxFallsProbe.config("run", "--plans", "plans.xml.gz", "--output", "out", "--runId", "007",
			"--iterations", "3");

		assertThat(config.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
		assertThat(config.controller().getRunId()).isEqualTo("007");
		assertThat(config.controller().getOutputDirectory()).isEqualTo("out");
		assertThat(config.plans().getInputFile()).isEqualTo(Path.of("plans.xml.gz").toAbsolutePath().toString());
		assertThat(config.controller().getLastIteration()).isEqualTo(3);
	}

	@Test
	void theCapacityLearningOverrideReachesTheRaptorModule() {
		Config config = config("--config:swissRailRaptor.useCapacityConstraints=true");

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
	}

	/** The command line of scripts/calibration/calibrate.py (runner_command, calibration_arguments), with both forms of the plans. */
	@Test
	void theCommandLineOfTheCalibrationToolWorks() throws IOException {
		Path yaml = tmp.resolve("params").resolve("run7.yaml");
		Files.createDirectories(yaml.getParent());
		Files.writeString(yaml, String.join("\n", "scoring:", "  scoringParameters:", "  - modeParams:", "    - mode: car",
			"      constant: -0.25", "    - mode: pt", "      constant: 0.5", "    - mode: walk", "      constant: 0.0", ""));
		Path out = tmp.resolve("runs").resolve("007").toAbsolutePath();
		Path plans = tmp.resolve("runs").resolve("006").resolve("006.output_plans.xml.gz").toAbsolutePath();
		List<String> command = List.of("run", "--no-cablecar", "--config", SIOUX_FALLS, "--yaml", yaml.toAbsolutePath().toString(),
			"--output", out.toString(), "--runId", "007", "--iterations", "500", "--config:global.numberOfThreads=8",
			"--config:qsim.numberOfThreads=1", "--config:swissRailRaptor.useCapacityConstraints=true");

		List<String> withPlans = new ArrayList<>(command);
		withPlans.addAll(List.of("--plans", plans.toString()));
		List<String> withOverride = new ArrayList<>(command);
		withOverride.add("--config:plans.inputPlansFile=" + plans);
		for (List<String> line : List.of(withPlans, withOverride)) {
			Config config = RunCablecarSiouxFallsProbe.config(line.toArray(new String[0]));

			assertThat(config.scoring().getModes().get("car").getConstant()).as(line.toString()).isEqualTo(-0.25);
			assertThat(config.scoring().getModes().get("pt").getConstant()).isEqualTo(0.5);
			assertThat(config.controller().getOutputDirectory()).isEqualTo(out.toString());
			assertThat(config.controller().getRunId()).isEqualTo("007");
			assertThat(config.controller().getLastIteration()).isEqualTo(500);
			assertThat(config.global().getNumberOfThreads()).isEqualTo(8);
			assertThat(config.qsim().getNumberOfThreads()).isEqualTo(1);
			assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
			assertThat(Path.of(config.plans().getInputFile())).isEqualTo(plans);
			// the base run keeps the fare
			assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getFareParameters().getFare()).isEqualTo(1.5);
		}
	}

	@Test
	void cablecarAndNoCablecarExcludeEachOther() {
		assertThatThrownBy(() -> config("--cablecar", "c.xml", "--no-cablecar"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exclude each other");
	}

	@Test
	void relativePlansAndCablecarPathsBecomeAbsolute() {
		Config config = config("--plans", "p/plans.xml.gz", "--cablecar", "c.xml");

		assertThat(Path.of(config.plans().getInputFile())).isAbsolute().isEqualTo(Path.of("p/plans.xml.gz").toAbsolutePath());
		assertThat(Path.of(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile())).isAbsolute()
			.isEqualTo(Path.of("c.xml").toAbsolutePath());
	}

	@Test
	void cablecarOptionReplacesTheFileOfTheConfig() {
		Config config = config("--cablecar", "scenarios/siouxfalls/cablecar-6seat.xml");

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile())
			.isEqualTo(Path.of("scenarios/siouxfalls/cablecar-6seat.xml").toAbsolutePath().toString());
		assertThat(ConfigUtils.addOrGetModule(config(), CablecarConfigGroup.class).getCablecarFile()).isEqualTo("cablecar.xml");
	}

	@Test
	void noCablecarKeepsTheFare() {
		Config config = config("--no-cablecar");

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getFareParameters().getFare()).isEqualTo(1.5);
	}

	private static Set<String> keptIds(Scenario scenario) {
		return scenario.getPopulation().getPersons().keySet().stream().map(Object::toString).collect(Collectors.toSet());
	}

	@Test
	void theSampleKeepsAboutTheShareOfPersonsAndIsDeterministic() {
		Set<String> first = keptIds(RunCablecarSiouxFallsProbe.scenario(true, args("--no-cablecar", "--sample", "0.1")));
		Set<String> second = keptIds(RunCablecarSiouxFallsProbe.scenario(true, args("--no-cablecar", "--sample", "0.1")));
		Set<String> all = keptIds(RunCablecarSiouxFallsProbe.scenario(true, args("--no-cablecar")));

		assertThat(all).hasSize(84_110);
		assertThat(first.size()).isBetween(8_411 - 100, 8_411 + 100);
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
		RunCablecarSiouxFalls.keepSample(forward, 0.25, 4711L);
		RunCablecarSiouxFalls.keepSample(backward, 0.25, 4711L);

		assertThat(forward.getPersons().keySet()).isEqualTo(backward.getPersons().keySet());
		assertThat(forward.getPersons().size()).isBetween(400, 600);
	}

	@Test
	void busCapacitiesAreScaled() {
		Scenario scaled = RunCablecarSiouxFallsProbe.scenario(false, args("--sample", "0.1"));
		Scenario baseline = RunCablecarSiouxFallsProbe.scenario(false, args("--sample", "0.1", "--no-cablecar"));
		Scenario plain = RunCablecarSiouxFallsProbe.scenario(false, args());

		for (Scenario scenario : List.of(scaled, baseline)) {
			VehicleType bus = scenario.getTransitVehicles().getVehicleTypes().get(Id.create("Bus MAN NL323F", VehicleType.class));
			assertThat(bus.getCapacity().getSeats()).isEqualTo(4);
			assertThat(bus.getCapacity().getStandingRoom()).isEqualTo(5);
			Config config = scenario.getConfig();
			assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.1);
			assertThat(config.qsim().getStorageCapFactor()).isEqualTo(0.1);
			assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.1);
		}
		// the cable car types keep the real cabin capacity
		assertThat(plain.getTransitVehicles().getVehicleTypes().keySet()).hasSizeGreaterThan(1);
		for (VehicleType type : plain.getTransitVehicles().getVehicleTypes().values()) {
			if (!type.getId().toString().equals("Bus MAN NL323F")) {
				VehicleType other = scaled.getTransitVehicles().getVehicleTypes().get(type.getId());
				assertThat(other.getCapacity().getSeats()).isEqualTo(type.getCapacity().getSeats());
				assertThat(other.getCapacity().getStandingRoom()).isEqualTo(type.getCapacity().getStandingRoom());
			}
		}
	}

	@Test
	void aSampleScalesBusDemandAndRevenueInBothVariants() {
		LineOperation bus = new LineOperation("bus", "Line1", 20, 2, 1, 10, 25);
		var costs = CostParametersReader.readDefaults();
		for (String[] options : List.of(args("--sample", "0.1"), args("--sample", "0.1", "--no-cablecar"))) {
			Scenario scenario = RunCablecarSiouxFallsProbe.scenario(false, options);
			var spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
			double fraction = ConfigUtils.addOrGetModule(scenario.getConfig(), CablecarConfigGroup.class).getSampleSize();
			var model = new CostModel(costs, spec, scenario.getNetwork(), scenario.getTransitSchedule(),
				scenario.getTransitVehicles(), fraction);
			var result = model.compute(List.of(bus), Map.of(), List.of(), Map.of("Line1", 20.0));
			assertThat(result.lines()).filteredOn(e -> e.operation().lineId().equals("Line1")).singleElement().satisfies(e -> {
				assertThat(e.operation().passengers()).isEqualTo(100);
				assertThat(e.operation().passengerKm()).isEqualTo(250);
				assertThat(e.costs().fareRevenue()).isEqualTo(200);
				assertThat(e.operation().vehicleKm()).isEqualTo(20);
				assertThat(e.operation().vehicleHours()).isEqualTo(2);
				assertThat(e.costs().total()).isEqualTo(model.bus(bus, costs.busType("diesel40ft_US"), 20).total());
			});
		}
	}

	@Test
	void capacitySharesAreApportionedWithinTheRoundedTotal() {
		for (int[] example : List.of(new int[]{38, 52, 4, 5}, new int[]{5, 5, 1, 0},
				new int[]{0, 20, 0, 2}, new int[]{0, 0, 0, 0}, new int[]{0, 1, 0, 1})) {
			Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
			var vehicles = scenario.getTransitVehicles();
			var bus = vehicles.getFactory().createVehicleType(Id.create("citybus-" + example[0] + "-" + example[1], VehicleType.class));
			vehicles.addVehicleType(bus);
			var capacity = bus.getCapacity();
			capacity.setSeats(example[0]);
			capacity.setStandingRoom(example[1]);
			Cablecar.scaleTransitVehicleCapacities(vehicles, 1);
			assertThat(capacity.getSeats()).isEqualTo(example[0]);
			assertThat(capacity.getStandingRoom()).isEqualTo(example[1]);
			Cablecar.scaleTransitVehicleCapacities(vehicles, 0.1);
			assertThat(capacity.getSeats()).isEqualTo(example[2]);
			assertThat(capacity.getStandingRoom()).isEqualTo(example[3]);
		}
	}

	@Test
	void aSampleSetsTheFactorsAndSwitchesCapacityLearningOff() {
		Config config = config("--sample", "0.1", "--config:swissRailRaptor.useCapacityConstraints=false");
		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.1);
		assertThat(config.qsim().getStorageCapFactor()).isEqualTo(0.1);
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.1);

		// no override: the sample alone turns capacity learning off and the validator has nothing to say
		Config plain = config("--sample", "0.1");
		assertThat(ConfigUtils.addOrGetModule(plain, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isFalse();
		assertThat(CablecarScenarioValidator.validateConfig(plain)).extracting(ValidationProblem::code).doesNotContain(Code.SAMPLE_SIZE);
		assertThat(CablecarScenarioValidator.sampleSizeWarnings(plain)).isEmpty();
	}

	@Test
	void anExplicitCapacityLearningStaysAndTheValidatorRefusesIt() {
		Config config = config("--sample", "0.1", "--config:swissRailRaptor.useCapacityConstraints=true");

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
		assertThat(CablecarScenarioValidator.validateConfig(config)).extracting(ValidationProblem::code).contains(Code.SAMPLE_SIZE);
	}

	@Test
	void aSampleWorksWithoutACableCarAndRejectsValuesOutOfRange() {
		Scenario scenario = RunCablecarSiouxFallsProbe.scenario(false, args("--no-cablecar", "--sample", "0.5"));

		assertThat(scenario.getConfig().qsim().getFlowCapFactor()).isEqualTo(0.5);
		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
		assertThat(scenario.getTransitVehicles().getVehicleTypes().values()).allSatisfy(t -> assertThat(t.getId().toString()).doesNotStartWith("cc"));
		for (String bad : List.of("0", "0.0005", "1.5", "-1")) {
			assertThatThrownBy(() -> config("--sample", bad)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--sample");
		}
	}

	// --- fix round 1 ---------------------------------------------------------------------------------------------------------

	@Test
	void anOverrideThatAnOptionWouldReplaceIsRejected() {
		assertThatThrownBy(() -> config("--config:controller.lastIteration=5"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("controller.lastIteration").hasMessageContaining("--iterations");
		assertThatThrownBy(() -> config("--config:controler.outputDirectory=x"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("outputDirectory").hasMessageContaining("--output");
		assertThatThrownBy(() -> config("--runId", "007", "--config:controller.runId", "008"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("controller.runId").hasMessageContaining("--runId");
		assertThatThrownBy(() -> config("-c:controller.lastIteration=5"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--iterations");

		// without --runId, the override is the only run id and passes
		assertThat(config("--config:controller.runId=008").controller().getRunId()).isEqualTo("008");
	}

	private Path yaml(String... lines) throws IOException {
		Path file = Files.createTempFile(tmp, "params", ".yaml");
		Files.writeString(file, String.join("\n", lines) + "\n");
		return file;
	}

	@Test
	void aYamlKeyTheConfigDoesNotKnowIsRejected() throws IOException {
		Path typoParam = yaml("scoring:", "  scoringParameters:", "  - modeParams:", "    - mode: car", "      constnat: -0.2");
		Path typoSet = yaml("scoring:", "  scoringParameters:", "  - modeParam:", "    - mode: car", "      constant: -0.2");
		Path typoModule = yaml("scorin:", "  scoringParameters:", "  - modeParams:", "    - mode: car", "      constant: -0.2");

		assertThatThrownBy(() -> config("--yaml", typoParam.toString())).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("scoring.scoringParameters[0].modeParams[0].constnat");
		assertThatThrownBy(() -> config("--yaml", typoSet.toString())).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("modeParam");
		assertThatThrownBy(() -> config("--yaml", typoModule.toString())).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("scorin");
	}

	@Test
	void aYamlWithoutValuesOrWithAValueAnOptionReplacesIsRejected() throws IOException {
		Path empty = yaml("scoring:", "  scoringParameters:", "  - modeParams: []");
		Path iterations = yaml("controller:", "  lastIteration: 5");

		assertThatThrownBy(() -> config("--yaml", empty.toString())).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("no config value");
		assertThatThrownBy(() -> config("--yaml", iterations.toString())).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("controller.lastIteration").hasMessageContaining("--iterations");
	}

	@Test
	void aYamlWithKnownKeysOfSeveralModulesApplies() throws IOException {
		Path file = yaml("scoring:", "  scoringParameters:", "  - modeParams:", "    - mode: car", "      constant: -0.3",
			"global:", "  numberOfThreads: 3");

		Config config = config("--yaml", file.toString());

		assertThat(config.scoring().getModes().get("car").getConstant()).isEqualTo(-0.3);
		assertThat(config.global().getNumberOfThreads()).isEqualTo(3);
	}

	@Test
	void negativeIterationsAreRejected() {
		assertThatThrownBy(() -> RunCablecarSiouxFallsProbe.config("run", "--output", "o", "--iterations", "-3"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("--iterations must be >= 0").hasMessageContaining("-3");
	}

	@Test
	void executeFailsOnABadOptionValueAndOnAnInvalidOption() {
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecarSiouxFalls.class, "run", "--output", "o", "--iterations", "abc"))
			.isInstanceOf(RuntimeException.class);
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecarSiouxFalls.class, "run", "--output", "o", "--iterations", "0",
			"--sample", "5")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--sample");
	}

	/** The exit code of {@code main} in its own JVM. */
	private int exitCodeOfMain(String... args) throws Exception {
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
			System.getProperty("java.class.path"), RunCablecarSiouxFalls.class.getName()));
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(tmp.resolve("main.log").toFile()).start();
		assertThat(process.waitFor(5, java.util.concurrent.TimeUnit.MINUTES)).as("main finished").isTrue();
		return process.exitValue();
	}

	@Test
	void mainExitsNonZeroAfterAnErrorAndZeroAfterTheHelp() throws Exception {
		Path output = tmp.resolve("must-not-exist");

		assertThat(exitCodeOfMain("--bogus", "--output", output.toString(), "--iterations", "0")).isNotZero();
		assertThat(exitCodeOfMain("run", "--output", output.toString(), "--iterations", "abc")).isNotZero();
		assertThat(exitCodeOfMain("run", "--output", output.toString(), "--iterations", "0", "--sample", "5")).isNotZero();
		assertThat(exitCodeOfMain("--help")).isZero();
		assertThat(Files.exists(output)).isFalse();
	}
}
