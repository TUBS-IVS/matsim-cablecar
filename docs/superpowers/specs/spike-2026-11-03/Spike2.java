// REFERENCE ONLY, NOT PRODUCT CODE: the throwaway spike that drew the mockups of
// docs/superpowers/specs/2026-11-03-cablecar-stop-chart-design.md (method v2 is the chosen layout).
// It reads CSVs prepared by a Python script from a finished run; port its drawing code, not its data reading.
// Run back then: java -cp <runner.jar> Spike2.java <data dir> <persons.csv> <queue_per_minute.csv> <stations.csv> M NS 2 60 4.0 100 <out dir>

// THROWAWAY spike, round 2: three readability revisions of layout A (pt arrivals, transfers, queue at one stop).
// java -cp runner.jar Spike2.java <data dir> <persons.csv> <queue_per_minute.csv> <stations.csv> <station> <route>
//      <seats> <headway s> <rope speed> <iteration> <out dir>

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Paint;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.FieldPosition;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.LegendItem;
import org.jfree.chart.LegendItemCollection;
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
import org.jfree.chart.renderer.xy.XYStepAreaRenderer;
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
import org.matsim.core.utils.charts.ChartUtil;

public class Spike2 {

	// ink and chrome (dataviz reference palette, light)
	static final Color SURFACE = new Color(0xfcfcfb), INK = new Color(0x0b0b0b), INK2 = new Color(0x52514e),
			GRID = new Color(0xe1e0d9), AXIS = new Color(0xc3c2b7), GREY_MID = new Color(0xa8a69e),
			GREY_LIGHT = new Color(0xdcdad3), BAND = new Color(0xf0efea), LABEL_BG = new Color(252, 252, 251, 225);
	// categorical slots in fixed order (validated: blue, orange, aqua)
	static final Color[] SLOTS = { new Color(0x2a78d6), new Color(0xeb6834), new Color(0x1baf7a) };
	// the LOS colors of the contrib's ChartStyle, A to F
	static final Color[] LOS = { new Color(0, 128, 0), new Color(140, 200, 60), new Color(240, 210, 0), new Color(250, 150, 30),
			new Color(220, 40, 30), new Color(130, 0, 20) };
	static final double[] WAIT_BOUNDS_MIN = { 5, 10, 15, 20, 30 };
	static final String[] GRADES = { "A", "B", "C", "D", "E", "F" };
	static final Stroke HAIR = new BasicStroke(1f);
	static final Stroke LINE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	static final Font TICK = new Font("SansSerif", Font.PLAIN, 11), LABEL = new Font("SansSerif", Font.PLAIN, 12),
			SMALL = new Font("SansSerif", Font.PLAIN, 11);
	static final Map<String, String> NAMES = Map.of("S", "South", "M", "Middle", "N", "North");

	record Person(String station, String route, double entry, double start, double waitSeconds, String feeder, String vehicle,
			double busArrival) {
	}

	static final class Arrival {
		String stop, vehicle, line;
		double time;
		int alighting, here, other;
	}

	// the stop of the charts and its data
	static String station, route;
	static int seats, iteration, peakStart, boardings, maxWaiting;
	static double headway, speed, waitMean, waitMax;
	static List<Person> persons = new ArrayList<>();
	static List<Arrival> arrivals = new ArrayList<>();
	static TreeMap<Integer, Double> queue = new TreeMap<>();
	static List<String> lines = new ArrayList<>();
	static XYPlot queuePlot;

	public static void main(String[] a) throws IOException {
		Path data = Path.of(a[0]);
		station = a[4];
		route = a[5];
		seats = Integer.parseInt(a[6]);
		headway = d(a[7]);
		speed = d(a[8]);
		iteration = Integer.parseInt(a[9]);
		Path out = Path.of(a[10]);
		Files.createDirectories(out);
		String stop = "cc_" + route + "_" + station;

		List<Person> atStation = new ArrayList<>();
		List<String[]> pr = rows(Path.of(a[1]));
		Map<String, Integer> h = header(pr.removeFirst());
		for (String[] r : pr) {
			if (!r[h.get("station")].equals(station)) {
				continue;
			}
			Person p = new Person(r[h.get("station")], r[h.get("route")], d(r[h.get("queueEntry")]), d(r[h.get("serviceStart")]),
					d(r[h.get("wait")]), r[h.get("feeder")], r[h.get("vehicle_id")],
					r[h.get("busArrival")].isEmpty() ? Double.NaN : d(r[h.get("busArrival")]));
			atStation.add(p);
			if (p.route().equals(route)) {
				persons.add(p);
			}
		}
		Set<String> feederStops = new TreeSet<>();
		List<String[]> fs = rows(data.resolve("feeder_stops.csv"));
		for (String[] r : fs.subList(1, fs.size())) {
			if (r[0].equals(stop)) {
				feederStops.add(r[1]);
			}
		}
		List<String[]> ar = rows(data.resolve("bus_arrivals.csv"));
		for (String[] r : ar.subList(1, ar.size())) {
			if (feederStops.contains(r[0])) {
				Arrival x = new Arrival();
				x.stop = r[0];
				x.vehicle = r[1];
				x.time = d(r[2]);
				x.alighting = (int) d(r[3]);
				x.line = r[4];
				arrivals.add(x);
			}
		}
		// every person who came by pt to the station belongs to the arrival of its vehicle (within 3 min)
		for (Person p : atStation) {
			if (p.feeder().equals("walk")) {
				continue;
			}
			for (Arrival x : arrivals) {
				if (x.vehicle.equals(p.vehicle()) && Math.abs(x.time - p.busArrival()) < 180) {
					if (p.route().equals(route)) {
						x.here++;
					} else {
						x.other++;
					}
					break;
				}
			}
		}
		lines = arrivals.stream().map(x -> x.line).distinct().sorted().toList();
		List<String[]> q = rows(Path.of(a[2]));
		for (String[] r : q.subList(1, q.size())) {
			if (r[0].equals(station) && r[1].equals(route)) {
				queue.put(Integer.parseInt(r[2]), d(r[7]));
			}
		}
		List<String[]> st = rows(Path.of(a[3]));
		for (String[] r : st.subList(1, st.size())) {
			if (r[0].equals(station) && r[1].equals(route)) {
				boardings = Integer.parseInt(r[3]);
				waitMean = d(r[5]);
				waitMax = d(r[8]);
				maxWaiting = Integer.parseInt(r[11]);
				peakStart = Integer.parseInt(r[12]);
			}
		}

		for (boolean peak : new boolean[] { false, true }) {
			double from = peak ? (peakStart - 20) / 60.0 : 6, to = peak ? (peakStart + 80) / 60.0 : 21;
			int bin = peak ? 1 : 5;
			String suffix = peak ? "_peak.png" : "_day.png";
			v1(from, to, bin, peak, out.resolve("V1_cleaned" + suffix));
			v2(from, to, bin, peak, out.resolve("V2_timetable" + suffix));
			v3(from, to, peak, out.resolve("V3_compact" + suffix));
		}
	}

	// --- V1: the three panels of A, cleaned up ---------------------------------------------------------------

	static void v1(double from, double to, int bin, boolean peak, Path file) {
		String per = per(bin);
		CombinedDomainXYPlot plot = combined(from, to);

		// 1: persons alighting from pt at the feeder stops, by where they go
		DefaultTableXYDataset alight = new DefaultTableXYDataset();
		XYSeries here = new XYSeries("to this cable car stop", true, false);
		XYSeries other = new XYSeries("to the other direction", true, false);
		XYSeries elsewhere = new XYSeries("not to the cable car", true, false);
		double[][] sums = new double[3][];
		sums[0] = binned(from, to, bin, arrivals, x -> x.time, x -> x.here);
		sums[1] = binned(from, to, bin, arrivals, x -> x.time, x -> x.other);
		sums[2] = binned(from, to, bin, arrivals, x -> x.time, x -> Math.max(0, x.alighting - x.here - x.other));
		addBins(from, bin, sums[0], here);
		addBins(from, bin, sums[1], other);
		addBins(from, bin, sums[2], elsewhere);
		alight.addSeries(here);
		alight.addSeries(other);
		alight.addSeries(elsewhere);
		alight.setIntervalWidth(bin / 60.0);
		XYPlot p1 = panel(alight, bars(true, SLOTS[0], GREY_MID, GREY_LIGHT), values("alighting from pt " + per));
		legend(p1, emptierRight(total(sums), from, to));

		// 2: persons entering the queue, from pt or on foot, against the persons boarded and the nominal capacity
		DefaultTableXYDataset entries = new DefaultTableXYDataset();
		double[] pt = binned(from, to, bin, persons, Person::entry, p -> p.feeder().equals("walk") ? 0 : 1);
		double[] foot = binned(from, to, bin, persons, Person::entry, p -> p.feeder().equals("walk") ? 1 : 0);
		XYSeries ptS = new XYSeries("entering the queue from pt", true, false);
		XYSeries footS = new XYSeries("entering the queue on foot", true, false);
		addBins(from, bin, pt, ptS);
		addBins(from, bin, foot, footS);
		entries.addSeries(ptS);
		entries.addSeries(footS);
		entries.setIntervalWidth(bin / 60.0);
		XYPlot p2 = panel(entries, bars(true, SLOTS[0], SLOTS[1]), values("persons " + per));
		boarded(p2, from, to, bin);
		boolean right2 = emptierRight(total(new double[][] { pt, foot }), from, to);
		capacity(p2, bin, true);
		legend(p2, right2);

		// 3: the queue
		XYPlot p3 = queuePanel(from, to, null);

		plot.add(p1, 3);
		plot.add(p2, 3);
		plot.add(p3, 3);
		peakBands(plot);
		save(chart(plot, peak, "pt arrivals, queue entries and queue"), file, 1024, 920);
	}

	// --- V2: timetable strip of every pt arrival, demand against capacity, queue, wait ------------------------

	static void v2(double from, double to, int bin, boolean peak, Path file) {
		String per = per(bin);
		CombinedDomainXYPlot plot = combined(from, to);

		// 1: one row per pt line, a tick per arrival; the height of a colored tick is the persons transferring here
		XYIntervalSeriesCollection strip = new XYIntervalSeriesCollection();
		XYIntervalSeries none = new XYIntervalSeries("no transfer to this stop");
		Map<String, XYIntervalSeries> byLine = new LinkedHashMap<>();
		for (String l : lines) {
			byLine.put(l, new XYIntervalSeries(l));
		}
		int nmax = Math.max(1, arrivals.stream().mapToInt(x -> x.here).max().orElse(1));
		double w = (to - from) * 0.0032;
		List<XYTextAnnotation> labels = new ArrayList<>();
		Map<String, List<Arrival>> forLabels = new HashMap<>();
		for (Arrival x : arrivals) {
			double t = x.time / 3600;
			if (t < from || t > to) {
				continue;
			}
			int row = lines.indexOf(x.line);
			double y0 = row - 0.36, hgt = x.here == 0 ? 0.14 : 0.14 + 0.58 * x.here / nmax;
			(x.here == 0 ? none : byLine.get(x.line)).add(t, t - w / 2, t + w / 2, y0 + hgt, y0, y0 + hgt);
			forLabels.computeIfAbsent(x.line, k -> new ArrayList<>()).add(x);
		}
		// labels: in the peak view every tick with 2 or more, in the day view the two largest of a row
		forLabels.forEach((l, list) -> {
			List<Arrival> sorted = new ArrayList<>(list);
			sorted.sort((p, q) -> Integer.compare(q.here, p.here));
			for (int i = 0; i < sorted.size(); i++) {
				Arrival x = sorted.get(i);
				if (x.here < (peak ? 2 : 3) || (!peak && i >= 2)) {
					break;
				}
				double y0 = lines.indexOf(l) - 0.36 + 0.14 + 0.58 * x.here / nmax;
				XYTextAnnotation t = new XYTextAnnotation(String.valueOf(x.here), x.time / 3600, y0 + 0.04);
				t.setFont(SMALL);
				t.setPaint(INK2);
				t.setTextAnchor(TextAnchor.BOTTOM_CENTER);
				labels.add(t);
			}
		});
		strip.addSeries(none);
		byLine.values().forEach(strip::addSeries);
		XYBarRenderer ticks = new XYBarRenderer();
		ticks.setUseYInterval(true);
		ticks.setBarPainter(new StandardXYBarPainter());
		ticks.setShadowVisible(false);
		ticks.setSeriesPaint(0, AXIS);
		for (int i = 0; i < lines.size(); i++) {
			ticks.setSeriesPaint(i + 1, SLOTS[i % SLOTS.length]);
		}
		SymbolAxis rows = new SymbolAxis("pt arrivals", lines.toArray(String[]::new));
		rows.setGridBandsVisible(false);
		rows.setRange(-0.55, lines.size() - 0.45 + 0.55);
		axisStyle(rows);
		XYPlot p1 = panel(strip, ticks, rows);
		p1.setRangeGridlinesVisible(false);
		labels.forEach(p1::addAnnotation);
		XYTextAnnotation note = new XYTextAnnotation("one tick per arrival; height = persons transferring to this stop",
				from + (to - from) * 0.006, lines.size() + 0.05);
		note.setFont(SMALL);
		note.setPaint(INK2);
		note.setTextAnchor(TextAnchor.TOP_LEFT);
		p1.addAnnotation(note);
		legend(p1, true);

		// 2: persons entering the queue by the pt line they came with (or on foot), boarded, capacity
		DefaultTableXYDataset entries = new DefaultTableXYDataset();
		List<double[]> parts = new ArrayList<>();
		Color[] colors = new Color[lines.size() + 1];
		for (int i = 0; i <= lines.size(); i++) {
			String origin = i < lines.size() ? lines.get(i) : "walk";
			double[] v = binned(from, to, bin, persons, Person::entry, p -> p.feeder().equals(origin) ? 1 : 0);
			XYSeries s = new XYSeries(i < lines.size() ? "from " + origin : "on foot", true, false);
			addBins(from, bin, v, s);
			entries.addSeries(s);
			parts.add(v);
			colors[i] = SLOTS[i % SLOTS.length];
		}
		entries.setIntervalWidth(bin / 60.0);
		XYPlot p2 = panel(entries, bars(true, colors), values("entering the queue " + per));
		boarded(p2, from, to, bin);
		boolean right2 = emptierRight(total(parts.toArray(double[][]::new)), from, to);
		capacity(p2, bin, true);
		legend(p2, right2);

		// 3: the queue
		XYPlot p3 = queuePanel(from, to, null);

		// 4: the wait of the persons entering in a bin, with the LOS bounds of the contrib
		XYSeries longest = new XYSeries("longest wait", true, true);
		XYSeries mean = new XYSeries("mean wait", true, true);
		// at least 5 min per point: per minute the line breaks wherever nobody entered
		int wbin = Math.max(bin, 5);
		int first = (int) Math.floor(from * 60 / wbin), last = (int) Math.ceil(to * 60 / wbin);
		double[] maxW = new double[last - first + 1], sumW = new double[last - first + 1];
		int[] n = new int[last - first + 1];
		for (Person p : persons) {
			int b = (int) Math.floor(p.entry() / 60 / wbin) - first;
			if (b >= 0 && b < n.length) {
				maxW[b] = Math.max(maxW[b], p.waitSeconds() / 60);
				sumW[b] += p.waitSeconds() / 60;
				n[b]++;
			}
		}
		for (int b = 0; b < n.length; b++) {
			double x = (first + b + 0.5) * wbin / 60.0;
			longest.add(x, n[b] == 0 ? null : (Number) maxW[b]);
			mean.add(x, n[b] == 0 ? null : (Number) (sumW[b] / n[b]));
		}
		XYSeriesCollection waits = new XYSeriesCollection(longest);
		waits.addSeries(mean);
		XYLineAndShapeRenderer wr = new XYLineAndShapeRenderer(true, false);
		wr.setSeriesPaint(0, INK);
		wr.setSeriesPaint(1, GREY_MID);
		wr.setSeriesStroke(0, LINE);
		wr.setSeriesStroke(1, LINE);
		NumberAxis waitAxis = values("wait [min]");
		waitAxis.setStandardTickUnits(NumberAxis.createIntegerTickUnits(Locale.ENGLISH));
		XYPlot p4 = panel(waits, wr, waitAxis);
		double[] lw = new double[n.length];
		double top = 0;
		for (int b = 0; b < n.length; b++) {
			lw[b] = maxW[b];
			top = Math.max(top, maxW[b]);
		}
		// only the LOS bounds the waits reach: a line for every class up to the one of the longest wait
		for (int i = 0; i < WAIT_BOUNDS_MIN.length && WAIT_BOUNDS_MIN[i] <= top; i++) {
			dashed(p4, WAIT_BOUNDS_MIN[i], "LOS " + GRADES[i + 1] + " from " + (int) WAIT_BOUNDS_MIN[i] + " min", true);
		}
		boolean right4 = emptierRight(lw, from, to);
		legend(p4, right4);
		pointAtMax(p4, from, wbin, lw, "longest %.1f min", true);

		plot.add(p1, 2);
		plot.add(p2, 3);
		plot.add(p3, 3);
		plot.add(p4, 2);
		peakBands(plot);
		save(chart(plot, peak, "pt arrivals, demand, queue and wait"), file, 1024, 1120);
	}

	// --- V3: compact: persons transferring per pt arrival, and the queue colored by the LOS of the wait ----------

	static void v3(double from, double to, boolean peak, Path file) {
		CombinedDomainXYPlot plot = combined(from, to);

		XYSeriesCollection bars = new XYSeriesCollection();
		Map<String, XYSeries> byLine = new LinkedHashMap<>();
		for (String l : lines) {
			byLine.put(l, new XYSeries("transferring from " + l, true, true));
		}
		XYSeries none = new XYSeries("pt arrival without transfer", true, true);
		for (Arrival x : arrivals) {
			double t = x.time / 3600;
			if (t < from || t > to) {
				continue;
			}
			if (x.here > 0) {
				byLine.get(x.line).add(t, x.here);
			} else {
				none.add(t, 0);
			}
		}
		byLine.values().forEach(bars::addSeries);
		bars.setIntervalWidth((to - from) * 0.0036);
		XYBarRenderer br = new XYBarRenderer(0);
		br.setBarPainter(new StandardXYBarPainter());
		br.setShadowVisible(false);
		for (int i = 0; i < lines.size(); i++) {
			br.setSeriesPaint(i, SLOTS[i % SLOTS.length]);
		}
		NumberAxis y1 = values("persons transferring per pt arrival");
		y1.setRangeType(RangeType.FULL);
		y1.setAutoRangeIncludesZero(false);
		y1.setLowerMargin(0.06);
		XYPlot p1 = panel(bars, br, y1);
		XYLineAndShapeRenderer dots = new XYLineAndShapeRenderer(false, true);
		dots.setSeriesShape(0, new Ellipse2D.Double(-2.5, -2.5, 5, 5));
		dots.setSeriesPaint(0, GREY_MID);
		p1.setDataset(1, new XYSeriesCollection(none));
		p1.setRenderer(1, dots);
		p1.setDatasetRenderingOrder(DatasetRenderingOrder.FORWARD);
		double[] hereBins = binned(from, to, 5, arrivals, x -> x.time, x -> x.here);
		legend(p1, emptierRight(hereBins, from, to));

		// the queue, its line colored by the LOS of the wait of the persons who entered in that minute
		int[] grade = new int[24 * 60 + 1];
		for (Person p : persons) {
			int m = (int) (p.entry() / 60);
			grade[m] = Math.max(grade[m], losGrade(p.waitSeconds()));
		}
		XYPlot p2 = queuePanel(from, to, grade);

		plot.add(p1, 3);
		plot.add(p2, 4);
		peakBands(plot);
		save(chart(plot, peak, "transfers per pt arrival and queue"), file, 1024, 800);
	}

	// --- shared panels ----------------------------------------------------------------------------------

	/** The persons waiting per minute as a 2px step line over a light wash; with {@code grades}, the line wears the LOS. */
	static XYPlot queuePanel(double from, double to, int[] grades) {
		XYSeries waiting = new XYSeries("persons waiting");
		queue.forEach((m, n) -> waiting.add(m / 60.0, n));
		XYSeriesCollection ds = new XYSeriesCollection(waiting);
		Color[] colors = new Color[waiting.getItemCount()];
		TreeSet<Integer> used = new TreeSet<>();
		if (grades != null) {
			int g = 0;
			for (int i = 0; i < waiting.getItemCount(); i++) {
				int m = (int) Math.round(waiting.getX(i).doubleValue() * 60);
				double n = waiting.getY(i).doubleValue();
				if (n == 0) {
					g = 0;
				} else if (grades[m] > g || queueEntered(m)) {
					g = grades[m];
				}
				colors[i] = LOS[g];
				if (waiting.getX(i).doubleValue() >= from && waiting.getX(i).doubleValue() <= to) {
					used.add(g);
				}
			}
		}
		XYStepRenderer line = grades == null ? new XYStepRenderer() : new XYStepRenderer() {
			@Override
			public Paint getItemPaint(int row, int column) {
				return colors[column];
			}
		};
		line.setSeriesPaint(0, INK);
		line.setSeriesStroke(0, grades == null ? LINE : new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		XYPlot p = panel(ds, line, values("persons waiting"));
		// no area wash: it would sit on the gray of the peak hour band and read as a second band
		queuePlot = p;
		double[] byMinute = new double[(int) Math.ceil((to - from) * 60) + 1];
		queue.forEach((m, n) -> {
			int i = (int) Math.round(m - from * 60);
			if (i >= 0 && i < byMinute.length) {
				byMinute[i] = n;
			}
		});
		pointAtMax(p, from, 1, byMinute, "%.0f waiting", false);
		if (grades != null) {
			LegendItemCollection items = new LegendItemCollection();
			for (int g : used) {
				String range = g == 0 ? "wait under 5 min"
						: g < WAIT_BOUNDS_MIN.length ? "wait " + (int) WAIT_BOUNDS_MIN[g - 1] + " to " + (int) WAIT_BOUNDS_MIN[g] + " min"
								: "wait from 30 min";
				items.add(new LegendItem("LOS " + GRADES[g] + ": " + range, null, null, null,
						new Rectangle2D.Double(-7, -2, 14, 4), LOS[g]));
			}
			p.setFixedLegendItems(items);
			legend(p, emptierRight(byMinute, from, to));
		}
		return p;
	}

	static boolean queueEntered(int minute) {
		for (Person p : persons) {
			if ((int) (p.entry() / 60) == minute) {
				return true;
			}
		}
		return false;
	}

	static int losGrade(double waitSeconds) {
		int g = 0;
		for (double b : WAIT_BOUNDS_MIN) {
			if (waitSeconds / 60 >= b) {
				g++;
			}
		}
		return g;
	}

	/** The persons boarded per bin as a 2px ink line through the bin centers. */
	static void boarded(XYPlot p, double from, double to, int bin) {
		double[] v = binned(from, to, bin, persons, Person::start, x -> 1);
		XYSeries s = new XYSeries("boarded", true, false);
		addBins(from, bin, v, s);
		XYLineAndShapeRenderer r = new XYLineAndShapeRenderer(true, false);
		r.setSeriesPaint(0, INK);
		r.setSeriesStroke(0, LINE);
		// the renderer first: the plot sizes its axis with the renderer of the dataset as soon as the dataset is set
		p.setRenderer(1, r);
		p.setDataset(1, new XYSeriesCollection(s));
		p.setDatasetRenderingOrder(DatasetRenderingOrder.FORWARD);
	}

	/** The nominal capacity per bin, seats times departures, as a dashed threshold with its label on one side. */
	static void capacity(XYPlot p, int bin, boolean labelRight) {
		double places = seats * bin * 60 / headway;
		dashed(p, places, String.format(Locale.ENGLISH, "capacity %.0f places %s", places, per(bin)), labelRight);
	}

	// --- helpers -------------------------------------------------------------------------------------

	interface Time<T> {
		double seconds(T t);
	}

	interface Weight<T> {
		double of(T t);
	}

	static <T> double[] binned(double from, double to, int bin, List<T> items, Time<T> time, Weight<T> weight) {
		int first = (int) Math.floor(from * 60 / bin), last = (int) Math.ceil(to * 60 / bin);
		double[] v = new double[last - first + 1];
		for (T t : items) {
			int b = (int) Math.floor(time.seconds(t) / 60 / bin) - first;
			if (b >= 0 && b < v.length) {
				v[b] += weight.of(t);
			}
		}
		return v;
	}

	static void addBins(double from, int bin, double[] v, XYSeries s) {
		int first = (int) Math.floor(from * 60 / bin);
		for (int b = 0; b < v.length; b++) {
			s.add((first + b + 0.5) * bin / 60.0, v[b]);
		}
	}

	static double[] total(double[][] parts) {
		double[] t = new double[parts[0].length];
		for (double[] p : parts) {
			for (int i = 0; i < t.length; i++) {
				t[i] += p[i];
			}
		}
		return t;
	}

	/** True if the right fifth of the panel holds less than the left fifth, so the legend goes there. */
	static boolean emptierRight(double[] v, double from, double to) {
		int k = Math.max(1, v.length / 5);
		double left = 0, right = 0;
		for (int i = 0; i < k; i++) {
			left = Math.max(left, v[i]);
			right = Math.max(right, v[v.length - 1 - i]);
		}
		return right <= left;
	}

	static String per(int bin) {
		return bin == 1 ? "per min" : "per " + bin + " min";
	}

	static CombinedDomainXYPlot combined(double from, double to) {
		NumberAxis t = new NumberAxis("time of day");
		t.setRange(from, to);
		double span = to - from;
		t.setTickUnit(new NumberTickUnit(span > 6 ? 1 : span > 3 ? 0.5 : 0.25, new Clock()));
		axisStyle(t);
		CombinedDomainXYPlot plot = new CombinedDomainXYPlot(t);
		plot.setGap(12);
		return plot;
	}

	static XYPlot panel(XYDataset ds, XYItemRenderer r, ValueAxis y) {
		XYPlot p = new XYPlot(ds, null, y, r);
		p.setBackgroundPaint(SURFACE);
		p.setOutlineVisible(false);
		p.setDomainGridlinePaint(GRID);
		p.setRangeGridlinePaint(GRID);
		p.setDomainGridlineStroke(HAIR);
		p.setRangeGridlineStroke(HAIR);
		p.setAxisOffset(RectangleInsets.ZERO_INSETS);
		return p;
	}

	static NumberAxis values(String label) {
		NumberAxis a = new NumberAxis(label);
		a.setStandardTickUnits(NumberAxis.createIntegerTickUnits(Locale.ENGLISH));
		a.setRangeType(RangeType.POSITIVE);
		a.setAutoRangeMinimumSize(1.0);
		a.setUpperMargin(0.32);
		axisStyle(a);
		return a;
	}

	static void axisStyle(ValueAxis a) {
		a.setLabelFont(LABEL);
		a.setLabelPaint(INK2);
		a.setTickLabelFont(TICK);
		a.setTickLabelPaint(INK2);
		a.setAxisLinePaint(AXIS);
		a.setTickMarkPaint(AXIS);
	}

	static XYBarRenderer bars(boolean stacked, Color... colors) {
		XYBarRenderer r = stacked ? new StackedXYBarRenderer(0) : new XYBarRenderer(0);
		r.setBarPainter(new StandardXYBarPainter());
		r.setShadowVisible(false);
		// the 1px surface outline on every side is the 2px gap between touching bars and stacked segments
		r.setDrawBarOutline(true);
		r.setDefaultOutlinePaint(SURFACE);
		r.setDefaultOutlineStroke(HAIR);
		for (int i = 0; i < colors.length; i++) {
			r.setSeriesPaint(i, colors[i]);
		}
		return r;
	}

	static void legend(XYPlot p, boolean right) {
		LegendTitle l = new LegendTitle(p);
		l.setItemFont(SMALL);
		l.setItemPaint(INK2);
		l.setBackgroundPaint(new Color(252, 252, 251, 235));
		l.setFrame(BlockBorder.NONE);
		l.setPadding(new RectangleInsets(2, 6, 2, 6));
		XYTitleAnnotation an = new XYTitleAnnotation(right ? 0.995 : 0.005, 0.995, l,
				right ? RectangleAnchor.TOP_RIGHT : RectangleAnchor.TOP_LEFT);
		an.setMaxWidth(0.62);
		p.addAnnotation(an);
	}

	/** A dashed threshold line (the contrib's marker look) with its label above the line, at the left or the right. */
	static void dashed(XYPlot p, double y, String label, boolean labelRight) {
		ValueMarker m = new ValueMarker(y);
		m.setPaint(INK2);
		m.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] { 6f, 4f }, 0f));
		m.setLabel(label);
		m.setLabelFont(SMALL);
		m.setLabelPaint(INK2);
		m.setLabelAnchor(labelRight ? RectangleAnchor.TOP_RIGHT : RectangleAnchor.TOP_LEFT);
		m.setLabelTextAnchor(labelRight ? TextAnchor.BOTTOM_RIGHT : TextAnchor.BOTTOM_LEFT);
		m.setLabelOffset(new RectangleInsets(2, 6, 2, 6));
		m.setLabelBackgroundColor(LABEL_BG);
		p.addRangeMarker(m);
	}

	/** One direct label at the maximum of {@code v}, pointing at it from above. */
	static void pointAtMax(XYPlot p, double from, int bin, double[] v, String format, boolean centered) {
		int imax = 0;
		for (int i = 1; i < v.length; i++) {
			if (v[i] > v[imax]) {
				imax = i;
			}
		}
		if (v[imax] <= 0) {
			return;
		}
		double x = bin == 1 && !centered ? from + imax / 60.0 : (Math.floor(from * 60 / bin) + imax + 0.5) * bin / 60.0;
		boolean leftHalf = imax < v.length / 2;
		String text = String.format(Locale.ENGLISH, format, v[imax]) + " at " + new Clock().format(x);
		XYPointerAnnotation an = new XYPointerAnnotation(text, x, v[imax], leftHalf ? -Math.PI / 4 : -3 * Math.PI / 4);
		an.setFont(SMALL);
		an.setPaint(INK);
		an.setArrowPaint(INK2);
		an.setArrowWidth(3);
		an.setArrowLength(6);
		an.setTipRadius(3);
		an.setBaseRadius(26);
		an.setLabelOffset(3);
		an.setTextAnchor(leftHalf ? TextAnchor.BOTTOM_LEFT : TextAnchor.BOTTOM_RIGHT);
		p.addAnnotation(an);
	}

	/** The peak hour of the stop (the contrib's peakHourStart) as a light band behind every panel, named in the queue panel. */
	static void peakBands(CombinedDomainXYPlot plot) {
		for (Object o : plot.getSubplots()) {
			IntervalMarker m = new IntervalMarker(peakStart / 60.0, (peakStart + 60) / 60.0);
			m.setPaint(BAND);
			m.setOutlinePaint(null);
			if (o == queuePlot) {
				m.setLabel("peak hour " + new Clock().format(peakStart / 60.0) + " to " + new Clock().format((peakStart + 60) / 60.0));
				m.setLabelFont(SMALL);
				m.setLabelPaint(INK2);
				m.setLabelBackgroundColor(new Color(0, 0, 0, 0));
				m.setLabelAnchor(RectangleAnchor.TOP_LEFT);
				m.setLabelTextAnchor(TextAnchor.TOP_LEFT);
				m.setLabelOffset(new RectangleInsets(3, 4, 3, 4));
			}
			((XYPlot) o).addDomainMarker(m, Layer.BACKGROUND);
		}
	}

	static JFreeChart chart(CombinedDomainXYPlot plot, boolean peak, String what) {
		String dest = NAMES.get(route.substring(route.length() - 1));
		String title = "Cable car L1: " + NAMES.get(station) + " towards " + dest + " (" + station + ", " + route + ")" + ", " + what
				+ (peak ? ", peak hour" : "") + ", it." + iteration;
		JFreeChart c = new JFreeChart(title, new Font("SansSerif", Font.BOLD, 16), plot, false);
		c.getTitle().setPaint(INK);
		TextTitle sub = new TextTitle(String.format(Locale.ENGLISH,
				"%,d boardings  ·  mean wait %.1f min  ·  longest %.1f min  ·  up to %d waiting  ·  cabins of %d places every %.0f s at %.1f m/s",
				boardings, waitMean / 60, waitMax / 60, maxWaiting, seats, headway, speed), new Font("SansSerif", Font.PLAIN, 12));
		sub.setPaint(INK2);
		sub.setPadding(new RectangleInsets(2, 0, 6, 0));
		c.addSubtitle(sub);
		return c;
	}

	static void save(JFreeChart drawn, Path file, int width, int height) {
		drawn.setBackgroundPaint(SURFACE);
		ChartUtil util = new ChartUtil(drawn.getTitle().getText(), "time of day", "") {
			{
				this.chart = drawn;
			}

			@Override
			public JFreeChart getChart() {
				return chart;
			}
		};
		util.addMatsimLogo();
		util.saveAsPng(file.toString(), width, height);
		System.out.println("wrote " + file);
	}

	/** Hours of the day as HH:MM. */
	static final class Clock extends NumberFormat {
		@Override
		public StringBuffer format(double hours, StringBuffer sb, FieldPosition fp) {
			int m = (int) Math.round(hours * 60);
			return sb.append(String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60));
		}

		@Override
		public StringBuffer format(long hours, StringBuffer sb, FieldPosition fp) {
			return format((double) hours, sb, fp);
		}

		@Override
		public Number parse(String source, ParsePosition pos) {
			return null;
		}
	}

	static List<String[]> rows(Path p) throws IOException {
		List<String[]> r = new ArrayList<>();
		for (String line : Files.readAllLines(p)) {
			r.add(line.split(";", -1));
		}
		return r;
	}

	static Map<String, Integer> header(String[] h) {
		Map<String, Integer> m = new HashMap<>();
		for (int i = 0; i < h.length; i++) {
			m.put(h[i], i);
		}
		return m;
	}

	static double d(String s) {
		return Double.parseDouble(s);
	}
}
