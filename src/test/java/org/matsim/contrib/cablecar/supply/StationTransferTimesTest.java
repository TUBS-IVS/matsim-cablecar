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
import static org.assertj.core.api.Assertions.entry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.config.groups.RoutingConfigGroup.TeleportedModeParams;
import org.matsim.core.population.routes.RouteUtils;
import org.matsim.core.scenario.ScenarioUtils;
import org.matsim.pt.transitSchedule.TransitScheduleUtils;
import org.matsim.pt.transitSchedule.api.MinimalTransferTimes.MinimalTransferTimesIterator;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.pt.transitSchedule.api.TransitScheduleFactory;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** A1, spec section 6.2: the minimal transfer times between cable car stations and the stops around them. */
class StationTransferTimesTest {

	/** Bus stop 50 m from S, walk 1.0 m/s with factor 1.3: 65 s walk plus the 60 s station time, both ways. */
	@Test
	void pairsAreWrittenBothWaysWithTheStationTimes() {
		Scenario s = scenario();
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		assertThat(pairs(s)).containsOnly(entry("b1>cc_ST_S", 125.0), entry("cc_ST_S>b1", 125.0));
	}

	/** Access and egress differ: into the station the access time counts, out of it the egress time. */
	@Test
	void intoTheStationCountsAccessAndOutOfItEgress() {
		Scenario s = scenario();
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 20), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		assertThat(pairs(s)).containsOnly(entry("b1>cc_ST_S", 125.0), entry("cc_ST_S>b1", 85.0));
	}

	@Test
	void noSameStopPairAndNoUnservedFacility() {
		Scenario s = scenario();
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		TransitStopFacility unserved = stop("unserved", 30, 0);
		s.getTransitSchedule().addStopFacility(unserved);
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		Map<String, Double> pairs = pairs(s);
		assertThat(pairs).isNotEmpty();
		assertThat(pairs.keySet()).allSatisfy(key -> {
			String[] ends = key.split(">");
			assertThat(ends[0]).isNotEqualTo(ends[1]);
			assertThat(ends).doesNotContain("unserved");
		});
	}

	/**
	 * Two lines at station A (access 60, egress 30): between their facilities the longer station time, 60 s, both ways.
	 * Line L1 runs both ways; its two facilities at A get no pair.
	 */
	@Test
	void twoLinesAtOneStationUseTheLongerStationTime() {
		Scenario s = scenario();
		CablecarSupplyBuilder.build(s, spec(
				List.of(station("A", 0, 0, 60, 30), station("B", 2000, 0, 0, 0), station("C", 0, 2000, 0, 0)),
				line("L1", route("AB", "A", "B"), route("BA", "B", "A")), line("L2", route("AC", "A", "C"))));

		assertThat(pairs(s)).containsOnly(
				entry("cc_AB_A>cc_AC_A", 60.0), entry("cc_AC_A>cc_AB_A", 60.0),
				entry("cc_BA_A>cc_AC_A", 60.0), entry("cc_AC_A>cc_BA_A", 60.0));
	}

	/** Two nearby stations: out of one, 52 s walk, into the other; both station times are added. */
	@Test
	void twoNearbyStationsAddBothStationTimes() {
		Scenario s = scenario();
		CablecarSupplyBuilder.build(s, spec(
				List.of(station("A", 0, 0, 60, 30), station("B", 2000, 0, 0, 0), station("C", 40, 0, 10, 20),
						station("D", 40, 2000, 0, 0)),
				line("L1", route("AB", "A", "B")), line("L2", route("CD", "C", "D"))));

		assertThat(pairs(s)).containsOnly(entry("cc_AB_A>cc_CD_C", 52.0 + 30 + 10), entry("cc_CD_C>cc_AB_A", 52.0 + 20 + 60));
	}

	/** A timed station (access 60, egress 30) 40 m from a 0/0 station: 52 s walk plus the timed station's own time. */
	@Test
	void aTimedStationNextToAZeroStationAddsOnlyItsOwnTime() {
		Scenario s = scenario();
		CablecarSupplyBuilder.build(s, spec(
				List.of(station("A", 0, 0, 60, 30), station("B", 2000, 0, 0, 0), station("Z", 40, 0, 0, 0),
						station("Y", 40, 2000, 0, 0)),
				line("L1", route("AB", "A", "B")), line("L2", route("ZY", "Z", "Y"))));

		assertThat(pairs(s)).containsOnly(entry("cc_AB_A>cc_ZY_Z", 52.0 + 30), entry("cc_ZY_Z>cc_AB_A", 52.0 + 60));
	}

	@Test
	void withoutAWalkModeTheBuildFails() {
		Scenario s = scenario();
		s.getConfig().routing().clearTeleportedModeParams();
		CablecarSpecification spec = spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T")));

		assertThatThrownBy(() -> CablecarSupplyBuilder.build(s, spec)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("transit_walk, non_network_walk, walk");
	}

	@Test
	void aWalkModeWithoutSpeedMakesTheBuildFail() {
		Scenario s = scenario();
		TeleportedModeParams params = new TeleportedModeParams(TransportMode.transit_walk);
		params.setTeleportedModeFreespeedFactor(1.5);
		s.getConfig().routing().addTeleportedModeParams(params);
		CablecarSpecification spec = spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T")));

		assertThatThrownBy(() -> CablecarSupplyBuilder.build(s, spec)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("transit_walk need a speed and a beeline distance factor");
	}

	@Test
	void aStationWithoutNearbyStopsGetsNoPairsButKeepsAccessAndEgress() {
		Scenario s = scenario();
		addBusLine(s, "bus", stop("b1", 150, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 45), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		assertThat(pairs(s)).isEmpty();
		TransitStopFacility atS = s.getTransitSchedule().getFacilities().get(Id.create("cc_ST_S", TransitStopFacility.class));
		assertThat(TransitScheduleUtils.getStopAccessTime(atS)).isEqualTo(60.0);
		assertThat(TransitScheduleUtils.getStopEgressTime(atS)).isEqualTo(45.0);
	}

	/** The v1 defaults: a station whose times are both 0 gets no pairs, also next to a bus stop and another line. */
	@Test
	void aStationWithZeroTimesGetsNoPairs() {
		Scenario s = scenario();
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(
				List.of(station("A", 0, 0, 0, 0), station("B", 2000, 0, 0, 0), station("C", 0, 2000, 0, 0)),
				line("L1", route("AB", "A", "B")), line("L2", route("AC", "A", "C"))));

		assertThat(pairs(s)).isEmpty();
	}

	/** The walk is floored at transitRouter.additionalTransferTime, as Raptor floors it. */
	@Test
	void theWalkIsFlooredAtTheAdditionalTransferTime() {
		Scenario s = scenario();
		s.getConfig().transitRouter().setAdditionalTransferTime(90);
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		assertThat(pairs(s)).containsOnly(entry("b1>cc_ST_S", 150.0), entry("cc_ST_S>b1", 150.0));
	}

	/** Raptor's walk mode is the first of transit_walk, non_network_walk and walk. */
	@Test
	void theWalkModeIsTheFirstOfTransitWalkNonNetworkWalkAndWalk() {
		Scenario s = scenario();
		s.getConfig().routing().addTeleportedModeParams(walkParams(TransportMode.non_network_walk, 0.5, 1.0));
		addBusLine(s, "bus", stop("b1", 50, 0), stop("b2", 5000, 0));
		CablecarSupplyBuilder.build(s, spec(List.of(station("S", 0, 0, 60, 60), station("T", 2000, 0, 0, 0)),
				line("L1", route("ST", "S", "T"))));

		assertThat(pairs(s)).containsOnly(entry("b1>cc_ST_S", 160.0), entry("cc_ST_S>b1", 160.0));
	}

	// --- fixtures ----------------------------------------------------------------------------------------------

	/** An empty scenario whose only walk mode is walk at 1.0 m/s with beeline factor 1.3; radius 100 m (the default). */
	private static Scenario scenario() {
		Config config = ConfigUtils.createConfig();
		config.routing().clearTeleportedModeParams();
		config.routing().addTeleportedModeParams(walkParams(TransportMode.walk, 1.0, 1.3));
		return ScenarioUtils.createScenario(config);
	}

	private static TeleportedModeParams walkParams(String mode, double speed, double factor) {
		TeleportedModeParams params = new TeleportedModeParams(mode);
		params.setTeleportedModeSpeed(speed);
		params.setBeelineDistanceFactor(factor);
		return params;
	}

	private static TransitStopFacility stop(String id, double x, double y) {
		return ScenarioUtils.createScenario(ConfigUtils.createConfig()).getTransitSchedule().getFactory()
				.createTransitStopFacility(Id.create(id, TransitStopFacility.class), new Coord(x, y), false);
	}

	private static void addBusLine(Scenario s, String id, TransitStopFacility from, TransitStopFacility to) {
		TransitSchedule schedule = s.getTransitSchedule();
		TransitScheduleFactory f = schedule.getFactory();
		from.setLinkId(Id.createLinkId(id + "_0"));
		to.setLinkId(Id.createLinkId(id + "_1"));
		schedule.addStopFacility(from);
		schedule.addStopFacility(to);
		TransitRoute route = f.createTransitRoute(Id.create(id, TransitRoute.class),
				RouteUtils.createLinkNetworkRouteImpl(from.getLinkId(), List.of(), to.getLinkId()),
				List.of(f.createTransitRouteStopBuilder(from).departureOffset(0).build(),
						f.createTransitRouteStopBuilder(to).arrivalOffset(60).build()), "bus");
		TransitLine line = f.createTransitLine(Id.create(id, TransitLine.class));
		line.addRoute(route);
		schedule.addTransitLine(line);
	}

	private static Station station(String id, double x, double y, double access, double egress) {
		return new Station(id, id, x, y, OptionalDouble.empty(), access, egress);
	}

	private static Route route(String id, String from, String to) {
		RouteStop s0 = new RouteStop(from, 0, OptionalDouble.of(0), OptionalDouble.of(10), OptionalDouble.of(10),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		RouteStop s1 = new RouteStop(to, 5, OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), OptionalDouble.empty());
		return new Route(id, 0, 0, 60, List.of(s0, s1));
	}

	/** A line with one section per pair of stations its routes connect. */
	private static Line line(String id, Route... routes) {
		List<Section> sections = new ArrayList<>();
		for (Route r : routes) {
			String a = r.stops().get(0).stationId();
			String b = r.stops().get(1).stationId();
			boolean known = sections.stream().anyMatch(sec -> sec.fromStation().equals(b) && sec.toStation().equals(a));
			if (!known) {
				sections.add(new Section(a + b, a, b, 30, OptionalDouble.empty(), Optional.empty()));
			}
		}
		return new Line(id, "cab", Optional.empty(), sections, List.of(routes));
	}

	private static CablecarSpecification spec(List<Station> stations, Line... lines) {
		return new CablecarSpecification(null, List.of(new CabinType("cab", 4)), List.of(), List.of(), stations, List.of(lines), List.of());
	}

	/** All minimal transfer times of the schedule as "from>to" to seconds. */
	private static Map<String, Double> pairs(Scenario s) {
		Map<String, Double> pairs = new TreeMap<>();
		MinimalTransferTimesIterator it = s.getTransitSchedule().getMinimalTransferTimes().iterator();
		while (it.hasNext()) {
			it.next();
			pairs.put(it.getFromStopId() + ">" + it.getToStopId(), it.getSeconds());
		}
		return pairs;
	}
}
