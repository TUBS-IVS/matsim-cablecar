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

package org.matsim.contrib.cablecar.supply;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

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
import org.matsim.api.core.v01.network.Link;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.core.utils.misc.Time;
import org.matsim.pt.transitSchedule.TransitScheduleUtils;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitRouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.VehicleType;

class CablecarSupplyBuilderTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Scenario grid() {
		return CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml"));
	}

	private static TransitRoute route(Scenario s, String lineId, String routeId) {
		return s.getTransitSchedule().getTransitLines().get(Id.create(lineId, TransitLine.class)).getRoutes()
				.get(Id.create(routeId, TransitRoute.class));
	}

	private static Departure departure(TransitRoute r, String id) {
		return r.getDepartures().get(Id.create(id, Departure.class));
	}

	private static void assertOffsets(TransitRouteStop stop, double arrival, double departure) {
		assertThat(stop.getArrivalOffset().orElse(0)).isEqualTo(arrival);
		assertThat(stop.getDepartureOffset().seconds()).isEqualTo(departure);
		assertThat(stop.isAwaitDepartureTime()).isTrue();
	}

	@Test
	void routeStopsForbidBoardingWhereNoBoardingWindowExists() {
		Scenario s = CreateCablecarGridExample.createScenario(
				CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-dropoff.xml"));
		List<TransitRouteStop> stops = route(s, "cc_L1", "cc_AC").getStops();
		assertThat(stops).extracting(TransitRouteStop::isAllowBoarding).containsExactly(true, false, false);
		assertThat(stops).extracting(TransitRouteStop::isAllowAlighting).containsExactly(false, true, true);
	}

	@Test
	void departureOffsetIsBoardingClose() {
		TransitRoute r = route(grid(), "cc_L1", "cc_AC");
		assertOffsets(r.getStops().get(0), 0, 24);
		assertOffsets(r.getStops().get(1), 268, 304);
		assertOffsets(r.getStops().get(2), 548, 560);
	}

	@Test
	void firstDepartureIsTheCabinArrival() {
		Scenario s = grid();
		TransitRoute r = route(s, "cc_L1", "cc_AC");
		assertThat(r.getDepartures()).hasSize(1201);
		assertThat(departure(r, "cc_AC_0").getDepartureTime()).isEqualTo(Time.parseTime("05:59:36"));
		assertThat(departure(r, "cc_AC_0").getVehicleId()).hasToString("cc_AC_0");
		assertThat(s.getTransitVehicles().getVehicles()).containsKey(departure(r, "cc_AC_1200").getVehicleId());
	}

	@Test
	void linksAreCablecarOnly() {
		Scenario s = grid();
		Link l0 = s.getNetwork().getLinks().get(Id.createLinkId("cc_AC_0"));
		Link l1 = s.getNetwork().getLinks().get(Id.createLinkId("cc_AC_1"));
		Link l2 = s.getNetwork().getLinks().get(Id.createLinkId("cc_AC_2"));
		assertThat(l1.getAllowedModes()).containsExactly("cablecar");
		assertThat(l1.getLength()).isEqualTo(1540.0);
		assertThat(l1.getFreespeed()).isCloseTo(1540.0 / 240, within(1e-9));
		assertThat(l2.getLength()).isCloseTo(Math.hypot(1400, 500), within(1e-9));
		assertThat(l0.getLength()).isEqualTo(1.0);
		assertThat(l0.getFromNode()).isSameAs(l0.getToNode());
		assertThat(l0.getFreespeed()).isEqualTo(1.0);
		assertThat(l0.getCapacity()).isEqualTo(300.0);
	}

	/** K12: a link carries the cabins per hour of its route, 3600 / headway rounded up, and at least 1. */
	@Test
	void cablecarLinksCarryTheCabinsPerHour() {
		assertThat(capacityOfRouteWithHeadway(12)).isEqualTo(300.0);
		assertThat(capacityOfRouteWithHeadway(7)).isEqualTo(515.0);
		assertThat(capacityOfRouteWithHeadway(7200)).isEqualTo(1.0);
	}

	private static double capacityOfRouteWithHeadway(double headway) {
		Scenario s = emptyScenario();
		CablecarSupplyBuilder.build(s, twoLines(0, 0, headway));
		return s.getNetwork().getLinks().get(Id.createLinkId("cc_AB_1")).getCapacity();
	}

	@Test
	void reverseRouteUsesTheSectionsBackwards() {
		Scenario s = grid();
		assertThat(s.getNetwork().getLinks().get(Id.createLinkId("cc_CA_1")).getLength()).isCloseTo(Math.hypot(1400, 500), within(1e-9));
		assertThat(s.getNetwork().getLinks().get(Id.createLinkId("cc_CA_2")).getLength()).isEqualTo(1540.0);
	}

	@Test
	void facilitiesLieOnTheirLinkAndVehiclesHaveSeats() {
		Scenario s = grid();
		TransitStopFacility f = s.getTransitSchedule().getFacilities().get(Id.create("cc_AC_B", TransitStopFacility.class));
		assertThat(f.getLinkId()).hasToString("cc_AC_1");
		assertThat(f.getName()).isEqualTo("Middle");
		assertThat(f.getIsBlockingLane()).isFalse();
		assertThat(f.getCoord().getX()).isEqualTo(2500.0);
		VehicleType type = s.getTransitVehicles().getVehicleTypes().get(Id.create("cc_cabin10", VehicleType.class));
		assertThat(type.getCapacity().getSeats()).isEqualTo(10);
		assertThat(type.getCapacity().getStandingRoom()).isEqualTo(0);
		assertThat(type.getNetworkMode()).isEqualTo("cablecar");
		assertThat(s.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isInstanceOf(CablecarSpecification.class);
	}

	private static CablecarSpecification twoLines(double first, double last, double headway) {
		Station a = new Station("A", "A", 0, 0, OptionalDouble.empty(), 0, 0);
		Station b = new Station("B", "B", 100, 0, OptionalDouble.empty(), 0, 0);
		Station c = new Station("C", "C", 0, 100, OptionalDouble.empty(), 0, 0);
		return new CablecarSpecification(null, List.of(new CabinType("cab", 4)), List.of(), List.of(), List.of(a, b, c),
				List.of(line("L1", "AB", "A", "B", first, last, headway), line("L2", "AC", "A", "C", first, last, headway)), List.of());
	}

	@Test
	void facilitiesCarryTheStationTimes() {
		CablecarSpecification base = twoLines(0, 0, 60);
		Scenario s = buildWithStationA(base, 60, 30);
		for (String route : List.of("cc_AB_A", "cc_AC_A")) {
			TransitStopFacility atA = s.getTransitSchedule().getFacilities().get(Id.create(route, TransitStopFacility.class));
			assertThat(TransitScheduleUtils.getStopAccessTime(atA)).isEqualTo(60.0);
			assertThat(TransitScheduleUtils.getStopEgressTime(atA)).isEqualTo(30.0);
		}
		TransitStopFacility atB = s.getTransitSchedule().getFacilities().get(Id.create("cc_AB_B", TransitStopFacility.class));
		assertThat(atB.getAttributes().getAsMap()).doesNotContainKeys("accessTime", "egressTime");
	}

	@Test
	void onlyAPositiveTimeSetsItsAttribute() {
		Scenario s = buildWithStationA(twoLines(0, 0, 60), 0, 20);
		TransitStopFacility atA = s.getTransitSchedule().getFacilities().get(Id.create("cc_AB_A", TransitStopFacility.class));
		assertThat(atA.getAttributes().getAsMap()).doesNotContainKey("accessTime").containsKey("egressTime");
		assertThat(TransitScheduleUtils.getStopEgressTime(atA)).isEqualTo(20.0);
	}

	private static Scenario buildWithStationA(CablecarSpecification base, double access, double egress) {
		List<Station> stations = base.stations().stream()
				.map(st -> st.id().equals("A") ? new Station("A", "A", 0, 0, OptionalDouble.empty(), access, egress) : st).toList();
		Scenario s = emptyScenario();
		CablecarSupplyBuilder.build(s, new CablecarSpecification(null, base.cabinTypes(), List.of(), List.of(), stations, base.lines(), List.of()));
		return s;
	}

	private static Line line(String lineId, String routeId, String from, String to, double first, double last, double headway) {
		Section section = new Section(routeId, from, to, 30, OptionalDouble.empty(), Optional.empty());
		RouteStop s0 = new RouteStop(from, 0, OptionalDouble.of(0), OptionalDouble.of(10), OptionalDouble.of(10),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		RouteStop s1 = new RouteStop(to, 5, OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		return new Line(lineId, "cab", Optional.empty(), List.of(section), List.of(new Route(routeId, first, last, headway, List.of(s0, s1))));
	}

	/** A to B to C; B only lets people alight (alighting close 12) and the cabin leaves it at that close. */
	@Test
	void dropOffOnlyStopDepartsAtTheAlightingClose() {
		Station a = new Station("A", "A", 0, 0, OptionalDouble.empty(), 0, 0);
		Station b = new Station("B", "B", 100, 0, OptionalDouble.empty(), 0, 0);
		Station c = new Station("C", "C", 200, 0, OptionalDouble.empty(), 0, 0);
		RouteStop s0 = new RouteStop("A", 0, OptionalDouble.of(0), OptionalDouble.of(10), OptionalDouble.of(16),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		RouteStop s1 = new RouteStop("B", 12, OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		RouteStop s2 = new RouteStop("C", 5, OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		Line line = new Line("L1", "cab", Optional.empty(), List.of(new Section("AB", "A", "B", 60, OptionalDouble.empty(), Optional.empty()),
				new Section("BC", "B", "C", 10, OptionalDouble.empty(), Optional.empty())),
				List.of(new Route("ABC", 100, 100, 60, List.of(s0, s1, s2))));
		Scenario s = emptyScenario();
		CablecarSupplyBuilder.build(s, new CablecarSpecification(null, List.of(new CabinType("cab", 4)), List.of(), List.of(),
				List.of(a, b, c), List.of(line), List.of()));
		TransitRoute r = route(s, "cc_L1", "cc_ABC");
		assertOffsets(r.getStops().get(0), 0, 10);
		// arrival at B: departure 10 + (rope coupling 16 - boarding close 10) + 60
		assertOffsets(r.getStops().get(1), 76, 88);
		// arrival at C: departure at B + 10; the hop adds nothing because the rope coupling defaults to the close
		assertOffsets(r.getStops().get(2), 98, 103);
	}

	private static Scenario emptyScenario() {
		return ScenarioUtils.createScenario(ConfigUtils.createConfig());
	}

	/** A window too short for a full cabin is advice: addCablecars logs it as a warning and builds the supply. */
	@Test
	void addCablecarsLogsTheBoardingBudgetWarningsAndGoesOn() {
		Config config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml");
		List<String> warnings = new ArrayList<>();
		String loggerName = CablecarSupplyBuilder.class.getName();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		LoggerConfig loggerConfig = context.getConfiguration().getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("cablecarSupplyBuilderWarnings", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().equals(loggerName) && event.getLevel() == Level.WARN) {
					warnings.add(event.getMessage().getFormattedMessage());
				}
			}
		};
		appender.start();
		loggerConfig.addAppender(appender, Level.WARN, null);
		context.updateLoggers();
		Scenario s;
		try {
			s = CreateCablecarGridExample.createScenario(config);
		} finally {
			loggerConfig.removeAppender(appender.getName());
			context.updateLoggers();
			appender.stop();
		}

		assertThat(warnings).singleElement().asString().contains("BOARDING_BUDGET at route AB, stop A")
				.contains("exceeds the boarding window of 8.0 s, so a full cabin cannot board");
		assertThat(s.getScenarioElement(CablecarSpecification.ELEMENT_NAME)).isInstanceOf(CablecarSpecification.class);
	}

	@Test
	void departuresAfterMidnightAreGenerated() {
		Scenario s = emptyScenario();
		CablecarSupplyBuilder.build(s, twoLines(Time.parseTime("23:59:00"), Time.parseTime("24:01:00"), 60));
		TransitRoute r = route(s, "cc_L1", "cc_AB");
		assertThat(r.getDepartures()).hasSize(3);
		assertThat(departure(r, "cc_AB_2").getDepartureTime()).isEqualTo(Time.parseTime("24:01:00") - 10);
	}

	@Test
	void twoLinesAtOneStationGetSeparateFacilities() {
		Scenario s = emptyScenario();
		CablecarSupplyBuilder.build(s, twoLines(0, 0, 60));
		assertThat(s.getTransitSchedule().getFacilities()).containsKeys(Id.create("cc_AB_A", TransitStopFacility.class),
				Id.create("cc_AC_A", TransitStopFacility.class));
		assertThat(s.getNetwork().getNodes()).hasSize(3).containsKey(Id.createNodeId("cc_A"));
	}

	@Test
	void idCollisionLeavesScenarioUnchanged() {
		Scenario s = emptyScenario();
		s.getNetwork().addNode(s.getNetwork().getFactory().createNode(Id.createNodeId("cc_A"), new Coord(0, 0)));
		assertThatThrownBy(() -> CablecarSupplyBuilder.build(s, twoLines(0, 0, 60)))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("cc_A");
		assertThat(s.getNetwork().getNodes()).hasSize(1);
		assertThat(s.getNetwork().getLinks()).isEmpty();
		assertThat(s.getTransitSchedule().getFacilities()).isEmpty();
		assertThat(s.getTransitSchedule().getTransitLines()).isEmpty();
		assertThat(s.getTransitVehicles().getVehicles()).isEmpty();
		assertThat(s.getTransitVehicles().getVehicleTypes()).isEmpty();
	}
}
