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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVPrinter;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRowSink;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.StationMeasures.MinuteStats;

/**
 * Writes the analysis files (§7.5): cells separated by {@code global.defaultDelimiter}, times in seconds, unknown
 * values as empty cells. The columns are documented in docs/analysis.md. A {@code .gz} file name compresses the file.
 */
public final class CablecarReportWriter {

	public static final String STATIONS_FILE = "cablecar_stations.csv";
	public static final String QUEUE_PER_MINUTE_FILE = "cablecar_queue_per_minute.csv";
	public static final String PASSENGERS_FILE = "cablecar_passengers.csv.gz";

	static final String[] STATION_COLUMNS = { "station", "route", "stopFacility", "boardings", "alightings",
			"waitMean", "waitMedian", "waitP95", "waitMax", "untilBoardedMean", "untilDepartureMean", "maxWaiting",
			"peakHourStart", "losA", "losB", "losC", "losD", "losE", "losF", "peakLosA", "peakLosB", "peakLosC",
			"peakLosD", "peakLosE", "peakLosF", "waitsAtLeast20Min", "longTrips", "openTrips", "requiredArea",
			"areaPerPersonAtPeak", "areaLos", "nominalMu", "achievedPeakMu", "seatUtilisation",
			"cabinsLeftWithFreeSeatsWhileWaiting", "closedBySharingLimit", "meanOccupancyAtDeparture",
			"queueAtPeakHourEnd", "drainMinutes", "censored", "maxOutside", "walkIns", "outsideWaitMean",
			"outsideWaitMax", "lateArrivalAgents", "freeSeatStopsWithWaiting" };

	static final String[] MINUTE_COLUMNS = { "station", "route", "minute", "queueEntries", "servicesStarted", "rho",
			"meanWaiting", "maxWaiting", "waitingAtEnd", "meanInService", "meanWait", "maxWait", "waitsAtLeast20Min",
			"losA", "losB", "losC", "losD", "losE", "losF", "waitingInside", "waitingOutside" };

	static final String[] PASSENGER_COLUMNS = { "person", "station", "route", "stopFacility", "vehicle", "queueEntry",
			"serviceStart", "serviceEnd", "boarded", "cabinDeparture", "wait", "tripDuration", "los", "state", "censored",
			"scheduledBoardingClose", "afterBoardingClose" };

	private CablecarReportWriter() {
	}

	/** One row per station and direction. */
	public static void writeStations(List<StationEvaluation> evaluations, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, STATION_COLUMNS)) {
			for (StationEvaluation e : evaluations) {
				StationMeasures m = e.measures();
				List<Object> row = new ArrayList<>();
				row.add(m.stationId());
				row.add(m.routeId());
				row.add(m.facilityId());
				row.add(m.boardings());
				row.add(m.alightings());
				row.add(Csv.number(e.meanWait()));
				row.add(Csv.number(e.medianWait()));
				row.add(Csv.number(e.p95Wait()));
				row.add(Csv.number(e.maxWait()));
				row.add(Csv.number(mean(m.waitsUntilBoarded())));
				row.add(Csv.number(mean(m.waitsUntilDeparture())));
				row.add(m.maxWaiting());
				// a facility without minutes (it only alights) has no queue, hence no peak hour
				boolean hasQueue = !m.minutes().isEmpty();
				row.add(hasQueue ? e.peakHourStartMinute() : "");
				for (double share : e.gradeShares()) {
					row.add(Csv.number(share));
				}
				for (double share : e.peakHourGradeShares()) {
					row.add(hasQueue ? Csv.number(share) : "");
				}
				row.add(e.waitsAtLeast20Min());
				row.add(m.waitsOfLongTrips());
				row.add(m.waitsOfOpenTrips());
				row.add(Csv.number(e.requiredAreaSquareMeters()));
				row.add(e.areaPerPersonAtPeak().isPresent() ? Csv.number(e.areaPerPersonAtPeak().getAsDouble()) : "");
				row.add(e.areaGrade().map(Enum::name).orElse(""));
				row.add(Csv.number(e.nominalMu()));
				row.add(e.achievedPeakMu());
				row.add(Csv.number(e.seatUtilisation()));
				row.add(m.cabinsLeftWithFreeSeatsWhileWaiting());
				row.add(m.closedBySharingLimit());
				row.add(Csv.number(m.meanOccupancyAtDeparture()));
				row.add(hasQueue ? e.queueAtPeakHourEnd() : "");
				row.add(hasQueue && e.drainMinutesAfterPeakHour().isPresent() ? e.drainMinutesAfterPeakHour().getAsInt() : "");
				row.add(m.censoredMinimumWaits().size());
				row.add(m.maxOutside());
				row.add(m.walkIns());
				row.add(Csv.number(mean(m.outsideWaits())));
				row.add(Csv.number(m.outsideWaits().stream().mapToDouble(Double::doubleValue).max().orElse(Double.NaN)));
				row.add(m.lateArrivalAgents().size());
				row.add(m.freeSeatStopsWithWaiting());
				out.printRecord(row);
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * One row per station, direction and minute; {@code rho} is the queue entries divided by the nominal μ, empty if
	 * the nominal μ is not positive.
	 */
	public static void writeQueuePerMinute(List<StationEvaluation> evaluations, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, MINUTE_COLUMNS)) {
			for (StationEvaluation e : evaluations) {
				StationMeasures m = e.measures();
				for (MinuteStats ms : m.minutes()) {
					List<Object> row = new ArrayList<>();
					row.add(m.stationId());
					row.add(m.routeId());
					row.add(ms.minute());
					row.add(ms.queueEntries());
					row.add(ms.servicesStarted());
					row.add(e.nominalMu() > 0 ? Csv.number(ms.queueEntries() / e.nominalMu()) : "");
					row.add(Csv.number(ms.meanWaiting()));
					row.add(ms.maxWaiting());
					row.add(ms.waitingAtEnd());
					row.add(Csv.number(ms.meanInService()));
					row.add(Csv.number(ms.meanWaitOfEntries()));
					row.add(Csv.number(ms.maxWaitOfEntries()));
					row.add(ms.waitsAtLeast20Min());
					for (int count : ms.entriesByGrade()) {
						row.add(count);
					}
					row.add(Csv.number(ms.waitingInside()));
					row.add(Csv.number(ms.waitingOutside()));
					out.printRecord(row);
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** Opens the passengers file; each row is written as it arrives. Close it after the iteration. */
	public static PassengerFile openPassengers(String file, String delimiter) {
		try {
			return new PassengerFile(Csv.printer(file, delimiter, PASSENGER_COLUMNS));
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** A sink that writes {@link PassengerRow}s to {@code cablecar_passengers.csv.gz}. */
	public static final class PassengerFile implements PassengerRowSink, AutoCloseable {

		private final CSVPrinter out;

		private PassengerFile(CSVPrinter out) {
			this.out = out;
		}

		@Override
		public void accept(PassengerRow r) {
			try {
				out.printRecord(r.person(), r.station(), r.route(), r.stopFacility(), r.vehicle() == null ? "" : r.vehicle(),
						Csv.number(r.queueEntry()), Csv.number(r.serviceStart()), Csv.number(r.serviceEnd()), Csv.number(r.boarded()),
						Csv.number(r.cabinDeparture()), Csv.number(r.waitTime()), Csv.number(r.tripDuration()),
						r.los() == null ? "" : r.los(), r.state().name(), r.censored(), Csv.number(r.scheduledBoardingClose()), r.afterBoardingClose());
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}

		@Override
		public void close() {
			try {
				out.close();
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}
	}

	private static double mean(List<Double> values) {
		return values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
	}
}
