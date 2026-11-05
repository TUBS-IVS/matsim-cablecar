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

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.LegendItem;
import org.jfree.chart.LegendItemCollection;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.annotations.XYTitleAnnotation;
import org.jfree.chart.plot.CombinedDomainXYPlot;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.FeederStops;
import org.matsim.contrib.cablecar.analysis.FeederStops.BoardingStop;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.QueueEntry;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StopDay;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.StripTick;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/** The stop chart (design sections 6.1 and 8): its style, its texts and the two PNGs per boarding stop, headless. */
class StopChartTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private CablecarSpecification spec;
	private FeederStops stops;
	/** cc_AC_A: rows [feeder, direct]. */
	private StopDay a;
	private List<StopDay> days;
	private List<StationEvaluation> evaluations;
	private String dir;

	@BeforeEach
	void grid() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		stops = FeederStops.find(scenario.getTransitSchedule(), index, 200);
		dir = utils.getOutputDirectory();

		List<QueueEntry> entriesA = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			double entry = 27300 + 5 * i;
			entriesA.add(new QueueEntry(entry, "feeder", entry + 40 + 30 * i, true, 40 + 30 * i));
		}
		entriesA.add(new QueueEntry(27400, "walk", 27500, true, 100));
		entriesA.add(new QueueEntry(27450, "walk", 27600, true, 150));
		entriesA.add(new QueueEntry(27500, "walk", Double.NaN, false, 900)); // WAITING_AT_END: a censored minimum
		a = new StopDay(boardingStop("cc_AC_A"), List.of("feeder", "direct"),
				List.of(new StripTick(27000, 1, 0), new StripTick(27210, 0, 7)), List.of("feeder", "direct", "walk"), entriesA);
		StopDay b = new StopDay(boardingStop("cc_AC_B"), List.of(), List.of(), List.of(), List.of());
		StopDay c = new StopDay(boardingStop("cc_CA_C"), List.of(), List.of(), List.of("walk"),
				List.of(new QueueEntry(27100, "walk", 27160, true, 60), new QueueEntry(27200, "walk", 27500, true, 300)));
		days = List.of(a, b, c);
		evaluations = CablecarEvaluator.evaluate(List.of(
				measures("A", "AC", new double[] { 40, 70, 100, 130, 160, 190, 220, 100, 150 }, List.of(900.0), 6,
						IntStream.rangeClosed(450, 470).toArray()),
				measures("B", "AC", new double[] {}, List.of(), 0),
				measures("C", "CA", new double[] { 60, 300 }, List.of(), 1, IntStream.rangeClosed(450, 470).toArray())),
				spec, AnalysisSettings.DEFAULTS);
	}

	@Test
	void paletteAndChrome() {
		assertThat(Arrays.stream(ChartStyle.PALETTE).map(StopChartTest::hex)).containsExactly("#2a78d6", "#eb6834", "#1baf7a",
				"#eda100", "#e87ba4", "#008300", "#6250d6", "#e34948");
		assertThat(Stream.of(ChartStyle.SURFACE, ChartStyle.INK, ChartStyle.INK_SECONDARY, ChartStyle.GRIDLINE, ChartStyle.AXIS,
				ChartStyle.LIGHT_GRAY, ChartStyle.MID_GRAY, ChartStyle.BAND).map(StopChartTest::hex))
				.containsExactly("#fcfcfb", "#0b0b0b", "#52514e", "#e1e0d9", "#c3c2b7", "#c3c2b7", "#a8a69e", "#f0efea");
	}

	@Test
	void clock() { // Review Focus 5
		assertThat(ChartStyle.clock().format(7 + 37 / 60.0)).isEqualTo("07:37");
		assertThat(ChartStyle.clock().format(482.5 / 60)).isEqualTo("08:02");
		assertThat(ChartStyle.clock().format(8.0)).isEqualTo("08:00");
		assertThat(ChartStyle.clock().format(25.5)).isEqualTo("25:30");
	}

	@Test
	void spansTitleAndSubtitle() {
		// specRoute("AC") is the grid spec's Route AC; boardingStops().getFirst() is cc_AC_A, whose template is route AC
		assertThat(StopChart.daySpanHours(specRoute("AC"), stops.boardingStops().getFirst().route()))
				.containsExactly(6.0, 11.0); // 06:00 to 10:00 plus the ride to C
		assertThat(StopChart.peakSpanHours(457, 60)).containsExactly(437 / 60.0, 537 / 60.0);
		assertThat(StopChart.peakSpanHours(457, 45)).containsExactly(442 / 60.0, 517 / 60.0);
		assertThat(StopChart.title(100, "L1", "Middle", "South", "M", "NS", false))
				.isEqualTo("Cable car L1: Middle towards South (M, NS), pt arrivals, demand, queue and wait, it.100");
		assertThat(StopChart.title(100, "L1", "Middle", "South", "M", "NS", true))
				.isEqualTo("Cable car L1: Middle towards South (M, NS), pt arrivals, demand, queue and wait, peak hour, it.100");
		assertThat(StopChart.subtitle(690, 143.30747788757333, 945, 32, 2, 60)).isEqualTo(
				"690 boardings  ·  mean wait 2.4 min  ·  longest 15.8 min  ·  up to 32 waiting  ·  cabins of 2 places every 60 s");
		assertThat(StopChart.subtitle(0, Double.NaN, Double.NaN, 0, 10, 12)).isEqualTo(
				"0 boardings  ·  mean wait n/a  ·  longest n/a  ·  up to 0 waiting  ·  cabins of 10 places every 12 s");
		assertThat(StopChart.dayFile("L1", "NS", "M")).isEqualTo("cablecar_stop_L1_NS_M.png");
		assertThat(StopChart.peakFile("L1", "NS", "M")).isEqualTo("cablecar_stop_peak_L1_NS_M.png");
	}

	@Test
	void directLabelsMarkersCapacityAndLegendSide() {
		List<StripTick> ticks = List.of(new StripTick(25000, 0, 8), new StripTick(25300, 0, 5), new StripTick(25600, 0, 3),
				new StripTick(25900, 0, 2), new StripTick(26200, 1, 4), new StripTick(26500, 1, 4), new StripTick(26800, 1, 1),
				new StripTick(27100, 2, 2));
		assertThat(StopChart.labelled(ticks, false, 6, 21)).extracting(StripTick::arrival)
				.containsExactlyInAnyOrder(25000.0, 25300.0, 26200.0, 26500.0); // day: the two largest of a row, at least 3
		assertThat(StopChart.labelled(ticks, true, 25200 / 3600.0, 27200 / 3600.0)).extracting(StripTick::arrival)
				.containsExactlyInAnyOrder(25300.0, 25600.0, 25900.0, 26200.0, 26500.0, 27100.0); // peak: every tick in view with at least 2
		List<Double> bounds = List.of(5.0, 10.0, 15.0, 20.0, 30.0);
		assertThat(StopChart.losMarkers(bounds, 15.75)).isEqualTo(3);
		assertThat(StopChart.losMarkers(bounds, 4.9)).isZero();
		assertThat(StopChart.losMarkers(bounds, 30.0)).isEqualTo(5);
		assertThat(StopChart.capacityPerBin(2, 60, 5)).isEqualTo(10.0);
		assertThat(StopChart.capacityPerBin(2, 60, 1)).isEqualTo(2.0);
		assertThat(StopChart.capacityLabel(10, 5)).isEqualTo("capacity 10 places per 5 min");
		assertThat(StopChart.capacityLabel(2, 1)).isEqualTo("capacity 2 places per min");
		assertThat(StopChart.capacityLabel(40 / 3.0, 5)).isEqualTo("capacity 13.3 places per 5 min");
		assertThat(StopChart.legendRight(new double[] { 9, 0, 0, 0, 0, 0, 0, 0, 0, 1 })).isTrue();
		assertThat(StopChart.legendRight(new double[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 7 })).isFalse();
		// a StopDay with rows [feeder, direct] (§11: walk only gives "on foot")
		assertThat(Stream.of("feeder", "other lines", "walk", "bike").map(o -> StopChart.legendLabel(o, a)))
				.containsExactly("from feeder", "from other lines", "on foot", "bike");
	}

	@Test
	void dayAndPeakViewsAreDrawnHeadless() throws IOException {
		StopChart.write(3, spec, stops, days, evaluations, AnalysisSettings.DEFAULTS, name -> dir + "3." + name);
		for (String file : List.of("cablecar_stop_L1_AC_A", "cablecar_stop_peak_L1_AC_A", "cablecar_stop_L1_AC_B",
				"cablecar_stop_L1_CA_C", "cablecar_stop_peak_L1_CA_C")) {
			BufferedImage png = ImageIO.read(new File(dir + "3." + file + ".png"));
			assertThat(png.getWidth()).isEqualTo(1024);
			assertThat(png.getHeight()).isEqualTo(1120);
		}
		assertThat(new File(dir + "3.cablecar_stop_peak_L1_AC_B.png")).doesNotExist(); // no queue entries, on purpose
	}

	@Test
	void aStopWithoutItsEvaluationIsSkippedWithAWarning() {
		StopChart.write(4, spec, stops, days, List.of(), AnalysisSettings.DEFAULTS, name -> dir + "4." + name); // no exception
		assertThat(new File(dir + "4.cablecar_stop_L1_AC_A.png")).doesNotExist();
	}

	@Test
	void aFailureAtOneStopDoesNotStopTheOthers() {
		StopChart.write(5, spec, stops, days, evaluations, AnalysisSettings.DEFAULTS, name -> {
			if (name.contains("_AC_A")) {
				throw new IllegalStateException("no file for A");
			}
			return dir + "5." + name;
		});
		assertThat(new File(dir + "5.cablecar_stop_L1_AC_B.png")).exists();
		assertThat(new File(dir + "5.cablecar_stop_L1_CA_C.png")).exists();
	}

	@Test
	void aWaitPointWithoutNeighboursGetsAShape() {
		XYSeries s = new XYSeries("longest wait", true, true);
		s.add(1.0, null);
		s.add(2.0, 3.0); // alone
		s.add(3.0, null);
		s.add(4.0, 4.0);
		s.add(5.0, 5.0);
		s.add(6.0, 2.0); // the last item, but its neighbour before has a value
		assertThat(IntStream.range(0, s.getItemCount()).mapToObj(i -> StopChart.standalone(s, i)))
				.containsExactly(false, true, false, false, false, false);
		XYSeries single = new XYSeries("mean wait", true, true);
		single.add(1.0, 2.0);
		assertThat(StopChart.standalone(single, 0)).isTrue();
	}

	@Test
	void theWaitLegendShowsPlainLinesEvenIfTheFirstPointIsAlone() {
		XYSeries alone = new XYSeries("longest wait", true, true);
		alone.add(1.0, 3.0); // the first item, without a neighbour
		alone.add(2.0, null);
		XYSeries joined = new XYSeries("mean wait", true, true);
		joined.add(1.0, 2.0);
		joined.add(2.0, 2.5);
		XYSeriesCollection waits = new XYSeriesCollection(alone);
		waits.addSeries(joined);
		XYLineAndShapeRenderer renderer = StopChart.waitRenderer(waits);
		new XYPlot(waits, new NumberAxis(), new NumberAxis(), renderer);
		assertThat(renderer.getItemShapeVisible(0, 0)).isTrue(); // the chart still draws its dot
		for (int series = 0; series < 2; series++) {
			LegendItem item = renderer.getLegendItem(0, series);
			assertThat(item.isShapeVisible()).isFalse();
			assertThat(item.isLineVisible()).isTrue();
		}
	}

	@Test
	void demandSeriesFoldTheModesAfterTheLastSlot() { // Decision 6
		List<String> lines = List.of("L1", "L2", "L3", "L4", "L5", "L6");
		List<String> origins = new ArrayList<>(lines);
		origins.addAll(List.of("walk", "bike", "car", "unknown"));
		StopDay day = new StopDay(boardingStop("cc_AC_A"), lines, List.of(), origins, List.of());
		List<StopChart.DemandSeries> series = StopChart.demandSeries(day);
		assertThat(series).extracting(StopChart.DemandSeries::label).containsExactly("from L1", "from L2", "from L3",
				"from L4", "from L5", "from L6", "on foot", "bike", "other access");
		assertThat(series).extracting(d -> hex(d.color())).containsExactly("#2a78d6", "#eb6834", "#1baf7a", "#eda100",
				"#e87ba4", "#008300", "#6250d6", "#e34948", "#c3c2b7");
		assertThat(series.getLast().origins()).containsExactly("car", "unknown");
		// "other lines" is mid gray and takes no slot, so walk stays in the slot after the lines
		StopDay folded = new StopDay(boardingStop("cc_AC_A"), List.of("L1", "other lines"), List.of(),
				List.of("L1", "other lines", "walk"), List.of());
		assertThat(StopChart.demandSeries(folded)).extracting(d -> hex(d.color())).containsExactly("#2a78d6", "#a8a69e",
				"#eb6834");
	}

	@Test
	void theLongestWaitHasTheCensoredEntriesAndTheMeanOnlyTheBoarded() { // Decision 4
		List<QueueEntry> entries = List.of(new QueueEntry(27000, "walk", 27060, true, 60),
				new QueueEntry(27100, "walk", 27280, true, 180),
				new QueueEntry(27200, "walk", Double.NaN, false, 900), // censored: longest, not mean
				new QueueEntry(28000, "walk", Double.NaN, false, 120)); // a bin of censored entries only
		List<StopChart.WaitPoint> points = StopChart.waitPoints(entries, 7, 8);
		StopChart.WaitPoint first = points.stream().filter(p -> p.centerHours() == 452.5 / 60).findFirst().orElseThrow();
		assertThat(first.longestMinutes()).isEqualTo(15.0);
		assertThat(first.meanMinutes()).isEqualTo(2.0);
		StopChart.WaitPoint censored = points.stream().filter(p -> p.centerHours() == 467.5 / 60).findFirst().orElseThrow();
		assertThat(censored.longestMinutes()).isEqualTo(2.0);
		assertThat(censored.meanMinutes()).isNaN();
		assertThat(points.stream().filter(p -> p.centerHours() == 457.5 / 60).findFirst().orElseThrow().longestMinutes())
				.isNaN(); // nobody entered: a gap
	}

	@Test
	void waitPointsStayInsideThePeakView() {
		double[] span = StopChart.peakSpanHours(457, 60); // 07:17 to 08:57
		List<StopChart.WaitPoint> points = StopChart.waitPoints(List.of(), span[0], span[1]);
		assertThat(points).allSatisfy(p -> assertThat(p.centerHours()).isBetween(span[0], span[1]));
		assertThat(points.getFirst().centerHours()).isEqualTo(437.5 / 60); // 07:15 to 07:20
		assertThat(points.getLast().centerHours()).isEqualTo(532.5 / 60); // 08:50 to 08:55; 08:55 to 09:00 centres outside
	}

	@Test
	void legendsOnlyNameSeriesWithDataInTheView() {
		StationEvaluation evaluationA = evaluations.getFirst();
		JFreeChart chart = StopChart.chart(3, spec, 200, a, evaluationA, AnalysisSettings.DEFAULTS, false);
		List<XYPlot> panels = ((CombinedDomainXYPlot) chart.getPlot()).getSubplots();
		assertThat(legend(panels.get(0))).containsExactly("no transfer to this stop", "feeder"); // direct: one gray tick
		assertThat(legend(panels.get(1))).containsExactly("from feeder", "on foot", "boarded"); // nobody came by direct
		assertThat(legend(panels.get(3))).containsExactly("longest wait", "mean wait");
		StationEvaluation evaluationB = evaluations.get(1);
		JFreeChart b = StopChart.chart(3, spec, 200, days.get(1), evaluationB, AnalysisSettings.DEFAULTS, false);
		List<XYPlot> panelsB = ((CombinedDomainXYPlot) b.getPlot()).getSubplots();
		for (int panel : new int[] { 0, 1, 3 }) { // the queue panel never has a legend
			assertThat(legend(panelsB.get(panel))).isEmpty();
		}
		assertThat(panelsB).allSatisfy(p -> assertThat(p.getAnnotations()).noneMatch(XYTitleAnnotation.class::isInstance));
	}

	private static List<String> legend(XYPlot plot) {
		List<String> labels = new ArrayList<>();
		LegendItemCollection items = plot.getLegendItems();
		for (int i = 0; i < items.getItemCount(); i++) {
			labels.add(items.get(i).getLabel());
		}
		return labels;
	}

	private static String hex(Color c) {
		return String.format(Locale.ROOT, "#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
	}

	private Route specRoute(String id) {
		return spec.lines().stream().flatMap(l -> l.routes().stream()).filter(r -> r.id().equals(id)).findFirst().orElseThrow();
	}

	private BoardingStop boardingStop(String facility) {
		return stops.boardingStops().stream().filter(s -> s.stop().facilityId().toString().equals(facility)).findFirst()
				.orElseThrow();
	}

	/** As {@code CablecarChartsTest.measures}, with the censored minimum waits: two queue entries per minute, {@code maxWaiting} waiting in each. */
	private static StationMeasures measures(String station, String route, double[] waits, List<Double> censoredMinimumWaits,
			int maxWaiting, int... minutes) {
		List<Double> w = Arrays.stream(waits).boxed().toList();
		List<MinuteStats> stats = Arrays.stream(minutes)
				.mapToObj(m -> new MinuteStats(m, 2, 1, 1.0, maxWaiting, 1, 0.0, 60.0, 90.0, 0, new int[] { 2, 0, 0, 0, 0, 0 }))
				.toList();
		return new StationMeasures(station, route, Id.create("cc_" + route + "_" + station, TransitStopFacility.class),
				w.size(), 0, w, w, w, maxWaiting, 0, 0, 0, 0, 3.0, censoredMinimumWaits, stats);
	}
}
