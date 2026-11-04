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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.contrib.cablecar.analysis.FeederVisitAnalysis.Visit;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** The pt visits at the feeder stops of the grid and their alightings (design sections 5 and 9). */
class FeederVisitAnalysisTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private FeederVisitAnalysis analysis;

	@BeforeEach
	void grid() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		analysis = new FeederVisitAnalysis(index, scenario);
	}

	@Test
	void visitsAtTheFeederStops() {
		analysis.startIteration(0);
		process(dayEvents());
		assertThat(analysis.feederStops().radius()).isEqualTo(200.0);
		assertThat(analysis.finish()).containsExactly(
				visit("FA", "bus_F_0", "feeder", "F", 21810, 21812, 3), // x1, x2, x3; not the driver, not x4
				visit("DA", "bus_D_0", "direct", "D", 22000, Double.NaN, 0), // open at the end
				visit("FA", "bus_F_0", "feeder", "F", 22500, 22501, 1), // the second visit of one vehicle
				visit("FA", "bus_F_1", "feeder", "F", 23000, 23001, 0)); // line and route from the schedule
	}

	@Test
	void finishDoesNotChangeTheState() {
		analysis.startIteration(0);
		process(dayEvents());
		List<Visit> first = analysis.finish();
		assertThat(analysis.finish()).isEqualTo(first);
		process(new VehicleDepartsAtFacilityEvent(22100, Id.createVehicleId("bus_D_0"), Id.create("DA", TransitStopFacility.class), 0));
		assertThat(analysis.finish().get(1).departure()).isEqualTo(22100.0);
	}

	@Test
	void startIterationClearsTheIteration() {
		analysis.startIteration(0);
		process(dayEvents());
		analysis.startIteration(1);
		process(new PersonLeavesVehicleEvent(30000, Id.createPersonId("x9"), Id.createVehicleId("bus_D_0")));
		assertThat(analysis.finish()).isEmpty();
	}

	// --- helpers -------------------------------------------------------------------------------------------------

	/** The events of the table in the task brief. */
	private static Event[] dayEvents() {
		return new Event[] {
				driver("pt_bus_F_0", "bus_F_0", "feeder", "F"),
				driver("pt_bus_D_0", "bus_D_0", "direct", "D"),
				arrives(21600, "bus_F_0", "F0"),
				departs(21600, "bus_F_0", "F0"),
				arrives(21810, "bus_F_0", "FA"),
				leaves(21810, "x1", "bus_F_0"),
				leaves(21810, "x2", "bus_F_0"),
				leaves(21811, "pt_bus_F_0", "bus_F_0"),
				leaves(21811, "x3", "bus_F_0"),
				departs(21812, "bus_F_0", "FA"),
				leaves(21900, "x4", "bus_F_0"),
				arrives(22000, "bus_D_0", "DA"),
				arrives(22500, "bus_F_0", "FA"),
				leaves(22500, "x5", "bus_F_0"),
				departs(22501, "bus_F_0", "FA"),
				arrives(23000, "bus_F_1", "FA"),
				departs(23001, "bus_F_1", "FA"),
		};
	}

	private void process(Event... events) {
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler(analysis);
		manager.initProcessing();
		for (Event e : events) {
			manager.processEvent(e);
		}
		manager.finishProcessing();
	}

	private static TransitDriverStartsEvent driver(String driver, String vehicle, String line, String route) {
		return new TransitDriverStartsEvent(0, Id.createPersonId(driver), Id.createVehicleId(vehicle),
				Id.create(line, TransitLine.class), Id.create(route, TransitRoute.class), Id.create("0", Departure.class));
	}

	private static VehicleArrivesAtFacilityEvent arrives(double time, String vehicle, String stop) {
		return new VehicleArrivesAtFacilityEvent(time, Id.createVehicleId(vehicle), Id.create(stop, TransitStopFacility.class), 0);
	}

	private static VehicleDepartsAtFacilityEvent departs(double time, String vehicle, String stop) {
		return new VehicleDepartsAtFacilityEvent(time, Id.createVehicleId(vehicle), Id.create(stop, TransitStopFacility.class), 0);
	}

	private static PersonLeavesVehicleEvent leaves(double time, String person, String vehicle) {
		return new PersonLeavesVehicleEvent(time, Id.createPersonId(person), Id.createVehicleId(vehicle));
	}

	private static Visit visit(String stop, String vehicle, String line, String route, double arrival, double departure,
			int alighting) {
		return new Visit(Id.create(stop, TransitStopFacility.class), Id.create(vehicle, Vehicle.class),
				Id.create(line, TransitLine.class), Id.create(route, TransitRoute.class), arrival, departure, alighting);
	}
}
