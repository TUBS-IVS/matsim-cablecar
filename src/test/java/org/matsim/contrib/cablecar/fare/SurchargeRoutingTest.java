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
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import ch.sbb.matsim.routing.pt.raptor.RaptorInVehicleCostCalculator;
import com.google.inject.Key;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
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
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.core.scenario.ScenarioByInstanceModule;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.routes.TransitPassengerRoute;
import org.matsim.testcases.MatsimTestUtils;

/**
 * B5: the cable car surcharge in SwissRailRaptor's routing. The grid's direct bus (line "direct", route D) runs parallel
 * to the cable car from station A to the hill, so a traveller there can choose.
 */
class SurchargeRoutingTest {

	private static final Coord A = new Coord(1050, 2010);
	private static final Coord HILL = new Coord(3900, 3010);

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void aHighSurchargeMovesTheTripToTheBus() {
		assertThat(lineIds(0, true, "free", false)).contains("cc_L1").doesNotContain("direct");
		assertThat(lineIds(20, true, "dear", false)).contains("direct").doesNotContain("cc_L1");
	}

	@Test
	void theSurchargeStaysOutOfRoutingWhenSwitchedOff() {
		assertThat(lineIds(20, false, "off", false)).contains("cc_L1").doesNotContain("direct");
	}

	@Test
	void theTravellerStillTakesTheCableCarWithCapacityLearningOn() {
		assertThat(lineIds(20, true, "capacity", true)).contains("cc_L1").doesNotContain("direct");
	}

	/** With capacity learning on, the surcharge stays out of routing and the validator warns under FARE. */
	@Test
	void capacityLearningKeepsTheSurchargeOutOfRoutingAndWarns() {
		assertThat(bindsCalculator(false)).isTrue();
		assertThat(bindsCalculator(true)).isFalse();
		Config config = surchargeConfig("warn", 20, true, true);
		assertThatCode(config::checkConsistency).doesNotThrowAnyException();
		assertThat(CablecarScenarioValidator.fareWarnings(config)).singleElement().satisfies(w -> {
			assertThat(w.code()).isEqualTo(ValidationProblem.Code.FARE);
			assertThat(w.message()).contains("stays out of routing while capacity learning is on");
		});
		assertThat(CablecarScenarioValidator.fareWarnings(surchargeConfig("nowarn", 20, true, false))).isEmpty();
	}

	/**
	 * The warning is logged once per run, by {@code CablecarSupplyBuilder.addCablecars}, although MATSim runs the install of
	 * FareModule, which applies the rule, several times while it builds the injector.
	 */
	@Test
	void theCapacityLearningWarningIsLoggedOnce() {
		List<String> warnings = new ArrayList<>();
		try (WarnCapture ignored = new WarnCapture(warnings, CablecarSupplyBuilder.class, FareModule.class)) {
			assertThat(bindsCalculator(true)).isFalse();
		}
		assertThat(warnings).filteredOn(m -> m.contains("stays out of routing while capacity learning is on")).hasSize(1);
	}

	/** Collects the warnings of the loggers of the given classes. */
	private static final class WarnCapture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);
		private final Set<LoggerConfig> configs = new HashSet<>();

		WarnCapture(List<String> messages, Class<?>... classes) {
			super("surchargeWarnings", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			for (Class<?> c : classes) {
				configs.add(context.getConfiguration().getLoggerConfig(c.getName()));
			}
			configs.forEach(config -> config.addAppender(this, Level.WARN, null));
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			configs.forEach(config -> config.removeAppender(getName()));
			context.updateLoggers();
			stop();
		}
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
	private List<String> lineIds(double surcharge, boolean inRouting, String name, boolean capacityConstraints) {
		Config config = surchargeConfig(name, surcharge, inRouting, capacityConstraints);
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
