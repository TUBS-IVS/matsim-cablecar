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
import java.util.TreeMap;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import javax.imageio.ImageIO;

import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.RouteOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.evaluation.WaitBins.WaitBin;
import org.matsim.core.utils.charts.XYLineChart;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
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
						nobody(0)), List.of(), 0),
				new IterationKpis(1, List.of(
						stats(1, "L1", 3100, 0.4, 220, 600, 1500, new double[] {0.4, 0.3, 0.1, 0.1, 0.05, 0.05}, 120,
								0.18, 2600, Map.of("cablecar", 1800, "car", 900)),
						nobody(1)), List.of(), 0));
		String dir = utils.getOutputDirectory();

		CablecarCharts.writeStatsCharts(history, spec, name -> dir + name, AnalysisSettings.DEFAULTS);

		for (String line : List.of("L1", "L2")) {
			for (String kpi : List.of("rides", "waits", "los", "queue", "transfers", "load")) {
				BufferedImage png = ImageIO.read(new File(dir + "cablecar_stats_" + kpi + "_" + line + ".png"));
				assertThat(png.getWidth()).isEqualTo(800);
				assertThat(png.getHeight()).isEqualTo(600);
			}
		}
	}

	@Test
	void singleValuedDataKeepsAReadableAxis() {
		XYLineChart chart = new XYLineChart("t", "iteration", "rides");
		chart.addSeries("rides", new double[] { 1, 2, 3 }, new double[] { 5, 5, 5 });
		ChartStyle.english(chart.getChart());
		ChartStyle.showShapes(chart.getChart());
		XYPlot plot = chart.getChart().getXYPlot();
		assertThat(plot.getRangeAxis().getRange().getLength()).isGreaterThanOrEqualTo(1.0);
		assertThat(((XYLineAndShapeRenderer) plot.getRenderer()).getDefaultShapesVisible()).isTrue();
	}

	@Test
	void smallValuesKeepTheAxisAtZero() {
		// Sioux Falls: mean waits of about 0.03 min had an axis from -0.45 to 0.55
		XYLineChart chart = new XYLineChart("t", "iteration", "waiting time [min]");
		chart.addSeries("mean", new double[] { 0, 1, 2 }, new double[] { 0.0, 0.03, 0.13 });
		ChartStyle.english(chart.getChart());
		XYPlot plot = chart.getChart().getXYPlot();
		assertThat(plot.getRangeAxis().getRange().getLowerBound()).isEqualTo(0.0);
		assertThat(plot.getRangeAxis().getRange().getLength()).isGreaterThanOrEqualTo(1.0);
	}

	@Test
	void queueAxisScalesToTheDataNotToTheAreaMarker() {
		// Sioux Falls: queues of 3 to 8 people were a flat line under the marker at 200
		XYLineChart chart = new XYLineChart("t", "iteration", "persons");
		chart.addSeries("longest queue", new double[] { 0, 1, 2 }, new double[] { 3, 8, 5 });
		ChartStyle.english(chart.getChart());
		XYPlot plot = chart.getChart().getXYPlot();
		CablecarCharts.areaMarker(plot, spec(), "L1");
		assertThat(plot.getRangeMarkers(org.jfree.chart.ui.Layer.FOREGROUND)).hasSize(1);
		assertThat(plot.getRangeAxis().getRange().getUpperBound()).isLessThan(20);
	}

	@Test
	void dayChartsPerLine() throws IOException {
		CablecarSpecification spec = spec();
		List<StationEvaluation> evaluations = CablecarEvaluator.evaluate(List.of(
				measures("A", "AC", new double[] {60, 200, 400}, 5, 24, 26),
				measures("B", "AC", new double[] {30}, 2, 25),
				measures("C", "CA", new double[] {700, 1300}, 80, 25, 26)), spec, AnalysisSettings.DEFAULTS);
		CablecarRideAnalysis.Result rides = new CablecarRideAnalysis.Result(1, List.of(), List.of(
				rides("cc_AC_A", "A", Map.of(), Map.of("feeder", 2, "walk", 3), Map.of(24, 3, 26, 1)),
				rides("cc_AC_C", "C", Map.of("walk", 5, "bike", 1), Map.of(), Map.of())), List.of());
		List<WaitBin> waitBins = List.of(new WaitBin("L1", "AC", "A", "cc_AC_A", 24, 3, 3, 60.0, 110.0, 120.0, 0),
				new WaitBin("L1", "AC", "A", "cc_AC_A", 26, 1, 1, 30.0, 30.0, 30.0, 0));
		CablecarOperationAnalysis.Result operation = new CablecarOperationAnalysis.Result(
				List.of(new RouteOperation("L1", "AC", 10, 3000.0, 3, 4.62, 0.75)), List.of(),
				List.of(new SectionHour("L1", "AC", "AB", "A", "B", 6, 900, 100, 1000, 3000.0),
						new SectionHour("L1", "AC", "AB", "A", "B", 7, 1200, 100, 1000, 3000.0),
						new SectionHour("L1", "AC", "AB", "A", "B", 8, 300, 40, 400, 3000.0)));
		String dir = utils.getOutputDirectory();

		CablecarCharts.writeDayCharts(3, spec, evaluations, rides, waitBins, operation, name -> dir + "3." + name, AnalysisSettings.DEFAULTS);

		for (String line : List.of("L1", "L2")) {
			for (String kpi : List.of("boardings", "queue", "waits", "section_loads", "transfers", "los")) {
				BufferedImage png = ImageIO.read(new File(dir + "3.cablecar_" + kpi + "_" + line + ".png"));
				assertThat(png.getWidth()).isEqualTo(1024);
				assertThat(png.getHeight()).isEqualTo(768);
			}
		}
	}

	private static StationMeasures measures(String station, String route, double[] waits, int maxWaiting, int... minutes) {
		List<Double> w = Arrays.stream(waits).boxed().toList();
		List<MinuteStats> stats = Arrays.stream(minutes)
				.mapToObj(m -> new MinuteStats(m, 2, 1, 1.0, maxWaiting, 1, 0.0, 60.0, 90.0, 0, new int[] {2, 0, 0, 0, 0, 0}))
				.toList();
		return new StationMeasures(station, route, Id.create("cc_" + route + "_" + station, TransitStopFacility.class), 0, 0,
				w, w, w, maxWaiting, 0, 0, 0, 0, 3.0, List.of(), stats);
	}

	private static FacilityRides rides(String facility, String station, Map<String, Integer> access,
			Map<String, Integer> egress, Map<Integer, Integer> boardingsPerBin) {
		return new FacilityRides("L1", "AC", station, Id.create(facility, TransitStopFacility.class), 4, 4, 0, 0,
				new TreeMap<>(access), new TreeMap<>(egress), new TreeMap<>(boardingsPerBin), new TreeMap<>());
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
		Line l1 = new Line("L1", "cabin10", Optional.empty(), List.of(), List.of(
				new Route("AC", 0, 86400, 12, List.of(stop("A", true, 60), stop("B", true, 0), stop("C", false, 0))),
				new Route("CA", 0, 86400, 12, List.of(stop("C", true, 40), stop("B", true, 0), stop("A", false, 0)))));
		Line l2 = new Line("L2", "cabin6", Optional.empty(), List.of(), List.of(
				new Route("DE", 0, 86400, 10, List.of(stop("D", true, 0), stop("E", false, 0)))));
		return new CablecarSpecification(null, List.of(new CabinType("cabin10", 10), new CabinType("cabin6", 6)),
				List.of(), List.of(), List.of(), List.of(l1, l2), List.of());
	}

	private static RouteStop stop(String station, boolean boards, double area) {
		return new RouteStop(station, 0, boards ? OptionalDouble.of(0) : OptionalDouble.empty(), OptionalDouble.empty(),
				OptionalDouble.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				area > 0 ? OptionalDouble.of(area) : OptionalDouble.empty());
	}
}
