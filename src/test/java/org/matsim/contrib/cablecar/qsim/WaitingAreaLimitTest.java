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
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder.BY_VEHICLE_ID;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonScoreEvent;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.testing.FixedDurationSource;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** The waiting area limit with an outside queue and a walk-in time (§10.1, §10.2, C11). */
class WaitingAreaLimitTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	private static VisitWindows firstStation(double open, double close) {
		return new VisitWindows(open, open, open, close, true);
	}

	/**
	 * A first station whose cabin is there from 0 on, so the people waiting from 0 on are first seen at 0, but boards
	 * only from {@code open} on.
	 */
	private static VisitWindows thereFromZero(double open, double close) {
		return new VisitWindows(0, 0, open, close, true);
	}

	/** Two cabins of 6 seats, boarding 5 to 13 and 14 to 30, and nine people waiting from 0 on; 1 s per boarding. */
	private static FakeStopEngine queue(FakeStopEngine e) {
		return e.cabin("c1", firstStation(5, 13), 0, 0).cabin("c2", firstStation(14, 30), 0, 0).waiting(9, 0.0);
	}

	@Test
	void noLimitWithoutTheAttribute() {
		CablecarSpecification spec = CablecarReaderXMLv1.read(WaitingAreaLimitTest.class.getResource("/cablecar/grid-cablecar.xml"));
		List<RouteStop> withArea = spec.lines().stream().flatMap(l -> l.routes().stream())
				.flatMap(r -> r.stops().stream()).filter(s -> s.waitingAreaSquareMeters().isPresent()).toList();
		assertThat(withArea).isNotEmpty().allSatisfy(s -> {
			assertThat(s.waitingAreaCapacity()).isEmpty();
			assertThat(s.walkInSeconds()).isEqualTo(RouteStop.DEFAULT_WALK_IN_SECONDS);
		});

		RouteStop stop = withArea.getFirst();
		FakeStopEngine v1 = queue(FakeStopEngine.at("A", 6, constant(1.0)));
		v1.run(0, 40, BY_VEHICLE_ID);
		FakeStopEngine areaOnly = queue(FakeStopEngine.at("A", 6, constant(1.0))
				.withWaitingArea(stop.waitingAreaCapacity(), stop.walkInSeconds()));
		areaOnly.run(0, 40, BY_VEHICLE_ID);
		assertThat(areaOnly.records()).isEqualTo(v1.records()).hasSize(9);
		assertThat(areaOnly.walkIns()).isEmpty();
	}

	@Test
	void theFirstCapacityPersonsStartAtFirstSeen() {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withWaitingArea(OptionalInt.of(3), 10)
				.cabin("c1", firstStation(0, 20), 0, 0).waiting(1, 0.0).waiting(1, 3.0).waiting(1, 6.0);
		e.run(0, 25, BY_VEHICLE_ID);
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart).containsExactly(0.0, 3.0, 6.0);
		assertThat(e.firstSeenAtBoardingStart()).containsExactlyInAnyOrderEntriesOf(Map.of("p1", 0.0, "p2", 3.0, "p3", 6.0));
		assertThat(e.walkIns()).isEmpty();
	}

	@Test
	void theFirstOutsidePersonWalksInWhenAPlaceFrees() {
		// C = 2, walk-in 10 s: p3 takes p1's place when p1 starts at t = 5 and can start at 15; p4 takes p2's at 6
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withWaitingArea(OptionalInt.of(2), 10)
				.cabin("c1", thereFromZero(5, 30), 0, 0).waiting(4, 0.0);
		e.run(0, 35, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2", "p3", "p4");
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart).containsExactly(5.0, 6.0, 15.0, 16.0);
		assertThat(e.walkIns()).containsExactly("p3@c1: outside 0.0 to 5.0", "p4@c1: outside 0.0 to 6.0");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	@Test
	void orderIsKeptAndAWalkingHeadLetsTheCabinLeave() {
		// C = 1: p2 walks in from 5 and could start at 15, after c1's close at 12; c1 leaves with five free seats
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withWaitingArea(OptionalInt.of(1), 10)
				.cabin("c1", thereFromZero(5, 12), 0, 0).cabin("c2", firstStation(24, 40), 0, 0).waiting(3, 0.0);
		e.run(0, 45, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).containsExactly("p1");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.WALK_IN);
		assertThat(e.summary("c1").occupancy()).isEqualTo(1);
		assertThat(e.boardedBy("c2")).containsExactly("p2", "p3");
		assertThat(e.record("p2").virtualStart()).isEqualTo(24.0);
		assertThat(e.record("p3").virtualStart()).isEqualTo(34.0); // inside at p2's start 24, plus 10 s
		assertThat(e.walkIns()).containsExactly("p2@c2: outside 0.0 to 5.0", "p3@c2: outside 0.0 to 24.0");
		assertThat(e.summary("c2").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	@Test
	void outsideWaitingIsScored() throws IOException {
		assertThat(CablecarTransitStopHandler.outsideWaitingScore(700, Id.createPersonId("p"), -1.0, 100, 700))
				.hasValueSatisfying(s -> {
					assertThat(s.getTime()).isEqualTo(700);
					assertThat(s.getPersonId()).isEqualTo(Id.createPersonId("p"));
					assertThat(s.getAmount()).isCloseTo(-0.1667, within(1e-4));
					assertThat(s.getKind()).isEqualTo("cablecarOutsideWaiting");
				});
		assertThat(CablecarTransitStopHandler.outsideWaitingScore(700, Id.createPersonId("p"), 0.0, 100, 700)).isEmpty();

		// a full run: the area at A holds one person. Everyone is first seen at the arrival of cabin 0, 07:00:00, where
		// fixed_0 starts, so fixed_1 is inside from its first-seen time; everyone after fixed_1 walks in and pays for the
		// wait outside.
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		CablecarConfigGroup cablecar = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		cablecar.setOutsideWaitingUtilsPerHour(-1.0);
		Path file = Path.of(cablecar.getCablecarFile());
		String text = Files.readString(file, StandardCharsets.UTF_8);
		assertThat(text).contains("lastDeparture=\"07:00:20\"", "boardingProfile=\"board\"/>");
		text = text.replace("lastDeparture=\"07:00:20\"", "lastDeparture=\"07:02:00\"")
				.replace("boardingProfile=\"board\"/>", "boardingProfile=\"board\" waitingAreaCapacity=\"1\"/>");
		Files.writeString(file, text, StandardCharsets.UTF_8);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 6, Time.parseTime("06:59:00"), 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule(), durations(FixedDurationSource.of(
				Map.of("fixed_0", 1.0, "fixed_1", 1.4, "fixed_2", 1.7, "fixed_3", 1.5, "fixed_4", 1.6, "fixed_5", 1.8), 1.0)));

		List<CablecarPassengerServiceEvent> walkIns = events.ofType(CablecarPassengerServiceEvent.class).stream()
				.filter(e -> e.getKind() == Kind.WALKED_IN).toList();
		List<PersonScoreEvent> scores = events.ofType(PersonScoreEvent.class).stream()
				.filter(e -> e.getKind().equals("cablecarOutsideWaiting")).toList();
		assertThat(walkIns).extracting(e -> e.getPersonId().toString())
				.containsExactly("fixed_2", "fixed_3", "fixed_4", "fixed_5");
		assertThat(scores).hasSameSizeAs(walkIns);
		for (int i = 0; i < walkIns.size(); i++) {
			CablecarPassengerServiceEvent w = walkIns.get(i);
			assertThat(w.getVirtualTime()).isGreaterThan(w.getOutsideSince());
			assertThat(scores.get(i).getPersonId()).isEqualTo(w.getPersonId());
			assertThat(scores.get(i).getTime()).isEqualTo(w.getTime());
			assertThat(scores.get(i).getAmount())
					.isCloseTo(-(w.getVirtualTime() - w.getOutsideSince()) / 3600, within(1e-12));
		}
		// the order is kept across cabins, and a head walking in lets a cabin leave
		List<CablecarPassengerServiceEvent> boardings = events.ofType(CablecarPassengerServiceEvent.class).stream()
				.filter(e -> e.getKind() == Kind.SERVICE_STARTED && e.getProcess() == ServiceProcess.BOARDING).toList();
		assertThat(boardings).extracting(e -> e.getPersonId().toString())
				.containsExactly("fixed_0", "fixed_1", "fixed_2", "fixed_3", "fixed_4", "fixed_5");
		assertThat(boardings).isSortedAccordingTo(Comparator.comparingDouble(CablecarPassengerServiceEvent::getVirtualStart));
		assertThat(events.ofType(CablecarStopVisitClosedEvent.class)).extracting(CablecarStopVisitClosedEvent::getReason)
				.contains(CloseReason.WALK_IN);
	}

	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void sharingRuleAndWaitingAreaTogetherKeepTheOrder(CallOrder order) {
		// Review Focus 3: c1 holds p3 back under the sharing rule (queue 4, so 2 per cabin) while p3 walks in from 5 and
		// p4 from 6. Nobody behind p3 starts in c1; c2, boarding from 10 alongside c1, takes p3 once the walk-in ends at
		// 15, and then p4.
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(new SharingRule("r", 2, 4, 8))
				.withWaitingArea(OptionalInt.of(2), 10)
				.cabin("c1", thereFromZero(5, 40), 0, 0).cabin("c2", firstStation(10, 60), 0, 0).waiting(4, 0.0);
		e.run(0, 65, order);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.SHARING_LIMIT);
		assertThat(e.boardedBy("c2")).containsExactly("p3", "p4");
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart).containsExactly(5.0, 6.0, 15.0, 16.0);
		assertThat(e.walkIns()).containsExactly("p3@c2: outside 0.0 to 5.0", "p4@c2: outside 0.0 to 6.0");
	}

	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void aHeadHeldByTheSharingRuleWhileWalkingInClosesWithWalkIn(CallOrder order) {
		// as above, but c1 closes at 12: the sharing rule holds p3, and p3's walk-in alone (start 15) misses the close,
		// so WALK_IN wins over SHARING_LIMIT
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(new SharingRule("r", 2, 4, 8))
				.withWaitingArea(OptionalInt.of(2), 10)
				.cabin("c1", thereFromZero(5, 12), 0, 0).cabin("c2", firstStation(14, 60), 0, 0).waiting(4, 0.0);
		e.run(0, 65, order);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.WALK_IN);
		assertThat(e.boardedBy("c2")).containsExactly("p3", "p4");
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart).containsExactly(5.0, 6.0, 15.0, 16.0);
	}

	/**
	 * A held head that walks in is later deferred instead (Task 26 review): the sharing rule holds p3 while c1's queue is
	 * short. Four more people join at 10, the pressure rises to 8, and the rule lets p3 in, but p3's walk-in ends at 15,
	 * after c1's close at 12. The deferral replaces the hold, and the reason follows the order TERMINUS, FULL, WALK_IN,
	 * HEAD_DID_NOT_FIT, SHARING_LIMIT, QUEUE_EMPTY: WALK_IN, not HEAD_DID_NOT_FIT. Within one call a hold or a deferral
	 * always ends the loop, so the replacement happens in a later call of the visit.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void aHeldHeadStillWalkingInThatIsDeferredLaterClosesWithWalkIn(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withRule(new SharingRule("r", 2, 4, 8))
				.withWaitingArea(OptionalInt.of(2), 10)
				.cabin("c1", thereFromZero(5, 12), 0, 0).cabin("c2", firstStation(20, 60), 0, 0)
				.waiting(4, 0.0).waiting(4, 10.0);
		e.run(0, 9, order);
		// the rule holds p3: c1 has boarded two, started nobody else and assigned no draw
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.boardingRecords()).hasSize(2);
		assertThat(e.durationAssigned()).isEmpty();
		e.run(10, 65, order);
		assertThat(e.boardedBy("c1")).containsExactly("p1", "p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.WALK_IN);
		assertThat(e.durationAssigned()).startsWith("p3@c1=1.0");
		assertThat(e.boardedBy("c2")).startsWith("p3", "p4");
		assertThat(e.record("p3").virtualStart()).isEqualTo(20.0);
	}

	/**
	 * A waiting person who leaves the station frees the place at the time of leaving (PR #9 review): c0, which only
	 * drops off, sees everyone from 0 on. With C = 1, p1 leaves at 5 before any boarding, so p2 is inside from 5 and
	 * walks in by 15, before c1 opens at 20; p3 takes p2's place at p2's start 20 and can start at 30, after c1's close
	 * at 25, so c2 boards p3.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void aPersonWhoLeavesFreesThePlaceAtTheTimeOfLeaving(CallOrder order) {
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withWaitingArea(OptionalInt.of(1), 10)
				.cabin("c0", new VisitWindows(0, 8, 8, 8, false), 0, 0).cabin("c1", firstStation(20, 25), 0, 0)
				.cabin("c2", firstStation(26, 60), 0, 0).waiting(3, 0.0).leavesAt("p1", 5);
		e.run(0, 65, order);
		assertThat(e.boardedBy("c1")).containsExactly("p2");
		assertThat(e.summary("c1").reason()).isEqualTo(CloseReason.WALK_IN);
		assertThat(e.boardedBy("c2")).containsExactly("p3");
		assertThat(e.record("p2").virtualStart()).isEqualTo(20.0);
		assertThat(e.record("p3").virtualStart()).isEqualTo(30.0);
		assertThat(e.walkIns()).containsExactly("p2@c1: outside 0.0 to 5.0", "p3@c2: outside 0.0 to 20.0");
	}

	/** Passed after {@link CablecarModule}, so it overrides the keyed source. */
	private static AbstractModule durations(ServiceDurationSource source) {
		return new AbstractModule() {
			@Override
			public void install() {
				bind(ServiceDurationSource.class).toInstance(source);
			}
		};
	}
}
