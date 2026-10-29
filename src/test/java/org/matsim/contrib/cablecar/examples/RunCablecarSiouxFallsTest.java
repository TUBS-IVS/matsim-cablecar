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
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunCablecarSiouxFallsTest {

	@TempDir
	Path tmp;

	@Test
	void helpPrintsTheUsageAndDoesNotRun() throws Exception {
		Path output = tmp.resolve("must-not-exist");
		PrintStream original = System.out;
		ByteArrayOutputStream captured = new ByteArrayOutputStream();
		System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
		try {
			RunCablecarSiouxFalls.main(new String[] {"--help", "--output", output.toString(), "--iterations", "0"});
		} finally {
			System.setOut(original);
		}
		String text = captured.toString(StandardCharsets.UTF_8);
		assertThat(text).contains("--config").contains("--output").contains("--iterations");
		assertThat(Files.exists(output)).isFalse();
	}

	@Test
	void unknownArgumentFailsWithTheUsageAndDoesNotRun() {
		Path output = tmp.resolve("must-not-exist");
		assertThatThrownBy(() -> RunCablecarSiouxFalls.main(new String[] {"--bogus", "--output", output.toString()}))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown argument --bogus")
			.hasMessageContaining("--output");
		assertThat(Files.exists(output)).isFalse();
	}
}
