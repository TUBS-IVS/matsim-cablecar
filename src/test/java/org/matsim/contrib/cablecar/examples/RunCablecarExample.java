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

import java.util.Locale;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample.GridProfile;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.controler.Controler;
import org.matsim.core.utils.misc.Time;

/**
 * Runs the grid scenario with the cable car. Arguments: {@code --profile fixed|routed|learning --output <dir>}.
 * The fixed profile uses handcrafted routes, the routed profile lets SwissRailRaptor route the travelers, and the
 * learning profile adds Raptor capacity constraints and ten iterations of replanning.
 */
public final class RunCablecarExample {

	private RunCablecarExample() {
	}

	public static void main(String[] args) {
		GridProfile profile = null;
		String output = null;
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--profile" -> profile = GridProfile.valueOf(value(args, ++i).toUpperCase(Locale.ROOT));
				case "--output" -> output = value(args, ++i);
				default -> throw new IllegalArgumentException("Unknown argument " + args[i]
					+ "; usage: --profile fixed|routed|learning --output <dir>");
			}
		}
		if (profile == null || output == null) {
			throw new IllegalArgumentException("usage: --profile fixed|routed|learning --output <dir>");
		}
		run(profile, output);
	}

	private static String value(String[] args, int i) {
		if (i >= args.length) {
			throw new IllegalArgumentException("Missing value after " + args[i - 1]);
		}
		return args[i];
	}

	public static void run(GridProfile profile, String output) {
		Config config = CreateCablecarGridExample.createConfig(output, "grid-cablecar.xml");
		if (profile == GridProfile.LEARNING) {
			ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
			config.controller().setLastIteration(10);
			config.replanning().clearStrategySettings();
			config.replanning().addStrategySettings(strategy("BestScore", 0.8));
			config.replanning().addStrategySettings(strategy("ReRoute", 0.2));
		}
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		double firstEnd = Time.parseTime("07:00:00");
		switch (profile) {
			case FIXED -> CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 20, firstEnd, 4.0, "fixed_");
			case ROUTED -> CreateCablecarGridExample.addRoutedTravelers(scenario, "routed_", 20,
				new Coord(1050, 2010), new Coord(3900, 3010), firstEnd, 4.0);
			case LEARNING -> CreateCablecarGridExample.addRoutedTravelers(scenario, "learning_", 100,
				new Coord(1050, 2010), new Coord(3900, 3010), firstEnd, 2.0);
		}
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
		controler.addOverridingModule(new CablecarModule());
		controler.run();
	}

	private static StrategySettings strategy(String name, double weight) {
		StrategySettings settings = new StrategySettings();
		settings.setStrategyName(name);
		settings.setWeight(weight);
		return settings;
	}
}
