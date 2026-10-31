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
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.analysis.CablecarReanalysis;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.TerminationCriterion;
import org.matsim.simwrapper.DashboardProvider;
import org.matsim.testcases.MatsimTestUtils;

/** The dashboard module (B8): the provider, and the command on the output of a grid run. */
class CablecarDashboardTest {

	private static final List<String> FILE_ENDINGS = List.of(".csv", ".csv.gz", ".json", ".json.gz", ".geojson", ".png", ".xml",
		".xml.gz", ".zst");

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

	/** The dashboard has the seven tabs in order, and every file it names exists next to it. */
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
		// the transit viewer reads gzip: the zstd network and schedule of the run get gzip copies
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
		Path run = gridRun("early", true, 3, endsAfterIteration(1));

		assertThat(run.resolve("ITERS/it.1")).isDirectory();
		assertThat(run.resolve("ITERS/it.3")).doesNotExist();
		Path yaml = singleYaml(run);
		assertThat(Files.readString(yaml)).doesNotContain("not available for this run").doesNotContain("ITERS/it.");
		assertDashboard(yaml);
		// the views show the last iteration of the run, it.1 and not it.0
		for (String name : List.of("cablecar_vehicles.json.gz", "cablecar_transfers.csv", "cablecar_costs.csv")) {
			assertThat(Files.mismatch(run.resolve("analysis/cablecar").resolve(name), run.resolve("ITERS/it.1/1." + name)))
				.as(name + " is the file of it.1").isEqualTo(-1L);
		}
		assertThat(run.resolve("analysis/cablecar/cablecar_energy_hourly.csv")).exists();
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

	@Test
	void noLosTraceHasAColorArrayShorterThanItsValues() throws IOException {
		Path run = gridRun("colors");
		Path yaml = CablecarDashboardCli.write(run, run);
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
					assertThat((long) color.size()).as("colors of " + trace.get("name")).isGreaterThanOrEqualTo(rows);
					assertThat(trace.get("marker").get("size").size()).isGreaterThanOrEqualTo((int) rows);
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
		assertThat(tiles.get("95th-percentile wait (s)")).isCloseTo(Double.parseDouble(stats.get("waitP95")), within(0.05));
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
