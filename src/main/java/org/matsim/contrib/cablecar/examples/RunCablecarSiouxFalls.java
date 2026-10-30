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

import java.nio.file.Path;
import java.util.Set;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;

/**
 * Runs the calibrated Sioux Falls scenario of {@code scenarios/siouxfalls} with the first cable car line of
 * {@code scenarios/siouxfalls/cablecar.xml}. Arguments: {@code --output <dir> --iterations <n> [--config <file>] [--help]}. There is no capacity
 * learning and no comparison run; the example shows that the extension works on a realistic scenario.
 */
public final class RunCablecarSiouxFalls {

	static final Path CONFIG = Path.of("scenarios", "siouxfalls", "config.xml");

	private RunCablecarSiouxFalls() {
	}

	static final String USAGE = "usage: RunCablecarSiouxFalls --output <dir> --iterations <n> [--config <file>] [--help]"
		+ System.lineSeparator() + "  --output <dir>      output directory (an existing one is deleted)"
		+ System.lineSeparator() + "  --iterations <n>    last iteration"
		+ System.lineSeparator() + "  --config <file>     MATSim config, default " + CONFIG
		+ System.lineSeparator() + "  --help              print this text and exit";

	public static void main(String[] args) {
		String output = null;
		Integer iterations = null;
		String config = CONFIG.toString();
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--help", "-h" -> {
					System.out.println(USAGE);
					return;
				}
				case "--output" -> output = value(args, ++i);
				case "--iterations" -> iterations = Integer.valueOf(value(args, ++i));
				case "--config" -> config = value(args, ++i);
				default -> throw new IllegalArgumentException("Unknown argument " + args[i] + System.lineSeparator() + USAGE);
			}
		}
		if (output == null || iterations == null) {
			throw new IllegalArgumentException(USAGE);
		}
		run(config, output, iterations);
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
		Config config = ConfigUtils.loadConfig(configFile, new CablecarConfigGroup(), new SBBTransitConfigGroup());
		ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class).setDeterministicServiceModes(Set.of("cablecar"));
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCablecarFile("cablecar.xml");
		config.transit().setRoutingAlgorithmType(TransitRoutingAlgorithmType.SwissRailRaptor);
		config.controller().setOutputDirectory(output);
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.controller().setLastIteration(iterations);
		config.controller().setWriteEventsInterval(50);
		config.controller().setWritePlansInterval(50);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteAnalysisInterval(10);
		return config;
	}

	public static void run(String output, int iterations) {
		run(CONFIG.toString(), output, iterations);
	}

	public static void run(String configFile, String output, int iterations) {
		Config config = createConfig(configFile, output, iterations);
		Scenario scenario = ScenarioUtils.loadScenario(config);
		CablecarSupplyBuilder.addCablecars(scenario);
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.run();
	}
}
