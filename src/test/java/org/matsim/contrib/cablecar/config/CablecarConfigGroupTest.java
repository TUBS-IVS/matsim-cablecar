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
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.ConfigWriter;
import org.matsim.core.scenario.ScenarioUtils;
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
	void cablecarFileIsOptionalWithoutACablecar() {
		Config config = ConfigUtils.createConfig();
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		config.checkConsistency();

		Scenario scenario = ScenarioUtils.createScenario(config);
		assertThatThrownBy(() -> CablecarSupplyBuilder.addCablecars(scenario)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("cablecarFile is required");
	}

	@Test
	void fareIsOffByDefault() {
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup().getFareParameters();
		assertThat(fare.getFare()).isZero();
		assertThat(fare.getCablecarSurcharge()).isZero();
		assertThat(fare.isSurchargeInRouting()).isTrue();
		assertThat(fare.getTransactionPartner()).isEqualTo("pt operator");
		assertThat(fare.getFareClasses()).isEmpty();
	}

	@Test
	void theFareParameterSetsSurviveAWriteAndRead() throws IOException {
		Config config = ConfigUtils.createConfig();
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.5);
		fare.setCablecarSurcharge(0.5);
		fare.setSurchargeInRouting(false);
		fare.setTransactionPartner("SAM");
		for (int[] ages : new int[][] {{65, 200}, {11, 18}}) {
			CablecarConfigGroup.FareClassParameterSet fareClass = new CablecarConfigGroup.FareClassParameterSet();
			fareClass.setMinAge(ages[0]);
			fareClass.setMaxAge(ages[1]);
			fareClass.setFare(ages[0] == 65 ? 0.75 : 0);
			fare.addParameterSet(fareClass);
		}
		group.addParameterSet(fare);

		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path file = dir.resolve("config.xml");
		new ConfigWriter(config).write(file.toString());
		Config read = ConfigUtils.loadConfig(file.toUri().toURL(), new CablecarConfigGroup());

		CablecarConfigGroup.FareParameterSet back = ConfigUtils.addOrGetModule(read, CablecarConfigGroup.class).getFareParameters();
		assertThat(back.getFare()).isEqualTo(1.5);
		assertThat(back.getCablecarSurcharge()).isEqualTo(0.5);
		assertThat(back.isSurchargeInRouting()).isFalse();
		assertThat(back.getTransactionPartner()).isEqualTo("SAM");
		assertThat(back.getFareClasses()).extracting(CablecarConfigGroup.FareClassParameterSet::getMinAge,
				CablecarConfigGroup.FareClassParameterSet::getMaxAge, CablecarConfigGroup.FareClassParameterSet::getFare)
				.containsExactly(tuple(65, 200, 0.75), tuple(11, 18, 0.0));
	}

	@Test
	void costsFileIsResolvedAgainstTheConfigAndDefaultsToNone() throws IOException {
		CablecarConfigGroup group = new CablecarConfigGroup();
		URL context = new URL("file:/some/dir/config.xml");
		assertThat(group.getCostsFile()).isNull();
		assertThat(group.getCostsFileURL(context)).isNull();
		group.setCostsFile("my-costs.xml");
		assertThat(group.getCostsFileURL(context)).hasToString("file:/some/dir/my-costs.xml");
	}
}
