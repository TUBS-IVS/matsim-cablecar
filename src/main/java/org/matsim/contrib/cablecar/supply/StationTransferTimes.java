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

package org.matsim.contrib.cablecar.supply;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.Config;
import org.matsim.core.config.groups.RoutingConfigGroup.TeleportedModeParams;
import org.matsim.core.utils.geometry.CoordUtils;
import org.matsim.pt.transitSchedule.api.MinimalTransferTimes;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * Writes the minimal transfer times that carry the station access and egress times into Raptor's transfers (design
 * section 6.2). Raptor gives transfers no access or egress time of a facility, and an explicit pair replaces the time
 * Raptor would compute, so every pair holds the walk as Raptor computes it plus the station times:
 * <ul>
 * <li>walk = max(beeline &times; beeline factor / walk speed, {@code transitRouter.additionalTransferTime}), with the
 * speed and factor of the first of {@code transit_walk}, {@code non_network_walk} and {@code walk}, as Raptor takes them;</li>
 * <li>into a station: walk + access; out of a station: walk + egress; between two stations: both;</li>
 * <li>between different lines at one station: walk + the longer of access and egress;</li>
 * <li>no pair between two facilities of one line at one station (Raptor drops these transfers anyway).</li>
 * </ul>
 * Pairs are written for every cable car facility of a station with a positive time, to and from every facility served
 * by a route within {@code transitRouter.maxBeelineWalkConnectionDistance}. There is never a same-stop pair (Raptor
 * would use it as a fallback for other transfers) and never a pair with an unserved facility (Raptor's data preparation
 * fails on it). Stations whose times are both 0 get no pairs of their own, so the defaults keep v1's transfers.
 */
public final class StationTransferTimes {

	private static final Logger LOG = LogManager.getLogger(StationTransferTimes.class);

	/** Raptor's walk modes in the order in which {@code RaptorUtils.createStaticConfig} looks them up. */
	private static final List<String> WALK_MODES = List.of(TransportMode.transit_walk, TransportMode.non_network_walk,
			TransportMode.walk);

	private StationTransferTimes() {
	}

	private record Place(Station station, String lineId) {
		boolean timed() {
			return station.accessSeconds() > 0 || station.egressSeconds() > 0;
		}
	}

	/** Adds the pairs to {@code scenario.getTransitSchedule().getMinimalTransferTimes()}; the supply must already be built. */
	public static void add(Scenario scenario, CablecarSpecification spec) {
		Map<Id<TransitStopFacility>, Place> cablecar = new LinkedHashMap<>();
		for (Line line : spec.lines()) {
			for (Route route : line.routes()) {
				for (RouteStop stop : route.stops()) {
					cablecar.put(CablecarIds.facility(route.id(), stop.stationId()),
							new Place(spec.station(stop.stationId()), line.id()));
				}
			}
		}
		if (cablecar.values().stream().noneMatch(Place::timed)) {
			return;
		}

		Config config = scenario.getConfig();
		TransitSchedule schedule = scenario.getTransitSchedule();
		TeleportedModeParams walkParams = walkParams(config);
		double walkSpeed = walkParams.getTeleportedModeSpeed() / walkParams.getBeelineDistanceFactor();
		double floor = config.transitRouter().getAdditionalTransferTime();
		double radius = config.transitRouter().getMaxBeelineWalkConnectionDistance();
		Set<TransitStopFacility> served = servedFacilities(schedule);
		MinimalTransferTimes mtt = schedule.getMinimalTransferTimes();

		int stations = 0;
		Set<String> written = new LinkedHashSet<>();
		for (Map.Entry<Id<TransitStopFacility>, Place> entry : cablecar.entrySet()) {
			Place here = entry.getValue();
			TransitStopFacility facility = schedule.getFacilities().get(entry.getKey());
			if (!here.timed() || !served.contains(facility)) {
				continue;
			}
			stations++;
			Station station = here.station();
			for (TransitStopFacility other : served) {
				if (other == facility) {
					continue;
				}
				if (written.contains(facility.getId() + ">" + other.getId())) {
					// a pair between two timed stations, or two lines of one station, is written from its first end only
					continue;
				}
				double beeline = CoordUtils.calcEuclideanDistance(facility.getCoord(), other.getCoord());
				if (beeline > radius) {
					continue;
				}
				double walk = Math.max(beeline / walkSpeed, floor);
				Place there = cablecar.get(other.getId());
				double into;
				double outOf;
				if (there == null) {
					into = walk + station.accessSeconds();
					outOf = walk + station.egressSeconds();
				} else if (there.station().id().equals(station.id())) {
					if (there.lineId().equals(here.lineId())) {
						continue;
					}
					into = walk + Math.max(station.accessSeconds(), station.egressSeconds());
					outOf = into;
				} else {
					into = walk + there.station().egressSeconds() + station.accessSeconds();
					outOf = walk + station.egressSeconds() + there.station().accessSeconds();
				}
				mtt.set(other.getId(), facility.getId(), into);
				mtt.set(facility.getId(), other.getId(), outOf);
				written.add(other.getId() + ">" + facility.getId());
				written.add(facility.getId() + ">" + other.getId());
			}
		}
		LOG.info("station transfer times: {} minimal transfer time pairs for {} cable car facilities with station times",
				written.size(), stations);
	}

	private static TeleportedModeParams walkParams(Config config) {
		Map<String, TeleportedModeParams> params = config.routing().getTeleportedModeParams();
		for (String mode : WALK_MODES) {
			TeleportedModeParams p = params.get(mode);
			if (p != null) {
				if (p.getTeleportedModeSpeed() == null || p.getBeelineDistanceFactor() == null) {
					throw new IllegalStateException("the teleported mode params of " + mode
							+ " need a speed and a beeline distance factor for the station transfer times");
				}
				return p;
			}
		}
		throw new IllegalStateException("station transfer times need teleported mode params for one of " + WALK_MODES
				+ ", as SwissRailRaptor does");
	}

	private static Set<TransitStopFacility> servedFacilities(TransitSchedule schedule) {
		Set<TransitStopFacility> served = new LinkedHashSet<>();
		for (TransitLine line : schedule.getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (TransitRouteStop stop : route.getStops()) {
					served.add(stop.getStopFacility());
				}
			}
		}
		return served;
	}
}
