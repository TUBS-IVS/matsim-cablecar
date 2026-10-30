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

import java.util.List;

import com.google.inject.Key;
import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.RaptorInVehicleCostCalculator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Leg;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup.FareParameterSet;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.scenario.ScenarioByInstanceModule;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.testcases.MatsimTestUtils;

/**
 * B5: the cable car surcharge in SwissRailRaptor's routing. The grid's direct bus (line "direct", route D) runs parallel to the cable car
 * from station A to the hill, so a traveller there can choose.
 */
class SurchargeRoutingTest {

	private static final Coord A = new Coord(1050, 2010);
	private static final Coord HILL = new Coord(3900, 3010);

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void aHighSurchargeMovesTheTripToTheBus() {
		assertThat(lineIds(0, true, "free")).contains("cc_L1").doesNotContain("direct");
		assertThat(lineIds(20, true, "dear")).contains("direct").doesNotContain("cc_L1");
	}

	@Test
	void theSurchargeStaysOutOfRoutingWhenSwitchedOff() {
		assertThat(lineIds(20, false, "off")).contains("cc_L1").doesNotContain("direct");
	}

	/** With capacity learning on, the surcharge stays out of routing and the validator warns under FARE. */
	@Test
	void capacityLearningKeepsTheSurchargeOutOfRoutingAndWarns() {
		assertThat(bindsCalculator(false)).isTrue();
		assertThat(bindsCalculator(true)).isFalse();
		Config config = surchargeConfig("warn", 20, true, true);
		assertThat(CablecarScenarioValidator.validateFare(config)).isEmpty();
		assertThat(CablecarScenarioValidator.fareWarnings(config)).singleElement().satisfies(w -> {
			assertThat(w.code()).isEqualTo(ValidationProblem.Code.FARE);
			assertThat(w.message()).contains("stays out of routing while capacity learning is on");
		});
		assertThat(CablecarScenarioValidator.fareWarnings(surchargeConfig("nowarn", 20, true, false))).isEmpty();
	}

	private Config surchargeConfig(String name, double surcharge, boolean inRouting, boolean capacityConstraints) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name + "/", "grid-cablecar.xml");
		FareParameterSet fare = new FareParameterSet();
		fare.setCablecarSurcharge(surcharge);
		fare.setSurchargeInRouting(inRouting);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class).setUseCapacityConstraints(capacityConstraints);
		return config;
	}

	private boolean bindsCalculator(boolean capacityConstraints) {
		Config config = surchargeConfig("binds" + capacityConstraints, 20, true, capacityConstraints);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CablecarServiceIndex index = CablecarServiceIndex.build(
			(CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME), scenario.getTransitSchedule());
		com.google.inject.Injector injector = org.matsim.core.controler.Injector.createInjector(config, new AbstractModule() {
			@Override
			public void install() {
				install(new ScenarioByInstanceModule(scenario));
				install(new org.matsim.core.events.EventsManagerModule());
				bind(CablecarServiceIndex.class).toInstance(index);
				install(new FareModule(true));
			}
		});
		return injector.getAllBindings().containsKey(Key.get(RaptorInVehicleCostCalculator.class));
	}

	/** The pt lines of the routed plan of one traveller who leaves at 07:30 from the cable car's valley station to the hill. */
	private List<String> lineIds(double surcharge, boolean inRouting, String name) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name + "/", "grid-cablecar.xml");
		FareParameterSet fare = new FareParameterSet();
		fare.setCablecarSurcharge(surcharge);
		fare.setSurchargeInRouting(inRouting);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addRoutedTravelers(scenario, "t_", 1, A, HILL, Time.parseTime("07:30:00"), 0);
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.run();
		return scenario.getPopulation().getPersons().get(Id.createPersonId("t_0")).getSelectedPlan().getPlanElements().stream()
			.filter(Leg.class::isInstance).map(e -> ((Leg) e).getRoute()).filter(TransitPassengerRoute.class::isInstance)
			.map(r -> ((TransitPassengerRoute) r).getLineId().toString()).toList();
	}
}
