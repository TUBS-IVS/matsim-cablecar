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
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;

/**
 * Runs the calibrated Sioux Falls scenario of {@code scenarios/siouxfalls} with the first cable car line of
 * {@code scenarios/siouxfalls/cablecar.xml}. The command line is the one of the calibration scripts (see {@link #USAGE}); there is no capacity
 * learning and no comparison run. The example shows that the extension works on a realistic scenario.
 */
public final class RunCablecarSiouxFalls {

	static final Path CONFIG = Path.of("scenarios", "siouxfalls", "config.xml");

	private static final Logger LOG = LogManager.getLogger(RunCablecarSiouxFalls.class);

	private static final String OVERRIDE_PREFIX = "--config:";

	private RunCablecarSiouxFalls() {
	}

	static final String USAGE = "usage: RunCablecarSiouxFalls [run] --output <dir> --iterations <n> [--config <file>] [--cablecar <file>]"
		+ " [--no-cablecar] [--yaml <file>] [--plans <file>] [--runId <id>] [--config:<module>.<param>=<value> ...] [--help]"
		+ System.lineSeparator() + "  run                  accepted and ignored (the protocol of the calibration tool)"
		+ System.lineSeparator() + "  --output <dir>       output directory (an existing one is deleted), written as gzip"
		+ System.lineSeparator() + "  --iterations <n>     last iteration"
		+ System.lineSeparator() + "  --config <file>      MATSim config, default " + CONFIG
		+ System.lineSeparator() + "  --cablecar <file>    cable car file, overrides cablecarFile of the config, default scenarios/siouxfalls/cablecar.xml"
		+ System.lineSeparator() + "                       (variants in the same directory: cablecar-mdg.xml, cablecar-bdg.xml, cablecar-tdg.xml, cablecar-6seat.xml)"
		+ System.lineSeparator() + "  --no-cablecar        run without a cable car; the fare of the config stays (the base run of the calibration)"
		+ System.lineSeparator() + "  --yaml <file>        mode constants from scoring.scoringParameters[0].modeParams[] (mode, constant)"
		+ System.lineSeparator() + "  --plans <file>       input plans file, overrides plans.inputPlansFile"
		+ System.lineSeparator() + "  --runId <id>         run id, prefixes the output files"
		+ System.lineSeparator() + "  --config:<m>.<p>=<v> set a config parameter, applied last, passed on as written: a path in it is resolved like any"
		+ System.lineSeparator() + "                       config value, relative to the directory of the config file"
		+ System.lineSeparator() + "                       (--cablecar, --yaml and --plans paths are relative to the working directory)"
		+ System.lineSeparator() + "  --help               print this text and exit";

	/**
	 * The values of the command line. {@code cablecarFile}, {@code yaml}, {@code plans} and {@code runId} may be null; {@code overrides} holds
	 * the {@code --config:<module>.<param>=<value>} arguments as written.
	 */
	public record Options(String configFile, String cablecarFile, boolean noCablecar, String yaml, String plans, String output,
						  String runId, int iterations, List<String> overrides) {

		public Options {
			overrides = List.copyOf(overrides);
		}

		/** The defaults of {@link RunCablecarSiouxFalls}: the Sioux Falls config, the cable car of the config, no overrides. */
		public static Options of(String output, int iterations) {
			return new Options(CONFIG.toString(), null, false, null, null, output, null, iterations, List.of());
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
				default -> throw new IllegalArgumentException("Unknown argument " + args[i] + System.lineSeparator() + USAGE);
			}
		}
		if (output == null || iterations == null) {
			throw new IllegalArgumentException(USAGE);
		}
		if (noCablecar && cablecar != null) {
			throw new IllegalArgumentException("--cablecar and --no-cablecar exclude each other" + System.lineSeparator() + USAGE);
		}
		return new Options(config, cablecar, noCablecar, yaml, plans, output, runId, iterations, overrides);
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
		return createConfig(new Options(configFile, null, false, null, null, output, null, iterations, List.of()));
	}

	/**
	 * The config of the options: the config file, then {@code --cablecar}, {@code --yaml}, {@code --plans}, {@code --runId}, the output
	 * settings (gzip) and last the {@code --config:} overrides, so that an override wins over everything else.
	 */
	public static Config createConfig(Options options) {
		Config config = ConfigUtils.loadConfig(options.configFile(), new CablecarConfigGroup(), new SBBTransitConfigGroup());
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
		config.controller().setOutputDirectory(options.output());
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setCompressionType(CompressionType.gzip);
		config.controller().setLastIteration(options.iterations());
		config.controller().setWriteEventsInterval(50);
		config.controller().setWritePlansInterval(50);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(10);
		if (!options.overrides().isEmpty()) {
			ConfigUtils.applyCommandline(config, options.overrides().toArray(new String[0]));
		}
		return config;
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

	/** Loads the scenario of the config; with {@code noCablecar} it gets no cable car supply. */
	static Scenario loadScenario(Config config, boolean noCablecar) {
		Scenario scenario = ScenarioUtils.loadScenario(config);
		if (!noCablecar) {
			CablecarSupplyBuilder.addCablecars(scenario);
		}
		return scenario;
	}

	public static void run(String output, int iterations) {
		run(CONFIG.toString(), output, iterations);
	}

	public static void run(String configFile, String output, int iterations) {
		run(new Options(configFile, null, false, null, null, output, null, iterations, List.of()));
	}

	public static void run(Options options) {
		Config config = createConfig(options);
		Scenario scenario = loadScenario(config, options.noCablecar());
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.run();
	}
}
