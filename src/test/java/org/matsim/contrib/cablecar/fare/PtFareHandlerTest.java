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

package org.matsim.contrib.cablecar.fare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.inject.Injector;
import com.google.inject.Key;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.ActivityStartEvent;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.events.PersonLeavesVehicleEvent;
import org.matsim.api.core.v01.events.PersonMoneyEvent;
import org.matsim.api.core.v01.events.TransitDriverStartsEvent;
import org.matsim.api.core.v01.events.handler.PersonMoneyEventHandler;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareClassParameterSet;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.scenario.ScenarioByInstanceModule;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/**
 * The fare handler on hand-made event streams over the grid scenario (the bus line {@code feeder} with the stops F0 and
 * FA, the cable car line {@code cc_L1} of fixture-s3.xml with the stops cc_AB_A and cc_AB_B), and in whole runs.
 */
class PtFareHandlerTest {

	private static final String BUS = "bus_F_0";
	private static final String CABIN = "cc_AB_0";

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario scenario;
	private PtFareHandler handler;
	private final List<PersonMoneyEvent> money = new ArrayList<>();

	private static FareParameterSet fareSet(double fare, double surcharge) {
		FareParameterSet set = new FareParameterSet();
		set.setFare(fare);
		set.setCablecarSurcharge(surcharge);
		return set;
	}

	private static void addClass(FareParameterSet set, int minAge, int maxAge, double fare) {
		FareClassParameterSet fareClass = new FareClassParameterSet();
		fareClass.setMinAge(minAge);
		fareClass.setMaxAge(maxAge);
		fareClass.setFare(fare);
		set.addParameterSet(fareClass);
	}

	private void init(FareParameterSet fare) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		scenario = CreateCablecarGridExample.createScenario(config);
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler((PersonMoneyEventHandler) money::add);
		handler = new PtFareHandler(scenario, manager);
		handler.reset(0);
		drivers();
	}

	private void init(double fare, double surcharge) {
		init(fareSet(fare, surcharge));
	}

	private void drivers() {
		handler.handleEvent(new TransitDriverStartsEvent(0, Id.createPersonId("drvBus"), Id.createVehicleId(BUS),
				Id.create("feeder", TransitLine.class), Id.create("F", TransitRoute.class), Id.create("0", Departure.class)));
		handler.handleEvent(new TransitDriverStartsEvent(0, Id.createPersonId("drvCabin"), Id.createVehicleId(CABIN),
				Id.create("cc_L1", TransitLine.class), Id.create("cc_AB", TransitRoute.class), Id.create("cc_AB_0", Departure.class)));
	}

	private static Id<Person> person(String id) {
		return Id.createPersonId(id);
	}

	private void arrive(double time, String vehicle, String facility) {
		handler.handleEvent(new VehicleArrivesAtFacilityEvent(time, Id.createVehicleId(vehicle),
				Id.create(facility, TransitStopFacility.class), 0));
	}

	private void ride(String person, String vehicle, String from, String to, double start) {
		arrive(start - 1, vehicle, from);
		handler.handleEvent(new PersonEntersVehicleEvent(start, person(person), Id.createVehicleId(vehicle)));
		arrive(start + 60, vehicle, to);
		handler.handleEvent(new PersonLeavesVehicleEvent(start + 61, person(person), Id.createVehicleId(vehicle)));
	}

	private void busRide(String person, double start) {
		ride(person, BUS, "F0", "FA", start);
	}

	private void cabinRide(String person, double start) {
		ride(person, CABIN, "cc_AB_A", "cc_AB_B", start);
	}

	private void activity(String person, double time, String type) {
		handler.handleEvent(new ActivityStartEvent(time, person(person), null, null, type));
	}

	/** The bus ride from F0 (link 2111) to FA (link 1112) is the length of link 1112. */
	private double busMeters() {
		return scenario.getNetwork().getLinks().get(Id.createLinkId("1112")).getLength();
	}

	/** The cabin ride from cc_AB_A to cc_AB_B is the length of the section link cc_AB_1. */
	private double cabinMeters() {
		return scenario.getNetwork().getLinks().get(Id.createLinkId("cc_AB_1")).getLength();
	}

	@Test
	void onePtTripPaysOneFareWhateverItsTransfers() {
		init(1.5, 0);
		busRide("p", 100);
		activity("p", 200, "pt interaction");
		busRide("p", 300);
		cabinRide("p", 400);
		activity("p", 500, "w");

		assertThat(money).hasSize(1);
		PersonMoneyEvent event = money.getFirst();
		assertThat(event.getAmount()).isEqualTo(-1.5);
		assertThat(event.getPersonId()).isEqualTo(person("p"));
		assertThat(event.getTime()).isEqualTo(100);
		assertThat(event.getPurpose()).isEqualTo("pt fare");
		assertThat(event.getTransactionPartner()).isEqualTo("pt operator");
		assertThat(event.getReference()).isEqualTo("trip 1");
	}

	@Test
	void aNewTripAfterARealActivityPaysAgain() {
		init(1.5, 0);
		busRide("p", 100);
		activity("p", 200, "w");
		busRide("p", 300);
		activity("p", 400, "h");

		assertThat(money).extracting(PersonMoneyEvent::getAmount).containsExactly(-1.5, -1.5);
		assertThat(money).extracting(PersonMoneyEvent::getReference).containsExactly("trip 1", "trip 2");
	}

	@Test
	void walkOnlyTripsRoutedAsPtPayNothing() {
		init(1.5, 0.5);
		activity("p", 100, "pt interaction");
		activity("p", 200, "w");

		assertThat(money).isEmpty();
		assertThat(handler.revenueByLine()).isEmpty();
	}

	@Test
	void theSurchargeIsChargedOncePerTripWithACablecarRide() {
		init(1.5, 0.5);
		cabinRide("p", 100);
		activity("p", 200, "pt interaction");
		cabinRide("p", 300);
		activity("p", 400, "w");

		assertThat(money).extracting(PersonMoneyEvent::getAmount, PersonMoneyEvent::getPurpose)
				.containsExactly(tuple(-1.5, "pt fare"), tuple(-0.5, "cablecar surcharge"));
	}

	@Test
	void aTripWithoutACablecarRideHasNoSurcharge() {
		init(1.5, 0.5);
		busRide("p", 100);
		activity("p", 200, "w");

		assertThat(money).extracting(PersonMoneyEvent::getAmount).containsExactly(-1.5);
	}

	@Test
	void fareClassesFollowTheAgeAttribute() {
		FareParameterSet fare = fareSet(1.5, 0);
		addClass(fare, 65, 200, 0.75);
		addClass(fare, 11, 18, 0);
		init(fare);
		addPerson("senior", 70);
		addPerson("teen", 15);
		addPerson("adult", 40);
		addPerson("anyone", null);
		for (String id : List.of("senior", "teen", "adult", "anyone")) {
			busRide(id, 100);
			activity(id, 200, "w");
		}

		assertThat(amounts("senior")).containsExactly(-0.75);
		assertThat(amounts("teen")).isEmpty();
		assertThat(amounts("adult")).containsExactly(-1.5);
		assertThat(amounts("anyone")).containsExactly(-1.5);
	}

	/** cablecar.fare.classAttribute names the attribute that selects the class; age then plays no part. */
	@Test
	void fareClassesFollowTheConfiguredAttribute() {
		FareParameterSet fare = fareSet(1.5, 0);
		fare.setClassAttribute("ageGroup");
		addClass(fare, 65, 200, 0.75);
		init(fare);
		Person byGroup = scenario.getPopulation().getFactory().createPerson(person("byGroup"));
		byGroup.getAttributes().putAttribute("ageGroup", 70);
		scenario.getPopulation().addPerson(byGroup);
		addPerson("byAge", 70);
		for (String id : List.of("byGroup", "byAge")) {
			busRide(id, 100);
			activity(id, 200, "w");
		}

		assertThat(amounts("byGroup")).containsExactly(-0.75);
		assertThat(amounts("byAge")).containsExactly(-1.5);
	}

	private void addPerson(String id, Integer age) {
		Person p = scenario.getPopulation().getFactory().createPerson(person(id));
		if (age != null) {
			p.getAttributes().putAttribute("age", age);
		}
		scenario.getPopulation().addPerson(p);
	}

	private List<Double> amounts(String person) {
		return money.stream().filter(e -> e.getPersonId().equals(person(person))).map(PersonMoneyEvent::getAmount).toList();
	}

	@Test
	void transitDriversNeverPay() {
		init(1.5, 0.5);
		handler.handleEvent(new PersonEntersVehicleEvent(0, person("drvBus"), Id.createVehicleId(BUS)));
		handler.handleEvent(new PersonEntersVehicleEvent(0, person("drvCabin"), Id.createVehicleId(CABIN)));
		activity("drvBus", 100, "pt interaction");
		activity("drvBus", 200, "w");

		assertThat(money).isEmpty();
		assertThat(handler.revenueByLine()).isEmpty();
	}

	@Test
	void revenueIsSplitByPassengerKm() {
		init(1.5, 0);
		busRide("p", 100);
		cabinRide("p", 300);
		activity("p", 500, "w");

		double bus = busMeters();
		double cabin = cabinMeters();
		assertThat(bus).isPositive();
		assertThat(cabin).isPositive();
		Map<String, Double> revenue = handler.revenueByLine();
		assertThat(revenue).containsOnlyKeys("feeder", "cc_L1");
		assertThat(revenue.get("feeder")).isCloseTo(1.5 * bus / (bus + cabin), within(1e-9));
		assertThat(revenue.get("cc_L1")).isCloseTo(1.5 * cabin / (bus + cabin), within(1e-9));
	}

	/**
	 * A looping bus route S0, S1, S0, S2 on the links 1222, 2212, 1222, 2232 (taken from the grid's direct bus and its
	 * reverse): a ride that boards at the second visit of S0 is measured from that visit, over the last link only, not from
	 * the first visit around the loop.
	 */
	@Test
	void aRideOnALoopIsMeasuredFromTheVisitItBoardedAt() {
		init(1.5, 0);
		Id<org.matsim.api.core.v01.network.Link> second = addLoopLine();
		handler.handleEvent(new TransitDriverStartsEvent(0, Id.createPersonId("drvLoop"), Id.createVehicleId("loop_0"),
				Id.create("loop", TransitLine.class), Id.create("loop", TransitRoute.class), Id.create("0", Departure.class)));
		arrive(100, "loop_0", "S0");
		arrive(160, "loop_0", "S1");
		arrive(220, "loop_0", "S0");
		handler.handleEvent(new PersonEntersVehicleEvent(221, person("p"), Id.createVehicleId("loop_0")));
		arrive(280, "loop_0", "S2");
		handler.handleEvent(new PersonLeavesVehicleEvent(281, person("p"), Id.createVehicleId("loop_0")));
		busRide("p", 400);
		activity("p", 500, "w");

		double loop = scenario.getNetwork().getLinks().get(second).getLength();
		double bus = busMeters();
		Map<String, Double> revenue = handler.revenueByLine();
		assertThat(revenue.get("loop")).isCloseTo(1.5 * loop / (loop + bus), within(1e-9));
		assertThat(revenue.get("feeder")).isCloseTo(1.5 * bus / (loop + bus), within(1e-9));
	}

	/**
	 * Adds the line {@code loop}: S0, S1, S0, S2 on the first link of the grid's direct bus, its reverse, the first link
	 * again and the direct bus's second link. Returns the id of that last link, the only one a ride from the second S0 to S2
	 * covers.
	 */
	private Id<org.matsim.api.core.v01.network.Link> addLoopLine() {
		var schedule = scenario.getTransitSchedule();
		var f = schedule.getFactory();
		var direct = schedule.getTransitLines().get(Id.create("direct", TransitLine.class)).getRoutes()
				.get(Id.create("D", TransitRoute.class)).getRoute();
		var network = scenario.getNetwork();
		var first = network.getLinks().get(direct.getStartLinkId());
		var second = network.getLinks().get(direct.getLinkIds().getFirst());
		var back = network.getLinks().values().stream().filter(l -> l.getFromNode() == first.getToNode()
				&& l.getToNode() == first.getFromNode()).findFirst().orElseThrow();
		TransitStopFacility s0 = f.createTransitStopFacility(Id.create("S0", TransitStopFacility.class), first.getCoord(), false);
		s0.setLinkId(first.getId());
		TransitStopFacility s1 = f.createTransitStopFacility(Id.create("S1", TransitStopFacility.class), back.getCoord(), false);
		s1.setLinkId(back.getId());
		TransitStopFacility s2 = f.createTransitStopFacility(Id.create("S2", TransitStopFacility.class), second.getCoord(), false);
		s2.setLinkId(second.getId());
		List.of(s0, s1, s2).forEach(schedule::addStopFacility);
		var networkRoute = org.matsim.core.population.routes.RouteUtils.createLinkNetworkRouteImpl(first.getId(),
				List.of(back.getId(), first.getId()), second.getId());
		TransitRoute route = f.createTransitRoute(Id.create("loop", TransitRoute.class), networkRoute, List.of(
				f.createTransitRouteStopBuilder(s0).departureOffset(0).build(),
				f.createTransitRouteStopBuilder(s1).arrivalOffset(60).departureOffset(60).build(),
				f.createTransitRouteStopBuilder(s0).arrivalOffset(120).departureOffset(120).build(),
				f.createTransitRouteStopBuilder(s2).arrivalOffset(180).build()), "bus");
		TransitLine line = f.createTransitLine(Id.create("loop", TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
		return second.getId();
	}

	@Test
	void theSurchargeGoesToTheCablecarLine() {
		init(1.5, 0.5);
		busRide("p", 100);
		cabinRide("p", 300);
		activity("p", 500, "w");

		double bus = busMeters();
		double cabin = cabinMeters();
		Map<String, Double> revenue = handler.revenueByLine();
		assertThat(revenue.get("feeder")).isCloseTo(1.5 * bus / (bus + cabin), within(1e-9));
		assertThat(revenue.get("cc_L1")).isCloseTo(1.5 * cabin / (bus + cabin) + 0.5, within(1e-9));
		assertThat(revenue.values().stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(2.0, within(1e-9));
	}

	@Test
	void aRideStillOnBoardCountsItsKmUpToTheLastArrival() {
		init(1.5, 0);
		busRide("p", 100);
		arrive(299, CABIN, "cc_AB_A");
		handler.handleEvent(new PersonEntersVehicleEvent(300, person("p"), Id.createVehicleId(CABIN)));
		arrive(360, CABIN, "cc_AB_B");

		double bus = busMeters();
		double cabin = cabinMeters();
		Map<String, Double> revenue = handler.revenueByLine();
		assertThat(revenue.get("feeder")).isCloseTo(1.5 * bus / (bus + cabin), within(1e-9));
		assertThat(revenue.get("cc_L1")).isCloseTo(1.5 * cabin / (bus + cabin), within(1e-9));
	}

	@Test
	void theSurchargeAppliesWhateverTheFareClass() {
		FareParameterSet fare = fareSet(1.5, 0.5);
		addClass(fare, 11, 18, 0);
		init(fare);
		addPerson("teen", 15);
		cabinRide("teen", 100);
		activity("teen", 200, "w");

		assertThat(money).extracting(PersonMoneyEvent::getAmount, PersonMoneyEvent::getPurpose)
				.containsExactly(tuple(-0.5, "cablecar surcharge"));
		assertThat(handler.revenueByLine().get("cc_L1")).isCloseTo(0.5, within(1e-9));
	}

	@Test
	void aTripStillOpenCountsInTheRevenueAndAskingChangesNothing() {
		init(1.5, 0);
		busRide("p", 100);

		assertThat(handler.revenueByLine().get("feeder")).isCloseTo(1.5, within(1e-9));
		assertThat(handler.revenueByLine().get("feeder")).isCloseTo(1.5, within(1e-9));
	}

	@Test
	void resetClearsTheIteration() {
		init(1.5, 0);
		busRide("p", 100);
		activity("p", 200, "w");
		handler.reset(1);
		drivers();
		busRide("p", 100);

		assertThat(money).extracting(PersonMoneyEvent::getReference).containsExactly("trip 1", "trip 1");
		assertThat(handler.revenueByLine().get("feeder")).isCloseTo(1.5, within(1e-9));
	}

	@Test
	void fareOffBindsNoHandler() {
		assertThat(bindsHandler(null)).isFalse();
		assertThat(bindsHandler(fareSet(0, 0))).isFalse();
		assertThat(bindsHandler(fareSet(1.5, 0))).isTrue();
		assertThat(bindsHandler(fareSet(0, 0.5))).isTrue();
		// a general fare of 0 with a free class charges nobody; with a class that pays, the handler must charge that class
		FareParameterSet freeClass = fareSet(0, 0);
		addClass(freeClass, 11, 18, 0);
		assertThat(bindsHandler(freeClass)).isFalse();
		FareParameterSet payingClass = fareSet(0, 0);
		addClass(payingClass, 19, 64, 2.0);
		assertThat(bindsHandler(payingClass)).isTrue();
		assertThat(payingClass.chargesAnything()).isTrue();
		assertThat(freeClass.chargesAnything()).isFalse();
	}

	private boolean bindsHandler(FareParameterSet fare) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		if (fare != null) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		}
		Scenario s = CreateCablecarGridExample.createScenario(config);
		Injector injector = org.matsim.core.controler.Injector.createInjector(config, new AbstractModule() {
			@Override
			public void install() {
				install(new ScenarioByInstanceModule(s));
				install(new org.matsim.core.events.EventsManagerModule());
				install(new FareModule());
			}
		});
		return injector.getAllBindings().containsKey(Key.get(PtFareHandler.class));
	}

	/** A run with the fixed traveler of the grid, over the cable car, with and without a fare. */
	@Test
	void theScoreChangesByTheMarginalUtilityOfMoneyTimesTheFare() {
		double without = scoreOfRun(null);
		double with = scoreOfRun(fareSet(1.5, 0));
		double marginalUtilityOfMoney = CreateCablecarGridExample
				.createConfig(utils.getOutputDirectory(), "fixture-s3.xml").scoring().getMarginalUtilityOfMoney();

		assertThat(with - without).isCloseTo(-1.5 * marginalUtilityOfMoney, within(1e-9));
	}

	private double scoreOfRun(FareParameterSet fare) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + (fare == null ? "off" : "on") + "/",
				"fixture-s3.xml");
		if (fare != null) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		}
		Scenario s = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(s, "AB", "A", "B", 1, Time.parseTime("07:00:00"), 4.0, "fixed_");
		RecordedEvents events = new RecordedEvents();
		Controler controler = new Controler(s);
		Cablecar.install(controler);
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(events);
			}
		});
		Map<String, Double> revenue = new java.util.TreeMap<>();
		if (fare != null) {
			RevenueCapture capture = new RevenueCapture(revenue);
			controler.addOverridingModule(new AbstractModule() {
				@Override
				public void install() {
					addControllerListenerBinding().toInstance(capture);
				}
			});
		}
		controler.run();

		assertThat(events.ofType(PersonMoneyEvent.class)).hasSize(fare == null ? 0 : 1);
		if (fare != null) {
			double paid = -events.ofType(PersonMoneyEvent.class).stream().mapToDouble(PersonMoneyEvent::getAmount).sum();
			assertThat(revenue.values().stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(paid, within(1e-9));
			assertThat(revenue.get("cc_L1")).isPositive();
		}
		Double score = s.getPopulation().getPersons().get(person("fixed_0")).getSelectedPlan().getScore();
		assertThat(score).isNotNull();
		return score;
	}

	/** Reads the handler's revenue when the run shuts down; Guice injects the handler. */
	private static final class RevenueCapture implements org.matsim.core.controler.listener.ShutdownListener {
		@com.google.inject.Inject
		PtFareHandler handler;
		private final Map<String, Double> into;

		RevenueCapture(Map<String, Double> into) {
			this.into = into;
		}

		@Override
		public void notifyShutdown(org.matsim.core.controler.events.ShutdownEvent event) {
			into.putAll(handler.revenueByLine());
		}
	}
}
