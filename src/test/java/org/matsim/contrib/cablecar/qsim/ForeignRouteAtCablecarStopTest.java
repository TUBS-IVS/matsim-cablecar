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

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.CablecarModule;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.testing.SimulationRun;
import org.matsim.core.config.Config;
import org.matsim.core.population.routes.NetworkRoute;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/**
 * The queue head comes from the stop's full waiting list (§11.2), so everyone waiting at a cable car stop must want
 * that cable car route. A facility {@code cc_<route>_<station>} serves one route by construction. If another transit
 * route uses it anyway, the handler stops the run with a message that names the cause, instead of handing the engine
 * a person it would refuse.
 */
class ForeignRouteAtCablecarStopTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void aPersonWaitingAtACablecarStopForAnotherRouteStopsTheRun() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml");
		config.qsim().setEndTime(Time.parseTime("08:00:00"));
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		addForeignRouteAtTheValleyStop(scenario);
		CreateCablecarGridExample.addFixedTravelers(scenario, "Y", "cc_AC_A", "Y1", 1, Time.parseTime("07:00:00"), 0.0,
				"foreign_");

		assertThatThrownBy(() -> SimulationRun.run(scenario, new CablecarModule()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("person foreign_0 waits at cc_AC_A for Y1, which is not a later stop of route AC")
				.hasMessageContaining("another transit route seems to use this cable car stop facility")
				.hasMessageContaining("must serve only its own route");
	}

	/**
	 * A route Y from the cable car facility cc_AC_A to a stop Y1 of its own, without departures: the person waits at
	 * cc_AC_A while the cabins of route AC call there.
	 */
	private static void addForeignRouteAtTheValleyStop(Scenario scenario) {
		TransitSchedule schedule = scenario.getTransitSchedule();
		TransitScheduleFactory f = schedule.getFactory();
		TransitStopFacility valley = schedule.getFacilities().get(Id.create("cc_AC_A", TransitStopFacility.class));
		TransitStopFacility y1 = f.createTransitStopFacility(Id.create("Y1", TransitStopFacility.class),
				new Coord(2500, 2480), false);
		y1.setLinkId(Id.createLinkId("2232"));
		schedule.addStopFacility(y1);
		NetworkRoute networkRoute = RouteUtils.createLinkNetworkRouteImpl(valley.getLinkId(), List.of(),
				valley.getLinkId());
		TransitRoute route = f.createTransitRoute(Id.create("Y", TransitRoute.class), networkRoute, List.of(
				f.createTransitRouteStopBuilder(valley).departureOffset(0).build(),
				f.createTransitRouteStopBuilder(y1).arrivalOffset(60).build()), "bus");
		TransitLine line = f.createTransitLine(Id.create("Y", TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}
}
