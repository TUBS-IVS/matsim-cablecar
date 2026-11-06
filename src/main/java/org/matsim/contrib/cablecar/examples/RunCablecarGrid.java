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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample.GridProfile;
import org.matsim.application.MATSimApplication;

/**
 * Writes the grid scenario of a profile into {@code <output>/input} and runs it through {@link RunCablecar} into
 * {@code <output>/run}. Arguments: {@code --profile fixed|routed|learning} (default routed), {@code --output <dir>}
 * (required); every other argument is passed on to {@link RunCablecar} after the defaults, so
 * {@code --iterations} replaces the iterations of the profile (0, or 10 for learning).
 */
public final class RunCablecarGrid {

	private static final String USAGE = "usage: --output <dir> [--profile fixed|routed|learning] [RunCablecar options]";

	private RunCablecarGrid() {
	}

	public static void main(String[] args) {
		int code = run(args);
		if (code != 0) {
			System.exit(code);
		}
	}

	public static int run(String... args) {
		GridProfile profile = GridProfile.ROUTED;
		String output = null;
		List<String> rest = new ArrayList<>();
		try {
			for (int i = 0; i < args.length; i++) {
				switch (args[i]) {
					case "--profile" -> profile = GridProfile.valueOf(value(args, ++i).toUpperCase(Locale.ROOT));
					case "--output" -> output = value(args, ++i);
					default -> rest.add(args[i]);
				}
			}
		} catch (IllegalArgumentException e) {
			System.err.println(e.getMessage() + "; " + USAGE);
			return 2;
		}
		if (output == null) {
			System.err.println("Missing --output; " + USAGE);
			return 2;
		}
		Path dir = Path.of(output);
		CreateCablecarGridExample.writeScenario(dir.resolve("input"), profile);
		List<String> runArgs = new ArrayList<>(List.of("run",
			"--config", dir.resolve("input").resolve("config.xml").toString(),
			"--output", dir.resolve("run").toString()));
		// picocli refuses a repeated option, so the profile's iterations apply only when the caller gave none
		if (rest.stream().noneMatch(a -> a.equals("--iterations") || a.startsWith("--iterations="))) {
			runArgs.addAll(List.of("--iterations", Integer.toString(CreateCablecarGridExample.lastIteration(profile))));
		}
		runArgs.addAll(rest);
		try {
			return MATSimApplication.execute(RunCablecar.class, runArgs.toArray(String[]::new));
		} catch (RuntimeException e) {
			// MATSimApplication.execute throws when the run exits with an error; before Controler.run (prepareConfig,
			// createScenario, prepareScenario) nothing else reports it, so the stack trace follows the one-line message
			System.err.println("RunCablecar failed: " + e.getMessage());
			e.printStackTrace();
			return 1;
		}
	}

	private static String value(String[] args, int i) {
		if (i >= args.length) {
			throw new IllegalArgumentException("Missing value after " + args[i - 1]);
		}
		return args[i];
	}
}
