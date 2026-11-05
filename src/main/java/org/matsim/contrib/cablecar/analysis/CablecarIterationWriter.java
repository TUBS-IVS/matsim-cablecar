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

package org.matsim.contrib.cablecar.analysis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRowSink;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.Result;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.costs.CostAnalysis;
import org.matsim.contrib.cablecar.costs.CostModel;
import org.matsim.contrib.cablecar.costs.CostWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarCharts;
import org.matsim.contrib.cablecar.evaluation.CablecarDayWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter.PassengerFile;
import org.matsim.contrib.cablecar.evaluation.CablecarStatsWriter;
import org.matsim.contrib.cablecar.evaluation.FeederArrivals;
import org.matsim.contrib.cablecar.evaluation.StopChart;
import org.matsim.contrib.cablecar.evaluation.WaitBins;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;

/**
 * Writes the analysis and KPI files of one iteration, once the events of the iteration went through the analyses. The
 * live {@link CablecarAnalysisListener} and {@link CablecarReanalysis} both use it, so that the files made from an
 * events file equal the live files (K2). The rules are those of the listener (design §6, §7):
 * <ul>
 * <li>in every iteration the KPIs join the history, which starts at the first iteration seen, and the over-iteration
 * files {@code cablecar_stats.csv}, {@code cablecar_station_stats.csv} and {@code cablecar_mode_shift.csv} are
 * rewritten; with {@code charts} on and a history of at least two iterations, the over-iteration charts follow;</li>
 * <li>in an iteration that is {@code writing}, the v1 files, the cabin trajectories, the vehicle animation and the seven day CSVs
 * (among them {@code cablecar_feeder_arrivals.csv}, which lists the arrivals of pt vehicles at the feeder stops of the boarding
 * stops, matched to the queue entries) are written, and with {@code charts} on the six day charts and the stop charts
 * {@code cablecar_stop_*.png} and {@code cablecar_stop_peak_*.png} of every boarding stop.</li>
 * </ul>
 * The feeder visits are tracked in every iteration, the matching and the files are made only in a {@code writing} one.
 * The {@link AnalysisSettings} give the bounds, the peak window and the bin of the files, and switch the passenger file, the
 * trajectories and the vehicle animation off one by one ({@code cablecar.writePassengerFile}, {@code writeTrajectories},
 * {@code writeVehicleAnimation}; all on by default).
 * The caller sends the events of the iteration to the analyses and the trajectory exporter between
 * {@link #startIteration} and {@link #finishIteration}.
 *
 * <p>With a {@link CostAnalysis} the writer also computes the costs of every transit line (design section 12): their total and
 * kWh join the KPIs of the cable car lines ({@code costPerDay}, {@code kWh} of {@code cablecar_stats.csv}), and in a {@code writing}
 * iteration {@code cablecar_costs.csv} and {@code cablecar_energy.csv} are written. Without one (the argument is {@code null})
 * the two columns are empty and no file is written.
 */
public final class CablecarIterationWriter {

	private static final Logger LOG = LogManager.getLogger(CablecarIterationWriter.class);

	/** Where the files go. */
	public interface Files {

		/** A file of the over-iteration outputs. */
		String output(String name);

		/** A file of one iteration. */
		String iteration(int iteration, String name);
	}

	private final CablecarEventsAnalysis analysis;
	private final CablecarRideAnalysis rides;
	private final CablecarOperationAnalysis operation;
	private final CablecarTrajectoryExporter trajectories;
	private final FeederVisitAnalysis visits;
	private final CablecarSpecification spec;
	private final String delimiter;
	private final Files files;
	private final CablecarStatsWriter stats;
	private final CostAnalysis costs;
	private final CostWriter costWriter;
	private final AnalysisSettings settings;
	private final double sampleSize;

	private boolean writing;
	private PassengerFile passengers;
	private WaitBins waits;
	private FeederArrivals arrivals;

	public CablecarIterationWriter(CablecarEventsAnalysis analysis, CablecarRideAnalysis rides,
			CablecarOperationAnalysis operation, CablecarTrajectoryExporter trajectories, FeederVisitAnalysis visits,
			CablecarSpecification spec, CostAnalysis costs, String delimiter, Files files, AnalysisSettings settings,
			double sampleSize) {
		this.analysis = analysis;
		this.settings = settings;
		this.sampleSize = sampleSize;
		this.rides = rides;
		this.operation = operation;
		this.trajectories = trajectories;
		this.visits = visits;
		this.spec = spec;
		this.delimiter = delimiter;
		this.files = files;
		this.stats = new CablecarStatsWriter(delimiter);
		this.costs = costs;
		this.costWriter = new CostWriter(delimiter);
	}

	/**
	 * Clears the analyses and, if {@code writing}, opens the passenger file (if {@code writePassengerFile} is on). The events of
	 * the iteration follow.
	 */
	public void startIteration(int iteration, boolean writing) {
		this.writing = writing;
		// in every iteration: the ride analysis takes its mode baseline from its first call
		rides.startIteration(iteration);
		operation.startIteration(iteration);
		if (costs != null) {
			costs.startIteration(iteration);
		}
		// the visits of the pt vehicles at the feeder stops are tracked in every iteration, which is cheap
		visits.startIteration(iteration);
		PassengerRowSink sink = PassengerRowSink.NONE;
		waits = null;
		arrivals = null;
		if (writing) {
			WaitBins bins = new WaitBins(spec, settings);
			FeederArrivals matcher = new FeederArrivals(visits.feederStops(), rides::feederOf);
			waits = bins;
			arrivals = matcher;
			if (settings.writePassengerFile()) {
				PassengerFile file = CablecarReportWriter.openPassengers(
						files.iteration(iteration, CablecarReportWriter.PASSENGERS_FILE), delimiter, rides::feederOf);
				passengers = file;
				sink = row -> {
					file.accept(row);
					bins.accept(row);
					matcher.accept(row);
				};
			} else {
				sink = row -> {
					bins.accept(row);
					matcher.accept(row);
				};
			}
		}
		analysis.startIteration(iteration, sink);
	}

	/**
	 * Finishes the analyses and writes the files of the iteration. The iteration ends at {@code endTime}: the end of
	 * the mobsim (K8). If that is not finite, the time of the last event stands in, and this is logged.
	 */
	public void finishIteration(int iteration, boolean charts, double endTime) {
		if (!Double.isFinite(endTime)) {
			double last = analysis.lastEventTime();
			endTime = Double.isFinite(last) ? last : 0;
			LOG.warn("Cable car analysis, iteration {}: no end of the mobsim known, the iteration ends at the last event,"
					+ " {} s.", iteration, endTime);
		}
		Result result = analysis.finish(endTime);
		if (analysis.lateEvents() > 0 || analysis.shiftedChangePoints() > 0 || analysis.unmatchedEvents() > 0) {
			LOG.warn("Cable car analysis, iteration {}: {} of {} events late (their minute already closed; still handled), {} queue"
					+ " changes counted from the time the queue curve had reached instead of their own, and {} unmatched events"
					+ " (dropped).", iteration, analysis.lateEvents(), analysis.checkedEvents(), analysis.shiftedChangePoints(),
					analysis.unmatchedEvents());
		}
		CablecarRideAnalysis.Result rideResult = rides.finish();
		CablecarOperationAnalysis.Result operationResult = operation.finish();
		if (passengers != null) {
			// closed before anything that may throw, so that the file is never left truncated
			PassengerFile file = passengers;
			passengers = null;
			file.close();
		}
		List<StationEvaluation> evaluations = CablecarEvaluator.evaluate(result.measures(), spec, settings);

		CostModel.Result costResult = costs == null ? null : costs.finish(rideResult, operationResult);
		Map<String, CostModel.LineCosts> costsByLine = new HashMap<>();
		if (costResult != null) {
			costResult.lines().stream().filter(e -> CostModel.CABLECAR_MODE.equals(e.costs().mode()))
					.forEach(e -> costsByLine.put(e.costs().lineId(), e.costs()));
		}
		stats.add(CablecarKpis.compute(iteration, spec, evaluations, rideResult, operationResult, costsByLine));
		stats.write(files.output(CablecarStatsWriter.STATS_FILE), files.output(CablecarStatsWriter.STATION_STATS_FILE),
				files.output(CablecarStatsWriter.MODE_SHIFT_FILE));
		List<IterationKpis> history = stats.history();
		if (charts && history.size() >= 2) {
			CablecarCharts.writeStatsCharts(history, spec, files::output, settings);
		}

		if (!writing) {
			return;
		}
		// whatever the files do, the next iteration starts from nothing
		try {
			CablecarReportWriter.writeStations(evaluations, files.iteration(iteration, CablecarReportWriter.STATIONS_FILE),
					delimiter);
			CablecarReportWriter.writeQueuePerMinute(evaluations,
					files.iteration(iteration, CablecarReportWriter.QUEUE_PER_MINUTE_FILE), delimiter);
			if (settings.writeTrajectories()) {
				trajectories.write(files.iteration(iteration, CablecarTrajectoryExporter.FILE));
			}
			if (settings.writeVehicleAnimation()) {
				trajectories.writeVehicles(files.iteration(iteration, CablecarVehicleAnimationWriter.FILE));
			}
			CablecarDayWriter.writeBoardings(rideResult, files.iteration(iteration, CablecarDayWriter.BOARDINGS_FILE),
					delimiter, settings);
			CablecarDayWriter.writeWaits(waits.bins(), files.iteration(iteration, CablecarDayWriter.WAITS_FILE), delimiter,
					settings);
			CablecarDayWriter.writeSectionLoads(operationResult,
					files.iteration(iteration, CablecarDayWriter.SECTION_LOADS_FILE), delimiter);
			CablecarDayWriter.writeTransfers(rideResult, files.iteration(iteration, CablecarDayWriter.TRANSFERS_FILE),
					delimiter);
			CablecarDayWriter.writeOd(rideResult, files.iteration(iteration, CablecarDayWriter.OD_FILE), delimiter);
			CablecarDayWriter.writeOperation(operationResult, files.iteration(iteration, CablecarDayWriter.OPERATION_FILE),
					delimiter);
			if (costResult != null) {
				costWriter.writeCosts(costResult.lines(), files.iteration(iteration, CostWriter.COSTS_FILE));
				costWriter.writeEnergy(costResult.energy(), files.iteration(iteration, CostWriter.ENERGY_FILE));
			}
			// after the mobsim every feeder is recorded, so the rows can be matched to the visits now
			FeederArrivals.Result feederResult = arrivals.finish(visits.finish(), sampleSize);
			CablecarDayWriter.writeFeederArrivals(feederResult.rows(),
					files.iteration(iteration, CablecarDayWriter.FEEDER_ARRIVALS_FILE), delimiter);
			if (charts) {
				CablecarCharts.writeDayCharts(iteration, spec, evaluations, rideResult, waits.bins(), operationResult,
						name -> files.iteration(iteration, name), settings);
				StopChart.write(iteration, spec, visits.feederStops(), feederResult.stops(), evaluations, settings,
						name -> files.iteration(iteration, name));
			}
		} finally {
			waits = null;
			arrivals = null;
		}
	}
}
