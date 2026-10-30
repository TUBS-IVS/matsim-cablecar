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

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.GeoAnchor;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Geometry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;

/**
 * The content of a {@code cablecar.xml} file as it stands, before any technology fills in what the file leaves out.
 * It mirrors the lists of the specification; the lines, sections, routes and stops differ in that the operation
 * values (cabin type, headway, travel time, stop windows) are optional, because a technology may supply them.
 * Defaults of the v1 format, such as the rope coupling that follows the boarding close, are not applied here.
 *
 * @param geoAnchor geographic position of the coordinate origin, or {@code null} if the file gives none
 */
public record RawCablecarFile(GeoAnchor geoAnchor, List<CabinType> cabinTypes, List<ProfileSpec> profiles,
		List<SharingRule> sharingRules, List<Technology> technologies, List<Station> stations, List<RawLine> lines) {

	public RawCablecarFile {
		cabinTypes = List.copyOf(cabinTypes);
		profiles = List.copyOf(profiles);
		sharingRules = List.copyOf(sharingRules);
		technologies = List.copyOf(technologies);
		stations = List.copyOf(stations);
		lines = List.copyOf(lines);
	}

	/**
	 * A line.
	 *
	 * @param cabinType the cabin type id, if the file gives one
	 * @param technology the technology the line names, if any
	 * @param cabins the number of cabins on the rope, if the file gives it instead of a headway
	 */
	public record RawLine(String id, Optional<String> cabinType, Optional<String> technology, OptionalInt cabins,
			List<RawSection> sections, List<RawRoute> routes) {
		public RawLine {
			sections = List.copyOf(sections);
			routes = List.copyOf(routes);
		}
	}

	public record RawSection(String id, String fromStation, String toStation, OptionalDouble travelTimeSeconds,
			OptionalDouble distanceMeters, Optional<Geometry> geometry) {
	}

	public record RawRoute(String id, double firstDeparture, double lastDeparture, OptionalDouble headwaySeconds,
			List<RawStop> stops) {
		public RawRoute {
			stops = List.copyOf(stops);
		}
	}

	/**
	 * A stop as written; every window is absent unless the file gives it.
	 *
	 * @param waitingAreaCapacity the number of {@code waitingAreaCapacity}; empty if absent or {@code auto}
	 * @param autoWaitingAreaCapacity whether {@code waitingAreaCapacity} is {@code auto}
	 */
	public record RawStop(String stationId, OptionalDouble alightingClose, OptionalDouble boardingOpen,
			OptionalDouble boardingClose, OptionalDouble ropeCoupling, Optional<String> alightingProfile,
			Optional<String> boardingProfile, Optional<String> sharingRule, OptionalDouble waitingAreaSquareMeters,
			OptionalInt waitingAreaCapacity, boolean autoWaitingAreaCapacity, OptionalDouble walkInSeconds) {
	}
}
