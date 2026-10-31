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

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * The cable car specification of one scenario, as read from {@code cablecar.xml}. The records only hold data and
 * keep the order of the file. Semantic checks belong to the validator.
 *
 * @param geoAnchor geographic position of the coordinate origin, or {@code null} if the file gives none
 * @param technologies the technologies the file defines; empty for a file that defines none
 */
public record CablecarSpecification(GeoAnchor geoAnchor, List<CabinType> cabinTypes, List<ProfileSpec> profiles,
		List<SharingRule> sharingRules, List<Station> stations, List<Line> lines, List<Technology> technologies) {

	/** Key of the specification as a scenario element. */
	public static final String ELEMENT_NAME = "cablecarSpecification";

	/**
	 * Slack in seconds on every comparison of a service end with its close (K1). Sums of constant durations such as
	 * ten times 0.9 s carry rounding error of a few ulps, which must not refuse a service that fits on paper. The stop
	 * service, the cabin choice and the validator's budget checks share it, so it lives with the windows it applies to.
	 */
	public static final double END_TOLERANCE = 1e-9;

	public CablecarSpecification {
		cabinTypes = List.copyOf(cabinTypes);
		profiles = List.copyOf(profiles);
		sharingRules = List.copyOf(sharingRules);
		stations = List.copyOf(stations);
		lines = List.copyOf(lines);
		technologies = List.copyOf(technologies);
	}

	public Station station(String id) {
		return stations.stream().filter(s -> s.id().equals(id)).findFirst()
				.orElseThrow(() -> new NoSuchElementException("unknown station '" + id + "'"));
	}

	public ProfileSpec profile(String id) {
		return profiles.stream().filter(p -> p.id().equals(id)).findFirst()
				.orElseThrow(() -> new NoSuchElementException("unknown profile '" + id + "'"));
	}

	public SharingRule sharingRule(String id) {
		return sharingRules.stream().filter(r -> r.id().equals(id)).findFirst()
				.orElseThrow(() -> new NoSuchElementException("unknown sharing rule '" + id + "'"));
	}

	public CabinType cabinType(String id) {
		return cabinTypes.stream().filter(c -> c.id().equals(id)).findFirst()
				.orElseThrow(() -> new NoSuchElementException("unknown cabin type '" + id + "'"));
	}

	public record GeoAnchor(double lon, double lat) {
	}

	public record CabinType(String id, int capacity) {
	}

	/** Sharing rule of design section 5.7. */
	public record SharingRule(String id, int partySize, int aloneUpToQueue, int fullFromQueue) {
	}

	/**
	 * A station. {@code accessSeconds} and {@code egressSeconds} are the times to walk from the street into the station and
	 * out of it; they are added to the access and egress walks of every route that serves the station.
	 */
	public record Station(String id, String name, double x, double y, OptionalDouble z, double accessSeconds,
			double egressSeconds) {
	}

	/**
	 * A technology of the file (design section 7): the operation values a line takes over when the file leaves them out.
	 * Every value is optional; {@code basedOn} names the technology that supplies what this one leaves out.
	 */
	public record Technology(String id, Optional<String> basedOn, OptionalInt capacity, OptionalDouble headwaySeconds,
			OptionalDouble ropeSpeedMps, Optional<String> boardingProfile, Optional<String> alightingProfile,
			OptionalDouble ropeCouplingSeconds) {
	}

	/** A line; {@code technology} is the technology it names, if any. */
	public record Line(String id, String cabinTypeId, Optional<String> technology, List<Section> sections,
			List<Route> routes) {
		public Line {
			sections = List.copyOf(sections);
			routes = List.copyOf(routes);
		}
	}

	public record Section(String id, String fromStation, String toStation, double travelTimeSeconds,
			OptionalDouble distanceMeters, Optional<Geometry> geometry) {
	}

	public record Geometry(List<Vertex> vertices) {
		public Geometry {
			vertices = List.copyOf(vertices);
		}
	}

	public sealed interface Vertex permits StationVertex, PointVertex {
	}

	public record StationVertex(String stationId) implements Vertex {
	}

	public record PointVertex(double x, double y, OptionalDouble z, OptionalDouble supportHeight) implements Vertex {
	}

	public record Route(String id, double firstDeparture, double lastDeparture, double headwaySeconds,
			List<RouteStop> stops) {
		public Route {
			stops = List.copyOf(stops);
		}
	}

	/**
	 * A stop of a route. All offsets are seconds relative to the cabin's arrival at the station.
	 *
	 * @param waitingAreaSquareMeters area of this station and direction (design section 7.3)
	 * @param waitingAreaCapacity persons the waiting area holds; empty for no limit (design section 10.1). The
	 *        expansion has resolved {@code auto} into a number.
	 * @param walkInSeconds time from taking a free place in the waiting area to the earliest boarding start
	 */
	public record RouteStop(String stationId, double alightingClose, OptionalDouble boardingOpen,
			OptionalDouble boardingClose, OptionalDouble ropeCoupling, Optional<String> alightingProfile,
			Optional<String> boardingProfile, Optional<String> sharingRule, OptionalDouble waitingAreaSquareMeters,
			OptionalInt waitingAreaCapacity, double walkInSeconds) {

		/** The walk-in time of a stop that does not give one. */
		public static final double DEFAULT_WALK_IN_SECONDS = 10.0;

		/** A stop without a waiting area limit, as in v1. */
		public RouteStop(String stationId, double alightingClose, OptionalDouble boardingOpen,
				OptionalDouble boardingClose, OptionalDouble ropeCoupling, Optional<String> alightingProfile,
				Optional<String> boardingProfile, Optional<String> sharingRule, OptionalDouble waitingAreaSquareMeters) {
			this(stationId, alightingClose, boardingOpen, boardingClose, ropeCoupling, alightingProfile,
					boardingProfile, sharingRule, waitingAreaSquareMeters, OptionalInt.empty(), DEFAULT_WALK_IN_SECONDS);
		}
	}

	public sealed interface ProfileSpec permits Constant, Triangular, Gamma, LogNormal, Empirical {
		String id();

		double supportMin();

		double supportMax();

		/** Whether the support is finite, truncation applied. */
		default boolean bounded() {
			return !Double.isInfinite(supportMax()) && !Double.isInfinite(supportMin());
		}
	}

	public record Constant(String id, double value) implements ProfileSpec {
		@Override
		public double supportMin() {
			return value;
		}

		@Override
		public double supportMax() {
			return value;
		}
	}

	public record Triangular(String id, double min, double mode, double max, Optional<Truncation> truncation)
			implements ProfileSpec {
		@Override
		public double supportMin() {
			return truncation.map(t -> Math.max(min, t.min())).orElse(min);
		}

		@Override
		public double supportMax() {
			return truncation.map(t -> Math.min(max, t.max())).orElse(max);
		}
	}

	public record Gamma(String id, double shape, double scale, Optional<Truncation> truncation)
			implements ProfileSpec {
		@Override
		public double supportMin() {
			return truncation.map(t -> Math.max(0.0, t.min())).orElse(0.0);
		}

		@Override
		public double supportMax() {
			return truncation.map(Truncation::max).orElse(Double.POSITIVE_INFINITY);
		}
	}

	public record LogNormal(String id, double mu, double sigma, Optional<Truncation> truncation)
			implements ProfileSpec {
		@Override
		public double supportMin() {
			return truncation.map(t -> Math.max(0.0, t.min())).orElse(0.0);
		}

		@Override
		public double supportMax() {
			return truncation.map(Truncation::max).orElse(Double.POSITIVE_INFINITY);
		}
	}

	/** An empirical distribution; without points its support is {@code NaN}, which the validator reports. */
	public record Empirical(String id, List<CdfPoint> points, Optional<Truncation> truncation)
			implements ProfileSpec {
		public Empirical {
			points = List.copyOf(points);
		}

		@Override
		public double supportMin() {
			if (points.isEmpty()) {
				return Double.NaN;
			}
			double first = points.get(0).value();
			return truncation.map(t -> Math.max(first, t.min())).orElse(first);
		}

		@Override
		public double supportMax() {
			if (points.isEmpty()) {
				return Double.NaN;
			}
			double last = points.get(points.size() - 1).value();
			return truncation.map(t -> Math.min(last, t.max())).orElse(last);
		}
	}

	public record Truncation(double min, double max) {
	}

	public record CdfPoint(double value, double cumulativeProbability) {
	}
}
