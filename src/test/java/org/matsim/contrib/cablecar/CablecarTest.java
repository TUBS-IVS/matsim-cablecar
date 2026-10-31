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

package org.matsim.contrib.cablecar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonMoneyEvent;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.testing.RecordedEvents;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.Controler;
import org.matsim.testcases.MatsimTestUtils;

class CablecarTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	/** One call installs SBB's module, SBB's engine in the QSim and the cable car module: the stations serve cabins. */
	@Test
	void installRunsTheCabinsWithTheCablecarStations() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml"));
		RecordedEvents events = new RecordedEvents();
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(events);
			}
		});

		controler.run();

		// the cablecar stop handler, which only runs on SBB's engine, closes every cabin visit
		assertThat(events.ofType(CablecarStopVisitClosedEvent.class)).isNotEmpty();
	}

	/**
	 * The MATSim way: SBB's engine set up by hand and {@code addOverridingModule(new CablecarModule())}. The module follows the
	 * config, so a fare in the cablecar group is charged without any other cable car module.
	 */
	@Test
	void theModuleAloneRunsTheCablecarAndChargesTheFareOfTheConfig() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-6seat.xml");
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.5);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		config.controller().setLastIteration(0);
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "AB", "A", "B", 4, 0.0, 0.0, "fixed_");
		RecordedEvents events = new RecordedEvents();
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
		controler.addOverridingModule(new CablecarModule());
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(events);
			}
		});

		controler.run();

		assertThat(events.ofType(CablecarStopVisitClosedEvent.class)).isNotEmpty();
		assertThat(events.ofType(PersonMoneyEvent.class)).hasSize(4).allSatisfy(e -> assertThat(e.getAmount()).isEqualTo(-1.5));
	}

	/** Cablecar.install already adds the module: adding it again by hand stops at the start with a message that says so. */
	@Test
	void installPlusTheModuleFailsWithAClearMessage() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml"));
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.addOverridingModule(new CablecarModule());

		assertThatThrownBy(controler::run).hasMessageContaining(CablecarModule.INSTALLED_TWICE);
		// the guard runs before the startup listeners that write: nothing of the cable car was written
		java.nio.file.Path output = java.nio.file.Path.of(utils.getOutputDirectory());
		assertThat(output.resolve(CablecarGeometryExporter.FILE)).doesNotExist();
		assertThat(output.resolve("output_cablecar.xml")).doesNotExist();
	}

	/** The guard lets one installation pass: the module alone and Cablecar.install alone both run (and write their startup files). */
	@Test
	void aSingleInstallationPassesTheGuard() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		config.controller().setLastIteration(0);
		Controler controler = new Controler(CreateCablecarGridExample.createScenario(config));
		Cablecar.install(controler);

		assertThatCode(controler::run).doesNotThrowAnyException();
		assertThat(java.nio.file.Path.of(utils.getOutputDirectory(), CablecarGeometryExporter.FILE)).exists();
	}

	@Test
	void theModuleAddedTwiceFailsWithAClearMessage() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml"));
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
		controler.addOverridingModule(new CablecarModule());
		controler.addOverridingModule(new CablecarModule());

		assertThatThrownBy(controler::run).hasMessageContaining(CablecarModule.INSTALLED_TWICE);
	}

	/** The module needs the cable car supply; without it the run stops at its start and the message says what to call. */
	@Test
	void theModuleWithoutTheSupplyFailsWithAClearMessage() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		Controler controler = new Controler(scenario);
		controler.addOverridingModule(new SBBTransitModule());
		controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
		controler.addOverridingModule(new CablecarModule());

		// Guice reports the provider's message when it creates the injector, before the first iteration
		assertThatThrownBy(controler::run).hasMessageContaining("CablecarSupplyBuilder.addCablecars(scenario)")
				.hasMessageContaining("cablecar.cablecarFile").hasMessageContaining("Cablecar.install");
	}

	/**
	 * A config whose cablecar group was loaded without its class is checked too: the controller's consistency check runs before
	 * the module materialises the group, so the module checks it itself.
	 */
	@Test
	void theModuleChecksAGroupThatWasLoadedUntyped() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-6seat.xml");
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		CablecarConfigGroup typed = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		ConfigGroup untyped = new ConfigGroup(CablecarConfigGroup.GROUP_NAME);
		untyped.addParam("cablecarFile", typed.getCablecarFile());
		untyped.addParam("sampleSize", "0.0001");
		config.removeModule(CablecarConfigGroup.GROUP_NAME);
		config.addModule(untyped);
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		// the injector is built before the second check: a module's install() has run when the run stops
		boolean[] injectorBuilt = {false};
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				injectorBuilt[0] = true;
			}
		});

		// the first check, before the injector, sees a plain group and passes; the typed group is checked by the config
		// group itself (CablecarConfigGroup.checkConsistency, called by Config.checkConsistency), not by the validator
		Throwable thrown = catchThrowable(controler::run);
		assertThat(thrown).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("config parameter cablecar.sampleSize must lie in [0.001, 1], but is 1.0E-4");
		assertThat(injectorBuilt[0]).as("raised after the injector was built, i.e. by the second check").isTrue();
		assertThat(thrown.getStackTrace()).anyMatch(e -> e.getClassName().equals(CablecarConfigGroup.class.getName())
				&& e.getMethodName().equals("checkConsistency"));
	}

	/** Without a specification in the scenario no cable car module is installed, and the fare still works on the buses. */
	@Test
	void installWithoutACablecarSpecificationSkipsTheCablecarModuleAndKeepsTheFare() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.5);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		assertThat(scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isNull();
		CreateCablecarGridExample.addFixedTravelers(scenario, "F", "F0", "FA", 2, Time.parseTime("07:00:00"), 60.0, "bus_");
		RecordedEvents events = new RecordedEvents();
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);
		controler.addOverridingModule(new AbstractModule() {
			@Override
			public void install() {
				addEventHandlerBinding().toInstance(events);
			}
		});

		controler.run();

		assertThat(events.ofType(CablecarStopVisitClosedEvent.class)).isEmpty();
		assertThat(events.ofType(PersonMoneyEvent.class)).hasSize(2).allSatisfy(e -> assertThat(e.getAmount()).isEqualTo(-1.5));
	}

	/** C13: a run without a cable car, with the analysis on (the default), still costs its buses and writes the file with the fare revenue. */
	@Test
	void aRunWithoutACablecarStillWritesTheBusCosts() throws java.io.IOException {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		CablecarConfigGroup.FareParameterSet fare = new CablecarConfigGroup.FareParameterSet();
		fare.setFare(1.5);
		ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).addParameterSet(fare);
		Scenario scenario = CreateCablecarGridExample.createBaseScenario(config);
		CreateCablecarGridExample.addFixedTravelers(scenario, "F", "F0", "FA", 2, Time.parseTime("07:00:00"), 60.0, "bus_");
		Controler controler = new Controler(scenario);
		Cablecar.install(controler);

		controler.run();

		java.nio.file.Path costs = java.nio.file.Path.of(utils.getOutputDirectory(), "ITERS", "it.0", "0.cablecar_costs.csv");
		java.util.List<String> lines = java.nio.file.Files.readAllLines(costs);
		assertThat(lines.getFirst()).startsWith("mode;line;capital;staff;");
		assertThat(lines).hasSizeGreaterThan(1);
		assertThat(lines.subList(1, lines.size())).allSatisfy(l -> assertThat(l).doesNotStartWith("cablecar;"));
		java.util.List<String> columns = java.util.List.of(lines.getFirst().split(";"));
		double revenue = lines.stream().skip(1).mapToDouble(l -> Double.parseDouble(l.split(";", -1)[columns.indexOf("fareRevenue")])).sum();
		assertThat(revenue).as("two travellers at 1.5").isEqualTo(3.0);
		assertThat(java.nio.file.Files.exists(java.nio.file.Path.of(utils.getOutputDirectory(), "ITERS", "it.0", "0.cablecar_energy.csv"))).isFalse();
		assertThat(java.nio.file.Files.exists(java.nio.file.Path.of(utils.getOutputDirectory(), "cablecar_stats.csv"))).isFalse();
	}
}
