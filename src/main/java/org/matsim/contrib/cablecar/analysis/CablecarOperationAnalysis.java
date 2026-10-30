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

package org.matsim.contrib.cablecar.analysis;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.inject.Inject;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEventHandler;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.CablecarService;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.RouteTemplate;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleDepartsAtFacilityEventHandler;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Turns the live event stream of one iteration into the operation of the cable car routes (design section 5): the
 * cabin runs with their cabin-km and cabin-hours, the close reasons and the mean occupancy of every stop facility, and
 * the passengers on every section in every clock hour. It only observes. State is cleared by {@link #startIteration},
 * not by {@code reset}. Events of vehicles that are not cable car cabins, and events at a facility outside the cabin's
 * route, are ignored.
 *
 * <p>Section k of a route runs from stop k to stop k + 1. Its length is that of the network link
 * {@code CablecarIds.link(routeId, k + 1)}, which the supply builder sets to the section's distance. A cabin's arrival
 * at stop k + 1 after its last departure at stop k adds this length to the cabin-km. A cabin run is a cabin with at
 * least one departure, and its cabin-hours are the last arrival after the first departure minus the first departure. The
 * section loads and the close reasons come from the {@link CablecarStopVisitClosedEvent}s. Their occupancy counts the
 * companions of a sample below 100 % (§11.2), so the loads, the mean occupancy and the free seats have full scale.
 */
public final class CablecarOperationAnalysis implements VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, CablecarStopVisitClosedEventHandler {

	private static final double SECONDS_PER_HOUR = 3600.0;
	/** Marks a cabin that is not on its way between two stops: it has arrived at the stop its last departure led to. */
	private static final int NO_STOP = -1;

	/**
	 * The operation of one iteration. Routes come in the order of the service index, facilities by route and stop, section
	 * hours by route, section and hour.
	 */
	public record Result(List<RouteOperation> routes, List<FacilityOperation> facilities, List<SectionHour> sectionHours) {
	}

	/**
	 * The operation of one route.
	 *
	 * @param capacity seats of a cabin
	 * @param nominalCapacityPerHour 3600 / headway × capacity, persons per hour and direction
	 * @param cabinRuns cabins with at least one departure
	 * @param cabinKm sum of the lengths of the sections that the cabins traversed
	 * @param cabinHours sum over the cabin runs of the last arrival after the first departure minus the first departure
	 */
	public record RouteOperation(String lineId, String routeId, int capacity, double nominalCapacityPerHour,
			int cabinRuns, double cabinKm, double cabinHours) {
	}

	/**
	 * The cabin visits at one stop facility, that is one station and direction.
	 *
	 * @param visits closed visits
	 * @param visitsByReason an {@link EnumMap} with every {@link CloseReason}, zeros included
	 * @param leftWithFreeSeatsWhileWaiting visits that closed with someone waiting and a seat free
	 * @param meanOccupancyAtDeparture mean passengers on board when the visits closed; NaN at a facility without
	 *            boarding and at one without visits
	 */
	public record FacilityOperation(String lineId, String routeId, String stationId, Id<TransitStopFacility> facilityId,
			int visits, Map<CloseReason, Integer> visitsByReason, int leftWithFreeSeatsWhileWaiting,
			double meanOccupancyAtDeparture) {
	}

	/**
	 * The load of one section of a route in one clock hour. The section runs in the direction of the route, from
	 * {@code fromStation} to {@code toStation}; its id is that of the specification's section that joins the two
	 * stations in either direction. The visits are those that closed at the start stop of the section.
	 *
	 * @param hour clock hour of the visit, {@code floor(time / 3600)}
	 * @param passengers sum of the occupancy of the visits
	 * @param cabinRuns number of the visits
	 * @param seats visits × cabin capacity
	 * @param capacity nominal capacity of the route per hour
	 */
	public record SectionHour(String lineId, String routeId, String sectionId, String fromStation, String toStation,
			int hour, int passengers, int cabinRuns, int seats, double capacity) {
	}

	private final CablecarServiceIndex index;
	private final List<RouteState> routes = new ArrayList<>();
	private final Map<Id<TransitStopFacility>, FacilityState> facilities = new HashMap<>();

	@Inject
	public CablecarOperationAnalysis(CablecarServiceIndex index, CablecarSpecification spec, Network network) {
		this.index = index;
		for (RouteTemplate template : index.routes()) {
			RouteState route = new RouteState(template, spec, network);
			routes.add(route);
			for (FacilityState facility : route.facilities) {
				facilities.put(facility.stop.facilityId(), facility);
			}
		}
	}

	/** Clears all state; the events of the iteration follow. */
	public void startIteration(int iteration) {
		routes.forEach(RouteState::clear);
	}

	/** The operation of the events since {@link #startIteration}. It does not change the state. */
	public Result finish() {
		List<RouteOperation> operations = new ArrayList<>();
		List<FacilityOperation> facilityOperations = new ArrayList<>();
		List<SectionHour> sectionHours = new ArrayList<>();
		for (RouteState route : routes) {
			operations.add(route.operation());
			for (FacilityState facility : route.facilities) {
				facilityOperations.add(facility.operation());
			}
			sectionHours.addAll(route.sectionHours());
		}
		return new Result(operations, facilityOperations, sectionHours);
	}

	// --- events --------------------------------------------------------------------------------------------------

	@Override
	public void handleEvent(VehicleDepartsAtFacilityEvent event) {
		FacilityState at = facilityOf(event.getVehicleId(), event.getFacilityId());
		if (at == null) {
			return;
		}
		Cabin cabin = at.route.cabins.computeIfAbsent(event.getVehicleId(), v -> new Cabin(event.getTime()));
		cabin.nextStop = at.stop.index() + 1;
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		FacilityState at = facilityOf(event.getVehicleId(), event.getFacilityId());
		Cabin cabin = at == null ? null : at.route.cabins.get(event.getVehicleId());
		if (cabin == null) {
			return; // not a cabin of this route, or one that has not departed yet
		}
		cabin.lastArrival = event.getTime();
		if (at.stop.index() == cabin.nextStop) {
			at.route.cabinMeters += at.route.sections.get(cabin.nextStop - 1).lengthMeters;
			cabin.nextStop = NO_STOP;
		}
	}

	@Override
	public void handleEvent(CablecarStopVisitClosedEvent event) {
		FacilityState at = facilityOf(event.getVehicleId(), event.getStopId());
		if (at == null) {
			return;
		}
		at.add(event);
		if (at.stop.index() < at.route.sections.size()) {
			at.route.sections.get(at.stop.index()).add(hourOf(event.getTime()), event.getOccupancy());
		}
	}

	// --- internals ---------------------------------------------------------------------------------------------

	/** The facility if the vehicle is a cabin of the route that has this stop, otherwise {@code null}. */
	private FacilityState facilityOf(Id<Vehicle> vehicle, Id<TransitStopFacility> facility) {
		FacilityState state = facilities.get(facility);
		CablecarService service = state == null ? null : index.forVehicle(vehicle).orElse(null);
		return service != null && service.route().routeId().equals(state.route.template.routeId()) ? state : null;
	}

	/** Clock hour h covers [3600·h, 3600·h + 3600) s. */
	private static int hourOf(double time) {
		return (int) Math.floor(time / SECONDS_PER_HOUR);
	}

	/** The section of a line that joins two stations, in either direction. */
	private static Section section(Line line, String a, String b) {
		return line.sections().stream()
				.filter(s -> s.fromStation().equals(a) && s.toStation().equals(b)
						|| s.fromStation().equals(b) && s.toStation().equals(a))
				.findFirst()
				.orElseThrow(() -> new IllegalStateException("line " + line.id() + " has no section between " + a + " and " + b));
	}

	/** A cabin that has departed at least once. */
	private static final class Cabin {
		final double firstDeparture;
		/** The last arrival after the first departure; {@code NaN} if there was none. */
		double lastArrival = Double.NaN;
		/** The stop that the cabin reaches from its last departure and has not reached yet, or {@code NO_STOP}. */
		int nextStop = NO_STOP;

		Cabin(double firstDeparture) {
			this.firstDeparture = firstDeparture;
		}
	}

	/** The passengers and visits of one section in one clock hour. */
	private static final class Load {
		int passengers;
		int visits;
	}

	/** Section k of a route, from stop k to stop k + 1, with its loads by clock hour. */
	private static final class SectionState {
		final String id;
		final String fromStation;
		final String toStation;
		final double lengthMeters;
		final TreeMap<Integer, Load> loads = new TreeMap<>();

		SectionState(String id, String fromStation, String toStation, double lengthMeters) {
			this.id = id;
			this.fromStation = fromStation;
			this.toStation = toStation;
			this.lengthMeters = lengthMeters;
		}

		void add(int hour, int occupancy) {
			Load load = loads.computeIfAbsent(hour, h -> new Load());
			load.passengers += occupancy;
			load.visits++;
		}
	}

	/** Everything about one stop facility. */
	private static final class FacilityState {
		final RouteState route;
		final StopTemplate stop;
		final EnumMap<CloseReason, Integer> visitsByReason = new EnumMap<>(CloseReason.class);
		int visits;
		int leftWithFreeSeatsWhileWaiting;
		long occupancySum;

		FacilityState(RouteState route, StopTemplate stop) {
			this.route = route;
			this.stop = stop;
			clear();
		}

		void clear() {
			visits = 0;
			leftWithFreeSeatsWhileWaiting = 0;
			occupancySum = 0;
			for (CloseReason reason : CloseReason.values()) {
				visitsByReason.put(reason, 0);
			}
		}

		void add(CablecarStopVisitClosedEvent event) {
			visits++;
			visitsByReason.merge(event.getReason(), 1, Integer::sum);
			if (event.getStillWaiting() > 0 && event.getOccupancy() < route.template.capacity()) {
				leftWithFreeSeatsWhileWaiting++;
			}
			occupancySum += event.getOccupancy();
		}

		FacilityOperation operation() {
			boolean boards = stop.boardingOpenOffset().isPresent();
			double mean = boards && visits > 0 ? (double) occupancySum / visits : Double.NaN;
			return new FacilityOperation(route.template.lineId(), route.template.routeId(), stop.stationId(),
					stop.facilityId(), visits, new EnumMap<>(visitsByReason), leftWithFreeSeatsWhileWaiting, mean);
		}
	}

	/** Everything about one route: its facilities, its sections and the cabins that departed. */
	private static final class RouteState {
		final RouteTemplate template;
		final double nominalCapacityPerHour;
		final List<FacilityState> facilities = new ArrayList<>();
		/** Section k joins stop k and stop k + 1. */
		final List<SectionState> sections = new ArrayList<>();
		/** In the order of their first departure, so that the sums do not depend on hashing. */
		final Map<Id<Vehicle>, Cabin> cabins = new LinkedHashMap<>();
		double cabinMeters;

		RouteState(RouteTemplate template, CablecarSpecification spec, Network network) {
			this.template = template;
			Line line = spec.lines().stream().filter(l -> l.id().equals(template.lineId())).findFirst().orElseThrow();
			Route route = line.routes().stream().filter(r -> r.id().equals(template.routeId())).findFirst().orElseThrow();
			this.nominalCapacityPerHour = SECONDS_PER_HOUR / route.headwaySeconds() * template.capacity();
			List<StopTemplate> stops = template.stops();
			for (StopTemplate stop : stops) {
				facilities.add(new FacilityState(this, stop));
			}
			for (int k = 0; k + 1 < stops.size(); k++) {
				String from = stops.get(k).stationId();
				String to = stops.get(k + 1).stationId();
				Id<Link> linkId = CablecarIds.link(template.routeId(), k + 1);
				Link link = network.getLinks().get(linkId);
				if (link == null) {
					throw new IllegalStateException("network has no link " + linkId + " for the section from " + from + " to "
							+ to + " of route " + template.routeId());
				}
				sections.add(new SectionState(section(line, from, to).id(), from, to, link.getLength()));
			}
		}

		void clear() {
			cabins.clear();
			cabinMeters = 0;
			facilities.forEach(FacilityState::clear);
			sections.forEach(s -> s.loads.clear());
		}

		RouteOperation operation() {
			double seconds = 0;
			for (Cabin cabin : cabins.values()) {
				if (!Double.isNaN(cabin.lastArrival)) {
					seconds += cabin.lastArrival - cabin.firstDeparture;
				}
			}
			return new RouteOperation(template.lineId(), template.routeId(), template.capacity(), nominalCapacityPerHour,
					cabins.size(), cabinMeters / 1000.0, seconds / SECONDS_PER_HOUR);
		}

		List<SectionHour> sectionHours() {
			List<SectionHour> hours = new ArrayList<>();
			for (SectionState section : sections) {
				section.loads.forEach((hour, load) -> hours.add(new SectionHour(template.lineId(), template.routeId(),
						section.id, section.fromStation, section.toStation, hour, load.passengers, load.visits,
						load.visits * template.capacity(), nominalCapacityPerHour)));
			}
			return hours;
		}
	}
}
