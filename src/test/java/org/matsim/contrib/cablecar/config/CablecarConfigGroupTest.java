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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.testcases.MatsimTestUtils;

class CablecarConfigGroupTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void defaultsAndFileResolution() throws IOException, URISyntaxException {
		CablecarConfigGroup defaults = new CablecarConfigGroup();
		assertThat(defaults.getWriteAnalysisInterval()).isEqualTo(1);
		assertThat(defaults.isWriteGeometry()).isTrue();

		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path configFile = dir.resolve("config.xml");
		Files.writeString(configFile, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
				+ "<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">\n"
				+ "<config>\n\t<module name=\"cablecar\">\n\t\t<param name=\"cablecarFile\" value=\"cablecar.xml\"/>\n"
				+ "\t</module>\n</config>\n");
		Config config = ConfigUtils.loadConfig(configFile.toUri().toURL(), new CablecarConfigGroup());
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		URL resolved = group.getCablecarFileURL(config.getContext());
		assertThat(Path.of(resolved.toURI()).toAbsolutePath().normalize())
				.isEqualTo(dir.resolve("cablecar.xml").toAbsolutePath().normalize());
		config.checkConsistency();
	}

	@Test
	void raptorOccupancyFixDefaultsToTrue() {
		assertThat(new CablecarConfigGroup().isRaptorOccupancyFix()).isTrue();
	}

	@Test
	void analysisDefaultsToTrue() {
		assertThat(new CablecarConfigGroup().isAnalysis()).isTrue();
	}

	@Test
	void negativeIntervalIsRejected() {
		Config config = ConfigUtils.createConfig();
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		group.setCablecarFile("cablecar.xml");
		group.setWriteAnalysisInterval(-1);
		assertThatThrownBy(config::checkConsistency).hasMessageContaining("writeAnalysisInterval");
	}

	@Test
	void missingFileIsRejected() {
		Config config = ConfigUtils.createConfig();
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		assertThatThrownBy(config::checkConsistency).hasMessageContaining("cablecarFile");
	}
}
