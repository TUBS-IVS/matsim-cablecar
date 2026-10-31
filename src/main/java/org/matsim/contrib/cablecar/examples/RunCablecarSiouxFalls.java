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

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Population;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigReader;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.vehicles.VehicleCapacity;
import org.matsim.vehicles.VehicleType;

/**
 * Runs the calibrated Sioux Falls scenario of {@code scenarios/siouxfalls} with the first cable car line of
 * {@code scenarios/siouxfalls/cablecar.xml}. The command line is the one of the calibration scripts (see {@link #USAGE}); there is no capacity
 * learning and no comparison run. The example shows that the extension works on a realistic scenario.
 *
 * <p>The config file wins over the runner: the output settings of the runner ({@link #RUNNER_DEFAULTS}) are set before the file is
 * read, so a value the file gives replaces them. After the file, the runner sets what its command line asks for (the output
 * directory, the last iteration and the options) and what the cable car needs (SwissRailRaptor routing, {@code cablecar} in
 * {@code SBBPt.deterministicServiceModes}); the {@code --config:} overrides come last.
 */
public final class RunCablecarSiouxFalls {

	static final Path CONFIG = Path.of("scenarios", "siouxfalls", "config.xml");

	private static final Logger LOG = LogManager.getLogger(RunCablecarSiouxFalls.class);

	private static final String OVERRIDE_PREFIX = "--config:";

	private RunCablecarSiouxFalls() {
	}

	/** What the runner sets below the config file, which may replace each of them. */
	static final String RUNNER_DEFAULTS = "controller.overwriteFiles=deleteDirectoryIfExists, controller.compressionType=gzip,"
		+ " controller.writeEventsInterval=50, controller.writePlansInterval=50, cablecar.writeAnalysisInterval=10";

	static final String USAGE = "usage: RunCablecarSiouxFalls [run] --output <dir> --iterations <n> [--config <file>] [--cablecar <file>]"
		+ " [--no-cablecar] [--yaml <file>] [--plans <file>] [--runId <id>] [--sample <f>] [--config:<module>.<param>=<value> ...] [--help]"
		+ System.lineSeparator() + "  run                  accepted and ignored (the protocol of the calibration tool)"
		+ System.lineSeparator() + "  --output <dir>       output directory; unless the config file says otherwise an existing one is deleted and"
		+ System.lineSeparator() + "                       the files are written as gzip"
		+ System.lineSeparator() + "  --iterations <n>     last iteration"
		+ System.lineSeparator() + "  --config <file>      MATSim config, default " + CONFIG
		+ System.lineSeparator() + "  --cablecar <file>    cable car file, overrides cablecarFile of the config, default scenarios/siouxfalls/cablecar.xml"
		+ System.lineSeparator() + "                       (variants in the same directory: cablecar-mdg.xml, cablecar-bdg.xml, cablecar-tdg.xml, cablecar-6seat.xml)"
		+ System.lineSeparator() + "  --no-cablecar        run without a cable car; the fare of the config stays (the base run of the calibration)"
		+ System.lineSeparator() + "  --yaml <file>        mode constants from scoring.scoringParameters[0].modeParams[] (mode, constant)"
		+ System.lineSeparator() + "  --plans <file>       input plans file, overrides plans.inputPlansFile"
		+ System.lineSeparator() + "  --runId <id>         run id, prefixes the output files"
		+ System.lineSeparator() + "  --sample <f>         run a population sample f in [0.001, 1]: keeps a person with a keyed draw on global.randomSeed, sets the"
		+ System.lineSeparator() + "                       flow and storage capacity factors and cablecar.sampleSize to f, scales the seats and standing room of the"
		+ System.lineSeparator() + "                       transit vehicle types by f (rounded, at least 1) and, below 1, switches swissRailRaptor.useCapacityConstraints"
		+ System.lineSeparator() + "                       off unless --config: sets it"
		+ System.lineSeparator() + "  --config:<m>.<p>=<v> set a config parameter, applied last, passed on as written: a path in it is resolved like any"
		+ System.lineSeparator() + "                       config value, relative to the directory of the config file"
		+ System.lineSeparator() + "                       (--cablecar, --yaml and --plans paths are relative to the working directory)"
		+ System.lineSeparator() + "  --help               print this text and exit"
		+ System.lineSeparator() + "The config file wins over the runner's own settings, which apply only where the file has none: "
		+ RUNNER_DEFAULTS + ".";

	/**
	 * The values of the command line. {@code cablecarFile}, {@code yaml}, {@code plans} and {@code runId} may be null; {@code overrides} holds
	 * the {@code --config:<module>.<param>=<value>} arguments as written. {@code sample} is the sample size of {@code --sample}, or null
	 * for the whole population.
	 */
	public record Options(String configFile, String cablecarFile, boolean noCablecar, String yaml, String plans, String output,
						  String runId, int iterations, List<String> overrides, Double sample) {

		public Options {
			overrides = List.copyOf(overrides);
		}

		/** The defaults of {@link RunCablecarSiouxFalls}: the Sioux Falls config, the cable car of the config, no overrides. */
		public static Options of(String output, int iterations) {
			return new Options(CONFIG.toString(), null, false, null, null, output, null, iterations, List.of(), null);
		}
	}

	public static void main(String[] args) {
		for (String arg : args) {
			if (arg.equals("--help") || arg.equals("-h")) {
				System.out.println(USAGE);
				return;
			}
		}
		run(parse(args));
	}

	/**
	 * Parses the command line. A leading {@code run} is ignored. {@code --cablecar}, {@code --yaml} and {@code --plans} are made
	 * absolute against the working directory, because MATSim would resolve a relative path against the directory of the config file.
	 * The {@code --config:} overrides are passed on unchanged.
	 */
	static Options parse(String[] args) {
		String output = null;
		Integer iterations = null;
		String config = CONFIG.toString();
		String cablecar = null;
		boolean noCablecar = false;
		String yaml = null;
		String plans = null;
		String runId = null;
		Double sample = null;
		List<String> overrides = new ArrayList<>();
		for (int i = 0; i < args.length; i++) {
			if (i == 0 && args[i].equals("run")) {
				continue;
			}
			if (args[i].startsWith(OVERRIDE_PREFIX)) {
				overrides.add(args[i]);
				continue;
			}
			switch (args[i]) {
				case "--output" -> output = value(args, ++i);
				case "--iterations" -> iterations = Integer.valueOf(value(args, ++i));
				case "--config" -> config = value(args, ++i);
				case "--cablecar" -> cablecar = absolute(value(args, ++i));
				case "--no-cablecar" -> noCablecar = true;
				case "--yaml" -> yaml = absolute(value(args, ++i));
				case "--plans" -> plans = absolute(value(args, ++i));
				case "--runId" -> runId = value(args, ++i);
				case "--sample" -> sample = Double.valueOf(value(args, ++i));
				default -> throw new IllegalArgumentException("Unknown argument " + args[i] + System.lineSeparator() + USAGE);
			}
		}
		if (output == null || iterations == null) {
			throw new IllegalArgumentException(USAGE);
		}
		if (noCablecar && cablecar != null) {
			throw new IllegalArgumentException("--cablecar and --no-cablecar exclude each other" + System.lineSeparator() + USAGE);
		}
		if (sample != null && !CablecarConfigGroup.isValidSampleSize(sample)) {
			throw new IllegalArgumentException("--sample must lie in [" + CablecarConfigGroup.MIN_SAMPLE_SIZE + ", 1], but is " + sample
				+ System.lineSeparator() + USAGE);
		}
		return new Options(config, cablecar, noCablecar, yaml, plans, output, runId, iterations, overrides, sample);
	}

	private static String absolute(String path) {
		return Path.of(path).toAbsolutePath().toString();
	}

	private static String value(String[] args, int i) {
		if (i >= args.length) {
			throw new IllegalArgumentException("Missing value after " + args[i - 1]);
		}
		return args[i];
	}

	/** The copied config with the SBB and cable car groups, SwissRailRaptor routing and the output settings. */
	public static Config createConfig(String output, int iterations) {
		return createConfig(CONFIG.toString(), output, iterations);
	}

	/** As {@link #createConfig(String, int)}, but with the config file given. */
	public static Config createConfig(String configFile, String output, int iterations) {
		return createConfig(new Options(configFile, null, false, null, null, output, null, iterations, List.of(), null));
	}

	/**
	 * The config of the options: the runner's output settings ({@link #RUNNER_DEFAULTS}), then the config file, which replaces any of
	 * them it sets, then {@code --cablecar}, {@code --yaml}, {@code --plans}, {@code --runId}, {@code --sample}, the output directory and
	 * the last iteration, and last the {@code --config:} overrides, so that an override wins over everything else.
	 */
	public static Config createConfig(Options options) {
		Config config = ConfigUtils.createConfig(new CablecarConfigGroup(), new SBBTransitConfigGroup());
		// below the config file: a value the file gives wins
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setCompressionType(CompressionType.gzip);
		config.controller().setWriteEventsInterval(50);
		config.controller().setWritePlansInterval(50);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(10);
		URL file = IOUtils.resolveFileOrResource(options.configFile());
		new ConfigReader(config).parse(file);
		config.setContext(file);
		ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).setDeterministicServiceModes(Set.of("cablecar"));
		if (options.cablecarFile() != null) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCablecarFile(options.cablecarFile());
		}
		config.transit().setRoutingAlgorithmType(TransitRoutingAlgorithmType.SwissRailRaptor);
		// registered, so that a --config:swissRailRaptor.* override finds its module (the config file need not list it)
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class);
		if (options.yaml() != null) {
			applyYaml(config, options.yaml());
		}
		if (options.plans() != null) {
			config.plans().setInputFile(options.plans());
		}
		if (options.runId() != null) {
			config.controller().setRunId(options.runId());
		}
		if (options.sample() != null) {
			applySample(config, options.sample(), options.noCablecar());
		}
		config.controller().setOutputDirectory(options.output());
		config.controller().setLastIteration(options.iterations());
		if (!options.overrides().isEmpty()) {
			ConfigUtils.applyCommandline(config, options.overrides().toArray(new String[0]));
		}
		return config;
	}

	/**
	 * The sample size f in the config: flow and storage capacity factors f and, with a cable car, {@code cablecar.sampleSize} f. Below 1
	 * capacity learning is switched off, because it does not support scaled vehicles with companions; a {@code --config:} override is
	 * applied afterwards, so an explicit {@code true} stays and the validator refuses the run.
	 */
	private static void applySample(Config config, double f, boolean noCablecar) {
		config.qsim().setFlowCapFactor(f);
		config.qsim().setStorageCapFactor(f);
		if (!noCablecar) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(f);
		}
		SwissRailRaptorConfigGroup raptor = ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class);
		if (f < 1 && raptor.isUseCapacityConstraints()) {
			raptor.setUseCapacityConstraints(false);
			LOG.info("Sample {}: swissRailRaptor.useCapacityConstraints set to false, capacity learning on scaled vehicles is not supported"
				+ " (a --config: override of it is applied afterwards)", f);
		}
	}

	/** Sets the mode constants of {@code scoring.scoringParameters[0].modeParams[]}; an entry without mode or constant is left alone. */
	private static void applyYaml(Config config, String yamlFile) {
		JsonNode root;
		try {
			root = new YAMLMapper().readTree(new File(yamlFile));
		} catch (IOException e) {
			throw new IllegalArgumentException("Cannot read the yaml file " + yamlFile, e);
		}
		JsonNode modeParams = root.path("scoring").path("scoringParameters").path(0).path("modeParams");
		if (!modeParams.isArray() || modeParams.isEmpty()) {
			throw new IllegalArgumentException("The yaml file " + yamlFile + " has no scoring.scoringParameters[0].modeParams[]");
		}
		for (JsonNode node : modeParams) {
			if (!node.hasNonNull("mode") || !node.hasNonNull("constant")) {
				LOG.warn("The yaml file {} has a modeParams entry without mode or constant, ignored: {}", yamlFile, node);
				continue;
			}
			String mode = node.get("mode").asText();
			double constant = node.get("constant").asDouble();
			config.scoring().getOrCreateModeParams(mode).setConstant(constant);
			LOG.info("Mode constant from {}: {} = {}", yamlFile, mode, constant);
		}
	}

	/**
	 * Loads the scenario of the config; with {@code noCablecar} it gets no cable car supply. With a {@code sample} it keeps the share of the persons of {@link #keepSample} and scales
	 * the transit vehicle types of the schedule by it, before the cable car supply adds the cable car types, which keep their capacity.
	 */
	static Scenario loadScenario(Config config, boolean noCablecar, Double sample) {
		Scenario scenario = ScenarioUtils.loadScenario(config);
		if (sample != null) {
			keepSample(scenario.getPopulation(), sample, config.global().getRandomSeed());
			scaleVehicleTypes(scenario, sample);
		}
		if (!noCablecar) {
			CablecarSupplyBuilder.addCablecars(scenario);
		}
		return scenario;
	}

	/**
	 * Keeps a person if a keyed uniform draw of the seed and the person id is below f, and removes the others. The draw does not depend on
	 * the order of the population or on the other persons. The kept share is f with the usual binomial spread.
	 *
	 * @return the number of persons kept
	 */
	static int keepSample(Population population, double f, long seed) {
		List<Id<Person>> remove = new ArrayList<>();
		for (Id<Person> id : population.getPersons().keySet()) {
			if (KeyedRandomDurationSource.uniform(seed, "sample|" + id) >= f) {
				remove.add(id);
			}
		}
		remove.forEach(population::removePerson);
		LOG.info("Sample {}: kept {} persons, removed {}", f, population.getPersons().size(), remove.size());
		return population.getPersons().size();
	}

	/**
	 * Multiplies seats and standing room of every transit vehicle type by f, rounded and at least 1 (a room of 0 stays 0). Types of
	 * the cable car supply are not in the schedule's vehicles at this point.
	 */
	static void scaleVehicleTypes(Scenario scenario, double f) {
		for (VehicleType type : scenario.getTransitVehicles().getVehicleTypes().values()) {
			VehicleCapacity capacity = type.getCapacity();
			int seats = scaled(capacity.getSeats(), f);
			int standing = scaled(capacity.getStandingRoom(), f);
			LOG.info("Sample {}: vehicle type {} seats {} -> {}, standing room {} -> {}", f, type.getId(), capacity.getSeats(), seats,
				capacity.getStandingRoom(), standing);
			if (seats == 0 && standing == 0) {
				LOG.warn("Sample {}: vehicle type {} has no seats and no standing room left", f, type.getId());
			}
			capacity.setSeats(seats);
			capacity.setStandingRoom(standing);
		}
	}

	private static int scaled(int value, double f) {
		return value == 0 ? 0 : Math.max(1, (int) Math.round(value * f));
	}

	public static void run(String output, int iterations) {
		run(CONFIG.toString(), output, iterations);
	}

	public static void run(String configFile, String output, int iterations) {
		run(new Options(configFile, null, false, null, null, output, null, iterations, List.of(), null));
	}

	public static void run(Options options) {
		Config config = createConfig(options);
		Scenario scenario = loadScenario(config, options.noCablecar(), options.sample());
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.run();
	}
}
