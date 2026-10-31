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

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;

/**
 * Evaluates the measures of each stop facility against Flesser's classes and the paper's throughput terms (§7.1 to
 * §7.3). Undefined ratios and statistics of an empty sample are {@code NaN}; undefined optional values are empty.
 */
public final class CablecarEvaluator {

	private static final int GRADES = Grade.values().length;

	private CablecarEvaluator() {
	}

	/**
	 * Evaluates each facility, in the order of the measures, with the wait and area bounds and the peak window
	 * ({@code cablecar.evaluation.peakWindowMinutes}, default 60) of {@code settings}.
	 */
	public static List<StationEvaluation> evaluate(List<StationMeasures> measures, CablecarSpecification spec,
			AnalysisSettings settings) {
		return measures.stream().map(m -> evaluate(m, spec, settings)).toList();
	}

	/**
	 * Results of one facility.
	 *
	 * @param gradeShares shares of the day's waits per grade, from {@code entriesByGrade}
	 * @param peakHourGradeShares shares of the peak window's waits per grade (the peak hour with the default window)
	 * @param nominalMu nominal capacity 60 · capacity / headway, persons per minute
	 * @param achievedPeakMu largest number of boardings started in one minute
	 * @param seatUtilisation mean occupancy at departure divided by the capacity
	 * @param queueAtPeakHourEnd queue at the end of the last peak-hour minute
	 * @param drainMinutesAfterPeakHour minutes from that minute to the first minute with an empty queue, empty if the
	 *            queue never empties
	 */
	public record StationEvaluation(StationMeasures measures, double meanWait, double medianWait, double p95Wait,
			double maxWait, double[] gradeShares, int peakHourStartMinute, double[] peakHourGradeShares,
			int waitsAtLeast20Min, double requiredAreaSquareMeters, OptionalDouble areaPerPersonAtPeak,
			Optional<Grade> areaGrade, double nominalMu, int achievedPeakMu, double seatUtilisation,
			int queueAtPeakHourEnd, OptionalInt drainMinutesAfterPeakHour) {
	}

	private static StationEvaluation evaluate(StationMeasures m, CablecarSpecification spec, AnalysisSettings settings) {
		int window = settings.peakWindowMinutes();
		for (MinuteStats ms : m.minutes()) {
			if (ms.entriesByGrade().length != GRADES) {
				throw new IllegalArgumentException("minute " + ms.minute() + " of station '" + m.stationId()
						+ "' has " + ms.entriesByGrade().length + " grade counts, expected " + GRADES);
			}
		}
		Line line = lineOf(spec, m.routeId());
		Route route = line.routes().stream().filter(r -> r.id().equals(m.routeId())).findFirst()
				.orElseThrow(() -> new NoSuchElementException("unknown route '" + m.routeId() + "'"));
		RouteStop stop = route.stops().stream().filter(s -> s.stationId().equals(m.stationId())).findFirst()
				.orElseThrow(() -> new NoSuchElementException(
						"route '" + m.routeId() + "' has no stop at station '" + m.stationId() + "'"));
		int capacity = spec.cabinType(line.cabinTypeId()).capacity();

		List<Double> sortedWaits = m.waits().stream().sorted().toList();
		List<MinuteStats> minutes = m.minutes().stream().sorted(Comparator.comparingInt(MinuteStats::minute)).toList();

		int peakStart = peakHourStart(minutes, window);
		List<MinuteStats> peak = minutes.stream()
				.filter(ms -> ms.minute() >= peakStart && ms.minute() < peakStart + window).toList();

		OptionalDouble areaPerPerson = OptionalDouble.empty();
		Optional<Grade> areaGrade = Optional.empty();
		if (stop.waitingAreaSquareMeters().isPresent() && m.maxInside() > 0) {
			// the people outside do not stand on the area (§10.3)
			areaPerPerson = OptionalDouble.of(stop.waitingAreaSquareMeters().getAsDouble() / m.maxInside());
			areaGrade = Optional.of(FlesserLevelOfService.areaPerPerson(settings, areaPerPerson.getAsDouble()));
		}

		MinuteStats lastPeakMinute = peak.isEmpty() ? null : peak.get(peak.size() - 1);
		int queueAtPeakHourEnd = lastPeakMinute == null ? 0 : lastPeakMinute.waitingAtEnd();

		return new StationEvaluation(m,
				mean(sortedWaits), percentile(sortedWaits, 50), percentile(sortedWaits, 95),
				maxWait(sortedWaits, m.censoredMinimumWaits()),
				gradeShares(minutes), peakStart, gradeShares(peak),
				minutes.stream().mapToInt(MinuteStats::waitsAtLeast20Min).sum(),
				FlesserLevelOfService.requiredAreaSquareMeters(settings, m.maxWaiting()),
				areaPerPerson, areaGrade,
				60.0 * capacity / route.headwaySeconds(),
				minutes.stream().mapToInt(MinuteStats::servicesStarted).max().orElse(0),
				m.meanOccupancyAtDeparture() / capacity,
				queueAtPeakHourEnd,
				drainMinutes(minutes, lastPeakMinute));
	}

	private static Line lineOf(CablecarSpecification spec, String routeId) {
		return spec.lines().stream().filter(l -> l.routes().stream().anyMatch(r -> r.id().equals(routeId)))
				.findFirst().orElseThrow(() -> new NoSuchElementException("unknown route '" + routeId + "'"));
	}

	/**
	 * Nearest rank: the element at index ceil(percent · n / 100) − 1 of the sorted values, computed in integers.
	 * {@code NaN} if there are none.
	 */
	static double percentile(List<Double> sorted, int percent) {
		if (sorted.isEmpty()) {
			return Double.NaN;
		}
		int rank = (int) (((long) percent * sorted.size() + 99) / 100);
		return sorted.get(Math.max(0, rank - 1));
	}

	/** Longest wait, censored minimum waits included (K8); {@code NaN} if there are none at all. */
	static double maxWait(List<Double> sortedWaits, List<Double> censoredMinimumWaits) {
		double max = sortedWaits.isEmpty() ? Double.NaN : sortedWaits.get(sortedWaits.size() - 1);
		for (double c : censoredMinimumWaits) {
			if (Double.isNaN(max) || c > max) {
				max = c;
			}
		}
		return max;
	}

	static double mean(List<Double> values) {
		return values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
	}

	/** Shares of the entries per grade over the given minutes, {@code NaN} if there are no entries. */
	private static double[] gradeShares(List<MinuteStats> minutes) {
		long[] counts = new long[GRADES];
		for (MinuteStats ms : minutes) {
			for (int g = 0; g < GRADES; g++) {
				counts[g] += ms.entriesByGrade()[g];
			}
		}
		long total = 0;
		for (long c : counts) {
			total += c;
		}
		double[] shares = new double[GRADES];
		for (int g = 0; g < GRADES; g++) {
			shares[g] = total == 0 ? Double.NaN : (double) counts[g] / total;
		}
		return shares;
	}

	/**
	 * First minute of the window of {@code window} minutes with the most queue entries. Only windows that start at a minute present in
	 * the list are considered; ties go to the earliest window. {@code minutes} must be sorted by minute.
	 */
	private static int peakHourStart(List<MinuteStats> minutes, int window) {
		int best = 0;
		long bestSum = -1;
		for (MinuteStats candidate : minutes) {
			int start = candidate.minute();
			long sum = 0;
			for (MinuteStats ms : minutes) {
				if (ms.minute() >= start && ms.minute() < start + window) {
					sum += ms.queueEntries();
				}
			}
			if (sum > bestSum) {
				bestSum = sum;
				best = start;
			}
		}
		return best;
	}

	/**
	 * Minutes from the last peak-hour minute to the first minute, at or after it, that ends with an empty queue. Empty
	 * if there is no such minute.
	 */
	private static OptionalInt drainMinutes(List<MinuteStats> minutes, MinuteStats lastPeakMinute) {
		if (lastPeakMinute == null) {
			return OptionalInt.empty();
		}
		for (MinuteStats ms : minutes) {
			if (ms.minute() >= lastPeakMinute.minute() && ms.waitingAtEnd() == 0) {
				return OptionalInt.of(ms.minute() - lastPeakMinute.minute());
			}
		}
		return OptionalInt.empty();
	}
}
