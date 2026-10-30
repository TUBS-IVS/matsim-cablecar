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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.events.PersonMoneyEvent;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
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
}
