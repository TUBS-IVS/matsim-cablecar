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
import java.util.NoSuchElementException;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRowSink;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.RouteStop;

/**
 * Waits per bin of queue entry ({@code cablecar.evaluation.binMinutes}, default 15 min) and stop facility. Every row counts in the queue entries of its bin; only
 * boarded rows count in the boardings and in the wait statistics, and censored rows also in the longest wait.
 * Statistics of an empty sample are {@code NaN}.
 */
public final class WaitBins implements PassengerRowSink {

	private final int binSeconds;
	private final Map<String, String> lineOfRoute = new HashMap<>();
	/** Rank of each stop in the order of the specification: lines, routes, then stops of the route. */
	private final Map<StopKey, Integer> stopRank = new HashMap<>();
	private final Map<CellKey, Cell> cells = new HashMap<>();

	public WaitBins(CablecarSpecification spec, AnalysisSettings settings) {
		this.binSeconds = settings.binSeconds();
		int rank = 0;
		for (Line line : spec.lines()) {
			for (Route route : line.routes()) {
				lineOfRoute.put(route.id(), line.id());
				for (RouteStop stop : route.stops()) {
					stopRank.put(new StopKey(route.id(), stop.stationId()), rank++);
				}
			}
		}
	}

	@Override
	public void accept(PassengerRow row) {
		if (row.afterBoardingClose()) {
			return;
		}
		StopKey stop = new StopKey(row.route(), row.station());
		if (!stopRank.containsKey(stop)) {
			throw new NoSuchElementException(
					"route '" + row.route() + "' has no stop at station '" + row.station() + "'");
		}
		int bin = (int) Math.floor(row.queueEntry() / binSeconds);
		Cell cell = cells.computeIfAbsent(new CellKey(stop, bin), k -> new Cell(row.stopFacility()));
		cell.queueEntries++;
		if (row.state() == PassengerRow.State.BOARDED) {
			cell.waits.add(row.waitTime());
		} else {
			// K8: a censored wait is only a minimum; it enters the longest wait of its bin, nothing else
			cell.censoredWaits.add(row.waitTime());
		}
	}

	/** Non-empty bins, by line and route in spec order, station in route stop order, then bin. */
	public List<WaitBin> bins() {
		List<CellKey> keys = new ArrayList<>(cells.keySet());
		keys.sort(Comparator.comparingInt((CellKey k) -> stopRank.get(k.stop())).thenComparingInt(CellKey::bin));
		List<WaitBin> result = new ArrayList<>(keys.size());
		for (CellKey key : keys) {
			Cell cell = cells.get(key);
			List<Double> waits = cell.waits.stream().sorted().toList();
			int atLeast20Min = (int) waits.stream()
					.filter(w -> w >= FlesserLevelOfService.ACCEPTABLE_WAIT_SECONDS).count();
			result.add(new WaitBin(lineOfRoute.get(key.stop().routeId()), key.stop().routeId(),
					key.stop().stationId(), cell.stopFacility, key.bin(), cell.queueEntries, waits.size(),
					CablecarEvaluator.mean(waits), CablecarEvaluator.percentile(waits, 95),
					CablecarEvaluator.maxWait(waits, cell.censoredWaits), atLeast20Min));
		}
		return List.copyOf(result);
	}

	/**
	 * Waits of one bin at one stop facility.
	 *
	 * @param bin index of the bin of queue entry, {@code floor(queueEntry / binSeconds)}
	 * @param queueEntries all passengers who entered the queue in the bin
	 * @param boarded passengers of the bin who boarded
	 * @param waitMean mean wait of the boarded passengers
	 * @param waitP95 95th percentile of the waits, nearest rank
	 * @param waitMax longest wait, censored minimum waits included (K8)
	 * @param waitsAtLeast20Min waits of at least {@link FlesserLevelOfService#ACCEPTABLE_WAIT_SECONDS}
	 */
	public record WaitBin(String lineId, String routeId, String stationId, String stopFacility, int bin,
			int queueEntries, int boarded, double waitMean, double waitP95, double waitMax, int waitsAtLeast20Min) {
	}

	private record StopKey(String routeId, String stationId) {
	}

	private record CellKey(StopKey stop, int bin) {
	}

	private static final class Cell {
		private final String stopFacility;
		private int queueEntries;
		private final List<Double> waits = new ArrayList<>();
		private final List<Double> censoredWaits = new ArrayList<>();

		private Cell(String stopFacility) {
			this.stopFacility = stopFacility;
		}
	}
}
