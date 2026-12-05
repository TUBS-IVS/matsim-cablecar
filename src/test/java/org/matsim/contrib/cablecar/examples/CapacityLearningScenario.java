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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.PlanElement;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.events.ReplanningEvent;
import org.matsim.core.controler.listener.ReplanningListener;
import org.matsim.core.router.DefaultRoutingRequest;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.pt.router.TransitRouter;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * The scenario of T13 (capacity learning of SwissRailRaptor), shared by {@link CapacityLearningTest} and
 * {@code RaptorOccupancyCanaryTest}: seven travelers of cabin 07:00:00 at A, two iterations, capacity constraints
 * on, {@link Cablecar#install} with or without {@code cablecar.raptorOccupancyFix}. In iteration 1 the router is asked
 * for the cable car leg from A to B at 06:59:56, 06:59:50 and 07:29:55.
 */
final class CapacityLearningScenario {

	final Scenario scenario;
	final RecordedEvents events = new RecordedEvents();
	/** Query time to the boarding time of the cable car leg found; NaN for "no route". */
	final Map<Double, Double> boardingTimes = new TreeMap<>();
	/** Query times whose result was a route without a cable car leg (walk only, say); they have no boarding time. */
	final Set<Double> withoutCabinLeg = new HashSet<>();

	private CapacityLearningScenario(Scenario scenario) {
		this.scenario = scenario;
	}

	/** Builds the scenario and runs both iterations. */
	static CapacityLearningScenario run(String outputDirectory, boolean raptorOccupancyFix) {
		Config config = CreateCablecarGridExample.createConfig(outputDirectory, "fixture-learning.xml");
		config.getModules().get("cablecar").addParam("boardingModel", "fifo");
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(true);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setRaptorOccupancyFix(raptorOccupancyFix);
		config.controller().setLastIteration(1);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 7, t("06:59:50"), 1.0, "fixed_");
		CapacityLearningScenario run = new CapacityLearningScenario(scenario);
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(run.events);
				Query query = new Query(run.boardingTimes, run.withoutCabinLeg);
				binder().requestInjection(query);
				addControllerListenerBinding().toInstance(query);
			}
		});
		controler.run();
		return run;
	}

	static double t(String time) {
		return Time.parseTime(time);
	}

	/** Asks the router for the cable car leg from A's facility to B's at the three query times, in iteration 1. */
	private static final class Query implements ReplanningListener {
		private final Map<Double, Double> results;
		@Inject private Provider<TransitRouter> router;
		@Inject private Scenario scenario;

		private final Set<Double> withoutCabinLeg;

		Query(Map<Double, Double> results, Set<Double> withoutCabinLeg) {
			this.results = results;
			this.withoutCabinLeg = withoutCabinLeg;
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
				if (legs != null && !hasCabinLeg(legs)) {
					withoutCabinLeg.add(departure);
					continue;
				}
				results.put(departure, legs == null ? Double.NaN : boardingTime(legs));
			}
		}

		private static boolean hasCabinLeg(List<? extends PlanElement> legs) {
			return legs.stream().filter(Leg.class::isInstance).map(Leg.class::cast).map(Leg::getRoute)
				.filter(TransitPassengerRoute.class::isInstance).map(TransitPassengerRoute.class::cast)
				.anyMatch(r -> r.getLineId().toString().equals("cc_L1"));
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
