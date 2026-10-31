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

package org.matsim.contrib.cablecar.qsim;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.VehicleUtils;

/** A drop-off only intermediate stop whose alighting close is longer than the next section (final review I1). */
class DropOffStopTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void everyDepartureIsOnScheduleAtADropOffOnlyStop() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "B", 3, Time.parseTime("07:00:00"), 3.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		TransitRoute route = scenario.getTransitSchedule().getTransitLines().values().stream()
			.flatMap(l -> l.getRoutes().values().stream()).filter(r -> r.getId().toString().equals("cc_AC")).findFirst().orElseThrow();
		List<VehicleDepartsAtFacilityEvent> departures = events.ofType(VehicleDepartsAtFacilityEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_")).toList();
		// 5 cabins, 3 stops each
		assertThat(departures).hasSize(15).allSatisfy(e ->
			assertThat(e.getTime()).isEqualTo(scheduled(route, e.getVehicleId(), e.getFacilityId())));
		assertThat(events.ofType(ActivityStartEvent.class).stream().filter(e -> e.getActType().equals("w"))).hasSize(3);
	}

	/**
	 * Nobody boards a cabin at a stop that has no boarding window: not travellers who start at the drop-off station, and
	 * not feeder-bus riders who transfer to it (K3). The transfer needs a bus whose stop lies within 300 m of the
	 * drop-off station; the grid's feeder buses serve the valley station only, so the test adds its own bus line.
	 */
	@Test
	void noBoardingAtTheDropOffStopFromAccessOrTransfer() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		addBusToTheDropOffStation(scenario);
		Coord stationB = new Coord(2500, 2500);
		Coord hill = new Coord(3900, 3000);
		// access: they live at the drop-off station
		CreateCablecarGridExample.addRoutedTravelers(scenario, "access_", 3, stationB, hill, Time.parseTime("06:59:00"), 3.0);
		// transfer: they live at the bus start and the bus is their way to the cable car
		CreateCablecarGridExample.addRoutedTravelers(scenario, "transfer_", 3, new Coord(3500, 1000), hill,
			Time.parseTime("06:58:00"), 3.0);
		// controls, so that the test cannot pass vacuously: the router does use bus line X and the cabin elsewhere
		CreateCablecarGridExample.addRoutedTravelers(scenario, "busControl_", 1, new Coord(3500, 1000), new Coord(2500, 2470),
			Time.parseTime("06:58:00"), 0.0);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "cabinControl_", 1, new Coord(1050, 2010), hill,
			Time.parseTime("06:58:00"), 0.0);
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());
		Id<TransitStopFacility> dropOff = CablecarIds.facility("AC", "B");

		assertThat(lineIdsOfPlan(scenario, "busControl_0")).contains("X");
		assertThat(lineIdsOfPlan(scenario, "cabinControl_0")).contains("cc_L1");
		// Raptor plans no cabin leg that starts at the drop-off stop. The simulation alone would not show it: its stop
		// handler never boards there, so a wrongly planned traveller waits in vain and produces no event.
		assertThat(scenario.getPopulation().getPersons().values()).allSatisfy(person ->
			assertThat(person.getSelectedPlan().getPlanElements()).filteredOn(Leg.class::isInstance)
				.map(e -> ((Leg) e).getRoute()).filteredOn(TransitPassengerRoute.class::isInstance)
				.map(r -> ((TransitPassengerRoute) r).getAccessStopId().toString()).doesNotContain(dropOff.toString()));
		assertThat(events.ofType(VehicleArrivesAtFacilityEvent.class)).anyMatch(e -> e.getFacilityId().equals(dropOff));
		assertThat(boardingsAt(events, CablecarIds.facility("AC", "A"))).as("the cabins do board at the valley station")
			.anyMatch(e -> e.getPersonId().toString().startsWith("cabinControl_"));
		assertThat(boardingsAt(events, dropOff)).isEmpty();
	}

	/**
	 * The persons who entered a vehicle while it stood at the facility, between its arrival there and its departure. The
	 * events of a run come in time order, and a vehicle departs before it arrives at the next facility, so this is exact.
	 */
	private static List<PersonEntersVehicleEvent> boardingsAt(RecordedEvents events, Id<TransitStopFacility> facility) {
		Map<Id<Vehicle>, Id<TransitStopFacility>> standingAt = new HashMap<>();
		List<PersonEntersVehicleEvent> boardings = new ArrayList<>();
		for (Event e : events.iteration(0)) {
			if (e instanceof VehicleArrivesAtFacilityEvent arrival) {
				standingAt.put(arrival.getVehicleId(), arrival.getFacilityId());
			} else if (e instanceof VehicleDepartsAtFacilityEvent departure) {
				standingAt.remove(departure.getVehicleId());
			} else if (e instanceof PersonEntersVehicleEvent entering && facility.equals(standingAt.get(entering.getVehicleId()))) {
				boardings.add(entering);
			}
		}
		return boardings;
	}

	private static List<String> lineIdsOfPlan(Scenario scenario, String person) {
		return scenario.getPopulation().getPersons().get(Id.createPersonId(person)).getSelectedPlan().getPlanElements().stream()
			.filter(Leg.class::isInstance).map(e -> ((Leg) e).getRoute()).filter(TransitPassengerRoute.class::isInstance)
			.map(r -> ((TransitPassengerRoute) r).getLineId().toString()).toList();
	}

	/**
	 * A bus line from (3500, 1000) to a stop 20 m from the drop-off station, a departure every minute. Only the stop
	 * coordinates matter for the walks; the buses run on the first two links of the grid's direct bus, taken from the scenario.
	 */
	private static void addBusToTheDropOffStation(Scenario scenario) {
		TransitSchedule schedule = scenario.getTransitSchedule();
		TransitScheduleFactory f = schedule.getFactory();
		NetworkRoute direct = schedule.getTransitLines().get(Id.create("direct", TransitLine.class)).getRoutes()
			.get(Id.create("D", TransitRoute.class)).getRoute();
		Id<Link> first = direct.getStartLinkId();
		Id<Link> second = direct.getLinkIds().isEmpty() ? direct.getEndLinkId() : direct.getLinkIds().getFirst();
		assertThat(scenario.getNetwork().getLinks().get(first).getToNode())
			.isEqualTo(scenario.getNetwork().getLinks().get(second).getFromNode());
		TransitStopFacility x0 = f.createTransitStopFacility(Id.create("X0", TransitStopFacility.class), new Coord(3500, 1000), false);
		x0.setLinkId(first);
		TransitStopFacility x1 = f.createTransitStopFacility(Id.create("X1", TransitStopFacility.class), new Coord(2500, 2480), false);
		x1.setLinkId(second);
		schedule.addStopFacility(x0);
		schedule.addStopFacility(x1);
		NetworkRoute networkRoute = RouteUtils.createLinkNetworkRouteImpl(first, List.of(), second);
		TransitRoute route = f.createTransitRoute(Id.create("X", TransitRoute.class), networkRoute, List.of(
			f.createTransitRouteStopBuilder(x0).departureOffset(0).awaitDepartureTime(true).build(),
			f.createTransitRouteStopBuilder(x1).arrivalOffset(60).awaitDepartureTime(true).build()), "bus");
		VehicleType type = scenario.getTransitVehicles().getVehicleTypes().get(Id.create("bus", VehicleType.class));
		int k = 0;
		for (double t = Time.parseTime("06:00:00"); t <= Time.parseTime("08:00:00"); t += 60, k++) {
			Id<Vehicle> vehicleId = Id.createVehicleId("bus_X_" + k);
			scenario.getTransitVehicles().addVehicle(VehicleUtils.createVehicle(vehicleId, type));
			Departure d = f.createDeparture(Id.create(Integer.toString(k), Departure.class), t);
			d.setVehicleId(vehicleId);
			route.addDeparture(d);
		}
		TransitLine line = f.createTransitLine(Id.create("X", TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}

	private static double scheduled(TransitRoute route, Id<Vehicle> vehicleId, Id<TransitStopFacility> facilityId) {
		for (Departure d : route.getDepartures().values()) {
			if (d.getVehicleId().equals(vehicleId)) {
				for (TransitRouteStop stop : route.getStops()) {
					if (stop.getStopFacility().getId().equals(facilityId)) {
						return d.getDepartureTime() + stop.getDepartureOffset().seconds();
					}
				}
			}
		}
		throw new IllegalStateException("No schedule entry for " + vehicleId + " at " + facilityId);
	}
}
