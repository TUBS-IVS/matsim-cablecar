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
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityEndEvent;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonDepartureEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.Feeder;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.LineRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.OdRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.Result;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.events.EventsUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/**
 * The ride analysis on synthetic events of the grid scenario: the cable car line {@code L1} with route AC (stops A, B, C;
 * section AB 1540 m, section BC {@code hypot(1400, 500)} m) and the feeder bus line {@code feeder} with its vehicles
 * {@code bus_F_<k>}.
 */
class CablecarRideAnalysisTest {

	private static final Id<TransitStopFacility> AC_A = facility("cc_AC_A");
	private static final Id<TransitStopFacility> AC_B = facility("cc_AC_B");
	private static final Id<TransitStopFacility> AC_C = facility("cc_AC_C");
	private static final double AC_KM = (1540 + Math.hypot(1400, 500)) / 1000;

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private CablecarRideAnalysis analysis;

	@BeforeEach
	void setUp() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		CablecarServiceIndex index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		analysis = new CablecarRideAnalysis(index, scenario, AnalysisSettings.DEFAULTS);
	}

	@Test
	void ridesTransfersAndOd() {
		Result r = run(day());

		assertThat(r.ptTrips()).isEqualTo(5);                              // x1, x2, x3, x5, x6; not x4
		assertThat(r.lines()).extracting(LineRides::lineId).containsExactly("L1");
		LineRides l1 = r.lines().getFirst();
		assertThat(l1.rides()).isEqualTo(4);                               // the driver does not ride
		assertThat(l1.ridesWithTransfer()).isEqualTo(1);                   // x1 from the feeder
		assertThat(l1.cablecarTrips()).isEqualTo(4);
		assertThat(l1.passengerKm()).isCloseTo(AC_KM + 2 * 1.540, within(1e-9)); // x1 A–C, x2 and x6 A–B, x5 none
		assertThat(l1.tripsByModeBefore()).containsExactly(entry("cablecar", 4));  // first iteration of the run
		FacilityRides a = facility(r, "cc_AC_A");
		assertThat(a.boardings()).isEqualTo(4);
		assertThat(a.boardingsWithTransitAccess()).isEqualTo(1);
		assertThat(a.accessByCategory()).containsExactly(entry("feeder", 1), entry("walk", 3));
		assertThat(a.boardingsPerBin()).containsExactly(entry(24, 4));
		assertThat(a.alightings()).isZero();
		FacilityRides b = facility(r, "cc_AC_B");
		assertThat(b.alightings()).isEqualTo(2);
		assertThat(b.alightingsWithTransitEgress()).isZero();
		assertThat(b.egressByCategory()).containsExactly(entry("unknown", 1), entry("walk", 1)); // x6 open, x2 walks
		assertThat(b.alightingsPerBin()).containsExactly(entry(24, 2));
		FacilityRides c = facility(r, "cc_AC_C");
		assertThat(c.egressByCategory()).containsExactly(entry("walk", 1));
		assertThat(c.alightingsPerBin()).containsExactly(entry(24, 1));
		assertThat(r.od()).extracting(OdRides::lineId, OdRides::routeId, OdRides::fromStation, OdRides::toStation,
				OdRides::rides)
			.containsExactly(tuple("L1", "AC", "A", "B", 2), tuple("L1", "AC", "A", "C", 1),
				tuple("L1", "AC", "A", "unknown", 1));
		assertThat(r.od().get(0).passengerKm()).isCloseTo(2 * 1.540, within(1e-9));
		assertThat(r.od().get(1).passengerKm()).isCloseTo(AC_KM, within(1e-9));
		assertThat(r.od().get(2).passengerKm()).isZero();
	}

	@Test
	void everyFacilityIsListedInTheOrderOfTheIndex() {
		Result r = run();

		assertThat(r.facilities()).extracting(FacilityRides::lineId, FacilityRides::routeId, FacilityRides::stationId,
				f -> f.facilityId().toString())
			.containsExactly(tuple("L1", "AC", "A", "cc_AC_A"), tuple("L1", "AC", "B", "cc_AC_B"),
				tuple("L1", "AC", "C", "cc_AC_C"), tuple("L1", "CA", "C", "cc_CA_C"), tuple("L1", "CA", "B", "cc_CA_B"),
				tuple("L1", "CA", "A", "cc_CA_A"));
		assertAllZero(r);
	}

	@Test
	void startIterationClearsTheIteration() {
		run(day());

		analysis.startIteration(1);
		// the people still on board leave the cabin and end their trips: any state that survived would count them
		process(leaves(30000, "x5", "cc_AC_0"), depart(30001, "x5", "walk", "pt"), start(30100, "x5", "w"),
			start(30100, "x6", "w"));

		assertAllZero(analysis.finish());
	}

	@Test
	void finishDoesNotChangeTheState() {
		analysis.startIteration(0);
		process(day());
		Result first = analysis.finish();
		Result second = analysis.finish();

		assertThat(second).isEqualTo(first);
		// the open trips go on after the first finish and close with their own egress
		process(arrives(22148, "cc_AC_0", AC_C), leaves(22150, "x5", "cc_AC_0"), depart(22150, "x5", "walk", "pt"),
			start(22300, "x5", "w"));
		Result later = analysis.finish();
		assertThat(facility(later, "cc_AC_C").egressByCategory()).containsExactly(entry("walk", 2));
		assertThat(later.ptTrips()).isEqualTo(5);
	}

	@Test
	void aVehicleWithoutDriverEventTakesItsLineFromTheSchedule() {
		Result r = run(
			// no TransitDriverStartsEvent for bus_F_1
			end(21000, "y", "h"), depart(21000, "y", "walk", "pt"), depart(21100, "y", "pt", "pt"),
			enters(21100, "y", "bus_F_1"), leaves(21300, "y", "bus_F_1"), depart(21300, "y", "walk", "pt"),
			start(21500, "y", "w"));

		assertThat(r.ptTrips()).isEqualTo(1);
		assertThat(r.lines().getFirst().cablecarTrips()).isZero();
	}

	@Test
	void aRideBetweenTwoBusesTransfersOnBothSides() {
		Result r = run(
			driver("pt_bus_F_0", "bus_F_0", "feeder"), driver("pt_cc_AC_0", "cc_AC_0", "cc_L1"),
			driver("pt_bus_F_1", "bus_F_1", "feeder"),
			end(21000, "z", "h"), depart(21000, "z", "pt", "pt"), enters(21000, "z", "bus_F_0"),
			leaves(21300, "z", "bus_F_0"), depart(21300, "z", "walk", "pt"), depart(21400, "z", "pt", "pt"),
			waits(21400, "z", AC_A), arrives(21600, "cc_AC_0", AC_A), enters(21611, "z", "cc_AC_0"),
			arrives(21868, "cc_AC_0", AC_B), leaves(21870, "z", "cc_AC_0"), depart(21870, "z", "walk", "pt"),
			depart(21900, "z", "pt", "pt"), enters(21900, "z", "bus_F_1"), leaves(22000, "z", "bus_F_1"),
			depart(22000, "z", "walk", "pt"), start(22100, "z", "w"));

		assertThat(r.ptTrips()).isEqualTo(1);
		assertThat(r.lines().getFirst().ridesWithTransfer()).isEqualTo(1);
		assertThat(facility(r, "cc_AC_A").boardingsWithTransitAccess()).isEqualTo(1);
		assertThat(facility(r, "cc_AC_B").alightingsWithTransitEgress()).isEqualTo(1);
		assertThat(facility(r, "cc_AC_B").egressByCategory()).containsExactly(entry("feeder", 1));
	}

	@Test
	void modeBeforeIsTheSameTripInTheFirstIteration() {
		analysis.startIteration(5);
		process(concat(drivers(), carTrip("c1", 20000), carTrip("c1", 20700), walkTrip("w1", 20000), busTrip("b1", 20000),
			cablecarTrip("k1", 21000)));
		assertThat(analysis.finish().lines().getFirst().tripsByModeBefore()).containsExactly(entry("cablecar", 1));

		analysis.startIteration(6);
		process(concat(drivers(), cablecarTrip("c1", 20000), carTrip("c1", 20700), cablecarTrip("w1", 21000),
			cablecarTrip("b1", 21200), cablecarTrip("k1", 21400), cablecarTrip("n1", 21600)));
		LineRides l1 = analysis.finish().lines().getFirst();
		assertThat(l1.rides()).isEqualTo(5);
		assertThat(l1.tripsByModeBefore()).containsExactly(entry("cablecar", 1), entry("car", 1), entry("pt", 1),
			entry("unknown", 1), entry("walk", 1));      // k1, c1, b1, n1, w1 (walk-only although routed as pt)
	}

	@Test
	void aTripStillOpenAtTheEndOfTheFirstIterationIsInTheBaseline() {
		analysis.startIteration(5);
		process(concat(drivers(), new Event[] {end(20000, "o1", "h"), depart(20000, "o1", "car", "car")}));
		analysis.startIteration(6);
		process(concat(drivers(), cablecarTrip("o1", 21000)));
		assertThat(analysis.finish().lines().getFirst().tripsByModeBefore()).containsExactly(entry("car", 1));
	}

	/**
	 * cablecar.evaluation.modeShiftBaselineTrips: the mode before is the main_mode of the same person and trip_number in the
	 * reference run's trips, also in the first iteration; a trip it lacks or with an empty main_mode is unknown.
	 */
	@Test
	void modeBeforeFromTheTripsOfAReferenceRun() throws java.io.IOException {
		java.nio.file.Path trips = java.nio.file.Path.of(utils.getOutputDirectory(), "reference", "output_trips.csv.gz");
		java.nio.file.Files.createDirectories(trips.getParent());
		try (java.io.Writer out = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(
				java.nio.file.Files.newOutputStream(trips)), java.nio.charset.StandardCharsets.UTF_8)) {
			out.write(String.join("\n", "person;trip_number;trip_id;dep_time;main_mode;longest_distance_mode",
					"c1;1;c1_1;05:33:20;car;car", "c1;2;c1_2;05:45:00;car;car", "k1;1;k1_1;05:50:00;pt;pt",
					"w1;1;w1_1;05:50:00;walk;walk", "b1;1;b1_1;05:50:00;;", ""));
		}
		Scenario scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		AnalysisSettings settings = new AnalysisSettings(AnalysisSettings.DEFAULTS.waitBoundsMinutes(),
			AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 60, 15, java.util.Optional.of(trips.toUri().toURL()), true, true, true);
		analysis = new CablecarRideAnalysis(CablecarServiceIndex.build(spec, scenario.getTransitSchedule()), scenario, settings);

		analysis.startIteration(5);
		process(concat(drivers(), cablecarTrip("k1", 21000)));
		assertThat(analysis.finish().lines().getFirst().tripsByModeBefore()).containsExactly(entry("pt", 1));

		analysis.startIteration(6);
		process(concat(drivers(), cablecarTrip("c1", 20000), carTrip("c1", 20700), cablecarTrip("w1", 21000),
			cablecarTrip("b1", 21200), cablecarTrip("n1", 21600)));
		assertThat(analysis.finish().lines().getFirst().tripsByModeBefore()).containsExactly(entry("car", 1),
			entry("unknown", 2), entry("walk", 1));      // c1, b1 (empty main_mode) and n1 (not in the file), w1
	}

	@Test
	void referenceTripsWithoutTheColumnsAreRejected() throws java.io.IOException {
		java.nio.file.Path trips = java.nio.file.Path.of(utils.getOutputDirectory(), "legs.csv");
		java.nio.file.Files.createDirectories(trips.getParent());
		java.nio.file.Files.writeString(trips, String.join("\n", "person,leg_number,mode", "c1,1,car", ""));
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> CablecarRideAnalysis.readReferenceTrips(trips.toUri().toURL()))
			.hasMessageContaining("person, trip_number and main_mode");
		java.nio.file.Files.writeString(trips, String.join("\n", "person,trip_number,main_mode", "c1,1,car", ""));
		assertThat(CablecarRideAnalysis.readReferenceTrips(trips.toUri().toURL())).hasSize(1).containsValue("car");
	}

	@Test
	void aRideWithoutALegBeforeHasTheEgressUnknown() {
		Result r = run(concat(drivers(), new Event[] {end(21000, "g", "h"), waits(21400, "g", AC_A),
			arrives(21600, "cc_AC_0", AC_A), enters(21611, "g", "cc_AC_0"), arrives(21868, "cc_AC_0", AC_B),
			leaves(21870, "g", "cc_AC_0"), depart(21871, "g", "walk", "pt"), start(21990, "g", "w")}));

		assertThat(facility(r, "cc_AC_B").egressByCategory()).containsExactly(entry("unknown", 1));
	}

	@Test
	void theFeederIsRecordedAtTheQueueEntry() {
		run(day());

		assertThat(analysis.feederOf("x1", "cc_AC_A", 21400))
			.isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
		assertThat(analysis.feederOf("x2", "cc_AC_A", 21400)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
		assertThat(analysis.feederOf("x1", "cc_AC_A", 21401)).isEqualTo(Feeder.NONE);   // no entry at that time
		assertThat(analysis.feederOf("x4", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);   // x4 drove
	}

	@Test
	void aPassengerRowFindsTheFeederOfItsQueueEntry() {
		run(day());

		assertThat(analysis.feederOf(row("x1", 21400)))
			.isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
		assertThat(analysis.feederOf(row("x1", 21401))).isEqualTo(Feeder.NONE);
	}

	@Test
	void theFeederOfEveryBoardedEntryIsItsAccessCategory() {
		Result r = run(day());

		assertThat(Stream.of("x1", "x2", "x5", "x6").map(x -> analysis.feederOf(x, "cc_AC_A", 21400).category()))
			.containsExactlyInAnyOrder("feeder", "walk", "walk", "walk");
		assertThat(facility(r, "cc_AC_A").accessByCategory()).containsExactly(entry("feeder", 1), entry("walk", 3));
	}

	/** Review Focus 2: bus, bus, walk, cable car; the second bus is the feeder, with the time z left it. */
	@Test
	void theNearestTransitRideIsTheFeeder() {
		run(driver("pt_bus_F_0", "bus_F_0", "feeder"), driver("pt_bus_F_1", "bus_F_1", "feeder"),
			end(21000, "z", "h"), depart(21000, "z", "walk", "pt"), depart(21100, "z", "pt", "pt"),
			enters(21100, "z", "bus_F_0"), leaves(21200, "z", "bus_F_0"), depart(21200, "z", "walk", "pt"),
			depart(21250, "z", "pt", "pt"), enters(21250, "z", "bus_F_1"), leaves(21350, "z", "bus_F_1"),
			depart(21350, "z", "walk", "pt"), depart(21400, "z", "pt", "pt"), waits(21400, "z", AC_A));

		assertThat(analysis.feederOf("z", "cc_AC_A", 21400))
			.isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_1"), 21350));
	}

	@Test
	void anActivityBetweenBusAndCableCarEndsTheTrip() {
		run(concat(drivers(), new Event[] {end(21000, "y", "h"), depart(21000, "y", "walk", "pt"),
			depart(21100, "y", "pt", "pt"), enters(21100, "y", "bus_F_0"), leaves(21300, "y", "bus_F_0"),
			depart(21300, "y", "walk", "pt"), start(21350, "y", "shop"), end(21380, "y", "shop"),
			depart(21380, "y", "walk", "pt"), depart(21400, "y", "pt", "pt"), waits(21400, "y", AC_A)}));

		assertThat(analysis.feederOf("y", "cc_AC_A", 21400)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
	}

	@Test
	void aPersonStillWaitingAtTheEndKeepsTheFeeder() {
		run(concat(drivers(), byBusToA("x7")));   // no cabin comes

		assertThat(analysis.feederOf("x7", "cc_AC_A", 21400))
			.isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
	}

	@Test
	void companionsTakeTheFeederOfTheirAgent() {
		run(concat(drivers(), byBusToA("x1"), new Event[] {arrives(21600, "cc_AC_0", AC_A),
			CablecarPassengerServiceEvent.companionsJoined(21600, Id.createPersonId("x1"), Id.createVehicleId("cc_AC_0"),
				AC_A, 2, 0, 3)}));

		Feeder x1 = analysis.feederOf("x1", "cc_AC_A", 21400);
		assertThat(x1).isEqualTo(new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300));
		assertThat(analysis.feederOf("x1#c1", "cc_AC_A", 21400)).isEqualTo(x1);
		assertThat(analysis.feederOf("x1#c2", "cc_AC_A", 21400)).isEqualTo(x1);
		assertThat(analysis.feederOf("x1#c3", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
	}

	/** An accepted join at a stop where the agent did not queue gets no feeder, at neither stop. */
	@Test
	void companionsJoiningWhereTheirAgentHasNoQueueEntryGetNoFeeder() {
		run(concat(drivers(), byBusToA("x1"), new Event[] {arrives(21600, "cc_AC_0", AC_B),
			CablecarPassengerServiceEvent.companionsJoined(21600, Id.createPersonId("x1"), Id.createVehicleId("cc_AC_0"),
				AC_B, 1, 0, 3)}));

		assertThat(analysis.unmatchedCompanionEvents()).isZero();
		assertThat(analysis.feederOf("x1#c1", "cc_AC_B", 21400)).isEqualTo(Feeder.NONE);
		assertThat(analysis.feederOf("x1#c1", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
	}

	/** A join takes the agent's queue entry of the same trip only, never one of an earlier trip at that stop. */
	@Test
	void companionsDoNotTakeTheQueueEntryOfAnEarlierTrip() {
		run(concat(drivers(), byBusToA("q"), new Event[] {arrives(21600, "cc_AC_0", AC_A), enters(21611, "q", "cc_AC_0"),
			arrives(21868, "cc_AC_0", AC_B), leaves(21870, "q", "cc_AC_0"), depart(21870, "q", "walk", "pt"),
			start(22000, "q", "w"), end(30000, "q", "w"), depart(30000, "q", "walk", "pt"), depart(30100, "q", "pt", "pt"),
			CablecarPassengerServiceEvent.companionsJoined(30200, Id.createPersonId("q"), Id.createVehicleId("cc_AC_1"),
				AC_A, 1, 0, 3)}));   // no wait in the evening trip

		assertThat(analysis.feederOf("q", "cc_AC_A", 21400).transit()).isTrue();
		assertThat(analysis.feederOf("q#c1", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
	}

	/** A join that repeats one of a companion still waiting is dropped and copies nothing. */
	@Test
	void aDuplicateJoinCopiesNoFeeder() {
		Feeder bus = new Feeder("feeder", true, Id.createVehicleId("bus_F_0"), 21300);
		run(concat(drivers(), byBusToA("x1"), new Event[] {arrives(21600, "cc_AC_0", AC_A),
			CablecarPassengerServiceEvent.companionsJoined(21600, Id.createPersonId("x1"), Id.createVehicleId("cc_AC_0"),
				AC_A, 1, 0, 3),
			waits(21700, "x1", AC_A),
			CablecarPassengerServiceEvent.companionsJoined(21700, Id.createPersonId("x1"), Id.createVehicleId("cc_AC_0"),
				AC_A, 1, 0, 3)}));

		assertThat(analysis.unmatchedCompanionEvents()).isEqualTo(1);
		assertThat(analysis.feederOf("x1", "cc_AC_A", 21700)).isEqualTo(bus);
		assertThat(analysis.feederOf("x1#c1", "cc_AC_A", 21400)).isEqualTo(bus);
		assertThat(analysis.feederOf("x1#c1", "cc_AC_A", 21700)).isEqualTo(Feeder.NONE);
	}

	@Test
	void aWaitOutsideATripRecordsNoFeeder() {
		run(concat(drivers(), new Event[] {waits(21400, "n", AC_A)}));   // n ended no activity

		assertThat(analysis.feederOf("n", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
	}

	/** Review Focus 3: by bus in the morning, on foot in the evening, at the same stop. */
	@Test
	void twoQueueEntriesOfOnePersonKeepTheirOwnFeeders() {
		run(concat(drivers(), byBusToA("q"), new Event[] {arrives(21600, "cc_AC_0", AC_A), enters(21611, "q", "cc_AC_0"),
			arrives(21868, "cc_AC_0", AC_B), leaves(21870, "q", "cc_AC_0"), depart(21870, "q", "walk", "pt"),
			start(22000, "q", "w"), end(30000, "q", "w"), depart(30000, "q", "walk", "pt"), depart(30100, "q", "pt", "pt"),
			waits(30100, "q", AC_A)}));

		assertThat(analysis.feederOf("q", "cc_AC_A", 21400).vehicle()).isEqualTo(Id.createVehicleId("bus_F_0"));
		assertThat(analysis.feederOf("q", "cc_AC_A", 30100)).isEqualTo(new Feeder("walk", false, null, Double.NaN));
	}

	@Test
	void startIterationClearsTheFeeders() {
		run(day());

		analysis.startIteration(1);
		assertThat(analysis.feederOf("x1", "cc_AC_A", 21400)).isEqualTo(Feeder.NONE);
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	/** The events of the brief's table in time order. */
	private static Event[] day() {
		List<Event> e = new ArrayList<>();
		e.add(driver("pt_bus_F_0", "bus_F_0", "feeder"));
		e.add(driver("pt_cc_AC_0", "cc_AC_0", "cc_L1"));
		for (String x : List.of("x1", "x2", "x3", "x5", "x6")) {
			e.add(end(21000, x, "h"));
			e.add(depart(21000, x, "walk", "pt"));
		}
		e.add(end(21000, "x4", "h"));
		e.add(depart(21000, "x4", "car", "car"));
		e.add(enters(21000, "x4", "x4_car"));
		for (String x : List.of("x1", "x3")) {
			e.add(depart(21100, x, "pt", "pt"));
			e.add(enters(21100, x, "bus_F_0"));
		}
		for (String x : List.of("x1", "x3")) {
			e.add(leaves(21300, x, "bus_F_0"));
			e.add(depart(21300, x, "walk", "pt"));
		}
		for (String x : List.of("x1", "x2", "x5", "x6")) {
			e.add(depart(21400, x, "pt", "pt"));
			e.add(waits(21400, x, AC_A));
		}
		e.add(start(21500, "x3", "w"));
		e.add(leaves(21500, "x4", "x4_car"));
		e.add(start(21500, "x4", "w"));
		e.add(arrives(21600, "cc_AC_0", AC_A));
		e.add(new PersonEntersVehicleEvent(21610, Id.createPersonId("pt_cc_AC_0"), Id.createVehicleId("cc_AC_0")));
		for (String x : List.of("x1", "x2", "x5", "x6")) {
			e.add(enters(21611, x, "cc_AC_0"));
		}
		e.add(arrives(21868, "cc_AC_0", AC_B));
		e.add(leaves(21870, "x2", "cc_AC_0"));
		e.add(leaves(21870, "x6", "cc_AC_0"));
		e.add(depart(21871, "x2", "walk", "pt"));
		e.add(start(21990, "x2", "w"));
		e.add(arrives(22148, "cc_AC_0", AC_C));
		e.add(leaves(22150, "x1", "cc_AC_0"));
		e.add(depart(22150, "x1", "walk", "pt"));
		e.add(start(22300, "x1", "w"));
		return e.toArray(Event[]::new);
	}

	private static Event[] concat(Object... parts) {
		List<Event> e = new ArrayList<>();
		for (Object part : parts) {
			e.addAll(List.of((Event[]) part));
		}
		return e.toArray(Event[]::new);
	}

	private static Event[] drivers() {
		return new Event[] {driver("pt_bus_F_0", "bus_F_0", "feeder"), driver("pt_cc_AC_0", "cc_AC_0", "cc_L1")};
	}

	private static Event[] carTrip(String p, double t) {
		return new Event[] {end(t, p, "h"), depart(t, p, "car", "car"), enters(t, p, p + "_car"),
			leaves(t + 300, p, p + "_car"), start(t + 300, p, "w")};
	}

	private static Event[] walkTrip(String p, double t) {
		return new Event[] {end(t, p, "h"), depart(t, p, "walk", "pt"), start(t + 300, p, "w")};
	}

	private static Event[] busTrip(String p, double t) {
		return new Event[] {end(t, p, "h"), depart(t, p, "walk", "pt"), depart(t + 100, p, "pt", "pt"),
			enters(t + 100, p, "bus_F_0"), leaves(t + 300, p, "bus_F_0"), depart(t + 300, p, "walk", "pt"),
			start(t + 500, p, "w")};
	}

	/** As x1 of {@link #day()} up to the wait: by bus_F_0 (left at 21300), on foot to cc_AC_A, queued from 21400. */
	private static Event[] byBusToA(String p) {
		return new Event[] {end(21000, p, "h"), depart(21000, p, "walk", "pt"), depart(21100, p, "pt", "pt"),
			enters(21100, p, "bus_F_0"), leaves(21300, p, "bus_F_0"), depart(21300, p, "walk", "pt"),
			depart(21400, p, "pt", "pt"), waits(21400, p, AC_A)};
	}

	private static Event[] cablecarTrip(String p, double t) {
		return new Event[] {end(t, p, "h"), depart(t, p, "walk", "pt"), depart(t + 100, p, "pt", "pt"),
			waits(t + 100, p, AC_A), arrives(t + 200, "cc_AC_0", AC_A), enters(t + 211, p, "cc_AC_0"),
			arrives(t + 468, "cc_AC_0", AC_B), leaves(t + 470, p, "cc_AC_0"), depart(t + 470, p, "walk", "pt"),
			start(t + 600, p, "w")};
	}

	/** A boarded passenger row of the person at cc_AC_A with that queue entry; the other fields do not matter here. */
	private static CablecarEventsAnalysis.PassengerRow row(String person, double queueEntry) {
		return new CablecarEventsAnalysis.PassengerRow(person, "A", "AC", "cc_AC_A", "cc_AC_0", queueEntry, Double.NaN,
			Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, null, CablecarEventsAnalysis.PassengerRow.State.BOARDED, Double.NaN);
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
		assertThat(r.ptTrips()).isZero();
		assertThat(r.lines()).singleElement().satisfies(l -> {
			assertThat(l.lineId()).isEqualTo("L1");
			assertThat(l.rides()).isZero();
			assertThat(l.passengerKm()).isZero();
			assertThat(l.ridesWithTransfer()).isZero();
			assertThat(l.cablecarTrips()).isZero();
			assertThat(l.tripsByModeBefore()).isEmpty();
		});
		assertThat(r.facilities()).hasSize(6).allSatisfy(f -> {
			assertThat(f.boardings()).isZero();
			assertThat(f.alightings()).isZero();
			assertThat(f.boardingsWithTransitAccess()).isZero();
			assertThat(f.alightingsWithTransitEgress()).isZero();
			assertThat(f.accessByCategory()).isEmpty();
			assertThat(f.egressByCategory()).isEmpty();
			assertThat(f.boardingsPerBin()).isEmpty();
			assertThat(f.alightingsPerBin()).isEmpty();
		});
		assertThat(r.od()).isEmpty();
	}

	private static FacilityRides facility(Result result, String facilityId) {
		return result.facilities().stream().filter(f -> f.facilityId().toString().equals(facilityId)).findFirst().orElseThrow();
	}

	private static Id<TransitStopFacility> facility(String id) {
		return Id.create(id, TransitStopFacility.class);
	}

	private static TransitDriverStartsEvent driver(String driver, String vehicle, String line) {
		return new TransitDriverStartsEvent(0, Id.createPersonId(driver), Id.createVehicleId(vehicle),
			Id.create(line, TransitLine.class), Id.create("r", TransitRoute.class), Id.create("0", Departure.class));
	}

	private static ActivityEndEvent end(double time, String person, String type) {
		return new ActivityEndEvent(time, Id.createPersonId(person), null, null, type);
	}

	private static ActivityStartEvent start(double time, String person, String type) {
		return new ActivityStartEvent(time, Id.createPersonId(person), null, null, type);
	}

	private static PersonDepartureEvent depart(double time, String person, String legMode, String routingMode) {
		return new PersonDepartureEvent(time, Id.createPersonId(person), null, legMode, routingMode);
	}

	private static PersonEntersVehicleEvent enters(double time, String person, String vehicle) {
		return new PersonEntersVehicleEvent(time, Id.createPersonId(person), Id.createVehicleId(vehicle));
	}

	private static PersonLeavesVehicleEvent leaves(double time, String person, String vehicle) {
		return new PersonLeavesVehicleEvent(time, Id.createPersonId(person), Id.createVehicleId(vehicle));
	}

	private static AgentWaitingForPtEvent waits(double time, String person, Id<TransitStopFacility> at) {
		return new AgentWaitingForPtEvent(time, Id.createPersonId(person), at, AC_C);
	}

	private static VehicleArrivesAtFacilityEvent arrives(double time, String vehicle, Id<TransitStopFacility> at) {
		return new VehicleArrivesAtFacilityEvent(time, Id.createVehicleId(vehicle), at, 0.0);
	}
}
