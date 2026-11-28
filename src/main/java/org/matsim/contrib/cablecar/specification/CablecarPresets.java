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

package org.matsim.contrib.cablecar.specification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService;
import org.matsim.contrib.cablecar.io.CablecarFormatException;
import org.matsim.contrib.cablecar.io.RawCablecarFile;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawLine;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawRoute;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawSection;
import org.matsim.contrib.cablecar.io.RawCablecarFile.RawStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Geometry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.PointVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.StationVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Triangular;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Vertex;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;

/**
 * Expands a raw {@code cablecar.xml} into the explicit {@link CablecarSpecification} (design section 7). An explicit
 * attribute beats the technology of its line, and a technology beats the one it is {@code basedOn}. A technology of the
 * file with the id of a built-in replaces that built-in.
 * <p>
 * Lines without a technology expand to the v1 specification: nothing is added, and a missing operation value is a
 * {@link CablecarFormatException}. Lines with a technology get their missing values from it; what cannot be resolved is
 * a {@link Code#TECHNOLOGY} problem, all of them reported together in a {@link CablecarValidationException}.
 * <p>
 * The expanded specification keeps {@link Line#technology()}, lists the technologies that were resolved (the file's and
 * the built-ins in use), gives every technology line a cabin type (its own, else one named like the technology) and
 * adds the built-in profiles {@value #BOARD_PROFILE} and {@value #ALIGHT_PROFILE} if a listed technology uses them and
 * the file does not define them. {@code cabins} is resolved into the headway and is not kept. On every line, a
 * {@code waitingAreaCapacity} of {@code auto} is resolved into a number (the persons that fit on the area at
 * {@code cablecar.autoAreaPerPersonSquareMeters}, default {@value CablecarConfigGroup#DEFAULT_AUTO_AREA_PER_PERSON} m² each), and a stop without {@code walkInSeconds} gets
 * {@value RouteStop#DEFAULT_WALK_IN_SECONDS} s; {@code auto} without an area is a {@link Code#WAITING_AREA} problem.
 * <p>
 * Windows of a technology line follow the effective cabin capacity <i>C</i>, <i>B</i> = ceil(<i>C</i> x boarding
 * profile max) and <i>A</i> = ceil(<i>C</i> x alighting profile max): the first stop boards 0 to <i>B</i>, a middle
 * stop alights 0 to <i>A</i> and boards <i>A</i> to <i>A</i> + <i>B</i>, the last stop alights 0 to <i>A</i>. The rope
 * coupling of a boarding stop is its boarding close plus the rope coupling seconds of the technology. Explicit stop
 * attributes override these one by one. With {@code cabins}, the round trip is the sum over the routes of the arrival
 * offset of the last stop, twice that for a line with a single route; the dwell and rope coupling of each first stop are
 * already in the offset of its own route.
 */
public final class CablecarPresets {

	/** Id of the built-in boarding profile, triangular 1.0 / 1.4 / 2.0 s. */
	public static final String BOARD_PROFILE = "v1-board";
	/** Id of the built-in alighting profile, triangular 0.6 / 0.9 / 1.2 s. */
	public static final String ALIGHT_PROFILE = "v1-alight";

	private static final Logger LOG = LogManager.getLogger(CablecarPresets.class);

	/** Tolerance for the rounding up, so that 5 x 1.2 is 6 and not 7. */
	private static final double EPSILON = 1e-9;
	private static final double BUILT_IN_COUPLING = 4.0;

	private static final Map<String, Technology> BUILT_INS = builtInTechnologies();
	private static final Map<String, ProfileSpec> BUILT_IN_PROFILES = Map.of(
			BOARD_PROFILE, new Triangular(BOARD_PROFILE, 1.0, 1.4, 2.0, Optional.empty()),
			ALIGHT_PROFILE, new Triangular(ALIGHT_PROFILE, 0.6, 0.9, 1.2, Optional.empty()));

	private CablecarPresets() {
	}

	private static Map<String, Technology> builtInTechnologies() {
		Map<String, Technology> m = new LinkedHashMap<>();
		builtIn(m, "MDG", 8, 8.0, 6.0);
		builtIn(m, "BDG", 15, 12.0, 7.0);
		builtIn(m, "TDG", 35, 21.0, 7.5);
		builtIn(m, "TDG_TRI", 20, 9.0, 7.5);
		return Collections.unmodifiableMap(m);
	}

	private static void builtIn(Map<String, Technology> m, String id, int capacity, double headway, double ropeSpeed) {
		m.put(id, new Technology(id, Optional.empty(), OptionalInt.of(capacity), OptionalDouble.of(headway),
				OptionalDouble.of(ropeSpeed), Optional.of(BOARD_PROFILE), Optional.of(ALIGHT_PROFILE),
				OptionalDouble.of(BUILT_IN_COUPLING)));
	}

	/** The built-in technologies by id, in the order MDG, BDG, TDG, TDG_TRI. */
	public static Map<String, Technology> builtIns() {
		return BUILT_INS;
	}

	/**
	 * The rope speed of a line: the first {@code ropeSpeedMps} on its technology chain, resolved as the expansion resolves
	 * technologies. A technology of the specification comes before the built-in of the same id, {@code basedOn} is followed,
	 * and a technology X based on X, where X is a built-in, continues with the built-in X. Empty for a line without a
	 * technology, for a chain without a rope speed, and where the chain repeats or names an unknown id (the expansion reports
	 * those).
	 */
	public static OptionalDouble ropeSpeedMps(CablecarSpecification spec, Line line) {
		if (line.technology().isEmpty()) {
			return OptionalDouble.empty();
		}
		Map<String, Technology> fromSpec = new HashMap<>();
		spec.technologies().forEach(t -> fromSpec.put(t.id(), t));
		Set<String> seen = new HashSet<>();
		String current = line.technology().get();
		while (current != null) {
			Technology t = fromSpec.getOrDefault(current, BUILT_INS.get(current));
			if (t == null || !seen.add(current)) {
				return OptionalDouble.empty();
			}
			if (t.ropeSpeedMps().isPresent()) {
				return t.ropeSpeedMps();
			}
			String next = t.basedOn().orElse(null);
			Technology builtIn = BUILT_INS.get(current);
			if (next != null && next.equals(current) && builtIn != null && !t.equals(builtIn)) {
				if (builtIn.ropeSpeedMps().isPresent()) {
					return builtIn.ropeSpeedMps();
				}
				next = builtIn.basedOn().orElse(null);
			}
			current = next;
		}
		return OptionalDouble.empty();
	}

	/**
	 * The length of a section that a computed travel time uses: {@code distanceMeters}, else the 2-D length of the geometry,
	 * else the straight line between its stations. {@code NaN} if a station that the straight line needs is unknown.
	 */
	public static double sectionLengthMeters(CablecarSpecification spec, Section section) {
		Map<String, Station> stations = new HashMap<>();
		spec.stations().forEach(s -> stations.put(s.id(), s));
		return length(section.distanceMeters(), section.geometry(), section.fromStation(), section.toStation(), stations::get);
	}

	/** An unknown station of a geometry is skipped; an unknown end of the straight line gives {@code NaN}. */
	private static double length(OptionalDouble distanceMeters, Optional<Geometry> geometry, String from, String to,
			Function<String, Station> stations) {
		if (distanceMeters.isPresent()) {
			return distanceMeters.getAsDouble();
		}
		if (geometry.isPresent()) {
			double length = 0;
			double[] previous = null;
			for (Vertex v : geometry.get().vertices()) {
				double[] at = null;
				if (v instanceof StationVertex sv) {
					Station st = stations.apply(sv.stationId());
					at = st == null ? null : new double[] { st.x(), st.y() };
				} else if (v instanceof PointVertex pv) {
					at = new double[] { pv.x(), pv.y() };
				}
				if (at != null && previous != null) {
					length += Math.hypot(at[0] - previous[0], at[1] - previous[1]);
				}
				previous = at;
			}
			return length;
		}
		Station a = stations.apply(from);
		Station b = stations.apply(to);
		return a == null || b == null ? Double.NaN : Math.hypot(b.x() - a.x(), b.y() - a.y());
	}

	/**
	 * Expands the file.
	 *
	 * @throws CablecarValidationException with {@link Code#TECHNOLOGY} and {@link Code#WAITING_AREA} problems
	 * @throws CablecarFormatException for a missing operation value on a line without technology
	 */
	public static CablecarSpecification expand(RawCablecarFile raw) {
		return expand(raw, CablecarConfigGroup.DEFAULT_AUTO_AREA_PER_PERSON);
	}

	/**
	 * Expands the file; {@code waitingAreaCapacity="auto"} gives the persons that fit on the area at
	 * {@code autoAreaPerPersonSquareMeters} each ({@code cablecar.autoAreaPerPersonSquareMeters}).
	 *
	 * @throws CablecarValidationException with {@link Code#TECHNOLOGY} and {@link Code#WAITING_AREA} problems
	 * @throws CablecarFormatException for a missing operation value on a line without technology
	 */
	public static CablecarSpecification expand(RawCablecarFile raw, double autoAreaPerPersonSquareMeters) {
		if (!(autoAreaPerPersonSquareMeters > 0) || !Double.isFinite(autoAreaPerPersonSquareMeters)) {
			throw new IllegalArgumentException("the area per person of waitingAreaCapacity=\"auto\" must be a finite number above 0,"
					+ " but is " + autoAreaPerPersonSquareMeters);
		}
		return new Expansion(raw, autoAreaPerPersonSquareMeters).run();
	}

	private static double ceil(double value) {
		return Math.ceil(value - EPSILON);
	}

	/** A value that is computed on first use, so that a problem is reported only if the value is needed. */
	private static final class Lazy<T> {
		private final Supplier<T> supplier;
		private T value;

		Lazy(Supplier<T> supplier) {
			this.supplier = supplier;
		}

		T get() {
			if (value == null) {
				value = supplier.get();
			}
			return value;
		}
	}

	private static final class Expansion {
		private final RawCablecarFile raw;
		private final List<ValidationProblem> problems = new ArrayList<>();
		private final Set<String> problemMessages = new HashSet<>();
		private final Map<String, Technology> available = new HashMap<>(BUILT_INS);
		private final Set<String> usedBuiltIns = new LinkedHashSet<>();
		private final Map<String, Technology> resolved = new HashMap<>();
		private final Set<String> failed = new HashSet<>();
		private final List<CabinType> addedCabinTypes = new ArrayList<>();
		private final Map<String, Station> stations = new HashMap<>();
		private final double autoAreaPerPerson;

		Expansion(RawCablecarFile raw, double autoAreaPerPerson) {
			this.raw = raw;
			this.autoAreaPerPerson = autoAreaPerPerson;
			raw.technologies().forEach(t -> available.put(t.id(), t));
			raw.stations().forEach(s -> stations.put(s.id(), s));
		}

		CablecarSpecification run() {
			for (Technology t : raw.technologies()) {
				resolve(t.id(), "technology " + t.id());
			}
			List<Line> lines = new ArrayList<>();
			for (RawLine l : raw.lines()) {
				Line line = expandLine(l);
				if (line != null) {
					lines.add(line);
				}
			}
			if (!problems.isEmpty()) {
				throw new CablecarValidationException(problems);
			}
			List<Technology> technologies = new ArrayList<>(raw.technologies());
			BUILT_INS.keySet().stream().filter(usedBuiltIns::contains)
					.filter(id -> available.get(id) == BUILT_INS.get(id)).forEach(id -> technologies.add(BUILT_INS.get(id)));
			List<CabinType> cabinTypes = new ArrayList<>(raw.cabinTypes());
			cabinTypes.addAll(addedCabinTypes);
			List<ProfileSpec> profiles = new ArrayList<>(raw.profiles());
			for (String id : List.of(BOARD_PROFILE, ALIGHT_PROFILE)) {
				boolean defined = raw.profiles().stream().anyMatch(p -> p.id().equals(id));
				// the profiles a listed technology ends up with, its basedOn chain included
				boolean needed = technologies.stream().map(t -> resolved.get(t.id())).anyMatch(t -> t != null
						&& (t.boardingProfile().filter(id::equals).isPresent()
								|| t.alightingProfile().filter(id::equals).isPresent()));
				if (!defined && needed) {
					profiles.add(BUILT_IN_PROFILES.get(id));
				}
			}
			return new CablecarSpecification(raw.geoAnchor(), cabinTypes, profiles, raw.sharingRules(), raw.stations(),
					lines, technologies);
		}

		/**
		 * Records a problem; the same message is reported once per line or technology, so a missing profile is not
		 * repeated for every stop, but is for every line.
		 */
		private void problem(String location, String message) {
			if (!problemMessages.add(location.split(",")[0] + "|" + message)) {
				return;
			}
			problems.add(new ValidationProblem(Code.TECHNOLOGY, location, message));
		}

		/** The technology with the values of its {@code basedOn} chain filled in, or null (a problem is recorded). */
		private Technology resolve(String id, String where) {
			if (resolved.containsKey(id)) {
				return resolved.get(id);
			}
			if (failed.contains(id)) {
				return null;
			}
			List<Technology> chain = new ArrayList<>();
			Set<String> seen = new LinkedHashSet<>();
			String current = id;
			while (current != null) {
				Technology t = available.get(current);
				if (t == null) {
					problem(where, "unknown technology '" + current + "'");
					failed.add(id);
					return null;
				}
				if (!seen.add(current)) {
					problem(where, "technology cycle " + String.join(" -> ", seen) + " -> " + current);
					failed.add(id);
					return null;
				}
				chain.add(t);
				if (t == BUILT_INS.get(current)) {
					usedBuiltIns.add(current);
				}
				current = t.basedOn().orElse(null);
				if (current != null && current.equals(t.id()) && BUILT_INS.containsKey(current)
						&& t != BUILT_INS.get(current)) {
					// a file technology X based on X, where X is a built-in, is based on the built-in X
					Technology builtIn = BUILT_INS.get(current);
					chain.add(builtIn);
					usedBuiltIns.add(current);
					current = builtIn.basedOn().orElse(null);
				}
			}
			Technology merged = new Technology(id, Optional.empty(), firstInt(chain, Technology::capacity),
					firstDouble(chain, Technology::headwaySeconds), firstDouble(chain, Technology::ropeSpeedMps),
					firstString(chain, Technology::boardingProfile), firstString(chain, Technology::alightingProfile),
					firstDouble(chain, Technology::ropeCouplingSeconds));
			if (merged.ropeSpeedMps().isPresent() && !(merged.ropeSpeedMps().getAsDouble() > 0)) {
				// a computed travel time and the TRAVEL_TIME rule divide by it
				problem(where, "technology '" + id + "' gives ropeSpeedMps " + merged.ropeSpeedMps().getAsDouble()
						+ ", which must be above 0");
			}
			resolved.put(id, merged);
			return merged;
		}

		private static OptionalInt firstInt(List<Technology> chain, Function<Technology, OptionalInt> f) {
			return chain.stream().map(f).filter(OptionalInt::isPresent).findFirst().orElse(OptionalInt.empty());
		}

		private static OptionalDouble firstDouble(List<Technology> chain, Function<Technology, OptionalDouble> f) {
			return chain.stream().map(f).filter(OptionalDouble::isPresent).findFirst().orElse(OptionalDouble.empty());
		}

		private static Optional<String> firstString(List<Technology> chain, Function<Technology, Optional<String>> f) {
			return chain.stream().map(f).filter(Optional::isPresent).findFirst().orElse(Optional.empty());
		}

		private Line expandLine(RawLine l) {
			String where = "line " + l.id();
			Technology tech = null;
			if (l.technology().isPresent()) {
				tech = resolve(l.technology().get(), where);
				if (tech == null) {
					return null;
				}
			}
			if (l.cabins().isPresent()) {
				if (l.cabins().getAsInt() < 1) {
					problem(where, "cabins must be at least 1, but is " + l.cabins().getAsInt());
				}
				for (RawRoute r : l.routes()) {
					if (r.headwaySeconds().isPresent()) {
						problem(where, "cabins together with headwaySeconds on route " + r.id());
					}
				}
			}
			String cabinTypeId = cabinType(l, tech, where);
			int capacity = capacity(cabinTypeId);

			List<Section> sections = new ArrayList<>();
			for (RawSection s : l.sections()) {
				sections.add(expandSection(s, tech, where));
			}
			List<List<RouteStop>> stopLists = new ArrayList<>();
			double roundTrip = 0;
			for (RawRoute r : l.routes()) {
				List<RouteStop> stops = expandStops(l, r, tech, capacity);
				stopLists.add(stops);
				if (l.cabins().isPresent() && !stops.isEmpty()) {
					roundTrip += lastArrival(l, r, stops, sections);
				}
			}
			if (l.cabins().isPresent() && l.routes().size() == 1) {
				// a line with one route: its cabins come back on the same rope, so the round trip is twice the one-way time
				roundTrip *= 2;
			}
			List<Route> routes = new ArrayList<>();
			for (int i = 0; i < l.routes().size(); i++) {
				RawRoute r = l.routes().get(i);
				routes.add(new Route(r.id(), r.firstDeparture(), r.lastDeparture(), headway(l, r, tech, roundTrip),
						stopLists.get(i)));
			}
			return new Line(l.id(), cabinTypeId, l.technology(), sections, routes);
		}

		/** The explicit headway, else the one that follows from {@code cabins}, else the technology's. */
		private double headway(RawLine l, RawRoute r, Technology tech, double roundTrip) {
			if (r.headwaySeconds().isPresent()) {
				return r.headwaySeconds().getAsDouble();
			}
			if (l.cabins().isPresent()) {
				return l.cabins().getAsInt() < 1 ? 0 : ceil(roundTrip / l.cabins().getAsInt());
			}
			if (tech == null) {
				throw new CablecarFormatException("missing attribute 'headwaySeconds' on route '" + r.id() + "'");
			}
			if (tech.headwaySeconds().isEmpty()) {
				problem("line " + l.id(), "route " + r.id() + " has no headwaySeconds, and technology '" + tech.id()
						+ "' gives none");
				return 0;
			}
			return tech.headwaySeconds().getAsDouble();
		}

		/** The cabin type id of the line; a technology line without one gets a cabin type named like the technology. */
		private String cabinType(RawLine l, Technology tech, String where) {
			if (l.cabinType().isPresent()) {
				return l.cabinType().get();
			}
			if (l.technology().isEmpty()) {
				throw new CablecarFormatException("missing attribute 'cabinType' on line '" + l.id() + "'");
			}
			String id = l.technology().get();
			boolean known = raw.cabinTypes().stream().anyMatch(c -> c.id().equals(id))
					|| addedCabinTypes.stream().anyMatch(c -> c.id().equals(id));
			if (known) {
				raw.cabinTypes().stream().filter(c -> c.id().equals(id)).findFirst()
						.filter(c -> tech.capacity().isPresent() && c.capacity() != tech.capacity().getAsInt())
						.ifPresent(c -> LOG.warn("line {} uses the cabin type '{}' of the file with capacity {}, not the capacity {} "
								+ "of technology '{}'", l.id(), id, c.capacity(), tech.capacity().getAsInt(), id));
			} else {
				if (tech.capacity().isPresent()) {
					addedCabinTypes.add(new CabinType(id, tech.capacity().getAsInt()));
				} else {
					problem(where, "no cabinType, and technology '" + id + "' gives no capacity");
				}
			}
			return id;
		}

		private int capacity(String cabinTypeId) {
			return Stream.concat(raw.cabinTypes().stream(), addedCabinTypes.stream())
					.filter(c -> c.id().equals(cabinTypeId)).mapToInt(CabinType::capacity).findFirst().orElse(0);
		}

		private Section expandSection(RawSection s, Technology tech, String where) {
			double time;
			OptionalDouble distanceMeters = s.distanceMeters();
			if (s.travelTimeSeconds().isPresent()) {
				time = s.travelTimeSeconds().getAsDouble();
			} else if (tech == null) {
				throw new CablecarFormatException("missing attribute 'travelTimeSeconds' on section '" + s.id() + "'");
			} else if (tech.ropeSpeedMps().isEmpty()) {
				problem(where, "section " + s.id() + " has no travelTimeSeconds, and technology '" + tech.id()
						+ "' gives no ropeSpeedMps");
				time = 0;
			} else {
				double length = distance(s, where);
				distanceMeters = OptionalDouble.of(length);
				time = ceil(length / tech.ropeSpeedMps().getAsDouble());
			}
			return new Section(s.id(), s.fromStation(), s.toStation(), time, distanceMeters, s.geometry());
		}

		/** The distance of a section: distanceMeters, else the geometry length, else the beeline. */
		private double distance(RawSection s, String where) {
			double length = length(s.distanceMeters(), s.geometry(), s.fromStation(), s.toStation(), id -> station(id, where));
			return Double.isNaN(length) ? 0 : length;
		}

		private Station station(String id, String where) {
			Station s = stations.get(id);
			if (s == null) {
				problem(where, "unknown station '" + id + "'");
			}
			return s;
		}

		private List<RouteStop> expandStops(RawLine l, RawRoute r, Technology tech, int capacity) {
			List<RouteStop> out = new ArrayList<>();
			int n = r.stops().size();
			for (int i = 0; i < n; i++) {
				RawStop s = r.stops().get(i);
				if (tech == null) {
					OptionalDouble rope = s.ropeCoupling().isPresent() ? s.ropeCoupling() : s.boardingClose();
					out.add(new RouteStop(s.stationId(), s.alightingClose().orElse(0.0), s.boardingOpen(),
							s.boardingClose(), rope, s.alightingProfile(), s.boardingProfile(), s.sharingRule(),
							s.waitingAreaSquareMeters(), waitingAreaCapacity(l, r, s),
							s.walkInSeconds().orElse(RouteStop.DEFAULT_WALK_IN_SECONDS)));
				} else {
					out.add(technologyStop(l, r, s, i == 0, i == n - 1 && n > 1, tech, capacity));
				}
			}
			return out;
		}

		private RouteStop technologyStop(RawLine l, RawRoute r, RawStop s, boolean first, boolean last, Technology tech,
				int capacity) {
			String where = "line " + l.id() + ", route " + r.id() + ", stop " + s.stationId();
			Optional<String> alightingProfile = s.alightingProfile().isPresent() || first ? s.alightingProfile()
					: tech.alightingProfile();
			Optional<String> boardingProfile = s.boardingProfile().isPresent() || last ? s.boardingProfile()
					: tech.boardingProfile();
			Lazy<Double> a = new Lazy<>(() -> window(alightingProfile, "alighting", capacity, tech, where));
			Lazy<Double> b = new Lazy<>(() -> window(boardingProfile, "boarding", capacity, tech, where));
			Lazy<Double> coupling = new Lazy<>(() -> {
				if (tech.ropeCouplingSeconds().isEmpty()) {
					problem(where, "technology '" + tech.id() + "' gives no ropeCouplingSeconds");
					return 0.0;
				}
				return tech.ropeCouplingSeconds().getAsDouble();
			});

			double alightingClose = s.alightingClose().isPresent() ? s.alightingClose().getAsDouble()
					: first ? 0.0 : a.get();
			OptionalDouble boardingOpen = s.boardingOpen();
			OptionalDouble boardingClose = s.boardingClose();
			OptionalDouble rope = s.ropeCoupling();
			if (!last) {
				if (boardingOpen.isEmpty()) {
					boardingOpen = OptionalDouble.of(first ? 0.0 : a.get());
				}
				if (boardingClose.isEmpty()) {
					boardingClose = OptionalDouble.of(first ? b.get() : a.get() + b.get());
				}
				if (rope.isEmpty()) {
					rope = OptionalDouble.of(boardingClose.getAsDouble() + coupling.get());
				}
			}
			return new RouteStop(s.stationId(), alightingClose, boardingOpen, boardingClose, rope, alightingProfile,
					boardingProfile, s.sharingRule(), s.waitingAreaSquareMeters(), waitingAreaCapacity(l, r, s),
					s.walkInSeconds().orElse(RouteStop.DEFAULT_WALK_IN_SECONDS));
		}

		/**
		 * The waiting area capacity of the stop (design section 10.1): {@code auto} is the number of persons that fit on the
		 * area at {@code cablecar.autoAreaPerPersonSquareMeters} each (default 0.30 m², the LOS D bound of the analysis). {@code auto} without an area is a {@link Code#WAITING_AREA}
		 * problem.
		 */
		private OptionalInt waitingAreaCapacity(RawLine l, RawRoute r, RawStop s) {
			if (!s.autoWaitingAreaCapacity()) {
				return s.waitingAreaCapacity();
			}
			if (s.waitingAreaSquareMeters().isEmpty()) {
				problems.add(new ValidationProblem(Code.WAITING_AREA,
						"line " + l.id() + ", route " + r.id() + ", stop " + s.stationId(),
						"waitingAreaCapacity is auto, but the stop gives no waitingAreaSquareMeters"));
				return OptionalInt.empty();
			}
			return OptionalInt.of(FlesserLevelOfService.personsAtAreaLimit(s.waitingAreaSquareMeters().getAsDouble(),
					autoAreaPerPerson));
		}

		/** ceil(capacity x the largest duration of the profile). */
		private double window(Optional<String> profileId, String what, int capacity, Technology tech, String where) {
			if (profileId.isEmpty()) {
				problem(where, "no " + what + "Profile on the stop, and technology '" + tech.id() + "' gives none");
				return 0;
			}
			ProfileSpec profile = raw.profiles().stream().filter(p -> p.id().equals(profileId.get())).findFirst()
					.orElse(BUILT_IN_PROFILES.get(profileId.get()));
			if (profile == null) {
				problem(where, "unknown " + what + "Profile '" + profileId.get() + "'");
				return 0;
			}
			if (!profile.bounded()) {
				problem(where, what + "Profile '" + profile.id() + "' has no finite maximum, so no window follows from it");
				return 0;
			}
			return ceil(capacity * profile.supportMax());
		}

		/** The arrival offset of the last stop, relative to the arrival at the first, as the supply builder computes it. */
		private double lastArrival(RawLine l, RawRoute r, List<RouteStop> stops, List<Section> sections) {
			double arrival = 0;
			for (int i = 1; i < stops.size(); i++) {
				RouteStop previous = stops.get(i - 1);
				Section section = section(sections, previous.stationId(), stops.get(i).stationId());
				if (section == null) {
					problem("line " + l.id() + ", route " + r.id(), "no section between '" + previous.stationId()
							+ "' and '" + stops.get(i).stationId() + "'");
					return 0;
				}
				double close = previous.boardingClose().isPresent() ? previous.boardingClose().getAsDouble()
						: previous.alightingClose();
				arrival += previous.ropeCoupling().orElse(close) + section.travelTimeSeconds();
			}
			return arrival;
		}

		private static Section section(List<Section> sections, String a, String b) {
			for (Section s : sections) {
				if (s.fromStation().equals(a) && s.toStation().equals(b)
						|| s.fromStation().equals(b) && s.toStation().equals(a)) {
					return s;
				}
			}
			return null;
		}
	}
}
