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

package org.matsim.contrib.cablecar.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.RouteTemplate;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.utils.geometry.CoordUtils;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * The boarding stops of the cable car and, for each, the transit stops within the walk radius that another line serves
 * (design sections 5 and 9). Found once per run from the schedule.
 */
public final class FeederStops {

	/** A transit stop facility within the radius of a boarding stop, with its beeline distance from the station, m. */
	public record FeederStop(Id<TransitStopFacility> facilityId, double distance) {
	}

	/** A stop with a boarding window, with its feeder stops by distance, then id. */
	public record BoardingStop(RouteTemplate route, StopTemplate stop, List<FeederStop> feederStops) {
		public BoardingStop {
			feederStops = List.copyOf(feederStops);
		}
	}

	private final double radius;
	private final List<BoardingStop> boardingStops;
	private final Set<Id<TransitStopFacility>> feederFacilities;

	private FeederStops(double radius, List<BoardingStop> boardingStops) {
		this.radius = radius;
		this.boardingStops = List.copyOf(boardingStops);
		Set<Id<TransitStopFacility>> ids = new HashSet<>();
		for (BoardingStop boardingStop : boardingStops) {
			boardingStop.feederStops().forEach(f -> ids.add(f.facilityId()));
		}
		this.feederFacilities = ids;
	}

	/** One pass over the schedule; a feeder stop is at most {@code radius} metres from the station and served by another line. */
	public static FeederStops find(TransitSchedule schedule, CablecarServiceIndex index, double radius) {
		Map<TransitStopFacility, Set<Id<TransitLine>>> servedBy = new LinkedHashMap<>();
		for (TransitLine line : schedule.getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (TransitRouteStop stop : route.getStops()) {
					servedBy.computeIfAbsent(stop.getStopFacility(), f -> new HashSet<>()).add(line.getId());
				}
			}
		}

		Comparator<FeederStop> order = Comparator.comparingDouble(FeederStop::distance)
				.thenComparing(f -> f.facilityId().toString());
		List<BoardingStop> result = new ArrayList<>();
		for (RouteTemplate route : index.routes()) {
			for (StopTemplate stop : route.stops()) {
				if (stop.boardingOpenOffset().isEmpty()) {
					continue;
				}
				TransitStopFacility station = schedule.getFacilities().get(stop.facilityId());
				Objects.requireNonNull(station, () -> "boarding stop facility " + stop.facilityId() + " is not in the transit schedule");
				List<FeederStop> feeders = new ArrayList<>();
				for (Map.Entry<TransitStopFacility, Set<Id<TransitLine>>> served : servedBy.entrySet()) {
					Set<Id<TransitLine>> lines = served.getValue();
					if (lines.size() == 1 && lines.contains(route.transitLineId())) {
						continue;
					}
					double distance = CoordUtils.calcEuclideanDistance(station.getCoord(), served.getKey().getCoord());
					if (distance <= radius) {
						feeders.add(new FeederStop(served.getKey().getId(), distance));
					}
				}
				feeders.sort(order);
				result.add(new BoardingStop(route, stop, feeders));
			}
		}
		return new FeederStops(radius, result);
	}

	/** The transfer radius in metres, inclusive. */
	public double radius() {
		return radius;
	}

	/** In the order of {@code index.routes()} and their stops. */
	public List<BoardingStop> boardingStops() {
		return boardingStops;
	}

	/** Whether the facility is a feeder stop of any boarding stop. */
	public boolean isFeederStop(Id<TransitStopFacility> facilityId) {
		return feederFacilities.contains(facilityId);
	}
}
