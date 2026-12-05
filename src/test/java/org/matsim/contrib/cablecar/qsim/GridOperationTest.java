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
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.PersonStuckEvent;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent;
import org.matsim.contrib.cablecar.events.CablecarPassengerServiceEvent.Kind;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.contrib.cablecar.testing.FixedDurationSource;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.api.experimental.events.AgentWaitingForPtEvent;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.listener.IterationEndsListener;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** Full runs with SBB and the cable car stop handler (T3 full run, T8, T9, T10, §5.7, §10). */
class GridOperationTest {

	private static final double T0 = Time.parseTime("07:00:00");

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	/** T3 (§5.4): sub-second boarding times on a 1 s clock; the head that does not fit keeps its draw. */
	@Test
	void t3SubSecondServiceInAFullRun() {
		Config config = config("fixture-s3.xml", "s3");
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		Scenario scenario = scenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 6, Time.parseTime("06:59:00"), 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule(), s3Durations());

		// the virtual clock adds durations, so the ends carry rounding errors of about 1e-12 s
		assertThat(boardingEnds(events, "cc_AB_0")).usingElementComparator(GridOperationTest::compareWithTolerance)
			.containsExactly(T0 + 1.0, T0 + 2.4, T0 + 4.1, T0 + 5.6, T0 + 7.2);
		assertThat(enterTimes(events, "cc_AB_0")).containsExactly(T0 + 1, T0 + 3, T0 + 5, T0 + 6, T0 + 8);
		assertThat(durationAssigned(events)).containsExactly("fixed_5@cc_AB_0=1.8");
		assertThat(serviceStarted(events, "fixed_5"))
			.extracting(e -> e.getVehicleId().toString(), e -> e.getVirtualStart(), e -> e.getDuration())
			.containsExactly(tuple("cc_AB_1", T0 + 12, 1.8));
		assertThat(visitsClosed(events, "cc_AB_0", "cc_AB_A")).singleElement().satisfies(e -> {
			assertThat(e.getBoarded()).isEqualTo(5);
			assertThat(e.getStillWaiting()).isEqualTo(1);
			assertThat(e.getReason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT);
		});
	}

	/** T8: the custom events exist only with the module. */
	@Test
	void t8NoCablecarEventsWithoutTheModule() {
		Scenario plain = scenario(config("grid-cablecar.xml", "without"));
		CreateCablecarGridExample.addFixedTravelers(plain, "AC", "A", "C", 15, T0, 4.0, "fixed_");
		RecordedEvents without = SimulationRun.run(plain);

		Scenario withModule = scenario(config("grid-cablecar.xml", "with"));
		CreateCablecarGridExample.addFixedTravelers(withModule, "AC", "A", "C", 15, T0, 4.0, "fixed_");
		RecordedEvents with = SimulationRun.run(withModule, new CablecarModule());

		assertThat(without.ofType(CablecarPassengerServiceEvent.class)).isEmpty();
		assertThat(without.ofType(CablecarStopVisitClosedEvent.class)).isEmpty();
		assertThat(with.ofType(CablecarPassengerServiceEvent.class)).isNotEmpty();
		assertThat(with.ofType(CablecarStopVisitClosedEvent.class)).isNotEmpty();
	}

	/**
	 * Counterpart of {@code GridBaselineTest.defaultStopHandlerDelaysCabinsThatMeetWaitingPassengers}: with the cable
	 * car stop handler every cabin departs exactly on schedule at every stop, for the same population that delays
	 * cabins under the default handler.
	 */
	@Test
	void everyCablecarDepartureIsOnScheduleWithTheModule() {
		Scenario scenario = scenario(config("grid-cablecar.xml", "ontime"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 15, T0, 4.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		List<VehicleDepartsAtFacilityEvent> departures = events.ofType(VehicleDepartsAtFacilityEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_")).toList();
		assertThat(departures).isNotEmpty().allSatisfy(e ->
			assertThat(e.getTime()).isEqualTo(scheduledDeparture(scenario, e.getVehicleId(), e.getFacilityId())));
		assertThat(serviceStartedOfProcess(events, ServiceProcess.BOARDING)).hasSize(15);
		assertThat(activityStarts(events, "w")).hasSize(15);
	}

	/** T9: boarding at the first station, alighting at the last. */
	@Test
	void t9FirstAndLastStation() {
		Scenario scenario = scenario(config("grid-cablecar.xml", "t9"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 10, T0, 0.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		List<PersonEntersVehicleEvent> enters = passengerEnters(events);
		assertThat(enters).hasSize(10);
		Id<Vehicle> first = enters.getFirst().getVehicleId();
		double arrivalAtA = facilityEvents(events, VehicleArrivesAtFacilityEvent.class, first, "cc_AC_A").getFirst().getTime();
		double departureFromA = facilityEvents(events, VehicleDepartsAtFacilityEvent.class, first, "cc_AC_A").getFirst().getTime();
		// the first cabin to board them is already open when they appear: its boarding window is 24 s, so its visit at A
		// began less than 24 s before T0
		assertThat(arrivalAtA).isGreaterThan(T0 - 24).isLessThanOrEqualTo(T0);
		assertThat(enters).filteredOn(e -> e.getVehicleId().equals(first)).isNotEmpty()
			.allSatisfy(e -> assertThat(e.getTime()).isBetween(arrivalAtA, departureFromA));

		assertThat(passengerLeaves(events)).hasSize(10);
		assertThat(activityStarts(events, "w")).hasSize(10);
		List<Id<Vehicle>> carriers = enters.stream().map(PersonEntersVehicleEvent::getVehicleId).distinct().toList();
		List<CablecarStopVisitClosedEvent> atC = events.ofType(CablecarStopVisitClosedEvent.class).stream()
			.filter(e -> carriers.contains(e.getVehicleId()) && e.getStopId().toString().equals("cc_AC_C")).toList();
		assertThat(atC).hasSize(carriers.size()).allSatisfy(e -> {
			assertThat(e.getReason()).isEqualTo(CloseReason.TERMINUS);
			assertThat(e.getOccupancy()).isZero();
		});
		assertThat(atC.stream().mapToInt(CablecarStopVisitClosedEvent::getAlighted).sum()).isEqualTo(10);
		// The pt-tutorial trains are still running when the QSim ends at 12:00; nobody else may be stuck.
		assertThat(events.ofType(PersonStuckEvent.class))
			.filteredOn(e -> !e.getPersonId().toString().startsWith("pt_Blue Line")).isEmpty();
	}

	/** T10: no boarding starts before the person waits at the stop, and event times never decrease. */
	@Test
	void t10CausalityInAFullRun() {
		Scenario scenario = scenario(config("grid-cablecar.xml", "t10"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AC", "A", "C", 30, T0, 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule());

		Map<String, Double> waitingSince = new HashMap<>();
		for (AgentWaitingForPtEvent e : events.ofType(AgentWaitingForPtEvent.class)) {
			waitingSince.putIfAbsent(e.getPersonId().toString(), e.getTime());
		}
		assertThat(serviceStartedOfProcess(events, ServiceProcess.BOARDING)).hasSize(30).allSatisfy(e ->
			assertThat(e.getVirtualStart()).isGreaterThanOrEqualTo(waitingSince.get(e.getPersonId().toString())));
		List<Event> all = events.all();
		assertThat(IntStream.range(1, all.size()).filter(i -> all.get(i).getTime() < all.get(i - 1).getTime()).boxed().toList())
			.as("indices of events earlier than their predecessor").isEmpty();
	}

	/**
	 * §10: station states and draws are new in every iteration, so iteration 1 repeats iteration 0. A station state
	 * kept from iteration 0 would hold its last boarding start (07:00:12), so no boarding of iteration 1 could start
	 * at 07:00:00.
	 */
	@Test
	void secondIterationRepeatsTheFirst() {
		Config config = config("fixture-s3.xml", "iterations");
		config.controller().setLastIteration(1);
		Scenario scenario = scenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 6, Time.parseTime("06:59:00"), 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule(), s3Durations());

		List<Map<String, String>> first = serviceStartedAttributes(events.iteration(0));
		List<Map<String, String>> second = serviceStartedAttributes(events.iteration(1));
		assertThat(first).hasSize(12); // 6 boardings, 6 alightings
		assertThat(second).isEqualTo(first);
	}

	/**
	 * §10: a draw left open at the end of iteration 0 (the head that fit no cabin) does not reach iteration 1, so
	 * iteration 1 draws exactly as often as iteration 0. A registry kept across iterations would hand the open draw
	 * on and draw once less.
	 */
	@Test
	void openDrawsDoNotReachTheNextIteration() {
		Config config = config("fixture-s3.xml", "opendraws");
		config.controller().setLastIteration(1);
		Scenario scenario = scenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 12, Time.parseTime("06:59:00"), 1.0, "fixed_");
		AtomicInteger draws = new AtomicInteger();
		List<Integer> drawsPerIteration = new ArrayList<>();
		ServiceDurationSource counting = (key, model) -> {
			draws.incrementAndGet();
			return key.process() == ServiceProcess.BOARDING ? 1.8 : 1.0;
		};
		SimulationRun.run(scenario, new CablecarModule(), durations(counting), new AbstractModule() {
			@Override
			public void install() {
				addControllerListenerBinding().toInstance((IterationEndsListener) event -> drawsPerIteration.add(draws.getAndSet(0)));
			}
		});

		// 4 boardings per cabin in an 8 s window, 2 cabins: 8 boardings, 8 alightings and the open draw of fixed_8
		assertThat(drawsPerIteration).containsExactly(17, 17);
	}

	/**
	 * §5.7: with three waiting, a cabin under the rule "pairs" takes two and leaves the third for the next cabin. The
	 * travelers leave home one second apart, so the queue order is fixed_0, fixed_1, fixed_2; with equal end times the
	 * QSim may put them into the queue in any order.
	 */
	@Test
	void sharingRuleInAFullRun() {
		Scenario scenario = scenario(config("fixture-sharing.xml", "sharing"));
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 3, 0.0, 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule(),
			durations(FixedDurationSource.of(Map.of("fixed_0", 1.0, "fixed_1", 1.0, "fixed_2", 1.0), 0.5)));

		assertThat(passengerEnters(events)).filteredOn(e -> e.getVehicleId().toString().equals("cc_AB_0"))
			.extracting(e -> e.getPersonId().toString()).containsExactly("fixed_0", "fixed_1");
		assertThat(visitsClosed(events, "cc_AB_0", "cc_AB_A")).singleElement()
			.satisfies(e -> assertThat(e.getReason()).isEqualTo(CloseReason.SHARING_LIMIT));
		assertThat(passengerEnters(events)).filteredOn(e -> e.getPersonId().toString().equals("fixed_2"))
			.extracting(e -> e.getVehicleId().toString()).containsExactly("cc_AB_1");
	}

	/** Without the SBB engine in the QSim components the core engine would drive the cabins; the module refuses. */
	@Test
	void failsWithoutTheSbbEngineInTheQSim() {
		Scenario scenario = scenario(config("fixture-s3.xml", "nosbb"));
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.addOverridingModule(new CablecarModule());
		assertThatThrownBy(controler::run).hasMessageContaining("cable cars need the SBB transit engine in the QSim");
	}

	// --- setup -------------------------------------------------------------------------------------------------

	private Config config(String cablecarResource, String run) {
		return CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + run, cablecarResource);
	}

	private static Scenario scenario(Config config) {
		return CreateCablecarGridExample.createScenario(config);
	}

	private static AbstractModule s3Durations() {
		return durations(FixedDurationSource.of(Map.of("fixed_0", 1.0, "fixed_1", 1.4, "fixed_2", 1.7, "fixed_3", 1.5,
			"fixed_4", 1.6, "fixed_5", 1.8), 1.0));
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

	private static int compareWithTolerance(Double a, Double b) {
		return Math.abs(a - b) < 1e-9 ? 0 : Double.compare(a, b);
	}

	// --- event extraction --------------------------------------------------------------------------------------

	private static List<CablecarPassengerServiceEvent> serviceStartedOfProcess(RecordedEvents events, ServiceProcess process) {
		return events.ofType(CablecarPassengerServiceEvent.class).stream()
			.filter(e -> e.getKind() == Kind.SERVICE_STARTED && e.getProcess() == process).toList();
	}

	private static List<Double> boardingEnds(RecordedEvents events, String vehicle) {
		return serviceStartedOfProcess(events, ServiceProcess.BOARDING).stream()
			.filter(e -> e.getVehicleId().toString().equals(vehicle)).map(CablecarPassengerServiceEvent::getVirtualEnd).toList();
	}

	private static List<Double> enterTimes(RecordedEvents events, String vehicle) {
		return passengerEnters(events).stream().filter(e -> e.getVehicleId().toString().equals(vehicle))
			.map(PersonEntersVehicleEvent::getTime).toList();
	}

	private static List<String> durationAssigned(RecordedEvents events) {
		return events.ofType(CablecarPassengerServiceEvent.class).stream().filter(e -> e.getKind() == Kind.DURATION_ASSIGNED)
			.map(e -> e.getPersonId() + "@" + e.getVehicleId() + "=" + e.getDuration()).toList();
	}

	/** The boardings started for the person. */
	private static List<CablecarPassengerServiceEvent> serviceStarted(RecordedEvents events, String person) {
		return serviceStartedOfProcess(events, ServiceProcess.BOARDING).stream()
			.filter(e -> e.getPersonId().toString().equals(person)).toList();
	}

	private static List<CablecarStopVisitClosedEvent> visitsClosed(RecordedEvents events, String vehicle, String stop) {
		return events.ofType(CablecarStopVisitClosedEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().equals(vehicle) && e.getStopId().toString().equals(stop)).toList();
	}

	private static List<Map<String, String>> serviceStartedAttributes(List<Event> iteration) {
		return iteration.stream().filter(CablecarPassengerServiceEvent.class::isInstance)
			.map(CablecarPassengerServiceEvent.class::cast).filter(e -> e.getKind() == Kind.SERVICE_STARTED)
			.map(Event::getAttributes).toList();
	}

	/** Enter events of travelers into cabins; transit drivers are named {@code pt_...}. */
	private static List<PersonEntersVehicleEvent> passengerEnters(RecordedEvents events) {
		return events.ofType(PersonEntersVehicleEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_") && !e.getPersonId().toString().startsWith("pt_")).toList();
	}

	private static List<PersonLeavesVehicleEvent> passengerLeaves(RecordedEvents events) {
		return events.ofType(PersonLeavesVehicleEvent.class).stream()
			.filter(e -> e.getVehicleId().toString().startsWith("cc_") && !e.getPersonId().toString().startsWith("pt_")).toList();
	}

	private static List<ActivityStartEvent> activityStarts(RecordedEvents events, String type) {
		return events.ofType(ActivityStartEvent.class).stream().filter(e -> e.getActType().equals(type)).toList();
	}

	private static <T extends Event> List<T> facilityEvents(RecordedEvents events, Class<T> type, Id<Vehicle> vehicle,
			String facility) {
		return events.ofType(type).stream().filter(e -> switch (e) {
			case VehicleArrivesAtFacilityEvent a -> a.getVehicleId().equals(vehicle) && a.getFacilityId().toString().equals(facility);
			case VehicleDepartsAtFacilityEvent d -> d.getVehicleId().equals(vehicle) && d.getFacilityId().toString().equals(facility);
			default -> false;
		}).toList();
	}

	/** Scheduled departure of a vehicle at a facility: the departure time of its run plus the stop's departure offset. */
	private static double scheduledDeparture(Scenario s, Id<Vehicle> vehicleId, Id<TransitStopFacility> facilityId) {
		for (TransitLine line : s.getTransitSchedule().getTransitLines().values()) {
			for (TransitRoute route : line.getRoutes().values()) {
				for (Departure d : route.getDepartures().values()) {
					if (!d.getVehicleId().equals(vehicleId)) {
						continue;
					}
					for (TransitRouteStop stop : route.getStops()) {
						if (stop.getStopFacility().getId().equals(facilityId)) {
							return d.getDepartureTime() + stop.getDepartureOffset().seconds();
						}
					}
				}
			}
		}
		throw new IllegalStateException("No schedule entry for " + vehicleId + " at " + facilityId);
	}
}
