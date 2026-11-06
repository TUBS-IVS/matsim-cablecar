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

import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample.GridProfile;
import org.matsim.core.config.Config;
import org.matsim.core.controler.Controler;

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
		CreateCablecarGridExample.applyProfile(config, profile);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addProfileTravelers(scenario, profile);
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.run();
	}
}
