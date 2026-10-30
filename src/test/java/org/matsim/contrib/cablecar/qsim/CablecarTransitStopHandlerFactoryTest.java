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

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.testing.FixedDurationSource;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.mobsim.qsim.pt.ComplexTransitStopHandler;
import org.matsim.core.mobsim.qsim.pt.ComplexTransitStopHandlerFactory;
import org.matsim.core.mobsim.qsim.pt.TransitStopAgentTracker;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** T8: the factory gives cable car vehicles the cable car stop handler and everything else the default one. */
class CablecarTransitStopHandlerFactoryTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario scenario;
	private CablecarTransitStopHandlerFactory factory;

	@BeforeEach
	void setUp() {
		scenario = CreateCablecarGridExample.createScenario(
			CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		EventsManager events = EventsUtils.createEventsManager();
		factory = new CablecarTransitStopHandlerFactory(new ComplexTransitStopHandlerFactory(),
			CablecarServiceIndex.build(spec, scenario.getTransitSchedule()), new CablecarStationStates(),
			new ServiceTimeRegistry(FixedDurationSource.of(Map.of(), 1.0)), events, new TransitStopAgentTracker(events),
			scenario.getConfig());
	}

	@Test
	void busGetsTheDefaultHandlerAndCabinItsOwn() {
		assertThat(factory.createTransitStopHandler(vehicle("bus_F_0"))).isInstanceOf(ComplexTransitStopHandler.class);
		assertThat(factory.createTransitStopHandler(vehicle("cc_AC_0"))).isInstanceOf(CablecarTransitStopHandler.class);
		assertThatThrownBy(() -> factory.createTransitStopHandler(vehicle("cc_AC_0")).toMessage())
			.isInstanceOf(UnsupportedOperationException.class)
			.hasMessage("cable car stop handlers do not support DSim");
	}

	@Test
	void everyCabinGetsItsOwnHandler() {
		assertThat(factory.createTransitStopHandler(vehicle("cc_AC_0")))
			.isNotSameAs(factory.createTransitStopHandler(vehicle("cc_AC_0")));
	}

	private Vehicle vehicle(String id) {
		Vehicle v = scenario.getTransitVehicles().getVehicles().get(Id.createVehicleId(id));
		assertThat(v).as("vehicle %s", id).isNotNull();
		return v;
	}
}
