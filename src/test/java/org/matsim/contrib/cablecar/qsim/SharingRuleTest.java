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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.matsim.contrib.cablecar.config.StochasticSharing;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;

/** T23–T25: the sharing rule limits how far a cabin fills while the queue is short (§5.7). */
class SharingRuleTest {

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	private static VisitWindows firstStation(double open, double close) {
		return new VisitWindows(open, open, open, close, true);
	}

	private static SharingRule rule(int partySize, int aloneUpToQueue, int fullFromQueue) {
		return new SharingRule("r", partySize, aloneUpToQueue, fullFromQueue);
	}

	@Test
	void lastPlaceAndIntermediatePlacesFollowTheCumulativeLogisticCurve() {
		StochasticSharing sharing = new StochasticSharing();
		for (int behind : new int[] {0, 4, 8}) {
			for (int occupied = 1; occupied < 8; occupied++) {
				double p = 1 / (1 + Math.exp(-(2.6 + 2.8 * behind / 8 - 4.0 * occupied / 7)));
				for (double u : new double[] {p - 0.000001, p + 0.000001}) {
					assertThat(sharing.accepts(occupied, 8, behind, Math.log(u / (1 - u)))).isEqualTo(u < p);
				}
			}
		}
		assertThat(sharing.accepts(0, 1, 0, 100)).isTrue();
	}

	@Test
	void onlyPeopleBehindTheHeadIncreasePressureAndALaterArrivalCanReopenTheCabin() {
		StochasticSharing sharing = new StochasticSharing();
		sharing.addParam("alpha", "-50");
		sharing.addParam("beta", "600");
		sharing.addParam("gamma", "0");
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1)).withStochasticSharing(sharing, 42)
				.cabin("c1", firstStation(0, 12), 0, 0).waiting(2, 0).joinAfterCalls("late", 4);
		e.run(0, 12, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.record("p2").virtualStart()).isEqualTo(5);
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
	}

	@Test
	void aLastPlaceUsesOneDrawEvenWhenTheHandlerIsCalledForAnotherMinute() {
		StochasticSharing sharing = new StochasticSharing();
		sharing.addParam("beta", "0");
		int accepted = 0;
		for (int seed = 0; seed < 256; seed++) {
			FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1)).withStochasticSharing(sharing, seed)
					.cabin("c1", firstStation(0, 60), 5, 0).waiting(1, 0);
			e.run(0, 60, BY_VEHICLE_ID);
			if (!e.boardedBy("c1").isEmpty()) {
				assertThat(e.record("p1").virtualStart()).isZero();
				accepted++;
			}
		}
		// 256 reproducible visit keys, theoretical share sigmoid(2.6 - 4.0) = 19.8%.
		assertThat(accepted).isBetween(30, 75);
	}

	@Test
	void aLocalStepRuleOverridesTheGlobalSharingParameters() {
		StochasticSharing sharing = new StochasticSharing();
		sharing.addParam("alpha", "-100");
		sharing.addParam("beta", "0");
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1)).withStochasticSharing(sharing, 42)
				.withRule(rule(2, 4, 8)).cabin("c1", firstStation(0, 12), 0, 0).waiting(8, 0);
		e.run(0, 12, BY_VEHICLE_ID);
		assertThat(e.summary("c1").occupancy()).isEqualTo(6);
	}

	/** Cabin c1 boards from 0 to 8 and c2 from 12 to 20; {@code count} people wait from 0 on. */
	private static FakeStopEngine twoCabins(int count) {
		return FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule(2, 4, 8))
				.cabin("c1", firstStation(0, 8), 0, 0).cabin("c2", firstStation(12, 20), 0, 0)
				.waiting(count, 0.0);
	}

	@Test
	void t23ShortQueueTakesOneParty() {
		FakeStopEngine e = twoCabins(3);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.durationAssigned()).containsExactly("p3@c1=1.0");
		assertThat(e.boardedBy("c2")).containsExactly("p3");
		assertThat(e.summary("c2").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	@Test
	void withoutRuleEverybodyBoardsTheFirstCabin() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0))
				.cabin("c1", firstStation(0, 8), 0, 0).cabin("c2", firstStation(12, 20), 0, 0)
				.waiting(3, 0.0);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2", "p3");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	@Test
	void t23LimitBetweenTheThresholds() {
		FakeStopEngine e = twoCabins(6);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2", "p3", "p4"); // q = 6 → L = 4
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.boardedBy("c2")).containsExactly("p5", "p6");
	}

	@Test
	void t23PressureFillsTheCabin() {
		FakeStopEngine e = twoCabins(9);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2", "p3", "p4", "p5", "p6"); // q = 9 → L = 6
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.FULL);
	}

	@Test
	void t23ThroughPassengersCount() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule(2, 4, 8))
				.cabin("c1", new VisitWindows(0, 0, 0, 8, true), 2, 0)
				.waiting(3, 0.0);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).isEmpty();
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.summary("c1").occupancy()).isEqualTo(2);
	}

	@Test
	void t24ArrivalsRaiseTheLimit() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule(2, 4, 8))
				.cabin("c1", firstStation(0, 12), 0, 0)
				.waiting(3, 0.0)
				.joinAfterCalls("q1", 4).joinAfterCalls("q2", 4).joinAfterCalls("q3", 4);
		e.run(0, 30, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2", "p3", "q1");
		assertThat(e.record("p3").virtualStart()).isEqualTo(5.0); // not 2.0: the limit rises only with the arrivals seen at 5
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.stillWaiting()).isEqualTo(2);
	}

	/**
	 * K13 at a stop with a sharing rule: every call observes the stop's full waiting list, so the people behind the engine's
	 * candidate list (cut at the 2 free seats) are first seen at their first call and count in the queue pressure at once. A
	 * queue of 5 is at least fullFromQueue 4, so the cabin fills; the two candidates alone (q = 2, at most aloneUpToQueue 2)
	 * would have limited it to one party of 1.
	 */
	@Test
	void thePeopleBehindTheEnginesCutAreSeenAndCountInTheQueuePressure() {
		FakeStopEngine e = FakeStopEngine.at("A", 2, constant(1.0)).withRule(rule(1, 2, 4))
				.cabin("c1", firstStation(10, 30), 0, 0)
				.waiting(5, 10.0);
		e.run(10, 31, BY_VEHICLE_ID);
		assertThat(e.firstSeen("p5")).isEqualTo(10.0);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.FULL);
	}

	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void t25CabinAtItsLimitLeavesTheHeadToAnother(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule(2, 4, 8))
				.cabin("X", firstStation(0, 20), 0, 0).cabin("Y", firstStation(12, 32), 0, 0)
				.waiting(5, 0.0);
		e.run(0, 40, order);
		assertThat(e.boardedBy("X")).containsExactly("p1", "p2", "p3"); // q = 5 → L = 3
		assertThat(e.boardedBy("Y")).containsExactly("p4", "p5");
		assertThat(e.record("p4").virtualStart()).isEqualTo(12.0);
		assertThat(e.summary("X").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.boardingRecords()).extracting(r -> r.passenger().personId()).doesNotHaveDuplicates();
	}
}
