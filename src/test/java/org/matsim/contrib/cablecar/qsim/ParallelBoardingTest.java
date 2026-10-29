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
import static org.assertj.core.api.Assertions.tuple;
import static org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder.BY_VEHICLE_ID;
import static org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder.REVERSE;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** T22: several cabins of one stop board in parallel from one queue (§5.5). */
class ParallelBoardingTest {

	private record Service(String person, String vehicle, double start, double end) {
	}

	private static final ServiceDurationSource THREE_SECONDS = (key, model) -> 3.0;

	private static VisitWindows firstStation(double open, double close) {
		return new VisitWindows(open, open, open, close, true);
	}

	/** Cabin X boards from 0 to 20, cabin Y from 12 to 32. */
	private static FakeStopEngine overlapping() {
		return FakeStopEngine.at("A", 6, THREE_SECONDS)
				.cabin("X", firstStation(0, 20), 0, 0).cabin("Y", firstStation(12, 32), 0, 0)
				.waiting(14, 0.0);
	}

	/** Cabin X boards from 0 to 12, cabin Y from 12 to 24: X closes in the second in which Y opens. */
	private static FakeStopEngine touching() {
		return FakeStopEngine.at("A", 6, THREE_SECONDS)
				.cabin("X", firstStation(0, 12), 0, 0).cabin("Y", firstStation(12, 24), 0, 0)
				.waiting(14, 0.0);
	}

	private static List<Service> services(FakeStopEngine e) {
		return e.records().stream()
				.map(r -> new Service(r.passenger().personId().toString(), r.vehicleId().toString(), r.virtualStart(), r.virtualEnd()))
				.toList();
	}

	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void overlappingWindowsServeOneQueue(CallOrder order) {
		FakeStopEngine e = overlapping();
		e.run(0, 40, order);
		assertThat(e.boardedBy("X")).containsExactly("p1", "p2", "p3", "p4", "p5", "p7");
		assertThat(e.boardedBy("Y")).containsExactly("p6", "p8", "p9", "p10", "p11", "p12");
		assertThat(e.summary("X").reason()).isEqualTo(CloseReason.FULL);
		assertThat(e.summary("Y").reason()).isEqualTo(CloseReason.FULL);
		assertThat(e.boardingRecords()).hasSize(12);
		assertThat(e.boardingRecords()).extracting(r -> r.passenger().personId()).doesNotHaveDuplicates();
		assertThat(e.stillWaiting()).isEqualTo(2); // p13 and p14 find no seat
	}

	/** The head goes to the cabin where it can start first; a tie goes to the cabin that closes first. */
	@Test
	void headGoesToTheCabinWhereItStartsFirst() {
		for (CallOrder order : CallOrder.values()) {
			FakeStopEngine e = overlapping();
			e.run(0, 40, order);
			// at 12 both doors are free: a tie, and X closes first
			assertThat(e.record("p5")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p5, %s", order).containsExactly("X", 12.0);
			// X's door is busy with p5 until 15, Y's door is free
			assertThat(e.record("p6")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p6, %s", order).containsExactly("Y", 12.0);
			// at 15 both doors are free again: a tie, and X closes first
			assertThat(e.record("p7")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p7, %s", order).containsExactly("X", 15.0);
			// X's door is busy with p7 (and X has no seat left), Y's door is free
			assertThat(e.record("p8")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p8, %s", order).containsExactly("Y", 15.0);
		}
	}

	/**
	 * Owner decision 2026-10-29: a station is built so that a full cabin can board. In a permanent queue with 10 seats,
	 * a boarding time of 1.5 s, a cabin every 12 s and boarding windows of two headways, every cabin fills up.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void aPermanentQueueFillsEveryCabin(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("A", 10, (key, model) -> 1.5);
		for (int k = 0; k < 8; k++) {
			e.cabin("C" + k, firstStation(12.0 * k, 12.0 * k + 24), 0, 0);
		}
		e.waiting(100, 0.0);
		e.run(0, 120, order);
		for (int k = 0; k < 8; k++) {
			assertThat(e.boardedBy("C" + k)).as("C%d, %s", k, order).hasSize(10);
			assertThat(e.summary("C" + k).reason()).as("C%d, %s", k, order).isEqualTo(CloseReason.FULL);
		}
		assertThat(e.boardingRecords()).hasSize(80).extracting(r -> r.passenger().personId()).doesNotHaveDuplicates();
		assertThat(e.stillWaiting()).isEqualTo(20);
	}

	/**
	 * A middle station: each cabin brings one through passenger and two who alight here (1 s each), and boards for
	 * 2 s per person. X alights from 0 to 4 and boards from 4 to 20, Y alights from 8 to 10 and boards from 10 to 28.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void middleStationWithAlightingThroughPassengersAndOverlappingWindows(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("B", 6,
						(key, model) -> key.process() == ServiceProcess.ALIGHTING ? 1.0 : 2.0)
				.cabin("X", new VisitWindows(0, 4, 4, 20, true), 1, 2)
				.cabin("Y", new VisitWindows(8, 10, 10, 28, true), 1, 2)
				.waiting(12, 0.0);
		e.run(0, 30, order);
		assertThat(e.records()).filteredOn(r -> r.process() == ServiceProcess.ALIGHTING)
				.extracting(r -> r.passenger().personId().toString(), r -> r.vehicleId().toString(),
						ServiceRecord::virtualStart)
				.as("alightings, %s", order)
				.containsExactlyInAnyOrder(tuple("X_a1", "X", 0.0), tuple("X_a2", "X", 1.0),
						tuple("Y_a1", "Y", 8.0), tuple("Y_a2", "Y", 9.0));
		// X boards p1 to p4 from 4 on; Y opens at 10 while X's door is busy with p4 until 12, so p5 starts in Y
		assertThat(e.record("p5")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
				.as("p5, %s", order).containsExactly("Y", 10.0);
		// at 12 both doors are free: a tie, and X closes first; Y boards p7 at the same time
		assertThat(e.record("p6")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
				.as("p6, %s", order).containsExactly("X", 12.0);
		assertThat(e.record("p7")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
				.as("p7, %s", order).containsExactly("Y", 12.0);
		assertThat(e.boardedBy("X")).as("X, %s", order).containsExactly("p1", "p2", "p3", "p4", "p6");
		assertThat(e.boardedBy("Y")).as("Y, %s", order).containsExactly("p5", "p7", "p8", "p9", "p10");
		// the through passengers ride on, everyone alighting here got off
		assertThat(e.onBoardIds("X")).as("X on board, %s", order).hasSize(6).contains("X_t1")
				.noneMatch(p -> p.startsWith("X_a"));
		assertThat(e.onBoardIds("Y")).as("Y on board, %s", order).hasSize(6).contains("Y_t1")
				.noneMatch(p -> p.startsWith("Y_a"));
		assertThat(e.alighted()).isEqualTo(4);
		assertThat(e.summary("X")).extracting(VisitSummary::boarded, VisitSummary::alighted, VisitSummary::reason)
				.as("X, %s", order).containsExactly(5, 2, CloseReason.FULL);
		assertThat(e.summary("Y")).extracting(VisitSummary::boarded, VisitSummary::alighted, VisitSummary::reason)
				.as("Y, %s", order).containsExactly(5, 2, CloseReason.FULL);
		assertThat(e.stillWaiting()).isEqualTo(2);
	}

	/**
	 * Pins a known call-order dependence (task-6 report, "Invariant (5) fails"). In its closing call at 2, X completes
	 * p2, but the engine cut X's candidate list to its free seats at the start of the call: [p2, p3]. p3 is in service
	 * in Y, and p4 is not in the list, so X closes without a head. Called after Y in that second, X starts p4 at 1.2,
	 * as the earliest-start rule asks. Task 28 takes the queue head from the full waiting list and flips this test to
	 * the single outcome of the reverse order.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void aClosingCabinCanMissTheHeadDependingOnTheCallOrder(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("A", 3, (key, model) -> 0.6)
				.cabin("X", firstStation(0, 2), 0, 0).cabin("Y", firstStation(1, 6), 0, 0)
				.waiting(4, 0.0);
		e.run(0, 8, order);
		assertThat(e.record("p3")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
				.containsExactly("Y", 1.0);
		if (order == BY_VEHICLE_ID) {
			assertThat(e.boardedBy("X")).containsExactly("p1", "p2");
			assertThat(e.boardedBy("Y")).containsExactly("p3", "p4");
			assertThat(e.record("p4")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.containsExactly("Y", 1.6);
		} else {
			assertThat(e.boardedBy("X")).containsExactly("p1", "p2", "p4");
			assertThat(e.boardedBy("Y")).containsExactly("p3");
			assertThat(e.record("p4")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.containsExactly("X", 1.2);
		}
	}

	@Test
	void callOrderDoesNotChangeVirtualTimes() {
		FakeStopEngine byId = overlapping();
		byId.run(0, 40, BY_VEHICLE_ID);
		FakeStopEngine reverse = overlapping();
		reverse.run(0, 40, REVERSE);
		assertThat(services(reverse)).hasSize(12).containsExactlyInAnyOrderElementsOf(services(byId));

		FakeStopEngine touchingById = touching();
		touchingById.run(0, 40, BY_VEHICLE_ID);
		FakeStopEngine touchingReverse = touching();
		touchingReverse.run(0, 40, REVERSE);
		assertThat(services(touchingReverse)).hasSize(8).containsExactlyInAnyOrderElementsOf(services(touchingById));
	}

	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void touchingWindowsNeverSelectAPersonTwice(CallOrder order) {
		FakeStopEngine e = touching();
		e.run(0, 40, order);
		assertThat(e.boardedBy("X")).containsExactly("p1", "p2", "p3", "p4");
		assertThat(e.boardedBy("Y")).containsExactly("p5", "p6", "p7", "p8");
		assertThat(e.records()).extracting(r -> r.passenger().personId()).doesNotHaveDuplicates();
	}

	@Test
	void parallelBoardingBeatsOneCabinAtATime() {
		FakeStopEngine parallel = overlapping();
		parallel.run(0, 40, BY_VEHICLE_ID);
		FakeStopEngine oneAtATime = touching();
		oneAtATime.run(0, 40, BY_VEHICLE_ID);
		int parallelBoardings = parallel.boardedBy("X").size() + parallel.boardedBy("Y").size();
		int oneAtATimeBoardings = oneAtATime.boardedBy("X").size() + oneAtATime.boardedBy("Y").size();
		assertThat(parallelBoardings).isEqualTo(12);
		assertThat(oneAtATimeBoardings).isEqualTo(8);
		assertThat(parallelBoardings).isGreaterThan(oneAtATimeBoardings);
	}

	@Test
	void stationStatesAreSharedPerFacility() {
		CablecarStationStates states = new CablecarStationStates();
		CablecarStationState a = states.of(Id.create("A", TransitStopFacility.class));
		assertThat(states.of(Id.create("A", TransitStopFacility.class))).isSameAs(a);
		assertThat(states.of(Id.create("B", TransitStopFacility.class))).isNotSameAs(a);
	}
}
