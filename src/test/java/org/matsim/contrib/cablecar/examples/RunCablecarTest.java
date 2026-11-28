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
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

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
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModel;
import org.matsim.contrib.cablecar.costs.CostParametersReader;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.vehicles.VehicleType;

/**
 * The command line of the MATSimApplication runner on the grid of {@code scenarios/grid/config.xml}. Most tests go through {@link Probe},
 * which runs the whole setup of {@code MATSimApplication} and stops before the simulation.
 */
class RunCablecarTest {

	private static final String GRID = "scenarios/grid/config.xml";

	@TempDir
	Path tmp;

	/** The {@code run} command on the grid config, the required options and {@code extra}. */
	private static String[] args(String... extra) {
		List<String> args = new ArrayList<>(List.of("run", "--config", GRID, "--output", "o", "--iterations", "0"));
		args.addAll(List.of(extra));
		return args.toArray(new String[0]);
	}

	private static Config config(String... extra) {
		return Probe.config(args(extra));
	}

	/**
	 * {@link RunCablecar} without the simulation: it runs the command line through {@link MATSimApplication#execute}, that is the
	 * whole setup of {@code MATSimApplication.call()} (config file, {@code prepareConfig}, {@code --yaml}, {@code --config:} overrides,
	 * {@code --iterations}, {@code --output}, {@code --runId}), and stops before the scenario is loaded or, with {@link #scenario}, after
	 * {@code prepareScenario}. Public, because {@code MATSimApplication} creates it by reflection.
	 */
	public static class Probe extends RunCablecar {

		private static Config config;
		private static Scenario scenario;
		private static boolean loadScenario;
		private static boolean loadPlans;

		private static final class Stopped extends RuntimeException {
			Stopped() {
				super("stopped by the probe", null, false, false);
			}
		}

		/** The config the runner would simulate with. */
		static Config config(String... args) {
			run(false, false, args);
			return config;
		}

		/** The scenario after {@code prepareScenario}; {@code withPlans} false loads no persons. */
		static Scenario scenario(boolean withPlans, String... args) {
			run(true, withPlans, args);
			return scenario;
		}

		private static void run(boolean withScenario, boolean withPlans, String... args) {
			config = null;
			scenario = null;
			loadScenario = withScenario;
			loadPlans = withPlans;
			try {
				MATSimApplication.execute(Probe.class, args.clone());
				throw new AssertionError("the probe did not stop the run");
			} catch (Stopped expected) {
				// the setup is done
			}
		}

		@Override
		protected Scenario createScenario(Config c) {
			config = c;
			if (!loadScenario) {
				throw new Stopped();
			}
			if (!loadPlans) {
				c.plans().setInputFile(null);
			}
			return super.createScenario(c);
		}

		@Override
		protected void prepareScenario(Scenario s) {
			super.prepareScenario(s);
			scenario = s;
			throw new Stopped();
		}
	}

	@Test
	void helpPrintsTheOptionsAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		PrintStream original = System.out;
		ByteArrayOutputStream captured = new ByteArrayOutputStream();
		System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
		int code;
		try {
			code = MATSimApplication.execute(RunCablecar.class, "--help", "--output", output.toString(), "--iterations", "0");
		} finally {
			System.setOut(original);
		}
		String text = captured.toString(StandardCharsets.UTF_8);
		assertThat(code).isZero();
		assertThat(text).contains("MATSim with a cable car", "--config", "--output", "--iterations", "--cablecar", "--no-cablecar", "--yaml",
			"--plans", "--runId", "--sample", "--config:", "run", "scenarios/grid/config.xml", "are required", "deleteDirectoryIfExists",
			"writeAnalysisInterval");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void unknownArgumentFailsAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		assertThatThrownBy(() -> RunCablecar.main(new String[] {"--bogus", "--config", GRID, "--output", output.toString(), "--iterations", "0"}))
			.isInstanceOf(RuntimeException.class)
			.hasMessageContaining("Unknown arguments")
			.hasMessageContaining("--bogus");
		assertThat(Files.exists(output)).isFalse();
	}

	/** MATSimApplication.execute, which RunCablecarGrid calls, does not check the unmatched arguments itself; prepareConfig does. */
	@Test
	void executeRefusesAnUnknownArgumentAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecar.class, "run", "--config", GRID, "--output", output.toString(),
			"--iterations", "0", "--bogus"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown arguments")
			.hasMessageContaining("--bogus");
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecar.class, "run", "--config", GRID, "--output", output.toString(),
			"--iterations", "0", "--iteration", "3"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("--iteration");
		assertThat(Files.exists(output)).isFalse();

		// a --config: override, also with its value as a separate argument, is no unknown argument
		assertThat(config("--config:global.numberOfThreads", "3", "-c:global.randomSeed=5").global().getNumberOfThreads()).isEqualTo(3);
	}

	@Test
	void outputAndIterationsAreRequired() {
		assertThatThrownBy(() -> Probe.config("run", "--config", GRID, "--iterations", "0"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--output");
		assertThatThrownBy(() -> Probe.config("run", "--config", GRID, "--output", "o"))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--iterations");
	}

	/** There is no default config: without {@code --config} the runner stops before it writes anything. */
	@Test
	void aMissingConfigIsRefused() throws Exception {
		Path output = tmp.resolve("must-not-exist");

		assertThat(exitCodeOfMain("run", "--output", output.toString(), "--iterations", "0")).isNotZero();
		assertThat(Files.readString(tmp.resolve("main.log"))).contains("No config given", "--config");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void theGridConfigGetsWhatTheCableCarNeeds() {
		Config config = config();

		assertThat(config.getContext().toString()).endsWith(GRID);
		assertThat(config.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.SwissRailRaptor);
		assertThat(ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).getDeterministicServiceModes()).containsExactly("cablecar");
		assertThat(config.getModules().get(CablecarConfigGroup.GROUP_NAME)).isInstanceOf(CablecarConfigGroup.class);
		assertThat(config.getModules().get(SwissRailRaptorConfigGroup.GROUP)).isInstanceOf(SwissRailRaptorConfigGroup.class);
		// the grid file sets every output setting of the runner, so its values win: zst and an analysis in every iteration
		assertThat(config.controller().getCompressionType()).isEqualTo(CompressionType.zst);
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(1);
		assertThat(config.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.deleteDirectoryIfExists);
		assertThat(config.controller().getWriteEventsInterval()).isEqualTo(50);
		assertThat(config.controller().getWritePlansInterval()).isEqualTo(50);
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
		Scenario scenario = Probe.scenario(false, args("--no-cablecar"));

		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
	}

	@Test
	void theCableCarSupplyIsAdded() {
		Scenario scenario = Probe.scenario(false, args());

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
			own = Probe.config("run", "--config", file.toString(), "--output", tmp.resolve("out").toString(), "--iterations", "0");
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
			own = Probe.config("run", "--config", dijkstra.toString(), "--output", tmp.resolve("out").toString(), "--iterations", "0");
		}
		assertThat(own.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.DijkstraBased);
		assertThat(messages).anySatisfy(m -> assertThat(m).contains("routingAlgorithmType").contains("DijkstraBased"));

		// a file that lists cablecar only, as the grid does: nothing to add and nothing to log about the list
		messages.clear();
		try (InfoCapture capture = new InfoCapture(messages)) {
			config();
		}
		assertThat(messages).noneMatch(m -> m.contains("deterministic service modes"));
	}

	/** Collects the INFO messages that {@link RunCablecar} logs. */
	private static final class InfoCapture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

		InfoCapture(List<String> messages) {
			super("runnerInfoCapture", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			context.getConfiguration().addAppender(this);
			context.getConfiguration().getLoggerConfig(RunCablecar.class.getName()).addAppender(this, Level.INFO, null);
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			context.getConfiguration().getLoggerConfig(RunCablecar.class.getName()).removeAppender(getName());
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
		Config own = Probe.config("run", "--config", file.toString(), "--output", tmp.resolve("out").toString(), "--iterations", "1");

		assertThat(own.controller().getWriteEventsInterval()).isEqualTo(7);
		assertThat(own.controller().getCompressionType()).isEqualTo(CompressionType.zst);
		assertThat(own.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.failIfDirectoryExists);
		assertThat(ConfigUtils.addOrGetModule(own, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(3);
		// what the file leaves out, the runner sets
		assertThat(own.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(own.controller().getLastIteration()).isEqualTo(1);
		assertThat(own.getContext().toString()).endsWith("own-config.xml");

		// the grid file sets all of them itself
		Config grid = config();
		assertThat(grid.controller().getWriteEventsInterval()).isEqualTo(50);
		assertThat(grid.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(ConfigUtils.addOrGetModule(grid, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(1);
		assertThat(grid.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.deleteDirectoryIfExists);
		assertThat(grid.controller().getCompressionType()).isEqualTo(CompressionType.zst);

		// the static helper builds the same config
		Config helper = RunCablecar.createConfig(IOUtils.resolveFileOrResource(GRID), tmp.resolve("out").toString(), 0);
		assertThat(helper.controller().getCompressionType()).isEqualTo(grid.controller().getCompressionType());
		assertThat(helper.controller().getOutputDirectory()).isEqualTo(tmp.resolve("out").toString());
		assertThat(helper.controller().getLastIteration()).isZero();
		assertThat(helper.transit().getRoutingAlgorithmType()).isEqualTo(TransitRoutingAlgorithmType.SwissRailRaptor);
		assertThat(ConfigUtils.addOrGetModule(helper, SBBTransitConfigGroup.class).getDeterministicServiceModes()).containsExactly("cablecar");

		// a file with none of the five settings gets all RUNNER_DEFAULTS, through the command line and through the helper
		Path bare = tmp.resolve("bare-config.xml");
		Files.writeString(bare, String.join("\n", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
			"<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">", "<config>",
			"\t<module name=\"global\">", "\t\t<param name=\"randomSeed\" value=\"4711\" />", "\t</module>", "</config>", ""));
		assertRunnerDefaults(Probe.config("run", "--config", bare.toString(), "--output", tmp.resolve("out").toString(), "--iterations", "0"));
		assertRunnerDefaults(RunCablecar.createConfig(bare.toUri().toURL(), tmp.resolve("out").toString(), 0));
	}

	/** The five settings of {@link RunCablecar#RUNNER_DEFAULTS}. */
	private static void assertRunnerDefaults(Config config) {
		assertThat(config.controller().getOverwriteFileSetting()).isEqualTo(OverwriteFileSetting.deleteDirectoryIfExists);
		assertThat(config.controller().getCompressionType()).isEqualTo(CompressionType.gzip);
		assertThat(config.controller().getWriteEventsInterval()).isEqualTo(50);
		assertThat(config.controller().getWritePlansInterval()).isEqualTo(50);
		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getWriteAnalysisInterval()).isEqualTo(10);
		// the file lists no deterministic service mode: the runner adds cablecar
		assertThat(ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).getDeterministicServiceModes()).containsExactly("cablecar");
	}

	@Test
	void outputIsPrefixedByTheRunId() {
		Config config = Probe.config("run", "--config", GRID, "--plans", "plans.xml.gz", "--output", "out", "--runId", "007",
			"--iterations", "1");

		assertThat(config.controller().getRunId()).isEqualTo("007");
		assertThat(config.controller().getOutputDirectory()).isEqualTo("out");
		assertThat(config.plans().getInputFile()).isEqualTo(Path.of("plans.xml.gz").toAbsolutePath().toString());
		assertThat(config.controller().getLastIteration()).isEqualTo(1);
	}

	@Test
	void theCapacityLearningOverrideReachesTheRaptorModule() {
		Config config = config("--config:swissRailRaptor.useCapacityConstraints=true");

		assertThat(ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).isUseCapacityConstraints()).isTrue();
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
		Config config = config("--cablecar", "scenarios/grid/cablecar.xml");

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile())
			.isEqualTo(Path.of("scenarios/grid/cablecar.xml").toAbsolutePath().toString());
		assertThat(ConfigUtils.addOrGetModule(config(), CablecarConfigGroup.class).getCablecarFile()).isEqualTo("cablecar.xml");
	}

	/** A copy of the grid files in {@link #tmp}, with {@code edit} applied to the text of the config; the path of the copied config. */
	private Path gridCopy(String name, UnaryOperator<String> edit) throws IOException {
		Path dir = Files.createDirectories(tmp.resolve(name));
		try (Stream<Path> files = Files.list(Path.of(GRID).getParent())) {
			for (Path file : files.toList()) {
				Files.copy(file, dir.resolve(file.getFileName().toString()));
			}
		}
		Path config = dir.resolve("config.xml");
		Files.writeString(config, edit.apply(Files.readString(config)));
		return config;
	}

	/** A cable car file that fails validation stops the run in prepareScenario; the exception names the cause. */
	@Test
	void executeThrowsTheCauseOfABrokenCablecarFile() throws IOException {
		Path config = gridCopy("broken", xml -> xml);
		Path cablecar = config.resolveSibling("cablecar.xml");
		Files.writeString(cablecar, Files.readString(cablecar).replace("headwaySeconds=\"12\"", "headwaySeconds=\"0\""));
		Path output = tmp.resolve("broken-run");

		Throwable thrown = catchThrowable(() -> MATSimApplication.execute(RunCablecar.class, "run",
			"--config", config.toString(), "--output", output.toString(), "--iterations", "0"));

		List<Throwable> chain = new ArrayList<>();
		for (Throwable t = thrown; t != null && !chain.contains(t); t = t.getCause()) {
			chain.add(t);
		}
		assertThat(chain).anyMatch(t -> t instanceof CablecarValidationException && t.getMessage().contains("headway"));
	}

	/** The grid has no fare; a copy of its config file gets one, which {@code --no-cablecar} keeps. */
	@Test
	void noCablecarKeepsTheFare() throws IOException {
		Path file = gridCopy("fare", xml -> xml.replace("<module name=\"cablecar\" >", "<module name=\"cablecar\" >\n"
			+ "\t\t<parameterset type=\"fare\" >\n\t\t\t<param name=\"fare\" value=\"1.5\" />\n\t\t</parameterset>"));

		Config config = Probe.config("run", "--config", file.toString(), "--output", "o", "--iterations", "0", "--no-cablecar");

		assertThat(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getFareParameters().getFare()).isEqualTo(1.5);
	}

	/**
	 * {@code --sample} through the runner: the factors in the config, the persons thinned, the schedule's vehicle types scaled before the
	 * cable car types are added, capacity learning of the file switched off, and a {@code --config:} override of it applied afterwards.
	 */
	@Test
	void theSampleOptionReachesTheConfigAndTheScenario() throws IOException {
		Scenario full = Probe.scenario(true, args());
		Scenario sampled = Probe.scenario(true, args("--sample", "0.1"));

		assertThat(sampled.getConfig().qsim().getFlowCapFactor()).isEqualTo(0.1);
		assertThat(sampled.getConfig().qsim().getStorageCapFactor()).isEqualTo(0.1);
		assertThat(ConfigUtils.addOrGetModule(sampled.getConfig(), CablecarConfigGroup.class).getSampleSize()).isEqualTo(0.1);
		assertThat(full.getPopulation().getPersons()).hasSize(20);
		assertThat(sampled.getPopulation().getPersons().size()).isLessThan(20);
		for (String id : List.of("bus", "1")) {
			VehicleType type = sampled.getTransitVehicles().getVehicleTypes().get(Id.create(id, VehicleType.class));
			assertThat(type.getCapacity().getSeats()).as(id).isEqualTo(5);
			assertThat(type.getCapacity().getStandingRoom()).as(id).isEqualTo(3);
		}
		List<VehicleType> cabins = full.getTransitVehicles().getVehicleTypes().values().stream()
			.filter(t -> t.getId().toString().startsWith(CablecarIds.PREFIX)).toList();
		assertThat(cabins).isNotEmpty();
		for (VehicleType cabin : cabins) {
			VehicleType other = sampled.getTransitVehicles().getVehicleTypes().get(cabin.getId());
			assertThat(other.getCapacity().getSeats()).isEqualTo(cabin.getCapacity().getSeats());
			assertThat(other.getCapacity().getStandingRoom()).isEqualTo(cabin.getCapacity().getStandingRoom());
		}

		// capacity learning in the file: the sample switches it off and the scenario passes the validation of the supply
		Path learning = gridCopy("learning", xml -> xml.replace("</config>",
			"\t<module name=\"swissRailRaptor\" >\n\t\t<param name=\"useCapacityConstraints\" value=\"true\" />\n\t</module>\n</config>"));
		String[] run = {"run", "--config", learning.toString(), "--output", "o", "--iterations", "0"};
		assertThat(raptor(Probe.config(run)).isUseCapacityConstraints()).isTrue();
		Scenario off = Probe.scenario(true, concat(run, "--sample", "0.1"));
		assertThat(raptor(off.getConfig()).isUseCapacityConstraints()).isFalse();
		assertThat(off.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNotNull();

		// an explicit --config: override is applied after the sample: it stays, and the supply refuses the scenario
		String[] explicit = args("--sample", "0.1", "--config:swissRailRaptor.useCapacityConstraints=true");
		Config config = Probe.config(explicit);
		assertThat(raptor(config).isUseCapacityConstraints()).isTrue();
		assertThat(config.qsim().getFlowCapFactor()).isEqualTo(0.1);
		assertThatThrownBy(() -> Probe.scenario(true, explicit)).isInstanceOf(CablecarValidationException.class)
			.hasMessageContaining("SAMPLE_SIZE");
	}

	private static SwissRailRaptorConfigGroup raptor(Config config) {
		return ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class);
	}

	private static String[] concat(String[] args, String... extra) {
		List<String> all = new ArrayList<>(List.of(args));
		all.addAll(List.of(extra));
		return all.toArray(new String[0]);
	}

	// --- fix round 1 ---------------------------------------------------------------------------------------------------------

	@Test
	void aSampleScalesBusDemandAndRevenueInBothVariants() {
		LineOperation bus = new LineOperation("bus", "Line1", 20, 2, 1, 10, 25);
		var costs = CostParametersReader.readDefaults();
		for (String[] options : List.of(args("--sample", "0.1"), args("--sample", "0.1", "--no-cablecar"))) {
			Scenario scenario = Probe.scenario(false, options);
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
		assertThatThrownBy(() -> Probe.config("run", "--config", GRID, "--output", "o", "--iterations", "-3"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("--iterations must be >= 0").hasMessageContaining("-3");
	}

	@Test
	void executeFailsOnABadOptionValueAndOnAnInvalidOption() {
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecar.class, "run", "--config", GRID, "--output", "o", "--iterations", "abc"))
			.isInstanceOf(RuntimeException.class);
		assertThatThrownBy(() -> MATSimApplication.execute(RunCablecar.class, "run", "--config", GRID, "--output", "o", "--iterations", "0",
			"--sample", "5")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--sample");
	}

	/** The exit code of {@code main} in its own JVM; the output goes to {@code main.log} in {@link #tmp}. */
	private int exitCodeOfMain(String... args) throws Exception {
		List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
			System.getProperty("java.class.path"), RunCablecar.class.getName()));
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(tmp.resolve("main.log").toFile()).start();
		assertThat(process.waitFor(5, java.util.concurrent.TimeUnit.MINUTES)).as("main finished").isTrue();
		return process.exitValue();
	}

	@Test
	void mainExitsNonZeroAfterAnErrorAndZeroAfterTheHelp() throws Exception {
		Path output = tmp.resolve("must-not-exist");

		assertThat(exitCodeOfMain("--bogus", "--config", GRID, "--output", output.toString(), "--iterations", "0")).isNotZero();
		assertThat(exitCodeOfMain("run", "--config", GRID, "--output", output.toString(), "--iterations", "abc")).isNotZero();
		assertThat(exitCodeOfMain("run", "--config", GRID, "--output", output.toString(), "--iterations", "0", "--sample", "5")).isNotZero();
		assertThat(exitCodeOfMain("--help")).isZero();
		assertThat(Files.exists(output)).isFalse();
	}
}
