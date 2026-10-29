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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.Event;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.FacilityOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.Result;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.RouteOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/**
 * The operation analysis on synthetic events at the stops of the grid line {@code L1}: route AC runs A, B, C and route CA
 * runs C, B, A, the cabins hold 10 and follow a 12 s headway (3000 persons per hour). Section AB is 1540 m long,
 * section BC {@code hypot(1400, 500)} m.
 */
class CablecarOperationAnalysisTest {

	private static final Id<TransitStopFacility> AC_A = facility("cc_AC_A");
	private static final Id<TransitStopFacility> AC_B = facility("cc_AC_B");
	private static final Id<TransitStopFacility> AC_C = facility("cc_AC_C");
	private static final Id<TransitStopFacility> CA_C = facility("cc_CA_C");
	private static final Id<TransitStopFacility> CA_B = facility("cc_CA_B");
	private static final Id<TransitStopFacility> CA_A = facility("cc_CA_A");

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private CablecarOperationAnalysis analysis;

	@BeforeEach
	void setUp() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		analysis = new CablecarOperationAnalysis(index, spec, scenario.getNetwork());
	}

	@Test
	void operationOfOneHour() {
		Result r = run(oneHour());

		RouteOperation ac = r.routes().get(0);
		assertThat(ac.routeId()).isEqualTo("AC");
		assertThat(ac.cabinRuns()).isEqualTo(2);
		assertThat(ac.cabinKm()).isCloseTo((1540 + Math.hypot(1400, 500)) / 1000, within(1e-9));
		assertThat(ac.cabinHours()).isCloseTo((22148 - 21628) / 3600.0, within(1e-9));
		assertThat(ac.nominalCapacityPerHour()).isEqualTo(3000.0);
		assertThat(r.routes().get(1).cabinRuns()).isZero();                 // CA
		FacilityOperation a = facility(r, "cc_AC_A");
		assertThat(a.visits()).isEqualTo(2);
		assertThat(a.visitsByReason()).containsEntry(CloseReason.HEAD_DID_NOT_FIT, 1).containsEntry(CloseReason.FULL, 1)
			.containsEntry(CloseReason.QUEUE_EMPTY, 0).hasSize(CloseReason.values().length);
		assertThat(a.leftWithFreeSeatsWhileWaiting()).isEqualTo(1);
		assertThat(a.meanOccupancyAtDeparture()).isEqualTo(7.0);
		assertThat(facility(r, "cc_AC_B").meanOccupancyAtDeparture()).isEqualTo(6.0);
		assertThat(facility(r, "cc_AC_C").meanOccupancyAtDeparture()).isNaN();   // C only alights
		assertThat(r.sectionHours()).containsExactly(
			new SectionHour("L1", "AC", "AB", "A", "B", 6, 14, 2, 20, 3000.0),
			new SectionHour("L1", "AC", "BC", "B", "C", 6, 6, 1, 10, 3000.0));
	}

	@Test
	void startIterationClearsEverything() {
		Result before = run(oneHour());
		assertThat(before.sectionHours()).isNotEmpty();

		analysis.startIteration(1);
		// the cabins of the previous iteration arrive again: any state that survived would count them
		process(arrives(30000, "cc_AC_1", AC_B), arrives(30100, "cc_AC_0", AC_C));

		assertAllZero(analysis.finish());
	}

	@Test
	void everyRouteAndStopIsListedInTheOrderOfTheSpecification() {
		Result r = run();

		assertThat(r.routes()).extracting(RouteOperation::lineId, RouteOperation::routeId, RouteOperation::capacity,
				RouteOperation::nominalCapacityPerHour)
			.containsExactly(tuple("L1", "AC", 10, 3000.0), tuple("L1", "CA", 10, 3000.0));
		assertThat(r.facilities()).extracting(FacilityOperation::lineId, FacilityOperation::routeId,
				FacilityOperation::stationId, FacilityOperation::facilityId)
			.containsExactly(tuple("L1", "AC", "A", AC_A), tuple("L1", "AC", "B", AC_B), tuple("L1", "AC", "C", AC_C),
				tuple("L1", "CA", "C", CA_C), tuple("L1", "CA", "B", CA_B), tuple("L1", "CA", "A", CA_A));
		assertThat(r.facilities()).allSatisfy(f -> assertThat(f.visitsByReason()).hasSize(CloseReason.values().length));
		assertThat(r.sectionHours()).isEmpty();
	}

	@Test
	void onlyTheCabinsOfTheRouteCount() {
		Result r = run(
			// a bus at a cable car facility
			arrives(21600, "bus_F_0", AC_A), closed(21624, "bus_F_0", AC_A, 4, 0, 4, 2, CloseReason.FULL),
			departs(21628, "bus_F_0", AC_A),
			// a cabin of route AC at facilities of route CA
			departs(21640, "cc_AC_1", CA_B), closed(21650, "cc_AC_1", CA_B, 3, 0, 3, 0, CloseReason.QUEUE_EMPTY),
			arrives(21868, "bus_F_0", AC_B), arrives(21880, "cc_AC_1", CA_A));

		assertAllZero(r);
	}

	@Test
	void theReverseRouteRunsAlongItsSectionsInItsOwnDirection() {
		Result r = run(
			arrives(28770, "cc_CA_0", CA_C), closed(28794, "cc_CA_0", CA_C, 5, 0, 5, 0, CloseReason.QUEUE_EMPTY),
			departs(28798, "cc_CA_0", CA_C),
			arrives(29038, "cc_CA_0", CA_B), closed(29074, "cc_CA_0", CA_B, 2, 1, 6, 0, CloseReason.QUEUE_EMPTY),
			departs(29078, "cc_CA_0", CA_B),
			arrives(29318, "cc_CA_0", CA_A), closed(29330, "cc_CA_0", CA_A, 0, 6, 0, 0, CloseReason.TERMINUS));

		assertThat(r.routes().get(0).cabinRuns()).isZero();
		RouteOperation ca = r.routes().get(1);
		assertThat(ca.cabinRuns()).isEqualTo(1);
		assertThat(ca.cabinKm()).isCloseTo((Math.hypot(1400, 500) + 1540) / 1000, within(1e-9));
		assertThat(ca.cabinHours()).isCloseTo((29318 - 28798) / 3600.0, within(1e-9));
		// the sections come in the order of the route and keep its direction, their ids are those of the specification
		assertThat(r.sectionHours()).containsExactly(
			new SectionHour("L1", "CA", "BC", "C", "B", 7, 5, 1, 10, 3000.0),
			new SectionHour("L1", "CA", "AB", "B", "A", 8, 6, 1, 10, 3000.0));
	}

	@Test
	void cabinsCountWhatTheyTraverseAfterTheirFirstDeparture() {
		Result r = run(
			// cc_AC_2 leaves A and arrives at C without a visit at B: it ran, but traversed no section
			departs(21650, "cc_AC_2", AC_A),
			// cc_AC_3 was at B before its first departure, which is no part of the run
			arrives(21700, "cc_AC_3", AC_B), departs(21740, "cc_AC_3", AC_B),
			arrives(21900, "cc_AC_2", AC_C), arrives(21980, "cc_AC_3", AC_C));

		RouteOperation ac = r.routes().get(0);
		assertThat(ac.cabinRuns()).isEqualTo(2);
		assertThat(ac.cabinKm()).isCloseTo(Math.hypot(1400, 500) / 1000, within(1e-9));
		assertThat(ac.cabinHours()).isCloseTo(((21900 - 21650) + (21980 - 21740)) / 3600.0, within(1e-9));
	}

	@Test
	void sectionHoursFollowTheClockAndSkipHoursWithoutVisits() {
		Result r = run(
			closed(21599.5, "cc_AC_0", AC_A, 2, 0, 2, 0, CloseReason.QUEUE_EMPTY),
			closed(21600, "cc_AC_1", AC_A, 3, 0, 3, 0, CloseReason.QUEUE_EMPTY),
			closed(28800, "cc_AC_2", AC_A, 4, 0, 4, 0, CloseReason.QUEUE_EMPTY),
			// the last stop starts no section
			closed(32400, "cc_AC_3", AC_C, 0, 4, 0, 0, CloseReason.TERMINUS));

		assertThat(r.sectionHours()).containsExactly(
			new SectionHour("L1", "AC", "AB", "A", "B", 5, 2, 1, 10, 3000.0),
			new SectionHour("L1", "AC", "AB", "A", "B", 6, 3, 1, 10, 3000.0),
			new SectionHour("L1", "AC", "AB", "A", "B", 8, 4, 1, 10, 3000.0));
		assertThat(facility(r, "cc_AC_C").visits()).isEqualTo(1);
	}

	@Test
	void aCabinLeavesWithFreeSeatsOnlyIfSomeoneWaits() {
		Result r = run(
			closed(21624, "cc_AC_0", AC_B, 1, 0, 4, 0, CloseReason.QUEUE_EMPTY),     // free seats, nobody waits
			closed(21636, "cc_AC_1", AC_B, 10, 0, 10, 3, CloseReason.FULL),          // somebody waits, no free seat
			closed(21648, "cc_AC_2", AC_B, 1, 0, 9, 1, CloseReason.HEAD_DID_NOT_FIT)); // somebody waits, one free seat

		FacilityOperation b = facility(r, "cc_AC_B");
		assertThat(b.visits()).isEqualTo(3);
		assertThat(b.leftWithFreeSeatsWhileWaiting()).isEqualTo(1);
		assertThat(b.meanOccupancyAtDeparture()).isEqualTo(23.0 / 3);
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	/** The cabins {@code cc_AC_0} (A, B, C) and {@code cc_AC_1} (leaves A and is not seen again) in time order. */
	private static Event[] oneHour() {
		return new Event[] {
			arrives(21600, "cc_AC_0", AC_A),
			arrives(21612, "cc_AC_1", AC_A),
			closed(21624, "cc_AC_0", AC_A, 4, 0, 4, 2, CloseReason.HEAD_DID_NOT_FIT),
			departs(21628, "cc_AC_0", AC_A),
			closed(21636, "cc_AC_1", AC_A, 10, 0, 10, 5, CloseReason.FULL),
			departs(21640, "cc_AC_1", AC_A),
			arrives(21868, "cc_AC_0", AC_B),
			closed(21904, "cc_AC_0", AC_B, 3, 1, 6, 0, CloseReason.QUEUE_EMPTY),
			departs(21908, "cc_AC_0", AC_B),
			arrives(22148, "cc_AC_0", AC_C),
			closed(22160, "cc_AC_0", AC_C, 0, 6, 0, 0, CloseReason.TERMINUS)
		};
	}

	/** Starts iteration 0, sends the events and finishes. */
	private Result run(Event... events) {
		analysis.startIteration(0);
		process(events);
		return analysis.finish();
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

	private static void assertAllZero(Result r) {
		assertThat(r.routes()).hasSize(2).allSatisfy(route -> {
			assertThat(route.cabinRuns()).isZero();
			assertThat(route.cabinKm()).isZero();
			assertThat(route.cabinHours()).isZero();
		});
		assertThat(r.facilities()).hasSize(6).allSatisfy(f -> {
			assertThat(f.visits()).isZero();
			assertThat(f.visitsByReason().values()).containsOnly(0);
			assertThat(f.leftWithFreeSeatsWhileWaiting()).isZero();
			assertThat(f.meanOccupancyAtDeparture()).isNaN();
		});
		assertThat(r.sectionHours()).isEmpty();
	}

	private static FacilityOperation facility(Result result, String facilityId) {
		return result.facilities().stream().filter(f -> f.facilityId().toString().equals(facilityId)).findFirst().orElseThrow();
	}

	private static Id<TransitStopFacility> facility(String id) {
		return Id.create(id, TransitStopFacility.class);
	}

	private static VehicleArrivesAtFacilityEvent arrives(double time, String vehicle, Id<TransitStopFacility> facility) {
		return new VehicleArrivesAtFacilityEvent(time, Id.createVehicleId(vehicle), facility, 0.0);
	}

	private static VehicleDepartsAtFacilityEvent departs(double time, String vehicle, Id<TransitStopFacility> facility) {
		return new VehicleDepartsAtFacilityEvent(time, Id.createVehicleId(vehicle), facility, 0.0);
	}

	private static CablecarStopVisitClosedEvent closed(double time, String vehicle, Id<TransitStopFacility> facility,
			int boarded, int alighted, int occupancy, int stillWaiting, CloseReason reason) {
		return new CablecarStopVisitClosedEvent(time, Id.createVehicleId(vehicle), facility, boarded, alighted, occupancy,
			stillWaiting, reason);
	}
}
