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

package org.matsim.contrib.cablecar.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.testcases.MatsimTestUtils;

/** The over-iteration charts: one PNG of 800 x 600 per line and KPI, also for a line nobody rides. */
class CablecarChartsTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void statsChartsPerLine() throws IOException {
		CablecarSpecification spec = spec();
		List<IterationKpis> history = List.of(
				new IterationKpis(0, List.of(
						stats(0, "L1", 2400, 0.3, 150, 420, 900, new double[] {0.7, 0.2, 0.1, 0, 0, 0}, 85, 0.12, 1800,
								Map.of("cablecar", 100, "car", 1500, "pt", 800)),
						nobody(0)), List.of()),
				new IterationKpis(1, List.of(
						stats(1, "L1", 3100, 0.4, 220, 600, 1500, new double[] {0.4, 0.3, 0.1, 0.1, 0.05, 0.05}, 120,
								0.18, 2600, Map.of("cablecar", 1800, "car", 900)),
						nobody(1)), List.of()));
		String dir = utils.getOutputDirectory();

		CablecarCharts.writeStatsCharts(history, spec, name -> dir + name);

		for (String line : List.of("L1", "L2")) {
			for (String kpi : List.of("rides", "waits", "los", "queue", "transfers", "mode_shift", "load")) {
				BufferedImage png = ImageIO.read(new File(dir + "cablecar_stats_" + kpi + "_" + line + ".png"));
				assertThat(png.getWidth()).isEqualTo(800);
				assertThat(png.getHeight()).isEqualTo(600);
			}
		}
	}

	private static LineStats nobody(int iteration) {
		double[] nan = new double[6];
		Arrays.fill(nan, Double.NaN);
		return stats(iteration, "L2", 0, Double.NaN, Double.NaN, Double.NaN, Double.NaN, nan, 0, Double.NaN, Double.NaN,
				Map.of());
	}

	private static LineStats stats(int iteration, String line, int rides, double transfer, double mean, double p95,
			double max, double[] los, int maxQueue, double loadFactor, double peakSection, Map<String, Integer> modes) {
		return new LineStats(iteration, line, rides, 0, transfer, transfer / 2, mean, mean, p95, max, los, 0, maxQueue,
				Optional.empty(), 0, 0, 0, 0, loadFactor, peakSection, "", "", OptionalInt.empty(), 0, 0, modes);
	}

	private static CablecarSpecification spec() {
		Line l1 = new Line("L1", "cabin10", List.of(), List.of(
				new Route("AC", 0, 86400, 12, List.of(stop("A", true, 60), stop("B", true, 0), stop("C", false, 0))),
				new Route("CA", 0, 86400, 12, List.of(stop("C", true, 40), stop("B", true, 0), stop("A", false, 0)))));
		Line l2 = new Line("L2", "cabin6", List.of(), List.of(
				new Route("DE", 0, 86400, 10, List.of(stop("D", true, 0), stop("E", false, 0)))));
		return new CablecarSpecification(null, List.of(new CabinType("cabin10", 10), new CabinType("cabin6", 6)),
				List.of(), List.of(), List.of(), List.of(l1, l2));
	}

	private static RouteStop stop(String station, boolean boards, double area) {
		return new RouteStop(station, 0, boards ? OptionalDouble.of(0) : OptionalDouble.empty(), OptionalDouble.empty(),
				OptionalDouble.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				area > 0 ? OptionalDouble.of(area) : OptionalDouble.empty());
	}
}
