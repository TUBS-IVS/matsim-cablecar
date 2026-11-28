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
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.BOARDED;
import static org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State.WAITING_AT_END;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.LineRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.OdRides;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.qsim.Companions;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.events.handler.EventHandler;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** A2 (§11.2): the analysis counts the companions of a sample below 100 % as persons, on synthetic events. */
class CompanionAnalysisTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	/**
	 * fixture-6seat: p1 waits at A from 10 and its two companions join at 100, when the first cabin calls; c1 stands
	 * before p1, c2 behind it. p2 waits from 50 without companions and is still waiting at the end, 500. The companions'
	 * queue entry is p1's, so the queue curve changes at 10, long before the event that reports them.
	 */
	@Test
	void companionsAppearInQueuesWaitsAndLosAsPersons() {
		Id<TransitStopFacility> a = facility("cc_AB_A");
		Id<TransitStopFacility> b = facility("cc_AB_B");
		String cabin = "cc_AB_0";
		Id<Person> p1 = person("p1");
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index(scenario("fixture-6seat-long.xml")), AnalysisSettings.DEFAULTS);
		List<PassengerRow> rows = new ArrayList<>();
		analysis.startIteration(0, rows::add);
		process(analysis,
			new ActivityEndEvent(0, p1, null, null, "h"),
			new AgentWaitingForPtEvent(10, p1, a, b),
			new AgentWaitingForPtEvent(50, person("p2"), a, b),
			new ActivityEndEvent(90, person("other"), null, null, "h"),
			CablecarPassengerServiceEvent.companionsJoined(100, p1, vehicle(cabin), a, 2, 1),
			service(100, companion("p1", 1), cabin, a, ServiceProcess.BOARDING, 100, 101).withCompanionOf(p1),
			service(101, p1, cabin, a, ServiceProcess.BOARDING, 101, 102),
			new PersonEntersVehicleEvent(102, p1, vehicle(cabin)),
			service(102, companion("p1", 2), cabin, a, ServiceProcess.BOARDING, 102, 103).withCompanionOf(p1),
			new CablecarStopVisitClosedEvent(103, vehicle(cabin), a, 3, 0, 3, 1, CloseReason.QUEUE_EMPTY, 2),
			new VehicleDepartsAtFacilityEvent(103, vehicle(cabin), a, 0.0),
			service(300, p1, cabin, b, ServiceProcess.ALIGHTING, 300, 301),
			service(301, companion("p1", 1), cabin, b, ServiceProcess.ALIGHTING, 301, 302).withCompanionOf(p1),
			service(302, companion("p1", 2), cabin, b, ServiceProcess.ALIGHTING, 302, 303).withCompanionOf(p1),
			new ActivityStartEvent(400, p1, null, null, "w"));
		List<StationMeasures> measures = analysis.finish(500).measures();

		assertThat(analysis.unmatchedEvents()).isZero();
		StationMeasures atA = measures.get(0);
		assertThat(atA.boardings()).isEqualTo(3);
		assertThat(atA.waits()).containsExactlyInAnyOrder(90.0, 91.0, 92.0);
		assertThat(atA.waitsUntilBoarded()).containsExactlyInAnyOrder(91.0, 92.0, 93.0);
		assertThat(atA.waitsUntilDeparture()).containsExactly(93.0, 93.0, 93.0);
		assertThat(atA.censoredMinimumWaits()).containsExactly(450.0);
		// p1 and its companions from 10, p2 from 50
		assertThat(atA.maxWaiting()).isEqualTo(4);
		assertThat(atA.minutes().stream().mapToDouble(m -> m.meanWaiting() * 60).sum())
			.isCloseTo(90 + 91 + 92 + 450.0, within(1e-9));
		MinuteStats first = atA.minutes().getFirst();
		assertThat(first.queueEntries()).isEqualTo(4);
		assertThat(first.maxWaiting()).isEqualTo(4);
		assertThat(Arrays.stream(first.entriesByGrade()).sum()).isEqualTo(4); // three boarded, one censored
		assertThat(atA.minutes().get(1).servicesStarted()).isEqualTo(3);
		assertThat(measures.get(1).alightings()).isEqualTo(3);
		assertThat(rows).extracting(PassengerRow::person, PassengerRow::state, PassengerRow::tripDuration, PassengerRow::los)
			.containsExactlyInAnyOrder(tuple("p1", BOARDED, 400.0, Grade.A.name()),
				tuple("p1#c1", BOARDED, 400.0, Grade.A.name()), tuple("p1#c2", BOARDED, 400.0, Grade.A.name()),
				tuple("p2", WAITING_AT_END, Double.NaN, Grade.B.name()));
		// a companion is in the cabin when its boarding ends
		assertThat(rows).filteredOn(r -> r.person().equals("p1#c2")).singleElement()
			.satisfies(r -> assertThat(r.boarded()).isEqualTo(103.0));
	}

	/**
	 * fixture-6seat: an agent comes back to a station while a companion of its earlier leg still waits there (PR #9
	 * review). p1 boards with p1#c1 at 100, p1#c2 stays; p1's trip ends at 400, and p1 waits at A again from 500 with
	 * two new companions. The ids p1#c1 and p1#c2 then wait twice; the events tell them apart by the agent's leg.
	 */
	@Test
	void companionsOfTwoLegsWithTheSameIdsAreMatchedByLeg() {
		Id<TransitStopFacility> a = facility("cc_AB_A");
		Id<TransitStopFacility> b = facility("cc_AB_B");
		Id<Person> p1 = person("p1");
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index(scenario("fixture-6seat-long.xml")), AnalysisSettings.DEFAULTS);
		List<PassengerRow> rows = new ArrayList<>();
		analysis.startIteration(0, rows::add);
		process(analysis,
			new ActivityEndEvent(0, p1, null, null, "h"),
			new AgentWaitingForPtEvent(10, p1, a, b),
			CablecarPassengerServiceEvent.companionsJoined(100, p1, vehicle("cc_AB_0"), a, 2, 0, 1),
			service(100, p1, "cc_AB_0", a, ServiceProcess.BOARDING, 100, 101),
			new PersonEntersVehicleEvent(101, p1, vehicle("cc_AB_0")),
			service(101, companion("p1", 1), "cc_AB_0", a, ServiceProcess.BOARDING, 101, 102).withCompanionOf(p1, 1),
			new CablecarStopVisitClosedEvent(102, vehicle("cc_AB_0"), a, 2, 0, 2, 1, CloseReason.SHARING_LIMIT, 1),
			new VehicleDepartsAtFacilityEvent(102, vehicle("cc_AB_0"), a, 0.0),
			new ActivityStartEvent(400, p1, null, null, "w"),
			new ActivityEndEvent(410, p1, null, null, "w"),
			new AgentWaitingForPtEvent(500, p1, a, b),
			CablecarPassengerServiceEvent.companionsJoined(600, p1, vehicle("cc_AB_1"), a, 2, 1, 5),
			service(600, companion("p1", 2), "cc_AB_1", a, ServiceProcess.BOARDING, 600, 601).withCompanionOf(p1, 1),
			service(601, companion("p1", 1), "cc_AB_1", a, ServiceProcess.BOARDING, 601, 602).withCompanionOf(p1, 5),
			service(602, p1, "cc_AB_1", a, ServiceProcess.BOARDING, 602, 603),
			new PersonEntersVehicleEvent(603, p1, vehicle("cc_AB_1")),
			service(603, companion("p1", 2), "cc_AB_1", a, ServiceProcess.BOARDING, 603, 604).withCompanionOf(p1, 5),
			new CablecarStopVisitClosedEvent(604, vehicle("cc_AB_1"), a, 4, 0, 4, 0, CloseReason.QUEUE_EMPTY, 3),
			new VehicleDepartsAtFacilityEvent(604, vehicle("cc_AB_1"), a, 0.0));
		List<StationMeasures> measures = analysis.finish(1000).measures();

		assertThat(analysis.unmatchedEvents()).isZero();
		assertThat(measures.get(0).boardings()).isEqualTo(6);
		assertThat(measures.get(0).waits()).containsExactlyInAnyOrder(90.0, 91.0, 590.0, 101.0, 102.0, 103.0);
		// the companion of the first leg ends its trip with its agent's at 400
		assertThat(rows).extracting(PassengerRow::person, PassengerRow::waitTime, PassengerRow::tripDuration)
			.containsExactlyInAnyOrder(tuple("p1", 90.0, 400.0), tuple("p1#c1", 91.0, 400.0),
				tuple("p1#c2", 590.0, 400.0), tuple("p1#c1", 101.0, Double.NaN), tuple("p1", 102.0, Double.NaN),
				tuple("p1#c2", 103.0, Double.NaN));
	}

	/**
	 * grid-cablecar: x1 rides A to C on its leg 3 while its companion x1#c1 stays at A, walks back to A and rides A to B
	 * on its leg 9, still open at the end, with a new x1#c1. Both companions ride one cabin; the later leg's exit B comes
	 * first. The leg in the events gives each its own alighting: the companion of leg 3 gets off at C with the walk
	 * egress of its agent's closed first trip, the one of leg 9 at B with the unknown egress of the open trip.
	 */
	@Test
	void twoCompanionsWithOneIdInOneCabinGetTheirOwnAlightings() {
		Id<TransitStopFacility> a = facility("cc_AC_A");
		Id<TransitStopFacility> b = facility("cc_AC_B");
		Id<TransitStopFacility> c = facility("cc_AC_C");
		Scenario scenario = scenario("grid-cablecar.xml");
		CablecarRideAnalysis analysis = new CablecarRideAnalysis(index(scenario), scenario, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0);
		Id<Person> x1 = person("x1");
		Id<Person> mate = companion("x1", 1);
		process(analysis,
			driver("pt_cc_AC_0", "cc_AC_0", "cc_L1"),
			driver("pt_cc_AC_1", "cc_AC_1", "cc_L1"),
			new ActivityEndEvent(21000, x1, null, null, "h"),
			new PersonDepartureEvent(21000, x1, null, "walk", "pt"),
			new PersonDepartureEvent(21100, x1, null, "pt", "pt"),
			new AgentWaitingForPtEvent(21100, x1, a, c),
			new VehicleArrivesAtFacilityEvent(21200, vehicle("cc_AC_0"), a, 0.0),
			CablecarPassengerServiceEvent.companionsJoined(21200, x1, vehicle("cc_AC_0"), a, 1, 0, 3),
			service(21200, x1, "cc_AC_0", a, ServiceProcess.BOARDING, 21200, 21201),
			new PersonEntersVehicleEvent(21201, x1, vehicle("cc_AC_0")),
			new CablecarStopVisitClosedEvent(21202, vehicle("cc_AC_0"), a, 1, 0, 1, 1, CloseReason.SHARING_LIMIT, 0),
			new VehicleDepartsAtFacilityEvent(21202, vehicle("cc_AC_0"), a, 0.0),
			new VehicleArrivesAtFacilityEvent(21700, vehicle("cc_AC_0"), c, 0.0),
			service(21700, x1, "cc_AC_0", c, ServiceProcess.ALIGHTING, 21700, 21701),
			new PersonLeavesVehicleEvent(21701, x1, vehicle("cc_AC_0")),
			new PersonDepartureEvent(21702, x1, null, "walk", "pt"),
			new ActivityStartEvent(21800, x1, null, null, "w"),
			new ActivityEndEvent(21900, x1, null, null, "w"),
			new PersonDepartureEvent(21900, x1, null, "walk", "pt"),
			new PersonDepartureEvent(22000, x1, null, "pt", "pt"),
			new AgentWaitingForPtEvent(22000, x1, a, b),
			new VehicleArrivesAtFacilityEvent(22100, vehicle("cc_AC_1"), a, 0.0),
			CablecarPassengerServiceEvent.companionsJoined(22100, x1, vehicle("cc_AC_1"), a, 1, 1, 9),
			service(22100, mate, "cc_AC_1", a, ServiceProcess.BOARDING, 22100, 22101).withCompanionOf(x1, 3),
			service(22101, mate, "cc_AC_1", a, ServiceProcess.BOARDING, 22101, 22102).withCompanionOf(x1, 9),
			service(22102, x1, "cc_AC_1", a, ServiceProcess.BOARDING, 22102, 22103),
			new PersonEntersVehicleEvent(22103, x1, vehicle("cc_AC_1")),
			new CablecarStopVisitClosedEvent(22104, vehicle("cc_AC_1"), a, 3, 0, 3, 0, CloseReason.QUEUE_EMPTY, 2),
			new VehicleDepartsAtFacilityEvent(22104, vehicle("cc_AC_1"), a, 0.0),
			new VehicleArrivesAtFacilityEvent(22400, vehicle("cc_AC_1"), b, 0.0),
			service(22400, x1, "cc_AC_1", b, ServiceProcess.ALIGHTING, 22400, 22401),
			service(22401, mate, "cc_AC_1", b, ServiceProcess.ALIGHTING, 22401, 22402).withCompanionOf(x1, 9),
			new PersonLeavesVehicleEvent(22402, x1, vehicle("cc_AC_1")),
			new VehicleDepartsAtFacilityEvent(22403, vehicle("cc_AC_1"), b, 0.0),
			new VehicleArrivesAtFacilityEvent(22650, vehicle("cc_AC_1"), c, 0.0),
			service(22650, mate, "cc_AC_1", c, ServiceProcess.ALIGHTING, 22650, 22651).withCompanionOf(x1, 3));
		CablecarRideAnalysis.Result r = analysis.finish();

		assertThat(analysis.unmatchedCompanionEvents()).isZero();
		assertThat(r.od()).extracting(OdRides::fromStation, OdRides::toStation, OdRides::rides)
			.containsExactlyInAnyOrder(tuple("A", "B", 2), tuple("A", "C", 2));
		assertThat(facility(r, "cc_AC_C").egressByCategory()).containsExactly(entry("walk", 2));
		assertThat(facility(r, "cc_AC_B").egressByCategory()).hasSize(1).doesNotContainKey("walk").containsValue(2);
	}

	/**
	 * grid-cablecar: x1 comes by the feeder bus to A and rides to B with one companion, then walks. The companion's ride
	 * is a ride with x1's access (feeder), egress (walk) and mode before. x1's trip counts as 1 + 1 cable car trips;
	 * the pt trips stay x1's alone.
	 */
	@Test
	void ridesIncludeCompanionsWithTheirAgentsCategories() {
		Id<TransitStopFacility> a = facility("cc_AC_A");
		Id<TransitStopFacility> b = facility("cc_AC_B");
		String cabin = "cc_AC_0";
		Scenario scenario = scenario("grid-cablecar.xml");
		CablecarRideAnalysis analysis = new CablecarRideAnalysis(index(scenario), scenario, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0);
		Id<Person> x1 = person("x1");
		process(analysis,
			driver("pt_bus_F_0", "bus_F_0", "feeder"),
			driver("pt_" + cabin, cabin, "cc_L1"),
			new ActivityEndEvent(21000, x1, null, null, "h"),
			new PersonDepartureEvent(21000, x1, null, "walk", "pt"),
			new PersonDepartureEvent(21100, x1, null, "pt", "pt"),
			new PersonEntersVehicleEvent(21100, x1, vehicle("bus_F_0")),
			new PersonLeavesVehicleEvent(21300, x1, vehicle("bus_F_0")),
			new PersonDepartureEvent(21300, x1, null, "walk", "pt"),
			new PersonDepartureEvent(21400, x1, null, "pt", "pt"),
			new AgentWaitingForPtEvent(21400, x1, a, facility("cc_AC_C")),
			new VehicleArrivesAtFacilityEvent(21600, vehicle(cabin), a, 0.0),
			CablecarPassengerServiceEvent.companionsJoined(21600, x1, vehicle(cabin), a, 1, 0),
			service(21600, x1, cabin, a, ServiceProcess.BOARDING, 21600, 21610),
			new PersonEntersVehicleEvent(21610, person("pt_" + cabin), vehicle(cabin)),
			new PersonEntersVehicleEvent(21611, x1, vehicle(cabin)),
			service(21611, companion("x1", 1), cabin, a, ServiceProcess.BOARDING, 21611, 21612).withCompanionOf(x1),
			new CablecarStopVisitClosedEvent(21613, vehicle(cabin), a, 2, 0, 2, 0, CloseReason.QUEUE_EMPTY, 1),
			new VehicleDepartsAtFacilityEvent(21613, vehicle(cabin), a, 0.0),
			new VehicleArrivesAtFacilityEvent(21868, vehicle(cabin), b, 0.0),
			service(21868, x1, cabin, b, ServiceProcess.ALIGHTING, 21868, 21869),
			service(21869, companion("x1", 1), cabin, b, ServiceProcess.ALIGHTING, 21869, 21870).withCompanionOf(x1),
			new PersonLeavesVehicleEvent(21870, x1, vehicle(cabin)),
			new PersonDepartureEvent(21871, x1, null, "walk", "pt"),
			new ActivityStartEvent(21990, x1, null, null, "w"));
		CablecarRideAnalysis.Result r = analysis.finish();

		assertThat(r.ptTrips()).isEqualTo(1);
		LineRides l1 = r.lines().getFirst();
		assertThat(l1.rides()).isEqualTo(2);
		assertThat(l1.ridesWithTransfer()).isEqualTo(2);
		assertThat(l1.passengerKm()).isCloseTo(2 * 1.540, within(1e-9));
		// x1's trip weighs 1 + the companions of its first cable car leg; the pt trip share stays per agent
		assertThat(l1.cablecarTrips()).isEqualTo(2);
		assertThat(l1.agentCablecarTrips()).isEqualTo(1);
		assertThat(l1.tripsByModeBefore()).containsExactly(entry("cablecar", 2)); // the companion takes x1's mode before
		assertThat(l1.tripsByModeBefore().values().stream().mapToInt(Integer::intValue).sum())
			.isEqualTo(l1.cablecarTrips());
		FacilityRides atA = facility(r, "cc_AC_A");
		assertThat(atA.boardings()).isEqualTo(2);
		assertThat(atA.boardingsWithTransitAccess()).isEqualTo(2);
		assertThat(atA.accessByCategory()).containsExactly(entry("feeder", 2));
		FacilityRides atB = facility(r, "cc_AC_B");
		assertThat(atB.alightings()).isEqualTo(2);
		assertThat(atB.egressByCategory()).containsExactly(entry("walk", 2));
		assertThat(r.od()).extracting(OdRides::fromStation, OdRides::toStation, OdRides::rides)
			.containsExactly(tuple("A", "B", 2));
	}

	/**
	 * fixture-6seat with a waiting area for one person at A and a 2 s walk-in (§10.3). p1 waits from 0 with one
	 * companion behind it, so the companion stands outside from 0. p1's service starts at 100; the companion takes the
	 * free place then and walks in until 102, when its own service starts. As a person, the companion makes
	 * {@code outside(t) = max(waiting(t) − 1, 0) + walkingIn(t)} 1 on [0, 102).
	 */
	@Test
	void aCompanionWaitsOutsideAndWalksInAsAPerson() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "limited", "fixture-6seat.xml");
		Path file = Path.of(ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile());
		String text = Files.readString(file, StandardCharsets.UTF_8);
		String stop = "boardingProfile=\"one\"/>";
		assertThat(text).contains(stop);
		Files.writeString(file, text.replace(stop,
			"boardingProfile=\"one\" waitingAreaSquareMeters=\"60\" waitingAreaCapacity=\"1\" walkInSeconds=\"2\"/>"),
			StandardCharsets.UTF_8);
		Id<TransitStopFacility> a = facility("cc_AB_A");
		Id<TransitStopFacility> b = facility("cc_AB_B");
		String cabin = "cc_AB_0";
		Id<Person> p1 = person("p1");
		CablecarEventsAnalysis analysis = new CablecarEventsAnalysis(index(CreateCablecarGridExample.createScenario(config)), AnalysisSettings.DEFAULTS);
		analysis.startIteration(0, row -> {
		});
		process(analysis,
			new ActivityEndEvent(0, p1, null, null, "h"),
			new AgentWaitingForPtEvent(0, p1, a, b),
			CablecarPassengerServiceEvent.companionsJoined(100, p1, vehicle(cabin), a, 1, 0),
			service(100, p1, cabin, a, ServiceProcess.BOARDING, 100, 101),
			new PersonEntersVehicleEvent(101, p1, vehicle(cabin)),
			CablecarPassengerServiceEvent.walkedIn(102, companion("p1", 1), vehicle(cabin), a, 0, 100)
				.withCompanionOf(p1),
			service(102, companion("p1", 1), cabin, a, ServiceProcess.BOARDING, 102, 103).withCompanionOf(p1),
			new CablecarStopVisitClosedEvent(103, vehicle(cabin), a, 2, 0, 2, 0, CloseReason.QUEUE_EMPTY, 1),
			new VehicleDepartsAtFacilityEvent(103, vehicle(cabin), a, 0.0),
			new ActivityStartEvent(400, p1, null, null, "w"));
		StationMeasures atA = analysis.finish(500).measures().get(0);

		assertThat(analysis.unmatchedEvents()).isZero();
		assertThat(atA.boardings()).isEqualTo(2);
		assertThat(atA.maxWaiting()).isEqualTo(2);
		assertThat(atA.maxOutside()).isEqualTo(1);
		assertThat(atA.maxInside()).isEqualTo(1);
		assertThat(atA.outsideWaits()).containsExactly(100.0);
		// minute 0 wholly outside for one person; minute 1 from 60 to 102
		assertThat(atA.minutes()).extracting(MinuteStats::minute, m -> m.waitingOutside() * 60)
			.containsExactly(tuple(0, 60.0), tuple(1, 42.0));
		assertThat(atA.minutes()).allSatisfy(m -> assertThat(m.waitingInside() + m.waitingOutside())
			.isCloseTo(m.meanWaiting(), within(1e-9)));
	}

	/**
	 * grid-cablecar: x1 rides A to B with one companion, then B to C with two. The rides count every person, the trip
	 * weighs 1 + the companions of its first cable car leg (§11.2).
	 */
	@Test
	void aTripWeighsOnePlusTheCompanionsOfItsFirstCablecarLeg() {
		Id<TransitStopFacility> a = facility("cc_AC_A");
		Id<TransitStopFacility> b = facility("cc_AC_B");
		Id<TransitStopFacility> c = facility("cc_AC_C");
		Scenario scenario = scenario("grid-cablecar.xml");
		CablecarRideAnalysis analysis = new CablecarRideAnalysis(index(scenario), scenario, AnalysisSettings.DEFAULTS);
		analysis.startIteration(0);
		Id<Person> x1 = person("x1");
		process(analysis,
			driver("pt_cc_AC_0", "cc_AC_0", "cc_L1"),
			driver("pt_cc_AC_1", "cc_AC_1", "cc_L1"),
			new ActivityEndEvent(21000, x1, null, null, "h"),
			new PersonDepartureEvent(21000, x1, null, "walk", "pt"),
			new PersonDepartureEvent(21100, x1, null, "pt", "pt"),
			new AgentWaitingForPtEvent(21100, x1, a, c),
			new VehicleArrivesAtFacilityEvent(21600, vehicle("cc_AC_0"), a, 0.0),
			CablecarPassengerServiceEvent.companionsJoined(21600, x1, vehicle("cc_AC_0"), a, 1, 0),
			service(21600, x1, "cc_AC_0", a, ServiceProcess.BOARDING, 21600, 21610),
			new PersonEntersVehicleEvent(21610, x1, vehicle("cc_AC_0")),
			service(21610, companion("x1", 1), "cc_AC_0", a, ServiceProcess.BOARDING, 21610, 21611).withCompanionOf(x1),
			new CablecarStopVisitClosedEvent(21612, vehicle("cc_AC_0"), a, 2, 0, 2, 0, CloseReason.QUEUE_EMPTY, 1),
			new VehicleArrivesAtFacilityEvent(21868, vehicle("cc_AC_0"), b, 0.0),
			new PersonLeavesVehicleEvent(21869, x1, vehicle("cc_AC_0")),
			service(21869, companion("x1", 1), "cc_AC_0", b, ServiceProcess.ALIGHTING, 21869, 21870).withCompanionOf(x1),
			new PersonDepartureEvent(21870, x1, null, "walk", "pt"),
			new PersonDepartureEvent(21900, x1, null, "pt", "pt"),
			new AgentWaitingForPtEvent(21900, x1, b, c),
			new VehicleArrivesAtFacilityEvent(22000, vehicle("cc_AC_1"), b, 0.0),
			CablecarPassengerServiceEvent.companionsJoined(22000, x1, vehicle("cc_AC_1"), b, 2, 0),
			service(22000, x1, "cc_AC_1", b, ServiceProcess.BOARDING, 22000, 22010),
			new PersonEntersVehicleEvent(22010, x1, vehicle("cc_AC_1")),
			service(22010, companion("x1", 1), "cc_AC_1", b, ServiceProcess.BOARDING, 22010, 22011).withCompanionOf(x1),
			service(22011, companion("x1", 2), "cc_AC_1", b, ServiceProcess.BOARDING, 22011, 22012).withCompanionOf(x1),
			new CablecarStopVisitClosedEvent(22013, vehicle("cc_AC_1"), b, 3, 0, 3, 0, CloseReason.QUEUE_EMPTY, 2),
			new VehicleArrivesAtFacilityEvent(22300, vehicle("cc_AC_1"), c, 0.0),
			new PersonLeavesVehicleEvent(22301, x1, vehicle("cc_AC_1")),
			service(22301, companion("x1", 1), "cc_AC_1", c, ServiceProcess.ALIGHTING, 22301, 22302).withCompanionOf(x1),
			service(22302, companion("x1", 2), "cc_AC_1", c, ServiceProcess.ALIGHTING, 22302, 22303).withCompanionOf(x1),
			new PersonDepartureEvent(22303, x1, null, "walk", "pt"),
			new ActivityStartEvent(22400, x1, null, null, "w"));
		CablecarRideAnalysis.Result r = analysis.finish();

		assertThat(analysis.unmatchedCompanionEvents()).isZero();
		LineRides l1 = r.lines().getFirst();
		assertThat(l1.rides()).isEqualTo(5);
		assertThat(l1.cablecarTrips()).isEqualTo(2);
		assertThat(l1.agentCablecarTrips()).isEqualTo(1);
		assertThat(l1.tripsByModeBefore()).containsExactly(entry("cablecar", 2));
		assertThat(r.od()).extracting(OdRides::fromStation, OdRides::toStation, OdRides::rides)
			.containsExactly(tuple("A", "B", 2), tuple("B", "C", 3));
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	private Scenario scenario(String cablecarResource) {
		return CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), cablecarResource));
	}

	private static CablecarServiceIndex index(Scenario scenario) {
		return CablecarServiceIndex.build(
			(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME),
			scenario.getTransitSchedule());
	}

	private static void process(EventHandler handler, Event... events) {
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler(handler);
		manager.initProcessing();
		for (Event e : events) {
			manager.processEvent(e);
		}
		manager.finishProcessing();
	}

	private static CablecarPassengerServiceEvent service(double time, Id<Person> person, String cabin,
			Id<TransitStopFacility> stop, ServiceProcess process, double start, double end) {
		return new CablecarPassengerServiceEvent(time, Kind.SERVICE_STARTED, person, vehicle(cabin), stop, process, start,
			end, end - start);
	}

	private static TransitDriverStartsEvent driver(String driver, String vehicle, String line) {
		return new TransitDriverStartsEvent(0, person(driver), vehicle(vehicle), Id.create(line, TransitLine.class),
			Id.create("r", TransitRoute.class), Id.create("0", Departure.class));
	}

	private static FacilityRides facility(CablecarRideAnalysis.Result result, String facilityId) {
		return result.facilities().stream().filter(f -> f.facilityId().toString().equals(facilityId)).findFirst()
			.orElseThrow();
	}

	private static Id<Person> person(String id) {
		return Id.createPersonId(id);
	}

	private static Id<Person> companion(String agent, int k) {
		return Companions.companionId(person(agent), k);
	}

	private static Id<Vehicle> vehicle(String id) {
		return Id.createVehicleId(id);
	}

	private static Id<TransitStopFacility> facility(String id) {
		return Id.create(id, TransitStopFacility.class);
	}
}
