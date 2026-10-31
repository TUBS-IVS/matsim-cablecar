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
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder.BY_VEHICLE_ID;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.qsim.FakeStopEngine.CallOrder;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceKey;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/** Companions for population samples below 100 % in the stop service (§11.2, A2). */
class CompanionsTest {

	private static final long SEED = 4711;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private static ServiceDurationSource constant(double duration) {
		return (key, model) -> duration;
	}

	private static VisitWindows firstStation(double open, double close) {
		return new VisitWindows(open, open, open, close, true);
	}

	/** The members of the agent's group at station A in queue order: companions 1 … position, the agent, the rest. */
	private static List<String> group(String agent, double sampleSize) {
		return group(agent, 0, sampleSize);
	}

	/** As {@link #group(String, double)}, for the agent's leg {@code legIndex}. */
	private static List<String> group(String agent, int legIndex, double sampleSize) {
		Id<Person> person = Id.createPersonId(agent);
		int companions = Companions.count(sampleSize, SEED, person, legIndex, "A");
		List<String> order = new ArrayList<>();
		for (int k = 1; k <= companions; k++) {
			order.add(agent + "#c" + k);
		}
		order.add(Companions.agentPosition(companions + 1, SEED, person, legIndex, "A"), agent);
		return order;
	}

	/** The merged queue of the agents p1 … pn: each agent's group in turn. */
	private static List<String> queue(int agents, double sampleSize) {
		List<String> order = new ArrayList<>();
		for (int i = 1; i <= agents; i++) {
			order.addAll(group("p" + i, sampleSize));
		}
		return order;
	}

	@Test
	void sampleSizeOneMakesNoCompanionsAndChangesNoDraw() {
		for (int i = 0; i < 1_000; i++) {
			assertThat(Companions.count(1.0, SEED, Id.createPersonId("p" + i), i % 5, "S" + i % 3)).isZero();
		}
		Id<Person> p = Id.createPersonId("p7");
		assertThat(new ServiceKey(p, 3, "A", ServiceProcess.BOARDING, 0))
				.isEqualTo(new ServiceKey(p, 3, "A", ServiceProcess.BOARDING));
		assertThat(PassengerRef.agent(p, 3)).isEqualTo(new PassengerRef(p, 3, 0));
		assertThat(PassengerRef.agent(p, 3).isCompanion()).isFalse();
		assertThat(PassengerRef.agent(p, 3).id()).isSameAs(p);
		assertThat(new PassengerRef(p, 3, 2).isCompanion()).isTrue();
		assertThat(new PassengerRef(p, 3, 2).id()).isEqualTo(Id.createPersonId("p7#c2"));

		// the stop service at f = 1 is the one without companions, with v1's keyed draws
		ServiceDurationSource keyed = (key, model) -> 0.5 + KeyedRandomDurationSource.uniform(SEED,
				key.personId() + "|" + key.legIndex() + "|" + key.stationId() + "|" + key.process());
		FakeStopEngine plain = FakeStopEngine.at("A", 6, keyed).cabin("c1", firstStation(0, 8), 0, 0)
				.cabin("c2", firstStation(12, 20), 0, 0).waiting(9, 0.0);
		plain.run(0, 25, BY_VEHICLE_ID);
		FakeStopEngine sampled = FakeStopEngine.at("A", 6, keyed).withSampleSize(1.0, SEED)
				.cabin("c1", firstStation(0, 8), 0, 0).cabin("c2", firstStation(12, 20), 0, 0).waiting(9, 0.0);
		sampled.run(0, 25, BY_VEHICLE_ID);
		assertThat(sampled.records()).isEqualTo(plain.records()).hasSize(9);
		assertThat(sampled.companionsJoined()).isEmpty();
		assertThat(sampled.summary("c1")).isEqualTo(plain.summary("c1"));
		assertThat(sampled.summary("c1").companionsOnBoard()).isZero();
	}

	@Test
	void aGroupOfTenFillsSixSeatsAndBoardsTheRestOnTheNextCabin() {
		// f = 0.1: the one agent brings 9 companions; the engine hands c1 one candidate, but the group fills its 6 seats
		List<String> group = group("p1", 0.1);
		assertThat(group).hasSize(10);
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withSampleSize(0.1, SEED)
				.cabin("c1", firstStation(0, 12), 0, 0).cabin("c2", firstStation(13, 30), 0, 0).waiting(1, 0.0);
		e.run(0, 35, BY_VEHICLE_ID);

		assertThat(e.companionsJoined()).containsExactly("p1: 9 at " + group.indexOf("p1"));
		assertThat(e.boardedBy("c1")).isEqualTo(group.subList(0, 6));
		assertThat(e.boardedBy("c2")).isEqualTo(group.subList(6, 10));
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart)
				.containsExactly(0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 13.0, 14.0, 15.0, 16.0);
		int agentInC1 = group.indexOf("p1") < 6 ? 1 : 0;
		assertThat(e.summary("c1")).extracting(VisitSummary::boarded, VisitSummary::occupancy,
				VisitSummary::companionsOnBoard, VisitSummary::stillWaiting, VisitSummary::reason)
				.containsExactly(6, 6, 6 - agentInC1, 4, CloseReason.FULL);
		assertThat(e.summary("c2")).extracting(VisitSummary::boarded, VisitSummary::occupancy,
				VisitSummary::companionsOnBoard, VisitSummary::stillWaiting, VisitSummary::reason)
				.containsExactly(4, 4, 3 + agentInC1, 0, CloseReason.QUEUE_EMPTY);
	}

	@Test
	void companionsAndRealPassengersNeverExceedTheCapacity() {
		// c1 arrives with two through passengers and one alighting agent with its companion. Four seats are then free,
		// and the engine, which counts real passengers only, hands over four candidates, whose groups hold eight persons.
		List<String> queue = queue(6, 0.5);
		assertThat(queue).hasSize(12);
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withSampleSize(0.5, SEED)
				.cabin("c1", new VisitWindows(0, 4, 4, 20, true), 2, 1, 1)
				.cabin("c2", firstStation(21, 40), 0, 0).cabin("c3", firstStation(41, 60), 0, 0).waiting(6, 0.0);
		e.run(0, 65, BY_VEHICLE_ID);

		assertThat(e.alighted()).isEqualTo(2);
		assertThat(e.boardedBy("c1")).isEqualTo(queue.subList(0, 4));
		assertThat(e.boardedBy("c2")).isEqualTo(queue.subList(4, 10));
		assertThat(e.boardedBy("c3")).isEqualTo(queue.subList(10, 12));
		assertThat(e.occupanciesAfterCompletions()).allMatch(n -> n <= 6);
		assertThat(e.summary("c1")).extracting(VisitSummary::boarded, VisitSummary::alighted, VisitSummary::occupancy,
				VisitSummary::reason).containsExactly(4, 2, 6, CloseReason.FULL);
		assertThat(e.summary("c1").companionsOnBoard())
				.isEqualTo((int) queue.subList(0, 4).stream().filter(p -> p.contains("#c")).count());
		assertThat(e.summary("c2")).extracting(VisitSummary::boarded, VisitSummary::occupancy, VisitSummary::reason)
				.containsExactly(6, 6, CloseReason.FULL);
		assertThat(e.onBoard("c1")).isEqualTo(6);
	}

	@Test
	void companionsTakePlacesInTheWaitingArea() {
		// §10.1 counts companions in the queue order: with room for two, the third and fourth persons walk in
		List<String> queue = queue(2, 0.5);
		FakeStopEngine e = FakeStopEngine.at("A", 6, constant(1.0)).withSampleSize(0.5, SEED)
				.withWaitingArea(OptionalInt.of(2), 10)
				.cabin("c1", new VisitWindows(0, 0, 5, 40, true), 0, 0).waiting(2, 0.0);
		e.run(0, 45, BY_VEHICLE_ID);
		assertThat(e.boardedBy("c1")).isEqualTo(queue);
		assertThat(e.boardingRecords()).extracting(ServiceRecord::virtualStart).containsExactly(5.0, 6.0, 15.0, 16.0);
		assertThat(e.walkIns()).containsExactly(queue.get(2) + "@c1: outside 0.0 to 5.0",
				queue.get(3) + "@c1: outside 0.0 to 6.0");
	}

	/**
	 * A grid run at f = 0.5 on a line A, B (drop-off only), C: the companions get off where their agents get off, and
	 * nobody is on board when a cabin closes at the last stop. Companions are no MATSim agents, and the analysis
	 * matches every event.
	 */
	@Test
	void companionsAlightAtTheirAgentsExitAndNobodyRidesPastTheTerminus() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(0.5);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "B", 4, Time.parseTime("07:00:00"), 2.0, "toB_");
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 4, Time.parseTime("07:00:01"), 2.0, "toC_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		List<CablecarPassengerServiceEvent> services = events.ofType(CablecarPassengerServiceEvent.class);
		Map<String, String> exitOfAgent = new HashMap<>();
		services.stream().filter(s -> s.getKind() == Kind.SERVICE_STARTED && s.getProcess() == ServiceProcess.ALIGHTING)
				.filter(s -> s.getCompanionOf() == null)
				.forEach(s -> exitOfAgent.put(s.getPersonId().toString(), s.getStopId().toString()));
		assertThat(exitOfAgent).hasSize(8).allSatisfy((agent, stop) -> assertThat(stop)
				.isEqualTo(agent.startsWith("toB_") ? "cc_AC_B" : "cc_AC_C"));

		assertThat(services).filteredOn(s -> s.getKind() == Kind.COMPANIONS_JOINED).hasSize(8).allSatisfy(j -> {
			assertThat(j.getCount()).isEqualTo(1);
			assertThat(j.getPosition()).isBetween(0, 1);
			assertThat(j.getStopId().toString()).isEqualTo("cc_AC_A");
			assertThat(j.getLeg()).isNotNegative();
		});
		assertThat(services).filteredOn(s -> s.getKind() == Kind.SERVICE_STARTED
				&& s.getProcess() == ServiceProcess.BOARDING && s.getCompanionOf() != null).hasSize(8);
		assertThat(services).filteredOn(s -> s.getKind() == Kind.SERVICE_STARTED
				&& s.getProcess() == ServiceProcess.ALIGHTING && s.getCompanionOf() != null).hasSize(8).allSatisfy(s -> {
					assertThat(s.getPersonId().toString()).isEqualTo(s.getCompanionOf() + "#c1");
					assertThat(s.getLeg()).isNotNegative();
					assertThat(s.getStopId().toString()).isEqualTo(exitOfAgent.get(s.getCompanionOf().toString()));
				});

		List<CablecarStopVisitClosedEvent> closed = events.ofType(CablecarStopVisitClosedEvent.class);
		assertThat(closed).allSatisfy(c -> assertThat(c.getOccupancy()).isBetween(0, 10)
				.isGreaterThanOrEqualTo(c.getCompanionsOnBoard()));
		assertThat(closed).filteredOn(c -> c.getStopId().toString().equals("cc_AC_C")).isNotEmpty()
				.allSatisfy(c -> assertThat(c.getOccupancy()).isZero());
		assertThat(closed).extracting(CablecarStopVisitClosedEvent::getCompanionsOnBoard).contains(1);
		assertThat(closed).allSatisfy(c -> assertThat(c.getAttributes())
				.containsKey(CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD));
		// companions are no MATSim agents
		assertThat(events.ofType(PersonEntersVehicleEvent.class))
				.noneMatch(e -> e.getPersonId().toString().contains("#c"));

		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(CablecarServiceIndex.build(
				(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
				scenario.getTransitSchedule()), AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, row -> {
		});
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler(analysis);
		manager.initProcessing();
		events.iteration(0).forEach(manager::processEvent);
		manager.finishProcessing();
		assertThat(analysis.unmatchedEvents()).isZero();
	}

	/**
	 * An agent who leaves the waiting list without boarding leaves the queue with its waiting companions; a companion
	 * already in service keeps the group, and so its exit, until its boarding completes.
	 */
	@Test
	void aPrunedAgentsGroupLivesWhileACompanionIsInService() {
		CablecarStationState station = new CablecarStationState();
		station.configureCompanions(0.25, SEED, "A");
		PassengerRef agent = PassengerRef.agent(Id.createPersonId("p1"), 0);
		assertThat(station.observeWaitingList(List.of(agent), 0)).singleElement()
				.satisfies(g -> assertThat(g.count()).isEqualTo(3));
		Id<TransitStopFacility> exit = Id.create("cc_AC_C", TransitStopFacility.class);
		station.recordExit(agent, exit);
		PassengerRef c1 = new PassengerRef(agent.personId(), 0, 1);
		PassengerRef c2 = new PassengerRef(agent.personId(), 0, 2);
		station.markInService(c1, Id.createVehicleId("x"));

		station.observeWaitingList(List.of(), 1);
		assertThat(station.isQueued(agent)).isFalse();
		assertThat(station.isQueued(c2)).isFalse();
		assertThat(station.isQueued(c1)).isTrue();
		assertThat(station.queueHead()).isNull();
		assertThat(station.waitingCompanions()).isEqualTo(1);
		assertThat(station.exitOf(c1)).isEqualTo(exit);

		station.release(c1);
		assertThat(station.waitingCompanions()).isZero();
		assertThatThrownBy(() -> station.exitOf(c1)).isInstanceOf(IllegalStateException.class);
	}

	/**
	 * The waiting companions of an agent who leaves free their places at the time of leaving, like the agent (§10.1,
	 * PR #9 review): p1's group takes places 0 to 3, so with room for C = 1 … 4 the first member of p2's group, at
	 * place 4, follows each member of p1's group once, and is inside from the time p1 left.
	 */
	@Test
	void aPrunedGroupFreesItsPlacesAtTheTimeOfLeaving() {
		assertThat(group("p1", 0.25)).hasSize(4);
		PassengerRef p1 = PassengerRef.agent(Id.createPersonId("p1"), 0);
		PassengerRef p2 = PassengerRef.agent(Id.createPersonId("p2"), 0);
		for (int c = 1; c <= 4; c++) {
			CablecarStationState station = new CablecarStationState();
			station.configureWaitingArea(OptionalInt.of(c), 10);
			station.configureCompanions(0.25, SEED, "A");
			station.observeWaitingList(List.of(p1, p2), 0);

			station.observeWaitingList(List.of(p2), 3);
			PassengerRef head = station.queueHead();
			assertThat(head.personId()).isEqualTo(p2.personId());
			assertThat(station.insideFrom(head)).as("C = %d", c).isEqualTo(3.0);
			assertThat(station.eligibleFrom(head)).as("C = %d", c).isEqualTo(13.0);
		}
	}

	/**
	 * An agent may come back to a station while companions of its earlier leg still wait there (PR #9 review): at
	 * f = 0.1 the agent boards c1, of 7 seats, with six of its group, rides on and returns on its next leg at 8. The new
	 * leg starts a new group behind the three companions left of the first, and the cabins board both groups in queue
	 * order.
	 */
	@ParameterizedTest
	@EnumSource(CallOrder.class)
	void anAgentMayRejoinWhileCompanionsOfItsEarlierLegStillWait(CallOrder order) {
		List<String> first = group("p1", 0, 0.1);
		List<String> second = group("p1", 1, 0.1);
		assertThat(first.indexOf("p1")).as("the agent boards c1").isLessThan(7);
		List<String> merged = new ArrayList<>(first.subList(7, 10));
		merged.addAll(second);
		FakeStopEngine e = FakeStopEngine.at("A", 7, constant(1.0)).withSampleSize(0.1, SEED)
				.cabin("c1", firstStation(0, 12), 0, 0).cabin("c2", firstStation(13, 30), 0, 0)
				.cabin("c3", firstStation(31, 50), 0, 0).waiting(1, 0.0).rejoins("p1", 1, 8.0);
		e.run(0, 55, order);

		assertThat(e.companionsJoined()).containsExactly("p1: 9 at " + first.indexOf("p1"),
				"p1: 9 at " + second.indexOf("p1"));
		assertThat(e.boardedBy("c1")).isEqualTo(first.subList(0, 7));
		assertThat(e.boardedBy("c2")).isEqualTo(merged.subList(0, 7));
		assertThat(e.boardedBy("c3")).isEqualTo(merged.subList(7, 13));
		assertThat(e.summary("c3").reason()).isEqualTo(CloseReason.QUEUE_EMPTY);
	}

	/** The groups of two legs of one agent coexist at a station, each with its own exit (§11.2). */
	@Test
	void theGroupsOfTwoLegsKeepTheirOwnExits() {
		CablecarStationState station = new CablecarStationState();
		station.configureCompanions(0.1, SEED, "A");
		PassengerRef leg0 = PassengerRef.agent(Id.createPersonId("p1"), 0);
		PassengerRef leg2 = PassengerRef.agent(Id.createPersonId("p1"), 2);
		station.observeWaitingList(List.of(leg0), 0);
		Id<TransitStopFacility> exitB = Id.create("cc_AC_B", TransitStopFacility.class);
		Id<TransitStopFacility> exitC = Id.create("cc_AC_C", TransitStopFacility.class);
		station.recordExit(leg0, exitB);
		station.markInService(leg0, Id.createVehicleId("x"));
		station.release(leg0);
		PassengerRef waiting0 = new PassengerRef(leg0.personId(), 0, 1);
		assertThat(station.isQueued(waiting0)).isTrue();

		assertThat(station.observeWaitingList(List.of(leg2), 100)).singleElement()
				.satisfies(g -> assertThat(g.agent()).isEqualTo(leg2));
		station.recordExit(leg2, exitC);
		PassengerRef waiting2 = new PassengerRef(leg0.personId(), 2, 1);
		assertThat(waiting2.id()).isEqualTo(waiting0.id());
		assertThat(station.isQueued(waiting0)).isTrue();
		assertThat(station.isQueued(waiting2)).isTrue();
		assertThat(station.exitOf(waiting0)).isEqualTo(exitB);
		assertThat(station.exitOf(waiting2)).isEqualTo(exitC);
		assertThat(station.firstSeen(waiting0)).isZero();
		assertThat(station.firstSeen(waiting2)).isEqualTo(100.0);
		assertThat(station.queueHead().legIndex()).isZero();
		assertThat(station.waitingCompanions()).isEqualTo(18);
	}

	/** At f = 1 the events keep the attributes of v1: no companion attributes and no companion events. */
	@Test
	void aFullRunWritesNoCompanionAttributes() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 3, Time.parseTime("07:00:00"), 2.0, "full_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		assertThat(events.ofType(CablecarStopVisitClosedEvent.class)).isNotEmpty().allSatisfy(c -> assertThat(
				c.getAttributes()).doesNotContainKey(CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD));
		assertThat(events.ofType(CablecarPassengerServiceEvent.class)).isNotEmpty().allSatisfy(s -> {
			assertThat(s.getKind()).isNotEqualTo(Kind.COMPANIONS_JOINED);
			assertThat(s.getAttributes()).doesNotContainKeys(CablecarPassengerServiceEvent.ATTRIBUTE_COMPANION_OF,
					CablecarPassengerServiceEvent.ATTRIBUTE_LEG);
		});
	}

	@Test
	void theAgentsPositionInItsGroupIsUniform() {
		int[] counts = new int[10];
		for (int i = 0; i < 10_000; i++) {
			counts[Companions.agentPosition(10, SEED, Id.createPersonId("agent" + i), i % 4, "S" + i % 3)]++;
		}
		for (int position = 0; position < 10; position++) {
			assertThat(counts[position] / 10_000.0).as("share of position %d", position).isCloseTo(0.10, within(0.01));
		}
		assertThat(Companions.agentPosition(1, SEED, Id.createPersonId("alone"), 0, "S")).isZero();
	}

	@Test
	void fractionalGroupsAreExactOnAverage() {
		// 1 / 0.3 - 1 = 2.333: groups with 2 or 3 companions, keyed by person, leg and station
		long sum = 0;
		int n = 30_000;
		for (int i = 0; i < n; i++) {
			int c = Companions.count(0.3, SEED, Id.createPersonId("agent" + i), i % 4, "S" + i % 3);
			assertThat(c).isBetween(2, 3);
			sum += c;
		}
		assertThat(sum / (double) n).isCloseTo(7 / 3.0, within(0.02));
		// whole numbers draw nothing, also where 1/f carries a rounding error
		assertThat(Companions.count(0.1, SEED, Id.createPersonId("agent1"), 1, "S1")).isEqualTo(9);
		assertThat(Companions.count(0.25, SEED, Id.createPersonId("agent1"), 1, "S1")).isEqualTo(3);
		assertThat(Companions.count(1 / 3.0, SEED, Id.createPersonId("agent1"), 1, "S1")).isEqualTo(2);
	}

	@Test
	void companionsCountInTheSharingRulesQueuePressure() {
		// party 2 alone up to a queue of 4, full from 8. Four agents alone press with 4, so the cabin takes two; at
		// f = 0.5 they stand for eight persons, and the cabin fills.
		SharingRule rule = new SharingRule("r", 2, 4, 8);
		FakeStopEngine alone = FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule)
				.cabin("c1", firstStation(0, 20), 0, 0).waiting(4, 0.0);
		alone.run(0, 25, BY_VEHICLE_ID);
		assertThat(alone.summary("c1")).extracting(VisitSummary::boarded, VisitSummary::stillWaiting, VisitSummary::reason)
				.containsExactly(2, 2, CloseReason.SHARING_LIMIT);

		FakeStopEngine sampled = FakeStopEngine.at("A", 6, constant(1.0)).withRule(rule).withSampleSize(0.5, SEED)
				.cabin("c1", firstStation(0, 20), 0, 0).waiting(4, 0.0);
		sampled.run(0, 25, BY_VEHICLE_ID);
		assertThat(sampled.boardedBy("c1")).isEqualTo(queue(4, 0.5).subList(0, 6));
		assertThat(sampled.summary("c1")).extracting(VisitSummary::boarded, VisitSummary::occupancy,
				VisitSummary::stillWaiting, VisitSummary::reason).containsExactly(6, 6, 2, CloseReason.FULL);
	}
}
