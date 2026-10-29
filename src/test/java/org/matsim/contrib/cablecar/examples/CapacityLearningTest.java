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

package org.matsim.contrib.cablecar.examples;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.PersonEntersVehicleEvent;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.PlanElement;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.events.ReplanningEvent;
import org.matsim.core.controler.listener.ReplanningListener;
import org.matsim.core.router.DefaultRoutingRequest;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.pt.router.TransitRouter;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/**
 * T13: capacity learning of SwissRailRaptor. Off by default because of matsim-org/matsim-libs#5236 (the occupancy
 * query cache skips the latestWaitStart normalization on MATSim 2026.0); the weekly-build CI job runs it against a
 * MATSim version that contains the fix.
 */
@Tag("capacity-learning")
class CapacityLearningTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario scenario;
	private final Map<Double, Double> boardingTimes = new TreeMap<>();

	@Test
	void t13LeftBehindBoardsLaterAndRouterLearns() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-learning.xml");
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
		config.controller().setLastIteration(1);
		scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 7, t("06:59:50"), 1.0, "fixed_");
		RecordedEvents events = SimulationRun.run(scenario, new CablecarModule(), new QueryModule());

		assertThat(boardedVehicles(events.iteration(0), "fixed_0", "fixed_1", "fixed_2", "fixed_3", "fixed_4", "fixed_5"))
			.containsOnly(vehicleOfDepartureClosingAt("cc_AB", "A", t("07:00:00")));
		assertThat(boardedVehicles(events.iteration(0), "fixed_6"))
			.containsOnly(vehicleOfDepartureClosingAt("cc_AB", "A", t("07:00:12")));

		// Raptor queries in the ReplanningListener of iteration 1, where ReRoute would run
		assertThat(boardingTimes).containsOnlyKeys(t("06:59:56"), t("06:59:50"), t("07:29:55"));
		// all three are checked, so that a failure shows every symptom of the defect
		SoftAssertions.assertSoftly(softly -> {
			// learned: the cabin of 07:00:00 took waits up to 06:59:55 only
			softly.assertThat(boardingTimes.get(t("06:59:56"))).as("boarding time of the query at 06:59:56").isEqualTo(t("07:00:12"));
			softly.assertThat(boardingTimes.get(t("06:59:50"))).as("boarding time of the query at 06:59:50").isEqualTo(t("07:00:00"));
			// after the last observed boarder; fails on 2026.0 (#5236)
			softly.assertThat(boardingTimes.get(t("07:29:55"))).as("boarding time of the query at 07:29:55 (NaN: no route)")
				.isEqualTo(t("07:30:00"));
		});
	}

	private static double t(String time) {
		return Time.parseTime(time);
	}

	private static List<Id<Vehicle>> boardedVehicles(List<Event> events, String... persons) {
		List<Id<Vehicle>> vehicles = new ArrayList<>();
		for (String person : persons) {
			List<Id<Vehicle>> own = events.stream().filter(PersonEntersVehicleEvent.class::isInstance)
				.map(PersonEntersVehicleEvent.class::cast)
				.filter(e -> e.getPersonId().toString().equals(person) && e.getVehicleId().toString().startsWith("cc_"))
				.map(PersonEntersVehicleEvent::getVehicleId).toList();
			assertThat(own).as("cable car boardings of " + person).hasSize(1);
			vehicles.addAll(own);
		}
		return vehicles;
	}

	/** The vehicle of the departure of the route whose departure from the station's stop is at {@code time}. */
	private Id<Vehicle> vehicleOfDepartureClosingAt(String routeId, String station, double time) {
		for (TransitLine line : scenario.getTransitSchedule().getTransitLines().values()) {
			TransitRoute route = line.getRoutes().get(Id.create(routeId, TransitRoute.class));
			if (route == null) {
				continue;
			}
			for (TransitRouteStop stop : route.getStops()) {
				if (!stop.getStopFacility().getId().toString().endsWith("_" + station)) {
					continue;
				}
				for (Departure d : route.getDepartures().values()) {
					if (d.getDepartureTime() + stop.getDepartureOffset().seconds() == time) {
						return d.getVehicleId();
					}
				}
			}
		}
		throw new IllegalStateException("No departure of " + routeId + " closing at " + station + " at " + time);
	}

	/** Asks the router for the cable car leg from A's facility to B's at the three query times, in iteration 1. */
	private final class QueryModule extends AbstractModule {
		@Override
		public void install() {
			Query query = new Query(boardingTimes);
			binder().requestInjection(query);
			addControllerListenerBinding().toInstance(query);
		}
	}

	private static final class Query implements ReplanningListener {
		private final Map<Double, Double> results;
		@Inject private Provider<TransitRouter> router;
		@Inject private Scenario scenario;

		Query(Map<Double, Double> results) {
			this.results = results;
		}

		@Override
		public void notifyReplanning(ReplanningEvent event) {
			if (event.getIteration() != 1) {
				return;
			}
			TransitStopFacility from = scenario.getTransitSchedule().getFacilities().get(Id.create("cc_AB_A", TransitStopFacility.class));
			TransitStopFacility to = scenario.getTransitSchedule().getFacilities().get(Id.create("cc_AB_B", TransitStopFacility.class));
			Person person = scenario.getPopulation().getPersons().values().iterator().next();
			for (String time : new String[] { "06:59:56", "06:59:50", "07:29:55" }) {
				double departure = Time.parseTime(time);
				List<? extends PlanElement> legs = router.get().calcRoute(DefaultRoutingRequest.withoutAttributes(from, to, departure, person));
				// NaN stands for "no route", which is what a router without the #5236 fix returns for late queries
				results.put(departure, legs == null ? Double.NaN : boardingTime(legs));
			}
		}

		private static double boardingTime(List<? extends PlanElement> legs) {
			assertThat(legs).as("cable car route").isNotNull();
			return legs.stream().filter(Leg.class::isInstance).map(Leg.class::cast).map(Leg::getRoute)
				.filter(TransitPassengerRoute.class::isInstance).map(TransitPassengerRoute.class::cast)
				.filter(r -> r.getLineId().toString().equals("cc_L1")).findFirst()
				.orElseThrow(() -> new AssertionError("no cable car route in " + legs)).getBoardingTime().seconds();
		}
	}
}
