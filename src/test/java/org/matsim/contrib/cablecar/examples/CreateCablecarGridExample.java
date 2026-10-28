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

package org.matsim.contrib.cablecar.examples;

import java.util.List;
import java.util.Set;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.Node;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.PopulationFactory;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.examples.ExamplesUtils;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.pt.routes.DefaultTransitPassengerRoute;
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
 * Grid scenario for the cable car: MATSim's pt-tutorial plus a feeder bus, a direct bus and, for the
 * stock-SBB baseline, a hand-made cable car line.
 */
public final class CreateCablecarGridExample {

	private static final String CABLECAR_MODE = "cablecar";
	private static final String BLUE_LINE = "Blue Line";

	private CreateCablecarGridExample() {
	}

	/** The pt-tutorial configuration with the SBB deterministic cable car mode and a single iteration. */
	public static Config createConfig(String outputDirectory) {
		Config config = ConfigUtils.loadConfig(IOUtils.extendUrl(ExamplesUtils.getTestScenarioURL("pt-tutorial"), "0.config.xml"));
		SBBTransitConfigGroup sbb = ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class);
		sbb.setDeterministicServiceModes(Set.of(CABLECAR_MODE));
		config.plans().setInputFile(null);
		config.controller().setLastIteration(0);
		config.controller().setOutputDirectory(outputDirectory);
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.deleteDirectoryIfExists);
		config.qsim().setEndTime(Time.parseTime("12:00:00"));
		config.transit().setRoutingAlgorithmType(TransitRoutingAlgorithmType.SwissRailRaptor);
		config.transitRouter().setMaxBeelineWalkConnectionDistance(200);
		config.replanning().clearStrategySettings();
		StrategySettings bestScore = new StrategySettings();
		bestScore.setStrategyName("BestScore");
		bestScore.setWeight(1.0);
		config.replanning().addStrategySettings(bestScore);
		return config;
	}

	/** Loads the pt-tutorial, gives every Blue Line departure its own vehicle and adds the two bus lines. */
	public static Scenario createBaseScenario(Config config) {
		Scenario scenario = ScenarioUtils.loadScenario(config);
		TransitSchedule schedule = scenario.getTransitSchedule();
		Vehicles vehicles = scenario.getTransitVehicles();
		VehicleType trainType = vehicles.getVehicleTypes().get(Id.create("1", VehicleType.class));

		TransitLine blue = schedule.getTransitLines().get(Id.create(BLUE_LINE, TransitLine.class));
		for (TransitRoute route : blue.getRoutes().values()) {
			for (Departure departure : route.getDepartures().values()) {
				Id<Vehicle> id = Id.createVehicleId("tr_" + route.getId() + "_" + departure.getId());
				vehicles.addVehicle(VehicleUtils.createVehicle(id, trainType));
				departure.setVehicleId(id);
			}
		}
		vehicles.removeVehicle(Id.createVehicleId("tr_1"));
		vehicles.removeVehicle(Id.createVehicleId("tr_2"));

		VehicleType bus = VehicleUtils.createVehicleType(Id.create("bus", VehicleType.class));
		bus.setNetworkMode("car");
		bus.getCapacity().setSeats(50);
		bus.getCapacity().setStandingRoom(30);
		vehicles.addVehicleType(bus);

		addBusLine(scenario, bus, "feeder", "F", List.of("2111", "1112"),
			new StopSpec("F0", new Coord(1010, 1000), "2111", 0),
			new StopSpec("FA", new Coord(1000, 1980), "1112", Time.parseTime("00:03:30")),
			Time.parseTime("00:05:00"));
		addBusLine(scenario, bus, "direct", "D", List.of("1222", "2232", "3233", "3343"),
			new StopSpec("DA", new Coord(1010, 2000), "1222", 0),
			new StopSpec("DC", new Coord(3990, 3000), "3343", Time.parseTime("00:15:00")),
			Time.parseTime("00:15:00"));
		return scenario;
	}

	private record StopSpec(String id, Coord coord, String linkId, double offset) {
	}

	private static void addBusLine(Scenario scenario, VehicleType type, String lineId, String routeId, List<String> linkIds,
			StopSpec first, StopSpec last, double headway) {
		TransitSchedule schedule = scenario.getTransitSchedule();
		TransitScheduleFactory f = schedule.getFactory();
		TransitStopFacility firstFacility = createFacility(schedule, first);
		TransitStopFacility lastFacility = createFacility(schedule, last);

		List<Id<Link>> ids = linkIds.stream().map(Id::createLinkId).toList();
		NetworkRoute networkRoute = RouteUtils.createLinkNetworkRouteImpl(ids.getFirst(), ids.subList(1, ids.size() - 1), ids.getLast());

		TransitRouteStop s0 = f.createTransitRouteStopBuilder(firstFacility)
			.departureOffset(first.offset()).awaitDepartureTime(true).build();
		TransitRouteStop s1 = f.createTransitRouteStopBuilder(lastFacility)
			.arrivalOffset(last.offset()).awaitDepartureTime(true).build();
		TransitRoute route = f.createTransitRoute(Id.create(routeId, TransitRoute.class), networkRoute, List.of(s0, s1), "bus");

		int k = 0;
		for (double t = Time.parseTime("06:00:00"); t <= Time.parseTime("10:00:00"); t += headway, k++) {
			Id<Vehicle> vehicleId = Id.createVehicleId("bus_" + routeId + "_" + k);
			scenario.getTransitVehicles().addVehicle(VehicleUtils.createVehicle(vehicleId, type));
			Departure d = f.createDeparture(Id.create(Integer.toString(k), Departure.class), t);
			d.setVehicleId(vehicleId);
			route.addDeparture(d);
		}
		TransitLine line = f.createTransitLine(Id.create(lineId, TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}

	private static TransitStopFacility createFacility(TransitSchedule schedule, StopSpec spec) {
		TransitStopFacility facility = schedule.getFactory().createTransitStopFacility(
			Id.create(spec.id(), TransitStopFacility.class), spec.coord(), false);
		facility.setLinkId(Id.createLinkId(spec.linkId()));
		facility.setName(spec.id());
		schedule.addStopFacility(facility);
		return facility;
	}

	/**
	 * Adds the cable car as an ordinary deterministic line (stock SBB, default stop handler). Route {@code cc_AC}
	 * of line {@code cc_L1} runs A - B - C. Task 2.2 replaces this by the supply builder.
	 */
	public static void addPlainCablecarLine(Scenario scenario) {
		Network network = scenario.getNetwork();
		TransitSchedule schedule = scenario.getTransitSchedule();
		TransitScheduleFactory f = schedule.getFactory();

		String[] stations = {"A", "B", "C"};
		Coord[] coords = {new Coord(1050, 2000), new Coord(2500, 2500), new Coord(3900, 3000)};
		// Link 0 is a 1 m loop at A; section A-B is 1540 m, B-C the straight line; 240 s per section.
		double[] lengths = {1, 1540, Math.hypot(1400, 500)};
		double sectionTime = 240;

		Node[] nodes = new Node[3];
		for (int i = 0; i < 3; i++) {
			nodes[i] = network.getFactory().createNode(Id.createNodeId("cc_" + stations[i]), coords[i]);
			network.addNode(nodes[i]);
		}
		Link[] links = new Link[3];
		for (int i = 0; i < 3; i++) {
			Node from = i == 0 ? nodes[0] : nodes[i - 1];
			links[i] = network.getFactory().createLink(Id.createLinkId("cc_AC_" + i), from, nodes[i]);
			links[i].setLength(lengths[i]);
			links[i].setFreespeed(i == 0 ? 1.0 : lengths[i] / sectionTime);
			links[i].setCapacity(9999);
			links[i].setNumberOfLanes(1);
			links[i].setAllowedModes(Set.of(CABLECAR_MODE));
			network.addLink(links[i]);
		}

		// Offsets relative to the cabin arrival at A (departure offset = boarding close; last stop: alighting close).
		double[] arrival = {0, 256, 520};
		double[] departure = {12, 276, 532};
		TransitRouteStop[] stops = new TransitRouteStop[3];
		for (int i = 0; i < 3; i++) {
			TransitStopFacility facility = f.createTransitStopFacility(
				Id.create("cc_AC_" + stations[i], TransitStopFacility.class), coords[i], false);
			facility.setLinkId(links[i].getId());
			facility.setName(stations[i]);
			schedule.addStopFacility(facility);
			TransitRouteStop.Builder<?> builder = f.createTransitRouteStopBuilder(facility)
				.awaitDepartureTime(true).departureOffset(departure[i]);
			if (i > 0) {
				builder.arrivalOffset(arrival[i]);
			}
			stops[i] = builder.build();
		}

		NetworkRoute networkRoute = RouteUtils.createLinkNetworkRouteImpl(links[0].getId(), List.of(links[1].getId()), links[2].getId());
		TransitRoute route = f.createTransitRoute(Id.create("cc_AC", TransitRoute.class), networkRoute, List.of(stops), CABLECAR_MODE);

		VehicleType cabin = VehicleUtils.createVehicleType(Id.create("cc_cabin", VehicleType.class));
		cabin.getCapacity().setSeats(10);
		cabin.getCapacity().setStandingRoom(0);
		cabin.setNetworkMode(CABLECAR_MODE);
		scenario.getTransitVehicles().addVehicleType(cabin);

		// First boarding close 07:00:00, last 08:00:00, headway 12 s; the MATSim departure is the cabin arrival at A.
		int k = 0;
		for (double close = Time.parseTime("07:00:00"); close <= Time.parseTime("08:00:00"); close += 12, k++) {
			Id<Vehicle> vehicleId = Id.createVehicleId("cc_AC_" + k);
			scenario.getTransitVehicles().addVehicle(VehicleUtils.createVehicle(vehicleId, cabin));
			Departure d = f.createDeparture(Id.create("cc_AC_" + k, Departure.class), close - departure[0]);
			d.setVehicleId(vehicleId);
			route.addDeparture(d);
		}
		TransitLine line = f.createTransitLine(Id.create("cc_L1", TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}

	/**
	 * Adds {@code count} handcrafted travelers on one transit route. Person {@code idPrefix + i} leaves {@code h} at
	 * the access facility at {@code firstEnd + i * spacing}, rides the route and starts {@code w} at the egress facility.
	 * Facilities are given by id or name; the route by id (with or without the {@code cc_} prefix).
	 */
	public static void addFixedTravelers(Scenario s, String routeId, String fromStation, String toStation, int count,
			double firstEnd, double spacing, String idPrefix) {
		TransitLine line = null;
		TransitRoute route = null;
		for (TransitLine candidate : s.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute r : candidate.getRoutes().values()) {
				if (r.getId().toString().equals(routeId) || r.getId().toString().equals("cc_" + routeId)) {
					if (route != null) {
						throw new IllegalArgumentException("Transit route id " + routeId + " is ambiguous: " + route.getId()
							+ " of line " + line.getId() + " and " + r.getId() + " of line " + candidate.getId());
					}
					line = candidate;
					route = r;
				}
			}
		}
		if (route == null) {
			throw new IllegalArgumentException("Unknown transit route " + routeId);
		}
		TransitStopFacility from = findFacility(route, fromStation);
		TransitStopFacility to = findFacility(route, toStation);

		PopulationFactory pf = s.getPopulation().getFactory();
		for (int i = 0; i < count; i++) {
			Person person = pf.createPerson(Id.createPersonId(idPrefix + i));
			Plan plan = pf.createPlan();
			Activity home = pf.createActivityFromCoord("h", from.getCoord());
			home.setLinkId(from.getLinkId());
			home.setEndTime(firstEnd + i * spacing);
			plan.addActivity(home);
			Leg leg = pf.createLeg(TransportMode.pt);
			leg.setRoute(new DefaultTransitPassengerRoute(from, line, route, to));
			plan.addLeg(leg);
			Activity work = pf.createActivityFromCoord("w", to.getCoord());
			work.setLinkId(to.getLinkId());
			plan.addActivity(work);
			person.addPlan(plan);
			s.getPopulation().addPerson(person);
		}
	}

	private static TransitStopFacility findFacility(TransitRoute route, String station) {
		for (TransitRouteStop stop : route.getStops()) {
			TransitStopFacility facility = stop.getStopFacility();
			if (facility.getId().toString().equals(station) || station.equals(facility.getName())) {
				return facility;
			}
		}
		throw new IllegalArgumentException("Route " + route.getId() + " has no stop " + station);
	}
}
