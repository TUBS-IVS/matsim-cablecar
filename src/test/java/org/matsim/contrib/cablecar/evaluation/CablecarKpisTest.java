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

package org.matsim.contrib.cablecar.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.RouteOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.LineRides;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.LineStats;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.StationStats;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** The KPI records of one iteration, with two lines of which one is never ridden. */
class CablecarKpisTest {

	@Test
	void lineAndStationKpis() {
		IterationKpis kpis = kpis();
		LineStats l1 = kpis.lines().get(0);
		assertThat(l1.rides()).isEqualTo(6);
		assertThat(l1.transferShare()).isEqualTo(0.5);
		assertThat(l1.ptTripShare()).isEqualTo(0.25);
		assertThat(l1.waitMean()).isCloseTo(1640 / 6.0, within(1e-9));
		assertThat(l1.waitMedian()).isEqualTo(10.0);
		assertThat(l1.waitP95()).isEqualTo(1300.0);
		assertThat(l1.losShares()).containsExactly(4 / 6.0, 1 / 6.0, 0, 0, 1 / 6.0, 0);
		assertThat(l1.waitsAtLeast20Min()).isEqualTo(1);
		assertThat(l1.maxQueue()).isEqualTo(200);
		assertThat(l1.worstAreaLos()).hasValue(Grade.E); // 40 m2 / 200 persons
		assertThat(l1.seatKm()).isEqualTo(6000.0);
		assertThat(l1.loadFactor()).isCloseTo(0.0015, within(1e-12));
		assertThat(l1.peakSectionLoad()).isEqualTo(0.5);
		assertThat(l1.peakRoute()).isEqualTo("AC");
		assertThat(l1.peakSection()).isEqualTo("BC");
		assertThat(l1.peakHour()).hasValue(7); // tie with CA at 8
		assertThat(l1.censored()).isEqualTo(1);
		assertThat(l1.cabinsLeftWithFreeSeatsWhileWaiting()).isEqualTo(2);
		LineStats l2 = kpis.lines().get(1); // nobody rides L2
		assertThat(l2.rides()).isZero();
		assertThat(l2.transferShare()).isNaN();
		assertThat(l2.ptTripShare()).isZero();
		assertThat(l2.waitMean()).isNaN();
		assertThat(l2.losShares()).containsOnly(Double.NaN);
		assertThat(l2.loadFactor()).isNaN();
		assertThat(l2.peakSectionLoad()).isNaN();
		assertThat(l2.peakHour()).isEmpty();
		assertThat(l2.worstAreaLos()).isEmpty();
		assertThat(kpis.stations()).extracting(StationStats::stationId, StationStats::transferShare)
				.containsExactly(tuple("A", 2 / 3.0), tuple("B", 0.5), tuple("C", 0.0));
		assertThat(kpis.stations().get(0).waitMedian()).isEqualTo(20.0);
		assertThat(kpis.stations().get(2).areaLos()).hasValue(Grade.E);
	}

	/** K8: a censored wait longer than every boarded wait is the waitMax of its station and of its line. */
	@Test
	void aCensoredWaitLongerThanAllBoardedWaitsIsTheWaitMax() {
		IterationKpis kpis = kpis(List.of(), List.of(7.0, 5000.0));

		assertThat(kpis.lines().get(0).waitMax()).isEqualTo(5000.0);
		assertThat(kpis.stations().get(0).waitMax()).isEqualTo(5000.0);
		assertThat(kpis.stations().get(1).waitMax()).isEqualTo(1300.0);
		assertThat(kpis.lines().get(0).waitMean()).isCloseTo(1640 / 6.0, within(1e-9)); // boarded only
	}

	@Test
	void aLineWithCabinsButNoRidersNamesNoPeak() {
		IterationKpis kpis = kpis(List.of(new SectionHour("L2", "DE", "DE", "D", "E", 9, 0, 0, 0, 2160)));
		LineStats l2 = kpis.lines().get(1);
		assertThat(l2.peakSectionLoad()).isZero();
		assertThat(l2.peakRoute()).isEmpty();
		assertThat(l2.peakSection()).isEmpty();
		assertThat(l2.peakHour()).isEmpty();
	}

	@Test
	void modeOrder() {
		assertThat(Stream.of("walk", "unknown", "bike", "car", "pt", "cablecar").sorted(CablecarKpis.MODE_ORDER))
				.containsExactly("cablecar", "pt", "car", "walk", "bike", "unknown");
	}

	private static IterationKpis kpis() {
		return kpis(List.of());
	}

	private static IterationKpis kpis(List<SectionHour> extraSectionHours) {
		return kpis(extraSectionHours, List.of(7.0));
	}

	private static IterationKpis kpis(List<SectionHour> extraSectionHours, List<Double> censoredAtA) {
		CablecarSpecification spec = spec();
		List<StationEvaluation> evaluations = CablecarEvaluator.evaluate(List.of(
				measures("A", "AC", 3, 0, List.of(10.0, 20.0, 300.0), 5, 2, censoredAtA, 360,
						new int[] {2, 1, 0, 0, 0, 0}, 0),
				measures("B", "AC", 1, 1, List.of(1300.0), 1, 0, List.of(), 400, new int[] {0, 0, 0, 0, 1, 0}, 1),
				measures("C", "CA", 2, 0, List.of(5.0, 5.0), 200, 0, List.of(), 420, new int[] {2, 0, 0, 0, 0, 0}, 0)),
				spec, AnalysisSettings.DEFAULTS);
		CablecarRideAnalysis.Result rides = new CablecarRideAnalysis.Result(20,
				List.of(new LineRides("L1", 6, 9.0, 3, 5, Map.of("car", 2, "cablecar", 3), 5),
						new LineRides("L2", 0, 0, 0, 0, Map.of(), 0)),
				List.of(facilityRides("A", "AC", 3, 0, 2, 0), facilityRides("B", "AC", 1, 1, 0, 1),
						facilityRides("C", "CA", 2, 0, 0, 0)),
				List.of());
		CablecarOperationAnalysis.Result operation = new CablecarOperationAnalysis.Result(
				List.of(new RouteOperation("L1", "AC", 10, 3000, 100, 300.0, 13.9),
						new RouteOperation("L1", "CA", 10, 3000, 100, 300.0, 13.9),
						new RouteOperation("L2", "DE", 6, 2160, 0, 0, 0)),
				List.of(),
				Stream.concat(Stream.of(sectionHour("AC", "AB", 7, 900), sectionHour("AC", "BC", 7, 1500),
						sectionHour("CA", "BC", 8, 1500), sectionHour("CA", "AB", 6, 300)), extraSectionHours.stream())
						.toList());
		return CablecarKpis.compute(3, spec, evaluations, rides, operation);
	}

	private static SectionHour sectionHour(String route, String section, int hour, int passengers) {
		return new SectionHour("L1", route, section, "x", "y", hour, passengers, 0, 0, 3000);
	}

	private static FacilityRides facilityRides(String station, String route, int boardings, int alightings,
			int withAccess, int withEgress) {
		return new FacilityRides("L1", route, station, facilityId(station, route), boardings, alightings, withAccess,
				withEgress, Map.of(), Map.of(), new TreeMap<>(), new TreeMap<>());
	}

	private static Id<TransitStopFacility> facilityId(String station, String route) {
		return Id.create("cc_" + station + "_" + route, TransitStopFacility.class);
	}

	private static StationMeasures measures(String station, String route, int boardings, int alightings,
			List<Double> waits, int maxWaiting, int cabinsLeft, List<Double> censored, int minute, int[] grades,
			int waitsAtLeast20) {
		MinuteStats ms = new MinuteStats(minute, waits.size(), 0, 0.0, 0, 0, 0.0, 0.0, 0.0, waitsAtLeast20, grades);
		return new StationMeasures(station, route, facilityId(station, route), boardings, alightings, waits, waits,
				waits, maxWaiting, 0, 0, cabinsLeft, 0, 0.0, censored, List.of(ms));
	}

	/** The two-line spec: L1 with AC (A boards on 60 m2) and CA (C boards on 40 m2), L2 with DE. */
	private static CablecarSpecification spec() {
		Line l1 = new Line("L1", "cabin10", Optional.empty(), List.of(), List.of(
				new Route("AC", 0, 86400, 12, List.of(stop("A", true, 60), stop("B", true, 0), stop("C", false, 0))),
				new Route("CA", 0, 86400, 12, List.of(stop("C", true, 40), stop("B", true, 0), stop("A", false, 0)))));
		Line l2 = new Line("L2", "cabin6", Optional.empty(), List.of(), List.of(
				new Route("DE", 0, 86400, 10, List.of(stop("D", true, 0), stop("E", false, 0)))));
		return new CablecarSpecification(null, List.of(new CabinType("cabin10", 10), new CabinType("cabin6", 6)),
				List.of(), List.of(), List.of(), List.of(l1, l2), List.of());
	}

	private static RouteStop stop(String station, boolean boards, double area) {
		return new RouteStop(station, 0, boards ? OptionalDouble.of(0) : OptionalDouble.empty(), OptionalDouble.empty(),
				OptionalDouble.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				area > 0 ? OptionalDouble.of(area) : OptionalDouble.empty());
	}
}
