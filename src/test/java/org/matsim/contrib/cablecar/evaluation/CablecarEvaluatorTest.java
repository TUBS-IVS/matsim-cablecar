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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.CabinType;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** The evaluation of §7.1 and §7.3 per stop facility. */
class CablecarEvaluatorTest {

	private static final String CABIN = "cc_cabin";
	private static final String ROUTE = "cc_route_ac";

	@Test
	void evaluatorComputesSharesAndPercentiles() {
		List<Double> waits = List.of(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0);
		StationMeasures m = measures("A", 7, waits, List.of(minute(0, 10, 0, 0, new int[] {10, 0, 0, 0, 0, 0})), 0.0);

		StationEvaluation e = evaluate(m, spec(8, 8, OptionalDouble.empty()));

		assertThat(e.meanWait()).isCloseTo(55.0, within(1e-9));
		assertThat(e.medianWait()).isEqualTo(50.0);
		assertThat(e.p95Wait()).isEqualTo(100.0);
		assertThat(e.maxWait()).isEqualTo(100.0);
		assertThat(e.gradeShares()[0]).isCloseTo(1.0, within(1e-9));
		assertThat(e.requiredAreaSquareMeters()).isCloseTo(2.1, within(1e-9));
	}

	@Test
	void t27PeakHourHasTheMostQueueEntries() {
		List<MinuteStats> minutes = new ArrayList<>();
		minutes.add(minute(0, 30, 0, 0, new int[6]));
		for (int m = 100; m <= 159; m++) {
			minutes.add(minute(m, 1, 0, 0, new int[6]));
		}

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.peakHourStartMinute()).isEqualTo(100);
	}

	@Test
	void theConfiguredPeakWindowChoosesThePeak() {
		List<MinuteStats> minutes = new ArrayList<>();
		minutes.add(minute(0, 30, 0, 0, new int[6]));
		for (int m = 100; m <= 159; m++) {
			minutes.add(minute(m, 1, 0, 0, new int[6]));
		}
		AnalysisSettings halfHour = new AnalysisSettings(AnalysisSettings.DEFAULTS.waitBoundsMinutes(),
				AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 30, 15, Optional.empty(), true, true, true);

		// 30 entries in every 30-minute window from minute 100 on tie with minute 0: the earliest wins
		StationEvaluation e = CablecarEvaluator.evaluate(List.of(measures("A", 0, List.of(), minutes, 0.0)),
				spec(8, 8, OptionalDouble.empty()), halfHour).get(0);

		assertThat(e.peakHourStartMinute()).isEqualTo(0);
	}

	@Test
	void t27SharesComeFromEntriesByGrade() {
		List<MinuteStats> minutes = List.of(
				minute(0, 3, 0, 0, new int[] {2, 1, 0, 0, 0, 0}),
				minute(70, 1, 0, 0, new int[] {0, 0, 1, 0, 0, 0}));

		StationEvaluation e = evaluate(measures("A", 4, List.of(1.0), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.gradeShares()[0]).isCloseTo(0.5, within(1e-9));
		assertThat(e.gradeShares()[1]).isCloseTo(0.25, within(1e-9));
		assertThat(e.gradeShares()[2]).isCloseTo(0.25, within(1e-9));
		assertThat(e.peakHourStartMinute()).isEqualTo(0);
		assertThat(e.peakHourGradeShares()[0]).isCloseTo(2.0 / 3.0, within(1e-9));
		assertThat(e.peakHourGradeShares()[1]).isCloseTo(1.0 / 3.0, within(1e-9));
	}

	@Test
	void t27Throughput() {
		List<MinuteStats> minutes = List.of(
				minute(0, 0, 12, 0, new int[6]),
				minute(1, 0, 58, 0, new int[6]),
				minute(2, 0, 31, 0, new int[6]));

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 6.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.nominalMu()).isCloseTo(60.0, within(1e-9));
		assertThat(e.achievedPeakMu()).isEqualTo(58);
		assertThat(e.seatUtilisation()).isCloseTo(0.75, within(1e-9));
	}

	@Test
	void t27QueueAfterThePeakHour() {
		List<MinuteStats> minutes = List.of(
				minute(0, 5, 0, 0, new int[6]),
				minute(59, 0, 0, 40, new int[6]),
				minute(60, 0, 0, 20, new int[6]),
				minute(61, 0, 0, 0, new int[6]));

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.peakHourStartMinute()).isEqualTo(0);
		assertThat(e.queueAtPeakHourEnd()).isEqualTo(40);
		assertThat(e.drainMinutesAfterPeakHour()).hasValue(2);
	}

	@Test
	void areaPerPersonUsesTheFacilityPeak() {
		CablecarSpecification spec = spec(8, 8, OptionalDouble.of(60.0));
		List<MinuteStats> minutes = List.of(minute(0, 40, 0, 0, new int[] {40, 0, 0, 0, 0, 0}));

		StationEvaluation atA = evaluate(measures("A", 40, List.of(1.0), minutes, 0.0), spec);
		assertThat(atA.areaPerPersonAtPeak().isPresent()).isTrue();
		assertThat(atA.areaPerPersonAtPeak().getAsDouble()).isCloseTo(1.5, within(1e-9));
		assertThat(atA.areaGrade()).contains(FlesserLevelOfService.Grade.A);

		StationEvaluation atB = evaluate(measures("B", 40, List.of(1.0), minutes, 0.0), spec);
		assertThat(atB.areaPerPersonAtPeak()).isEmpty();
		assertThat(atB.areaGrade()).isEmpty();

		StationEvaluation nobodyWaited = evaluate(measures("A", 0, List.of(), List.of(), 0.0), spec);
		assertThat(nobodyWaited.areaPerPersonAtPeak()).isEmpty();
		assertThat(nobodyWaited.areaGrade()).isEmpty();
	}

	@Test
	void tieInQueueEntriesGoesToTheEarliestWindow() {
		List<MinuteStats> minutes = List.of(
				minute(10, 5, 0, 0, new int[6]),
				minute(200, 5, 0, 0, new int[6]));

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.peakHourStartMinute()).isEqualTo(10);
	}

	@Test
	void peakHourAndDrainWorkForMinutesStartingAt300() {
		List<MinuteStats> minutes = List.of(
				minute(300, 4, 0, 0, new int[] {4, 0, 0, 0, 0, 0}),
				minute(359, 0, 0, 3, new int[6]),
				minute(360, 0, 0, 0, new int[6]));

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.peakHourStartMinute()).isEqualTo(300);
		assertThat(e.peakHourGradeShares()[0]).isCloseTo(1.0, within(1e-9));
		assertThat(e.queueAtPeakHourEnd()).isEqualTo(3);
		assertThat(e.drainMinutesAfterPeakHour()).hasValue(1);
	}

	@Test
	void queueThatNeverDrainsHasNoDrainMinutes() {
		List<MinuteStats> minutes = List.of(
				minute(0, 5, 0, 0, new int[6]),
				minute(59, 0, 0, 4, new int[6]),
				minute(60, 0, 0, 2, new int[6]));

		StationEvaluation e = evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.queueAtPeakHourEnd()).isEqualTo(4);
		assertThat(e.drainMinutesAfterPeakHour()).isEmpty();
	}

	@Test
	void emptyWaitsGiveNaN() {
		StationEvaluation e = evaluate(measures("A", 0, List.of(), List.of(), 0.0), spec(8, 8, OptionalDouble.empty()));

		assertThat(e.meanWait()).isNaN();
		assertThat(e.medianWait()).isNaN();
		assertThat(e.p95Wait()).isNaN();
		assertThat(e.maxWait()).isNaN();
	}

	@Test
	void entriesByGradeMustHaveSixCounts() {
		List<MinuteStats> minutes = List.of(minute(0, 1, 0, 0, new int[5]));

		assertThatThrownBy(() -> evaluate(measures("A", 0, List.of(), minutes, 0.0), spec(8, 8, OptionalDouble.empty())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("expected 6");
	}

	/** Route {@value #ROUTE} with stops at A, B and C, cabin of the given capacity; only stop A has an area. */
	private static CablecarSpecification spec(int capacity, double headwaySeconds, OptionalDouble areaAtA) {
		List<RouteStop> stops = List.of(
				stop("A", areaAtA), stop("B", OptionalDouble.empty()), stop("C", OptionalDouble.empty()));
		Route route = new Route(ROUTE, 0, 86400, headwaySeconds, stops);
		Line line = new Line("cc_line", CABIN, Optional.empty(), List.of(), List.of(route));
		return new CablecarSpecification(null, List.of(new CabinType(CABIN, capacity)), List.of(), List.of(),
				List.of(), List.of(line), List.of());
	}

	private static RouteStop stop(String station, OptionalDouble area) {
		return new RouteStop(station, 0, OptionalDouble.empty(), OptionalDouble.empty(), OptionalDouble.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), area);
	}

	private static StationMeasures measures(String station, int maxWaiting, List<Double> waits,
			List<MinuteStats> minutes, double meanOccupancy) {
		return new StationMeasures(station, ROUTE,
				Id.create("cc_" + station + "_" + ROUTE, TransitStopFacility.class), 0, 0, waits, waits, waits,
				maxWaiting, 0, 0, 0, 0, meanOccupancy, List.of(), minutes);
	}

	private static MinuteStats minute(int minute, int queueEntries, int servicesStarted, int waitingAtEnd,
			int[] entriesByGrade) {
		return new MinuteStats(minute, queueEntries, servicesStarted, 0.0, 0, waitingAtEnd, 0.0, 0.0, 0.0, 0,
				entriesByGrade);
	}

	private static StationEvaluation evaluate(StationMeasures m, CablecarSpecification spec) {
		return CablecarEvaluator.evaluate(List.of(m), spec, AnalysisSettings.DEFAULTS).get(0);
	}
}
