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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
import org.matsim.simwrapper.DashboardProvider;
import org.matsim.testcases.MatsimTestUtils;

/** The dashboard module (B8): the provider, and the command on the output of a grid run. */
class CablecarDashboardTest {

	private static final List<String> FILE_ENDINGS = List.of(".csv", ".csv.gz", ".json", ".geojson", ".png", ".xml");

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
			if (tab.get("rows").size() > 0) {
				assertThat(references).as("files named in the tab " + tab.get("title").asText()).isNotEmpty();
			}
			for (String reference : references) {
				assertThat(yaml.resolveSibling(reference)).as("file named in the dashboard: " + reference).exists();
			}
		}
	}

	/** The version of the module is that of the contrib, which this module's pom repeats as a literal. */
	@Test
	void theModuleHasTheVersionOfTheContrib() throws Exception {
		assertThat(projectVersion(Path.of("pom.xml"))).isEqualTo(projectVersion(Path.of("..", "pom.xml")));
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
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		config.controller().setLastIteration(0);
		config.controller().setWriteEventsInterval(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 8, 0.0, 0.0, "fixed_");
		SimulationRun.run(scenario, new CablecarModule());
		return Path.of(utils.getOutputDirectory(), name);
	}
}
