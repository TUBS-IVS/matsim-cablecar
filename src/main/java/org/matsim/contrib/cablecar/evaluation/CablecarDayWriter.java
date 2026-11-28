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
import java.util.HashMap;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import org.apache.commons.csv.CSVPrinter;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.FacilityOperation;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.FacilityRides;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis.OdRides;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals.ArrivalRow;
import org.matsim.contrib.cablecar.evaluation.WaitBins.WaitBin;

/**
 * Writes the one-day detail files of an analysis iteration (§6.2) into the iteration's directory. Cells are separated
 * by the given delimiter; unknown values are empty cells. Boardings, waits and section loads run without gaps over the
 * line's range of bins or hours; a gap gets zero counts.
 */
public final class CablecarDayWriter {

	public static final String BOARDINGS_FILE = "cablecar_boardings.csv";
	public static final String WAITS_FILE = "cablecar_waits.csv";
	public static final String SECTION_LOADS_FILE = "cablecar_section_loads.csv";
	public static final String TRANSFERS_FILE = "cablecar_transfers.csv";
	public static final String OD_FILE = "cablecar_od.csv";
	public static final String OPERATION_FILE = "cablecar_operation.csv";
	public static final String FEEDER_ARRIVALS_FILE = "cablecar_feeder_arrivals.csv";

	static final String[] BOARDINGS_COLUMNS = { "line", "route", "station", "stopFacility", "time", "boardings",
			"alightings" };
	static final String[] WAITS_COLUMNS = { "line", "route", "station", "stopFacility", "time", "queueEntries", "boarded",
			"waitMean", "waitP95", "waitMax", "waitsAtLeast20Min" };
	static final String[] SECTION_LOADS_COLUMNS = { "line", "route", "section", "fromStation", "toStation", "time",
			"passengers", "cabinRuns", "seats", "capacity", "loadRatio" };
	static final String[] TRANSFERS_COLUMNS = { "line", "route", "station", "stopFacility", "side", "category", "rides" };
	static final String[] OD_COLUMNS = { "line", "route", "fromStation", "toStation", "rides", "passengerKm" };
	static final String[] OPERATION_COLUMNS = { "line", "route", "station", "stopFacility", "visits", "full",
			"headDidNotFit", "sharingLimit", "queueEmpty", "terminus", "leftWithFreeSeatsWhileWaiting",
			"meanOccupancyAtDeparture", "walkIn" };
	static final String[] FEEDER_ARRIVALS_COLUMNS = { "line", "route", "station", "stopFacility", "feederStop", "distance",
			"transitLine", "transitRoute", "vehicle", "arrival", "departure", "alighting", "transferring" };
	/** The close reasons of v1, in the column order of {@link #OPERATION_COLUMNS}; later reasons come at the end. */
	private static final List<CloseReason> V1_REASONS = List.of(CloseReason.FULL, CloseReason.HEAD_DID_NOT_FIT,
			CloseReason.SHARING_LIMIT, CloseReason.QUEUE_EMPTY, CloseReason.TERMINUS);

	private static final String ACCESS = "access";
	private static final String EGRESS = "egress";

	private CablecarDayWriter() {
	}

	/**
	 * Writes one row per facility and bin ({@code cablecar.evaluation.binMinutes}, default 15 min) of its line's range, from the line's first to its last non-empty bin.
	 * A bin is non-empty if a facility of the line had boardings or alightings in it.
	 */
	public static void writeBoardings(CablecarRideAnalysis.Result rides, String file, String delimiter,
			AnalysisSettings settings) {
		double binSeconds = settings.binSeconds();
		Map<String, IntSummaryStatistics> rangeByLine = new HashMap<>();
		for (FacilityRides f : rides.facilities()) {
			IntSummaryStatistics range = rangeByLine.computeIfAbsent(f.lineId(), id -> new IntSummaryStatistics());
			for (int bin : binsOf(f.boardingsPerBin(), f.alightingsPerBin())) {
				range.accept(bin);
			}
		}
		try (CSVPrinter out = Csv.printer(file, delimiter, BOARDINGS_COLUMNS)) {
			for (FacilityRides f : rides.facilities()) {
				IntSummaryStatistics range = rangeByLine.get(f.lineId());
				if (range == null || range.getCount() == 0) {
					continue;
				}
				for (int bin = range.getMin(); bin <= range.getMax(); bin++) {
					out.printRecord(f.lineId(), f.routeId(), f.stationId(), f.facilityId().toString(),
							Csv.time(bin * binSeconds), f.boardingsPerBin().getOrDefault(bin, 0),
							f.alightingsPerBin().getOrDefault(bin, 0));
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * Writes one row per bin of queue entry ({@code cablecar.evaluation.binMinutes}) for every facility with a wait bin, from its line's first to its
	 * last wait bin. A gap has zero counts and empty waits.
	 */
	public static void writeWaits(List<WaitBin> bins, String file, String delimiter, AnalysisSettings settings) {
		double binSeconds = settings.binSeconds();
		Map<String, IntSummaryStatistics> rangeByLine = new HashMap<>();
		Map<StopKey, Map<Integer, WaitBin>> binsByStop = new LinkedHashMap<>();
		for (WaitBin b : bins) {
			rangeByLine.computeIfAbsent(b.lineId(), id -> new IntSummaryStatistics()).accept(b.bin());
			binsByStop.computeIfAbsent(new StopKey(b.routeId(), b.stationId()), k -> new TreeMap<>()).put(b.bin(), b);
		}
		try (CSVPrinter out = Csv.printer(file, delimiter, WAITS_COLUMNS)) {
			for (Map.Entry<StopKey, Map<Integer, WaitBin>> stop : binsByStop.entrySet()) {
				Map<Integer, WaitBin> byBin = stop.getValue();
				WaitBin first = byBin.values().iterator().next();
				IntSummaryStatistics range = rangeByLine.get(first.lineId());
				for (int bin = range.getMin(); bin <= range.getMax(); bin++) {
					WaitBin b = byBin.get(bin);
					if (b == null) {
						out.printRecord(first.lineId(), first.routeId(), first.stationId(), first.stopFacility(),
								Csv.time(bin * binSeconds), 0, 0, "", "", "", 0);
					} else {
						out.printRecord(b.lineId(), b.routeId(), b.stationId(), b.stopFacility(),
								Csv.time(bin * binSeconds), b.queueEntries(), b.boarded(),
								Csv.number(b.waitMean()), Csv.number(b.waitP95()), Csv.number(b.waitMax()),
								b.waitsAtLeast20Min());
					}
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * Writes one row per clock hour of the line's range, from its first to its last hour, for every section of a route
	 * that has a section hour. A gap has zero passengers, cabin runs and seats, the route's capacity and a load ratio of 0.
	 */
	public static void writeSectionLoads(CablecarOperationAnalysis.Result operation, String file, String delimiter) {
		Map<String, IntSummaryStatistics> rangeByLine = new HashMap<>();
		Map<SectionKey, Map<Integer, SectionHour>> hoursBySection = new LinkedHashMap<>();
		for (SectionHour h : operation.sectionHours()) {
			rangeByLine.computeIfAbsent(h.lineId(), id -> new IntSummaryStatistics()).accept(h.hour());
			hoursBySection.computeIfAbsent(new SectionKey(h.routeId(), h.sectionId()), k -> new TreeMap<>())
					.put(h.hour(), h);
		}
		try (CSVPrinter out = Csv.printer(file, delimiter, SECTION_LOADS_COLUMNS)) {
			for (Map<Integer, SectionHour> byHour : hoursBySection.values()) {
				SectionHour first = byHour.values().iterator().next();
				IntSummaryStatistics range = rangeByLine.get(first.lineId());
				for (int hour = range.getMin(); hour <= range.getMax(); hour++) {
					SectionHour h = byHour.get(hour);
					String time = Csv.time(hour * 3600.0);
					if (h == null) {
						out.printRecord(first.lineId(), first.routeId(), first.sectionId(), first.fromStation(),
								first.toStation(), time, 0, 0, 0, Csv.number(first.capacity()), Csv.number(0.0));
					} else {
						out.printRecord(h.lineId(), h.routeId(), h.sectionId(), h.fromStation(), h.toStation(), time,
								h.passengers(), h.cabinRuns(), h.seats(), Csv.number(h.capacity()),
								Csv.number(loadRatio(h.passengers(), h.capacity())));
					}
				}
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * Writes one row per facility, side and category with rides: the access rows of the boardings, then the egress rows
	 * of the alightings, each by category.
	 */
	public static void writeTransfers(CablecarRideAnalysis.Result rides, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, TRANSFERS_COLUMNS)) {
			for (FacilityRides f : rides.facilities()) {
				writeTransferRows(out, f, ACCESS, f.accessByCategory());
				writeTransferRows(out, f, EGRESS, f.egressByCategory());
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/** Writes the OD rows in the order of the analysis, which is by route, boarding stop and alighting stop. */
	public static void writeOd(CablecarRideAnalysis.Result rides, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, OD_COLUMNS)) {
			for (OdRides od : rides.od()) {
				out.printRecord(od.lineId(), od.routeId(), od.fromStation(), od.toStation(), od.rides(),
						Csv.number(od.passengerKm()));
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * Writes one row per facility: its visits, the visits per close reason of v1, the rest, and at the end the visits
	 * closed by a head walking in ({@link CloseReason#WALK_IN}, §10.1).
	 */
	public static void writeOperation(CablecarOperationAnalysis.Result operation, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, OPERATION_COLUMNS)) {
			for (FacilityOperation f : operation.facilities()) {
				List<Object> row = new ArrayList<>(List.of(f.lineId(), f.routeId(), f.stationId(),
						f.facilityId().toString(), f.visits()));
				for (CloseReason reason : V1_REASONS) {
					row.add(f.visitsByReason().getOrDefault(reason, 0));
				}
				row.add(f.leftWithFreeSeatsWhileWaiting());
				row.add(Csv.number(f.meanOccupancyAtDeparture()));
				row.add(f.visitsByReason().getOrDefault(CloseReason.WALK_IN, 0));
				out.printRecord(row);
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * Writes one row per arrival of a pt visit at a feeder stop of a boarding stop ({@link FeederArrivals#finish}, §6.2). The
	 * distance is rounded to whole meters, the departure is empty for an open visit, the alighting is the scaled count.
	 */
	public static void writeFeederArrivals(List<ArrivalRow> rows, String file, String delimiter) {
		try (CSVPrinter out = Csv.printer(file, delimiter, FEEDER_ARRIVALS_COLUMNS)) {
			for (ArrivalRow r : rows) {
				out.printRecord(r.lineId(), r.routeId(), r.stationId(), r.stopFacility(), r.feederStop(),
						Math.round(r.distance()), r.transitLine(), r.transitRoute(), r.vehicle(), Csv.time(r.arrival()),
						Double.isNaN(r.departure()) ? "" : Csv.time(r.departure()), Csv.number(r.alighting()),
						r.transferring());
			}
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static void writeTransferRows(CSVPrinter out, FacilityRides f, String side, Map<String, Integer> categories)
			throws IOException {
		for (Map.Entry<String, Integer> category : new TreeMap<>(categories).entrySet()) {
			if (category.getValue() > 0) {
				out.printRecord(f.lineId(), f.routeId(), f.stationId(), f.facilityId().toString(), side,
						category.getKey(), category.getValue());
			}
		}
	}

	/** The bins with boardings or alightings, as a union of the keys of both maps with a positive value. */
	private static List<Integer> binsOf(Map<Integer, Integer> boardings, Map<Integer, Integer> alightings) {
		TreeSet<Integer> bins = new TreeSet<>();
		for (Map.Entry<Integer, Integer> e : boardings.entrySet()) {
			if (e.getValue() > 0) {
				bins.add(e.getKey());
			}
		}
		for (Map.Entry<Integer, Integer> e : alightings.entrySet()) {
			if (e.getValue() > 0) {
				bins.add(e.getKey());
			}
		}
		return List.copyOf(bins);
	}

	/** Passengers over the nominal capacity; NaN if the capacity is 0. */
	private static double loadRatio(int passengers, double capacity) {
		return capacity == 0 ? Double.NaN : passengers / capacity;
	}

	private record StopKey(String routeId, String stationId) {
	}

	private record SectionKey(String routeId, String sectionId) {
	}
}
