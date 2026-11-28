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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Maps a cable car vehicle to its service: the departure time of its run plus a route template shared by all runs of
 * the route. The template holds the boarding and alighting windows relative to the departure time.
 */
public final class CablecarServiceIndex {

	/** One run of a cabin. */
	public record CablecarService(Id<Vehicle> vehicleId, double departureTime, RouteTemplate route) {
	}

	/** Everything the stop handler needs to know about a route; all offsets are relative to the MATSim departure time. */
	public record RouteTemplate(String lineId, String routeId, Id<TransitLine> transitLineId,
			Id<TransitRoute> transitRouteId, int capacity, List<StopTemplate> stops) {
		public RouteTemplate {
			stops = List.copyOf(stops);
		}
	}

	/**
	 * One stop of a route. The boarding offsets are empty at a stop without boarding.
	 *
	 * @param scheduledBoardingClose absolute time of the last scheduled close at this facility, or NaN without a boarding departure
	 * @param arrivalOffset arrival of the cabin
	 * @param alightingCloseOffset end of the alighting window
	 * @param waitingAreaCapacity persons the waiting area holds; empty for no limit (design section 10.1)
	 * @param walkInSeconds time from taking a free place in the waiting area to the earliest boarding start
	 */
	public record StopTemplate(int index, String stationId, String routeId, Id<TransitStopFacility> facilityId,
			double arrivalOffset, double alightingCloseOffset, OptionalDouble boardingOpenOffset,
			OptionalDouble boardingCloseOffset, double scheduledBoardingClose, Optional<ProfileSpec> alightingProfile,
			Optional<ProfileSpec> boardingProfile, Optional<SharingRule> sharingRule,
			OptionalDouble waitingAreaSquareMeters, OptionalInt waitingAreaCapacity, double walkInSeconds) {
	}

	private final Map<Id<Vehicle>, CablecarService> services;
	private final Map<Id<TransitStopFacility>, StopTemplate> stops;
	private final List<RouteTemplate> routes;
	private final double maxBoardingWindow;

	private CablecarServiceIndex(Map<Id<Vehicle>, CablecarService> services,
			Map<Id<TransitStopFacility>, StopTemplate> stops, List<RouteTemplate> routes, double maxBoardingWindow) {
		this.services = services;
		this.stops = stops;
		this.routes = routes;
		this.maxBoardingWindow = maxBoardingWindow;
	}

	/** Builds the index from the specification and the schedule the supply builder has filled. */
	public static CablecarServiceIndex build(CablecarSpecification spec, TransitSchedule schedule) {
		Map<Id<Vehicle>, CablecarService> services = new HashMap<>();
		Map<Id<TransitStopFacility>, StopTemplate> stops = new HashMap<>();
		List<RouteTemplate> routes = new ArrayList<>();
		double maxWindow = 0;

		for (Line line : spec.lines()) {
			int capacity = spec.cabinType(line.cabinTypeId()).capacity();
			TransitLine transitLine = schedule.getTransitLines().get(CablecarIds.line(line.id()));
			if (transitLine == null) {
				throw new IllegalStateException("schedule has no transit line " + CablecarIds.line(line.id()));
			}
			for (Route route : line.routes()) {
				TransitRoute transitRoute = transitLine.getRoutes().get(CablecarIds.route(route.id()));
				if (transitRoute == null) {
					throw new IllegalStateException("schedule has no transit route " + CablecarIds.route(route.id()));
				}
				double lastDeparture = transitRoute.getDepartures().values().stream()
						.mapToDouble(Departure::getDepartureTime).max().orElse(Double.NaN);
				List<StopTemplate> stopTemplates = new ArrayList<>();
				for (int i = 0; i < route.stops().size(); i++) {
					RouteStop stop = route.stops().get(i);
					TransitRouteStop scheduled = transitRoute.getStops().get(i);
					double arrival = scheduled.getArrivalOffset().orElse(0);
					OptionalDouble open = stop.boardingOpen().isPresent()
							? OptionalDouble.of(arrival + stop.boardingOpen().getAsDouble()) : OptionalDouble.empty();
					OptionalDouble close = stop.boardingClose().isPresent()
							? OptionalDouble.of(arrival + stop.boardingClose().getAsDouble()) : OptionalDouble.empty();
					if (open.isPresent() && close.isPresent()) {
						maxWindow = Math.max(maxWindow, close.getAsDouble() - open.getAsDouble());
					}
					StopTemplate template = new StopTemplate(i, stop.stationId(), route.id(),
							scheduled.getStopFacility().getId(), arrival, arrival + stop.alightingClose(), open, close,
							close.isPresent() ? lastDeparture + scheduled.getDepartureOffset().seconds() : Double.NaN,
							stop.alightingProfile().map(spec::profile), stop.boardingProfile().map(spec::profile),
							stop.sharingRule().map(spec::sharingRule), stop.waitingAreaSquareMeters(),
							stop.waitingAreaCapacity(), stop.walkInSeconds());
					stopTemplates.add(template);
					stops.put(template.facilityId(), template);
				}
				RouteTemplate template = new RouteTemplate(line.id(), route.id(), transitLine.getId(),
						transitRoute.getId(), capacity, stopTemplates);
				routes.add(template);
				for (Departure d : transitRoute.getDepartures().values()) {
					services.put(d.getVehicleId(), new CablecarService(d.getVehicleId(), d.getDepartureTime(), template));
				}
			}
		}
		return new CablecarServiceIndex(services, stops, routes, maxWindow);
	}

	public Optional<CablecarService> forVehicle(Id<Vehicle> vehicleId) {
		return Optional.ofNullable(services.get(vehicleId));
	}

	public boolean isCablecarVehicle(Id<Vehicle> vehicleId) {
		return services.containsKey(vehicleId);
	}

	public Optional<StopTemplate> stopFor(Id<TransitStopFacility> facilityId) {
		return Optional.ofNullable(stops.get(facilityId));
	}

	public Collection<RouteTemplate> routes() {
		return routes;
	}

	/** The longest boarding window (close minus open) over all stops, in seconds. */
	public double maxBoardingWindow() {
		return maxBoardingWindow;
	}
}
