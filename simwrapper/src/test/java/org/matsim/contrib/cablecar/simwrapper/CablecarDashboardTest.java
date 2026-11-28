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

package org.matsim.contrib.cablecar.simwrapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.analysis.CablecarReanalysis;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.TerminationCriterion;
import org.matsim.core.controler.listener.IterationStartsListener;
import org.matsim.simwrapper.DashboardProvider;
import org.matsim.testcases.MatsimTestUtils;

/** The dashboard module (B8): the provider, and the command on the output of a grid run. */
class CablecarDashboardTest {

	private static final List<String> FILE_ENDINGS = List.of(".csv", ".csv.gz", ".json", ".json.gz", ".geojson", ".png", ".xml",
		".xml.gz", ".zst");

	/** The most a dashboard file of the grid example may have; the color arrays of one chart per bar make about 20 KB of it. */
	private static final long MAX_YAML_BYTES = 40_000;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void theProviderAddsTheDashboardWhenACablecarRuns() {
		Config withCablecar = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "with",
			"fixture-6seat.xml");
		Config without = ConfigUtils.createConfig();

		CablecarDashboardProvider provider = new CablecarDashboardProvider();
		assertThat(provider.getDashboards(withCablecar, null)).hasSize(1).first().isInstanceOf(CablecarDashboard.class);
		assertThat(provider.getDashboards(without, null)).isEmpty();
		assertThat(without.getModules()).doesNotContainKey(CablecarConfigGroup.GROUP_NAME);

		// SimWrapper finds the provider through the service file
		assertThat(ServiceLoader.load(DashboardProvider.class).stream()
			.anyMatch(p -> p.type().equals(CablecarDashboardProvider.class))).isTrue();
	}

	@Test
	void theCliWritesTheDashboardForAFinishedRun() throws IOException {
		Path run = gridRun("finished");

		Path yaml = CablecarDashboardCli.write(run, run);

		assertThat(yaml).isEqualTo(run.resolve("dashboard-cablecar.yaml")).exists();
		assertThat(run.resolve(CablecarReanalysis.DEFAULT_OUTPUT)).doesNotExist(); // the run's own files were used
		assertDashboard(yaml);
	}

	@Test
	void theCliReanalysesARunWithoutAnalysisFiles() throws IOException {
		Path run = gridRun("v1like");
		try (Stream<Path> files = Files.walk(run)) {
			for (Path file : files.filter(p -> p.getFileName().toString().contains("cablecar_")).toList()) {
				if (!file.getFileName().toString().equals("output_cablecar.xml")
					&& !file.getFileName().toString().equals("cablecar_geometry.geojson")) {
					Files.delete(file);
				}
			}
		}
		assertThat(CablecarDashboardCli.hasAnalysisFiles(run)).isFalse();

		Path yaml = CablecarDashboardCli.write(run, run);

		assertThat(CablecarDashboardCli.hasAnalysisFiles(run.resolve(CablecarReanalysis.DEFAULT_OUTPUT))).isTrue();
		assertDashboard(yaml);
	}

	/**
	 * The dashboard has the seven tabs in order, every file it names exists next to it, the keys the SimWrapper plugins read
	 * are there ({@link #assertPluginKeys}), and the file is small: it once had 176 KB, 89 % of them padding.
	 */
	private static void assertDashboard(Path yaml) throws IOException {
		JsonNode root = new YAMLMapper().readTree(yaml.toFile());
		List<String> tabs = new ArrayList<>();
		root.get("subtabs").forEach(t -> tabs.add(t.get("title").asText()));
		assertThat(tabs).containsExactly(CablecarDashboard.TABS);

		// a tab that has rows must show data: its rows name at least one file, and every file named exists
		for (JsonNode tab : root.get("subtabs")) {
			List<String> references = new ArrayList<>();
			for (JsonNode row : tab.get("rows")) {
				collectFileReferences(root.get("layout").get(row.asText()), references);
			}
			assertThat(references).as("files named in the tab " + tab.get("title").asText()).isNotEmpty();
			for (String reference : references) {
				assertThat(yaml.resolveSibling(reference)).as("file named in the dashboard: " + reference).exists();
			}
		}
		assertPluginKeys(root);
		assertThat(Files.size(yaml)).as("size of the dashboard file").isLessThan(MAX_YAML_BYTES);
	}

	/**
	 * The keys of the three views that rely on SimWrapper plugins which only a browser can run, as the source of SimWrapper
	 * v4.8.2 reads them: a file that exists says nothing about whether the plugin finds its keys.
	 */
	private static void assertPluginKeys(JsonNode root) {
		Set<String> seen = new HashSet<>();
		for (JsonNode views : root.get("layout")) {
			for (JsonNode view : views) {
				String type = view.get("type").asText();
				seen.add(type);
				switch (type) {
					case "xytime" -> {
						// XyTime.vue takes a radius of 5 to 50 metres, in metres on the map, and the view sets the map to zoom 6
						// after loading, where a dot is far below a pixel: only the largest radius, 50, is of any use. It also
						// needs one color more than it has breakpoints.
						assertThat(view.get("radius").asDouble()).as("radius of the waiting points, metres").isEqualTo(50.0);
						JsonNode breakpoints = view.get("breakpoints");
						assertThat(breakpoints.get("colors")).as("colors of the waiting points").hasSize(breakpoints.get("values").size() + 1);
						assertThat(view.get("file").asText()).endsWith(".xyt.csv");
					}
					case "flowmap" -> {
						// Flowmap.vue: center is [lon, lat], the locations come from boundaries joined by boundariesJoinCol, and
						// every metric names the columns of its dataset
						assertThat(view.get("center")).as("center of the flow map").hasSize(2);
						assertThat(view.get("center").get(0).asDouble()).isBetween(-180.0, 180.0);
						assertThat(view.get("center").get(1).asDouble()).isBetween(-90.0, 90.0);
						assertThat(view.get("zoom").asDouble()).as("zoom of the flow map").isBetween(5.0, 15.0);
						// the station points alone, not cablecar_map.geojson: the plugin makes a location of every feature, and the
						// section lines of the map file have no id
						assertThat(view.get("boundaries").asText()).isEqualTo("analysis/cablecar/cablecar_flow_stations.geojson");
						assertThat(view.get("boundariesJoinCol").asText()).isEqualTo("id");
						assertThat(view.get("metrics")).isNotEmpty();
						for (JsonNode metric : view.get("metrics")) {
							List<String> keys = new ArrayList<>();
							metric.fieldNames().forEachRemaining(keys::add);
							// in this order, the same in every run
							assertThat(keys).containsExactly("label", "dataset", "origin", "destination", "flow", "colorScheme");
						}
					}
					case "transit" -> {
						assertThat(view.get("network").asText()).endsWith(".xml.gz");
						assertThat(view.get("transitSchedule").asText()).endsWith(".xml.gz");
						// the viewer takes the first rule that matches a route: the cable car, then every other line
						JsonNode rules = view.get("customRouteTypes");
						assertThat(rules).hasSizeGreaterThanOrEqualTo(2);
						assertThat(rules.get(0).get("match").get("transportMode").get(0).asText()).isEqualTo("cablecar");
						assertThat(rules.get(rules.size() - 1).get("match").get("id").get(0).asText()).isEqualTo("**");
					}
					default -> {
					}
				}
			}
		}
		assertThat(seen).contains("xytime", "flowmap", "transit");
	}

	@Test
	void everyTabReferencesExistingFiles() throws IOException {
		Path run = gridRun("tabs");
		Path yaml = CablecarDashboardCli.write(run, run);
		JsonNode root = new YAMLMapper().readTree(yaml.toFile());
		for (JsonNode tab : root.get("subtabs")) {
			assertThat(tab.get("rows").size()).as("rows of " + tab.get("title").asText()).isGreaterThan(0);
		}
		assertDashboard(yaml);
		// the extra files the views need are written next to the run's outputs
		assertThat(run.resolve("analysis/cablecar/cablecar_kpi_tiles.csv")).exists();
		assertThat(run.resolve("analysis/cablecar/cablecar_sankey.csv")).exists();
		assertThat(run.resolve("analysis/cablecar/cablecar_waiting_points.xyt.csv")).exists();
		// the transit viewer is given gzip copies of the zstd network and schedule of the run
		assertThat(run.resolve("analysis/cablecar/output_network.xml.gz")).exists();
		assertThat(run.resolve("analysis/cablecar/output_transitSchedule.xml.gz")).exists();
		assertThat(Files.readString(yaml)).contains("network: analysis/cablecar/output_network.xml.gz")
			.contains("transitSchedule: analysis/cablecar/output_transitSchedule.xml.gz");
	}

	/** SimWrapper configures the dashboard when the run starts: the files are then named, not there yet. */
	@Test
	void aDashboardGeneratedAtStartupNamesTheFilesTheRunWillWrite() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "startup");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		config.controller().setLastIteration(3);
		List<org.matsim.simwrapper.Dashboard> dashboards = new CablecarDashboardProvider().getDashboards(config, null);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		dashboards.forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		String yaml = Files.readString(singleYaml(out));
		assertThat(yaml).doesNotContain("not available for this run");
		// every file is named in analysis/cablecar, the three per-iteration ones too: the run may end before iteration 3
		assertThat(yaml).contains("analysis/cablecar/cablecar_vehicles.json.gz", "analysis/cablecar/cablecar_costs.csv",
			"analysis/cablecar/cablecar_transfers.csv", "analysis/cablecar/cablecar_kpi_tiles.csv",
			"analysis/cablecar/cablecar_sankey.csv", "analysis/cablecar/cablecar_waiting_points.xyt.csv",
			"analysis/cablecar/output_network.xml.gz");
		assertThat(yaml).doesNotContain("ITERS/it.");
		assertThat(out.resolve("analysis")).doesNotExist();
		// the keys the plugins read are there at startup as well: the center from the specification, the radius, the files
		assertPluginKeys(new YAMLMapper().readTree(singleYaml(out).toFile()));
	}

	/**
	 * The defaults of the parameter set cablecar.dashboard are the values the dashboard had before it had settings: the file of a
	 * run that starts, with the grid example's config, is the one of before (src/test/resources/golden). The order of the keys
	 * of a view changes from one JVM run to the next (SimWrapper writes them from hash maps), so the file is compared as the
	 * tree it holds, with every value and every list in order.
	 */
	@Test
	void theDashboardFileOfADefaultRunIsTheOneOfBeforeTheSettings() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "pinned");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		config.controller().setLastIteration(3);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		try (var golden = getClass().getResourceAsStream("/golden/dashboard-cablecar-startup.yaml")) {
			assertThat(golden).as("the golden file").isNotNull();
			YAMLMapper yaml = new YAMLMapper();
			assertThat(yaml.readTree(singleYaml(out).toFile())).isEqualTo(yaml.readTree(golden));
		}
	}

	/** The provider reads cablecar.dashboard from the config of the run: no dashboard when it is off, the settings in the file. */
	@Test
	void theProviderReadsTheDashboardSettingsOfTheConfig() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "settings");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		CablecarConfigGroup.DashboardParameterSet set = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)
			.getDashboardParameters();
		set.setEnabled(false);
		assertThat(new CablecarDashboardProvider().getDashboards(config, null)).isEmpty();

		set.setEnabled(true);
		set.setFlowMapZoom(9);
		set.setWaitingRadiusMeters(20);
		set.setWaitingBreakpoints("2,6.5,30");
		set.setCablecarColor("#112233");
		set.setOtherPtColor("#445566");
		config.controller().setLastIteration(3);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		assertSettingsInYaml(Files.readString(singleYaml(out)));
	}

	/** The command reads the same settings from the output_config.xml of the run (the file a run writes with its group). */
	@Test
	void theCliReadsTheDashboardSettingsOfTheOutputConfig() throws IOException {
		Path run = gridRun("cli-settings");
		Path outputConfig = run.resolve("output_config.xml");
		String xml = Files.readString(outputConfig);
		assertThat(xml).contains("<parameterset type=\"dashboard\"");
		Config config = ConfigUtils.loadConfig(outputConfig.toString(), new CablecarConfigGroup());
		ConfigUtils.applyCommandline(config, new String[] { "--config:cablecar.dashboard[*=*].flowMapZoom=9",
			"--config:cablecar.dashboard[*=*].waitingRadiusMeters=20", "--config:cablecar.dashboard[*=*].waitingBreakpoints=2,6.5,30",
			"--config:cablecar.dashboard[*=*].cablecarColor=#112233", "--config:cablecar.dashboard[*=*].otherPtColor=#445566" });
		new org.matsim.core.config.ConfigWriter(config).write(outputConfig.toString());

		assertSettingsInYaml(Files.readString(CablecarDashboardCli.write(run, run)));
	}

	private static void assertSettingsInYaml(String yaml) throws IOException {
		assertThat(yaml).contains("zoom: 9", "radius: 20.0", "- 2.0", "- 6.5", "- 30.0", "color: \"#112233\"", "color: \"#445566\"")
			.doesNotContain("zoom: 11", "radius: 50.0", "color: \"#888888\"");
		List<String> texts = new ArrayList<>();
		new YAMLMapper().readTree(yaml).findValues("description").forEach(n -> texts.add(n.asText()));
		assertThat(texts).anyMatch(t -> t.contains("Grey: fewer than 2 persons, cyan: 2 to 6.5, violet: 6.5 to 30, magenta: 30 and more")
			&& t.contains("The dots are 20 m in radius"));
	}

	/** The peak window of the LOS chart is named as such, with the length the run's peakWindowMinutes gives. */
	@Test
	void theLosChartNamesThePeakWindowWithItsLength() throws IOException {
		Path run = gridRun("peak-window");
		assertThat(Files.readString(CablecarDashboardCli.write(run, run))).contains("peak window (60 min)")
			.doesNotContain("peak hour");
	}

	/** {@code --iteration N} shows iteration N and not the last one; the iteration must have its analysis files. */
	@Test
	void theCliShowsTheIterationItIsGiven() throws IOException {
		Path run = gridRun("cli-iteration", false, 3, endsAfterIteration(1), withFewerRidersInIteration(1, 3));
		Path out = Path.of(utils.getOutputDirectory(), "cli-iteration-dashboard");

		CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--out", out.toString(), "--iteration", "0" });

		Path data = out.resolve("analysis/cablecar");
		assertCopiesAreOfIteration(run, data, 0, 1);
		assertThat(DashboardData.read(data.resolve(DashboardData.KPI_TILES)))
			.contains(Map.of("title", "Rides a day", "value", "8"));
		assertThat(DashboardData.read(data.resolve(DashboardData.LINE_KPIS))).singleElement()
			.satisfies(row -> assertThat(row).containsEntry("line", "L1").containsEntry("rides", "8"));
		var history = DashboardData.read(data.resolve(DashboardData.HISTORY));
		assertThat(history).extracting(row -> row.get("iteration")).containsExactly("0", "1");
		assertThat(history).extracting(row -> row.get("rides")).containsExactly("8", "5");
		for (var row : history) {
			String it = row.get("iteration");
			var costs = DashboardData.read(run.resolve("ITERS/it." + it + "/" + it + ".cablecar_costs.csv"));
			assertThat(Double.parseDouble(row.get("costPerDay")))
				.isCloseTo(Double.parseDouble(costs.getFirst().get("total")), within(0.00005));
		}
		assertThatThrownBy(() -> CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--out", out.toString(),
			"--iteration", "2" })).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("iteration 2");
	}

	@Test
	void theHighestLineP95AndMissingStationGradesReachTheDashboard() throws IOException {
		Path run = Path.of(utils.getOutputDirectory());
		Path it = Files.createDirectories(run.resolve("ITERS/it.0"));
		Files.writeString(it.resolve("0.cablecar_stations.csv"), """
			station;route;boardings;alightings;losA;peakLosA;areaLos
			A;AB;0;1;;;
			B;BA;1;0;0;1;B
			""");
		Files.writeString(run.resolve("cablecar_stats.csv"), """
			iteration;line;rides;waitP95;cabinRuns;peakHour;maxQueue
			0;L1;8;60;4;09:00;2
			0;L2;2;240;2;09:00;1
			1;L1;5;30;4;09:00;1
			""");

		Path out = run.resolve("dashboard");
		DashboardData.write(new RunFiles(run, run), out);
		assertThat(DashboardData.read(out.resolve(DashboardData.KPI_TILES)))
			.contains(Map.of("title", "Highest line P95 wait (s)", "value", "240.0"));
		assertThat(DashboardData.read(out.resolve(DashboardData.HISTORY)))
			.extracting(row -> row.get("waitP95")).containsExactly("240", "30");
		assertThat(DashboardData.read(out.resolve(DashboardData.STATION_SUMMARY))).satisfiesExactly(
			row -> assertThat(row).containsEntry("losA", "").containsEntry("peakLosA", "").containsEntry("areaLos", ""),
			row -> assertThat(row).containsEntry("losA", "0.0").containsEntry("peakLosA", "100.0").containsEntry("areaLos", "B"));
	}

	/**
	 * {@code --iteration 0} on a run of two iterations shows iteration 0 but keeps the run's last iteration for the charts over
	 * the iterations: every chart still has one color per bar, and the tiles name the iteration they show.
	 */
	@Test
	void anEarlierIterationKeepsTheColorsOfTheChartsOverTheIterations() throws IOException {
		Path run = gridRun("cli-iteration-colors", false, 3, endsAfterIteration(1), withFewerRidersInIteration(1, 3));
		Path out = Path.of(utils.getOutputDirectory(), "cli-iteration-colors-dashboard");

		CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--out", out.toString(), "--iteration", "0" });

		Path yaml = out.resolve("dashboard-cablecar.yaml");
		assertColorsMatchTheRows(yaml);
		assertThat(Files.readString(yaml)).contains("Key figures of iteration 0").doesNotContain("last iteration");
	}

	/** {@code --iteration N} for an iteration the run does not have fails before any reanalysis. */
	@Test
	void anIterationTheRunDoesNotHaveFailsBeforeAReanalysis() throws IOException {
		Path run = gridRun("cli-iteration-unknown");
		try (Stream<Path> files = Files.walk(run)) {
			for (Path file : files.filter(p -> p.getFileName().toString().contains("cablecar_")).toList()) {
				if (!file.getFileName().toString().equals("output_cablecar.xml")
					&& !file.getFileName().toString().equals("cablecar_geometry.geojson")) {
					Files.delete(file);
				}
			}
		}
		assertThatThrownBy(() -> CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--iteration", "7" }))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("iteration 7").hasMessageContaining("[0]");
		assertThat(run.resolve(CablecarReanalysis.DEFAULT_OUTPUT)).doesNotExist();
	}

	/** A wrong dashboard value in the output config does not cost the analysis its settings, and the other way round. */
	@Test
	void aWrongSettingOfOneParameterSetKeepsTheOthersValues() throws IOException {
		Path run = Path.of(utils.getOutputDirectory(), "settings-independent");
		Files.createDirectories(run);
		String head = String.join("\n", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
			"<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">", "<config>",
			"	<module name=\"cablecar\">", "");
		String set = "		<parameterset type=\"%s\">\n			<param name=\"%s\" value=\"%s\" />\n		</parameterset>\n";
		String evaluation = set.formatted("evaluation", "binMinutes", "%s");
		String dashboard = set.formatted("dashboard", "flowMapZoom", "%s");
		String tail = "	</module>\n</config>\n";

		Files.writeString(run.resolve("output_config.xml"), head + evaluation.formatted("30") + dashboard.formatted("99") + tail);
		RunFiles badDashboard = new RunFiles(run, run);
		assertThat(badDashboard.analysisSettings().binMinutes()).isEqualTo(30);
		assertThat(badDashboard.dashboardSettings()).isEqualTo(org.matsim.contrib.cablecar.config.DashboardSettings.DEFAULTS);

		Files.writeString(run.resolve("output_config.xml"), head + evaluation.formatted("25") + dashboard.formatted("9") + tail);
		RunFiles badEvaluation = new RunFiles(run, run);
		assertThat(badEvaluation.analysisSettings()).isEqualTo(org.matsim.contrib.cablecar.config.AnalysisSettings.DEFAULTS);
		assertThat(badEvaluation.dashboardSettings().flowMapZoom()).isEqualTo(9);
	}

	/**
	 * The dashboard the command writes for a finished run with the default settings has the values of the one of a run that
	 * starts (zoom, radius, breakpoints, colors); the file is pinned as the tree it holds (see the startup pin).
	 */
	@Test
	void theDashboardFileOfAFinishedDefaultRunIsPinned() throws IOException {
		Path run = gridRun("finished-pinned");
		Path yaml = CablecarDashboardCli.write(run, run);

		try (var golden = getClass().getResourceAsStream("/golden/dashboard-cablecar-finished.yaml")) {
			assertThat(golden).as("the golden file").isNotNull();
			YAMLMapper mapper = new YAMLMapper();
			assertThat(mapper.readTree(yaml.toFile())).isEqualTo(mapper.readTree(golden));
		}
		String text = Files.readString(yaml);
		assertThat(text).contains("zoom: 11", "radius: 50.0", "color: \"#00E5FF\"", "color: \"#888888\"",
			"The dots are 50 m in radius");
	}

	/** {@code --no-reanalysis} fails on a run without analysis files, and writes nothing; a run with them is not affected. */
	@Test
	void theCliFailsWithoutReanalysisOnARunWithoutAnalysisFiles() throws IOException {
		Path run = gridRun("cli-no-reanalysis");
		try (Stream<Path> files = Files.walk(run)) {
			for (Path file : files.filter(p -> p.getFileName().toString().contains("cablecar_")).toList()) {
				if (!file.getFileName().toString().equals("output_cablecar.xml")
					&& !file.getFileName().toString().equals("cablecar_geometry.geojson")) {
					Files.delete(file);
				}
			}
		}

		assertThatThrownBy(() -> CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--no-reanalysis" }))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--no-reanalysis");
		assertThat(run.resolve(CablecarReanalysis.DEFAULT_OUTPUT)).doesNotExist();
		assertThat(run.resolve("dashboard-cablecar.yaml")).doesNotExist();
	}

	@Test
	void theCliWithNoReanalysisUsesTheFilesOfARunThatHasThem() throws IOException {
		Path run = gridRun("cli-no-reanalysis-ok");
		CablecarDashboardCli.main(new String[] { "--run", run.toString(), "--no-reanalysis" });
		assertThat(run.resolve("dashboard-cablecar.yaml")).exists();
	}

	/**
	 * At startup the dashboard cannot count the bars of its charts in a file, so it counts them from what it knows: the
	 * iterations of the run and the stops of the specification. Every trace of a chart has one color per bar the chart can
	 * have, and no more (the arrays were once padded to 256 entries).
	 */
	@Test
	void theLosBarsOfARunThatStartsGetAColorForEveryBarTheyCanHave() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "bars");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		config.controller().setLastIteration(3);
		CablecarSpecification spec = CablecarReaderXMLv1.read(
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFileURL(config.getContext()));
		int stops = spec.lines().stream().flatMap(line -> line.routes().stream()).mapToInt(route -> route.stops().size()).sum();
		assertThat(stops).isGreaterThan(1);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		Map<String, Set<Integer>> colorsOfChart = colorsOfTheLosCharts(new YAMLMapper().readTree(singleYaml(out).toFile()));
		assertThat(colorsOfChart).hasSize(3); // the whole day and the peak hour per station, and the history
		colorsOfChart.forEach((title, counts) -> assertThat(counts).as(title)
			.containsExactly(title.contains("per station") ? stops : 4)); // iterations 0 to 3
	}

	/**
	 * The dashboard is made before the run checks its specification, so it must not fail on one it cannot read. The flow map
	 * then has no center (the plugin finds one itself), the station charts get colors for the default number of stops, and
	 * the log says so.
	 */
	@Test
	void aSpecificationTheDashboardCannotReadLeavesTheFlowMapUncenteredAndTheBarsAtTheDefault() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "unreadable");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)
			.setCablecarFile(out.resolve("missing.xml").toAbsolutePath().toString());
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		Path yaml = singleYaml(out);
		JsonNode flowMap = flowMap(yaml);
		assertThat(flowMap.has("center")).isFalse();
		assertThat(flowMap.get("zoom").asInt()).isEqualTo(11);
		colorsOfTheLosCharts(new YAMLMapper().readTree(yaml.toFile())).forEach((title, counts) -> assertThat(counts).as(title)
			.containsExactly(title.contains("per station") ? 32 : 1)); // the default stops, and iteration 0
	}

	/**
	 * A finished run without a geometry file, or with one that has no station, gives no center for the flow map; the log names
	 * the file (docs/dashboard.md).
	 */
	@Test
	void aRunWithoutStationsInItsGeometryLogsWhyTheFlowMapHasNoCenter() throws IOException {
		Path none = Path.of(utils.getOutputDirectory(), "no-geometry");
		Files.createDirectories(none);
		List<String> messages = new ArrayList<>();
		try (WarningCapture capture = new WarningCapture(messages)) {
			assertThat(DashboardData.stationCenter(new RunFiles(none, none))).isEmpty();
		}
		assertThat(messages).hasSize(1).allSatisfy(m -> assertThat(m).contains("cablecar_geometry.geojson").contains("no center"));

		Path empty = Path.of(utils.getOutputDirectory(), "no-stations");
		Files.createDirectories(empty);
		Files.writeString(empty.resolve("cablecar_geometry.geojson"), "{\"type\":\"FeatureCollection\",\"features\":[]}");
		messages.clear();
		try (WarningCapture capture = new WarningCapture(messages)) {
			assertThat(DashboardData.stationCenter(new RunFiles(empty, empty))).isEmpty();
		}
		assertThat(messages).hasSize(1).allSatisfy(m -> assertThat(m).contains("cablecar_geometry.geojson").contains("no station"));
	}

	/** Collects the warnings that {@link DashboardData} logs. */
	private static final class WarningCapture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

		WarningCapture(List<String> messages) {
			super("dashboardDataCapture", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			context.getConfiguration().addAppender(this);
			context.getConfiguration().getLoggerConfig(DashboardData.class.getName()).addAppender(this, Level.WARN, null);
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			context.getConfiguration().getLoggerConfig(DashboardData.class.getName()).removeAppender(getName());
			context.updateLoggers();
			stop();
		}
	}

	/** The sizes of the color arrays of the traces of every plotly chart that has some, by the title of the chart. */
	private static Map<String, Set<Integer>> colorsOfTheLosCharts(JsonNode root) {
		Map<String, Set<Integer>> colorsOfChart = new HashMap<>();
		for (JsonNode views : root.get("layout")) {
			for (JsonNode view : views) {
				if (!"plotly".equals(view.get("type").asText())) {
					continue;
				}
				for (JsonNode trace : view.get("traces")) {
					JsonNode color = trace.path("marker").path("color");
					if (color.isArray()) {
						colorsOfChart.computeIfAbsent(view.get("title").asText(), k -> new HashSet<>()).add(color.size());
						assertThat(trace.get("marker").path("size").size()).as("marker sizes of " + trace.get("name"))
							.isLessThanOrEqualTo(1);
					}
				}
			}
		}
		return colorsOfChart;
	}

	/**
	 * The flow map goes to the first station at the zoom of the camera it shares with the other maps unless the card names a
	 * center and a zoom. Both ways to make the dashboard give the mean of the stations: a run that starts reads the
	 * specification, a finished run the geometry file.
	 */
	@Test
	void theFlowMapIsCenteredOnTheStationsWhicheverWayTheDashboardIsMade() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "center-live");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);
		JsonNode live = flowMap(singleYaml(out));

		Path run = gridRun("center-finished");
		JsonNode finished = flowMap(CablecarDashboardCli.write(run, run));

		// the mean of the stations by hand, from the geometry file of the run
		double lon = 0;
		double lat = 0;
		int stations = 0;
		for (JsonNode feature : new YAMLMapper().readTree(run.resolve("cablecar_geometry.geojson").toFile()).get("features")) {
			if ("station".equals(feature.get("properties").path("layer").asText())) {
				lon += feature.get("geometry").get("coordinates").get(0).asDouble();
				lat += feature.get("geometry").get("coordinates").get(1).asDouble();
				stations++;
			}
		}
		assertThat(stations).isGreaterThan(1);
		for (JsonNode flowMap : List.of(live, finished)) {
			assertThat(flowMap.get("center").get(0).asDouble()).isCloseTo(lon / stations, within(1e-9));
			assertThat(flowMap.get("center").get(1).asDouble()).isCloseTo(lat / stations, within(1e-9));
			assertThat(flowMap.get("zoom").asInt()).isEqualTo(11);
		}
	}

	private static JsonNode flowMap(Path yaml) throws IOException {
		for (JsonNode views : new YAMLMapper().readTree(yaml.toFile()).get("layout")) {
			for (JsonNode view : views) {
				if ("flowmap".equals(view.get("type").asText())) {
					return view;
				}
			}
		}
		throw new AssertionError("no flow map in " + yaml);
	}

	/**
	 * The flow map makes a location of every feature of its geojson, and the two sections have no id: it is given the
	 * station points alone, and the map card keeps the whole geometry.
	 */
	@Test
	void theFlowMapReadsTheStationPointsAlone() throws IOException {
		Path run = gridRun("flowfile");
		CablecarDashboardCli.write(run, run);

		JsonNode all = new YAMLMapper().readTree(run.resolve("analysis/cablecar/cablecar_map.geojson").toFile());
		JsonNode points = new YAMLMapper().readTree(run.resolve("analysis/cablecar/cablecar_flow_stations.geojson").toFile());

		assertThat(all.get("features")).anySatisfy(f -> assertThat(f.get("geometry").get("type").asText()).isEqualTo("LineString"));
		assertThat(points.get("features")).isNotEmpty().allSatisfy(f -> {
			assertThat(f.get("geometry").get("type").asText()).isEqualTo("Point");
			assertThat(f.get("properties").has("id")).isTrue();
		});
		// every station of the origin-destination file is one of them, which is how the flow map finds its ends
		Set<String> ids = new HashSet<>();
		points.get("features").forEach(f -> ids.add(f.get("properties").get("id").asText()));
		List<Map<String, String>> flows = DashboardData.read(run.resolve("analysis/cablecar/cablecar_od_stations.csv"));
		assertThat(flows).isNotEmpty();
		for (Map<String, String> flow : flows) {
			assertThat(ids).contains(flow.get("from"), flow.get("to"));
		}
	}

	/**
	 * The cabin animation draws the route, the stations as discs and a name plate right of each station as background
	 * layers: the viewer has no point size or text offset, so all three are shapes in meters.
	 */
	@Test
	void theLiveViewDrawsTheRouteTheStationsAndANamePlateRightOfEach() throws IOException {
		Path run = gridRun("livemap");
		CablecarDashboardCli.write(run, run);
		Path dir = run.resolve("analysis/cablecar");
		YAMLMapper mapper = new YAMLMapper();

		JsonNode geometry = mapper.readTree(dir.resolve(DashboardData.MAP_GEOJSON).toFile());
		List<JsonNode> stations = new ArrayList<>();
		int sections = 0;
		for (JsonNode f : geometry.get("features")) {
			if ("Point".equals(f.get("geometry").get("type").asText())) {
				stations.add(f);
			} else {
				sections++;
			}
		}
		assertThat(stations).isNotEmpty();

		JsonNode route = mapper.readTree(dir.resolve(DashboardData.LIVE_ROUTE).toFile()).get("features");
		assertThat(route).hasSize(sections)
			.allSatisfy(f -> assertThat(f.get("geometry").get("type").asText()).isEqualTo("LineString"));

		JsonNode discs = mapper.readTree(dir.resolve(DashboardData.LIVE_STATIONS).toFile()).get("features");
		JsonNode plates = mapper.readTree(dir.resolve(DashboardData.LIVE_LABELS).toFile()).get("features");
		assertThat(discs).hasSize(stations.size());
		assertThat(plates).hasSize(stations.size());
		for (int i = 0; i < stations.size(); i++) {
			JsonNode station = stations.get(i);
			double lon = station.get("geometry").get("coordinates").get(0).asDouble();
			double lat = station.get("geometry").get("coordinates").get(1).asDouble();
			JsonNode props = station.get("properties");
			String name = props.has("name") ? props.get("name").asText() : props.get("id").asText();

			JsonNode ring = discs.get(i).get("geometry").get("coordinates").get(0);
			assertThat(ring.get(0)).isEqualTo(ring.get(ring.size() - 1));
			for (JsonNode p : ring) {
				assertThat(meters(lon, lat, p.get(0).asDouble(), p.get(1).asDouble()))
					.isCloseTo(DashboardData.STATION_RADIUS_METERS, within(0.5));
			}

			JsonNode plate = plates.get(i);
			assertThat(plate.get("properties").get("name").asText()).isEqualTo(name);
			double minLon = Double.MAX_VALUE;
			double minLat = Double.MAX_VALUE;
			double maxLat = -Double.MAX_VALUE;
			for (JsonNode p : plate.get("geometry").get("coordinates").get(0)) {
				minLon = Math.min(minLon, p.get(0).asDouble());
				minLat = Math.min(minLat, p.get(1).asDouble());
				maxLat = Math.max(maxLat, p.get(1).asDouble());
			}
			// right of the disc, and centered on the station's latitude
			assertThat(meters(lon, lat, minLon, lat)).isGreaterThan(DashboardData.STATION_RADIUS_METERS);
			assertThat(minLon).isGreaterThan(lon);
			assertThat((minLat + maxLat) / 2).isCloseTo(lat, within(1e-9));
		}

		JsonNode view = null;
		for (JsonNode row : mapper.readTree(run.resolve("dashboard-cablecar.yaml").toFile()).get("layout")) {
			for (JsonNode el : row) {
				if ("vehicles".equals(el.path("type").asText())) {
					view = el;
				}
			}
		}
		assertThat(view).isNotNull();
		JsonNode layers = view.get("backgroundLayers");
		assertThat(layers.get("route").get("shapes").asText()).isEqualTo("analysis/cablecar/" + DashboardData.LIVE_ROUTE);
		assertThat(layers.get("stations").get("shapes").asText()).isEqualTo("analysis/cablecar/" + DashboardData.LIVE_STATIONS);
		assertThat(layers.get("labels").get("shapes").asText()).isEqualTo("analysis/cablecar/" + DashboardData.LIVE_LABELS);
		assertThat(layers.get("labels").get("label").asText()).isEqualTo("name");
		assertThat(layers.get("labels").get("onTop").asBoolean()).isTrue();
	}

	/** The distance in meters between two WGS 84 points close to each other. */
	private static double meters(double lon0, double lat0, double lon1, double lat1) {
		double dx = (lon1 - lon0) * 111_320.0 * Math.cos(Math.toRadians(lat0));
		double dy = (lat1 - lat0) * 111_320.0;
		return Math.hypot(dx, dy);
	}

	/**
	 * The viewer draws every point of a window of one hour, the newest on top. A queue that has emptied needs a point of its
	 * own with the value 0, or it keeps showing its last dot; a station nobody waited at gets none.
	 */
	@Test
	void anEmptiedQueueGetsAZeroPointAndAStationNobodyWaitedAtGetsNone() throws IOException {
		Path run = Path.of(utils.getOutputDirectory(), "emptied");
		Path iteration = Files.createDirectories(run.resolve("ITERS/it.0"));
		Files.writeString(iteration.resolve("0.cablecar_stations.csv"), "station;route\n"); // makes it.0 the last iteration
		Files.writeString(run.resolve("cablecar_geometry.geojson"), String.join("\n",
			"{\"type\":\"FeatureCollection\",\"features\":[",
			"{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[10.0,50.0]},\"properties\":{\"layer\":\"station\",\"id\":\"A\"}},",
			"{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[10.1,50.1]},\"properties\":{\"layer\":\"station\",\"id\":\"B\"}},",
			"{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[10.2,50.2]},\"properties\":{\"layer\":\"station\",\"id\":\"C\"}}]}"));
		// A waits in minutes 10 and 11, is empty from 12 on; B has people in minute 13 and no row in minute 15; C never has
		Files.writeString(iteration.resolve("0.cablecar_queue_per_minute.csv"), String.join("\n",
			"station;route;minute;waitingInside;waitingOutside",
			"A;AB;10;3;0", "B;AB;10;0;0", "C;AB;10;0;0",
			"A;AB;11;2;0.5", "B;AB;11;0;0", "C;AB;11;0;0",
			"A;AB;12;0;0", "B;AB;12;0;0", "C;AB;12;0;0",
			"A;AB;13;0;0", "B;AB;13;4;0", "C;AB;13;0;0",
			"A;AB;14;0;0", "B;AB;14;1;0", "C;AB;14;0;0",
			"A;AB;15;0;0", "C;AB;15;0;0", ""));

		DashboardData.write(new RunFiles(run, run), run.resolve("analysis/cablecar"));

		List<String> lines = Files.readAllLines(run.resolve("analysis/cablecar/cablecar_waiting_points.xyt.csv"));
		assertThat(lines.subList(0, 2)).containsExactly("# EPSG:4326", "time,x,y,value");
		assertThat(lines.subList(2, lines.size())).containsExactly(
			"600,10.000000,50.000000,3",
			"660,10.000000,50.000000,2.5",
			"720,10.000000,50.000000,0", // A is empty again
			"780,10.100000,50.100000,4",
			"840,10.100000,50.100000,1",
			"900,10.100000,50.100000,0"); // B has no row in minute 15: it is empty as well
	}

	/** The cable car analysis off: the run cannot make the files, so the views say so. */
	@Test
	void withTheAnalysisOffTheViewsAreTextBlocks() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "analysisoff");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		org.matsim.core.config.ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setAnalysis(false);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);
		String yaml = Files.readString(singleYaml(out));
		assertThat(yaml).contains("not available for this run").doesNotContain("cablecar_kpi_tiles.csv");
	}

	/** The whole way: SimWrapperModule generates the dashboard at startup and computes the extra files at shutdown. */
	@Test
	void theDashboardOfARunWithSimWrapperHasEveryFileItNamesAfterShutdown() throws IOException {
		Path run = gridRun("endtoend", true);
		Path yaml = singleYaml(run);
		assertThat(Files.readString(yaml)).doesNotContain("not available for this run");
		assertDashboard(yaml);
		assertThat(run.resolve("analysis/cablecar/cablecar_kpi_tiles.csv")).exists();
	}

	/**
	 * A run planned for the iterations 0 to 3 that a termination criterion ends after iteration 1 writes its per-iteration
	 * files in {@code it.1}. SimWrapper generated the dashboard at startup, when that end was not known, so every file it names
	 * must be one that the data command makes at shutdown, from the last iteration the run really had (I1).
	 */
	@Test
	void theDashboardOfARunThatEndsEarlyNamesOnlyFilesThatExist() throws IOException {
		Path run = gridRun("early", true, 3, endsAfterIteration(1), withFewerRidersInIteration(1, 3));

		assertThat(run.resolve("ITERS/it.1")).isDirectory();
		assertThat(run.resolve("ITERS/it.3")).doesNotExist();
		Path yaml = singleYaml(run);
		assertThat(Files.readString(yaml)).doesNotContain("not available for this run").doesNotContain("ITERS/it.");
		assertDashboard(yaml);
		// the views show the last iteration of the run, it.1 and not it.0
		assertCopiesAreOfIteration(run, run.resolve("analysis/cablecar"), 1, 0);
		assertThat(run.resolve("analysis/cablecar/cablecar_energy_hourly.csv")).exists();
	}

	/**
	 * A run that a termination criterion ended after iteration 1, and the dashboard of the command made beside the run, not
	 * in it: the dashboard names only files under its own directory, every one of them is there, and the copies are those of
	 * the last iteration the run had.
	 */
	@Test
	void theCliMakesTheDashboardOfAnEarlyEndedRunInADirectoryBesideTheRun() throws IOException {
		Path run = gridRun("early-cli", false, 3, endsAfterIteration(1), withFewerRidersInIteration(1, 3));
		Path out = Path.of(utils.getOutputDirectory(), "early-cli-dashboard");
		assertThat(run.resolve("ITERS/it.3")).doesNotExist();

		Path yaml = CablecarDashboardCli.write(run, out);

		assertThat(yaml).isEqualTo(out.resolve("dashboard-cablecar.yaml")).exists();
		assertThat(run.resolve("dashboard-cablecar.yaml")).doesNotExist();
		assertDashboard(yaml); // every file it names exists next to it, that is under out
		List<String> references = new ArrayList<>();
		collectFileReferences(new YAMLMapper().readTree(yaml.toFile()).get("layout"), references);
		assertThat(references).isNotEmpty().allSatisfy(reference -> assertThat(reference).startsWith("analysis/cablecar/"));
		assertCopiesAreOfIteration(run, out.resolve("analysis/cablecar"), 1, 0);
	}

	/**
	 * The three per-iteration files that the dashboard shows are copies of the files of iteration {@code expected}. The files
	 * of the two iterations differ (see {@link #withFewerRidersInIteration}), so that their content tells which of them a
	 * copy comes from.
	 */
	private static void assertCopiesAreOfIteration(Path run, Path copies, int expected, int other) throws IOException {
		for (String name : List.of("cablecar_vehicles.json.gz", "cablecar_transfers.csv", "cablecar_costs.csv")) {
			Path ofExpected = run.resolve("ITERS/it." + expected + "/" + expected + "." + name);
			Path ofOther = run.resolve("ITERS/it." + other + "/" + other + "." + name);
			assertThat(Files.mismatch(ofOther, ofExpected)).as(name + " of it." + other + " and it." + expected + " differ")
				.isNotEqualTo(-1L);
			assertThat(Files.mismatch(copies.resolve(name), ofExpected)).as(name + " is the file of it." + expected)
				.isEqualTo(-1L);
		}
	}

	/** SimWrapper accepts only the files a command declares, so the command must declare every file {@code DashboardData} writes. */
	@Test
	void theCommandDeclaresExactlyTheFilesTheDataWrites() {
		assertThat(DashboardDataCommand.class.getAnnotation(org.matsim.application.CommandSpec.class).produces())
			.containsExactlyInAnyOrder(DashboardData.ALL).doesNotHaveDuplicates();
	}

	/** The transit viewer needs gzip files whatever the compression of the run is (controller.compressionType). */
	@Test
	void theViewerFilesAreGzipForAGzipAndForAnUncompressedRun() throws IOException {
		for (String type : List.of("gzip", "none")) {
			Path run = Files.createDirectories(Path.of(utils.getOutputDirectory(), "compression-" + type));
			String xml = "<network name=\"" + type + "\"/>";
			for (String base : List.of("output_network.xml", "output_transitSchedule.xml")) {
				if (type.equals("gzip")) {
					try (java.io.OutputStream out = new java.util.zip.GZIPOutputStream(Files.newOutputStream(run.resolve(base + ".gz")))) {
						out.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
					}
				} else {
					Files.writeString(run.resolve(base), xml);
				}
			}

			DashboardData.write(new RunFiles(run, run), run.resolve("analysis/cablecar"));

			for (String base : List.of("output_network.xml", "output_transitSchedule.xml")) {
				try (java.io.InputStream in = new java.util.zip.GZIPInputStream(
					Files.newInputStream(run.resolve("analysis/cablecar").resolve(base + ".gz")))) {
					assertThat(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).as(type + " " + base).isEqualTo(xml);
				}
			}
		}
	}

	/**
	 * A MATSim day may run past 24:00. The heatmap has the 24 clock hours, which the dashboard names before the data exist,
	 * so the load of 24:00 and later is shown in the clock hour of the next day (25:00 in the column 01:00), and where it
	 * meets the load of that hour the larger one stays (M5). Nothing is dropped.
	 */
	@Test
	void theHeatmapShowsTheHoursAfterMidnightInTheClockHoursOfTheNextDay() throws IOException {
		Path run = lateRun("heatmap-late");

		List<Map<String, String>> rows = DashboardData.read(run.resolve("analysis/cablecar/cablecar_section_heatmap.csv"));

		assertThat(rows).hasSize(1);
		Map<String, String> row = rows.getFirst();
		assertThat(row.keySet()).containsExactlyElementsOf(Stream.concat(Stream.of("section"), DashboardData.HOURS.stream()).toList());
		assertThat(row.get("section")).isEqualTo("L1 AB A>B");
		assertThat(row).containsEntry("23:00", "50.0"); // the hour of the day, as ever
		assertThat(row).containsEntry("00:00", "80.0"); // 24:00
		assertThat(row).containsEntry("01:00", "90.0"); // 25:00 (90) against the 01:00 of the same day (30)
		assertThat(row).containsEntry("12:00", "0.0");
	}

	/**
	 * The wait bounds and the bin of the dashboard are those of the run's output config (cablecar.evaluation), and the defaults
	 * without one.
	 */
	@Test
	void theWaitBoundsAndTheBinComeFromTheOutputConfig() throws IOException {
		Path plain = lateRun("bounds-default");
		assertThat(DashboardData.read(plain.resolve("analysis/cablecar/cablecar_waits_total.csv")).getFirst())
			.containsEntry("LOS B from 5 min", "5").containsEntry("LOS F from 30 min", "30");

		Path run = Path.of(utils.getOutputDirectory(), "bounds-config");
		Files.createDirectories(run);
		Files.writeString(run.resolve("output_config.xml"), String.join("\n", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
			"<!DOCTYPE config SYSTEM \"http://www.matsim.org/files/dtd/config_v2.dtd\">", "<config>",
			"\t<module name=\"cablecar\">", "\t\t<parameterset type=\"evaluation\">",
			"\t\t\t<param name=\"waitBoundsMinutes\" value=\"4,8,12.5,16,24\" />", "\t\t\t<param name=\"binMinutes\" value=\"30\" />",
			"\t\t</parameterset>", "\t</module>", "</config>", ""));
		lateRun("bounds-config");
		assertThat(DashboardData.read(run.resolve("analysis/cablecar/cablecar_waits_total.csv")).getFirst())
			.containsEntry("LOS B from 4 min", "4").containsEntry("LOS D from 12.5 min", "12.5")
			.containsEntry("LOS F from 24 min", "24").doesNotContainKey("LOS B from 5 min");

		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		simWrapper.addDashboard(new CablecarDashboard(DashboardPlan.finished(new RunFiles(run, run), "")));
		Path out = Files.createDirectories(run.resolve("yaml"));
		simWrapper.generate(out);
		assertThat(Files.readString(singleYaml(out))).contains("Waits per 30 minutes", "LOS B from 4 min")
			.doesNotContain("LOS B from 5 min");
	}

	/** A run that starts with writeVehicleAnimation off gets a text block for the cabin animation; its bin names the wait chart. */
	@Test
	void aRunThatStartsWithoutTheAnimationNamesNoAnimation() throws IOException {
		Path out = Path.of(utils.getOutputDirectory(), "startup-no-animation");
		Files.createDirectories(out);
		Config config = CreateCablecarGridExample.createConfig(out.toString(), "fixture-6seat.xml");
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		group.setWriteVehicleAnimation(false);
		group.getEvaluationParameters().setBinMinutes(20);
		org.matsim.simwrapper.SimWrapper simWrapper = org.matsim.simwrapper.SimWrapper.create();
		new CablecarDashboardProvider().getDashboards(config, null).forEach(simWrapper::addDashboard);
		simWrapper.generate(out);

		String yaml = Files.readString(singleYaml(out));
		assertThat(yaml).doesNotContain("analysis/cablecar/cablecar_vehicles.json.gz").contains("Waits per 20 minutes",
			"Cabins over the day is not available for this run",
			"analysis/cablecar/cablecar_costs.csv");
	}

	/**
	 * A run whose config switched the animation off keeps its own analysis files: no reanalysis, and the Live view shows its
	 * text block. A reanalysis of it writes its effective config, and the dashboard reads the settings from there.
	 */
	@Test
	void theCliKeepsARunWrittenWithoutTheAnimation() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "no-animation", "fixture-6seat.xml");
		config.controller().setWriteEventsInterval(1);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteVehicleAnimation(false);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 8, 0.0, 0.0, "fixed_");
		SimulationRun.run(scenario, new CablecarModule());
		Path run = Path.of(utils.getOutputDirectory(), "no-animation");
		assertThat(run.resolve("ITERS/it.0/0.cablecar_stations.csv")).exists();
		assertThat(run.resolve("ITERS/it.0/0.cablecar_vehicles.json.gz")).doesNotExist();
		assertThat(CablecarDashboardCli.hasAnalysisFiles(run)).isTrue();

		Path yaml = CablecarDashboardCli.write(run, run);

		assertThat(run.resolve(CablecarReanalysis.DEFAULT_OUTPUT)).doesNotExist();
		assertThat(Files.readString(yaml)).contains("Cabins over the day is not available for this run")
			.doesNotContain("analysis/cablecar/cablecar_vehicles.json.gz");
		assertDashboard(yaml);

		Path re = Path.of(utils.getOutputDirectory(), "no-animation-re");
		CablecarReanalysis.reanalyse(run, List.of(0), re, List.of("--config:cablecar.evaluation[*=*].binMinutes=60"));
		assertThat(new RunFiles(run, re).analysisSettings().binMinutes()).isEqualTo(60);
		assertThat(new RunFiles(run, run).analysisSettings().binMinutes()).isEqualTo(15);
	}

	/** The wait chart's axis is the hour of the day as a number; it runs on past 24 where the run does, nothing is dropped (M5). */
	@Test
	void theWaitChartKeepsTheHoursAfterMidnight() throws IOException {
		Path run = lateRun("waits-late");

		List<Map<String, String>> rows = DashboardData.read(run.resolve("analysis/cablecar/cablecar_waits_total.csv"));

		assertThat(rows).extracting(r -> r.get("hour of day")).containsExactly("23.75", "25.25");
		assertThat(rows).extracting(r -> r.get("mean wait (min)")).containsExactly("1.00", "2.00");
		assertThat(rows).extracting(r -> r.get("highest 95th percentile (min)")).containsExactly("2.00", "4.00");
	}

	/**
	 * The files of a one-line run with its service going on after midnight, as the contrib writes them: section loads at
	 * 01:00, 23:00, 24:00 and 25:00 of one section, and waits at 23:45 and 25:15. The data files are made in
	 * {@code analysis/cablecar} of the run.
	 */
	private Path lateRun(String name) throws IOException {
		Path run = Path.of(utils.getOutputDirectory(), name);
		Path iteration = Files.createDirectories(run.resolve("ITERS/it.0"));
		Files.writeString(iteration.resolve("0.cablecar_stations.csv"), "station;route\n"); // makes it.0 the last iteration
		Files.writeString(iteration.resolve("0.cablecar_section_loads.csv"), String.join("\n",
			"line;route;section;fromStation;toStation;time;passengers;cabinRuns;seats;capacity;loadRatio",
			"L1;AB;s1;A;B;" + clock(1) + ";3;1;10;10;0.3",
			"L1;AB;s1;A;B;" + clock(23) + ";5;1;10;10;0.5",
			"L1;AB;s1;A;B;" + clock(24) + ";8;1;10;10;0.8",
			"L1;AB;s1;A;B;" + clock(25) + ";9;1;10;10;0.9", ""));
		Files.writeString(iteration.resolve("0.cablecar_waits.csv"), String.join("\n",
			"line;route;station;stopFacility;time;queueEntries;boarded;waitMean;waitP95;waitMax;waitsAtLeast20Min",
			"L1;AB;A;cc_AB_A;" + clock(23.75) + ";10;10;60;120;150;0",
			"L1;AB;A;cc_AB_A;" + clock(25.25) + ";5;5;120;240;300;0", ""));
		DashboardData.write(new RunFiles(run, run), run.resolve("analysis/cablecar"));
		return run;
	}

	/** {@code HH:MM:SS} of an hour of the simulation day, as the analysis files write times (24 and more allowed). */
	private static String clock(double hours) {
		return org.matsim.core.utils.misc.Time.writeTime(hours * 3600, org.matsim.core.utils.misc.Time.TIMEFORMAT_HHMMSS);
	}

	private static Path singleYaml(Path directory) throws IOException {
		try (Stream<Path> files = Files.list(directory)) {
			List<Path> yamls = files.filter(p -> p.getFileName().toString().matches("dashboard-.*\\.yaml")).toList();
			assertThat(yamls).hasSize(1);
			return yamls.getFirst();
		}
	}

	@Test
	void theEnergySeriesKeepTheGrossPowerDrawnAndTheNetPowerApart() throws IOException {
		Path run = gridRun("energy");
		CablecarDashboardCli.write(run, run);
		Map<String, String> gross = new HashMap<>();
		Path energy;
		try (Stream<Path> files = Files.walk(run)) {
			energy = files.filter(p -> p.getFileName().toString().endsWith("cablecar_energy.csv")).findFirst().orElseThrow();
		}
		// the hour of the grid run: the energy file has P_el net of the recuperation, the dashboard drawn = P_el + regenerated
		List<String> lines = Files.readAllLines(energy);
		String[] header = lines.getFirst().split(";", -1);
		String[] first = lines.get(1).split(";", -1);
		for (int i = 0; i < header.length; i++) {
			gross.put(header[i], first[i]);
		}
		List<String> hourly = Files.readAllLines(run.resolve("analysis/cablecar/cablecar_energy_hourly.csv"));
		assertThat(hourly.getFirst()).isEqualTo("hour;power drawn (kW);power recuperated (kW);net power (kW);energy (kWh)");
		String[] row = hourly.get(1).split(";", -1);
		double pEl = Double.parseDouble(gross.get("P_el"));
		double regenerated = Double.parseDouble(gross.get("regenerated"));
		assertThat(Double.parseDouble(row[1])).isCloseTo(pEl + regenerated, within(0.05));
		assertThat(Double.parseDouble(row[2])).isCloseTo(regenerated, within(0.05));
		assertThat(Double.parseDouble(row[3])).isCloseTo(pEl, within(0.05));
	}

	/**
	 * Plotly colors a bar by the entry of its color array, and a bar without an entry gets the default color. The arrays are
	 * made for the bars the chart has, no more (they were once padded to 256 entries), and so is the marker size (tablesaw gives one, which bars ignore).
	 */
	@Test
	void everyLosTraceHasOneColorPerBarAndNoPaddedMarkerSize() throws IOException {
		Path run = gridRun("colors");
		assertColorsMatchTheRows(CablecarDashboardCli.write(run, run));
	}

	/** Every colored trace of a chart has one color per row of its dataset (the bars), and no padded marker sizes. */
	private static void assertColorsMatchTheRows(Path yaml) throws IOException {
		JsonNode root = new YAMLMapper().readTree(yaml.toFile());
		int checked = 0;
		for (JsonNode views : root.get("layout")) {
			for (JsonNode view : views) {
				if (!"plotly".equals(view.get("type").asText())) {
					continue;
				}
				for (JsonNode trace : view.get("traces")) {
					JsonNode color = trace.path("marker").path("color");
					if (!color.isArray()) {
						continue;
					}
					// "$name.column": the rows of the dataset file are the points of the trace
					String dataset = trace.get("x").asText().substring(1, trace.get("x").asText().indexOf('.'));
					Path file = yaml.resolveSibling(view.get("datasets").get(dataset).asText());
					long rows = Files.readAllLines(file).size() - 1;
					assertThat((long) color.size()).as("colors of " + trace.get("name")).isEqualTo(rows);
					assertThat(trace.get("marker").path("size").size()).as("marker sizes of " + trace.get("name")).isLessThanOrEqualTo(1);
					checked++;
				}
			}
		}
		assertThat(checked).isGreaterThanOrEqualTo(18); // three stacked LOS charts of six traces
	}

	@Test
	void theCostTilesAreTheValuesOfTheCostFile() throws IOException {
		Path run = gridRun("costtiles");
		CablecarDashboardCli.write(run, run);
		Path costs;
		try (Stream<Path> files = Files.walk(run)) {
			costs = files.filter(p -> p.getFileName().toString().endsWith("cablecar_costs.csv")).findFirst().orElseThrow();
		}
		Map<String, String> cablecar = new HashMap<>();
		List<String> lines = Files.readAllLines(costs);
		String[] header = lines.getFirst().split(";", -1);
		String[] row = lines.stream().skip(1).filter(l -> l.startsWith("cablecar;")).findFirst().orElseThrow().split(";", -1);
		for (int i = 0; i < header.length; i++) {
			cablecar.put(header[i], row[i]);
		}
		Map<String, Double> tiles = new HashMap<>();
		for (String line : Files.readAllLines(run.resolve("analysis/cablecar/cablecar_kpi_tiles.csv")).stream().skip(1).toList()) {
			tiles.put(line.split(";")[0], Double.parseDouble(line.split(";")[1]));
		}
		assertThat(tiles.get("Cost per ride (USD)")).isCloseTo(Double.parseDouble(cablecar.get("costPerPassenger")), within(0.005));
		assertThat(tiles.get("kWh per passenger-km")).isCloseTo(Double.parseDouble(cablecar.get("kWhPerPassengerKm")), within(0.0005));
	}

	@Test
	void theYamlParses() throws IOException {
		Path run = gridRun("parses");
		JsonNode root = new YAMLMapper().readTree(CablecarDashboardCli.write(run, run).toFile());
		assertThat(root.get("subtabs")).hasSize(7);
		assertThat(root.get("subtabs").findValuesAsText("title")).containsExactly("Overview", "Live", "Stations",
			"Riders", "Operation & costs", "Convergence", "Setup");
		// every row of every tab is defined in the layout and has at least one view with a type
		for (JsonNode tab : root.get("subtabs")) {
			for (JsonNode row : tab.get("rows")) {
				JsonNode views = root.get("layout").get(row.asText());
				assertThat(views).as("row " + row.asText()).isNotNull();
				views.forEach(view -> assertThat(view.has("type")).as(view.toString()).isTrue());
			}
		}
	}

	@Test
	void kpiTilesMatchTheStats() throws IOException {
		Path run = gridRun("tiles");
		CablecarDashboardCli.write(run, run);

		Map<String, String> stats = lastRow(run.resolve("cablecar_stats.csv"));
		Map<String, Double> tiles = new HashMap<>();
		for (String line : Files.readAllLines(run.resolve("analysis/cablecar/cablecar_kpi_tiles.csv")).stream().skip(1).toList()) {
			String[] cells = line.split(";");
			tiles.put(cells[0], Double.parseDouble(cells[1]));
		}
		double rides = Double.parseDouble(stats.get("rides"));
		assertThat(rides).isGreaterThan(0);
		assertThat(tiles.get("Rides a day")).isEqualTo(rides);
		assertThat(tiles.get("Transfer share (%)")).isCloseTo(100 * Double.parseDouble(stats.get("transferShare")), within(0.05));
		assertThat(tiles.get("Mean wait (s)")).isCloseTo(Double.parseDouble(stats.get("waitMean")), within(0.05));
		assertThat(tiles.get("Highest line P95 wait (s)")).isCloseTo(Double.parseDouble(stats.get("waitP95")), within(0.05));
		assertThat(tiles.get("LOS A share (%)")).isCloseTo(100 * Double.parseDouble(stats.get("losA")), within(0.05));
		assertThat(tiles.get("Peak section load (%)")).isCloseTo(100 * Double.parseDouble(stats.get("peakSectionLoad")), within(0.05));
		assertThat(tiles.get("Cost per ride (USD)")).isCloseTo(Double.parseDouble(stats.get("costPerDay")) / rides, within(0.05));
		assertThat(tiles.get("kWh per passenger-km")).isCloseTo(
			Double.parseDouble(stats.get("kWh")) / Double.parseDouble(stats.get("passengerKm")), within(0.005));
	}

	@Test
	void theSankeyHasTheRidesOnEveryStage() throws IOException {
		Path run = gridRun("sankey");
		CablecarDashboardCli.write(run, run);
		double rides = Double.parseDouble(lastRow(run.resolve("cablecar_stats.csv")).get("rides"));
		double access = 0;
		double between = 0;
		double egress = 0;
		for (String line : Files.readAllLines(run.resolve("analysis/cablecar/cablecar_sankey.csv")).stream().skip(1).toList()) {
			String[] cells = line.split(";");
			double value = Double.parseDouble(cells[2]);
			if (cells[0].startsWith("Access:")) {
				access += value;
			} else if (cells[1].startsWith("Egress:")) {
				egress += value;
			} else {
				between += value;
			}
		}
		assertThat(access).isEqualTo(rides);
		assertThat(between).isEqualTo(rides);
		assertThat(egress).isEqualTo(rides);
	}

	@Test
	void aViewWhoseFilesAreMissingShowsATextBlock() throws IOException {
		Path run = gridRun("nocosts");
		try (Stream<Path> files = Files.walk(run)) {
			for (Path file : files.filter(p -> p.getFileName().toString().endsWith("cablecar_costs.csv")
				|| p.getFileName().toString().endsWith("cablecar_energy.csv")).toList()) {
				Files.delete(file);
			}
		}
		Path yaml = CablecarDashboardCli.write(run, run);
		assertDashboard(yaml);
		assertThat(Files.readString(yaml)).contains("not available for this run");
	}

	private static Map<String, String> lastRow(Path csv) throws IOException {
		List<String> lines = Files.readAllLines(csv);
		String[] header = lines.getFirst().split(";", -1);
		String[] last = lines.getLast().split(";", -1);
		Map<String, String> row = new HashMap<>();
		for (int i = 0; i < header.length; i++) {
			row.put(header[i], last[i]);
		}
		return row;
	}

	/**
	 * The version of the module is that of the contrib, which this module's pom repeats as a literal. CI installs the
	 * contrib and builds the module against it, so between two releases both poms must hold the same snapshot version; a
	 * release tag sets both from the tag ({@code release.yml}).
	 */
	@Test
	void theModuleHasTheVersionOfTheContrib() throws Exception {
		assertThat(projectVersion(Path.of("pom.xml"))).isEqualTo(projectVersion(Path.of("..", "pom.xml")));
	}

	/**
	 * The release workflow sets the module's own version from the tag. That moves the module's dependency on the contrib
	 * along only if the dependency is written as {@code ${project.version}} and not as a literal (I6).
	 */
	@Test
	void theModuleDependsOnTheContribOfItsOwnVersion() throws Exception {
		org.w3c.dom.Document document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
			.parse(Path.of("pom.xml").toFile());
		org.w3c.dom.NodeList dependencies = document.getElementsByTagName("dependency");
		int onTheContrib = 0;
		for (int i = 0; i < dependencies.getLength(); i++) {
			org.w3c.dom.Element dependency = (org.w3c.dom.Element) dependencies.item(i);
			if ("org.matsim.contrib".equals(childText(dependency, "groupId")) && "cablecar".equals(childText(dependency, "artifactId"))) {
				onTheContrib++;
				assertThat(childText(dependency, "version")).as("version of a dependency on the contrib")
					.isEqualTo("${project.version}");
			}
		}
		assertThat(onTheContrib).as("dependencies on the contrib: the jar and its test jar").isEqualTo(2);
	}

	private static String childText(org.w3c.dom.Element parent, String tag) {
		for (org.w3c.dom.Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
			if (tag.equals(node.getNodeName())) {
				return node.getTextContent().trim();
			}
		}
		return null;
	}

	private static String projectVersion(Path pom) throws Exception {
		org.w3c.dom.Document document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
			.parse(pom.toFile());
		for (org.w3c.dom.Node node = document.getDocumentElement().getFirstChild(); node != null; node = node.getNextSibling()) {
			if ("version".equals(node.getNodeName())) {
				return node.getTextContent().trim();
			}
		}
		throw new IllegalStateException("no <version> in " + pom);
	}

	@Test
	void aRunWithoutTheAnimationFileHasNoCompleteAnalysisFiles() throws IOException {
		Path run = gridRun("noanimation");
		assertThat(CablecarDashboardCli.hasAnalysisFiles(run)).isTrue();
		try (Stream<Path> files = Files.walk(run)) {
			for (Path file : files.filter(p -> p.getFileName().toString().endsWith("cablecar_vehicles.json.gz")).toList()) {
				Files.delete(file);
			}
		}
		assertThat(CablecarDashboardCli.hasAnalysisFiles(run)).isFalse();
	}

	private static void collectFileReferences(JsonNode node, List<String> references) {
		if (node == null) {
			return;
		}
		if (node.isTextual() && FILE_ENDINGS.stream().anyMatch(node.asText()::endsWith)) {
			references.add(node.asText());
		}
		node.forEach(child -> collectFileReferences(child, references));
	}

	/** One iteration of the grid example with the events file, in the output directory of the test. */
	private Path gridRun(String name) {
		return gridRun(name, false);
	}

	/** As {@link #gridRun(String)}; with {@code simWrapper} the run has the SimWrapper module, which writes the dashboard. */
	private Path gridRun(String name, boolean simWrapper) {
		return gridRun(name, simWrapper, 0);
	}

	/** As above, planned for the iterations 0 to {@code lastIteration}; {@code extra} are further modules of the run. */
	private Path gridRun(String name, boolean simWrapper, int lastIteration, AbstractModule... extra) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		config.controller().setLastIteration(lastIteration);
		config.controller().setWriteEventsInterval(1);
		if (simWrapper) {
			org.matsim.core.config.ConfigUtils.addOrGetModule(config, org.matsim.simwrapper.SimWrapperConfigGroup.class)
				.setDefaultDashboards(org.matsim.simwrapper.SimWrapperConfigGroup.DefaultDashboardsMode.disabled);
			// The run deletes its output directory when it starts, and the grid example keeps the specification there. The
			// dashboard of a run reads the specification at that moment (for the center of the flow map and the number of
			// stops), as the specification of a real run lies beside its scenario: so it is moved out of the way.
			CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
			try {
				Path input = Files.createDirectories(Path.of(utils.getOutputDirectory(), name + "-input"));
				group.setCablecarFile(Files.copy(Path.of(group.getCablecarFile()), input.resolve("cablecar.xml"),
					StandardCopyOption.REPLACE_EXISTING).toAbsolutePath().toString());
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 8, 0.0, 0.0, "fixed_");
		List<AbstractModule> modules = new ArrayList<>(List.of(new CablecarModule()));
		if (simWrapper) {
			modules.add(new org.matsim.simwrapper.SimWrapperModule());
		}
		modules.addAll(List.of(extra));
		SimulationRun.run(scenario, modules.toArray(AbstractModule[]::new));
		return Path.of(utils.getOutputDirectory(), name);
	}

	/**
	 * Keeps the first {@code count} travelers at home for the whole of {@code iteration}. The two iterations of the grid
	 * example would otherwise give files that are byte for byte the same, and no file would tell which iteration a copy
	 * comes from; with fewer riders the cabins, the transfers and the costs of that iteration differ from the others.
	 */
	private static AbstractModule withFewerRidersInIteration(int iteration, int count) {
		return new AbstractModule() {
			@Override
			public void install() {
				addControlerListenerBinding().toInstance((IterationStartsListener) event -> {
					if (event.getIteration() == iteration) {
						event.getServices().getScenario().getPopulation().getPersons().values().stream().limit(count)
							.forEach(person -> ((Activity) person.getSelectedPlan().getPlanElements().getFirst())
								.setEndTimeUndefined());
					}
				});
			}
		};
	}

	/** A termination criterion that ends the run after {@code last}, whatever {@code controller.lastIteration} says. */
	private static AbstractModule endsAfterIteration(int last) {
		return new AbstractModule() {
			@Override
			public void install() {
				bind(TerminationCriterion.class).toInstance(new TerminationCriterion() {
					@Override
					public boolean mayTerminateAfterIteration(int iteration) {
						return iteration >= last;
					}

					@Override
					public boolean doTerminate(int iteration) {
						return iteration >= last;
					}
				});
			}
		};
	}
}
