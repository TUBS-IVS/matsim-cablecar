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

package org.matsim.contrib.cablecar.costs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.api.core.v01.network.Node;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/** Vehicle-km, hours, peak vehicles and passengers of a bus line with three stops, 1,000 m apart, hand-made events. */
class TransitOperationAnalysisTest {

	private static final Id<TransitLine> LINE = Id.create("L", TransitLine.class);
	private static final Id<TransitRoute> ROUTE = Id.create("R", TransitRoute.class);
	private static final Id<Departure> DEPARTURE = Id.create("d", Departure.class);

	private final Scenario scenario = ScenarioUtils.createScenario(ConfigUtils.createConfig());
	private final TransitOperationAnalysis analysis = new TransitOperationAnalysis(scenario);

	TransitOperationAnalysisTest() {
		Network network = scenario.getNetwork();
		Node n0 = network.getFactory().createNode(Id.createNodeId("n0"), new Coord(0, 0));
		network.addNode(n0);
		Node previous = n0;
		for (int i = 0; i < 3; i++) {
			Node next = network.getFactory().createNode(Id.createNodeId("n" + (i + 1)), new Coord(1000 * (i + 1), 0));
			network.addNode(next);
			Link link = network.getFactory().createLink(Id.createLinkId("l" + i), previous, next);
			link.setLength(1000);
			network.addLink(link);
			previous = next;
		}
		TransitScheduleFactory f = scenario.getTransitSchedule().getFactory();
		List<TransitRouteStop> stops = List.of(stop(f, 0, 0), stop(f, 1, 300), stop(f, 2, 600));
		TransitRoute route = f.createTransitRoute(ROUTE,
				RouteUtils.createLinkNetworkRouteImpl(Id.createLinkId("l0"), List.of(Id.createLinkId("l1")), Id.createLinkId("l2")),
				stops, "bus");
		route.addDeparture(f.createDeparture(DEPARTURE, 0));
		TransitLine line = f.createTransitLine(LINE);
		line.addRoute(route);
		scenario.getTransitSchedule().addTransitLine(line);
	}

	private TransitRouteStop stop(TransitScheduleFactory f, int i, double offset) {
		TransitStopFacility facility = f.createTransitStopFacility(Id.create("s" + i, TransitStopFacility.class), new Coord(1000 * i, 0), false);
		facility.setLinkId(Id.createLinkId("l" + i));
		scenario.getTransitSchedule().addStopFacility(facility);
		return f.createTransitRouteStop(facility, offset, offset);
	}

	private static Id<TransitStopFacility> s(int i) {
		return Id.create("s" + i, TransitStopFacility.class);
	}

	private void start(String vehicle) {
		analysis.handleEvent(new TransitDriverStartsEvent(0, Id.createPersonId("drv_" + vehicle), Id.createVehicleId(vehicle), LINE, ROUTE, DEPARTURE));
	}

	private void arrive(double time, String vehicle, int stop) {
		analysis.handleEvent(new VehicleArrivesAtFacilityEvent(time, Id.createVehicleId(vehicle), s(stop), 0));
	}

	private void depart(double time, String vehicle, int stop) {
		analysis.handleEvent(new VehicleDepartsAtFacilityEvent(time, Id.createVehicleId(vehicle), s(stop), 0));
	}

	private void board(double time, String person, String vehicle) {
		analysis.handleEvent(new PersonEntersVehicleEvent(time, Id.create(person, Person.class), Id.create(vehicle, Vehicle.class)));
	}

	private void alight(double time, String person, String vehicle) {
		analysis.handleEvent(new PersonLeavesVehicleEvent(time, Id.create(person, Person.class), Id.create(vehicle, Vehicle.class)));
	}

	@Test
	void kmHoursPeakAndPassengersFromEvents() {
		analysis.startIteration(0);
		// bus A runs 130 s to 700 s; p1 rides stop 0 to stop 1, p2 rides stop 1 to the end; the driver is not a passenger
		start("A");
		arrive(100, "A", 0);
		board(110, "drv_A", "A");
		board(120, "p1", "A");
		depart(130, "A", 0);
		arrive(400, "A", 1);
		alight(410, "p1", "A");
		board(410, "p2", "A");
		depart(420, "A", 1);
		arrive(700, "A", 2);
		alight(710, "p2", "A");
		// bus B overlaps A from 500 s to 1,000 s, with nobody on board
		start("B");
		arrive(480, "B", 0);
		depart(500, "B", 0);
		arrive(750, "B", 1);
		depart(760, "B", 1);
		arrive(1000, "B", 2);
		// bus C starts after A and B are over: no second peak
		start("C");
		arrive(1100, "C", 0);
		depart(1100, "C", 0);
		arrive(1300, "C", 2);

		List<LineOperation> result = analysis.finish();

		assertThat(result).singleElement().satisfies(op -> {
			assertThat(op.mode()).isEqualTo("bus");
			assertThat(op.lineId()).isEqualTo("L");
			assertThat(op.vehicleKm()).as("three buses, A and B to the last stop (2 km), C to the last stop it reached").isCloseTo(6.0, within(1e-9));
			assertThat(op.vehicleHours()).isCloseTo((570 + 500 + 200) / 3600.0, within(1e-9));
			assertThat(op.peakVehicles()).as("A and B overlap from 500 s to 700 s").isEqualTo(2);
			assertThat(op.passengers()).isEqualTo(2);
			assertThat(op.passengerKm()).isCloseTo(2.0, within(1e-9));
		});
	}

	@Test
	void aRunThatEndsWhenAnotherStartsIsNotAnOverlapAndStateIsCleared() {
		analysis.startIteration(0);
		start("A");
		arrive(0, "A", 0);
		depart(0, "A", 0);
		arrive(600, "A", 2);
		start("B");
		arrive(600, "B", 0);
		depart(600, "B", 0);
		arrive(1200, "B", 2);

		assertThat(analysis.finish()).singleElement().satisfies(op -> assertThat(op.peakVehicles()).isEqualTo(1));

		analysis.startIteration(1);
		assertThat(analysis.finish()).isEmpty();
	}

	@Test
	void aPassengerStillOnBoardRidesToTheLastStopReached() {
		analysis.startIteration(0);
		start("A");
		arrive(0, "A", 0);
		board(1, "p1", "A");
		depart(10, "A", 0);
		arrive(300, "A", 1);

		assertThat(analysis.finish()).singleElement().satisfies(op -> {
			assertThat(op.passengers()).isEqualTo(1);
			assertThat(op.passengerKm()).isCloseTo(1.0, within(1e-9));
		});
	}
}
