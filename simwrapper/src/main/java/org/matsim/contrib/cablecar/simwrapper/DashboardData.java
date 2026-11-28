/* *********************************************************************** *
 * project: org.matsim.*                                                   *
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.core.utils.io.IOUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Writes the small extra files the dashboard views need next to the cable car analysis files: shapes that the files of
 * the contrib do not have (a Sankey link list, a point per station and minute, one row per iteration summed over the
 * lines, wide tables for heatmaps and stacked bars). They are made from the analysis files only, and a file whose source
 * is missing is not written; the dashboard then shows a text block in its place (see {@link CablecarDashboard}).
 *
 * <p>
 * The files are written with {@code ;} between the cells, except {@link #WAITING_POINTS}, which the X/Y/time view reads
 * with commas. The network and the schedule of the run are also copied as gzip files if the run has only zstd ones
 * (see {@code gzipCopies}).
 *
 * <p>
 * Three files of the last iteration that the views show as they are ({@link #VEHICLES}, {@link #TRANSFERS},
 * {@link #COSTS}) are copied under their names without the iteration number. The dashboard is configured when the run
 * starts, when its last iteration is not known (a termination criterion may end the run early); the copy is made at the
 * end, from the last iteration that has files.
 */
public final class DashboardData {

	private static final Logger LOG = LogManager.getLogger(DashboardData.class);

	public static final String KPI_TILES = "cablecar_kpi_tiles.csv";
	public static final String HISTORY = "cablecar_history.csv";
	public static final String MODE_BEFORE = "cablecar_mode_before.csv";
	public static final String MAP_GEOJSON = "cablecar_map.geojson";
	public static final String MAP_STATIONS = "cablecar_map_stations.csv";
	public static final String MAP_SECTIONS = "cablecar_map_sections.csv";
	/** The station points alone, for the flow map: it makes a location of every feature, and the sections have no id. */
	public static final String FLOW_STATIONS = "cablecar_flow_stations.geojson";
	/** The sections of the geometry, drawn under the cabins of the Live view. */
	public static final String LIVE_ROUTE = "cablecar_live_route.geojson";
	/** A disc per station, {@link #STATION_RADIUS_METERS} in radius, drawn over the cabins of the Live view. */
	public static final String LIVE_STATIONS = "cablecar_live_stations.geojson";
	/** A name plate right of each station, with the name as its label, drawn over the cabins of the Live view. */
	public static final String LIVE_LABELS = "cablecar_live_labels.geojson";
	public static final String SANKEY = "cablecar_sankey.csv";
	public static final String OD_STATIONS = "cablecar_od_stations.csv";
	public static final String WAITING_POINTS = "cablecar_waiting_points.xyt.csv";
	public static final String QUEUE_TOTAL = "cablecar_queue_total.csv";
	public static final String WAITS_TOTAL = "cablecar_waits_total.csv";
	public static final String STATION_SUMMARY = "cablecar_station_summary.csv";
	public static final String SECTION_HEATMAP = "cablecar_section_heatmap.csv";
	public static final String LINE_KPIS = "cablecar_line_kpis.csv";
	public static final String ENERGY_HOURLY = "cablecar_energy_hourly.csv";
	public static final String SETUP = "cablecar_setup.csv";
	public static final String NETWORK_GZ = "output_network.xml.gz";
	public static final String SCHEDULE_GZ = "output_transitSchedule.xml.gz";
	/** The cabin animation of the last iteration (a copy of {@code N.cablecar_vehicles.json.gz}). */
	public static final String VEHICLES = "cablecar_vehicles.json.gz";
	/** The transfer table of the last iteration (a copy of {@code N.cablecar_transfers.csv}). */
	public static final String TRANSFERS = "cablecar_transfers.csv";
	/** The cost table of the last iteration (a copy of {@code N.cablecar_costs.csv}). */
	public static final String COSTS = "cablecar_costs.csv";

	/** The per-iteration files that {@link #write} copies from the last iteration. */
	private static final List<String> ITERATION_FILES = List.of(VEHICLES, TRANSFERS, COSTS);

	/**
	 * The radius of a station disc in the Live view. The viewer's background layers draw a point a few meters wide, so a
	 * station is a disc.
	 */
	static final double STATION_RADIUS_METERS = 45;
	/**
	 * The name plate: its gap from the station, its height, and its width as a margin plus a width per letter, in meters,
	 * sized for the viewer's 12-pixel bold label at the zoom the view opens with. The viewer puts a label in the middle of
	 * its shape and has no text offset or background, so the plate is a shape of its own right of the station.
	 */
	private static final double PLATE_GAP_METERS = 75;
	private static final double PLATE_HEIGHT_METERS = 70;
	private static final double PLATE_MARGIN_METERS = 40;
	private static final double PLATE_LETTER_METERS = 28;
	/** Meters per degree of latitude, for the small shapes of the Live view. */
	private static final double METERS_PER_DEGREE = 111_320;

	/** The grades of the levels of service, A to F. */
	static final String[] LOS = { "A", "B", "C", "D", "E", "F" };

	private final RunFiles files;
	private final Path out;
	/** The settings of the run's analysis: the waits at which the grades B to F begin, and the bin. */
	private final AnalysisSettings settings;

	private DashboardData(RunFiles files, Path out) {
		this.files = files;
		this.out = out;
		this.settings = files.analysisSettings();
	}

	/** The names of all the files {@link #write} can write, which the dashboard command declares as its outputs. */
	public static final String[] ALL = { KPI_TILES, HISTORY, MODE_BEFORE, MAP_GEOJSON, MAP_STATIONS, MAP_SECTIONS,
		FLOW_STATIONS, LIVE_ROUTE, LIVE_STATIONS, LIVE_LABELS, SANKEY, OD_STATIONS, WAITING_POINTS, QUEUE_TOTAL, WAITS_TOTAL, STATION_SUMMARY, SECTION_HEATMAP,
		LINE_KPIS, ENERGY_HOURLY, SETUP, NETWORK_GZ, SCHEDULE_GZ, VEHICLES, TRANSFERS, COSTS };

	/** The columns of {@link #MODE_BEFORE} after the iteration: the modes the dashboard shows, every other mode is {@code other}. */
	public static final List<String> MODES = List.of("cablecar", "pt", "car", "walk", "bike", "ride", "other");

	/**
	 * The columns of {@link #SECTION_HEATMAP} after the section: the 24 clock hours. A MATSim day may run past 24:00; the
	 * columns are named before the data exist, so a load from 24:00 on is shown in the clock hour of the next day, 25:00 in
	 * the column {@code 01:00} (see {@link #clockHour}).
	 */
	public static final List<String> HOURS = java.util.stream.IntStream.range(0, 24)
		.mapToObj(h -> String.format(Locale.ROOT, "%02d:00", h)).toList();

	/**
	 * Writes every extra file whose sources exist into {@code out}. {@code files} says where the run and its analysis
	 * files are. The dashboard names the files before the run exists (see {@link CablecarDashboard}), so every file that
	 * cannot be made stays missing.
	 */
	public static void write(RunFiles files, Path out) {
		DashboardData data = new DashboardData(files, out);
		try {
			Files.createDirectories(out);
			data.statsFiles();
			data.modeBefore();
			data.map();
			data.riders();
			data.waitingPoints();
			data.queueTotal();
			data.waitsTotal();
			data.stationSummary();
			data.sectionHeatmap();
			data.energyHourly();
			data.iterationFiles();
			data.setup();
			data.gzipCopies();
		} catch (IOException e) {
			throw new UncheckedIOException("cannot write the dashboard files to " + out, e);
		}
		// every file whose source is missing stays missing, and the view that names it is empty (or, for a finished run,
		// a text block): say how many and which
		List<String> missing = Arrays.stream(ALL).filter(name -> !Files.isRegularFile(out.resolve(name))).toList();
		if (missing.isEmpty()) {
			LOG.info("All {} dashboard files are in {}", ALL.length, out);
		} else {
			LOG.warn("{} of the {} dashboard files are in {}; their sources are missing for: {}", ALL.length - missing.size(),
				ALL.length, out, missing);
		}
	}

	// ---- the over-iteration KPI files: tiles, history, line table

	private void statsFiles() throws IOException {
		Optional<Path> source = files.overFile("cablecar_stats.csv");
		if (source.isEmpty()) {
			return;
		}
		List<Map<String, String>> rows = read(source.get());
		if (rows.isEmpty()) {
			return;
		}
		TreeMap<Integer, List<Map<String, String>>> byIteration = new TreeMap<>();
		for (Map<String, String> row : rows) {
			byIteration.computeIfAbsent(Integer.parseInt(row.get("iteration")), k -> new ArrayList<>()).add(row);
		}

		List<List<String>> history = new ArrayList<>();
		for (Map.Entry<Integer, List<Map<String, String>>> e : byIteration.entrySet()) {
			Aggregate a = new Aggregate(e.getValue());
			List<String> cells = new ArrayList<>(List.of(Integer.toString(e.getKey()), num(a.rides), num(a.passengerKm),
				pct(a.weighted("transferShare")), num(a.weighted("waitMean")), num(a.max("waitP95"))));
			for (String grade : LOS) {
				cells.add(pct(a.weighted("los" + grade)));
			}
			cells.add(num(a.sum("costPerDay")));
			cells.add(num(a.sum("kWh")));
			history.add(cells);
		}
		write(HISTORY, List.of("iteration", "rides", "passengerKm", "transferShare", "waitMean", "waitP95", "losA", "losB",
			"losC", "losD", "losE", "losF", "costPerDay", "kWh"), history);

		List<Map<String, String>> shown = files.shownIteration().map(byIteration::get).orElse(List.of());
		if (shown.isEmpty()) {
			return;
		}
		Aggregate a = new Aggregate(shown);
		List<List<String>> tiles = new ArrayList<>();
		tiles.add(List.of("Rides a day", num(a.rides)));
		tiles.add(List.of("Transfer share (%)", pct1(a.weighted("transferShare"))));
		tiles.add(List.of("Mean wait (s)", one(a.weighted("waitMean"))));
		tiles.add(List.of("Highest line P95 wait (s)", one(a.max("waitP95"))));
		tiles.add(List.of("LOS A share (%)", pct1(a.weighted("losA"))));
		tiles.add(List.of("Peak section load (%)", pct1(a.max("peakSectionLoad"))));
		// cost per ride and kWh per passenger-km come from the cost file of the iteration, so that they cannot drift from
		// it; without that file the stats file, which has the daily cost and kWh, stands in
		double[] perRide = costTiles();
		double cost = a.sum("costPerDay");
		double kWh = a.sum("kWh");
		double km = a.sum("passengerKm");
		double costPerRide = perRide != null ? perRide[0] : a.rides > 0 ? cost / a.rides : Double.NaN;
		double kWhPerKm = perRide != null ? perRide[1] : km > 0 ? kWh / km : Double.NaN;
		tiles.add(List.of("Cost per ride (" + currency() + ")", Double.isNaN(costPerRide) ? "n/a" : two(costPerRide)));
		tiles.add(List.of("kWh per passenger-km",
			Double.isNaN(kWhPerKm) ? "n/a" : String.format(Locale.ROOT, "%.3f", kWhPerKm)));
		write(KPI_TILES, List.of("title", "value"), tiles);

		List<List<String>> lines = new ArrayList<>();
		for (Map<String, String> row : shown) {
			lines.add(List.of(row.get("line"), row.get("rides"), pct1(d(row.get("loadFactor"))), row.get("cabinRuns"),
				one(d(row.get("cabinKm"))), two(d(row.get("cabinHours"))), pct1(d(row.get("peakSectionLoad"))),
				row.get("peakHour"), row.get("maxQueue")));
		}
		write(LINE_KPIS, List.of("line", "rides", "loadFactor (%)", "cabinRuns", "cabinKm", "cabinHours",
			"peakSectionLoad (%)", "peakHour", "maxQueue"), lines);
	}

	/**
	 * Cost per passenger and kWh per passenger-km of the cable car lines from {@code cablecar_costs.csv}: the file's own
	 * values for one line, the totals over the lines divided by the passengers or passenger-km for several. Null if the
	 * file or its cable car rows are missing.
	 */
	private double[] costTiles() {
		Optional<Path> costs = files.iterationFile("cablecar_costs.csv");
		if (costs.isEmpty()) {
			return null;
		}
		List<Map<String, String>> rows = read(costs.get()).stream().filter(r -> "cablecar".equals(r.get("mode"))).toList();
		if (rows.isEmpty()) {
			return null;
		}
		if (rows.size() == 1) {
			return new double[] { d(rows.getFirst().get("costPerPassenger")), d(rows.getFirst().get("kWhPerPassengerKm")) };
		}
		double total = 0;
		double passengers = 0;
		double kWh = 0;
		double km = 0;
		for (Map<String, String> r : rows) {
			total += nz(d(r.get("total")));
			passengers += nz(d(r.get("passengers")));
			kWh += nz(d(r.get("kWh")));
			km += nz(d(r.get("passengerKm")));
		}
		return new double[] { passengers > 0 ? total / passengers : Double.NaN, km > 0 ? kWh / km : Double.NaN };
	}

	/** The KPIs of the lines of one iteration, summed or averaged over the lines. */
	private static final class Aggregate {
		private final List<Map<String, String>> rows;
		final double rides;
		final double passengerKm;

		Aggregate(List<Map<String, String>> rows) {
			this.rows = rows;
			this.rides = nz(sum("rides"));
			this.passengerKm = sum("passengerKm");
		}

		/** The sum over the lines, NaN if no line has a value. */
		double sum(String column) {
			double s = 0;
			boolean any = false;
			for (Map<String, String> row : rows) {
				double v = d(row.get(column));
				if (!Double.isNaN(v)) {
					s += v;
					any = true;
				}
			}
			return any ? s : Double.NaN;
		}

		double max(String column) {
			double m = Double.NaN;
			for (Map<String, String> row : rows) {
				double v = d(row.get(column));
				if (!Double.isNaN(v) && (Double.isNaN(m) || v > m)) {
					m = v;
				}
			}
			return m;
		}

		/** The mean over the lines, weighted by their rides. */
		double weighted(String column) {
			double s = 0;
			double w = 0;
			for (Map<String, String> row : rows) {
				double v = d(row.get(column));
				double rides = d(row.get("rides"));
				if (!Double.isNaN(v) && rides > 0) {
					s += v * rides;
					w += rides;
				}
			}
			return w > 0 ? s / w : Double.NaN;
		}
	}

	private String currency() {
		Optional<Path> costs = files.runFile("output_cablecarCosts.xml");
		if (costs.isPresent()) {
			String currency = parseXml(costs.get()).getDocumentElement().getAttribute("currency");
			if (!currency.isEmpty()) {
				return currency;
			}
		}
		return "USD";
	}

	/** Mode before the cable car trip, per iteration, summed over the lines; modes other than {@link #MODES} count as {@code other}. */
	private void modeBefore() throws IOException {
		Optional<Path> source = files.overFile("cablecar_mode_shift.csv");
		if (source.isEmpty()) {
			return;
		}
		Map<Integer, Map<String, Double>> trips = new TreeMap<>();
		for (Map<String, String> row : read(source.get())) {
			String mode = MODES.contains(row.get("modeBefore")) ? row.get("modeBefore") : "other";
			trips.computeIfAbsent(Integer.parseInt(row.get("iteration")), k -> new LinkedHashMap<>()).merge(mode,
				nz(d(row.get("cablecarTrips"))), Double::sum);
		}
		List<String> header = new ArrayList<>(List.of("iteration"));
		header.addAll(MODES);
		List<List<String>> rows = new ArrayList<>();
		trips.forEach((iteration, byMode) -> {
			List<String> cells = new ArrayList<>(List.of(Integer.toString(iteration)));
			MODES.forEach(m -> cells.add(num(byMode.getOrDefault(m, 0.0))));
			rows.add(cells);
		});
		write(MODE_BEFORE, header, rows);
	}

	// ---- the map

	private static Optional<Path> geometry(RunFiles files) {
		return files.runFile("cablecar_geometry.geojson").or(() -> files.overFile("cablecar_geometry.geojson"));
	}

	/** Whether a feature of the geometry file is a station: a point with an id (the towers are points without one). */
	private static boolean isStationPoint(JsonNode feature) {
		return "Point".equals(feature.path("geometry").path("type").asText()) && feature.path("properties").has("id");
	}

	/**
	 * The mean position of the stations in the geometry file of the run, {@code [lon, lat]} in WGS 84, or empty if the run
	 * has no geometry file or no station in it. The dashboard of a finished run centers the flow map on it.
	 */
	static Optional<double[]> stationCenter(RunFiles files) {
		Optional<Path> geometry = geometry(files);
		if (geometry.isEmpty()) {
			LOG.warn("no cablecar_geometry.geojson in the run: the flow map has no center and the plugin goes to the first station");
			return Optional.empty();
		}
		double lon = 0;
		double lat = 0;
		int stations = 0;
		try {
			for (JsonNode feature : new ObjectMapper().readTree(geometry.get().toFile()).get("features")) {
				if (isStationPoint(feature)) {
					JsonNode c = feature.get("geometry").get("coordinates");
					lon += c.get(0).asDouble();
					lat += c.get(1).asDouble();
					stations++;
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot read " + geometry.get(), e);
		}
		if (stations == 0) {
			LOG.warn("{} has no station feature: the flow map has no center and the plugin goes to the first station", geometry.get());
			return Optional.empty();
		}
		return Optional.of(new double[] { lon / stations, lat / stations });
	}

	/** The rows of the station file of the last iteration, one per station and direction, or empty if the run has none. */
	static OptionalInt stopRows(RunFiles files) {
		return files.iterationFile("cablecar_stations.csv").map(file -> OptionalInt.of(read(file).size()))
			.orElseGet(OptionalInt::empty);
	}

	/**
	 * The geometry with a unique {@code key} per feature, and the stations' boardings and the sections' peak load by that
	 * key. The station points alone go to a second file, which the flow map reads: it makes a location of every feature,
	 * and the sections have no id.
	 */
	private void map() throws IOException {
		Optional<Path> geometry = geometry(files);
		Optional<Path> stations = files.iterationFile("cablecar_stations.csv");
		Optional<Path> loads = files.iterationFile("cablecar_section_loads.csv");
		if (geometry.isEmpty()) {
			return;
		}
		ObjectMapper mapper = new ObjectMapper();
		JsonNode root = mapper.readTree(geometry.get().toFile());
		for (JsonNode feature : root.get("features")) {
			JsonNode props = feature.get("properties");
			String key = props.has("section") ? "section:" + props.get("section").asText()
				: "station:" + props.get("id").asText();
			((ObjectNode) props).put("key", key);
		}
		mapper.writeValue(out.resolve(MAP_GEOJSON).toFile(), root);

		ObjectNode points = mapper.createObjectNode();
		points.put("type", "FeatureCollection");
		ArrayNode stationPoints = points.putArray("features");
		for (JsonNode feature : root.get("features")) {
			if (isStationPoint(feature)) {
				stationPoints.add(feature);
			}
		}
		mapper.writeValue(out.resolve(FLOW_STATIONS).toFile(), points);
		liveShapes(mapper, root);

		if (stations.isPresent()) {
			Map<String, double[]> totals = new LinkedHashMap<>();
			for (Map<String, String> row : read(stations.get())) {
				double[] t = totals.computeIfAbsent(row.get("station"), k -> new double[2]);
				t[0] += nz(d(row.get("boardings")));
				t[1] += nz(d(row.get("alightings")));
			}
			List<List<String>> rows = new ArrayList<>();
			totals.forEach((station, t) -> rows.add(List.of("station:" + station, station, num(t[0]), num(t[1]))));
			write(MAP_STATIONS, List.of("key", "station", "boardings", "alightings"), rows);
		}
		if (loads.isPresent()) {
			Map<String, Double> peak = new LinkedHashMap<>();
			for (Map<String, String> row : read(loads.get())) {
				peak.merge(row.get("section"), 100 * nz(d(row.get("loadRatio"))), Math::max);
			}
			List<List<String>> rows = new ArrayList<>();
			peak.forEach((section, load) -> rows.add(List.of("section:" + section, section, one(load))));
			write(MAP_SECTIONS, List.of("key", "section", "peakLoad"), rows);
		}
	}

	/** The route, the station discs and the name plates of the Live view, from the geometry. */
	private void liveShapes(ObjectMapper mapper, JsonNode geometry) throws IOException {
		ObjectNode route = featureCollection(mapper);
		ObjectNode discs = featureCollection(mapper);
		ObjectNode plates = featureCollection(mapper);
		for (JsonNode feature : geometry.get("features")) {
			if (isStationPoint(feature)) {
				double lon = feature.get("geometry").get("coordinates").get(0).asDouble();
				double lat = feature.get("geometry").get("coordinates").get(1).asDouble();
				JsonNode props = feature.get("properties");
				String name = props.has("name") ? props.get("name").asText() : props.get("id").asText();
				addPolygon(mapper, discs, disc(lon, lat), name);
				addPolygon(mapper, plates, plate(lon, lat, name), name);
			} else if ("LineString".equals(feature.path("geometry").path("type").asText())) {
				((ArrayNode) route.get("features")).add(feature);
			}
		}
		mapper.writeValue(out.resolve(LIVE_ROUTE).toFile(), route);
		mapper.writeValue(out.resolve(LIVE_STATIONS).toFile(), discs);
		mapper.writeValue(out.resolve(LIVE_LABELS).toFile(), plates);
	}

	private static ObjectNode featureCollection(ObjectMapper mapper) {
		ObjectNode collection = mapper.createObjectNode();
		collection.put("type", "FeatureCollection");
		collection.putArray("features");
		return collection;
	}

	private static void addPolygon(ObjectMapper mapper, ObjectNode collection, List<double[]> ring, String name) {
		ObjectNode feature = ((ArrayNode) collection.get("features")).addObject();
		feature.put("type", "Feature");
		ObjectNode geometry = feature.putObject("geometry");
		geometry.put("type", "Polygon");
		ArrayNode coordinates = geometry.putArray("coordinates").addArray();
		for (double[] p : ring) {
			coordinates.addArray().add(p[0]).add(p[1]);
		}
		feature.putObject("properties").put("name", name);
	}

	/** A closed ring of 32 sides around the station, {@link #STATION_RADIUS_METERS} in radius. */
	private static List<double[]> disc(double lon, double lat) {
		double perDegreeLon = METERS_PER_DEGREE * Math.cos(Math.toRadians(lat));
		List<double[]> ring = new ArrayList<>();
		for (int i = 0; i <= 32; i++) {
			double a = 2 * Math.PI * (i % 32) / 32;
			ring.add(new double[] { lon + STATION_RADIUS_METERS * Math.cos(a) / perDegreeLon,
				lat + STATION_RADIUS_METERS * Math.sin(a) / METERS_PER_DEGREE });
		}
		return ring;
	}

	/** A closed rectangle right of the station, centered on its latitude, wide enough for {@code name}. */
	private static List<double[]> plate(double lon, double lat, String name) {
		double perDegreeLon = METERS_PER_DEGREE * Math.cos(Math.toRadians(lat));
		double left = lon + PLATE_GAP_METERS / perDegreeLon;
		double right = left + (PLATE_MARGIN_METERS + PLATE_LETTER_METERS * name.length()) / perDegreeLon;
		double bottom = lat - PLATE_HEIGHT_METERS / 2 / METERS_PER_DEGREE;
		double top = lat + PLATE_HEIGHT_METERS / 2 / METERS_PER_DEGREE;
		return List.of(new double[] { left, bottom }, new double[] { right, bottom }, new double[] { right, top },
			new double[] { left, top }, new double[] { left, bottom });
	}

	// ---- the riders

	/**
	 * The Sankey: access category, boarding station, alighting station, egress category. The stages are told apart by
	 * their labels ({@code Access: walk}, {@code Board S}, {@code Alight N}, {@code Egress: walk}), so that a station
	 * is a different node on each side. The station-to-station flows are also written as an origin-destination file.
	 */
	private void riders() throws IOException {
		Optional<Path> transfers = files.iterationFile("cablecar_transfers.csv");
		Optional<Path> od = files.iterationFile("cablecar_od.csv");
		if (od.isEmpty()) {
			return;
		}
		Map<List<String>, Double> pairs = new TreeMap<>((x, y) -> String.join("\u0000", x).compareTo(String.join("\u0000", y)));
		for (Map<String, String> row : read(od.get())) {
			pairs.merge(List.of(row.get("fromStation"), row.get("toStation")), nz(d(row.get("rides"))), Double::sum);
		}
		List<List<String>> odRows = new ArrayList<>();
		List<List<String>> sankey = new ArrayList<>();
		Map<List<String>, Double> access = new TreeMap<>((x, y) -> String.join("\u0000", x).compareTo(String.join("\u0000", y)));
		Map<List<String>, Double> egress = new TreeMap<>((x, y) -> String.join("\u0000", x).compareTo(String.join("\u0000", y)));
		if (transfers.isPresent()) {
			for (Map<String, String> row : read(transfers.get())) {
				double rides = nz(d(row.get("rides")));
				if ("access".equals(row.get("side"))) {
					access.merge(List.of("Access: " + row.get("category"), "Board " + row.get("station")), rides, Double::sum);
				} else {
					egress.merge(List.of("Alight " + row.get("station"), "Egress: " + row.get("category")), rides, Double::sum);
				}
			}
		}
		access.forEach((k, v) -> sankey.add(List.of(k.get(0), k.get(1), num(v))));
		pairs.forEach((k, v) -> {
			odRows.add(List.of(k.get(0), k.get(1), num(v)));
			sankey.add(List.of("Board " + k.get(0), "Alight " + k.get(1), num(v)));
		});
		egress.forEach((k, v) -> sankey.add(List.of(k.get(0), k.get(1), num(v))));
		write(OD_STATIONS, List.of("from", "to", "rides"), odRows);
		write(SANKEY, List.of("from", "to", "rides"), sankey);
	}

	/**
	 * One point per station and minute with people waiting, as an X/Y/time file (WGS 84, like the geometry), and one point
	 * with the value 0 in the first minute in which that station's queue is empty again. The viewer draws every point of
	 * a window of one hour, the newest on top, so without the zero an emptied queue would keep showing its last dot until
	 * the window has moved on. The times are in seconds of the day, ascending, as the format asks.
	 */
	private void waitingPoints() throws IOException {
		Optional<Path> queue = files.iterationFile("cablecar_queue_per_minute.csv");
		Optional<Path> geometry = geometry(files);
		if (queue.isEmpty() || geometry.isEmpty()) {
			return;
		}
		Map<String, double[]> position = new LinkedHashMap<>();
		for (JsonNode feature : new ObjectMapper().readTree(geometry.get().toFile()).get("features")) {
			if (isStationPoint(feature)) {
				JsonNode c = feature.get("geometry").get("coordinates");
				position.put(feature.get("properties").get("id").asText(),
					new double[] { c.get(0).asDouble(), c.get(1).asDouble() });
			}
		}
		// by minute, then station; a station with nobody waiting stays in the map, as a zero
		Map<Integer, Map<String, Double>> waiting = new TreeMap<>();
		for (Map<String, String> row : read(queue.get())) {
			String station = row.get("station");
			if (position.containsKey(station)) {
				double w = nz(d(row.get("waitingInside"))) + nz(d(row.get("waitingOutside")));
				waiting.computeIfAbsent(Integer.parseInt(row.get("minute")), k -> new TreeMap<>()).merge(station, w, Double::sum);
			}
		}
		Set<String> shown = new TreeSet<>(); // the stations whose newest point has people waiting
		try (Writer writer = IOUtils.getBufferedWriter(out.resolve(WAITING_POINTS).toString())) {
			writer.write("# EPSG:4326\ntime,x,y,value\n");
			for (Map.Entry<Integer, Map<String, Double>> minute : waiting.entrySet()) {
				// a station that is shown but has no row in this minute is empty as well
				Set<String> stations = new TreeSet<>(minute.getValue().keySet());
				stations.addAll(shown);
				for (String station : stations) {
					double value = round(minute.getValue().getOrDefault(station, 0.0), 2);
					if (value > 0) {
						shown.add(station);
					} else if (!shown.remove(station)) {
						continue; // nobody waited a minute ago either: no point
					}
					double[] p = position.get(station);
					writer.write(String.format(Locale.ROOT, "%d,%.6f,%.6f,%s\n", minute.getKey() * 60L, p[0], p[1], num(value)));
				}
			}
		}
	}

	// ---- the stations

	/** People waiting inside and outside, summed over the stations, per minute. */
	private void queueTotal() throws IOException {
		Optional<Path> queue = files.iterationFile("cablecar_queue_per_minute.csv");
		if (queue.isEmpty()) {
			return;
		}
		Map<Integer, double[]> byMinute = new TreeMap<>();
		for (Map<String, String> row : read(queue.get())) {
			double[] v = byMinute.computeIfAbsent(Integer.parseInt(row.get("minute")), k -> new double[2]);
			v[0] += nz(d(row.get("waitingInside")));
			v[1] += nz(d(row.get("waitingOutside")));
		}
		List<List<String>> rows = new ArrayList<>();
		byMinute.forEach((minute, v) -> rows.add(List.of(String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60),
			num(round(v[0], 2)), num(round(v[1], 2)))));
		write(QUEUE_TOTAL, List.of("time", "waiting inside", "waiting outside"), rows);
	}

	/**
	 * Mean wait (weighted by the people who boarded) and the highest 95th percentile of the stations, per bin of
	 * {@code cablecar_waits.csv} ({@code cablecar.evaluation.binMinutes}, 15 min by default), in minutes, with the waits at
	 * which the grades B to F begin ({@code cablecar.evaluation.waitBoundsMinutes}). The hour of day is a number that runs on past 24 where the run does: 25.25 is 01:15 of the next day.
	 */
	private void waitsTotal() throws IOException {
		Optional<Path> waits = files.iterationFile("cablecar_waits.csv");
		if (waits.isEmpty()) {
			return;
		}
		Map<String, double[]> byTime = new TreeMap<>();
		for (Map<String, String> row : read(waits.get())) {
			double boarded = nz(d(row.get("boarded")));
			double mean = d(row.get("waitMean"));
			if (boarded <= 0 || Double.isNaN(mean)) {
				continue;
			}
			String t = row.get("time");
			double hourOfDay = Integer.parseInt(t.substring(0, 2)) + Integer.parseInt(t.substring(3, 5)) / 60.0;
			double[] v = byTime.computeIfAbsent(String.format(Locale.ROOT, "%06.2f", hourOfDay), k -> new double[3]);
			v[0] += mean * boarded;
			v[1] += boarded;
			v[2] = Math.max(v[2], nz(d(row.get("waitP95"))));
		}
		List<List<String>> rows = new ArrayList<>();
		List<String> header = new ArrayList<>(List.of("hour of day", "mean wait (min)", "highest 95th percentile (min)"));
		List<Double> bounds = settings.waitBoundsMinutes();
		for (int g = 0; g < bounds.size(); g++) {
			header.add(losLimitColumn(settings, g));
		}
		byTime.forEach((time, v) -> {
			List<String> cells = new ArrayList<>(List.of(Double.toString(Double.parseDouble(time)), two(v[0] / v[1] / 60), two(v[2] / 60)));
			for (double minutes : bounds) {
				cells.add(minutes(minutes));
			}
			rows.add(cells);
		});
		write(WAITS_TOTAL, header, rows);
	}

	/** The column of {@link #WAITS_TOTAL} that holds the start of grade {@code LOS[g + 1]}, with the wait bounds of {@code settings}. */
	static String losLimitColumn(AnalysisSettings settings, int g) {
		return "LOS " + LOS[g + 1] + " from " + minutes(settings.waitBoundsMinutes().get(g)) + " min";
	}

	/** A number of minutes as the dashboard writes it: a whole number without decimals. */
	static String minutes(double minutes) {
		return minutes == Math.rint(minutes) ? Long.toString((long) minutes) : Double.toString(minutes);
	}

	/** One row per station and route: boardings, LOS shares, area grade, and the arrival rate against the service rate. */
	private void stationSummary() throws IOException {
		Optional<Path> stations = files.iterationFile("cablecar_stations.csv");
		if (stations.isEmpty()) {
			return;
		}
		Map<String, Double> lambda = new TreeMap<>();
		Optional<Path> queue = files.iterationFile("cablecar_queue_per_minute.csv");
		if (queue.isPresent()) {
			for (Map<String, String> row : read(queue.get())) {
				lambda.merge(row.get("station") + ";" + row.get("route"), nz(d(row.get("queueEntries"))), Math::max);
			}
		}
		List<String> header = new ArrayList<>(List.of("station", "boardings", "alightings", "waitMean (s)", "waitP95 (s)"));
		for (String g : LOS) {
			header.add("los" + g);
		}
		for (String g : LOS) {
			header.add("peakLos" + g);
		}
		header.addAll(List.of("arrivals per minute, busiest minute (λ)", "boardings per minute at busiest minute (achieved mu)",
			"nominal mu per minute", "areaLos", "requiredArea (m2)", "areaPerPersonAtPeak (m2)"));
		List<List<String>> rows = new ArrayList<>();
		for (Map<String, String> row : read(stations.get())) {
			List<String> cells = new ArrayList<>(List.of(row.get("station") + " (" + row.get("route") + ")",
				row.get("boardings"), row.get("alightings"), one(d(row.get("waitMean"))), one(d(row.get("waitP95")))));
			for (String g : LOS) {
				cells.add(pct1(d(row.get("los" + g))));
			}
			for (String g : LOS) {
				cells.add(pct1(d(row.get("peakLos" + g))));
			}
			cells.add(num(lambda.getOrDefault(row.get("station") + ";" + row.get("route"), 0.0)));
			cells.add(num(nz(d(row.get("achievedPeakMu")))));
			cells.add(num(nz(d(row.get("nominalMu")))));
			cells.add(row.getOrDefault("areaLos", ""));
			cells.add(one(d(row.get("requiredArea"))));
			cells.add(two(d(row.get("areaPerPersonAtPeak"))));
			rows.add(cells);
		}
		write(STATION_SUMMARY, header, rows);
	}

	// ---- operation and costs

	/**
	 * The load of every section and direction per hour as a share of the capacity: one row per section, one column per
	 * clock hour. A load from 24:00 on is shown in the clock hour of the next day (25:00 in the column 01:00), where the
	 * larger of the two loads stays; no hour is dropped.
	 */
	private void sectionHeatmap() throws IOException {
		Optional<Path> loads = files.iterationFile("cablecar_section_loads.csv");
		if (loads.isEmpty()) {
			return;
		}
		Map<String, Map<String, Double>> bySection = new TreeMap<>();
		int total = 0;
		int folded = 0;
		for (Map<String, String> row : read(loads.get())) {
			String time = row.get("time");
			String hour = clockHour(time);
			total++;
			if (hourOfDay(time) >= 24) {
				folded++;
			}
			String section = row.get("line") + " " + row.get("route") + " " + row.get("fromStation") + ">" + row.get("toStation");
			bySection.computeIfAbsent(section, k -> new LinkedHashMap<>()).merge(hour, 100 * nz(d(row.get("loadRatio"))), Math::max);
		}
		if (folded > 0) {
			LOG.info("{} of the {} section-hour loads are at or after 24:00; the heatmap shows them in the clock hour of the next day",
				folded, total);
		}
		List<String> header = new ArrayList<>(List.of("section"));
		header.addAll(HOURS);
		List<List<String>> rows = new ArrayList<>();
		bySection.forEach((section, byHour) -> {
			List<String> cells = new ArrayList<>(List.of(section));
			HOURS.forEach(h -> cells.add(one(byHour.getOrDefault(h, 0.0))));
			rows.add(cells);
		});
		write(SECTION_HEATMAP, header, rows);
	}

	/** The hour of the simulation day of a time {@code HH:MM:SS}. A MATSim day may run past 24:00, so 24 and more are possible. */
	static int hourOfDay(String time) {
		return Integer.parseInt(time.substring(0, time.indexOf(':')));
	}

	/** The column of {@link #HOURS} of a time {@code HH:MM:SS}: from 24:00 on the clock hour of the next day, so 25:00 is {@code 01:00}. */
	static String clockHour(String time) {
		return HOURS.get(hourOfDay(time) % 24);
	}

	/**
	 * Power per clock hour, summed over the cable car lines: the power drawn (gross, {@code P_el + regenerated}, because
	 * {@code P_el} of the energy file is net of the recuperation), the power recuperated, the net power {@code P_el}
	 * (negative in an hour of net feed-in) and the energy.
	 */
	private void energyHourly() throws IOException {
		Optional<Path> energy = files.iterationFile("cablecar_energy.csv");
		if (energy.isEmpty()) {
			return;
		}
		Map<Integer, double[]> byHour = new TreeMap<>();
		for (Map<String, String> row : read(energy.get())) {
			double[] v = byHour.computeIfAbsent(Integer.parseInt(row.get("hour")), k -> new double[4]);
			v[0] += nz(d(row.get("P_el"))) + nz(d(row.get("regenerated")));
			v[1] += nz(d(row.get("regenerated")));
			v[2] += nz(d(row.get("kWh")));
			v[3] += nz(d(row.get("P_el")));
		}
		List<List<String>> rows = new ArrayList<>();
		byHour.forEach((hour, v) -> rows.add(List.of(String.format(Locale.ROOT, "%02d:00", hour), one(v[0]), one(v[1]), one(v[3]), one(v[2]))));
		write(ENERGY_HOURLY, List.of("hour", "power drawn (kW)", "power recuperated (kW)", "net power (kW)", "energy (kWh)"), rows);
	}

	// ---- the files of the last iteration

	/**
	 * Copies the files of the last iteration that the views show as they are ({@link #ITERATION_FILES}) to {@code out},
	 * under their names without the iteration number and the run id. The last iteration is the highest one that has its
	 * station file ({@link RunFiles#shownIteration()}), which is the one a termination criterion ended the run in, if it did.
	 */
	private void iterationFiles() throws IOException {
		for (String name : ITERATION_FILES) {
			Optional<Path> source = files.iterationFile(name);
			if (source.isPresent()) {
				Files.copy(source.get(), out.resolve(name), StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	// ---- the transit viewer

	/**
	 * The network and the schedule of the run are copied as they are if they are gzip files, and written as gzip if they are
	 * zstd or uncompressed. The source of SimWrapper v4.8.2 reads {@code .xml}, {@code .gz} and {@code .zst} files, so the
	 * copies are not strictly needed; they are kept because the viewer has not been run in a browser yet. A copy that is
	 * not older than its source is kept.
	 */
	private void gzipCopies() throws IOException {
		for (String base : List.of("output_network.xml", "output_transitSchedule.xml")) {
			Optional<Path> source = files.runFile(base);
			if (source.isEmpty()) {
				continue;
			}
			Path target = out.resolve(base + ".gz");
			if (Files.isRegularFile(target)
				&& Files.getLastModifiedTime(target).compareTo(Files.getLastModifiedTime(source.get())) >= 0) {
				continue;
			}
			if (source.get().getFileName().toString().endsWith(".gz")) {
				Files.copy(source.get(), target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				continue;
			}
			// IOUtils decompresses by the file name (.zst or none) and compresses by the target name (.gz)
			try (var in = IOUtils.getInputStream(source.get().toUri().toURL());
				var gz = IOUtils.getOutputStream(target.toUri().toURL(), false)) {
				in.transferTo(gz);
			}
		}
	}

	// ---- the setup

	/** The set-up of the run: the expanded cable car specification, the cable car group of the config, the cost parameters. */
	private void setup() throws IOException {
		List<List<String>> rows = new ArrayList<>();
		Optional<Path> spec = files.runFile("output_cablecar.xml").or(() -> files.runFile("cablecar.xml"));
		spec.ifPresent(p -> flatten("Specification", parseXml(p).getDocumentElement(), rows, true));
		files.runFile("output_config.xml").ifPresent(p -> {
			Element config = parseXml(p).getDocumentElement();
			for (Element module : children(config, "module")) {
				String name = module.getAttribute("name");
				if (name.equals("cablecar")) {
					configParams("Config cablecar", module, rows);
				} else if (name.equals("qsim") || name.equals("controller")) {
					for (Element param : children(module, "param")) {
						String key = param.getAttribute("name");
						if (List.of("flowCapacityFactor", "storageCapacityFactor", "endTime", "lastIteration", "stuckTime")
							.contains(key)) {
							rows.add(List.of("Config " + name + "." + key, param.getAttribute("value")));
						}
					}
				}
			}
		});
		files.runFile("output_cablecarCosts.xml").ifPresent(p -> flatten("Costs", parseXml(p).getDocumentElement(), rows, false));
		if (!rows.isEmpty()) {
			write(SETUP, List.of("item", "value"), rows);
		}
	}

	private static void configParams(String prefix, Element parent, List<List<String>> rows) {
		for (Element param : children(parent, "param")) {
			rows.add(List.of(prefix + "." + param.getAttribute("name"), param.getAttribute("value")));
		}
		for (Element set : children(parent, "parameterset")) {
			configParams(prefix + "." + set.getAttribute("type"), set, rows);
		}
	}

	/** One row per attribute: the path of the element (its id, if it has one, after its name) and the attribute name. */
	private static void flatten(String path, Element element, List<List<String>> rows, boolean includeNotes) {
		NamedNodeMap attributes = element.getAttributes();
		for (int i = 0; i < attributes.getLength(); i++) {
			String attribute = attributes.item(i).getNodeName();
			if (attribute.equals("id") || (!includeNotes && List.of("source", "status", "note").contains(attribute))) {
				continue;
			}
			rows.add(List.of(path + " " + attribute, attributes.item(i).getNodeValue()));
		}
		for (Element child : children(element, null)) {
			String id = child.getAttribute("id");
			flatten(path + "/" + child.getTagName() + (id.isEmpty() ? "" : " " + id), child, rows, includeNotes);
		}
	}

	private static List<Element> children(Element parent, String tag) {
		List<Element> result = new ArrayList<>();
		NodeList nodes = parent.getChildNodes();
		for (int i = 0; i < nodes.getLength(); i++) {
			Node node = nodes.item(i);
			if (node instanceof Element e && (tag == null || e.getTagName().equals(tag))) {
				result.add(e);
			}
		}
		return result;
	}

	/** Parses without loading the DTD a DOCTYPE names: the files are read for their content, not validated. */
	private static Document parseXml(Path file) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
			return factory.newDocumentBuilder().parse(file.toFile());
		} catch (Exception e) {
			throw new IllegalStateException("cannot read " + file, e);
		}
	}

	// ---- csv and numbers

	/** Reads a CSV file with a header; the delimiter is {@code ;} if the header has one, else {@code ,}. */
	static List<Map<String, String>> read(Path file) {
		try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			reader.mark(1 << 16);
			String first = reader.readLine();
			reader.reset();
			char delimiter = first != null && first.contains(";") ? ';' : ',';
			CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true).get();
			List<Map<String, String>> rows = new ArrayList<>();
			try (CSVParser parser = CSVParser.builder().setReader(reader).setFormat(format).get()) {
				for (CSVRecord record : parser) {
					rows.add(new LinkedHashMap<>(record.toMap()));
				}
			}
			return rows;
		} catch (IOException e) {
			throw new UncheckedIOException("cannot read " + file, e);
		}
	}

	private void write(String name, List<String> header, List<List<String>> rows) throws IOException {
		try (Writer writer = Files.newBufferedWriter(out.resolve(name), StandardCharsets.UTF_8)) {
			writer.write(String.join(";", header.stream().map(DashboardData::cell).toList()) + "\n");
			for (List<String> row : rows) {
				writer.write(String.join(";", row.stream().map(DashboardData::cell).toList()) + "\n");
			}
		}
	}

	private static String cell(String value) {
		if (value == null) {
			return "";
		}
		return value.contains(";") || value.contains("\"") || value.contains("\n")
			? "\"" + value.replace("\"", "\"\"") + "\"" : value;
	}

	private static double d(String value) {
		if (value == null || value.isBlank()) {
			return Double.NaN;
		}
		try {
			return Double.parseDouble(value);
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}

	private static double nz(double value) {
		return Double.isNaN(value) ? 0 : value;
	}

	private static double round(double value, int digits) {
		double f = Math.pow(10, digits);
		return Math.round(value * f) / f;
	}

	/** A whole number without decimals, otherwise at most four; "n/a" for NaN. */
	private static String num(double value) {
		if (Double.isNaN(value)) {
			return "n/a";
		}
		if (value == Math.rint(value) && Math.abs(value) < 1e15) {
			return Long.toString((long) value);
		}
		return String.format(Locale.ROOT, "%.4f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	private static String one(double value) {
		return Double.isNaN(value) ? "" : String.format(Locale.ROOT, "%.1f", value);
	}

	private static String two(double value) {
		return Double.isNaN(value) ? "" : String.format(Locale.ROOT, "%.2f", value);
	}

	/** A share as a percentage with at most four decimals. */
	private static String pct(double share) {
		return Double.isNaN(share) ? "" : num(100 * share);
	}

	/** A share as a percentage with one decimal. */
	private static String pct1(double share) {
		return Double.isNaN(share) ? "" : one(100 * share);
	}
}
