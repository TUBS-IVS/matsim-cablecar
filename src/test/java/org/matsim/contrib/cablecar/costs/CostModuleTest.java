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

package org.matsim.contrib.cablecar.costs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.inject.Guice;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.fare.FareModule;
import org.matsim.contrib.cablecar.fare.PtFareHandler;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.testcases.MatsimTestUtils;

/** The fare revenue of the cost files needs the fare handler to be bound as an event handler by the fare module. */
class CostModuleTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void anUnboundFareHandlerIsDetectedBeforeGuiceMakesOne() {
		assertThat(CostModule.PtFareRevenue.handlerBound(Guice.createInjector())).isFalse();
		assertThat(CostModule.PtFareRevenue.handlerBound(Guice.createInjector(
			binder -> binder.bind(PtFareHandler.class).toProvider(() -> null)))).isTrue();
	}

	/**
	 * The cost module alone, in a run without a cable car and without {@link FareModule}: a fare is on, but nothing charges
	 * it, so the module warns and the revenue is 0. {@code CablecarModule} and {@code Cablecar.install} always bring the fare
	 * module, so only a cost module installed by hand gets here.
	 */
	@Test
	void withoutTheFareModuleAFareWarnsAndTheRevenueIsZero() throws IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + "nofare", "fixture-6seat.xml");
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.0);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		config.controller().setLastIteration(0);
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "F", "F0", "FA", 2, Time.parseTime("07:00:00"), 60.0, "bus_");
		List<String> warnings = new ArrayList<>();
		try (Capture ignored = new Capture(warnings)) {
			SimulationRun.run(scenario, new CostModule(true));
		}
		assertThat(warnings).anyMatch(m -> m.contains("no FareModule binds the PtFareHandler") && m.contains("(install CablecarModule or Cablecar.install)"));
		List<String> lines = Files.readAllLines(Path.of(utils.getOutputDirectory(), "nofare", "ITERS/it.0/0.cablecar_costs.csv"));
		List<String> header = List.of(lines.getFirst().split(";", -1));
		assertThat(lines.stream().skip(1).mapToDouble(l -> Double.parseDouble(l.split(";", -1)[header.indexOf("fareRevenue")])).sum())
			.isZero();
	}

	/** {@code CablecarModule} brings the fare module: no warning, and the cable car line has revenue. */
	@Test
	void withTheFareModuleThereIsNoWarningAndTheRevenueIsPositive() throws IOException {
		List<String> warnings = new ArrayList<>();
		try (Capture ignored = new Capture(warnings)) {
			Path run = run("withfare");
			assertThat(fareRevenue(run)).isGreaterThan(0);
		}
		assertThat(warnings).noneMatch(m -> m.contains("no FareModule binds the PtFareHandler"));
	}

	/** M6: a general fare of 0 with a fare class that pays charges that class, and the cost files get its revenue. */
	@Test
	void aFareClassAloneChargesAndHasRevenue() throws IOException {
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		CablecarConfigGroup.FareClassParameterSet adults = new CablecarConfigGroup.FareClassParameterSet();
		adults.setMinAge(19);
		adults.setMaxAge(64);
		adults.setFare(2.0);
		fare.addParameterSet(adults);
		List<String> warnings = new ArrayList<>();
		try (Capture ignored = new Capture(warnings)) {
			Path run = run("classonly", fare);
			assertThat(fareRevenue(run)).isGreaterThan(0);
		}
		assertThat(warnings).noneMatch(m -> m.contains("no FareModule binds the PtFareHandler"));
	}

	private Path run(String name) {
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.0);
		return run(name, fare);
	}

	/** A run of iteration 0 with eight travellers of age 30 over the cable car, with {@code CablecarModule} (and so the fare). */
	private Path run(String name, CablecarConfigGroup.FareParameterSet fare) {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory() + name, "fixture-6seat.xml");
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		config.controller().setLastIteration(0);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 8, 0.0, 0.0, "fixed_");
		scenario.getPopulation().getPersons().values().forEach(p -> p.getAttributes().putAttribute("age", 30));
		SimulationRun.run(scenario, new CablecarModule());
		return Path.of(utils.getOutputDirectory(), name);
	}

	/** The fare revenue of the cable car line in the cost file of iteration 0. */
	private static double fareRevenue(Path run) throws IOException {
		List<String> lines = Files.readAllLines(run.resolve("ITERS/it.0/0.cablecar_costs.csv"));
		List<String> header = List.of(lines.getFirst().split(";", -1));
		String[] row = lines.stream().skip(1).filter(l -> l.startsWith("cablecar;")).findFirst().orElseThrow().split(";", -1);
		return Double.parseDouble(row[header.indexOf("fareRevenue")]);
	}

	/** Collects the warnings that {@link CostModule} logs. */
	private static final class Capture extends AbstractAppender implements AutoCloseable {

		private final List<String> messages;
		private final LoggerContext context = (LoggerContext) LogManager.getContext(false);

		Capture(List<String> messages) {
			super("costModuleCapture", null, null, true, Property.EMPTY_ARRAY);
			this.messages = messages;
			start();
			context.getConfiguration().addAppender(this);
			context.getConfiguration().getLoggerConfig(CostModule.class.getName()).addAppender(this, Level.WARN, null);
			context.updateLoggers();
		}

		@Override
		public void append(LogEvent event) {
			messages.add(event.getMessage().getFormattedMessage());
		}

		@Override
		public void close() {
			context.getConfiguration().getLoggerConfig(CostModule.class.getName()).removeAppender(getName());
			context.updateLoggers();
			stop();
		}
	}
}
