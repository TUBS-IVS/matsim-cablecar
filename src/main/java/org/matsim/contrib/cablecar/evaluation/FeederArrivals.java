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
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.TransportMode;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRowSink;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.Feeder;
import org.matsim.contrib.cablecar.analysis.FeederStops;
import org.matsim.contrib.cablecar.analysis.FeederStops.BoardingStop;
import org.matsim.contrib.cablecar.analysis.FeederStops.FeederStop;
import org.matsim.contrib.cablecar.analysis.FeederVisitAnalysis.Visit;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * The queue entries of every boarding stop matched to the pt visits at its feeder stops (stop chart design sections 5
 * and 9): the rows of {@code cablecar_feeder_arrivals.csv} and the data of the stop charts. Build one per iteration.
 *
 * <p>The persons transferring from a visit to a boarding stop are that stop's queue entries, boarded or not, whose
 * transit feeder is the visit's vehicle and who left it within the visit (arrival to departure, both inclusive; from the
 * arrival on for an open visit). Each leave goes to one visit at most: of the vehicle's visits at the stop's feeder stops
 * with the latest arrival at or before it, one that holds the leave. So a vehicle that departs one feeder stop and
 * arrives at the next in the same second counts a person leaving in that second once, at the later visit. A visit at a
 * stop that feeds two boarding stops is counted for each with its own entries. {@link #finish} logs how many
 * transit-fed entries matched no visit.
 *
 * <p>The shown lines of a boarding stop are the lines visiting its feeder stops, by number of visits, most first, then
 * line id; after {@link #MAX_NAMED_LINES} they fold into {@link StopDay#OTHER_LINES}, as does a feeder line without a
 * visit there. Alightings are scaled by 1 / sample size and not rounded; the transferring persons are counted from the
 * passenger rows, companions included.
 *
 * <p>{@link #accept} only keeps the row; the feeder function is applied in {@link #finish}, once per kept row of a
 * boarding stop. In a live run the rows come from one event handler while {@link CablecarRideAnalysis}, another handler
 * and maybe on another events thread, is still recording the feeders. After the mobsim every feeder is recorded, in every
 * events manager mode.
 */
public final class FeederArrivals implements PassengerRowSink {

	private static final Logger LOG = LogManager.getLogger(FeederArrivals.class);

	/** The lines shown by name per boarding stop; more fold into {@link StopDay#OTHER_LINES}. */
	public static final int MAX_NAMED_LINES = 6;

	private static final Comparator<Located> VISIT_ORDER = Comparator.comparingDouble((Located l) -> l.visit().arrival())
			.thenComparing(l -> l.visit().stop().toString()).thenComparing(l -> l.visit().vehicle().toString());
	/** {@code walk} first, {@code unknown} last, the other modes alphabetically between them. */
	private static final Comparator<String> MODE_ORDER = Comparator.comparingInt(FeederArrivals::modeRank)
			.thenComparing(Comparator.naturalOrder());

	private final FeederStops stops;
	private final Function<PassengerRow, Feeder> feeders;
	/** The accepted rows by stop facility, each in the order of acceptance. */
	private final Map<String, List<PassengerRow>> rowsByFacility = new HashMap<>();

	/**
	 * @param feeders the feeder of a passenger row, {@link Feeder#NONE} if none; applied in {@link #finish}
	 */
	public FeederArrivals(FeederStops stops, Function<PassengerRow, Feeder> feeders) {
		this.stops = Objects.requireNonNull(stops);
		this.feeders = Objects.requireNonNull(feeders);
	}

	@Override
	public void accept(PassengerRow row) {
		rowsByFacility.computeIfAbsent(row.stopFacility(), f -> new ArrayList<>()).add(row);
	}

	/**
	 * Matches the kept rows to the visits.
	 *
	 * @param visits the visits of the iteration, at any stop; those at no feeder stop are ignored
	 * @param sampleSize the share of the population that is simulated; the alightings are divided by it
	 * @return the arrival rows by boarding stop in {@link FeederStops#boardingStops()} order, then by arrival, feeder
	 *         stop id and vehicle id; and one {@link StopDay} per boarding stop in that order
	 */
	public Result finish(List<Visit> visits, double sampleSize) {
		Map<Id<TransitStopFacility>, List<Visit>> visitsByStop = new HashMap<>();
		for (Visit visit : visits) {
			visitsByStop.computeIfAbsent(visit.stop(), s -> new ArrayList<>()).add(visit);
		}
		List<ArrivalRow> rows = new ArrayList<>();
		List<StopDay> days = new ArrayList<>();
		Tally tally = new Tally();
		for (BoardingStop stop : stops.boardingStops()) {
			days.add(day(stop, visitsByStop, sampleSize, rows, tally));
		}
		LOG.info("Feeder arrivals: {} transit-fed queue entries, {} of them without a pt visit at a feeder stop",
				tally.transitFed, tally.unmatched);
		return new Result(List.copyOf(rows), List.copyOf(days));
	}

	/** The day of one boarding stop; adds its arrival rows to {@code rows} and its transit-fed entries to {@code tally}. */
	private StopDay day(BoardingStop stop, Map<Id<TransitStopFacility>, List<Visit>> visitsByStop, double sampleSize,
			List<ArrivalRow> rows, Tally tally) {
		List<Located> located = new ArrayList<>();
		for (FeederStop feederStop : stop.feederStops()) {
			for (Visit visit : visitsByStop.getOrDefault(feederStop.facilityId(), List.of())) {
				if (visit.line().equals(stop.route().transitLineId())) {
					continue; // a facility shared with another line is a feeder stop, but the stop's own line does not feed it
				}
				located.add(new Located(visit, feederStop));
			}
		}
		located.sort(VISIT_ORDER);

		List<String> stripRows = shownLines(located);
		int otherLinesRow = stripRows.indexOf(StopDay.OTHER_LINES);

		Map<Id<Vehicle>, List<Integer>> visitsOfVehicle = new HashMap<>();
		for (int i = 0; i < located.size(); i++) {
			visitsOfVehicle.computeIfAbsent(located.get(i).visit().vehicle(), v -> new ArrayList<>()).add(i);
		}
		List<PassengerRow> passengers = rowsByFacility.getOrDefault(stop.stop().facilityId().toString(), List.of());
		List<Feeder> feederOfEntry = new ArrayList<>(passengers.size());
		int[] transferring = new int[located.size()];
		for (PassengerRow passenger : passengers) {
			Feeder feeder = feeders.apply(passenger);
			feederOfEntry.add(feeder);
			if (feeder.transit()) {
				tally.transitFed++;
				int visit = visitOfLeave(located, visitsOfVehicle.getOrDefault(feeder.vehicle(), List.of()), feeder.left());
				if (visit >= 0) {
					transferring[visit]++;
				} else {
					tally.unmatched++;
				}
			}
		}

		List<StripTick> ticks = new ArrayList<>(located.size());
		for (int i = 0; i < located.size(); i++) {
			Visit visit = located.get(i).visit();
			rows.add(new ArrivalRow(stop.route().lineId(), stop.route().routeId(), stop.stop().stationId(),
					stop.stop().facilityId().toString(), visit.stop().toString(), located.get(i).feederStop().distance(),
					visit.line().toString(), visit.route().toString(), visit.vehicle().toString(), visit.arrival(),
					visit.departure(), visit.alighting() / sampleSize, transferring[i]));
			int row = stripRows.indexOf(visit.line().toString());
			ticks.add(new StripTick(visit.arrival(), row >= 0 ? row : otherLinesRow, transferring[i]));
		}

		List<String> namedLines = stripRows.subList(0, Math.min(stripRows.size(), MAX_NAMED_LINES));
		List<QueueEntry> entries = new ArrayList<>(passengers.size());
		boolean otherLinesEntry = false;
		TreeSet<String> modes = new TreeSet<>(MODE_ORDER);
		for (int i = 0; i < passengers.size(); i++) {
			PassengerRow passenger = passengers.get(i);
			Feeder feeder = feederOfEntry.get(i);
			String origin;
			if (!feeder.transit()) {
				origin = feeder.category();
				modes.add(origin);
			} else if (namedLines.contains(feeder.category())) {
				origin = feeder.category();
			} else {
				origin = StopDay.OTHER_LINES;
				otherLinesEntry = true;
			}
			entries.add(new QueueEntry(passenger.queueEntry(), origin, passenger.serviceStart(),
					passenger.state() == PassengerRow.State.BOARDED, passenger.waitTime()));
		}
		List<String> origins = new ArrayList<>(namedLines);
		if (otherLinesEntry) {
			origins.add(StopDay.OTHER_LINES);
		}
		origins.addAll(modes);
		return new StopDay(stop, stripRows, ticks, origins, entries);
	}

	/** The named lines by number of visits, most first, then line id, and {@link StopDay#OTHER_LINES} if more visited. */
	private static List<String> shownLines(List<Located> located) {
		Map<String, Integer> visitsOfLine = new HashMap<>();
		for (Located l : located) {
			visitsOfLine.merge(l.visit().line().toString(), 1, Integer::sum);
		}
		List<String> lines = new ArrayList<>(visitsOfLine.keySet());
		lines.sort(Comparator.comparingInt((String line) -> visitsOfLine.get(line)).reversed()
				.thenComparing(Comparator.naturalOrder()));
		if (lines.size() <= MAX_NAMED_LINES) {
			return List.copyOf(lines);
		}
		List<String> shown = new ArrayList<>(lines.subList(0, MAX_NAMED_LINES));
		shown.add(StopDay.OTHER_LINES);
		return List.copyOf(shown);
	}

	/**
	 * The visit a leave goes to: of the vehicle's visits with the latest arrival at or before it, the last in visit order
	 * whose departure is not before the leave (an open visit takes every later leave). So a zero-dwell visit that shares
	 * its arrival second with another does not hide it. -1 if there is none, or the leave time is NaN.
	 *
	 * @param visitsOfVehicle the vehicle's indexes into {@code located}, ascending, so by arrival
	 */
	private static int visitOfLeave(List<Located> located, List<Integer> visitsOfVehicle, double left) {
		int k = visitsOfVehicle.size() - 1;
		while (k >= 0 && !(located.get(visitsOfVehicle.get(k)).visit().arrival() <= left)) {
			k--; // arrives after the leave; every visit if the leave time is NaN
		}
		if (k < 0) {
			return -1;
		}
		double latestArrival = located.get(visitsOfVehicle.get(k)).visit().arrival();
		for (; k >= 0; k--) {
			Visit visit = located.get(visitsOfVehicle.get(k)).visit();
			if (visit.arrival() != latestArrival) {
				return -1;
			}
			if (Double.isNaN(visit.departure()) || left <= visit.departure()) {
				return visitsOfVehicle.get(k);
			}
		}
		return -1;
	}

	private static int modeRank(String mode) {
		if (mode.equals(TransportMode.walk)) {
			return 0;
		}
		return mode.equals(CablecarRideAnalysis.UNKNOWN) ? 2 : 1;
	}

	/** A visit at one feeder stop of the boarding stop at hand. */
	private record Located(Visit visit, FeederStop feederStop) {
	}

	/** The queue entries of all boarding stops with a transit feeder, and those whose leave went to no visit. */
	private static final class Tally {
		private int transitFed;
		private int unmatched;
	}

	/** The arrival rows of all boarding stops and one {@link StopDay} per boarding stop, as {@link #finish} orders them. */
	public record Result(List<ArrivalRow> rows, List<StopDay> stops) {
	}

	/** One row of cablecar_feeder_arrivals.csv (§6.2); departure NaN for an open visit; distance unrounded. */
	public record ArrivalRow(String lineId, String routeId, String stationId, String stopFacility, String feederStop,
			double distance, String transitLine, String transitRoute, String vehicle, double arrival, double departure,
			double alighting, int transferring) {
	}

	/** The data of one boarding stop's chart, in boardingStops() order. */
	public record StopDay(BoardingStop stop, List<String> rows, List<StripTick> ticks, List<String> origins,
			List<QueueEntry> entries) {
		public static final String OTHER_LINES = "other lines";

		public StopDay {
			rows = List.copyOf(rows);
			ticks = List.copyOf(ticks);
			origins = List.copyOf(origins);
			entries = List.copyOf(entries);
		}
	}

	/** A visit at a feeder stop of this boarding stop: arrival, strip row (index into rows), persons transferring here. */
	public record StripTick(double arrival, int row, int transferring) {
	}

	/**
	 * A queue entry: its origin (one of origins), service start (NaN if none), whether it boarded, its wait in s
	 * ({@link PassengerRow#waitTime()}; a record component cannot be named {@code wait}, which {@link Object} has).
	 */
	public record QueueEntry(double queueEntry, String origin, double serviceStart, boolean boarded, double waitTime) {
	}
}
