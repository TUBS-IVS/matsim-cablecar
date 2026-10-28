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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** Baseline: the cable car as an ordinary deterministic line under stock SBB and the default stop handler. */
class GridBaselineTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void ptTutorialLoadsFromMatsimExamples() {
		Scenario s = CreateCablecarGridExample.createBaseScenario(CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		assertThat(s.getNetwork().getNodes()).hasSize(19);
		assertThat(s.getNetwork().getLinks()).hasSize(54);
		assertThat(blueLineVehicleIds(s)).doesNotHaveDuplicates().hasSize(blueLineDepartureCount(s));
	}

	@Test
	void cablecarRunsOnScheduleWithStockSbb() {
		Run run = runPlainCablecar(15);
		Scenario scenario = run.scenario();
		RecordedEvents events = run.events();

		assertThat(cablecarDepartures(events)).isNotEmpty();
		// Nobody boards at B, so stock SBB keeps the cabins exactly on the schedule there.
		assertThat(cablecarDepartures(events)).filteredOn(e -> e.getFacilityId().toString().equals("cc_AC_B")).isNotEmpty().allSatisfy(e ->
			assertThat(e.getTime()).isEqualTo(scheduledDeparture(scenario, e.getVehicleId(), e.getFacilityId())));
		// At A the cabins never leave early.
		assertThat(cablecarDepartures(events)).allSatisfy(e ->
			assertThat(e.getTime()).isGreaterThanOrEqualTo(scheduledDeparture(scenario, e.getVehicleId(), e.getFacilityId())));
		assertThat(activityStarts(events, "w")).hasSize(15);
		assertThat(arrivalsOfVehiclesStartingWith(events, "tr_")).isNotEmpty();
	}

	@Test
	void emptyCablecarDepartsExactlyOnScheduleWithStockSbb() {
		Run run = runPlainCablecar(0);
		Scenario scenario = run.scenario();
		RecordedEvents events = run.events();

		assertThat(cablecarDepartures(events)).isNotEmpty().allSatisfy(e ->
			assertThat(e.getTime()).isEqualTo(scheduledDeparture(scenario, e.getVehicleId(), e.getFacilityId())));
	}

	/**
	 * Documents why the extension needs its own stop handler: with the default stop handler (the core binds
	 * ComplexTransitStopHandlerFactory when transit runs in the mobsim), boarding takes the vehicle type's access
	 * time per passenger and keeps a cabin at the stop past its scheduled departure, so cabins that meet waiting
	 * passengers leave late.
	 *
	 * <p>This test pins the behavior of stock SBB with the default handler and nothing else. With the cable car module
	 * every departure is exact for the same population; see
	 * {@code GridOperationTest.everyCablecarDepartureIsOnScheduleWithTheModule}.
	 */
	@Test
	void defaultStopHandlerDelaysCabinsThatMeetWaitingPassengers() {
		Run run = runPlainCablecar(15);
		Scenario scenario = run.scenario();
		RecordedEvents events = run.events();

		assertThat(cablecarDepartures(events)).anySatisfy(e ->
			assertThat(e.getTime()).isGreaterThan(scheduledDeparture(scenario, e.getVehicleId(), e.getFacilityId())));
	}

	private record Run(Scenario scenario, RecordedEvents events) {
	}

	private Run runPlainCablecar(int travelers) {
		Scenario scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", travelers, Time.parseTime("07:00:00"), 4.0, "fixed_");
		return new Run(scenario, SimulationRun.run(scenario));
	}

	private static TransitLine blueLine(Scenario s) {
		return s.getTransitSchedule().getTransitLines().get(Id.create("Blue Line", TransitLine.class));
	}

	private static List<Id<Vehicle>> blueLineVehicleIds(Scenario s) {
		return blueLine(s).getRoutes().values().stream()
			.flatMap(r -> r.getDepartures().values().stream()).map(Departure::getVehicleId).toList();
	}

	private static int blueLineDepartureCount(Scenario s) {
		return blueLine(s).getRoutes().values().stream().mapToInt(r -> r.getDepartures().size()).sum();
	}

	private static List<VehicleDepartsAtFacilityEvent> cablecarDepartures(RecordedEvents events) {
		return events.ofType(VehicleDepartsAtFacilityEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_")).toList();
	}

	private static List<ActivityStartEvent> activityStarts(RecordedEvents events, String type) {
		return events.ofType(ActivityStartEvent.class).stream().filter(e -> e.getActType().equals(type)).toList();
	}

	private static List<VehicleArrivesAtFacilityEvent> arrivalsOfVehiclesStartingWith(RecordedEvents events, String prefix) {
		return events.ofType(VehicleArrivesAtFacilityEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith(prefix)).toList();
	}

	/** Scheduled departure of a vehicle at a facility: the departure time of its run plus the stop's departure offset. */
	private static double scheduledDeparture(Scenario s, Id<Vehicle> vehicleId, Id<TransitStopFacility> facilityId) {
		for (TransitLine line : s.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (Departure d : route.getDepartures().values()) {
					if (!d.getVehicleId().equals(vehicleId)) {
						continue;
					}
					for (TransitRouteStop stop : route.getStops()) {
						if (stop.getStopFacility().getId().equals(facilityId)) {
							return d.getDepartureTime() + stop.getDepartureOffset().seconds();
						}
					}
				}
			}
		}
		throw new IllegalStateException("No schedule entry for " + vehicleId + " at " + facilityId);
	}
}
