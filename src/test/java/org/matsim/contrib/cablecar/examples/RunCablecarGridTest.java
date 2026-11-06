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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.matsim.core.utils.io.IOUtils;

class RunCablecarGridTest {

	/** The output directory of a test, emptied first: files of an earlier run must not satisfy the assertions. */
	private static Path out(String name) {
		Path dir = Path.of("test", "output", "RunCablecarGridTest", name);
		if (Files.exists(dir)) {
			IOUtils.deleteDirectoryRecursively(dir);
		}
		return dir;
	}

	@Test
	void theRoutedProfileRunsAndHasRides() throws IOException {
		Path out = out("routed");
		assertThat(RunCablecarGrid.run("--output", out.toString())).isZero();
		assertThat(out.resolve("input/config.xml")).exists();
		Path stats = out.resolve("run/cablecar_stats.csv");
		assertThat(stats).exists();
		assertThat(lastRides(stats)).isGreaterThan(0);
	}

	@Test
	void aSecondRunIntoTheSameOutputSucceeds() {
		Path out = out("twice");
		assertThat(RunCablecarGrid.run("--output", out.toString())).isZero();
		assertThat(RunCablecarGrid.run("--output", out.toString())).isZero();
		assertThat(out.resolve("input/config.xml")).exists();
	}

	@Test
	void theLearningProfileRunsTenIterationsUnlessOverridden() throws IOException {
		Path out = out("learning");
		assertThat(RunCablecarGrid.run("--profile", "learning", "--output", out.toString(),
			"--iterations", "1", "--sample", "0.5")).isZero();
		// the written input keeps the ten iterations of the profile; --iterations replaces them for the run only
		assertThat(Files.readString(out.resolve("input/config.xml"))).containsPattern("name=\"lastIteration\"\\s+value=\"10\"");
		String outputConfig = Files.readString(out.resolve("run/output_config.xml"));
		assertThat(outputConfig).containsPattern("name=\"lastIteration\"\\s+value=\"1\"");
		// the sample log line comes before the controller's log file exists, so --sample shows in the written config
		assertThat(outputConfig).containsPattern("name=\"sampleSize\"\\s+value=\"0.5\"");
	}

	/** Without --sample the learning profile keeps the capacity constraints of the raptor ({@code --sample} below 1 switches them off). */
	@Test
	void theLearningProfileRunsWithCapacityLearning() throws IOException {
		Path out = out("learning-capacity");
		assertThat(RunCablecarGrid.run("--profile", "learning", "--output", out.toString(), "--iterations", "1")).isZero();
		assertThat(Files.readString(out.resolve("run/output_config.xml")))
			.containsPattern("name=\"useCapacityConstraints\"\\s+value=\"true\"");
	}

	@Test
	void anUnknownArgumentIsRefused() {
		Path out = out("unknown");
		assertThat(RunCablecarGrid.run("--output", out.toString(), "--bogus")).isNotZero();
		assertThat(out.resolve("run")).doesNotExist();
	}

	@Test
	void aMissingOutputIsRefused() {
		assertThat(RunCablecarGrid.run("--profile", "routed")).isNotZero();
	}

	private static int lastRides(Path stats) throws IOException {
		List<String> lines = Files.readAllLines(stats);
		String[] header = lines.get(0).split(";");
		int col = List.of(header).indexOf("rides");
		assertThat(col).isGreaterThanOrEqualTo(0);
		return Integer.parseInt(lines.get(lines.size() - 1).split(";")[col].trim());
	}
}
