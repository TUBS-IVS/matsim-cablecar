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

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.title.TextTitle;
import org.jfree.data.Range;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.evaluation.WaitBins.WaitBin;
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
	private static final int DAY_WIDTH = 1024;
	private static final int DAY_HEIGHT = 768;
	private static final int MAX_TRANSFER_CATEGORIES = 8;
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
				saveStats(chart, outputFile.apply(name("rides", l)));
			});
			draw(l, "waits", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": waiting time", "iteration", "waiting time [min]");
				series(chart, "mean", stats, s -> s.waitMean() / 60);
				series(chart, "95th percentile", stats, s -> s.waitP95() / 60);
				series(chart, "maximum", stats, s -> s.waitMax() / 60);
				losMarkers(chart.getChart().getXYPlot());
				saveStats(chart, outputFile.apply(name("waits", l)));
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
				saveStats(chart, outputFile.apply(name("los", l)));
			});
			draw(l, "queue", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": longest queue", "iteration", "persons");
				series(chart, "longest queue at any station", stats, s -> s.maxQueue());
				areaMarker(chart.getChart().getXYPlot(), spec, l);
				saveStats(chart, outputFile.apply(name("queue", l)));
			});
			draw(l, "transfers", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": transfers and share of pt trips", "iteration",
						"share [%]");
				series(chart, "rides with another pt line before or after", stats, s -> 100 * s.transferShare());
				series(chart, "pt trips that use the cable car", stats, s -> 100 * s.ptTripShare());
				saveStats(chart, outputFile.apply(name("transfers", l)));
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
				saveStats(chart, outputFile.apply(name("mode_shift", l)));
			});
			draw(l, "load", outputFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": seat load factor and busiest section",
						"iteration", "share [%]");
				series(chart, "seat load factor", stats, s -> 100 * s.loadFactor());
				series(chart, "busiest section-hour", stats, s -> 100 * s.peakSectionLoad());
				saveStats(chart, outputFile.apply(name("load", l)));
			});
		}
	}

	/**
	 * Draws the six charts of every line for one iteration, 1024 x 768 each. A line without data still gets all six,
	 * with empty series or zero bars. A chart that fails is logged and the others are still drawn.
	 *
	 * @param iterationFile maps a file name such as {@code cablecar_queue_L1.png} to the path to write
	 */
	public static void writeDayCharts(int iteration, CablecarSpecification spec, List<StationEvaluation> evaluations,
			CablecarRideAnalysis.Result rides, List<WaitBin> waits, CablecarOperationAnalysis.Result operation,
			Function<String, String> iterationFile) {
		String it = ", it." + iteration;
		for (Line line : spec.lines()) {
			String l = line.id();
			List<Stop> stops = boardingStops(line);

			drawDay("boardings", l, iterationFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": boardings per 15 min" + it, "time [h]", "boardings");
				Set<String> used = new HashSet<>();
				for (Stop stop : stops) {
					TreeMap<Integer, Integer> bins = new TreeMap<>();
					rides.facilities().stream().filter(f -> f.lineId().equals(l) && f.routeId().equals(stop.routeId())
							&& f.stationId().equals(stop.stationId()))
							.forEach(f -> f.boardingsPerBin().forEach((bin, n) -> bins.merge(bin, n, Integer::sum)));
					chart.addSeries(unique(used, stop.name(), stop.routeId()),
							bins.keySet().stream().mapToDouble(b -> b / 4.0).toArray(),
							bins.values().stream().mapToDouble(n -> n).toArray());
				}
				ChartStyle.showShapes(chart.getChart());
				saveDay(chart, iterationFile, "boardings", l);
			});
			drawDay("queue", l, iterationFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": people waiting per minute" + it, "time [h]",
						"persons");
				Set<String> used = new HashSet<>();
				for (Stop stop : stops) {
					List<MinuteStats> minutes = evaluations.stream().map(StationEvaluation::measures)
							.filter(m -> m.routeId().equals(stop.routeId()) && m.stationId().equals(stop.stationId()))
							.flatMap(m -> m.minutes().stream()).sorted(Comparator.comparingInt(MinuteStats::minute)).toList();
					chart.addSeries(unique(used, stop.name(), stop.routeId()),
							minutes.stream().mapToDouble(m -> m.minute() / 60.0).toArray(),
							minutes.stream().mapToDouble(MinuteStats::maxWaiting).toArray());
					// at a stop where people waited outside, the mean number inside and outside shows where the queue stood
					boolean limited = evaluations.stream().map(StationEvaluation::measures)
							.anyMatch(m -> m.routeId().equals(stop.routeId()) && m.stationId().equals(stop.stationId())
									&& m.maxOutside() > 0);
					if (limited) {
						double[] hours = minutes.stream().mapToDouble(m -> m.minute() / 60.0).toArray();
						chart.addSeries(unique(used, stop.name() + " inside", stop.routeId()), hours,
								minutes.stream().mapToDouble(MinuteStats::waitingInside).toArray());
						chart.addSeries(unique(used, stop.name() + " outside", stop.routeId()), hours,
								minutes.stream().mapToDouble(MinuteStats::waitingOutside).toArray());
					}
				}
				areaMarker(chart.getChart().getXYPlot(), spec, l);
				saveDay(chart, iterationFile, "queue", l);
			});
			drawDay("waits", l, iterationFile, () -> {
				XYLineChart chart = new XYLineChart("Cable car " + l + ": mean wait by arrival time" + it, "time [h]",
						"waiting time [min]");
				Set<String> used = new HashSet<>();
				for (Stop stop : stops) {
					List<WaitBin> bins = waits.stream().filter(w -> w.lineId().equals(l) && w.routeId().equals(stop.routeId())
							&& w.stationId().equals(stop.stationId()) && !Double.isNaN(w.waitMean()))
							.sorted(Comparator.comparingInt(WaitBin::bin)).toList();
					chart.addSeries(unique(used, stop.name(), stop.routeId()),
							bins.stream().mapToDouble(b -> b.bin() / 4.0).toArray(),
							bins.stream().mapToDouble(b -> b.waitMean() / 60).toArray());
				}
				losMarkers(chart.getChart().getXYPlot());
				ChartStyle.showShapes(chart.getChart());
				saveDay(chart, iterationFile, "waits", l);
			});
			drawDay("section_loads", l, iterationFile, () -> sectionLoads(l, operation, it, iterationFile));
			drawDay("transfers", l, iterationFile, () -> transfers(l, line, rides, it, iterationFile));
			drawDay("los", l, iterationFile, () -> {
				List<String> categories = new ArrayList<>();
				List<double[]> shares = new ArrayList<>();
				Set<String> used = new HashSet<>();
				for (Stop stop : stops) {
					StationEvaluation evaluation = evaluations.stream()
							.filter(e -> e.measures().routeId().equals(stop.routeId())
									&& e.measures().stationId().equals(stop.stationId()))
							.findFirst().orElse(null);
					String area = evaluation == null || evaluation.areaGrade().isEmpty() ? ""
							: ", area LOS " + evaluation.areaGrade().get();
					String name = unique(used, stop.name(), stop.routeId());
					categories.add(name + " day" + area);
					shares.add(evaluation == null ? new double[GRADES.length] : percent(evaluation.gradeShares()));
					categories.add(name + " peak hour");
					shares.add(evaluation == null ? new double[GRADES.length] : percent(evaluation.peakHourGradeShares()));
				}
				StackedBarChart chart = new StackedBarChart("Cable car " + l + ": waiting time LOS per station" + it, "",
						"share [%]", categories.toArray(String[]::new));
				for (int g = 0; g < GRADES.length; g++) {
					int grade = g;
					chart.addSeries("LOS " + GRADES[g], shares.stream().mapToDouble(v -> v[grade]).toArray());
				}
				chart.getChart().getCategoryPlot().setOrientation(PlotOrientation.HORIZONTAL);
				ChartStyle.losColors(chart.getChart().getCategoryPlot());
				saveDay(chart, iterationFile, "los", l);
			});
		}
	}

	/** The passengers per section and hour, one series per route and section, with the nominal capacities as markers. */
	private static void sectionLoads(String l, CablecarOperationAnalysis.Result operation, String it,
			Function<String, String> iterationFile) {
		XYLineChart chart = new XYLineChart("Cable car " + l + ": passengers per section and hour" + it, "time [h]",
				"passengers per hour");
		Map<String, TreeMap<Integer, Integer>> sections = new LinkedHashMap<>();
		Map<String, String> names = new LinkedHashMap<>();
		operation.sectionHours().stream().filter(h -> h.lineId().equals(l))
				.sorted(Comparator.comparing(SectionHour::routeId).thenComparing(SectionHour::sectionId)
						.thenComparingInt(SectionHour::hour))
				.forEach(h -> {
					String key = h.routeId() + "/" + h.sectionId();
					names.putIfAbsent(key, h.fromStation() + " to " + h.toStation());
					sections.computeIfAbsent(key, k -> new TreeMap<>()).merge(h.hour(), h.passengers(), Integer::sum);
				});
		Set<String> used = new HashSet<>();
		sections.forEach((key, hours) -> chart.addSeries(unique(used, names.get(key), key.substring(0, key.indexOf('/'))),
				hours.keySet().stream().mapToDouble(h -> h + 0.5).toArray(),
				hours.values().stream().mapToDouble(n -> n).toArray()));
		XYPlot plot = chart.getChart().getXYPlot();
		TreeSet<Double> capacities = new TreeSet<>();
		operation.routes().stream().filter(r -> r.lineId().equals(l)).forEach(r -> capacities.add(r.nominalCapacityPerHour()));
		for (double capacity : capacities) {
			ChartStyle.marker(plot, capacity, "capacity " + number(capacity) + " per hour and direction");
		}
		if (!capacities.isEmpty()) {
			// the markers only show if the axis reaches them
			Range data = plot.getDataRange(plot.getRangeAxis());
			plot.getRangeAxis().setRange(0, Math.max(data == null ? 0 : data.getUpperBound() * 1.05, capacities.last() * 1.1));
		}
		saveDay(chart, iterationFile, "section_loads", l);
	}

	/** Access and egress per station as horizontal bars of 100 %: the eight biggest categories, the rest as "other". */
	private static void transfers(String l, Line line, CablecarRideAnalysis.Result rides, String it,
			Function<String, String> iterationFile) {
		Set<String> stations = new LinkedHashSet<>();
		line.routes().forEach(route -> route.stops().forEach(stop -> stations.add(stop.stationId())));
		List<String> categories = new ArrayList<>();
		List<Map<String, Integer>> counts = new ArrayList<>();
		Map<String, Integer> totals = new TreeMap<>();
		for (String station : stations) {
			Map<String, Integer> access = new TreeMap<>();
			Map<String, Integer> egress = new TreeMap<>();
			rides.facilities().stream().filter(f -> f.lineId().equals(l) && f.stationId().equals(station)).forEach(f -> {
				f.accessByCategory().forEach((c, n) -> access.merge(c, n, Integer::sum));
				f.egressByCategory().forEach((c, n) -> egress.merge(c, n, Integer::sum));
			});
			categories.add(station + " boarding");
			counts.add(access);
			categories.add(station + " alighting");
			counts.add(egress);
			access.forEach((c, n) -> totals.merge(c, n, Integer::sum));
			egress.forEach((c, n) -> totals.merge(c, n, Integer::sum));
		}
		List<String> top = totals.entrySet().stream()
				.sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
				.limit(MAX_TRANSFER_CATEGORIES).map(Map.Entry::getKey).toList();
		StackedBarChart chart = new StackedBarChart("Cable car " + l + ": access and egress per station" + it, "",
				"share [%]", categories.toArray(String[]::new));
		for (String category : top) {
			chart.addSeries(category, counts.stream().mapToDouble(c -> share(c, c.getOrDefault(category, 0))).toArray());
		}
		if (totals.size() > top.size() || top.isEmpty()) {
			chart.addSeries("other", counts.stream().mapToDouble(c -> share(c,
					c.entrySet().stream().filter(e -> !top.contains(e.getKey())).mapToInt(Map.Entry::getValue).sum())).toArray());
			// the last series is gray, as the open end of the categories
			chart.getChart().getCategoryPlot().getRenderer().setSeriesPaint(top.size(), new Color(110, 110, 110));
		}
		chart.getChart().getCategoryPlot().setOrientation(PlotOrientation.HORIZONTAL);
		saveDay(chart, iterationFile, "transfers", l);
	}

	/** Percent of the bar's total rides; a bar without rides is zero. */
	private static double share(Map<String, Integer> bar, int value) {
		int total = bar.values().stream().mapToInt(Integer::intValue).sum();
		return total == 0 ? 0 : 100.0 * value / total;
	}

	private static double[] percent(double[] shares) {
		return Arrays.stream(shares).map(v -> 100 * zeroIfNaN(v)).toArray();
	}

	/** A stop that boards: its route, its station and the name "<station> to <last station of the route>". */
	private record Stop(String routeId, String stationId, String name) {
	}

	private static List<Stop> boardingStops(Line line) {
		List<Stop> stops = new ArrayList<>();
		for (Route route : line.routes()) {
			String end = route.stops().get(route.stops().size() - 1).stationId();
			for (RouteStop stop : route.stops()) {
				if (stop.boardingOpen().isPresent()) {
					stops.add(new Stop(route.id(), stop.stationId(), stop.stationId() + " to " + end));
				}
			}
		}
		return stops;
	}

	/** The name, or with the route appended if another series of the chart already has it. */
	private static String unique(Set<String> used, String name, String routeId) {
		String result = used.contains(name) ? name + " (route " + routeId + ")" : name;
		used.add(result);
		return result;
	}

	private static String number(double value) {
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}

	private static String dayName(String kpi, String line) {
		return "cablecar_" + kpi + "_" + line + ".png";
	}

	/** Saves a per-iteration chart at 1024 x 768; the time axis stays fractional. */
	private static void saveDay(ChartUtil chart, Function<String, String> iterationFile, String kpi, String line) {
		ChartStyle.save(chart, iterationFile.apply(dayName(kpi, line)), DAY_WIDTH, DAY_HEIGHT);
	}

	/** Runs one per-iteration chart; a failure is logged and does not stop the other charts. */
	private static void drawDay(String kpi, String line, Function<String, String> iterationFile, Runnable chart) {
		try {
			chart.run();
		} catch (RuntimeException | LinkageError | InternalError e) {
			LOG.warn("Could not draw the chart {}", iterationFile.apply(dayName(kpi, line)), e);
		}
	}

	/** Saves a chart over the iterations; the iteration axis only shows whole numbers. */
	private static void saveStats(ChartUtil chart, String file) {
		ChartStyle.save(chart, file, STATS_WIDTH, STATS_HEIGHT, true);
	}

	private static String name(String kpi, String line) {
		return "cablecar_stats_" + kpi + "_" + line + ".png";
	}

	/** Runs one chart; a failure is logged and does not stop the other charts. */
	private static void draw(String line, String kpi, Function<String, String> outputFile, Runnable chart) {
		try {
			chart.run();
		} catch (RuntimeException | LinkageError | InternalError e) {
			LOG.warn("Could not draw the chart {}", outputFile.apply(name(kpi, line)), e);
		}
	}

	private static double zeroIfNaN(double value) {
		return Double.isNaN(value) ? 0 : value;
	}

	/** Adds a series over the iterations; an iteration with a NaN value keeps its point as NaN, so the line breaks there. */
	private static void series(XYLineChart chart, String title, List<LineStats> stats, ToDoubleFunction<LineStats> value) {
		chart.addSeries(title, stats.stream().mapToDouble(LineStats::iteration).toArray(),
				stats.stream().mapToDouble(value).toArray());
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
