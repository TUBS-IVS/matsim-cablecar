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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.RouteOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.LineRides;
import org.matsim.contrib.cablecar.costs.CostModel.LineCosts;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.FlesserLevelOfService.Grade;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * The KPIs of one iteration per cable car line and per stop facility. A pure calculator: it combines the station
 * evaluations of the events analysis with the results of the ride and the operation analysis. Every ratio with a zero
 * denominator is {@code NaN}.
 */
public final class CablecarKpis {

	private static final int GRADES = Grade.values().length;
	private static final List<String> FIRST_MODES = List.of("cablecar", "pt", "car", "walk");
	private static final String UNKNOWN = "unknown";

	/** cablecar, pt, car, walk, then other modes alphabetically, unknown last. */
	public static final Comparator<String> MODE_ORDER = Comparator.<String>comparingInt(CablecarKpis::modeRank)
			.thenComparing(Comparator.naturalOrder());

	private CablecarKpis() {
	}

	private static int modeRank(String mode) {
		int i = FIRST_MODES.indexOf(mode);
		if (i >= 0) {
			return i;
		}
		return UNKNOWN.equals(mode) ? FIRST_MODES.size() + 1 : FIRST_MODES.size();
	}

	/**
	 * As below, without costs: {@code costPerDay} and {@code kWh} of every line are {@code NaN}, which the stats file writes as
	 * empty cells.
	 */
	public static IterationKpis compute(int iteration, CablecarSpecification spec, List<StationEvaluation> evaluations,
			CablecarRideAnalysis.Result rides, CablecarOperationAnalysis.Result operation) {
		return compute(iteration, spec, evaluations, rides, operation, Map.of());
	}

	/**
	 * One {@link LineStats} per line of the specification and one {@link StationStats} per evaluation.
	 *
	 * @param costs the costs of the cable car lines by specification line id; a line without an entry has {@code NaN}
	 */
	public static IterationKpis compute(int iteration, CablecarSpecification spec, List<StationEvaluation> evaluations,
			CablecarRideAnalysis.Result rides, CablecarOperationAnalysis.Result operation, Map<String, LineCosts> costs) {
		Map<String, LineRides> ridesByLine = rides.lines().stream()
				.collect(Collectors.toMap(LineRides::lineId, r -> r, (a, b) -> a));
		Map<Id<TransitStopFacility>, FacilityRides> ridesByFacility = new HashMap<>();
		for (FacilityRides f : rides.facilities()) {
			ridesByFacility.putIfAbsent(f.facilityId(), f);
		}

		List<LineStats> lines = new ArrayList<>();
		for (Line line : spec.lines()) {
			Set<String> routeIds = line.routes().stream().map(Route::id).collect(Collectors.toSet());
			List<StationEvaluation> own = evaluations.stream()
					.filter(e -> routeIds.contains(e.measures().routeId())).toList();
			List<RouteOperation> routes = operation.routes().stream().filter(r -> r.lineId().equals(line.id()))
					.toList();
			List<SectionHour> sections = operation.sectionHours().stream()
					.filter(s -> s.lineId().equals(line.id())).toList();
			lines.add(line(iteration, line, own, ridesByLine.get(line.id()), rides.ptTrips(), routes, sections, costs.get(line.id())));
		}

		List<StationStats> stations = new ArrayList<>();
		for (StationEvaluation e : evaluations) {
			stations.add(station(iteration, spec, e, ridesByFacility.get(e.measures().facilityId())));
		}
		return new IterationKpis(iteration, List.copyOf(lines), List.copyOf(stations));
	}

	private static LineStats line(int iteration, Line line, List<StationEvaluation> own, LineRides lineRides,
			int ptTrips, List<RouteOperation> routes, List<SectionHour> sections, LineCosts lineCosts) {
		int boardings = 0;
		int waitsAtLeast20 = 0;
		int maxQueue = 0;
		int maxOutside = 0;
		int cabinsLeft = 0;
		int censored = 0;
		Optional<Grade> worstArea = Optional.empty();
		List<Double> waits = new ArrayList<>();
		List<Double> censoredWaits = new ArrayList<>();
		long[] counts = new long[GRADES];
		for (StationEvaluation e : own) {
			StationMeasures m = e.measures();
			boardings += m.boardings();
			waitsAtLeast20 += e.waitsAtLeast20Min();
			maxQueue = Math.max(maxQueue, m.maxWaiting());
			maxOutside = Math.max(maxOutside, m.maxOutside());
			cabinsLeft += m.cabinsLeftWithFreeSeatsWhileWaiting();
			censored += m.censoredMinimumWaits().size();
			waits.addAll(m.waits());
			censoredWaits.addAll(m.censoredMinimumWaits());
			for (MinuteStats ms : m.minutes()) {
				for (int g = 0; g < GRADES; g++) {
					counts[g] += ms.entriesByGrade()[g];
				}
			}
			if (e.areaGrade().isPresent()
					&& (worstArea.isEmpty() || e.areaGrade().get().ordinal() > worstArea.get().ordinal())) {
				worstArea = e.areaGrade();
			}
		}
		List<Double> sorted = waits.stream().sorted().toList();

		int cabinRuns = 0;
		double cabinKm = 0;
		double cabinHours = 0;
		double seatKm = 0;
		for (RouteOperation r : routes) {
			cabinRuns += r.cabinRuns();
			cabinKm += r.cabinKm();
			cabinHours += r.cabinHours();
			seatKm += r.cabinKm() * r.capacity();
		}

		double passengerKm = lineRides == null ? 0.0 : lineRides.passengerKm();
		double transferShare = lineRides == null ? Double.NaN : ratio(lineRides.ridesWithTransfer(), lineRides.rides());
		double ptTripShare = lineRides == null ? Double.NaN : ratio(lineRides.agentCablecarTrips(), ptTrips);
		Map<String, Integer> modes = lineRides == null ? Map.of() : lineRides.tripsByModeBefore();

		SectionHour peak = null;
		for (SectionHour s : sections) {
			if (s.capacity() <= 0) {
				continue;
			}
			if (peak == null) {
				peak = s;
				continue;
			}
			double load = (double) s.passengers() / s.capacity();
			double best = (double) peak.passengers() / peak.capacity();
			if (load > best || (load == best && s.hour() < peak.hour())) {
				peak = s;
			}
		}

		// a line nobody rides in has no busiest section-hour to name; its peak load stays 0
		boolean named = peak != null && peak.passengers() > 0;
		return new LineStats(iteration, line.id(), boardings, passengerKm, transferShare, ptTripShare,
				CablecarEvaluator.mean(sorted), CablecarEvaluator.percentile(sorted, 50),
				CablecarEvaluator.percentile(sorted, 95), CablecarEvaluator.maxWait(sorted, censoredWaits),
				shares(counts), waitsAtLeast20, maxQueue, worstArea, cabinRuns, cabinKm, cabinHours, seatKm,
				ratio(passengerKm, seatKm), peak == null ? Double.NaN : (double) peak.passengers() / peak.capacity(),
				named ? peak.routeId() : "", named ? peak.sectionId() : "",
				named ? OptionalInt.of(peak.hour()) : OptionalInt.empty(), cabinsLeft, censored,
				Map.copyOf(modes), maxOutside, lineCosts == null ? Double.NaN : lineCosts.total(),
				lineCosts == null ? Double.NaN : lineCosts.kWh());
	}

	private static StationStats station(int iteration, CablecarSpecification spec, StationEvaluation e,
			FacilityRides rides) {
		StationMeasures m = e.measures();
		// a facility without rides counts as zeros, so its share is NaN
		double transferShare = rides == null ? Double.NaN
				: ratio(rides.boardingsWithTransitAccess() + rides.alightingsWithTransitEgress(),
						rides.boardings() + rides.alightings());
		String lineId = spec.lines().stream().filter(l -> l.routes().stream().anyMatch(r -> r.id().equals(m.routeId())))
				.map(Line::id).findFirst().orElse("");
		return new StationStats(iteration, lineId, m.routeId(), m.stationId(), m.facilityId(), m.boardings(),
				m.alightings(), transferShare, e.meanWait(), e.medianWait(), e.p95Wait(), e.maxWait(),
				e.gradeShares(), m.maxWaiting(), e.areaGrade(), m.censoredMinimumWaits().size());
	}

	private static double ratio(double numerator, double denominator) {
		return denominator == 0 ? Double.NaN : numerator / denominator;
	}

	private static double[] shares(long[] counts) {
		long total = 0;
		for (long c : counts) {
			total += c;
		}
		double[] shares = new double[counts.length];
		for (int g = 0; g < counts.length; g++) {
			shares[g] = total == 0 ? Double.NaN : (double) counts[g] / total;
		}
		return shares;
	}

	/** The KPIs of one iteration, lines in specification order and stations in evaluation order. */
	public record IterationKpis(int iteration, List<LineStats> lines, List<StationStats> stations) {
	}

	/**
	 * The KPIs of one line.
	 *
	 * @param rides sum of the boardings of the line's facilities
	 * @param peakRoute route of the busiest section hour, empty if the line has no section hours
	 * @param peakSection section of the busiest section hour, empty if the line has no section hours
	 * @param peakHour clock hour of the busiest section hour
	 * @param censored waits that are only known as a minimum
	 * @param maxOutside the largest number waiting outside a full waiting area at one station, 0 without a limit
	 * @param costPerDay the total cost of the line and day (design section 12), {@code NaN} without a cost analysis
	 * @param kWh the electric energy of the line and day, signed, {@code NaN} without a cost analysis
	 */
	public record LineStats(int iteration, String lineId, int rides, double passengerKm, double transferShare,
			double ptTripShare, double waitMean, double waitMedian, double waitP95, double waitMax, double[] losShares,
			int waitsAtLeast20Min, int maxQueue, Optional<Grade> worstAreaLos, int cabinRuns, double cabinKm,
			double cabinHours, double seatKm, double loadFactor, double peakSectionLoad, String peakRoute,
			String peakSection, OptionalInt peakHour, int cabinsLeftWithFreeSeatsWhileWaiting, int censored,
			Map<String, Integer> tripsByModeBefore, int maxOutside, double costPerDay, double kWh) {

		/** For tests only: a line without costs. */
		public LineStats(int iteration, String lineId, int rides, double passengerKm, double transferShare,
				double ptTripShare, double waitMean, double waitMedian, double waitP95, double waitMax, double[] losShares,
				int waitsAtLeast20Min, int maxQueue, Optional<Grade> worstAreaLos, int cabinRuns, double cabinKm,
				double cabinHours, double seatKm, double loadFactor, double peakSectionLoad, String peakRoute,
				String peakSection, OptionalInt peakHour, int cabinsLeftWithFreeSeatsWhileWaiting, int censored,
				Map<String, Integer> tripsByModeBefore, int maxOutside) {
			this(iteration, lineId, rides, passengerKm, transferShare, ptTripShare, waitMean, waitMedian, waitP95, waitMax,
					losShares, waitsAtLeast20Min, maxQueue, worstAreaLos, cabinRuns, cabinKm, cabinHours, seatKm, loadFactor,
					peakSectionLoad, peakRoute, peakSection, peakHour, cabinsLeftWithFreeSeatsWhileWaiting, censored,
					tripsByModeBefore, maxOutside, Double.NaN, Double.NaN);
		}

		/** For tests only: a line without a waiting area limit, nobody waits outside, and without costs. */
		public LineStats(int iteration, String lineId, int rides, double passengerKm, double transferShare,
				double ptTripShare, double waitMean, double waitMedian, double waitP95, double waitMax, double[] losShares,
				int waitsAtLeast20Min, int maxQueue, Optional<Grade> worstAreaLos, int cabinRuns, double cabinKm,
				double cabinHours, double seatKm, double loadFactor, double peakSectionLoad, String peakRoute,
				String peakSection, OptionalInt peakHour, int cabinsLeftWithFreeSeatsWhileWaiting, int censored,
				Map<String, Integer> tripsByModeBefore) {
			this(iteration, lineId, rides, passengerKm, transferShare, ptTripShare, waitMean, waitMedian, waitP95, waitMax,
					losShares, waitsAtLeast20Min, maxQueue, worstAreaLos, cabinRuns, cabinKm, cabinHours, seatKm, loadFactor,
					peakSectionLoad, peakRoute, peakSection, peakHour, cabinsLeftWithFreeSeatsWhileWaiting, censored,
					tripsByModeBefore, 0, Double.NaN, Double.NaN);
		}
	}

	/** The KPIs of one stop facility, that is one station and direction. */
	public record StationStats(int iteration, String lineId, String routeId, String stationId,
			Id<TransitStopFacility> facilityId, int boardings, int alightings, double transferShare, double waitMean,
			double waitMedian, double waitP95, double waitMax, double[] losShares, int maxQueue, Optional<Grade> areaLos,
			int censored) {
	}
}
