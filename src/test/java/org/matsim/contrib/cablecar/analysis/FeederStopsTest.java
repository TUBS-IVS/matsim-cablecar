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

package org.matsim.contrib.cablecar.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;

/** The boarding stops and their feeder stops in the grid (design sections 5 and 9). */
class FeederStopsTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private TransitSchedule schedule;
	private CablecarServiceIndex index;

	@BeforeEach
	void grid() {
		Scenario scenario = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
		CablecarSpecification spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		schedule = scenario.getTransitSchedule();
		index = CablecarServiceIndex.build(spec, schedule);
	}

	@Test
	void boardingStopsAndTheirFeederStopsInTheGrid() {
		FeederStops stops = FeederStops.find(schedule, index, 200);
		assertThat(stops.boardingStops()).extracting(b -> b.stop().facilityId().toString())
				.containsExactly("cc_AC_A", "cc_AC_B", "cc_CA_C", "cc_CA_B"); // cc_AC_C and cc_CA_A only alight
		assertThat(feeders(stops, "cc_AC_A")).containsExactly(tuple("DA", 40.0), tuple("FA", Math.sqrt(2900)));
		assertThat(feeders(stops, "cc_AC_B")).isEmpty();
		assertThat(feeders(stops, "cc_CA_C")).containsExactly(tuple("DC", 90.0));
		assertThat(stops.isFeederStop(Id.create("FA", TransitStopFacility.class))).isTrue();
		assertThat(stops.isFeederStop(Id.create("F0", TransitStopFacility.class))).isFalse(); // 1000 m away
		assertThat(stops.isFeederStop(Id.create("cc_CA_A", TransitStopFacility.class))).isFalse(); // served by the own line only
		assertThat(stops.radius()).isEqualTo(200.0);
	}

	@Test
	void theRadiusIsInclusive() {
		double fa = Math.sqrt(2900);
		assertThat(feeders(FeederStops.find(schedule, index, fa), "cc_AC_A")).extracting(t -> t.toList().getFirst())
				.containsExactly("DA", "FA");
		assertThat(feeders(FeederStops.find(schedule, index, Math.nextDown(fa)), "cc_AC_A"))
				.extracting(t -> t.toList().getFirst()).containsExactly("DA");
		assertThat(feeders(FeederStops.find(schedule, index, 39.9), "cc_AC_A")).isEmpty();
	}

	/** Review focus 4: a second cable car line at the station is a feeder stop at 0 m. */
	@Test
	void anotherCableCarLineAtTheStationIsAFeederStop() {
		addLine(schedule, "cc_L2", "cc_XY", "cc_XY_A", new Coord(1050, 2000));
		assertThat(feeders(FeederStops.find(schedule, index, 200), "cc_AC_A")).first().isEqualTo(tuple("cc_XY_A", 0.0));
	}

	/** A facility that the own line and another line both serve is a feeder stop. */
	@Test
	void aFacilityOfTheOwnLineThatAnotherLineAlsoServesIsAFeederStop() {
		TransitStopFacility shared = schedule.getFacilities().get(Id.create("cc_CA_A", TransitStopFacility.class));
		TransitScheduleFactory factory = schedule.getFactory();
		TransitRoute route = factory.createTransitRoute(Id.create("shared", TransitRoute.class), null,
				List.of(factory.createTransitRouteStop(shared, 0, 0)), "bus");
		TransitLine line = factory.createTransitLine(Id.create("other", TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
		FeederStops stops = FeederStops.find(schedule, index, 200);
		assertThat(feeders(stops, "cc_AC_A")).first().isEqualTo(tuple("cc_CA_A", 0.0));
		assertThat(stops.isFeederStop(shared.getId())).isTrue();
	}

	@Test
	void feederStopsAtEqualDistanceAreOrderedById() {
		addLine(schedule, "lz", "rz", "ZZ", new Coord(1050, 2100));
		addLine(schedule, "lb", "rb", "BB", new Coord(1050, 1900));
		assertThat(feeders(FeederStops.find(schedule, index, 200), "cc_AC_A")).containsExactly(tuple("DA", 40.0),
				tuple("FA", Math.sqrt(2900)), tuple("BB", 100.0), tuple("ZZ", 100.0));
	}

	private static List<Tuple> feeders(FeederStops stops, String boardingFacility) {
		return stops.boardingStops().stream().filter(b -> b.stop().facilityId().toString().equals(boardingFacility))
				.flatMap(b -> b.feederStops().stream()).map(f -> tuple(f.facilityId().toString(), f.distance())).toList();
	}

	private static void addLine(TransitSchedule schedule, String lineId, String routeId, String facilityId, Coord coord) {
		TransitScheduleFactory factory = schedule.getFactory();
		TransitStopFacility facility = factory.createTransitStopFacility(Id.create(facilityId, TransitStopFacility.class),
				coord, false);
		schedule.addStopFacility(facility);
		TransitRouteStop stop = factory.createTransitRouteStop(facility, 0, 0);
		TransitRoute route = factory.createTransitRoute(Id.create(routeId, TransitRoute.class), null, List.of(stop),
				"cablecar");
		TransitLine line = factory.createTransitLine(Id.create(lineId, TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}
}
