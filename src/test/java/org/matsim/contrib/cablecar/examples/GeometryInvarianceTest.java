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

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Population;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.io.CablecarWriterXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.utils.eventsfilecomparison.ComparisonResult;
import org.matsim.utils.eventsfilecomparison.EventsFileComparator;

/** T19: the geometry is display-only; without it the same specification gives the same events, routes and scores. */
class GeometryInvarianceTest {

	/** The specification that each run's scenario carried, by output directory. */
	private final Map<String, CablecarSpecification> specs = new HashMap<>();

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void t19GeometryDoesNotChangeOperations() {
		String run1 = run("with", false, true);
		String run2 = run("without", true, true);

		assertThat(hasGeometry(specs.get(run1))).isTrue();
		assertThat(hasGeometry(specs.get(run2))).isFalse();
		assertThat(new File(run1 + "cablecar_geometry.geojson")).exists();

		assertThat(EventsFileComparator.compare(eventsFile(run1, 0), eventsFile(run2, 0))).isEqualTo(ComparisonResult.FILES_ARE_EQUAL);
		assertThat(EventsFileComparator.compare(eventsFile(run1, 1), eventsFile(run2, 1))).isEqualTo(ComparisonResult.FILES_ARE_EQUAL);
		assertThat(PopulationUtils.equalPopulation(outputPlans(run1), outputPlans(run2))).isTrue();
	}

	@Test
	void writeGeometryOffWritesNoGeojson() {
		String output = run("off", false, false);

		assertThat(new File(output + "cablecar_geometry.geojson")).doesNotExist();
	}

	private static boolean hasGeometry(CablecarSpecification spec) {
		return spec.lines().stream().flatMap(l -> l.sections().stream()).anyMatch(s -> s.geometry().isPresent());
	}

	private String run(String name, boolean withoutGeometry, boolean writeGeometry) {
		String output = utils.getOutputDirectory() + name + "/";
		Config config = CreateCablecarGridExample.createConfig(output, "grid-cablecar.xml");
		if (withoutGeometry) {
			CablecarSpecification spec = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/grid-cablecar.xml"));
			String file = output + "without-geometry.xml";
			CablecarWriterXMLv1.write(stripGeometry(spec), file);
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setCablecarFile(Path.of(file).toAbsolutePath().toString());
		}
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setWriteGeometry(writeGeometry);
		config.controller().setLastIteration(1);
		config.controller().setWriteEventsInterval(1);
		config.replanning().clearStrategySettings();
		config.replanning().addStrategySettings(strategy("BestScore", 0.5));
		config.replanning().addStrategySettings(strategy("ReRoute", 0.5));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		Coord a = new Coord(1050, 2000);
		Coord c = new Coord(3900, 3000);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ac_", 50, a, c, Time.parseTime("07:30:00"), 1);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "ca_", 50, c, a, Time.parseTime("07:30:00"), 1);
		specs.put(output, (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME));
		SimulationRun.run(scenario, new CablecarModule());
		return output;
	}

	private static StrategySettings strategy(String name, double weight) {
		StrategySettings settings = new StrategySettings();
		settings.setStrategyName(name);
		settings.setWeight(weight);
		return settings;
	}

	private static CablecarSpecification stripGeometry(CablecarSpecification spec) {
		List<Line> lines = new ArrayList<>();
		for (Line line : spec.lines()) {
			List<Section> sections = line.sections().stream().map(s -> new Section(s.id(), s.fromStation(), s.toStation(),
					s.travelTimeSeconds(), s.distanceMeters(), Optional.empty())).toList();
			lines.add(new Line(line.id(), line.cabinTypeId(), line.technology(), sections, line.routes()));
		}
		return new CablecarSpecification(spec.geoAnchor(), spec.cabinTypes(), spec.profiles(), spec.sharingRules(),
				spec.stations(), lines, spec.technologies());
	}

	private static String eventsFile(String output, int iteration) {
		return output + "ITERS/it." + iteration + "/" + iteration + ".events.xml.zst";
	}

	private static Population outputPlans(String output) {
		Population population = PopulationUtils.createPopulation(ConfigUtils.createConfig());
		PopulationUtils.readPopulation(population, output + "output_plans.xml.zst");
		return population;
	}
}
