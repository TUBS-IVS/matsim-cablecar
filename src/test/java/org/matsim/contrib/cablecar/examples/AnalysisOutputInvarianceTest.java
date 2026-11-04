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
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/**
 * Analysis output invariance: the grid run of {@link DefaultsInvarianceTest} with the default configuration writes the same
 * analysis files, byte for byte, as the recorded ones. The fingerprint holds the SHA-256 of every {@code cablecar_*} and {@code output_cablecar*} file of
 * the output (the content of a gzip file, without its header). Not covered:
 * the PNG charts and {@code output_config.xml}, which lists the new settings and so changes on purpose. It pins that a default
 * setting of the analysis keeps today's outputs.
 * The grid fingerprint run has no transferring travelers, so the feeder matching and the stop charts are covered by
 * {@code GridStopChartTest} and the reanalysis test, not by the hashes.
 *
 * <p>A change that alters the outputs on purpose regenerates the file and says why in its commit message:
 * <pre>./mvnw -o -q test -Dtest=AnalysisOutputInvarianceTest -Dcablecar.outputs.update=true</pre>
 * rewrites {@code src/test/resources/cablecar/grid-analysis-outputs.txt}. The test fails in that mode on purpose; re-run without
 * it and review the diff of the file before committing it.
 */
class AnalysisOutputInvarianceTest {

	private static final String UPDATE_PROPERTY = "cablecar.outputs.update";
	private static final String RESOURCE = "cablecar/grid-analysis-outputs.txt";
	private static final Path SOURCE_FILE = Path.of(System.getProperty("basedir", "."), "src", "test", "resources", RESOURCE);

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void defaultGridRunWritesTheRecordedAnalysisFiles() throws IOException {
		String actual = fingerprint(run(utils.getOutputDirectory()));
		if (Boolean.getBoolean(UPDATE_PROPERTY)) {
			Files.writeString(SOURCE_FILE, actual, StandardCharsets.UTF_8);
			fail("analysis output fingerprint updated, re-run without the property");
		}
		String expected;
		try (InputStream in = getClass().getClassLoader().getResourceAsStream(RESOURCE)) {
			assertThat(in).as(RESOURCE + " (create it with -D" + UPDATE_PROPERTY + "=true)").isNotNull();
			expected = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		assertThat(actual.replace("\r\n", "\n")).isEqualTo(expected.replace("\r\n", "\n"));
	}

	/** The grid run of {@link DefaultsInvarianceTest}: two iterations, seed 4711, the default analysis. */
	static Path run(String outputDirectory) {
		Config config = CreateCablecarGridExample.createConfig(outputDirectory, "grid-cablecar.xml");
		config.global().setRandomSeed(4711);
		config.controller().setLastIteration(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 15, Time.parseTime("07:00:00"), 4.0, "fixed_");
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ac_", 10, new Coord(1050, 2010), new Coord(3900, 3010),
			Time.parseTime("07:30:00"), 2);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ca_", 10, new Coord(3900, 3010), new Coord(1050, 2010),
			Time.parseTime("07:30:00"), 2);
		SimulationRun.run(scenario, new CablecarModule());
		return Path.of(outputDirectory);
	}

	/**
	 * One line per {@code cablecar_*} file but the charts and per {@code output_cablecar*} file, sorted by its path relative to the
	 * output: path, then SHA-256.
	 */
	static String fingerprint(Path output) throws IOException {
		StringBuilder sb = new StringBuilder("# SHA-256 of the analysis files of the default grid run (AnalysisOutputInvarianceTest).\n"
			+ "# Regenerate with -D" + UPDATE_PROPERTY + "=true.\n");
		List<Path> files;
		try (Stream<Path> walk = Files.walk(output)) {
			files = walk.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().contains("cablecar_")
				|| p.getFileName().toString().startsWith("output_cablecar"))
				.filter(p -> !p.getFileName().toString().endsWith(".png"))
				// by the relative name, ignoring case: Path order differs between Windows (ignores case) and Linux
				.sorted(java.util.Comparator.comparing((Path p) -> output.relativize(p).toString().replace(java.io.File.separatorChar, '/'),
					String.CASE_INSENSITIVE_ORDER))
				.toList();
		}
		assertThat(files).as("analysis files in " + output).isNotEmpty();
		for (Path file : files) {
			sb.append(output.relativize(file).toString().replace(java.io.File.separatorChar, '/')).append(' ').append(sha256(file)).append('\n');
		}
		return sb.toString();
	}

	private static String sha256(Path file) {
		try (InputStream raw = Files.newInputStream(file);
				InputStream in = file.toString().endsWith(".gz") ? new GZIPInputStream(raw) : raw) {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update(new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest.digest());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
