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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import ch.sbb.matsim.config.SBBTransitConfigGroup;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Activity;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Plan;
import org.matsim.api.core.v01.population.PopulationFactory;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.network.NetworkUtils;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.config.TransitConfigGroup.TransitRoutingAlgorithmType;
import org.matsim.pt.routes.DefaultTransitPassengerRoute;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitScheduleWriter;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.MatsimVehicleWriter;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;
import org.matsim.vehicles.Vehicles;

/**
 * Grid scenario for the cable car: MATSim's pt-tutorial plus a feeder bus, a direct bus and, for the
 * cable car line generated from {@code cablecar.xml}.
 */
public final class CreateCablecarGridExample {

	/** The demand and routing set-up of a run: handcrafted routes, Raptor-routed legs, or Raptor with capacity learning. */
	public enum GridProfile {
		FIXED, ROUTED, LEARNING
	}

	private static final String CABLECAR_MODE = "cablecar";
	private static final String BLUE_LINE = "Blue Line";

	private CreateCablecarGridExample() {
	}

	/**
	 * The pt-tutorial configuration with the SBB deterministic cable car mode and a single iteration. Copies the
	 * cablecar.xml main resource {@code /cablecar/<cablecarResource>} into the output directory and points
	 * {@code cablecar.cablecarFile} to the copy.
	 */
	public static Config createConfig(String outputDirectory, String cablecarResource) {
		Config config = ConfigUtils.loadConfig(Objects.requireNonNull(
			CreateCablecarGridExample.class.getResource("/cablecar/grid/0.config.xml"),
			"Main resource /cablecar/grid/0.config.xml is missing"));
		SBBTransitConfigGroup sbb = ConfigUtils.addOrGetModule(config, SBBTransitConfigGroup.class);
		sbb.setDeterministicServiceModes(Set.of(CABLECAR_MODE));
		CablecarConfigGroup cablecar = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		cablecar.setCablecarFile(copyResource(cablecarResource, outputDirectory).toAbsolutePath().toString());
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

	private static Path copyResource(String resource, String outputDirectory) {
		try (InputStream in = CreateCablecarGridExample.class.getResourceAsStream("/cablecar/" + resource)) {
			if (in == null) {
				throw new IllegalArgumentException("Unknown main resource cablecar/" + resource);
			}
			Path target = Path.of(outputDirectory, resource);
			Files.createDirectories(target.getParent());
			Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
			return target;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The LEARNING profile adds Raptor capacity constraints and ten iterations of replanning; FIXED and ROUTED change nothing. */
	public static void applyProfile(Config config, GridProfile profile) {
		if (profile == GridProfile.LEARNING) {
			ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
			config.controller().setLastIteration(lastIteration(profile));
			config.replanning().clearStrategySettings();
			config.replanning().addStrategySettings(strategy("BestScore", 0.8));
			config.replanning().addStrategySettings(strategy("ReRoute", 0.2));
		}
	}

	/** The last iteration a profile runs: 0 for FIXED and ROUTED, 10 for LEARNING. */
	public static int lastIteration(GridProfile profile) {
		return profile == GridProfile.LEARNING ? 10 : 0;
	}

	/** Adds the travelers of a profile: 20 handcrafted, 20 routed or, for learning, 100 routed travelers. */
	public static void addProfileTravelers(Scenario scenario, GridProfile profile) {
		double firstEnd = Time.parseTime("07:00:00");
		switch (profile) {
			case FIXED -> addFixedTravelers(scenario, "AC", "A", "C", 20, firstEnd, 4.0, "fixed_");
			case ROUTED -> addRoutedTravelers(scenario, "routed_", 20, new Coord(1050, 2010), new Coord(3900, 3010), firstEnd, 4.0);
			case LEARNING -> addRoutedTravelers(scenario, "learning_", 100, new Coord(1050, 2010), new Coord(3900, 3010), firstEnd, 2.0);
		}
	}

	private static StrategySettings strategy(String name, double weight) {
		StrategySettings settings = new StrategySettings();
		settings.setStrategyName(name);
		settings.setWeight(weight);
		return settings;
	}

	/**
	 * Writes the grid scenario of a profile into {@code dir} (created if missing): {@code config.xml},
	 * {@code network.xml}, {@code transitSchedule.xml}, {@code transitVehicles.xml}, {@code population.xml} and
	 * {@code cablecar.xml}. The config refers to the other files by relative names and writes its output to
	 * {@code output/grid-run}, a directory that neither contains nor is one of the tutorial's run directories, because
	 * {@code controller.overwriteFiles=deleteDirectoryIfExists} deletes it before a run.
	 */
	public static void writeScenario(Path dir, GridProfile profile) {
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		Config config = createConfig(dir.toString(), "grid-cablecar.xml");
		applyProfile(config, profile);
		Scenario scenario = createBaseScenario(config);
		// network, schedule and vehicles are written without the cable car: a run adds it from cablecar.xml
		NetworkUtils.writeNetwork(scenario.getNetwork(), dir.resolve("network.xml").toString());
		new TransitScheduleWriter(scenario.getTransitSchedule()).writeFile(dir.resolve("transitSchedule.xml").toString());
		new MatsimVehicleWriter(scenario.getTransitVehicles()).writeFile(dir.resolve("transitVehicles.xml").toString());
		// the FIXED travelers need the cable car route of the supply
		CablecarSupplyBuilder.addCablecars(scenario);
		addProfileTravelers(scenario, profile);
		PopulationUtils.writePopulation(scenario.getPopulation(), dir.resolve("population.xml").toString());

		// the config of the loaded scenario is locked: the written one is built again and gets the relative file names
		Config written = createConfig(dir.toString(), "grid-cablecar.xml");
		applyProfile(written, profile);
		written.network().setInputFile("network.xml");
		written.transit().setTransitScheduleFile("transitSchedule.xml");
		written.transit().setVehiclesFile("transitVehicles.xml");
		written.plans().setInputFile("population.xml");
		ConfigUtils.addOrGetModule(written, CablecarConfigGroup.class).setCablecarFile("cablecar.xml");
		// not output: a plain Controler run of this config would delete it, and with it every tutorial run below it
		written.controller().setOutputDirectory("output/grid-run");
		ConfigUtils.writeConfig(written, dir.resolve("config.xml").toString());

		// the copied cable car file becomes cablecar.xml, with LF line endings on every platform
		try {
			Path copy = dir.resolve("grid-cablecar.xml");
			Files.writeString(dir.resolve("cablecar.xml"), Files.readString(copy).replace("\r\n", "\n"));
			Files.delete(copy);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Writes the grid scenario: {@code --dir <dir> [--profile fixed|routed|learning]}, the profile defaults to routed. */
	public static void main(String[] args) {
		GridProfile profile = GridProfile.ROUTED;
		String dir = null;
		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--dir" -> dir = value(args, ++i);
				case "--profile" -> profile = GridProfile.valueOf(value(args, ++i).toUpperCase(Locale.ROOT));
				default -> throw new IllegalArgumentException("Unknown argument " + args[i]
					+ "; usage: --dir <dir> [--profile fixed|routed|learning]");
			}
		}
		if (dir == null) {
			throw new IllegalArgumentException("usage: --dir <dir> [--profile fixed|routed|learning]");
		}
		writeScenario(Path.of(dir), profile);
	}

	private static String value(String[] args, int i) {
		if (i >= args.length) {
			throw new IllegalArgumentException("Missing value after " + args[i - 1]);
		}
		return args[i];
	}

	/** The base scenario plus the cable car supply generated from the configured cablecar.xml. */
	public static Scenario createScenario(Config config) {
		Scenario scenario = createBaseScenario(config);
		CablecarSupplyBuilder.addCablecars(scenario);
		return scenario;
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
	 * Adds {@code count} handcrafted travelers on one transit route. Person {@code idPrefix + i} leaves {@code h} at
	 * the access facility at {@code firstEnd + i * spacing}, rides the route and starts {@code w} at the egress facility.
	 * Facilities are given by id, name or station id (the id suffix); the route by id (with or without the {@code cc_} prefix).
	 */
	public static void addFixedTravelers(Scenario s, String routeId, String fromStation, String toStation, int count,
			double firstEnd, double spacing, String idPrefix) {
		addFixedTravelers(s, routeId, fromStation, toStation, 0, count, firstEnd, spacing, idPrefix);
	}

	/**
	 * Adds {@code pulses} batches of {@code batchSize} travelers whose {@code h} activity ends in the same second, one
	 * batch every {@code pulseHeadway} from {@code firstPulse}; a batch stands for the passengers of one feeder vehicle,
	 * all of whom transfer. Background travelers come one every {@code backgroundSpacing} seconds, during
	 * {@code backgroundSeconds} before the first pulse and during {@code backgroundSeconds} from one
	 * {@code pulseHeadway} after the last pulse. Person ids are {@code idPrefix + k + "_" + i} for batch k and
	 * {@code idPrefix + "bg_" + i} for the background.
	 *
	 * @throws IllegalArgumentException if {@code pulses < 1}, if {@code backgroundSeconds} is not a whole multiple of
	 *         {@code backgroundSpacing}, or if {@code backgroundSeconds > firstPulse}
	 */
	public static void addPulseTravelers(Scenario s, String routeId, String fromStation, String toStation, int batchSize,
			double firstPulse, double pulseHeadway, int pulses, double backgroundSpacing, double backgroundSeconds,
			String idPrefix) {
		if (pulses < 1) {
			throw new IllegalArgumentException("pulses must be at least 1 but was " + pulses);
		}
		if (backgroundSpacing <= 0 || backgroundSeconds % backgroundSpacing != 0) {
			throw new IllegalArgumentException("backgroundSeconds " + backgroundSeconds
				+ " must be a whole multiple of backgroundSpacing " + backgroundSpacing);
		}
		if (backgroundSeconds > firstPulse) {
			throw new IllegalArgumentException("backgroundSeconds " + backgroundSeconds + " exceeds firstPulse " + firstPulse);
		}
		for (int k = 0; k < pulses; k++) {
			addFixedTravelers(s, routeId, fromStation, toStation, batchSize, firstPulse + k * pulseHeadway, 0.0, idPrefix + k + "_");
		}
		int perWindow = (int) Math.round(backgroundSeconds / backgroundSpacing);
		addFixedTravelers(s, routeId, fromStation, toStation, 0, perWindow, firstPulse - backgroundSeconds, backgroundSpacing,
			idPrefix + "bg_");
		addFixedTravelers(s, routeId, fromStation, toStation, perWindow, perWindow,
			firstPulse + (pulses - 1) * pulseHeadway + pulseHeadway, backgroundSpacing, idPrefix + "bg_");
	}

	/**
	 * Adds {@code count} travelers whose plan is {@code h} at {@code home}, a {@code pt} leg without a route and
	 * {@code w} at {@code work}; the router finds the route. Person {@code idPrefix + i} leaves {@code h} at
	 * {@code firstEnd + i * spacing}. The activities carry coordinates only; the links are assigned before the run.
	 */
	public static void addRoutedTravelers(Scenario s, String idPrefix, int count, Coord home, Coord work, double firstEnd,
			double spacing) {
		PopulationFactory pf = s.getPopulation().getFactory();
		for (int i = 0; i < count; i++) {
			Person person = pf.createPerson(Id.createPersonId(idPrefix + i));
			Plan plan = pf.createPlan();
			Activity h = pf.createActivityFromCoord("h", home);
			h.setEndTime(firstEnd + i * spacing);
			plan.addActivity(h);
			plan.addLeg(pf.createLeg(TransportMode.pt));
			plan.addActivity(pf.createActivityFromCoord("w", work));
			person.addPlan(plan);
			s.getPopulation().addPerson(person);
		}
	}

	private static void addFixedTravelers(Scenario s, String routeId, String fromStation, String toStation, int firstIndex,
			int count, double firstEnd, double spacing, String idPrefix) {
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
			Person person = pf.createPerson(Id.createPersonId(idPrefix + (firstIndex + i)));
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
			if (facility.getId().toString().equals(station) || station.equals(facility.getName())
				|| facility.getId().toString().endsWith("_" + station)) {
				return facility;
			}
		}
		throw new IllegalArgumentException("Route " + route.getId() + " has no stop " + station);
	}
}
