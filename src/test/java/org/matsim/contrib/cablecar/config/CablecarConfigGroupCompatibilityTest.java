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

package org.matsim.contrib.cablecar.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.testcases.MatsimTestUtils;

/**
 * Pins the {@code cablecar} group of the config file: a config written before the group moved to {@code @Parameter} fields
 * loads unchanged, and the section the output config gets is byte for byte the one that version wrote (names, values,
 * comments and order). The expected sections in {@code src/test/resources/cablecar/config/} were written by the group
 * with {@code @StringGetter}/{@code @StringSetter} methods.
 */
class CablecarConfigGroupCompatibilityTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@ParameterizedTest
	@ValueSource(strings = { "cablecar-group-v2", "cablecar-group-v2-minimal" })
	void anOldConfigLoadsAndIsWrittenUnchanged(String name) throws IOException {
		Config config = ConfigUtils.loadConfig(getClass().getResource("/cablecar/config/" + name + ".xml"),
				new CablecarConfigGroup());
		config.checkConsistency();

		Path dir = Files.createDirectories(Path.of(utils.getOutputDirectory()));
		Path written = dir.resolve(name + "-output_config.xml");
		new ConfigWriter(config).write(written.toString());

		assertThat(cablecarSection(Files.readString(written, StandardCharsets.UTF_8)))
				.isEqualTo(resource("/cablecar/config/" + name + "-written.txt"));
	}

	/** The lines from {@code <module name="cablecar" >} to its {@code </module>}, with \n line ends. */
	private static String cablecarSection(String xml) {
		String text = xml.replace("\r\n", "\n");
		int module = text.indexOf("<module name=\"cablecar\" >");
		assertThat(module).as("the written config has a cablecar module").isGreaterThan(0);
		int start = text.lastIndexOf('\n', module) + 1;
		int end = text.indexOf("</module>", module) + "</module>".length();
		return text.substring(start, end) + "\n";
	}

	private String resource(String name) throws IOException {
		try (InputStream in = getClass().getResourceAsStream(name)) {
			assertThat(in).as(name).isNotNull();
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
	}
}
