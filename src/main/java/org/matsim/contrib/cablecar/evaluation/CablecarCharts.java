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

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.title.TextTitle;
import org.jfree.data.Range;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.core.utils.charts.ChartUtil;
import org.matsim.core.utils.charts.StackedBarChart;
import org.matsim.core.utils.charts.XYLineChart;

/** All PNG charts of the cable car evaluation, drawn with MATSim's chart classes. */
public final class CablecarCharts {

	private static final Logger LOG = LogManager.getLogger(CablecarCharts.class);

	private static final int STATS_WIDTH = 800;
	private static final int STATS_HEIGHT = 600;
	private static final String[] GRADES = { "A", "B", "C", "D", "E", "F" };
	private static final double[] LOS_BOUNDS_MINUTES = { 5, 10, 15, 20, 30 };

	private CablecarCharts() {
	}

	/**
	 * Draws the seven charts of every line over the iterations of {@code history}. A chart that fails is logged and the
	 * others are still drawn.
	 *
	 * @param outputFile maps a file name such as {@code cablecar_stats_rides_L1.png} to the path to write
	 */
	public static void writeStatsCharts(List<IterationKpis> history, CablecarSpecification spec,
			Function<String, String> outputFile) {
		for (Line line : spec.lines()) {
			String l = line.id();
			List<LineStats> stats = new ArrayList<>();
			for (IterationKpis iteration : history) {
				iteration.lines().stream().filter(s -> s.lineId().equals(l)).findFirst().ifPresent(stats::add);
			}
			if (stats.isEmpty()) {
				continue;
			}
			String[] categories = stats.stream().map(s -> String.valueOf(s.iteration())).toArray(String[]::new);

			draw(l, "rides", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": rides per day", "iteration", "rides");
				series(chart, "rides", stats, s -> s.rides());
				save(chart, outputFile.apply(name("rides", l)));
			});
			draw(l, "waits", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": waiting time", "iteration", "waiting time [min]");
				series(chart, "mean", stats, s -> s.waitMean() / 60);
				series(chart, "95th percentile", stats, s -> s.waitP95() / 60);
				series(chart, "maximum", stats, s -> s.waitMax() / 60);
				losMarkers(chart.getChart().getXYPlot());
				save(chart, outputFile.apply(name("waits", l)));
			});
			draw(l, "los", outputFile, () -> {
				StackedBarChart chart = new StackedBarChart("Cable car " + l + ": waiting time LOS (Flesser et al. 2024)",
						"iteration", "share [%]", categories);
				for (int g = 0; g < GRADES.length; g++) {
					int grade = g;
					chart.addSeries("LOS " + GRADES[g], stats.stream()
							.mapToDouble(s -> zeroIfNaN(100 * s.losShares()[grade])).toArray());
				}
				ChartStyle.losColors(chart.getChart().getCategoryPlot());
				save(chart, outputFile.apply(name("los", l)));
			});
			draw(l, "queue", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": longest queue", "iteration", "persons");
				series(chart, "longest queue at any station", stats, s -> s.maxQueue());
				areaMarker(chart.getChart().getXYPlot(), spec, l);
				save(chart, outputFile.apply(name("queue", l)));
			});
			draw(l, "transfers", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": transfers and share of pt trips", "iteration",
						"share [%]");
				series(chart, "rides with another pt line before or after", stats, s -> 100 * s.transferShare());
				series(chart, "pt trips that use the cable car", stats, s -> 100 * s.ptTripShare());
				save(chart, outputFile.apply(name("transfers", l)));
			});
			draw(l, "mode_shift", outputFile, () -> {
				StackedBarChart chart = new StackedBarChart(
						"Cable car " + l + ": mode of the same trip in iteration " + stats.get(0).iteration(),
						"iteration", "cable car trips", categories);
				TreeSet<String> modes = new TreeSet<>(CablecarKpis.MODE_ORDER);
				stats.forEach(s -> modes.addAll(s.tripsByModeBefore().keySet()));
				for (String mode : modes) {
					chart.addSeries(mode, stats.stream()
							.mapToDouble(s -> s.tripsByModeBefore().getOrDefault(mode, 0)).toArray());
				}
				chart.getChart().addSubtitle(new TextTitle(
						"Read it as the effect of the cable car only if the run starts from the output plans of a run without it."));
				save(chart, outputFile.apply(name("mode_shift", l)));
			});
			draw(l, "load", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": seat load factor and busiest section",
						"iteration", "share [%]");
				series(chart, "seat load factor", stats, s -> 100 * s.loadFactor());
				series(chart, "busiest section-hour", stats, s -> 100 * s.peakSectionLoad());
				save(chart, outputFile.apply(name("load", l)));
			});
		}
	}

	/** Saves a chart over the iterations; the iteration axis only shows whole numbers. */
	private static void save(ChartUtil chart, String file) {
		ChartStyle.save(chart, file, STATS_WIDTH, STATS_HEIGHT, true);
	}

	private static String name(String kpi, String line) {
		return "cablecar_stats_" + kpi + "_" + line + ".png";
	}

	/** Runs one chart; a failure is logged and does not stop the other charts. */
	private static void draw(String line, String kpi, Function<String, String> outputFile, Runnable chart) {
		try {
			chart.run();
		} catch (RuntimeException e) {
			LOG.warn("Could not draw the chart {}", outputFile.apply(name(kpi, line)), e);
		}
	}

	private static double zeroIfNaN(double value) {
		return Double.isNaN(value) ? 0 : value;
	}

	/** Adds a series over the iterations; iterations with a NaN value are left out. */
	private static void series(XYLineChart chart, String title, List<LineStats> stats, ToDoubleFunction<LineStats> value) {
		List<LineStats> valid = stats.stream().filter(s -> !Double.isNaN(value.applyAsDouble(s))).toList();
		chart.addSeries(title, valid.stream().mapToDouble(LineStats::iteration).toArray(),
				valid.stream().mapToDouble(value).toArray());
	}

	/** The classes B to F of the waiting time as dashed lines at 5, 10, 15, 20 and 30 minutes. */
	private static void losMarkers(XYPlot plot) {
		for (int i = 0; i < LOS_BOUNDS_MINUTES.length; i++) {
			ChartStyle.marker(plot, LOS_BOUNDS_MINUTES[i],
					"LOS " + GRADES[i + 1] + " from " + (int) LOS_BOUNDS_MINUTES[i] + " min");
		}
	}

	/**
	 * The queue length at which the smallest waiting area of the line drops to 0.30 m² per person, the border between
	 * the area classes D and E. Nothing is drawn if no stop of the line has an area.
	 */
	private static void areaMarker(XYPlot plot, CablecarSpecification spec, String lineId) {
		OptionalDouble smallest = spec.lines().stream().filter(line -> line.id().equals(lineId))
				.flatMap(line -> line.routes().stream()).map(Route::stops).flatMap(List::stream)
				.map(RouteStop::waitingAreaSquareMeters).filter(OptionalDouble::isPresent)
				.mapToDouble(OptionalDouble::getAsDouble).min();
		if (smallest.isEmpty()) {
			return;
		}
		double area = smallest.getAsDouble();
		int persons = FlesserLevelOfService.personsAtAreaLimit(area);
		String areaText = area == Math.rint(area) ? String.valueOf((long) area) : String.valueOf(area);
		ChartStyle.marker(plot, persons, persons + " waiting on " + areaText + " m²: LOS D/E limit");
		// the marker only shows if the axis reaches it
		Range data = plot.getDataRange(plot.getRangeAxis());
		double upper = Math.max(data == null ? 0 : data.getUpperBound() * 1.05, persons * 1.1);
		plot.getRangeAxis().setRange(0, upper);
	}
}
