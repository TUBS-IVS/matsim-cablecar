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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CdfPoint;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Constant;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Empirical;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Gamma;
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
import org.matsim.core.utils.collections.Tuple;
import org.matsim.core.utils.io.MatsimXmlWriter;

/**
 * Writes a {@link CablecarSpecification} as {@code cablecar.xml} of version 1, with the DOCTYPE of
 * {@value CablecarReaderXMLv1#DTD}. Numbers are printed with
 * {@link Double#toString(double)} and times as hh:mm:ss, so that reading the file gives an equal specification.
 * Technologies and the technology of a line are written only when present, so a v1 specification gives a v1 file.
 */
public final class CablecarWriterXMLv1 extends MatsimXmlWriter {

	private final CablecarSpecification spec;

	private CablecarWriterXMLv1(CablecarSpecification spec) {
		this.spec = spec;
	}

	public static void write(CablecarSpecification spec, String filename) {
		new CablecarWriterXMLv1(spec).writeFile(filename);
	}

	private void writeFile(String filename) {
		openFile(filename);
		try {
			writeXmlHead();
			writeDoctype(CablecarReaderXMLv1.CABLECAR, CablecarReaderXMLv1.DTD);
			writeStartTag(CablecarReaderXMLv1.CABLECAR, List.of());
			if (spec.geoAnchor() != null) {
				writeStartTag(CablecarReaderXMLv1.GEO_ANCHOR, attrs(num("lon", spec.geoAnchor().lon()),
						num("lat", spec.geoAnchor().lat())), true);
			}
			for (CabinType c : spec.cabinTypes()) {
				writeStartTag(CablecarReaderXMLv1.CABIN_TYPE,
						attrs(createTuple("id", c.id()), createTuple("capacity", c.capacity())), true);
			}
			spec.profiles().forEach(this::writeProfile);
			for (SharingRule r : spec.sharingRules()) {
				writeStartTag(CablecarReaderXMLv1.SHARING_RULE,
						attrs(createTuple("id", r.id()), createTuple("partySize", r.partySize()),
								createTuple("aloneUpToQueue", r.aloneUpToQueue()),
								createTuple("fullFromQueue", r.fullFromQueue())),
						true);
			}
			spec.technologies().forEach(this::writeTechnology);
			spec.stations().forEach(this::writeStation);
			spec.lines().forEach(this::writeLine);
			writeEndTag(CablecarReaderXMLv1.CABLECAR);
		} finally {
			close();
		}
	}

	private void writeTechnology(Technology t) {
		List<Tuple<String, String>> a = attrs(createTuple("id", t.id()));
		t.basedOn().ifPresent(b -> a.add(createTuple("basedOn", b)));
		t.capacity().ifPresent(c -> a.add(createTuple("capacity", c)));
		optional(a, "headwaySeconds", t.headwaySeconds());
		optional(a, "ropeSpeedMps", t.ropeSpeedMps());
		t.boardingProfile().ifPresent(p -> a.add(createTuple("boardingProfile", p)));
		t.alightingProfile().ifPresent(p -> a.add(createTuple("alightingProfile", p)));
		optional(a, "ropeCouplingSeconds", t.ropeCouplingSeconds());
		writeStartTag(CablecarReaderXMLv1.TECHNOLOGY, a, true);
	}

	private void writeStation(Station s) {
		List<Tuple<String, String>> a = attrs(createTuple("id", s.id()), createTuple("name", s.name()),
				num("x", s.x()), num("y", s.y()));
		s.z().ifPresent(z -> a.add(num("z", z)));
		if (s.accessSeconds() != 0.0) {
			a.add(num("accessSeconds", s.accessSeconds()));
		}
		if (s.egressSeconds() != s.accessSeconds()) {
			a.add(num("egressSeconds", s.egressSeconds()));
		}
		writeStartTag(CablecarReaderXMLv1.STATION, a, true);
	}

	private void writeProfile(ProfileSpec p) {
		List<Tuple<String, String>> a = attrs(createTuple("id", p.id()));
		List<CdfPoint> points = List.of();
		Optional<Truncation> truncation = Optional.empty();
		switch (p) {
			case Constant c -> {
				a.add(createTuple("type", "constant"));
				a.add(num("value", c.value()));
			}
			case Triangular t -> {
				a.add(createTuple("type", "triangular"));
				a.add(num("min", t.min()));
				a.add(num("mode", t.mode()));
				a.add(num("max", t.max()));
				truncation = t.truncation();
			}
			case Gamma g -> {
				a.add(createTuple("type", "gamma"));
				a.add(num("shape", g.shape()));
				a.add(num("scale", g.scale()));
				truncation = g.truncation();
			}
			case LogNormal l -> {
				a.add(createTuple("type", "lognormal"));
				a.add(num("mu", l.mu()));
				a.add(num("sigma", l.sigma()));
				truncation = l.truncation();
			}
			case Empirical e -> {
				a.add(createTuple("type", "empirical"));
				points = e.points();
				truncation = e.truncation();
			}
		}
		truncation.ifPresent(t -> {
			a.add(num("truncMin", t.min()));
			a.add(num("truncMax", t.max()));
		});
		if (points.isEmpty()) {
			writeStartTag(CablecarReaderXMLv1.PROFILE, a, true);
		} else {
			writeStartTag(CablecarReaderXMLv1.PROFILE, a);
			for (CdfPoint point : points) {
				writeStartTag(CablecarReaderXMLv1.POINT, attrs(num("value", point.value()),
						num("cumulativeProbability", point.cumulativeProbability())), true);
			}
			writeEndTag(CablecarReaderXMLv1.PROFILE);
		}
	}

	private void writeLine(Line line) {
		List<Tuple<String, String>> a = attrs(createTuple("id", line.id()), createTuple("cabinType", line.cabinTypeId()));
		line.technology().ifPresent(t -> a.add(createTuple("technology", t)));
		writeStartTag(CablecarReaderXMLv1.LINE, a);
		line.sections().forEach(this::writeSection);
		line.routes().forEach(this::writeRoute);
		writeEndTag(CablecarReaderXMLv1.LINE);
	}

	private void writeSection(Section s) {
		List<Tuple<String, String>> a = attrs(createTuple("id", s.id()), createTuple("from", s.fromStation()),
				createTuple("to", s.toStation()), num("travelTimeSeconds", s.travelTimeSeconds()));
		s.distanceMeters().ifPresent(d -> a.add(num("distanceMeters", d)));
		if (s.geometry().isEmpty()) {
			writeStartTag(CablecarReaderXMLv1.SECTION, a, true);
			return;
		}
		writeStartTag(CablecarReaderXMLv1.SECTION, a);
		writeStartTag(CablecarReaderXMLv1.GEOMETRY, List.of());
		for (Vertex v : s.geometry().get().vertices()) {
			switch (v) {
				case StationVertex sv ->
					writeStartTag(CablecarReaderXMLv1.VERTEX, attrs(createTuple("station", sv.stationId())), true);
				case PointVertex pv -> {
					List<Tuple<String, String>> va = attrs(num("x", pv.x()), num("y", pv.y()));
					pv.z().ifPresent(z -> va.add(num("z", z)));
					if (pv.supportHeight().isPresent()) {
						writeStartTag(CablecarReaderXMLv1.VERTEX, va);
						writeStartTag(CablecarReaderXMLv1.SUPPORT, attrs(num("height", pv.supportHeight().getAsDouble())),
								true);
						writeEndTag(CablecarReaderXMLv1.VERTEX);
					} else {
						writeStartTag(CablecarReaderXMLv1.VERTEX, va, true);
					}
				}
			}
		}
		writeEndTag(CablecarReaderXMLv1.GEOMETRY);
		writeEndTag(CablecarReaderXMLv1.SECTION);
	}

	private void writeRoute(Route r) {
		writeStartTag(CablecarReaderXMLv1.ROUTE,
				attrs(createTuple("id", r.id()), createTimeTuple("firstDeparture", r.firstDeparture()),
						createTimeTuple("lastDeparture", r.lastDeparture()), num("headwaySeconds", r.headwaySeconds())));
		for (RouteStop s : r.stops()) {
			List<Tuple<String, String>> a = attrs(createTuple("station", s.stationId()));
			if (Double.compare(s.alightingClose(), 0.0) != 0) {
				a.add(num("alightingClose", s.alightingClose()));
			}
			optional(a, "boardingOpen", s.boardingOpen());
			optional(a, "boardingClose", s.boardingClose());
			optional(a, "ropeCoupling", s.ropeCoupling());
			s.alightingProfile().ifPresent(p -> a.add(createTuple("alightingProfile", p)));
			s.boardingProfile().ifPresent(p -> a.add(createTuple("boardingProfile", p)));
			s.sharingRule().ifPresent(p -> a.add(createTuple("sharingRule", p)));
			optional(a, "waitingAreaSquareMeters", s.waitingAreaSquareMeters());
			s.waitingAreaCapacity().ifPresent(c -> a.add(createTuple("waitingAreaCapacity", c)));
			if (Double.compare(s.walkInSeconds(), RouteStop.DEFAULT_WALK_IN_SECONDS) != 0) {
				a.add(num("walkInSeconds", s.walkInSeconds()));
			}
			writeStartTag(CablecarReaderXMLv1.STOP, a, true);
		}
		writeEndTag(CablecarReaderXMLv1.ROUTE);
	}

	private static void optional(List<Tuple<String, String>> attributes, String name, OptionalDouble value) {
		value.ifPresent(v -> attributes.add(num(name, v)));
	}

	private static Tuple<String, String> num(String name, double value) {
		return createTuple(name, Double.toString(value));
	}

	@SafeVarargs
	private static List<Tuple<String, String>> attrs(Tuple<String, String>... tuples) {
		return new ArrayList<>(List.of(tuples));
	}
}
