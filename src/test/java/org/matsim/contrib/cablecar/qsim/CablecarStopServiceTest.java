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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder.BY_VEHICLE_ID;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import org.assertj.core.util.DoubleComparator;
import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceKey;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.testing.FixedDurationSource;

class CablecarStopServiceTest {

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	private static VisitWindows firstStation(double open, double close) {
		return new VisitWindows(open, open, open, close, true);
	}

	private static double sum(List<ServiceRecord> records, ToDoubleFunction<ServiceRecord> f) {
		return records.stream().mapToDouble(f).sum();
	}

	private static double alightingEnd(FakeStopEngine e) {
		return e.records().stream()
				.filter(r -> r.process() == ServiceProcess.ALIGHTING)
				.mapToDouble(ServiceRecord::virtualEnd)
				.max()
				.orElseThrow();
	}

	@Test
	void t1CapacityOverThreeCabins() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0))
				.cabin("c1", firstStation(20, 28), 0, 0).cabin("c2", firstStation(32, 40), 0, 0).cabin("c3", firstStation(44, 52), 0, 0)
				.waiting(13, 0.0);
		e.run(0, 60, BY_VEHICLE_ID);
		assertThat(List.of(e.boardedBy("c1").size(), e.boardedBy("c2").size(), e.boardedBy("c3").size())).containsExactly(6, 6, 1);
		assertThat(sum(e.boardingRecords(), r -> r.virtualStart() - 0.0)).isEqualTo(386.0);
		assertThat(sum(e.boardingRecords(), r -> r.virtualEnd() - 0.0)).isEqualTo(399.0);
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.FULL);
		assertThat(e.summary("c3").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	@Test
	void t2IntermediateStation() {
		FakeStopEngine e = FakeStopEngine.at("B", 6, constant(1.0))
				.cabin("c1", new VisitWindows(0, 6, 6, 16, true), 3, 1)
				.waiting(10, 0.0);
		e.run(0, 20, BY_VEHICLE_ID);
		assertThat(e.alighted()).isEqualTo(1);
		assertThat(e.boardedBy("c1")).hasSize(3);
		assertThat(e.stillWaiting()).isEqualTo(7);
		assertThat(e.onBoard("c1")).isEqualTo(6);
		assertThat(e.boardingRecords()).allSatisfy(r -> assertThat(r.virtualStart()).isGreaterThanOrEqualTo(alightingEnd(e)));
		assertThat(e.summary("c1")).extracting(VisitSummary::boarded, VisitSummary::alighted, VisitSummary::occupancy,
				VisitSummary::stillWaiting, VisitSummary::reason).containsExactly(3, 1, 6, 7, CloseReason.FULL);
	}

	@Test
	void t3SubSecondDurationsUseTheCarryOverClock() {
		FakeStopEngine e = FakeStopEngine.at("A", 10,
						FixedDurationSource.of(Map.of("p1", 1.0, "p2", 1.4, "p3", 1.7, "p4", 1.5, "p5", 1.6, "p6", 1.8), 1.0))
				.cabin("c1", firstStation(0, 8), 0, 0).cabin("c2", firstStation(12, 20), 0, 0)
				.waiting(6, 0.0);
		e.run(0, 25, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).extracting(p -> e.record(p).virtualEnd())
				.usingElementComparator(new DoubleComparator(1e-9))
				.containsExactly(1.0, 2.4, 4.1, 5.6, 7.2);
		assertThat(e.boardingCallbackTimes()).containsEntry("p1", 1.0).containsEntry("p2", 3.0)
				.containsEntry("p3", 5.0).containsEntry("p4", 6.0).containsEntry("p5", 8.0);
		assertThat(e.durationAssigned()).containsExactly("p6@c1=1.8");
		assertThat(e.record("p6")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart, ServiceRecord::duration)
				.containsExactly("c2", 12.0, 1.8);
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT);
	}

	@Test
	void t4CompletionAtCloseIsAccepted() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, FixedDurationSource.of(Map.of("p1", 4.0, "p2", 4.0, "p3", 0.5), 1.0))
				.cabin("c1", firstStation(0, 8), 0, 0)
				.waiting(3, 0.0);
		e.run(0, 10, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.record("p2").virtualEnd()).isEqualTo(8.0);
		assertThat(e.boardingRecords()).noneMatch(r -> r.passenger().personId().toString().equals("p3"));
		assertThat(e.durationAssigned()).containsExactly("p3@c1=0.5");
	}

	@Test
	void t5HeadDeferral() {
		FixedDurationSource fixed = FixedDurationSource.of(Map.of("p1", 5.0, "p2", 4.0, "p3", 1.0), 1.0);
		Map<ServiceKey, Integer> draws = new HashMap<>();
		ServiceDurationSource counting = (key, model) -> {
			draws.merge(key, 1, Integer::sum);
			return fixed.draw(key, model);
		};
		FakeStopEngine e = FakeStopEngine.at("A", 6, counting)
				.cabin("c1", firstStation(0, 8), 0, 0).cabin("c2", firstStation(12, 20), 0, 0)
				.waiting(3, 0.0);
		e.run(0, 25, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1");
		assertThat(e.records()).noneMatch(r -> r.passenger().personId().toString().equals("p3")
				&& r.vehicleId().toString().equals("c1"));
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT);
		assertThat(e.summary("c1").occupancy()).isEqualTo(1);
		assertThat(e.summary("c1").stillWaiting()).isEqualTo(2);
		assertThat(e.durationAssigned()).containsExactly("p2@c1=4.0");
		// p2 is the head in the calls of seconds 5 to 8 and boards c2: one draw in total
		assertThat(e.boardedBy("c2")).containsExactly("p2", "p3");
		assertThat(e.record("p2")).extracting(r -> r.vehicleId().toString(), ServiceRecord::virtualStart, ServiceRecord::duration)
				.containsExactly("c2", 12.0, 4.0);
		assertThat(draws).containsEntry(new ServiceKey(Id.create("p2", Person.class), 0, "A", ServiceProcess.BOARDING), 1);
		assertThat(draws.values()).allMatch(n -> n == 1);
	}

	@Test
	void t10NoStartBeforeFirstSeen() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, FixedDurationSource.of(Map.of("p1", 1.0, "q", 1.0), 1.0))
				.cabin("c1", firstStation(0, 12), 0, 0)
				.waiting(1, 0.0)
				.joinAfterCalls("q", 5);
		e.run(0, 15, BY_VEHICLE_ID);
		assertThat(e.record("p1").virtualStart()).isEqualTo(0.0);
		assertThat(e.record("q").virtualStart()).isEqualTo(6.0);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "q");
	}

	/** A middle station whose boarding opens after the alighting close: the first boarding waits for the open. */
	@Test
	void earliestStartWaitsForBoardingOpen() {
		FakeStopEngine e = FakeStopEngine.at("B", 6, constant(1.0))
				.cabin("c1", new VisitWindows(0, 3, 5, 15, true), 0, 0)
				.waiting(2, 0.0);
		e.run(0, 20, BY_VEHICLE_ID);
		// the channel is free from 0 and both were seen at 0; only the boarding open holds the start back
		assertThat(e.record("p1").virtualStart()).isEqualTo(5.0);
		assertThat(e.record("p2").virtualStart()).isEqualTo(6.0);
		assertThat(e.boardingCallbackTimes()).containsEntry("p1", 6.0).containsEntry("p2", 7.0);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
	}

	@Test
	void aFirstCallAfterTheArrivalIsRefused() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0))
				.cabin("c1", firstStation(0, 10), 0, 0)
				.waiting(1, 0.0);
		assertThatThrownBy(() -> e.handle("c1", 1))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("first call for c1 at A at 1.0 instead of the arrival 0.0");
		assertThat(e.records()).isEmpty();
	}

	@Test
	void aCallAfterTheVisitClosedIsRefused() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0))
				.cabin("c1", firstStation(0, 10), 0, 0)
				.waiting(1, 0.0);
		e.run(0, 10, BY_VEHICLE_ID);
		assertThat(e.closeSecond("c1")).isEqualTo(10);
		assertThatThrownBy(() -> e.handle("c1", 11))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("visit of c1 at A is already closed");
		assertThat(e.boardedBy("c1")).containsExactly("p1");
	}

	@Test
	void alightingThatDoesNotFitAborts() {
		FakeStopEngine e = FakeStopEngine.at("B", 6, FixedDurationSource.of(Map.of(), 3.0))
				.cabin("c1", new VisitWindows(0, 2, 2, 10, true), 0, 1);
		assertThatThrownBy(() -> e.run(0, 10, BY_VEHICLE_ID))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("person c1_a1")
				.hasMessageContaining("vehicle c1")
				.hasMessageContaining("stop B");
	}
}
