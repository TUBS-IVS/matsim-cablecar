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

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.NetworkFactory;
import org.matsim.api.core.v01.network.Node;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.pt.transitSchedule.TransitScheduleUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;
import org.matsim.vehicles.Vehicles;

/**
 * Adds the cable car supply of a {@link CablecarSpecification} to a scenario: nodes, links, stop facilities, transit
 * lines and routes with the offsets of design section 5.1, departures, vehicle types and vehicles. All ids start with
 * {@code cc_}.
 */
public final class CablecarSupplyBuilder {

	private static final Logger LOG = LogManager.getLogger(CablecarSupplyBuilder.class);

	/** Network mode of all generated links and vehicle types. */
	public static final String MODE = "cablecar";

	private static final double LOOP_LENGTH = 1.0;
	private static final double EPSILON = 1e-9;

	private CablecarSupplyBuilder() {
	}

	/**
	 * Reads the file named in the {@code cablecar} config group, validates the configuration and the specification,
	 * and builds the supply. Runners call it before they create the {@code Controler}. The warnings of
	 * {@link CablecarScenarioValidator#warnings}, {@link CablecarScenarioValidator#fareWarnings} and
	 * {@link CablecarScenarioValidator#sampleSizeWarnings} are logged and never stop the run.
	 *
	 * @throws CablecarValidationException with all problems, before anything is changed, if the validation fails
	 */
	public static void addCablecars(Scenario scenario) {
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(scenario.getConfig(), CablecarConfigGroup.class);
		URL url = group.getCablecarFileURL(scenario.getConfig().getContext());
		CablecarSpecification spec = CablecarReaderXMLv1.read(url, group.getAutoAreaPerPersonSquareMeters());
		CablecarScenarioValidator.requireValid(CablecarScenarioValidator.validate(scenario.getConfig(), spec));
		CablecarScenarioValidator.warnings(spec).forEach(w -> LOG.warn("warning in the cable car specification, {}", w));
		CablecarScenarioValidator.fareWarnings(scenario.getConfig()).forEach(w -> LOG.warn("warning in the fare settings, {}", w));
		CablecarScenarioValidator.sampleSizeWarnings(scenario.getConfig())
				.forEach(w -> LOG.warn("warning in the sample size, {}", w));
		build(scenario, spec);
	}

	/**
	 * Adds the supply and the transfer times of {@link StationTransferTimes}, and stores the specification as scenario element {@link CablecarSpecification#ELEMENT_NAME}.
	 *
	 * @throws IllegalStateException listing the colliding ids, before anything is changed, if a generated id exists
	 */
	public static void build(Scenario scenario, CablecarSpecification spec) {
		checkCollisions(scenario, spec);

		Network network = scenario.getNetwork();
		TransitSchedule schedule = scenario.getTransitSchedule();
		Vehicles vehicles = scenario.getTransitVehicles();
		NetworkFactory nf = network.getFactory();
		TransitScheduleFactory tf = schedule.getFactory();

		for (String stationId : usedStations(spec)) {
			Station station = spec.station(stationId);
			network.addNode(nf.createNode(CablecarIds.node(stationId), new Coord(station.x(), station.y())));
		}
		for (CabinType cabin : spec.cabinTypes()) {
			VehicleType type = VehicleUtils.createVehicleType(CablecarIds.vehicleType(cabin.id()));
			type.setNetworkMode(MODE);
			type.getCapacity().setSeats(cabin.capacity());
			type.getCapacity().setStandingRoom(0);
			vehicles.addVehicleType(type);
		}
		for (Line line : spec.lines()) {
			TransitLine transitLine = tf.createTransitLine(CablecarIds.line(line.id()));
			VehicleType type = vehicles.getVehicleTypes().get(CablecarIds.vehicleType(line.cabinTypeId()));
			for (Route route : line.routes()) {
				transitLine.addRoute(buildRoute(spec, line, route, type, scenario));
			}
			schedule.addTransitLine(transitLine);
		}
		StationTransferTimes.add(scenario, spec);
		scenario.addScenarioElement(CablecarSpecification.ELEMENT_NAME, spec);
	}

	private static Set<String> usedStations(CablecarSpecification spec) {
		Set<String> used = new LinkedHashSet<>();
		for (Line line : spec.lines()) {
			for (Route route : line.routes()) {
				route.stops().forEach(s -> used.add(s.stationId()));
			}
		}
		return used;
	}

	private static TransitRoute buildRoute(CablecarSpecification spec, Line line, Route route, VehicleType type,
			Scenario scenario) {
		Network network = scenario.getNetwork();
		TransitSchedule schedule = scenario.getTransitSchedule();
		NetworkFactory nf = network.getFactory();
		TransitScheduleFactory tf = schedule.getFactory();
		List<RouteStop> stops = route.stops();
		int n = stops.size();

		// The flow capacity of every link of the route: its cabins per hour (K12), at least one.
		double cabinsPerHour = Math.max(1, Math.ceil(3600 / route.headwaySeconds()));
		// Link 0 is a loop at the first station, link i runs from station i-1 to station i.
		List<Link> links = new ArrayList<>(n);
		double[] sectionTime = new double[n];
		for (int i = 0; i < n; i++) {
			Station to = spec.station(stops.get(i).stationId());
			Node toNode = network.getNodes().get(CablecarIds.node(to.id()));
			Link link;
			if (i == 0) {
				link = nf.createLink(CablecarIds.link(route.id(), 0), toNode, toNode);
				link.setLength(LOOP_LENGTH);
				link.setFreespeed(1.0);
			} else {
				Station from = spec.station(stops.get(i - 1).stationId());
				Section section = section(line, from.id(), to.id());
				double length = section.distanceMeters().orElse(Math.hypot(to.x() - from.x(), to.y() - from.y()));
				sectionTime[i] = section.travelTimeSeconds();
				Node fromNode = network.getNodes().get(CablecarIds.node(from.id()));
				link = nf.createLink(CablecarIds.link(route.id(), i), fromNode, toNode);
				link.setLength(length);
				link.setFreespeed(length / section.travelTimeSeconds());
			}
			link.setCapacity(cabinsPerHour);
			link.setNumberOfLanes(1);
			link.setAllowedModes(Set.of(MODE));
			network.addLink(link);
			links.add(link);
		}

		// Offsets relative to the cabin arrival at the first station.
		List<TransitRouteStop> routeStops = new ArrayList<>(n);
		double arrival = 0;
		double firstClose = 0;
		for (int i = 0; i < n; i++) {
			RouteStop stop = stops.get(i);
			Station station = spec.station(stop.stationId());
			if (i > 0) {
				RouteStop previous = stops.get(i - 1);
				double previousClose = departureClose(previous);
				double previousDeparture = routeStops.get(i - 1).getDepartureOffset().seconds();
				arrival = previousDeparture + (previous.ropeCoupling().orElse(previousClose) - previousClose) + sectionTime[i];
			}
			double departure = arrival + departureClose(stop);
			if (i == 0) {
				firstClose = departure;
			}
			TransitStopFacility facility = tf.createTransitStopFacility(CablecarIds.facility(route.id(), station.id()),
					new Coord(station.x(), station.y()), false);
			facility.setLinkId(links.get(i).getId());
			facility.setName(station.name());
			if (station.accessSeconds() > 0) {
				TransitScheduleUtils.setStopAccessTime(facility, station.accessSeconds());
			}
			if (station.egressSeconds() > 0) {
				TransitScheduleUtils.setStopEgressTime(facility, station.egressSeconds());
			}
			schedule.addStopFacility(facility);
			TransitRouteStop.Builder<?> builder = tf.createTransitRouteStopBuilder(facility).awaitDepartureTime(true)
					.departureOffset(departure).allowBoarding(stop.boardingClose().isPresent()).allowAlighting(i > 0);
			if (i > 0) {
				builder.arrivalOffset(arrival);
			}
			routeStops.add(builder.build());
		}

		NetworkRoute networkRoute = RouteUtils.createLinkNetworkRouteImpl(links.getFirst().getId(),
				links.subList(1, n - 1).stream().map(Link::getId).toList(), links.getLast().getId());
		TransitRoute transitRoute = tf.createTransitRoute(CablecarIds.route(route.id()), networkRoute, routeStops, MODE);

		// The first departure offset is the boarding close, so the MATSim departure is the cabin arrival at the first station.
		for (int k = 0; departureTime(route, k) <= route.lastDeparture() + EPSILON; k++) {
			Id<Vehicle> vehicleId = CablecarIds.vehicle(route.id(), k);
			scenario.getTransitVehicles().addVehicle(VehicleUtils.createVehicle(vehicleId, type));
			Departure d = tf.createDeparture(CablecarIds.departure(route.id(), k), departureTime(route, k) - firstClose);
			d.setVehicleId(vehicleId);
			transitRoute.addDeparture(d);
		}
		return transitRoute;
	}

	/** The time after the arrival at which the cabin may depart: the boarding close, or the alighting close without boarding. */
	static double departureClose(RouteStop stop) {
		return stop.boardingClose().isPresent() ? stop.boardingClose().getAsDouble() : stop.alightingClose();
	}

	private static double departureTime(Route route, int k) {
		return route.firstDeparture() + k * route.headwaySeconds();
	}

	/** The section between two stations, in either direction. */
	private static Section section(Line line, String a, String b) {
		for (Section s : line.sections()) {
			boolean forward = s.fromStation().equals(a) && s.toStation().equals(b);
			boolean backward = s.fromStation().equals(b) && s.toStation().equals(a);
			if (forward || backward) {
				return s;
			}
		}
		throw new IllegalStateException("line " + line.id() + " has no section between " + a + " and " + b);
	}

	private static void checkCollisions(Scenario scenario, CablecarSpecification spec) {
		Set<String> collisions = new TreeSet<>();
		Set<Id<Node>> nodes = new LinkedHashSet<>();
		Set<Id<Link>> links = new LinkedHashSet<>();
		Set<Id<TransitStopFacility>> facilities = new LinkedHashSet<>();
		Set<Id<TransitLine>> lines = new LinkedHashSet<>();
		Set<Id<TransitRoute>> routes = new LinkedHashSet<>();
		Set<Id<Vehicle>> vehicleIds = new LinkedHashSet<>();
		Set<Id<VehicleType>> types = new LinkedHashSet<>();

		for (String station : usedStations(spec)) {
			nodes.add(CablecarIds.node(station));
		}
		for (CabinType cabin : spec.cabinTypes()) {
			addOrReport(types, CablecarIds.vehicleType(cabin.id()), collisions);
		}
		for (Line line : spec.lines()) {
			addOrReport(lines, CablecarIds.line(line.id()), collisions);
			for (Route route : line.routes()) {
				addOrReport(routes, CablecarIds.route(route.id()), collisions);
				for (int i = 0; i < route.stops().size(); i++) {
					addOrReport(links, CablecarIds.link(route.id(), i), collisions);
					addOrReport(facilities, CablecarIds.facility(route.id(), route.stops().get(i).stationId()), collisions);
				}
				for (int k = 0; departureTime(route, k) <= route.lastDeparture() + EPSILON; k++) {
					addOrReport(vehicleIds, CablecarIds.vehicle(route.id(), k), collisions);
				}
			}
		}

		Network network = scenario.getNetwork();
		TransitSchedule schedule = scenario.getTransitSchedule();
		Vehicles vehicles = scenario.getTransitVehicles();
		nodes.stream().filter(network.getNodes()::containsKey).forEach(id -> collisions.add(id.toString()));
		links.stream().filter(network.getLinks()::containsKey).forEach(id -> collisions.add(id.toString()));
		facilities.stream().filter(schedule.getFacilities()::containsKey).forEach(id -> collisions.add(id.toString()));
		lines.stream().filter(schedule.getTransitLines()::containsKey).forEach(id -> collisions.add(id.toString()));
		vehicleIds.stream().filter(vehicles.getVehicles()::containsKey).forEach(id -> collisions.add(id.toString()));
		types.stream().filter(vehicles.getVehicleTypes()::containsKey).forEach(id -> collisions.add(id.toString()));

		if (!collisions.isEmpty()) {
			throw new IllegalStateException(
					"cable car ids already exist or are generated twice: " + String.join(", ", collisions));
		}
	}

	private static <T> void addOrReport(Set<Id<T>> ids, Id<T> id, Set<String> collisions) {
		if (!ids.add(id)) {
			collisions.add(id.toString());
		}
	}
}
