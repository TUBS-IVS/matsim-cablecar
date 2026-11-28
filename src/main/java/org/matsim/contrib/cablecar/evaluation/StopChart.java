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

import static org.matsim.contrib.cablecar.evaluation.ChartStyle.BAND;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.GRIDLINE;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.INK;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.INK_SECONDARY;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.LIGHT_GRAY;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.MID_GRAY;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.PALETTE;
import static org.matsim.contrib.cablecar.evaluation.ChartStyle.SURFACE;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.IntToDoubleFunction;
import java.util.function.Supplier;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.LegendItem;
import org.jfree.chart.annotations.XYPointerAnnotation;
import org.jfree.chart.annotations.XYTextAnnotation;
import org.jfree.chart.annotations.XYTitleAnnotation;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.axis.NumberTickUnit;
import org.jfree.chart.axis.SymbolAxis;
import org.jfree.chart.axis.ValueAxis;
import org.jfree.chart.block.BlockBorder;
import org.jfree.chart.plot.CombinedDomainXYPlot;
import org.jfree.chart.plot.DatasetRenderingOrder;
import org.jfree.chart.plot.IntervalMarker;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.StackedXYBarRenderer;
import org.jfree.chart.renderer.xy.StandardXYBarPainter;
import org.jfree.chart.renderer.xy.XYBarRenderer;
import org.jfree.chart.renderer.xy.XYItemRenderer;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.chart.renderer.xy.XYStepRenderer;
import org.jfree.chart.title.LegendTitle;
import org.jfree.chart.title.TextTitle;
import org.jfree.chart.ui.Layer;
import org.jfree.chart.ui.RectangleAnchor;
import org.jfree.chart.ui.RectangleInsets;
import org.jfree.chart.ui.TextAnchor;
import org.jfree.data.RangeType;
import org.jfree.data.xy.DefaultTableXYDataset;
import org.jfree.data.xy.XYDataset;
import org.jfree.data.xy.XYIntervalSeries;
import org.jfree.data.xy.XYIntervalSeriesCollection;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.FeederStops;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.QueueEntry;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StopDay;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StripTick;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.RouteTemplate;

/**
 * The stop chart of every boarding stop (stop chart design sections 6.1 and 8): four panels on one time axis, the pt
 * arrivals at the feeder stops with the persons transferring, the queue entries by origin against the boardings and the
 * nominal capacity, the queue and the wait. A day view over the service hours and, for a stop with queue entries, a peak
 * view over the peak window.
 */
public final class StopChart {

	private static final Logger LOG = LogManager.getLogger(StopChart.class);

	public static final int WIDTH = 1024, HEIGHT = 1120;

	private static final int DAY_BIN_MINUTES = 5;
	private static final int PEAK_BIN_MINUTES = 1;
	/** Also in the peak view: 1-min bins leave gaps wherever nobody entered. */
	private static final int WAIT_BIN_MINUTES = 5;
	private static final int DAY_LABELS_PER_ROW = 2;
	private static final int DAY_LABEL_MIN_PERSONS = 3;
	private static final int PEAK_LABEL_MIN_PERSONS = 2;
	private static final String[] GRADES = { "A", "B", "C", "D", "E", "F" };
	private static final String NO_TRANSFER = "no transfer to this stop";
	private static final String OTHER_ACCESS = "other access";

	/** The strip: a tick stands {@link #TICK_BELOW} below its row's center and is at least {@link #TICK_MIN} high. */
	private static final double TICK_BELOW = 0.36, TICK_MIN = 0.14, TICK_GROWTH = 0.58;
	/** Headroom above the data of a value axis, for the legend and the direct labels. */
	private static final double UPPER_MARGIN = 0.32;
	/** The diameter in px of the dot of a wait point without neighbours. */
	private static final double DOT = 5;

	private static final Stroke HAIR = new BasicStroke(1f);
	private static final Stroke LINE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final Stroke DASHED = new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
			new float[] { 6f, 4f }, 0f);
	private static final Font TITLE = new Font("SansSerif", Font.BOLD, 16);
	private static final Font SUBTITLE = new Font("SansSerif", Font.PLAIN, 12);
	private static final Font LABEL = new Font("SansSerif", Font.PLAIN, 12);
	private static final Font SMALL = new Font("SansSerif", Font.PLAIN, 11);
	/** The slightly transparent surface behind legends and marker labels. */
	private static final Color LEGEND_BACKGROUND = new Color(SURFACE.getRed(), SURFACE.getGreen(), SURFACE.getBlue(), 235);
	private static final Color LABEL_BACKGROUND = new Color(SURFACE.getRed(), SURFACE.getGreen(), SURFACE.getBlue(), 225);

	private StopChart() {
	}

	/** Draws the day view of every StopDay and the peak view of those with queue entries; a failure is logged per file. */
	public static void write(int iteration, CablecarSpecification spec, FeederStops feederStops, List<StopDay> days,
			List<StationEvaluation> evaluations, AnalysisSettings settings, Function<String, String> iterationFile) {
		for (StopDay day : days) {
			try {
				writeStop(iteration, spec, feederStops, day, evaluations, settings, iterationFile);
			} catch (RuntimeException | LinkageError | InternalError e) {
				LOG.warn("Could not draw the stop charts of {}", day.stop().stop().facilityId(), e);
			}
		}
	}

	private static void writeStop(int iteration, CablecarSpecification spec, FeederStops feederStops, StopDay day,
			List<StationEvaluation> evaluations, AnalysisSettings settings, Function<String, String> iterationFile) {
		RouteTemplate template = day.stop().route();
		String lineId = template.lineId();
		String routeId = template.routeId();
		String stationId = day.stop().stop().stationId();
		StationEvaluation evaluation = evaluations.stream()
				.filter(e -> e.measures().routeId().equals(routeId) && e.measures().stationId().equals(stationId))
				.findFirst().orElse(null);
		if (evaluation == null) {
			LOG.warn("No evaluation of station {} on route {}, so it gets no stop chart", stationId, routeId);
			return;
		}
		draw(iterationFile.apply(dayFile(lineId, routeId, stationId)),
				() -> chart(iteration, spec, feederStops.radius(), day, evaluation, settings, false));
		if (!day.entries().isEmpty()) {
			draw(iterationFile.apply(peakFile(lineId, routeId, stationId)),
					() -> chart(iteration, spec, feederStops.radius(), day, evaluation, settings, true));
		}
	}

	static String dayFile(String lineId, String routeId, String stationId) {
		return "cablecar_stop_" + lineId + "_" + routeId + "_" + stationId + ".png";
	}

	static String peakFile(String lineId, String routeId, String stationId) {
		return "cablecar_stop_peak_" + lineId + "_" + routeId + "_" + stationId + ".png";
	}

	/** The service hours: first departure to last departure plus the travel time, out to whole hours, at least 1 h. */
	static double[] daySpanHours(Route route, RouteTemplate template) {
		double travel = template.stops().getLast().arrivalOffset();
		double from = Math.floor(route.firstDeparture() / 3600);
		double to = Math.ceil((route.lastDeparture() + travel) / 3600);
		return new double[] { from, Math.max(to, from + 1) };
	}

	/** The peak window with a third of its length before and after it, in hours. */
	static double[] peakSpanHours(int peakStartMinute, int windowMinutes) {
		double margin = windowMinutes / 3.0;
		return new double[] { (peakStartMinute - margin) / 60, (peakStartMinute + windowMinutes + margin) / 60 };
	}

	static String title(int iteration, String lineId, String stationName, String towardsName, String stationId, String routeId,
			boolean peak) {
		return "Cable car " + lineId + ": " + stationName + " towards " + towardsName + " (" + stationId + ", " + routeId
				+ "), pt arrivals, demand, queue and wait" + (peak ? ", peak hour" : "") + ", it." + iteration;
	}

	/** The key numbers of the stop; a wait of NaN (nobody boarded) reads "n/a". */
	static String subtitle(int boardings, double meanWaitSeconds, double maxWaitSeconds, int maxWaiting, int capacity,
			double headwaySeconds) {
		return String.format(Locale.ENGLISH, "%,d boardings  ·  mean wait %s  ·  longest %s  ·  up to %d waiting  ·  "
				+ "cabins of %d places every %s s", boardings, minutes(meanWaitSeconds), minutes(maxWaitSeconds), maxWaiting,
				capacity, Csv.number(headwaySeconds));
	}

	/**
	 * The ticks that get their number written on: in the day view the two largest of each row with at least 3 persons, in
	 * the peak view every tick with at least 2; only ticks inside the view.
	 */
	static List<StripTick> labelled(List<StripTick> ticks, boolean peak, double fromHours, double toHours) {
		List<StripTick> inView = ticks.stream()
				.filter(t -> t.arrival() / 3600 >= fromHours && t.arrival() / 3600 <= toHours).toList();
		if (peak) {
			return inView.stream().filter(t -> t.transferring() >= PEAK_LABEL_MIN_PERSONS).toList();
		}
		Map<Integer, List<StripTick>> byRow = new TreeMap<>();
		inView.forEach(t -> byRow.computeIfAbsent(t.row(), r -> new ArrayList<>()).add(t));
		List<StripTick> result = new ArrayList<>();
		for (List<StripTick> row : byRow.values()) {
			row.stream().sorted(Comparator.comparingInt(StripTick::transferring).reversed())
					.filter(t -> t.transferring() >= DAY_LABEL_MIN_PERSONS).limit(DAY_LABELS_PER_ROW).forEach(result::add);
		}
		return result;
	}

	/** How many bounds lie at or below the longest wait: the LOS markers up to the class of the longest wait. */
	static int losMarkers(List<Double> waitBoundsMinutes, double longestMinutes) {
		return (int) waitBoundsMinutes.stream().filter(b -> b <= longestMinutes).count();
	}

	/** The nominal capacity of a bin: cabin capacity times the departures per bin. */
	static double capacityPerBin(int capacity, double headwaySeconds, int binMinutes) {
		return capacity * binMinutes * 60 / headwaySeconds;
	}

	/** "capacity <places> places per <bin>", the places to one decimal and without one if whole. */
	static String capacityLabel(double places, int binMinutes) {
		return "capacity " + Csv.number(Math.round(places * 10) / 10.0) + " places " + per(binMinutes);
	}

	/** "from <line>" for a line of the strip, "from other lines", "on foot" for {@code walk}, else the mode. */
	static String legendLabel(String origin, StopDay day) {
		if (origin.equals(StopDay.OTHER_LINES)) {
			return "from other lines";
		}
		if (day.rows().contains(origin)) {
			return "from " + origin;
		}
		return origin.equals(TransportMode.walk) ? "on foot" : origin;
	}

	/** True if the right fifth of the panel holds less than the left fifth, so the legend goes there. */
	static boolean legendRight(double[] valuesPerBin) {
		if (valuesPerBin.length == 0) {
			return true;
		}
		int k = Math.max(1, valuesPerBin.length / 5);
		double left = 0, right = 0;
		for (int i = 0; i < k; i++) {
			left = Math.max(left, valuesPerBin[i]);
			right = Math.max(right, valuesPerBin[valuesPerBin.length - 1 - i]);
		}
		return right <= left;
	}

	// --- the chart ---------------------------------------------------------------------------------------

	/** One view of one stop; package-private for the tests. */
	static JFreeChart chart(int iteration, CablecarSpecification spec, double radius, StopDay day,
			StationEvaluation evaluation, AnalysisSettings settings, boolean peak) {
		RouteTemplate template = day.stop().route();
		Route route = spec.lines().stream().filter(l -> l.id().equals(template.lineId())).flatMap(l -> l.routes().stream())
				.filter(r -> r.id().equals(template.routeId())).findFirst().orElseThrow(() -> new NoSuchElementException(
						"unknown route '" + template.routeId() + "' of line '" + template.lineId() + "'"));
		int peakStart = evaluation.peakHourStartMinute();
		int window = settings.peakWindowMinutes();
		double[] span = peak ? peakSpanHours(peakStart, window) : daySpanHours(route, template);
		double from = span[0], to = span[1];
		int bin = peak ? PEAK_BIN_MINUTES : DAY_BIN_MINUTES;

		CombinedDomainXYPlot plot = combined(from, to, peak ? 0.25 : 1);
		XYPlot queue = queuePanel(evaluation.measures().minutes(), from, to);
		plot.add(strip(day, peak, from, to, radius), 2);
		plot.add(demand(day, from, to, bin, template.capacity(), route.headwaySeconds()), 3);
		plot.add(queue, 3);
		plot.add(waits(day.entries(), from, to, settings.waitBoundsMinutes()), 2);
		if (!day.entries().isEmpty()) {
			peakBands(plot, queue, peakStart, window);
		}

		String stationId = day.stop().stop().stationId();
		String towards = spec.station(template.stops().getLast().stationId()).name();
		JFreeChart chart = new JFreeChart(title(iteration, template.lineId(), spec.station(stationId).name(), towards,
				stationId, template.routeId(), peak), TITLE, plot, false);
		chart.getTitle().setPaint(INK);
		StationMeasures m = evaluation.measures();
		TextTitle sub = new TextTitle(subtitle(m.boardings(), evaluation.meanWait(), evaluation.maxWait(), m.maxWaiting(),
				template.capacity(), route.headwaySeconds()), SUBTITLE);
		sub.setPaint(INK_SECONDARY);
		sub.setPadding(new RectangleInsets(2, 0, 6, 0));
		chart.addSubtitle(sub);
		chart.setBackgroundPaint(SURFACE);
		// room for the last tick label of the time axis, which is centred on the right edge
		chart.setPadding(new RectangleInsets(0, 0, 0, 14));
		return chart;
	}

	/**
	 * 1: one row per shown line, a tick per visit; a tick with persons transferring is in its line's color and grows with
	 * them, scaled to the day's largest count, so both views share the scale.
	 */
	private static XYPlot strip(StopDay day, boolean peak, double from, double to, double radius) {
		List<String> rows = day.rows();
		int most = Math.max(1, day.ticks().stream().mapToInt(StripTick::transferring).max().orElse(1));
		double width = (to - from) * 0.0032;
		XYIntervalSeries none = new XYIntervalSeries(NO_TRANSFER);
		List<XYIntervalSeries> byRow = rows.stream().map(XYIntervalSeries::new).toList();
		for (StripTick tick : day.ticks()) {
			double t = tick.arrival() / 3600;
			if (t < from || t > to || tick.row() < 0 || tick.row() >= rows.size()) {
				continue;
			}
			double bottom = tick.row() - TICK_BELOW, top = bottom + tickHeight(tick.transferring(), most);
			(tick.transferring() == 0 ? none : byRow.get(tick.row())).add(t, t - width / 2, t + width / 2, top, bottom, top);
		}
		XYIntervalSeriesCollection strip = new XYIntervalSeriesCollection();
		strip.addSeries(none);
		byRow.forEach(strip::addSeries);
		XYBarRenderer ticks = new XYBarRenderer();
		ticks.setUseYInterval(true);
		ticks.setBarPainter(new StandardXYBarPainter());
		ticks.setShadowVisible(false);
		ticks.setSeriesPaint(0, LIGHT_GRAY);
		for (int i = 0; i < rows.size(); i++) {
			ticks.setSeriesPaint(i + 1, rows.get(i).equals(StopDay.OTHER_LINES) ? MID_GRAY : slot(i));
		}
		// the legend names only the series with ticks in the view; the colors stay by row, so they are the same in both views
		for (int i = 0; i < strip.getSeriesCount(); i++) {
			ticks.setSeriesVisibleInLegend(i, strip.getSeries(i).getItemCount() > 0);
		}
		int height = Math.max(1, rows.size());
		SymbolAxis axis = new SymbolAxis("pt arrivals", rows.toArray(String[]::new));
		axis.setGridBandsVisible(false);
		axis.setRange(-0.55, height + 0.1);
		axisStyle(axis);
		XYPlot p = panel(strip, ticks, axis);
		p.setRangeGridlinesVisible(false);
		for (StripTick tick : labelled(day.ticks(), peak, from, to)) {
			double top = tick.row() - TICK_BELOW + tickHeight(tick.transferring(), most);
			XYTextAnnotation label = new XYTextAnnotation(String.valueOf(tick.transferring()), tick.arrival() / 3600, top + 0.04);
			label.setFont(SMALL);
			label.setPaint(INK_SECONDARY);
			label.setTextAnchor(TextAnchor.BOTTOM_CENTER);
			p.addAnnotation(label);
		}
		String text = day.stop().feederStops().isEmpty() ? "no pt stop within " + Csv.number(radius) + " m"
				: "one tick per arrival; height = persons transferring to this stop";
		XYTextAnnotation note = new XYTextAnnotation(text, from + (to - from) * 0.006, height + 0.05);
		note.setFont(SMALL);
		note.setPaint(INK_SECONDARY);
		note.setTextAnchor(TextAnchor.TOP_LEFT);
		p.addAnnotation(note);
		legend(p, true); // the note takes the top left
		return p;
	}

	private static double tickHeight(int transferring, int most) {
		return transferring == 0 ? TICK_MIN : TICK_MIN + TICK_GROWTH * transferring / most;
	}

	/** 2: the queue entries per bin stacked by origin, the persons boarded per bin and the nominal capacity. */
	private static XYPlot demand(StopDay day, double from, double to, int bin, int capacity, double headwaySeconds) {
		Bins bins = Bins.of(from, to, bin);
		DefaultTableXYDataset entries = new DefaultTableXYDataset();
		List<Color> colors = new ArrayList<>();
		List<Boolean> withData = new ArrayList<>();
		double[] total = new double[bins.count()];
		for (DemandSeries series : demandSeries(day)) {
			double[] v = bins.count(day.entries().stream().filter(e -> series.origins().contains(e.origin()))
					.mapToDouble(QueueEntry::queueEntry));
			XYSeries s = new XYSeries(series.label(), true, false);
			bins.addTo(s, v);
			entries.addSeries(s);
			colors.add(series.color());
			withData.add(DoubleStream.of(v).sum() > 0);
			for (int i = 0; i < total.length; i++) {
				total[i] += v[i];
			}
		}
		entries.setIntervalWidth(bin / 60.0);
		NumberAxis axis = values("entering the queue " + per(bin));
		XYBarRenderer bars = bars(colors);
		for (int i = 0; i < withData.size(); i++) {
			bars.setSeriesVisibleInLegend(i, withData.get(i));
		}
		XYPlot p = panel(entries, bars, axis);

		double[] boarded = bins.count(day.entries().stream().filter(QueueEntry::boarded).mapToDouble(QueueEntry::serviceStart));
		XYSeries s = new XYSeries("boarded", true, false);
		bins.addTo(s, boarded);
		XYLineAndShapeRenderer line = new XYLineAndShapeRenderer(true, false);
		line.setSeriesPaint(0, INK);
		line.setSeriesStroke(0, LINE);
		line.setSeriesVisibleInLegend(0, DoubleStream.of(boarded).sum() > 0);
		// the renderer first: the plot sizes its axis with the renderer of the dataset as soon as the dataset is set
		p.setRenderer(1, line);
		p.setDataset(1, new XYSeriesCollection(s));
		p.setDatasetRenderingOrder(DatasetRenderingOrder.FORWARD);

		double places = capacityPerBin(capacity, headwaySeconds, bin);
		dashed(p, places, capacityLabel(places, bin), true);
		// Decision 5: the axis reaches the capacity marker, so the marker stays visible when demand is low
		double top = Math.max(places, Math.max(DoubleStream.of(total).max().orElse(0), DoubleStream.of(boarded).max().orElse(0)));
		axis.setRange(0, Math.max(1, top * (1 + UPPER_MARGIN)));
		legend(p, legendRight(total));
		return p;
	}

	/** One stacked series of the demand panel: its legend label, color and the origins it counts. */
	record DemandSeries(String label, Color color, List<String> origins) {
	}

	/**
	 * The demand series bottom-up in {@code day.origins()} order: shown line i in palette slot i, "other lines" in mid
	 * gray, mode j in slot (shown lines + j) while a slot is left; the modes after the last slot and {@code unknown} fold
	 * into one light gray "other access" series on top, so no color stands for two things.
	 */
	static List<DemandSeries> demandSeries(StopDay day) {
		List<String> lines = day.origins().stream().filter(o -> !o.equals(StopDay.OTHER_LINES) && day.rows().contains(o))
				.toList();
		List<DemandSeries> result = new ArrayList<>();
		List<String> folded = new ArrayList<>();
		int mode = 0;
		for (String origin : day.origins()) {
			if (lines.contains(origin)) {
				result.add(new DemandSeries(legendLabel(origin, day), slot(lines.indexOf(origin)), List.of(origin)));
			} else if (origin.equals(StopDay.OTHER_LINES)) {
				result.add(new DemandSeries(legendLabel(origin, day), MID_GRAY, List.of(origin)));
			} else if (!origin.equals(CablecarRideAnalysis.UNKNOWN) && lines.size() + mode < PALETTE.length) {
				result.add(new DemandSeries(legendLabel(origin, day), PALETTE[lines.size() + mode], List.of(origin)));
				mode++;
			} else {
				folded.add(origin);
			}
		}
		if (!folded.isEmpty()) {
			result.add(new DemandSeries(OTHER_ACCESS, LIGHT_GRAY, List.copyOf(folded)));
		}
		return result;
	}

	/** 3: the persons waiting per minute as a 2px ink step line, labeled at its first maximum in the view. */
	private static XYPlot queuePanel(List<MinuteStats> minutes, double from, double to) {
		int first = (int) Math.ceil(from * 60 - 1e-9), last = (int) Math.floor(to * 60 + 1e-9);
		double[] byMinute = new double[Math.max(0, last - first + 1)];
		XYSeries waiting = new XYSeries("persons waiting");
		for (MinuteStats m : minutes.stream().sorted(Comparator.comparingInt(MinuteStats::minute)).toList()) {
			// one minute beyond each end, so the step line runs to the edges of the view
			if (m.minute() >= first - 1 && m.minute() <= last + 1) {
				waiting.add(m.minute() / 60.0, m.maxWaiting());
			}
			if (m.minute() >= first && m.minute() <= last) {
				byMinute[m.minute() - first] = m.maxWaiting();
			}
		}
		XYStepRenderer line = new XYStepRenderer();
		line.setSeriesPaint(0, INK);
		line.setSeriesStroke(0, LINE);
		XYPlot p = panel(new XYSeriesCollection(waiting), line, values("persons waiting"));
		// no area wash: it would sit on the gray of the peak hour band and read as a second band
		pointAtMax(p, byMinute, i -> (first + i) / 60.0, "%.0f waiting");
		return p;
	}

	/**
	 * 4: the longest and the mean wait per 5-min bin of queue entry ({@link #waitPoints}), with gaps where nobody entered,
	 * and the LOS markers up to the class of the longest wait.
	 */
	private static XYPlot waits(List<QueueEntry> entries, double from, double to, List<Double> waitBoundsMinutes) {
		List<WaitPoint> points = waitPoints(entries, from, to);
		XYSeries longestSeries = new XYSeries("longest wait", true, true);
		XYSeries meanSeries = new XYSeries("mean wait", true, true);
		double[] longest = new double[points.size()];
		for (int i = 0; i < points.size(); i++) {
			WaitPoint point = points.get(i);
			longestSeries.add(point.centerHours(), Double.isNaN(point.longestMinutes()) ? null : (Number) point.longestMinutes());
			meanSeries.add(point.centerHours(), Double.isNaN(point.meanMinutes()) ? null : (Number) point.meanMinutes());
			longest[i] = Double.isNaN(point.longestMinutes()) ? 0 : point.longestMinutes();
		}
		XYSeriesCollection waits = new XYSeriesCollection(longestSeries);
		waits.addSeries(meanSeries);
		XYPlot p = panel(waits, waitRenderer(waits), values("wait [min]"));
		double top = DoubleStream.of(longest).max().orElse(0);
		for (int i = 0; i < losMarkers(waitBoundsMinutes, top); i++) {
			double bound = waitBoundsMinutes.get(i);
			dashed(p, bound, "LOS " + GRADES[i + 1] + " from " + Csv.number(bound) + " min", true);
		}
		legend(p, legendRight(longest));
		// Decision 8: the label names the center of its bin, cut to the minute
		pointAtMax(p, longest, i -> points.get(i).centerHours(), "longest %.1f min");
		return p;
	}

	/**
	 * The longest wait in ink and the mean wait in mid gray as 2px lines; a point without neighbours gets a dot, so no bin
	 * with entries is lost. A series without any value is left out of the legend.
	 */
	static XYLineAndShapeRenderer waitRenderer(XYSeriesCollection waits) {
		XYLineAndShapeRenderer lines = new XYLineAndShapeRenderer(true, false) {
			@Override
			public boolean getItemShapeVisible(int series, int item) {
				// a line needs two neighbouring points; a point alone gets a dot
				return standalone(waits.getSeries(series), item);
			}

			@Override
			public LegendItem getLegendItem(int datasetIndex, int series) {
				// the super class shows a shape if item 0 has one; both series keep a plain line in the legend
				LegendItem item = super.getLegendItem(datasetIndex, series);
				if (item != null) {
					item.setShapeVisible(false);
				}
				return item;
			}
		};
		for (int i = 0; i < waits.getSeriesCount(); i++) {
			lines.setSeriesPaint(i, i == 0 ? INK : MID_GRAY);
			lines.setSeriesStroke(i, LINE);
			lines.setSeriesShape(i, new Ellipse2D.Double(-DOT / 2, -DOT / 2, DOT, DOT));
			XYSeries series = waits.getSeries(i);
			lines.setSeriesVisibleInLegend(i, IntStream.range(0, series.getItemCount()).anyMatch(k -> hasValue(series, k)));
		}
		lines.setDefaultShapesFilled(true);
		return lines;
	}

	/** The waits of the persons who entered the queue in one 5-min bin; NaN where there is none. */
	record WaitPoint(double centerHours, double longestMinutes, double meanMinutes) {
	}

	/**
	 * The 5-min bins of queue entry whose center lies in the view, in order: the longest wait over all entries, censored
	 * minimum waits included, and the mean over the boarded entries (Decision 4, the rule of {@link WaitBins}).
	 */
	static List<WaitPoint> waitPoints(List<QueueEntry> entries, double from, double to) {
		Bins bins = Bins.of(from, to, WAIT_BIN_MINUTES);
		double[] longest = new double[bins.count()];
		double[] sum = new double[bins.count()];
		int[] entered = new int[bins.count()];
		int[] boarded = new int[bins.count()];
		for (QueueEntry e : entries) {
			int b = bins.index(e.queueEntry());
			if (b < 0 || Double.isNaN(e.waitTime())) {
				continue;
			}
			longest[b] = Math.max(longest[b], e.waitTime() / 60);
			entered[b]++;
			if (e.boarded()) {
				sum[b] += e.waitTime() / 60;
				boarded[b]++;
			}
		}
		List<WaitPoint> points = new ArrayList<>();
		for (int b = 0; b < bins.count(); b++) {
			double center = bins.center(b);
			// a bin that overhangs the view has its center outside it: its point would be off the chart
			if (center >= from && center <= to) {
				points.add(new WaitPoint(center, entered[b] == 0 ? Double.NaN : longest[b],
						boarded[b] == 0 ? Double.NaN : sum[b] / boarded[b]));
			}
		}
		return points;
	}

	/** True if the item has a value and neither neighbour has one, so no line segment reaches it. */
	static boolean standalone(XYSeries series, int item) {
		return hasValue(series, item) && !hasValue(series, item - 1) && !hasValue(series, item + 1);
	}

	private static boolean hasValue(XYSeries series, int item) {
		if (item < 0 || item >= series.getItemCount()) {
			return false;
		}
		Number y = series.getY(item);
		return y != null && !Double.isNaN(y.doubleValue());
	}

	/** The peak window as a light band behind every panel, named in the queue panel. */
	private static void peakBands(CombinedDomainXYPlot plot, XYPlot queue, int peakStart, int window) {
		double start = peakStart / 60.0, end = (peakStart + window) / 60.0;
		for (XYPlot subplot : plot.getSubplots()) {
			IntervalMarker m = new IntervalMarker(start, end);
			m.setPaint(BAND);
			m.setOutlinePaint(null);
			if (subplot == queue) {
				m.setLabel("peak hour " + ChartStyle.clock().format(start) + " to " + ChartStyle.clock().format(end));
				m.setLabelFont(SMALL);
				m.setLabelPaint(INK_SECONDARY);
				m.setLabelBackgroundColor(new Color(0, 0, 0, 0));
				m.setLabelAnchor(RectangleAnchor.TOP_LEFT);
				m.setLabelTextAnchor(TextAnchor.TOP_LEFT);
				m.setLabelOffset(new RectangleInsets(3, 4, 3, 4));
			}
			subplot.addDomainMarker(m, Layer.BACKGROUND);
		}
	}

	// --- chrome ----------------------------------------------------------------------------------------

	private static CombinedDomainXYPlot combined(double from, double to, double tickHours) {
		NumberAxis time = new NumberAxis("time of day");
		time.setRange(from, to);
		time.setTickUnit(new NumberTickUnit(tickHours, ChartStyle.clock()));
		axisStyle(time);
		CombinedDomainXYPlot plot = new CombinedDomainXYPlot(time);
		plot.setGap(12);
		return plot;
	}

	private static XYPlot panel(XYDataset dataset, XYItemRenderer renderer, ValueAxis y) {
		XYPlot p = new XYPlot(dataset, null, y, renderer);
		p.setBackgroundPaint(SURFACE);
		p.setOutlineVisible(false);
		p.setDomainGridlinePaint(GRIDLINE);
		p.setRangeGridlinePaint(GRIDLINE);
		p.setDomainGridlineStroke(HAIR);
		p.setRangeGridlineStroke(HAIR);
		p.setAxisOffset(RectangleInsets.ZERO_INSETS);
		return p;
	}

	private static NumberAxis values(String label) {
		NumberAxis a = new NumberAxis(label);
		a.setStandardTickUnits(NumberAxis.createIntegerTickUnits(Locale.ENGLISH));
		a.setRangeType(RangeType.POSITIVE);
		a.setAutoRangeMinimumSize(1.0);
		a.setUpperMargin(UPPER_MARGIN);
		axisStyle(a);
		return a;
	}

	private static void axisStyle(ValueAxis a) {
		a.setLabelFont(LABEL);
		a.setLabelPaint(INK_SECONDARY);
		a.setTickLabelFont(SMALL);
		a.setTickLabelPaint(INK_SECONDARY);
		a.setAxisLinePaint(ChartStyle.AXIS);
		a.setTickMarkPaint(ChartStyle.AXIS);
	}

	/** Stacked bars without gaps in the data; the 1px surface outline makes the 2px gap between bars and segments. */
	private static XYBarRenderer bars(List<Color> colors) {
		XYBarRenderer r = new StackedXYBarRenderer(0);
		r.setBarPainter(new StandardXYBarPainter());
		r.setShadowVisible(false);
		r.setDrawBarOutline(true);
		r.setDefaultOutlinePaint(SURFACE);
		r.setDefaultOutlineStroke(HAIR);
		for (int i = 0; i < colors.size(); i++) {
			r.setSeriesPaint(i, colors.get(i));
		}
		return r;
	}

	/** The panel's legend inside it, at the top right or left, on a slightly transparent surface. */
	private static void legend(XYPlot p, boolean right) {
		if (p.getLegendItems().getItemCount() == 0) {
			return; // no series with data in the view
		}
		LegendTitle l = new LegendTitle(p);
		l.setItemFont(SMALL);
		l.setItemPaint(INK_SECONDARY);
		l.setBackgroundPaint(LEGEND_BACKGROUND);
		l.setFrame(BlockBorder.NONE);
		l.setPadding(new RectangleInsets(2, 6, 2, 6));
		XYTitleAnnotation an = new XYTitleAnnotation(right ? 0.995 : 0.005, 0.995, l,
				right ? RectangleAnchor.TOP_RIGHT : RectangleAnchor.TOP_LEFT);
		an.setMaxWidth(0.62);
		p.addAnnotation(an);
	}

	/** A dashed threshold line with its label above it, at the left or the right, on a slightly transparent surface. */
	private static void dashed(XYPlot p, double y, String label, boolean labelRight) {
		ValueMarker m = new ValueMarker(y);
		m.setPaint(INK_SECONDARY);
		m.setStroke(DASHED);
		m.setLabel(label);
		m.setLabelFont(SMALL);
		m.setLabelPaint(INK_SECONDARY);
		m.setLabelAnchor(labelRight ? RectangleAnchor.TOP_RIGHT : RectangleAnchor.TOP_LEFT);
		m.setLabelTextAnchor(labelRight ? TextAnchor.BOTTOM_RIGHT : TextAnchor.BOTTOM_LEFT);
		m.setLabelOffset(new RectangleInsets(2, 6, 2, 6));
		m.setLabelBackgroundColor(LABEL_BACKGROUND);
		p.addRangeMarker(m);
	}

	/** One direct label at the first maximum of {@code v}, pointing at it from above; none if the maximum is not above 0. */
	private static void pointAtMax(XYPlot p, double[] v, IntToDoubleFunction hoursOf, String format) {
		if (v.length == 0) {
			return;
		}
		int imax = 0;
		for (int i = 1; i < v.length; i++) {
			if (v[i] > v[imax]) {
				imax = i;
			}
		}
		if (!(v[imax] > 0)) {
			return;
		}
		double x = hoursOf.applyAsDouble(imax);
		boolean leftHalf = imax < v.length / 2;
		String text = String.format(Locale.ENGLISH, format, v[imax]) + " at " + ChartStyle.clock().format(x);
		XYPointerAnnotation an = new XYPointerAnnotation(text, x, v[imax], leftHalf ? -Math.PI / 4 : -3 * Math.PI / 4);
		an.setFont(SMALL);
		an.setPaint(INK);
		an.setArrowPaint(INK_SECONDARY);
		an.setArrowWidth(3);
		an.setArrowLength(6);
		an.setTipRadius(3);
		an.setBaseRadius(26);
		an.setLabelOffset(3);
		an.setTextAnchor(leftHalf ? TextAnchor.BOTTOM_LEFT : TextAnchor.BOTTOM_RIGHT);
		p.addAnnotation(an);
	}

	// --- helpers -------------------------------------------------------------------------------------

	/** Draws one PNG; a failure is logged and does not stop the other charts. */
	private static void draw(String file, Supplier<JFreeChart> chart) {
		try {
			ChartStyle.saveWithLogo(chart.get(), file, WIDTH, HEIGHT);
		} catch (RuntimeException | LinkageError | InternalError e) {
			LOG.warn("Could not draw the chart {}", file, e);
		}
	}

	private static Color slot(int i) {
		return i < PALETTE.length ? PALETTE[i] : LIGHT_GRAY;
	}

	private static String minutes(double seconds) {
		return Double.isNaN(seconds) ? "n/a" : String.format(Locale.ENGLISH, "%.1f min", seconds / 60);
	}

	private static String per(int binMinutes) {
		return binMinutes == 1 ? "per min" : "per " + binMinutes + " min";
	}

	/**
	 * The bins of {@code minutes} length that cover the view: bin {@code b} spans the clock minutes
	 * [(first + b) · minutes, (first + b + 1) · minutes).
	 */
	private record Bins(int first, int count, int minutes) {

		static Bins of(double fromHours, double toHours, int minutes) {
			// the epsilon keeps a view edge such as 437 / 60.0 h on its minute
			int first = (int) Math.floor(fromHours * 60 / minutes + 1e-9);
			int last = (int) Math.ceil(toHours * 60 / minutes - 1e-9);
			return new Bins(first, Math.max(1, last - first), minutes);
		}

		/** The bin of a time in seconds, -1 outside the view or for NaN. */
		int index(double seconds) {
			if (Double.isNaN(seconds)) {
				return -1;
			}
			int b = (int) Math.floor(seconds / 60 / minutes) - first;
			return b >= 0 && b < count ? b : -1;
		}

		/** How many of the times in seconds fall into each bin. */
		double[] count(DoubleStream seconds) {
			double[] v = new double[count];
			seconds.forEach(s -> {
				int b = index(s);
				if (b >= 0) {
					v[b]++;
				}
			});
			return v;
		}

		/** The bin center in hours. */
		double center(int b) {
			return (first + b + 0.5) * minutes / 60.0;
		}

		void addTo(XYSeries series, double[] v) {
			for (int b = 0; b < v.length; b++) {
				series.add(center(b), v[b]);
			}
		}
	}
}
