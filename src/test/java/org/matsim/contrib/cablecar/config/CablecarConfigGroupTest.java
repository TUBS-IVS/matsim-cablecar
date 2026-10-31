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
import java.util.List;
import java.util.Optional;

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

	@Test
	void theAnalysisSettingsDefaultToTodaysValues() {
		CablecarConfigGroup group = new CablecarConfigGroup();
		CablecarConfigGroup.EvaluationParameterSet analysis = group.getEvaluationParameters();
		assertThat(analysis.getWaitBoundsMinutes()).isEqualTo("5,10,15,20,30");
		assertThat(analysis.getAreaBoundsSquareMeters()).isEqualTo("1.2,0.9,0.7,0.3,0.2");
		assertThat(analysis.getPeakWindowMinutes()).isEqualTo(60);
		assertThat(analysis.getBinMinutes()).isEqualTo(15);
		assertThat(analysis.getModeShiftBaselineTrips()).isNull();
		assertThat(group.getAutoAreaPerPersonSquareMeters()).isEqualTo(0.30);
		assertThat(group.isWritePassengerFile()).isTrue();
		assertThat(group.isWriteTrajectories()).isTrue();
		assertThat(group.isWriteVehicleAnimation()).isTrue();
		assertThat(group.getFareParameters().getClassAttribute()).isEqualTo("age");

		Config config = ConfigUtils.createConfig();
		config.addModule(group);
		assertThat(AnalysisSettings.of(config)).isEqualTo(AnalysisSettings.DEFAULTS);
		assertThat(AnalysisSettings.DEFAULTS.waitBoundsMinutes()).containsExactly(5.0, 10.0, 15.0, 20.0, 30.0);
		assertThat(AnalysisSettings.DEFAULTS.areaBoundsSquareMeters()).containsExactly(1.20, 0.90, 0.70, 0.30, 0.20);
		assertThat(AnalysisSettings.DEFAULTS.binSeconds()).isEqualTo(900);
		assertThat(AnalysisSettings.DEFAULTS.modeShiftBaselineTrips()).isEmpty();
	}

	@Test
	void theAnalysisSettingsSurviveAWriteAndReadAndTheCommandLine() throws IOException {
		Config config = ConfigUtils.createConfig();
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		CablecarConfigGroup.EvaluationParameterSet analysis = group.getEvaluationParameters();
		analysis.setWaitBoundsMinutes("4, 8, 12.5, 20, 40");
		analysis.setAreaBoundsSquareMeters("2,1.5,1,0.5,0.25");
		analysis.setPeakWindowMinutes(30);
		analysis.setModeShiftBaselineTrips("base/output_trips.csv.gz");
		group.setAutoAreaPerPersonSquareMeters(0.5);
		group.setWritePassengerFile(false);
		group.setWriteTrajectories(false);
		group.setWriteVehicleAnimation(false);
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setClassAttribute("ageGroup");
		group.addParameterSet(fare);

		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path file = dir.resolve("config.xml");
		new ConfigWriter(config).write(file.toString());
		Config read = ConfigUtils.loadConfig(file.toUri().toURL(), new CablecarConfigGroup());
		ConfigUtils.applyCommandline(read, new String[] { "--config:cablecar.evaluation[*=*].binMinutes=30",
				"--config:cablecar.analysis=false" });

		CablecarConfigGroup back = ConfigUtils.addOrGetModule(read, CablecarConfigGroup.class);
		assertThat(back.getParameterSets(CablecarConfigGroup.EvaluationParameterSet.TYPE)).hasSize(1);
		assertThat(back.isAnalysis()).isFalse();
		assertThat(back.getAutoAreaPerPersonSquareMeters()).isEqualTo(0.5);
		assertThat(back.getFareParameters().getClassAttribute()).isEqualTo("ageGroup");
		AnalysisSettings settings = AnalysisSettings.of(read);
		assertThat(settings.waitBoundsMinutes()).containsExactly(4.0, 8.0, 12.5, 20.0, 40.0);
		assertThat(settings.areaBoundsSquareMeters()).containsExactly(2.0, 1.5, 1.0, 0.5, 0.25);
		assertThat(settings.peakWindowMinutes()).isEqualTo(30);
		assertThat(settings.binMinutes()).isEqualTo(30);
		assertThat(settings.modeShiftBaselineTrips()).map(URL::toString).hasValue(dir.resolve("base/output_trips.csv.gz")
				.toUri().toURL().toString());
		assertThat(List.of(settings.writePassengerFile(), settings.writeTrajectories(), settings.writeVehicleAnimation()))
				.containsOnly(false);
	}

	@Test
	void invalidAnalysisSettingsAreRejectedWithTheParameterName() {
		CablecarConfigGroup.EvaluationParameterSet analysis = new CablecarConfigGroup.EvaluationParameterSet();
		assertThatThrownBy(() -> analysis.setWaitBoundsMinutes("5,10,15,20")).hasMessageContaining("cablecar.evaluation.waitBoundsMinutes")
				.hasMessageContaining("5 values");
		assertThatThrownBy(() -> analysis.setWaitBoundsMinutes("5,10,10,20,30")).hasMessageContaining("strictly ascending");
		assertThatThrownBy(() -> analysis.setWaitBoundsMinutes("0,10,15,20,30")).hasMessageContaining("above 0");
		assertThatThrownBy(() -> analysis.setWaitBoundsMinutes("5,ten,15,20,30")).hasMessageContaining("waitBoundsMinutes");
		assertThatThrownBy(() -> analysis.setAreaBoundsSquareMeters("0.2,0.3,0.7,0.9,1.2"))
				.hasMessageContaining("cablecar.evaluation.areaBoundsSquareMeters").hasMessageContaining("strictly descending");
		assertThatThrownBy(() -> analysis.setPeakWindowMinutes(0)).hasMessageContaining("cablecar.evaluation.peakWindowMinutes");
		assertThatThrownBy(() -> analysis.setBinMinutes(-15)).hasMessageContaining("cablecar.evaluation.binMinutes");
		assertThatThrownBy(() -> analysis.setBinMinutes(25)).hasMessageContaining("cablecar.evaluation.binMinutes")
				.hasMessageContaining("must divide 60");
		CablecarConfigGroup group = new CablecarConfigGroup();
		assertThatThrownBy(() -> group.setAutoAreaPerPersonSquareMeters(0))
				.hasMessageContaining("cablecar.autoAreaPerPersonSquareMeters");
		assertThatThrownBy(() -> group.setAutoAreaPerPersonSquareMeters(Double.NaN))
				.hasMessageContaining("cablecar.autoAreaPerPersonSquareMeters");
		assertThatThrownBy(() -> group.getFareParameters().setClassAttribute(" "))
				.hasMessageContaining("cablecar.fare.classAttribute");
		assertThatThrownBy(() -> new AnalysisSettings(List.of(5.0, 10.0), AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 60, 15,
				Optional.empty(), true, true, true)).hasMessageContaining("waitBoundsMinutes");
	}

	@Test
	void theDashboardSettingsDefaultToTodaysValues() {
		CablecarConfigGroup group = new CablecarConfigGroup();
		CablecarConfigGroup.DashboardParameterSet dashboard = group.getDashboardParameters();
		assertThat(dashboard.isEnabled()).isTrue();
		assertThat(dashboard.getFlowMapZoom()).isEqualTo(11);
		assertThat(dashboard.getWaitingRadiusMeters()).isEqualTo(50.0);
		assertThat(dashboard.getWaitingBreakpoints()).isEqualTo("1,5,20");
		assertThat(dashboard.getCablecarColor()).isEqualTo("#00E5FF");
		assertThat(dashboard.getOtherPtColor()).isEqualTo("#888888");

		Config config = ConfigUtils.createConfig();
		config.addModule(group);
		assertThat(DashboardSettings.of(config)).isEqualTo(DashboardSettings.DEFAULTS);
		assertThat(DashboardSettings.DEFAULTS.waitingBreakpoints()).containsExactly(1.0, 5.0, 20.0);
	}

	@Test
	void theDashboardSettingsSurviveAWriteAndReadAndTheCommandLine() throws IOException {
		Config config = ConfigUtils.createConfig();
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		CablecarConfigGroup.DashboardParameterSet dashboard = group.getDashboardParameters();
		dashboard.setFlowMapZoom(9);
		dashboard.setWaitingRadiusMeters(20);
		dashboard.setWaitingBreakpoints("2, 6.5, 30");
		dashboard.setCablecarColor("#112233");

		Path dir = Path.of(utils.getOutputDirectory());
		Files.createDirectories(dir);
		Path file = dir.resolve("config.xml");
		new ConfigWriter(config).write(file.toString());
		Config read = ConfigUtils.loadConfig(file.toUri().toURL(), new CablecarConfigGroup());
		ConfigUtils.applyCommandline(read, new String[] { "--config:cablecar.dashboard[*=*].enabled=false",
				"--config:cablecar.dashboard[*=*].otherPtColor=#abcdef" });

		CablecarConfigGroup back = ConfigUtils.addOrGetModule(read, CablecarConfigGroup.class);
		assertThat(back.getParameterSets(CablecarConfigGroup.DashboardParameterSet.TYPE)).hasSize(1);
		DashboardSettings settings = DashboardSettings.of(read);
		assertThat(settings.enabled()).isFalse();
		assertThat(settings.flowMapZoom()).isEqualTo(9);
		assertThat(settings.waitingRadiusMeters()).isEqualTo(20.0);
		assertThat(settings.waitingBreakpoints()).containsExactly(2.0, 6.5, 30.0);
		assertThat(settings.cablecarColor()).isEqualTo("#112233");
		assertThat(settings.otherPtColor()).isEqualTo("#abcdef");
	}

	@Test
	void invalidDashboardSettingsAreRejectedWithTheParameterName() {
		CablecarConfigGroup.DashboardParameterSet dashboard = new CablecarConfigGroup.DashboardParameterSet();
		assertThatThrownBy(() -> dashboard.setWaitingRadiusMeters(4.9)).hasMessageContaining("cablecar.dashboard.waitingRadiusMeters")
				.hasMessageContaining("5.0 to 50.0");
		assertThatThrownBy(() -> dashboard.setWaitingRadiusMeters(50.1)).hasMessageContaining("waitingRadiusMeters");
		assertThatThrownBy(() -> dashboard.setWaitingRadiusMeters(Double.NaN)).hasMessageContaining("waitingRadiusMeters");
		assertThatThrownBy(() -> dashboard.setWaitingBreakpoints("1,5")).hasMessageContaining("cablecar.dashboard.waitingBreakpoints")
				.hasMessageContaining("3 values");
		assertThatThrownBy(() -> dashboard.setWaitingBreakpoints("1,5,5")).hasMessageContaining("strictly ascending");
		assertThatThrownBy(() -> dashboard.setWaitingBreakpoints("0,5,20")).hasMessageContaining("above 0");
		assertThatThrownBy(() -> dashboard.setWaitingBreakpoints("1,x,20")).hasMessageContaining("waitingBreakpoints");
		assertThatThrownBy(() -> dashboard.setFlowMapZoom(0)).hasMessageContaining("cablecar.dashboard.flowMapZoom");
		assertThatThrownBy(() -> dashboard.setFlowMapZoom(23)).hasMessageContaining("flowMapZoom");
		assertThatThrownBy(() -> dashboard.setCablecarColor("cyan")).hasMessageContaining("cablecar.dashboard.cablecarColor")
				.hasMessageContaining("#RRGGBB");
		assertThatThrownBy(() -> dashboard.setOtherPtColor("#12345")).hasMessageContaining("cablecar.dashboard.otherPtColor");
	}

	@Test
	void theSampleSizeCommentNamesTheConstant() {
		String comment = new CablecarConfigGroup().getComments().get("sampleSize");
		assertThat(comment).contains("At least " + CablecarConfigGroup.MIN_SAMPLE_SIZE + " (999 companions per agent)");
	}
}
