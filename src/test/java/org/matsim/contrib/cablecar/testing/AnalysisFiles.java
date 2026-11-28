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

package org.matsim.contrib.cablecar.testing;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.OptionalInt;
import java.util.function.Function;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State;
import org.matsim.core.utils.io.IOUtils;

/**
 * Reads the analysis files of an iteration: {@code cablecar_passengers.csv.gz}, {@code cablecar_stations.csv} and
 * {@code cablecar_queue_per_minute.csv}. Empty cells become {@code NaN}, {@code null} or an empty optional.
 */
public final class AnalysisFiles {

	private AnalysisFiles() {
	}

	/** One row of {@code cablecar_stations.csv}; every column by name. */
	public record StationRow(String station, String route, String stopFacility, int boardings, int alightings,
			double waitMean, double waitMedian, double waitP95, double waitMax, double untilBoardedMean,
			double untilDepartureMean, int maxWaiting, OptionalInt peakHourStart, double losA, double losB, double losC,
			double losD, double losE, double losF, double peakLosA, double peakLosB, double peakLosC, double peakLosD,
			double peakLosE, double peakLosF, int waitsAtLeast20Min, int longTrips, int openTrips,
			double requiredArea, double areaPerPersonAtPeak, String areaLos, double nominalMu, int achievedPeakMu,
			double seatUtilisation, int cabinsLeftWithFreeSeatsWhileWaiting, int closedBySharingLimit,
			double meanOccupancyAtDeparture, OptionalInt queueAtPeakHourEnd, OptionalInt drainMinutes, int censored,
			int lateArrivalAgents, int freeSeatStopsWithWaiting) {
	}

	/** One row of {@code cablecar_queue_per_minute.csv}; every column by name. The LOS columns are counts. */
	public record MinuteRow(String station, String route, int minute, int queueEntries, int servicesStarted,
			double rho, double meanWaiting, int maxWaiting, int waitingAtEnd, double meanInService, double meanWait,
			double maxWait, int waitsAtLeast20Min, int losA, int losB, int losC, int losD, int losE, int losF) {
	}

	public static List<PassengerRow> readPassengers(String file) {
		return read(file, r -> new PassengerRow(r.get("person"), r.get("station"), r.get("route"),
				r.get("stopFacility"), string(r, "vehicle"), dbl(r, "queueEntry"), dbl(r, "serviceStart"),
				dbl(r, "serviceEnd"), dbl(r, "boarded"), dbl(r, "cabinDeparture"), dbl(r, "wait"),
				dbl(r, "tripDuration"), string(r, "los"), State.valueOf(r.get("state")), dbl(r, "scheduledBoardingClose")));
	}

	/** The values of one column of the passengers file, by its header name. */
	public static List<String> readPassengerColumn(String file, String column) {
		return read(file, r -> r.get(column));
	}

	public static List<StationRow> readStations(String file) {
		return read(file, r -> new StationRow(r.get("station"), r.get("route"), r.get("stopFacility"),
				integer(r, "boardings"), integer(r, "alightings"), dbl(r, "waitMean"), dbl(r, "waitMedian"),
				dbl(r, "waitP95"), dbl(r, "waitMax"), dbl(r, "untilBoardedMean"), dbl(r, "untilDepartureMean"),
				integer(r, "maxWaiting"), optionalInt(r, "peakHourStart"), dbl(r, "losA"), dbl(r, "losB"),
				dbl(r, "losC"), dbl(r, "losD"), dbl(r, "losE"), dbl(r, "losF"), dbl(r, "peakLosA"),
				dbl(r, "peakLosB"), dbl(r, "peakLosC"), dbl(r, "peakLosD"), dbl(r, "peakLosE"), dbl(r, "peakLosF"),
				integer(r, "waitsAtLeast20Min"), integer(r, "longTrips"), integer(r, "openTrips"),
				dbl(r, "requiredArea"), dbl(r, "areaPerPersonAtPeak"), string(r, "areaLos"), dbl(r, "nominalMu"),
				integer(r, "achievedPeakMu"), dbl(r, "seatUtilisation"),
				integer(r, "cabinsLeftWithFreeSeatsWhileWaiting"), integer(r, "closedBySharingLimit"),
				dbl(r, "meanOccupancyAtDeparture"), optionalInt(r, "queueAtPeakHourEnd"),
				optionalInt(r, "drainMinutes"),
				integer(r, "censored"), integer(r, "lateArrivalAgents"), integer(r, "freeSeatStopsWithWaiting")));
	}

	public static List<MinuteRow> readMinutes(String file) {
		return read(file, r -> new MinuteRow(r.get("station"), r.get("route"), integer(r, "minute"),
				integer(r, "queueEntries"), integer(r, "servicesStarted"), dbl(r, "rho"), dbl(r, "meanWaiting"),
				integer(r, "maxWaiting"), integer(r, "waitingAtEnd"), dbl(r, "meanInService"), dbl(r, "meanWait"),
				dbl(r, "maxWait"), integer(r, "waitsAtLeast20Min"), integer(r, "losA"), integer(r, "losB"),
				integer(r, "losC"), integer(r, "losD"), integer(r, "losE"), integer(r, "losF")));
	}

	/**
	 * The row of a station and route in {@code cablecar_stations.csv}. Tests pass the file of an iteration, for example
	 * with a helper like
	 *
	 * <pre>{@code
	 * String iterationFile(String run, int it, String name) {
	 * 	return utils.getOutputDirectory() + run + "/ITERS/it." + it + "/" + it + "." + name;
	 * }
	 * StationRow a = stationsRow(iterationFile("t1", 0, "cablecar_stations.csv"), "A", "AB");
	 * MinuteRow m = minuteRow(iterationFile("t1", 0, "cablecar_queue_per_minute.csv"), "A", "AB", 0);
	 * }</pre>
	 */
	public static StationRow stationsRow(String file, String station, String route) {
		return readStations(file).stream().filter(r -> r.station().equals(station) && r.route().equals(route))
				.findFirst().orElseThrow(() -> new NoSuchElementException("no row " + station + "/" + route + " in " + file));
	}

	/** The row of a station, route and minute in {@code cablecar_queue_per_minute.csv}. */
	public static MinuteRow minuteRow(String file, String station, String route, int minute) {
		return readMinutes(file).stream()
				.filter(r -> r.station().equals(station) && r.route().equals(route) && r.minute() == minute).findFirst()
				.orElseThrow(() -> new NoSuchElementException(
						"no row " + station + "/" + route + "/" + minute + " in " + file));
	}

	private static <T> List<T> read(String file, Function<CSVRecord, T> mapper) {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(';').setHeader().setSkipHeaderRecord(true).get();
		try (BufferedReader reader = IOUtils.getBufferedReader(file);
				CSVParser parser = CSVParser.parse(reader, format)) {
			return parser.stream().map(mapper).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static double dbl(CSVRecord r, String column) {
		String value = r.get(column);
		return value.isEmpty() ? Double.NaN : Double.parseDouble(value);
	}

	private static int integer(CSVRecord r, String column) {
		return Integer.parseInt(r.get(column));
	}

	private static OptionalInt optionalInt(CSVRecord r, String column) {
		String value = r.get(column);
		return value.isEmpty() ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(value));
	}

	private static String string(CSVRecord r, String column) {
		String value = r.get(column);
		return value.isEmpty() ? null : value;
	}
}
