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
import static org.assertj.core.api.Assertions.tuple;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.BOARDED;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.IN_SERVICE_AT_END;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.WAITING_AT_END;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityEndEvent;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.Result;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.evaluation.StationMeasures;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/** The events analysis on synthetic events at the stops of fixture-6seat (T16, T27). */
class CablecarEventsAnalysisTest {

	private static final Id<TransitStopFacility> A = Id.create("cc_AB_A", TransitStopFacility.class);
	private static final Id<TransitStopFacility> B = Id.create("cc_AB_B", TransitStopFacility.class);
	private static final String CABIN = "cc_AB_0";

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private CablecarServiceIndex index;
	private CablecarSpecification spec;
	private final List<PassengerRow> rows = new ArrayList<>();

	@BeforeEach
	void setUp() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-6seat-long.xml"));
		spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
	}

	@Test
	void onlyEntriesBeforeTheScheduledCloseAffectTheQueueAndLos() {
		limitAtA(1, 1.2);
		double close = 52;
		double end = close - 1 + 1200;
		Event early = waits(close - 1, "early");
		Event full = new CablecarStopVisitClosedEvent(close, Id.createVehicleId(CABIN), A, 6, 0, 6, 1, CloseReason.FULL);
		StationMeasures baseline = run(end, early, full).measures().getFirst();
		StationMeasures mixed = run(end, early, full, waits(close, "atClose"), waits(close + 1, "later")).measures().getFirst();
		assertThat(mixed.censoredMinimumWaits()).containsExactly(1200.0);
		StationEvaluation expected = CablecarEvaluator.evaluate(List.of(baseline), spec, AnalysisSettings.DEFAULTS).getFirst();
		StationEvaluation actual = CablecarEvaluator.evaluate(List.of(mixed), spec, AnalysisSettings.DEFAULTS).getFirst();
		assertThat(actual).usingRecursiveComparison().ignoringFields("measures.lateArrivalAgents")
				.withComparatorForType(Double::compare, Double.class).isEqualTo(expected);
		assertThat(mixed.maxWaiting()).isEqualTo(1);
		assertThat(row("early").los()).isEqualTo("E");
		assertThat(row("atClose").los()).isNull();
		assertThat(row("later").los()).isNull();
		assertThat(mixed.lateArrivalAgents()).containsExactlyInAnyOrder(Id.createPersonId("atClose"), Id.createPersonId("later"));
		assertThat(row("early").afterBoardingClose()).isFalse();
		assertThat(row("atClose").afterBoardingClose()).isTrue();
		assertThat(row("later").scheduledBoardingClose()).isEqualTo(close);
	}

	@Test
	void onlyLateEntriesLeaveLosEmptyEvenIfADelayedCabinBoards() {
		limitAtA(1, 1.2); // last boarding close at 52
		Result result = run(110, activityEnd(40, "late", "h"), waits(52, "late"),
				CablecarPassengerServiceEvent.companionsJoined(53, Id.createPersonId("late"), Id.createVehicleId(CABIN), A, 2, 0),
				boarding(54, "late", 54, 55), enters(55, "late"), departs(56),
				new ActivityStartEvent(60, Id.createPersonId("late"), null, null, "w"), waits(100, "late"));

		StationEvaluation station = CablecarEvaluator.evaluate(result.measures(), spec, AnalysisSettings.DEFAULTS).getFirst();
		assertThat(rows).hasSize(4).allSatisfy(r -> {
			assertThat(r.los()).isNull();
			assertThat(r.afterBoardingClose()).isTrue();
		});
		assertThat(station.measures().boardings()).isOne();
		assertThat(station.measures().lateArrivalAgents()).containsExactly(Id.createPersonId("late"));
		assertThat(station.measures().minutes()).isEmpty();
		assertThat(station.measures().censoredMinimumWaits()).isEmpty();
		assertThat(station.gradeShares()).containsOnly(Double.NaN);
		assertThat(station.peakHourGradeShares()).containsOnly(Double.NaN);
		assertThat(station.areaGrade()).isEmpty();
		assertThat(station.maxWait()).isNaN();
	}

	@Test
	void theSameStationHasADistinctScheduledCloseInEachDirection() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		TransitRoute reverse = scenario.getTransitSchedule().getTransitLines().get(CablecarIds.line("L1"))
				.getRoutes().get(CablecarIds.route("CA"));
		reverse.removeDeparture(reverse.getDepartures().values().stream()
				.max(Comparator.comparingDouble(Departure::getDepartureTime)).orElseThrow());
		index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		double reverseClose = 36000 + 4 + 240 + 36 - 12;
		Id<TransitStopFacility> outwardStop = Id.create("cc_AC_B", TransitStopFacility.class);
		Id<TransitStopFacility> reverseStop = Id.create("cc_CA_B", TransitStopFacility.class);
		run(reverseClose + 1, new AgentWaitingForPtEvent(reverseClose, Id.createPersonId("out"), outwardStop, B),
				new AgentWaitingForPtEvent(reverseClose, Id.createPersonId("back"), reverseStop, A));
		assertThat(row("back").scheduledBoardingClose()).isEqualTo(reverseClose);
		assertThat(row("back").afterBoardingClose()).isTrue();
		assertThat(row("out").scheduledBoardingClose()).isEqualTo(reverseClose + 12);
		assertThat(row("out").los()).isEqualTo("A");
	}

	@Test
	void freeSeatStopsCountPeopleUntilTheirIndividualServiceStarts() {
		var otherCabin = Id.createVehicleId("cc_AB_1");
		Result result = run(25, waits(10, "p"),
				new CablecarStopVisitClosedEvent(10, otherCabin, A, 1, 0, 1, 1, CloseReason.QUEUE_EMPTY),
				new CablecarStopVisitClosedEvent(17, otherCabin, A, 1, 0, 1, 1, CloseReason.QUEUE_EMPTY),
				new CablecarStopVisitClosedEvent(18, otherCabin, A, 1, 0, 1, 1, CloseReason.QUEUE_EMPTY),
				boarding(20, "p", 18, 23));
		assertThat(result.measures().getFirst().cabinsLeftWithFreeSeatsWhileWaiting()).isEqualTo(3);
		assertThat(result.measures().getFirst().freeSeatStopsWithWaiting()).isEqualTo(2);
	}

	@Test
	void censorsWaitingAndInServiceAtEnd() {
		// p1 waits from 0, service 10–11, enters at 11, cabin departs at 12; p2 waits from 5, service 11–13; p3 waits from 8
		Result result = run(12,
			waits(0, "p1"), waits(5, "p2"), waits(8, "p3"),
			boarding(10, "p1", 10, 11), enters(11, "p1"), boarding(11, "p2", 11, 13), departs(12));

		StationMeasures a = result.measures().get(0);
		assertThat(a.facilityId()).isEqualTo(A);
		assertThat(a.boardings()).isEqualTo(1);
		assertThat(rows).extracting(PassengerRow::person, PassengerRow::state, PassengerRow::waitTime)
			.containsExactlyInAnyOrder(tuple("p1", BOARDED, 10.0), tuple("p2", IN_SERVICE_AT_END, 6.0), tuple("p3", WAITING_AT_END, 4.0));
		assertThat(waitingIntegral(result)).isEqualTo(20.0); // [0,10) + [5,11) + [8,12)
		assertThat(a.maxWaiting()).isEqualTo(3);
		assertThat(a.censoredMinimumWaits()).containsExactlyInAnyOrder(6.0, 4.0);
		assertThat(a.waits()).containsExactly(10.0);
		assertThat(a.waitsUntilBoarded()).containsExactly(11.0);
		assertThat(a.waitsUntilDeparture()).containsExactly(12.0);
		assertThat(a.waitsOfOpenTrips()).isEqualTo(1);
		PassengerRow p1 = row("p1");
		assertThat(p1.vehicle()).isEqualTo(CABIN);
		assertThat(p1.boarded()).isEqualTo(11.0);
		assertThat(p1.cabinDeparture()).isEqualTo(12.0);
		assertThat(p1.tripDuration()).isNaN();
		assertThat(row("p3").serviceStart()).isNaN();
		assertThat(row("p3").vehicle()).isNull();
		// the facility at B never boards: no queue, no minutes
		assertThat(result.measures().get(1).facilityId()).isEqualTo(B);
		assertThat(result.measures().get(1).minutes()).isEmpty();
	}

	/** K8: nobody boards; the person who waits at the end is the longest wait and a grade F entry. */
	@Test
	void aPersonWaitingAtTheEndEntersWaitMaxAndLos() {
		Result result = run(2430, waits(30, "p1"));

		StationMeasures a = result.measures().get(0);
		assertThat(a.censoredMinimumWaits()).containsExactly(2400.0);
		assertThat(a.waits()).isEmpty();
		StationEvaluation evaluation = CablecarEvaluator.evaluate(result.measures(), spec, AnalysisSettings.DEFAULTS).get(0);
		assertThat(evaluation.maxWait()).isEqualTo(2400.0);
		assertThat(evaluation.gradeShares()[Grade.F.ordinal()]).isEqualTo(1.0);
		assertThat(a.minutes().stream().mapToInt(m -> m.entriesByGrade()[Grade.F.ordinal()]).sum()).isEqualTo(1);
		assertThat(a.minutes().stream().mapToDouble(m -> m.maxWaitOfEntries()).filter(w -> !Double.isNaN(w)).max())
			.hasValue(2400.0); // the per-minute maximum wait covers the censored wait too
		PassengerRow p1 = row("p1");
		assertThat(p1.censored()).isTrue();
		assertThat(p1.state()).isEqualTo(WAITING_AT_END);
		assertThat(p1.los()).isEqualTo("F");
		assertThat(p1.tripDuration()).isNaN(); // no closed trip: the 60-minute rule is skipped
	}

	/** K8: the iteration ends with the mobsim, not with the last event. */
	@Test
	void theEndOfTheIterationIsTheMobsimEnd() {
		Result result = run(11 * 3600, waits(0, "p1"), waits(1800, "p2"));

		assertThat(result.measures().get(0).censoredMinimumWaits())
			.containsExactlyInAnyOrder(11.0 * 3600, 10.5 * 3600);
		assertThat(row("p1").waitTime()).isEqualTo(11.0 * 3600);
	}

	@Test
	void outOfOrderVirtualTimesAreIntegratedExactly() {
		Result inOrder = run(20, waits(0, "p1"), boarding(15, "p1", 15, 16), waits(16, "p2"));
		double inOrderIntegral = waitingIntegral(inOrder);
		// virtual start 15 is reported at 16, after p2's waiting event at 16
		Result late = run(20, waits(0, "p1"), waits(16, "p2"), boarding(16, "p1", 15, 16));

		assertThat(inOrderIntegral).isEqualTo(19.0); // [0,15) + [16,20)
		assertThat(waitingIntegral(late)).isEqualTo(inOrderIntegral);
		StationMeasures a = late.measures().get(0);
		assertThat(a.maxWaiting()).isEqualTo(1);
		assertThat(a.minutes().get(0).maxWaiting()).isEqualTo(1);
		assertThat(a.minutes().get(0).meanInService() * 60).isEqualTo(1.0);
	}

	@Test
	void t27WaitsAreGroupedByQueueEntryMinute() {
		Result result = run(400,
			waits(30, "p1"), waits(50, "p2"), waits(70, "p3"),
			boarding(90, "p3", 90, 91), enters(91, "p3"),
			boarding(130, "p1", 130, 131), enters(131, "p1"),
			boarding(350, "p2", 350, 351), enters(351, "p2"));

		List<MinuteStats> minutes = result.measures().get(0).minutes();
		assertThat(minutes).extracting(MinuteStats::minute).containsExactly(0, 1, 2, 3, 4, 5);
		MinuteStats m0 = minutes.get(0);
		assertThat(m0.queueEntries()).isEqualTo(2);
		assertThat(m0.meanWaitOfEntries()).isEqualTo(200.0);
		assertThat(m0.maxWaitOfEntries()).isEqualTo(300.0);
		assertThat(m0.servicesStarted()).isZero();
		assertThat(m0.waitingAtEnd()).isEqualTo(2);
		MinuteStats m1 = minutes.get(1);
		assertThat(m1.queueEntries()).isEqualTo(1);
		assertThat(m1.meanWaitOfEntries()).isEqualTo(20.0);
		assertThat(m1.servicesStarted()).isEqualTo(1);
		assertThat(minutes.get(2).servicesStarted()).isEqualTo(1);
		assertThat(minutes.get(3).meanWaitOfEntries()).isNaN();
		assertThat(minutes.get(3).maxWaitOfEntries()).isNaN();
		assertThat(minutes.get(5).waitingAtEnd()).isZero();
	}

	@Test
	void t27TripsOfSixtyMinutesOrMoreAreLeftOut() {
		List<Event> events = new ArrayList<>();
		trip(events, "p10", 0, 600);
		trip(events, "p59", 100, 59 * 60);
		trip(events, "p60", 200, 3600);
		trip(events, "p75", 300, 75 * 60);
		trip(events, "open", 400, Double.NaN);
		// a stage activity before the queue does not start a new trip
		events.add(new ActivityStartEvent(0, Id.createPersonId("p10"), null, null, "pt interaction"));
		events.add(new ActivityEndEvent(0, Id.createPersonId("p10"), null, null, "pt interaction"));
		events.sort(Comparator.comparingDouble(Event::getTime));
		Result result = run(5000, events.toArray(Event[]::new));

		StationMeasures a = result.measures().get(0);
		int graded = a.minutes().stream().flatMapToInt(m -> Arrays.stream(m.entriesByGrade())).sum();
		assertThat(graded).isEqualTo(2);
		assertThat(a.waitsOfLongTrips()).isEqualTo(2);
		assertThat(a.waitsOfOpenTrips()).isEqualTo(1);
		assertThat(a.waits()).hasSize(5);
		assertThat(row("p10").tripDuration()).isEqualTo(600.0);
		assertThat(row("p10").los()).isEqualTo("A");
		assertThat(row("p59").tripDuration()).isEqualTo(59 * 60.0);
		assertThat(row("p60").los()).isNull();
		assertThat(row("open").tripDuration()).isNaN();
	}

	@Test
	void rowsWaitForTheEndOfTheTrip() {
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, rows::add);
		EventsManager events = eventsFor(analysis);
		process(events, activityEnd(0, "p1", "h"), waits(0, "p1"), boarding(10, "p1", 10, 11), enters(11, "p1"), departs(12));
		assertThat(rows).isEmpty();

		process(events, new ActivityStartEvent(100, Id.createPersonId("p1"), null, null, "w"));
		assertThat(rows).singleElement().satisfies(r -> {
			assertThat(r.tripDuration()).isEqualTo(100.0);
			assertThat(r.cabinDeparture()).isEqualTo(12.0);
			assertThat(r.state()).isEqualTo(BOARDED);
		});
		events.finishProcessing();
		Result result = analysis.finish(100);
		assertThat(rows).hasSize(1);
		assertThat(result.measures().get(0).waitsOfOpenTrips()).isZero();
		assertThat(result.measures().get(0).minutes().get(0).entriesByGrade()[0]).isEqualTo(1);
	}

	@Test
	void countsAlightingsAndCabinVisits() {
		Result result = run(60,
			waits(0, "p1"),
			new CablecarPassengerServiceEvent(20, Kind.SERVICE_STARTED, Id.createPersonId("x"), Id.createVehicleId(CABIN), B,
				ServiceProcess.ALIGHTING, 20, 20.5, 0.5),
			new CablecarStopVisitClosedEvent(28, Id.createVehicleId(CABIN), A, 2, 0, 2, 1, CloseReason.SHARING_LIMIT),
			new CablecarStopVisitClosedEvent(40, Id.createVehicleId("cc_AB_1"), A, 6, 0, 6, 3, CloseReason.FULL),
			new CablecarStopVisitClosedEvent(50, Id.createVehicleId(CABIN), B, 0, 2, 0, 0, CloseReason.TERMINUS));

		StationMeasures a = result.measures().get(0);
		assertThat(a.closedBySharingLimit()).isEqualTo(1);
		assertThat(a.cabinsLeftWithFreeSeatsWhileWaiting()).isEqualTo(1);
		assertThat(a.meanOccupancyAtDeparture()).isEqualTo(4.0);
		assertThat(result.measures().get(1).alightings()).isEqualTo(1);
		assertThat(result.measures().get(1).meanOccupancyAtDeparture()).isNaN();
	}

	/**
	 * K7 with M2: an event in a closed minute is counted as late and still handled, so nobody is left open. Here p1's
	 * companions are not known yet, which holds the queue curve at p1's entry, so p3's entry still counts at its own time.
	 */
	@Test
	void anEventForAnAlreadyClosedMinuteIsCountedAsLateAndStillHandled() {
		CablecarEventsAnalysis analysis = started();
		EventsManager manager = eventsFor(analysis);
		process(manager, waits(30, "p1"), waits(10000, "p2"));
		assertThat(analysis.lateEvents()).isZero();
		process(manager, waits(35, "p3")); // minute 0 closed long ago
		assertThat(analysis.lateEvents()).isEqualTo(1);
		assertThat(analysis.checkedEvents()).isEqualTo(3);
		Result result = analysis.finish(10000);

		assertThat(result.measures().get(0).minutes().get(0).queueEntries()).isEqualTo(2);
		assertThat(row("p3").state()).isEqualTo(WAITING_AT_END);
		assertThat(row("p3").waitTime()).isEqualTo(10000 - 35.0);
		assertThat(waitingIntegral(result)).isEqualTo((10000 - 30) + (10000 - 35.0));
		assertThat(analysis.shiftedChangePoints()).isZero();
	}

	/**
	 * M2: once the queue curve is integrated past a late event's time, the event's change of the curve counts from the time
	 * the curve has reached, in that minute; its queue entry and its wait keep their own time. p1 waits from 30 and boards from
	 * 200 to 201, p2's entry at 10000 integrates the curve up to 201, then p3's entry at 35 arrives.
	 */
	@Test
	void theQueueChangeOfALateEventCountsFromTheTimeTheCurveHasReached() {
		CablecarEventsAnalysis analysis = started();
		EventsManager manager = eventsFor(analysis);
		process(manager, waits(30, "p1"), boarding(200, "p1", 200, 201), enters(201, "p1"), waits(10000, "p2"));
		process(manager, waits(35, "p3"));
		Result result = analysis.finish(10000);

		assertThat(analysis.lateEvents()).isEqualTo(1);
		assertThat(analysis.shiftedChangePoints()).isEqualTo(1);
		List<MinuteStats> minutes = result.measures().get(0).minutes();
		assertThat(minutes.get(0).queueEntries()).as("p1 and p3 entered in minute 0").isEqualTo(2);
		assertThat(minutes.get(0).meanWaiting() * 60).as("only p1 waits in minute 0").isEqualTo(30.0);
		assertThat(minutes.get(3).meanWaiting() * 60).as("p1 from 180 to 200, p3 from 201").isEqualTo(20.0 + 39.0);
		assertThat(row("p3").waitTime()).isEqualTo(10000 - 35.0);
		assertThat(row("p3").state()).isEqualTo(WAITING_AT_END);
	}

	/** M2: a late trip end still completes the trip, so the wait gets its grade instead of staying open. */
	@Test
	void aLateTripEndStillCompletesTheTrip() {
		CablecarEventsAnalysis analysis = started();
		EventsManager manager = eventsFor(analysis);
		process(manager, activityEnd(0, "p1", "h"), waits(0, "p1"), boarding(10, "p1", 10, 11), enters(11, "p1"), departs(12),
				waits(10000, "p2"));
		process(manager, new ActivityStartEvent(100, Id.createPersonId("p1"), null, null, "w"));
		Result result = analysis.finish(10000);

		assertThat(analysis.lateEvents()).isEqualTo(1);
		assertThat(row("p1").tripDuration()).isEqualTo(100.0);
		assertThat(row("p1").los()).isEqualTo("A");
		assertThat(result.measures().get(0).waitsOfOpenTrips()).isZero();
	}

	@Test
	void anEventExactlyAtTheMinuteEdgeIsNotLate() {
		CablecarEventsAnalysis analysis = started();
		EventsManager manager = eventsFor(analysis);
		double last = 10000;
		// the first open minute is the one that holds (last - horizon); its start is not late, one second before is
		double firstOpen = 60.0 * Math.floor((last - index.maxBoardingWindow() - 1) / 60.0);
		process(manager, waits(last, "p1"), waits(firstOpen, "p2"));
		assertThat(analysis.lateEvents()).isZero();
		process(manager, waits(firstOpen - 1, "p3"));
		assertThat(analysis.lateEvents()).isEqualTo(1);
	}

	@Test
	void aBoardingWithoutQueueEntryIsCountedAsUnmatched() {
		CablecarEventsAnalysis analysis = started();
		EventsManager manager = eventsFor(analysis);
		process(manager, boarding(10, "ghost", 10, 11), enters(11, "ghost"));
		assertThat(analysis.unmatchedEvents()).isEqualTo(2);
		assertThat(analysis.lateEvents()).isZero();
		Result result = analysis.finish(11);
		assertThat(result.measures().get(0).boardings()).isZero();
		assertThat(rows).isEmpty();
		analysis.startIteration(1, rows::add);
		assertThat(analysis.unmatchedEvents()).isZero();
	}

	@Test
	void aPersonEnteringANonCabinVehicleIsNotUnmatched() {
		CablecarEventsAnalysis analysis = started();
		process(eventsFor(analysis), new PersonEntersVehicleEvent(5, Id.createPersonId("x"), Id.createVehicleId("bus1")));
		assertThat(analysis.unmatchedEvents()).isZero();
	}

	@Test
	void aCabinDriverEnteringHisVehicleIsNotUnmatched() {
		CablecarEventsAnalysis analysis = started();
		process(eventsFor(analysis),
			new TransitDriverStartsEvent(0, Id.createPersonId("drv"), Id.createVehicleId(CABIN),
				Id.create("line", TransitLine.class), Id.create("route", TransitRoute.class), Id.create("dep", Departure.class)),
			new PersonEntersVehicleEvent(0, Id.createPersonId("drv"), Id.createVehicleId(CABIN)));
		assertThat(analysis.unmatchedEvents()).isZero();
	}

	@Test
	void virtualTimesBeforeTheCallSecondAreNotLate() {
		// the service starts virtually at 100 but is reported at 160, two minutes later; the event itself is on time
		CablecarEventsAnalysis analysis = started();
		process(eventsFor(analysis), waits(0, "p1"), waits(150, "p2"), boarding(160, "p1", 100, 101));
		assertThat(analysis.lateEvents()).isZero();
		Result result = analysis.finish(200);
		assertThat(result.measures().get(0).minutes().get(1).servicesStarted()).isEqualTo(1);
		assertThat(rows).extracting(PassengerRow::person, PassengerRow::state)
			.containsExactlyInAnyOrder(tuple("p1", IN_SERVICE_AT_END), tuple("p2", WAITING_AT_END));
	}

	private CablecarEventsAnalysis started() {
		rows.clear();
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, rows::add);
		return analysis;
	}

	/** Capacity 1 at A: p1 starts at 10, p2 waited outside from 0 to 10, walked in and starts at 20. */
	@Test
	void walkInsAreCountedWithTheirOutsideWait() {
		limitAtA(1, 1.2);
		Result result = run(30,
			waits(0, "p1"), waits(0, "p2"),
			boarding(10, "p1", 10, 11), enters(11, "p1"),
			walkedIn(20, "p2", 0, 10), boarding(20, "p2", 20, 21));

		StationMeasures a = result.measures().get(0);
		assertThat(a.walkIns()).isEqualTo(1);
		assertThat(a.outsideWaits()).containsExactly(10.0);
		assertThat(a.maxOutside()).isEqualTo(1);
		assertThat(a.maxWaiting()).isEqualTo(2);
		assertThat(a.maxInside()).isEqualTo(1);
		MinuteStats minute = a.minutes().get(0);
		// waiting is 2 for 10 s and 1 for 10 s; p2 is outside for 10 s, then walks in (10 s, still outside the area)
		assertThat(minute.meanWaiting() * 60).isEqualTo(30.0);
		assertThat(minute.waitingOutside() * 60).isEqualTo(20.0);
		assertThat(minute.waitingInside() * 60).isEqualTo(10.0);
	}

	/** Three people wait from 0 on and nobody boards: two are outside to the end, and none has a WALKED_IN event. */
	@Test
	void peopleStillOutsideAtTheEndCountAsOutside() {
		limitAtA(1, 1.2);
		Result result = run(60, waits(0, "p1"), waits(0, "p2"), waits(0, "p3"));

		StationMeasures a = result.measures().get(0);
		assertThat(a.walkIns()).isZero();
		assertThat(a.outsideWaits()).isEmpty();
		assertThat(a.maxWaiting()).isEqualTo(3);
		assertThat(a.maxOutside()).isEqualTo(2);
		assertThat(a.maxInside()).isEqualTo(1);
		MinuteStats minute = a.minutes().get(0);
		assertThat(minute.waitingOutside()).isEqualTo(2.0);
		assertThat(minute.waitingInside()).isEqualTo(1.0);
	}

	/** A boarding that starts at 12, before the walk-in from 10 to 20 ends: inside is cut at 0 and the case is counted. */
	@Test
	void aBoardingBeforeTheWalkInEndsIsCountedAndInsideStaysNonNegative() {
		limitAtA(1, 1.2);
		CablecarEventsAnalysis analysis = started();
		process(eventsFor(analysis), waits(0, "p1"), waits(0, "p2"), boarding(10, "p1", 10, 11), enters(11, "p1"),
			walkedIn(12, "p2", 0, 10), boarding(12, "p2", 12, 13));
		Result result = analysis.finish(30);

		assertThat(analysis.unmatchedEvents()).isPositive();
		StationMeasures a = result.measures().get(0);
		assertThat(a.maxInside()).isNotNegative();
		assertThat(a.minutes()).allSatisfy(m -> {
			assertThat(m.waitingInside()).isNotNegative();
			assertThat(m.waitingOutside()).isLessThanOrEqualTo(m.meanWaiting() + 1e-9);
		});
	}

	/** p2 walks in from 55 to 65: its walk-in and the wait outside before it are split at the minute edge. */
	@Test
	void aWalkInThatSpansAMinuteBoundaryIsSplit() {
		limitAtA(1, 1.2);
		Result result = run(70,
			waits(0, "p1"), waits(0, "p2"),
			boarding(55, "p1", 55, 56), enters(56, "p1"),
			walkedIn(65, "p2", 0, 55), boarding(65, "p2", 65, 66));

		StationMeasures a = result.measures().get(0);
		// minute 0: waiting 2 for 55 s and 1 for 5 s; outside 1 for 55 s (excess) and 1 for 5 s (walking in)
		MinuteStats first = a.minutes().get(0);
		assertThat(first.meanWaiting() * 60).isEqualTo(115.0);
		assertThat(first.waitingOutside() * 60).isEqualTo(60.0);
		assertThat(first.waitingInside() * 60).isEqualTo(55.0);
		// minute 1: p2 waits 5 s more and is outside, walking in, for all of it
		MinuteStats second = a.minutes().get(1);
		assertThat(second.meanWaiting() * 60).isEqualTo(5.0);
		assertThat(second.waitingOutside() * 60).isEqualTo(5.0);
		assertThat(second.waitingInside()).isZero();
		assertThat(a.outsideWaits()).containsExactly(55.0);
		assertThat(a.maxOutside()).isEqualTo(1);
	}

	@Test
	void areaLosUsesThePeopleInside() {
		limitAtA(1, 1.2);
		Result result = run(30,
			waits(0, "p1"), waits(0, "p2"),
			boarding(10, "p1", 10, 11), enters(11, "p1"),
			walkedIn(20, "p2", 0, 10), boarding(20, "p2", 20, 21));

		StationEvaluation a = CablecarEvaluator.evaluate(result.measures(), spec, AnalysisSettings.DEFAULTS).get(0);
		// 1.2 m^2 for the one person inside is grade A; for both of them it would be 0.6 m^2, grade D
		assertThat(a.areaPerPersonAtPeak().getAsDouble()).isEqualTo(1.2);
		assertThat(a.areaGrade()).contains(Grade.A);
		assertThat(a.measures().maxWaiting()).isEqualTo(2);
	}

	@Test
	void withoutALimitNobodyIsOutside() {
		Result result = run(12, waits(0, "p1"), waits(5, "p2"), boarding(10, "p1", 10, 11), enters(11, "p1"));
		StationMeasures a = result.measures().get(0);
		assertThat(a.walkIns()).isZero();
		assertThat(a.maxOutside()).isZero();
		assertThat(a.maxInside()).isEqualTo(a.maxWaiting());
		assertThat(a.minutes()).allSatisfy(m -> {
			assertThat(m.waitingOutside()).isZero();
			assertThat(m.waitingInside()).isEqualTo(m.meanWaiting());
		});
	}

	/** Gives the stop at A a waiting area of {@code squareMeters} that holds {@code capacity} persons. */
	private void limitAtA(int capacity, double squareMeters) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "limited", "fixture-6seat.xml");
		Path file = Path.of(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile());
		try {
			String text = Files.readString(file, StandardCharsets.UTF_8);
			String stop = "boardingProfile=\"one\"/>";
			assertThat(text).contains(stop);
			Files.writeString(file, text.replace(stop, "boardingProfile=\"one\" waitingAreaSquareMeters=\"" + squareMeters
				+ "\" waitingAreaCapacity=\"" + capacity + "\"/>"), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
	}

	private static CablecarPassengerServiceEvent walkedIn(double time, String person, double outsideSince, double virtualTime) {
		return CablecarPassengerServiceEvent.walkedIn(time, Id.createPersonId(person), Id.createVehicleId(CABIN), A,
			outsideSince, virtualTime);
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	private Result run(double endTime, Event... events) {
		rows.clear();
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, rows::add);
		EventsManager manager = eventsFor(analysis);
		process(manager, events);
		manager.finishProcessing();
		return analysis.finish(endTime);
	}

	private PassengerRow row(String person) {
		return rows.stream().filter(r -> r.person().equals(person)).findFirst().orElseThrow();
	}

	private static EventsManager eventsFor(CablecarEventsAnalysis analysis) {
		EventsManager events = EventsUtils.createEventsManager();
		events.addHandler(analysis);
		events.initProcessing();
		return events;
	}

	private static void process(EventsManager manager, Event... events) {
		for (Event e : events) {
			manager.processEvent(e);
		}
	}

	private static double waitingIntegral(Result result) {
		return result.measures().get(0).minutes().stream().mapToDouble(m -> m.meanWaiting() * 60).sum();
	}

	/** A trip from h to w with a 10 s wait at A; no w if the duration is NaN. */
	private static void trip(List<Event> events, String person, double start, double duration) {
		events.add(activityEnd(start, person, "h"));
		events.add(waits(start, person));
		events.add(boarding(start + 10, person, start + 10, start + 11));
		events.add(enters(start + 11, person));
		if (!Double.isNaN(duration)) {
			events.add(new ActivityStartEvent(start + duration, Id.createPersonId(person), null, null, "w"));
		}
	}

	private static ActivityEndEvent activityEnd(double time, String person, String type) {
		return new ActivityEndEvent(time, Id.createPersonId(person), null, null, type);
	}

	private static AgentWaitingForPtEvent waits(double time, String person) {
		return new AgentWaitingForPtEvent(time, Id.createPersonId(person), A, B);
	}

	private static CablecarPassengerServiceEvent boarding(double time, String person, double start, double end) {
		return new CablecarPassengerServiceEvent(time, Kind.SERVICE_STARTED, Id.createPersonId(person),
			Id.createVehicleId(CABIN), A, ServiceProcess.BOARDING, start, end, end - start);
	}

	private static PersonEntersVehicleEvent enters(double time, String person) {
		return new PersonEntersVehicleEvent(time, Id.createPersonId(person), Id.createVehicleId(CABIN));
	}

	private static VehicleDepartsAtFacilityEvent departs(double time) {
		return new VehicleDepartsAtFacilityEvent(time, Id.createVehicleId(CABIN), A, 0.0);
	}
}
