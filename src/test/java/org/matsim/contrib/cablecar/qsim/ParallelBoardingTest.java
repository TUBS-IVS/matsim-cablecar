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
		assertThat(e.boardedBy("X")).containsExactly("p1", "p2", "p3", "p4", "p5", "p6");
		assertThat(e.boardedBy("Y")).containsExactly("p7", "p8", "p9", "p10", "p11");
		assertThat(e.record("p7").virtualStart()).isEqualTo(15.0);
		assertThat(e.summary("Y").reason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT); // p12 would end at 33 > 32
		assertThat(e.boardingRecords()).extracting(r -> r.passenger().personId()).doesNotHaveDuplicates();
	}

	@Test
	void headGoesToTheCabinThatClosesFirst() {
		for (CallOrder order : CallOrder.values()) {
			FakeStopEngine e = overlapping();
			e.run(0, 40, order);
			// Y is open with an idle channel from 12 to 15, but p5 and p6 fit into X, which closes first
			assertThat(e.record("p5")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p5, %s", order).containsExactly("X", 12.0);
			assertThat(e.record("p6")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart)
					.as("p6, %s", order).containsExactly("X", 15.0);
			assertThat(e.boardingRecords()).filteredOn(r -> r.vehicleId().toString().equals("Y"))
					.as("Y, %s", order).allSatisfy(r -> assertThat(r.virtualStart()).isGreaterThanOrEqualTo(15.0));
		}
	}

	@Test
	void callOrderDoesNotChangeVirtualTimes() {
		FakeStopEngine byId = overlapping();
		byId.run(0, 40, BY_VEHICLE_ID);
		FakeStopEngine reverse = overlapping();
		reverse.run(0, 40, REVERSE);
		assertThat(services(reverse)).hasSize(11).containsExactlyInAnyOrderElementsOf(services(byId));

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
		assertThat(parallelBoardings).isEqualTo(11);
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
