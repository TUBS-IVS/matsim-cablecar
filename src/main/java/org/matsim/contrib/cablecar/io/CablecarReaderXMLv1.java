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

package org.matsim.contrib.cablecar.io;

import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.Stack;
import java.util.stream.Stream;

import org.matsim.contrib.cablecar.io.RawCablecarFile.RawLine;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawRoute;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawSection;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawStop;
import org.matsim.contrib.cablecar.specification.CablecarPresets;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.GeoAnchor;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Geometry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.LogNormal;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.PointVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.StationVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Truncation;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Vertex;
import org.matsim.core.utils.io.MatsimXmlParser;
import org.matsim.core.utils.misc.Time;
import org.xml.sax.Attributes;
import org.xml.sax.SAXParseException;

/**
 * Reads a {@code cablecar.xml} file of version 1, {@value #DTD}. Throws {@link CablecarFormatException} for everything that
 * violates the format; semantic checks belong to the validator.
 * <p>
 * A file that declares {@code <!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">} is validated against the DTD, which the parser
 * finds on the classpath under {@code /dtd/} ({@link ValidationType#DTD_ONLY}, as the readers of MATSim). A v1 file without
 * the DOCTYPE is read unvalidated; the reader checks its elements, their order and their attributes itself. Either way the
 * reader checks what a DTD cannot express: numbers and times, unique ids, references, the parameters of a profile type, the
 * geometry endpoints and the routes along the sections.
 * <p>
 * {@link #readRaw(URL)} returns the file as it stands, where the operation values may be left out for a technology to
 * fill in. {@link #read(URL)} returns the explicit specification, expanded by {@link CablecarPresets}.
 */
public final class CablecarReaderXMLv1 extends MatsimXmlParser {

	/** The DTD of the format, as the DOCTYPE of a file names it. */
	public static final String DTD = "cablecar_v1.dtd";

	static final String CABLECAR = "cablecar";
	/** The value of {@code waitingAreaCapacity} that derives the capacity from {@code waitingAreaSquareMeters}. */
	public static final String AUTO = "auto";
	static final String GEO_ANCHOR = "geoAnchor";
	static final String CABIN_TYPE = "cabinType";
	static final String PROFILE = "serviceTimeProfile";
	static final String POINT = "point";
	static final String SHARING_RULE = "sharingRule";
	static final String TECHNOLOGY = "technology";
	static final String STATION = "station";
	static final String LINE = "line";
	static final String SECTION = "section";
	static final String GEOMETRY = "geometry";
	static final String VERTEX = "vertex";
	static final String SUPPORT = "support";
	static final String ROUTE = "route";
	static final String STOP = "stop";

	/** Allowed attributes per element. */
	private static final Map<String, Set<String>> ATTRIBUTES = Map.ofEntries(
			Map.entry(CABLECAR, Set.of()),
			Map.entry(GEO_ANCHOR, Set.of("lon", "lat")),
			Map.entry(CABIN_TYPE, Set.of("id", "capacity")),
			Map.entry(PROFILE, Set.of("id", "type", "value", "min", "mode", "max", "shape", "scale", "mu", "sigma",
					"truncMin", "truncMax")),
			Map.entry(POINT, Set.of("value", "cumulativeProbability")),
			Map.entry(SHARING_RULE, Set.of("id", "partySize", "aloneUpToQueue", "fullFromQueue")),
			Map.entry(STATION, Set.of("id", "name", "x", "y", "z", "accessSeconds", "egressSeconds")),
			Map.entry(TECHNOLOGY, Set.of("id", "basedOn", "capacity", "headwaySeconds", "ropeSpeedMps", "boardingProfile",
					"alightingProfile", "ropeCouplingSeconds")),
			Map.entry(LINE, Set.of("id", "cabinType", "technology", "cabins")),
			Map.entry(SECTION, Set.of("id", "from", "to", "travelTimeSeconds", "distanceMeters")),
			Map.entry(GEOMETRY, Set.of()),
			Map.entry(VERTEX, Set.of("station", "x", "y", "z")),
			Map.entry(SUPPORT, Set.of("height")),
			Map.entry(ROUTE, Set.of("id", "firstDeparture", "lastDeparture", "headwaySeconds")),
			Map.entry(STOP, Set.of("station", "alightingClose", "boardingOpen", "boardingClose", "ropeCoupling",
					"alightingProfile", "boardingProfile", "sharingRule", "waitingAreaSquareMeters", "waitingAreaCapacity",
					"walkInSeconds")));

	/** Allowed parent per element. */
	private static final Map<String, String> PARENTS = Map.ofEntries(
			Map.entry(GEO_ANCHOR, CABLECAR), Map.entry(CABIN_TYPE, CABLECAR), Map.entry(PROFILE, CABLECAR),
			Map.entry(POINT, PROFILE), Map.entry(SHARING_RULE, CABLECAR), Map.entry(TECHNOLOGY, CABLECAR),
			Map.entry(STATION, CABLECAR),
			Map.entry(LINE, CABLECAR), Map.entry(SECTION, LINE), Map.entry(GEOMETRY, SECTION),
			Map.entry(VERTEX, GEOMETRY), Map.entry(SUPPORT, VERTEX), Map.entry(ROUTE, LINE), Map.entry(STOP, ROUTE));

	/** Position of a top-level element in the required order; the elements of one kind may repeat. */
	private static final Map<String, Integer> STAGES = Map.of(GEO_ANCHOR, 0, CABIN_TYPE, 1, PROFILE, 2,
			SHARING_RULE, 3, TECHNOLOGY, 4, STATION, 5, LINE, 6);

	private GeoAnchor geoAnchor;
	private final List<CabinType> cabinTypes = new ArrayList<>();
	private final List<ProfileSpec> profiles = new ArrayList<>();
	private final List<SharingRule> sharingRules = new ArrayList<>();
	private final List<Station> stations = new ArrayList<>();
	private final List<Technology> technologies = new ArrayList<>();
	private final List<RawLine> lines = new ArrayList<>();
	private final Set<String> lineIds = new HashSet<>();

	private int stage = -1;
	private final Stack<String> open = new Stack<>();

	// state of the element being read
	private ProfileBuilder profile;
	private LineBuilder line;
	private SectionBuilder section;
	private RouteBuilder route;
	private List<Vertex> vertices;
	private VertexBuilder vertex;

	private CablecarReaderXMLv1() {
		super(ValidationType.DTD_ONLY);
	}

	/**
	 * Reads the file as the explicit specification: {@link CablecarPresets#expand} applied to {@link #readRaw}. A file
	 * without technologies gives the v1 specification.
	 */
	public static CablecarSpecification read(URL url) {
		return CablecarPresets.expand(readRaw(url));
	}

	/**
	 * As {@link #read(URL)}, with {@code waitingAreaCapacity="auto"} resolved at {@code autoAreaPerPersonSquareMeters} per
	 * person ({@code cablecar.autoAreaPerPersonSquareMeters}).
	 */
	public static CablecarSpecification read(URL url, double autoAreaPerPersonSquareMeters) {
		return CablecarPresets.expand(readRaw(url), autoAreaPerPersonSquareMeters);
	}

	/** Reads the file as it stands, without applying technologies or the defaults of the v1 format. */
	public static RawCablecarFile readRaw(URL url) {
		CablecarReaderXMLv1 reader = new CablecarReaderXMLv1();
		try {
			reader.parse(url);
		} catch (RuntimeException e) {
			for (Throwable t = e; t != null; t = t.getCause()) {
				if (t instanceof CablecarFormatException format) {
					throw format;
				}
			}
			for (Throwable t = e; t != null; t = t.getCause()) {
				if (t instanceof SAXParseException sax) {
					// not well-formed, or not valid against the DTD
					throw new CablecarFormatException(url + ", line " + sax.getLineNumber() + ", column "
							+ sax.getColumnNumber() + ": " + sax.getMessage(), e);
				}
			}
			throw e;
		}
		return reader.finish();
	}

	private RawCablecarFile finish() {
		// a line with a technology gets its cabin type and the built-in profiles from CablecarPresets
		boolean technologyLines = lines.stream().anyMatch(l -> l.technology().isPresent());
		boolean allTechnologyLines = lines.stream().allMatch(l -> l.technology().isPresent());
		if (cabinTypes.isEmpty() && !allTechnologyLines) {
			throw new CablecarFormatException("the file has no cabinType element");
		}
		if (profiles.isEmpty() && !technologyLines) {
			throw new CablecarFormatException("the file has no serviceTimeProfile element");
		}
		if (stations.isEmpty()) {
			throw new CablecarFormatException("the file has no station element");
		}
		if (lines.isEmpty()) {
			throw new CablecarFormatException("the file has no line element");
		}
		return new RawCablecarFile(geoAnchor, cabinTypes, profiles, sharingRules, technologies, stations, lines);
	}

	// ---------------------------------------------------------------------------------------------------------
	// parsing

	/** Called with the DTD a DOCTYPE names; a file of another version of the format is rejected. */
	@Override
	protected void setDoctype(String doctype) {
		super.setDoctype(doctype);
		if (!DTD.equals(doctype)) {
			throw new CablecarFormatException("the file declares the DTD '" + doctype + "', but this reader reads " + DTD);
		}
	}

	@Override
	public void startTag(String name, Attributes atts, Stack<String> context) {
		if (open.isEmpty()) {
			if (!CABLECAR.equals(name)) {
				throw new CablecarFormatException("the root element must be 'cablecar', not '" + name + "'");
			}
		} else {
			String expected = PARENTS.get(name);
			if (expected == null) {
				throw new CablecarFormatException("unknown element '" + name + "' in '" + open.peek() + "'");
			}
			if (!expected.equals(open.peek())) {
				throw new CablecarFormatException(
						"element '" + name + "' is not allowed in '" + open.peek() + "', only in '" + expected + "'");
			}
		}
		Set<String> allowed = ATTRIBUTES.get(name);
		for (int i = 0; i < atts.getLength(); i++) {
			if (!allowed.contains(atts.getQName(i))) {
				throw new CablecarFormatException("unknown attribute '" + atts.getQName(i) + "' on "
						+ describe(name, atts.getValue("id") != null ? atts.getValue("id") : atts.getValue("station")));
			}
		}
		open.push(name);
		Attrs a = new Attrs(name, atts);
		switch (name) {
			case CABLECAR -> {
			}
			case GEO_ANCHOR -> {
				enter(name, a);
				geoAnchor = new GeoAnchor(a.reqDouble("lon"), a.reqDouble("lat"));
			}
			case CABIN_TYPE -> {
				enter(name, a);
				String id = a.reqId();
				unique(cabinTypes.stream().map(CabinType::id), "cabin type", id);
				cabinTypes.add(new CabinType(id, a.reqInt("capacity")));
			}
			case PROFILE -> {
				enter(name, a);
				profile = new ProfileBuilder(a);
				unique(profiles.stream().map(ProfileSpec::id), "profile", profile.id);
			}
			case POINT -> profile.addPoint(a);
			case SHARING_RULE -> {
				enter(name, a);
				String id = a.reqId();
				unique(sharingRules.stream().map(SharingRule::id), "sharing rule", id);
				sharingRules.add(new SharingRule(id, a.reqInt("partySize"), a.reqInt("aloneUpToQueue"),
						a.reqInt("fullFromQueue")));
			}
			case TECHNOLOGY -> {
				enter(name, a);
				String id = a.reqId();
				unique(technologies.stream().map(Technology::id), "technology", id);
				technologies.add(new Technology(id, a.opt("basedOn"), a.optInt("capacity"),
						a.optDouble("headwaySeconds"), a.optDouble("ropeSpeedMps"), a.opt("boardingProfile"),
						a.opt("alightingProfile"), a.optDouble("ropeCouplingSeconds")));
			}
			case STATION -> {
				enter(name, a);
				String id = a.reqId();
				unique(stations.stream().map(Station::id), "station", id);
				double access = a.has("accessSeconds") ? a.reqDouble("accessSeconds") : 0.0;
				double egress = a.has("egressSeconds") ? a.reqDouble("egressSeconds") : access;
				stations.add(new Station(id, a.opt("name").orElse(id), a.reqDouble("x"), a.reqDouble("y"),
						a.optDouble("z"), access, egress));
			}
			case LINE -> {
				enter(name, a);
				line = new LineBuilder(a);
				if (!lineIds.add(line.id)) {
					throw new CablecarFormatException("duplicate line id '" + line.id + "'");
				}
				if (line.cabinTypeId.isPresent()
						&& cabinTypes.stream().noneMatch(c -> c.id().equals(line.cabinTypeId.get()))) {
					throw new CablecarFormatException(
							"unknown cabin type '" + line.cabinTypeId.get() + "' in line '" + line.id + "'");
				}
			}
			case SECTION -> section = line.startSection(a);
			case GEOMETRY -> vertices = new ArrayList<>();
			case VERTEX -> vertex = new VertexBuilder(a);
			case SUPPORT -> vertex.setSupport(a);
			case ROUTE -> route = line.startRoute(a);
			case STOP -> route.addStop(a);
			default -> throw new IllegalStateException(name);
		}
	}

	@Override
	public void endTag(String name, String content, Stack<String> context) {
		open.pop();
		switch (name) {
			case PROFILE -> {
				profiles.add(profile.build());
				profile = null;
			}
			case VERTEX -> {
				vertices.add(vertex.build());
				vertex = null;
			}
			case GEOMETRY -> section.setGeometry(vertices);
			case SECTION -> {
				line.sections.add(section.build());
				section = null;
			}
			case ROUTE -> {
				line.routes.add(route.build());
				route = null;
			}
			case LINE -> {
				line.checkRoutes();
				lines.add(line.build());
				line = null;
			}
			default -> {
			}
		}
	}

	/** Checks the order of the top-level elements. */
	private void enter(String name, Attrs a) {
		int s = STAGES.get(name);
		if (s < stage) {
			String later = STAGES.entrySet().stream().filter(e -> e.getValue() == stage).findFirst().get().getKey();
			throw new CablecarFormatException("element '" + name + "' must come before '" + later + "'");
		}
		if (name.equals(GEO_ANCHOR) && stage == 0) {
			throw new CablecarFormatException("more than one geoAnchor element");
		}
		stage = s;
	}

	private static void unique(Stream<String> existing, String kindName, String id) {
		if (existing.anyMatch(id::equals)) {
			throw new CablecarFormatException("duplicate " + kindName + " id '" + id + "'");
		}
	}

	private static String describe(String element, String id) {
		return id == null ? element : element + " '" + id + "'";
	}

	private boolean hasStation(String id) {
		return stations.stream().anyMatch(s -> s.id().equals(id));
	}

	private boolean hasProfile(String id) {
		return profiles.stream().anyMatch(p -> p.id().equals(id));
	}

	private boolean hasSharingRule(String id) {
		return sharingRules.stream().anyMatch(r -> r.id().equals(id));
	}

	// ---------------------------------------------------------------------------------------------------------
	// attribute access with error messages

	/** A copy of the attributes, because the parser reuses its Attributes object. */
	private static final class Attrs {
		private final String element;
		private final Map<String, String> atts = new HashMap<>();

		Attrs(String element, Attributes atts) {
			this.element = element;
			for (int i = 0; i < atts.getLength(); i++) {
				this.atts.put(atts.getQName(i), atts.getValue(i));
			}
		}

		/** The element, with its id if it has one; used in messages. */
		String where() {
			String id = atts.get("id");
			return id != null ? describe(element, id) : element;
		}

		Optional<String> opt(String name) {
			return Optional.ofNullable(atts.get(name));
		}

		String req(String name) {
			String value = atts.get(name);
			if (value == null) {
				throw new CablecarFormatException("missing attribute '" + name + "' on " + where());
			}
			return value;
		}

		String reqId() {
			return req("id");
		}

		boolean has(String name) {
			return atts.get(name) != null;
		}

		OptionalInt optInt(String name) {
			return has(name) ? OptionalInt.of(reqInt(name)) : OptionalInt.empty();
		}

		double reqDouble(String name) {
			return parseDouble(name, req(name));
		}

		OptionalDouble optDouble(String name) {
			return has(name) ? OptionalDouble.of(parseDouble(name, atts.get(name))) : OptionalDouble.empty();
		}

		private double parseDouble(String name, String text) {
			try {
				double value = Double.parseDouble(text.trim());
				if (Double.isNaN(value)) {
					throw new NumberFormatException(text);
				}
				return value;
			} catch (NumberFormatException e) {
				throw new CablecarFormatException(
						"attribute '" + name + "' on " + where() + " is not a number: '" + text + "'");
			}
		}

		int reqInt(String name) {
			String text = req(name);
			try {
				return Integer.parseInt(text.trim());
			} catch (NumberFormatException e) {
				throw new CablecarFormatException(
						"attribute '" + name + "' on " + where() + " is not an integer: '" + text + "'");
			}
		}

		double reqTime(String name) {
			String text = req(name);
			try {
				return Time.parseTime(text.trim());
			} catch (RuntimeException e) {
				throw new CablecarFormatException(
						"attribute '" + name + "' on " + where() + " is not a time hh:mm:ss: '" + text + "'");
			}
		}
	}

	// ---------------------------------------------------------------------------------------------------------
	// builders

	private final class ProfileBuilder {
		final String id;
		final String type;
		final Attrs attrs;
		final List<CdfPoint> points = new ArrayList<>();

		ProfileBuilder(Attrs a) {
			this.attrs = a;
			this.id = a.reqId();
			this.type = a.req("type");
		}

		void addPoint(Attrs a) {
			if (!type.equals("empirical")) {
				throw new CablecarFormatException("element 'point' is only allowed in an empirical "
						+ attrs.where());
			}
			points.add(new CdfPoint(a.reqDouble("value"), a.reqDouble("cumulativeProbability")));
		}

		Optional<Truncation> truncation() {
			if (!attrs.has("truncMin") && !attrs.has("truncMax")) {
				return Optional.empty();
			}
			if (type.equals("constant")) {
				throw new CablecarFormatException("a constant " + attrs.where() + " takes no truncation");
			}
			Truncation t = new Truncation(attrs.reqDouble("truncMin"), attrs.reqDouble("truncMax"));
			if (!(t.min() < t.max())) {
				throw new CablecarFormatException(
						attrs.where() + ": truncMin must be smaller than truncMax");
			}
			return Optional.of(t);
		}

		/** Rejects parameters that the type does not take. */
		private void only(String... names) {
			Set<String> ok = Set.of(names);
			for (String p : List.of("value", "min", "mode", "max", "shape", "scale", "mu", "sigma")) {
				if (attrs.has(p) && !ok.contains(p)) {
					throw new CablecarFormatException(
							"attribute '" + p + "' is not a parameter of type '" + type + "' on " + attrs.where());
				}
			}
		}

		ProfileSpec build() {
			if (!type.equals("empirical") && !points.isEmpty()) {
				throw new CablecarFormatException("element 'point' is only allowed in an empirical " + attrs.where());
			}
			switch (type) {
				case "constant" -> {
					only("value");
					return new Constant(id, attrs.reqDouble("value"));
				}
				case "triangular" -> {
					only("min", "mode", "max");
					return new Triangular(id, attrs.reqDouble("min"), attrs.reqDouble("mode"),
							attrs.reqDouble("max"), truncation());
				}
				case "gamma" -> {
					only("shape", "scale");
					return new Gamma(id, attrs.reqDouble("shape"), attrs.reqDouble("scale"), truncation());
				}
				case "lognormal" -> {
					only("mu", "sigma");
					return new LogNormal(id, attrs.reqDouble("mu"), attrs.reqDouble("sigma"), truncation());
				}
				case "empirical" -> {
					only();
					checkPoints();
					return new Empirical(id, points, truncation());
				}
				default -> throw new CablecarFormatException(
						"unknown type '" + type + "' on " + attrs.where());
			}
		}

		private void checkPoints() {
			if (points.size() < 2) {
				throw new CablecarFormatException(attrs.where() + " needs at least two points");
			}
			if (points.get(0).cumulativeProbability() != 0.0
					|| points.get(points.size() - 1).cumulativeProbability() != 1.0) {
				throw new CablecarFormatException(
						attrs.where() + ": the first point must have probability 0 and the last probability 1");
			}
			for (int i = 1; i < points.size(); i++) {
				if (!(points.get(i).value() > points.get(i - 1).value())
						|| !(points.get(i).cumulativeProbability() > points.get(i - 1).cumulativeProbability())) {
					throw new CablecarFormatException(
							attrs.where() + ": the points must increase in value and in probability");
				}
			}
		}
	}

	private final class LineBuilder {
		final String id;
		final Optional<String> cabinTypeId;
		final Optional<String> technology;
		final OptionalInt cabins;
		final List<RawSection> sections = new ArrayList<>();
		final List<RawRoute> routes = new ArrayList<>();
		final Set<String> sectionIds = new HashSet<>();
		final Set<String> routeIds = new HashSet<>();

		LineBuilder(Attrs a) {
			this.id = a.reqId();
			this.cabinTypeId = a.opt("cabinType");
			this.technology = a.opt("technology");
			this.cabins = a.optInt("cabins");
		}

		SectionBuilder startSection(Attrs a) {
			SectionBuilder b = new SectionBuilder(a, id);
			if (!sectionIds.add(b.id)) {
				throw new CablecarFormatException("duplicate section id '" + b.id + "' in line '" + id + "'");
			}
			return b;
		}

		RouteBuilder startRoute(Attrs a) {
			RouteBuilder b = new RouteBuilder(a, this);
			if (!routeIds.add(b.id)) {
				throw new CablecarFormatException("duplicate route id '" + b.id + "' in line '" + id + "'");
			}
			return b;
		}

		boolean joins(String a, String b) {
			return sections.stream().anyMatch(s -> (s.fromStation().equals(a) && s.toStation().equals(b))
					|| (s.fromStation().equals(b) && s.toStation().equals(a)));
		}

		/** Routes may precede the sections they use, so the joins are checked at the end of the line. */
		void checkRoutes() {
			for (RawRoute r : routes) {
				for (int i = 1; i < r.stops().size(); i++) {
					String from = r.stops().get(i - 1).stationId();
					String to = r.stops().get(i).stationId();
					if (!joins(from, to)) {
						throw new CablecarFormatException("no section of line '" + id + "' joins '" + from
								+ "' and '" + to + "' (route '" + r.id() + "')");
					}
				}
			}
		}

		RawLine build() {
			return new RawLine(id, cabinTypeId, technology, cabins, sections, routes);
		}
	}

	private final class SectionBuilder {
		final String id;
		final String from;
		final String to;
		final OptionalDouble travelTime;
		final OptionalDouble distance;
		Optional<Geometry> geometry = Optional.empty();

		SectionBuilder(Attrs a, String lineId) {
			this.id = a.reqId();
			this.from = a.req("from");
			this.to = a.req("to");
			for (String station : List.of(from, to)) {
				if (!hasStation(station)) {
					throw new CablecarFormatException(
							"unknown station '" + station + "' in section '" + id + "' of line '" + lineId + "'");
				}
			}
			this.travelTime = a.optDouble("travelTimeSeconds");
			this.distance = a.optDouble("distanceMeters");
		}

		void setGeometry(List<Vertex> vertices) {
			if (geometry.isPresent()) {
				throw new CablecarFormatException("section '" + id + "' has more than one geometry");
			}
			if (vertices.size() < 2) {
				throw new CablecarFormatException("the geometry of section '" + id + "' needs at least two vertices");
			}
			if (!(vertices.get(0) instanceof StationVertex first) || !first.stationId().equals(from)) {
				throw new CablecarFormatException(
						"the geometry of section '" + id + "' must start at station '" + from + "'");
			}
			if (!(vertices.get(vertices.size() - 1) instanceof StationVertex last) || !last.stationId().equals(to)) {
				throw new CablecarFormatException(
						"the geometry of section '" + id + "' must end at station '" + to + "'");
			}
			geometry = Optional.of(new Geometry(vertices));
		}

		RawSection build() {
			return new RawSection(id, from, to, travelTime, distance, geometry);
		}
	}

	private final class VertexBuilder {
		final Attrs attrs;
		OptionalDouble supportHeight = OptionalDouble.empty();

		VertexBuilder(Attrs a) {
			this.attrs = a;
			if (a.has("station")) {
				for (String p : List.of("x", "y", "z")) {
					if (a.has(p)) {
						throw new CablecarFormatException(
								"a station vertex ('" + a.req("station") + "') takes no attribute '" + p + "'");
					}
				}
				if (!hasStation(a.req("station"))) {
					throw new CablecarFormatException(
							"unknown station '" + a.req("station") + "' in a geometry vertex");
				}
			} else if (!a.has("x") || !a.has("y")) {
				throw new CablecarFormatException("a vertex needs either 'station' or both 'x' and 'y'");
			}
		}

		void setSupport(Attrs a) {
			if (supportHeight.isPresent()) {
				throw new CablecarFormatException("a vertex has more than one support");
			}
			if (attrs.has("station")) {
				throw new CablecarFormatException(
						"a support is not allowed on a station vertex ('" + attrs.req("station") + "')");
			}
			supportHeight = OptionalDouble.of(a.reqDouble("height"));
		}

		Vertex build() {
			if (attrs.has("station")) {
				return new StationVertex(attrs.req("station"));
			}
			return new PointVertex(attrs.reqDouble("x"), attrs.reqDouble("y"), attrs.optDouble("z"), supportHeight);
		}
	}

	private final class RouteBuilder {
		final String id;
		final String lineId;
		final double firstDeparture;
		final double lastDeparture;
		final OptionalDouble headway;
		final List<RawStop> stops = new ArrayList<>();

		RouteBuilder(Attrs a, LineBuilder line) {
			this.id = a.reqId();
			this.lineId = line.id;
			this.firstDeparture = a.reqTime("firstDeparture");
			this.lastDeparture = a.reqTime("lastDeparture");
			this.headway = a.optDouble("headwaySeconds");
		}

		void addStop(Attrs a) {
			String station = a.req("station");
			String where = " in route '" + id + "' of line '" + lineId + "'";
			if (!hasStation(station)) {
				throw new CablecarFormatException("unknown station '" + station + "'" + where);
			}
			if (stops.stream().anyMatch(s -> s.stationId().equals(station))) {
				throw new CablecarFormatException("route '" + id + "' of line '" + lineId + "' visits station '"
						+ station + "' twice");
			}
			Optional<String> alighting = a.opt("alightingProfile");
			Optional<String> boarding = a.opt("boardingProfile");
			Optional<String> sharing = a.opt("sharingRule");
			alighting.ifPresent(p -> requireProfile(p, where));
			boarding.ifPresent(p -> requireProfile(p, where));
			if (sharing.isPresent() && !hasSharingRule(sharing.get())) {
				throw new CablecarFormatException("unknown sharing rule '" + sharing.get() + "'" + where);
			}
			boolean autoCapacity = a.opt("waitingAreaCapacity").map(v -> v.trim().equals(AUTO)).orElse(false);
			stops.add(new RawStop(station, a.optDouble("alightingClose"), a.optDouble("boardingOpen"),
					a.optDouble("boardingClose"), a.optDouble("ropeCoupling"), alighting, boarding, sharing,
					a.optDouble("waitingAreaSquareMeters"),
					autoCapacity ? OptionalInt.empty() : a.optInt("waitingAreaCapacity"), autoCapacity,
					a.optDouble("walkInSeconds")));
		}

		private void requireProfile(String profileId, String where) {
			if (!hasProfile(profileId)) {
				throw new CablecarFormatException("unknown profile '" + profileId + "'" + where);
			}
		}

		RawRoute build() {
			return new RawRoute(id, firstDeparture, lastDeparture, headway, stops);
		}
	}
}
