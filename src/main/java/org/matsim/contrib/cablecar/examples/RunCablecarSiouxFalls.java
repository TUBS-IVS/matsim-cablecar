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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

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
import org.matsim.application.MATSimApplication;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigAliases;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigReader;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ControllerConfigGroup.CompressionType;
import org.matsim.core.config.groups.ScoringConfigGroup.ModeParams;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.vehicles.VehicleCapacity;
import org.matsim.vehicles.VehicleType;
import picocli.CommandLine;

/**
 * Runs the calibrated Sioux Falls scenario of {@code scenarios/siouxfalls} with the first cable car line of
 * {@code scenarios/siouxfalls/cablecar.xml}, as a {@link MATSimApplication}: the command {@code run} with {@code --config},
 * {@code --output}, {@code --iterations}, {@code --runId}, {@code --yaml} and {@code --config:<module>.<param>=<value>} of
 * MATSimApplication, plus the options of this class. There is no capacity learning and no comparison run.
 *
 * <p>The setup follows MATSimApplication: the config file, {@link #prepareConfig}, the {@code --yaml} file, the {@code --config:}
 * overrides, then {@code --iterations}, {@code --output} and {@code --runId}; {@link #prepareScenario} draws the sample and adds the
 * cable car supply, {@link #prepareControler} installs the extension. The config file wins over the runner: {@link #prepareConfig}
 * reads the file again into a config that holds the runner's output settings ({@link #RUNNER_DEFAULTS}), so a value the file gives
 * replaces them, and then sets what its options ask for and what the cable car needs: the routing algorithm of the file (SwissRailRaptor,
 * the default, unless the file names another, which is logged), and {@code cablecar} added to the {@code SBBPt.deterministicServiceModes} of the file.
 */
@CommandLine.Command(name = "RunCablecarSiouxFalls", header = ":: Sioux Falls with a cable car ::", showDefaultValues = true,
	footer = "--output and --iterations are required. The config file wins over the runner's own settings, which apply only where the file has none: "
		+ RunCablecarSiouxFalls.RUNNER_DEFAULTS + ". The word run may be left out.")
public class RunCablecarSiouxFalls extends MATSimApplication {

	static final Path CONFIG = Path.of("scenarios", "siouxfalls", "config.xml");

	/** What the runner sets below the config file, which may replace each of them. */
	static final String RUNNER_DEFAULTS = "controller.overwriteFiles=deleteDirectoryIfExists, controller.compressionType=gzip,"
		+ " controller.writeEventsInterval=50, controller.writePlansInterval=50, cablecar.writeAnalysisInterval=10";

	private static final Logger LOG = LogManager.getLogger(RunCablecarSiouxFalls.class);

	@CommandLine.Option(names = "--cablecar", paramLabel = "<file>", description = "Cable car file, overrides cablecar.cablecarFile of the"
		+ " config (variants next to scenarios/siouxfalls/cablecar.xml: cablecar-mdg.xml, cablecar-bdg.xml, cablecar-tdg.xml,"
		+ " cablecar-6seat.xml). Relative to the working directory.")
	private String cablecarFile;

	@CommandLine.Option(names = "--no-cablecar", description = "Run without a cable car; the fare of the config stays (the base run of the"
		+ " calibration). Not combinable with --cablecar.")
	private boolean noCablecar;

	@CommandLine.Option(names = "--plans", paramLabel = "<file>", description = "Input plans file, overrides plans.inputPlansFile."
		+ " Relative to the working directory.")
	private String plans;

	@CommandLine.Option(names = "--sample", paramLabel = "<f>", description = "Run a population sample f in [0.001, 1]: keeps a person with"
		+ " a keyed draw on global.randomSeed, sets the flow and storage capacity factors and cablecar.sampleSize to f, scales the seats"
		+ " and standing room of the transit vehicle types by f (rounded, at least 1) and, below 1, switches"
		+ " swissRailRaptor.useCapacityConstraints off unless --config: sets it.")
	private Double sample;

	@CommandLine.Spec
	private CommandLine.Model.CommandSpec spec;

	/** The Sioux Falls config is the default of {@code --config}. */
	public RunCablecarSiouxFalls() {
		configPath = CONFIG.toString();
	}

	/** Runs the command line; {@code run} is added when it is missing. Exits the JVM when done. */
	public static void main(String[] args) {
		MATSimApplication.runWithDefaults(RunCablecarSiouxFalls.class, args);
	}

	/**
	 * Checks the options, refuses {@code --config:} overrides and {@code --yaml} values that an option would replace or that the config
	 * does not know, and returns the config of the runner: the config file read again on top of {@link #RUNNER_DEFAULTS}, with
	 * the settings of {@code --cablecar}, {@code --plans} and {@code --sample} and what the cable car needs. MATSimApplication applies
	 * {@code --yaml}, the {@code --config:} overrides, {@code --iterations}, {@code --output} and {@code --runId} afterwards.
	 */
	@Override
	protected Config prepareConfig(Config loaded) {
		if (output == null) {
			throw new IllegalArgumentException("--output <dir> is required");
		}
		if (iterations < 0) {
			throw new IllegalArgumentException(matched("--iterations") ? "--iterations must be >= 0, but is " + iterations
				: "--iterations <n> is required");
		}
		if (noCablecar && cablecarFile != null) {
			throw new IllegalArgumentException("--cablecar and --no-cablecar exclude each other");
		}
		if (sample != null && !CablecarConfigGroup.isValidSampleSize(sample)) {
			throw new IllegalArgumentException("--sample must lie in [" + CablecarConfigGroup.MIN_SAMPLE_SIZE + ", 1], but is " + sample);
		}
		rejectReplacedOverrides(spec.commandLine().getParseResult().unmatched());
		Config config = createConfig(loaded.getContext(), absolute(cablecarFile), noCablecar, absolute(plans), sample);
		if (yamlFilename != null) {
			checkYaml(config, yamlFilename);
		}
		return config;
	}

	private boolean matched(String option) {
		return spec.commandLine().getParseResult().hasMatchedOption(option);
	}

	/**
	 * The option that sets {@code module.param} after the {@code --yaml} file and the {@code --config:} overrides, or null:
	 * {@code --iterations} and {@code --output}, which are required, and {@code --runId} if it is given.
	 */
	private String replacingOption(String module, String param) {
		if (!module.equals("controller") && !module.equals("controler")) {
			return null;
		}
		return switch (param) {
			case "lastIteration" -> "--iterations";
			case "outputDirectory" -> "--output";
			case "runId" -> runId != null ? "--runId" : null;
			default -> null;
		};
	}

	/**
	 * Refuses a {@code --config:} override that MATSimApplication would silently replace by {@code --iterations}, {@code --output} or
	 * {@code --runId}, which it applies after the overrides.
	 */
	private void rejectReplacedOverrides(List<String> unmatched) {
		for (String arg : unmatched) {
			String key;
			if (arg.startsWith("--config:")) {
				key = arg.substring("--config:".length());
			} else if (arg.startsWith("-c:")) {
				key = arg.substring("-c:".length());
			} else {
				continue;
			}
			key = key.split("=", 2)[0];
			int dot = key.indexOf('.');
			String option = dot < 0 ? null : replacingOption(key.substring(0, dot), key.substring(dot + 1));
			if (option != null) {
				throw new IllegalArgumentException(arg + " would be replaced by " + option + "; use " + option + " instead");
			}
		}
	}

	/**
	 * Checks the {@code --yaml} file against the config before MATSimApplication applies it: every module, parameter set and parameter
	 * must exist in the config, the file must hold at least one value, and it must not set a value that an option replaces. A typo
	 * would otherwise create a new module or parameter set and change nothing.
	 */
	private void checkYaml(Config config, String file) {
		JsonNode root;
		try {
			root = new YAMLMapper().readTree(IOUtils.getBufferedReader(IOUtils.resolveFileOrResource(file)));
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot read the yaml file " + file, e);
		}
		List<String> unknown = new ArrayList<>();
		int values = 0;
		ConfigAliases aliases = new ConfigAliases();
		if (root != null && root.isObject()) {
			for (Iterator<Map.Entry<String, JsonNode>> it = root.fields(); it.hasNext(); ) {
				Map.Entry<String, JsonNode> module = it.next();
				ConfigGroup group = config.getModules().get(aliases.resolveAlias(module.getKey(), new ArrayDeque<>()));
				if (group == null) {
					unknown.add(module.getKey() + " (no such module)");
				} else {
					values += checkYamlGroup(module.getValue(), group, module.getKey(), unknown);
				}
			}
		}
		if (!unknown.isEmpty()) {
			throw new IllegalArgumentException("The yaml file " + file + " has keys that the config does not know: " + unknown);
		}
		if (values == 0) {
			throw new IllegalArgumentException("The yaml file " + file + " holds no config value");
		}
	}

	/** Checks the keys of {@code node} against {@code group} as {@code ApplicationUtils.applyConfigUpdate} applies them; returns the values. */
	private int checkYamlGroup(JsonNode node, ConfigGroup group, String path, List<String> unknown) {
		int values = 0;
		for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
			Map.Entry<String, JsonNode> field = it.next();
			String key = field.getKey();
			JsonNode value = field.getValue();
			if (value.isArray() && value.isEmpty()) {
				// an empty list sets nothing
				continue;
			}
			if (value.isArray() && allObjects(value)) {
				ConfigGroup template = parameterSet(group, key);
				if (template == null) {
					unknown.add(path + "." + key + " (no such parameter set)");
					continue;
				}
				for (int i = 0; i < value.size(); i++) {
					values += checkYamlGroup(value.get(i), template, path + "." + key + "[" + i + "]", unknown);
				}
			} else if (!group.getParams().containsKey(key)) {
				unknown.add(path + "." + key);
			} else {
				String option = replacingOption(group.getName(), key);
				if (option != null) {
					throw new IllegalArgumentException("The yaml file sets " + path + "." + key + ", which " + option
						+ " replaces; use " + option + " instead");
				}
				values++;
			}
		}
		return values;
	}

	private static boolean allObjects(JsonNode array) {
		for (JsonNode element : array) {
			if (!element.isObject()) {
				return false;
			}
		}
		return true;
	}

	/** A parameter set of the type in {@code group}, the first existing one or a new one; null if the group has no such type. */
	private static ConfigGroup parameterSet(ConfigGroup group, String type) {
		if (!group.getParameterSets(type).isEmpty()) {
			return group.getParameterSets(type).iterator().next();
		}
		try {
			ConfigGroup created = group.createParameterSet(type);
			// the plain ConfigGroup accepts any type; a typed group that falls back to it does not know the type
			return created.getClass() == ConfigGroup.class && group.getClass() != ConfigGroup.class ? null : created;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Logs the mode constants of the run when a {@code --yaml} file was given, then loads the scenario. */
	@Override
	protected Scenario createScenario(Config config) {
		if (yamlFilename != null) {
			Map<String, Double> constants = new TreeMap<>();
			for (ModeParams params : config.scoring().getModes().values()) {
				constants.put(params.getMode(), params.getConstant());
			}
			LOG.info("Mode constants after --yaml {} and the --config: overrides: {}", yamlFilename, constants);
		}
		return super.createScenario(config);
	}

	/** Draws the sample and scales the vehicle types of the schedule; then, unless {@code --no-cablecar}, adds the cable car supply. */
	@Override
	protected void prepareScenario(Scenario scenario) {
		applyToScenario(scenario, noCablecar, sample);
	}

	@Override
	protected void prepareControler(Controler controler) {
		Cablecar.install(controler);
	}

	/** {@code --cablecar} and {@code --plans} against the working directory: MATSim would resolve them against the config file. */
	private static String absolute(String path) {
		return path == null ? null : Path.of(path).toAbsolutePath().toString();
	}

	/** The config of {@code scenarios/siouxfalls/config.xml} as the runner prepares it, with the output directory and last iteration. */
	public static Config createConfig(String output, int iterations) {
		Config config = createConfig(IOUtils.resolveFileOrResource(CONFIG.toString()), null, false, null, null);
		config.controller().setOutputDirectory(output);
		config.controller().setLastIteration(iterations);
		return config;
	}

	/**
	 * The runner's output settings ({@link #RUNNER_DEFAULTS}), then the config file, which replaces any of them it sets, then
	 * {@code cablecarFile}, the routing algorithm of the file (SwissRailRaptor by default), {@code cablecar} added to the deterministic service
	 * modes of the file, {@code plans} and the sample.
	 */
	private static Config createConfig(URL file, String cablecarFile, boolean noCablecar, String plans, Double sample) {
		Config config = ConfigUtils.createConfig(new CablecarConfigGroup(), new SBBTransitConfigGroup());
		// below the config file: a value the file gives wins
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setCompressionType(CompressionType.gzip);
		config.controller().setWriteEventsInterval(50);
		config.controller().setWritePlansInterval(50);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(10);
		new ConfigReader(config).parse(file);
		config.setContext(file);
		SBBTransitConfigGroup sbb = ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class);
		Set<String> serviceModes = new TreeSet<>(sbb.getDeterministicServiceModes());
		if (serviceModes.add("cablecar")) {
			if (serviceModes.size() > 1) {
				LOG.info("The config file lists the deterministic service modes {}; the runner adds cablecar: {}",
					sbb.getDeterministicServiceModes(), serviceModes);
			}
			sbb.setDeterministicServiceModes(serviceModes);
		}
		if (cablecarFile != null) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCablecarFile(cablecarFile);
		}
		// the default of MATSim 2026 is SwissRailRaptor, which the cable car needs; an algorithm the file names is kept, not replaced
		TransitRoutingAlgorithmType algorithm = config.transit().getRoutingAlgorithmType();
		if (algorithm != TransitRoutingAlgorithmType.SwissRailRaptor) {
			LOG.warn("The config file sets transit.routingAlgorithmType to {}; the runner keeps it, but the cable car is routed by SwissRailRaptor", algorithm);
		}
		// registered, so that a --config:swissRailRaptor.* override finds its module (the config file need not list it)
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class);
		if (plans != null) {
			config.plans().setInputFile(plans);
		}
		if (sample != null) {
			applySample(config, sample, noCablecar);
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

	/**
	 * With a {@code sample} it keeps the share of the persons of {@link #keepSample} and scales the transit vehicle types of the schedule
	 * by it, before the cable car supply adds the cable car types, which keep their capacity; with {@code noCablecar} the scenario gets
	 * no cable car supply.
	 */
	static void applyToScenario(Scenario scenario, boolean noCablecar, Double sample) {
		if (sample != null) {
			keepSample(scenario.getPopulation(), sample, scenario.getConfig().global().getRandomSeed());
			scaleVehicleTypes(scenario, sample);
		}
		if (!noCablecar) {
			CablecarSupplyBuilder.addCablecars(scenario);
		}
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
}
