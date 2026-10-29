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

import java.util.List;

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRowSink;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.Result;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.evaluation.CablecarCharts;
import org.matsim.contrib.cablecar.evaluation.CablecarDayWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarKpis.IterationKpis;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter.PassengerFile;
import org.matsim.contrib.cablecar.evaluation.CablecarStatsWriter;
import org.matsim.contrib.cablecar.evaluation.WaitBins;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.IterationEndsEvent;
import org.matsim.core.controler.events.IterationStartsEvent;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.IterationEndsListener;
import org.matsim.core.controler.listener.IterationStartsListener;
import org.matsim.core.controler.listener.StartupListener;

/**
 * Orchestrates the cable car analysis (design §6, §7). Writes the geometry once at startup if {@code writeGeometry}
 * is on. In every iteration it starts and finishes the events, ride and operation analyses, evaluates the stations and
 * computes the KPIs of the iteration; the analyses only observe. Then:
 * <ul>
 * <li>in every iteration, whatever {@code writeAnalysisInterval} is, it adds the KPIs to the history, which starts at
 * the first iteration of this run, and rewrites the over-iteration files {@code cablecar_stats.csv},
 * {@code cablecar_station_stats.csv} and {@code cablecar_mode_shift.csv} in the output root;</li>
 * <li>if the charts are active ({@code controller.createGraphsInterval}, see {@link OutputGates#chartsActive}) and the
 * history has at least two iterations, it draws the over-iteration charts {@code cablecar_stats_*_<line>.png};</li>
 * <li>in the iterations that write outputs, it writes the v1 files (stations, queue per minute, passengers), the cabin
 * trajectories and the six day CSVs ({@code cablecar_boardings}, {@code _waits}, {@code _section_loads},
 * {@code _transfers}, {@code _od}, {@code _operation}) into {@code ITERS/it.N}, and, if the charts are active, the six
 * day charts {@code cablecar_*_<line>.png}.</li>
 * </ul>
 * An iteration writes outputs if {@code writeAnalysisInterval > 0} and it is the first, the last one (as
 * {@link IterationStartsEvent#isLastIteration()} reports it, which includes an early end by a termination criterion)
 * or a multiple of the interval. A chart that fails to draw is logged and never stops the run. All CSVs use
 * {@code global.defaultDelimiter}.
 */
public final class CablecarAnalysisListener implements StartupListener, IterationStartsListener, IterationEndsListener {

	private final CablecarEventsAnalysis analysis;
	private final CablecarRideAnalysis rides;
	private final CablecarOperationAnalysis operation;
	private final CablecarTrajectoryExporter trajectories;
	private final CablecarSpecification spec;
	private final OutputDirectoryHierarchy io;
	private final Config config;
	private final CablecarStatsWriter stats;

	private boolean writing;
	private PassengerFile passengers;
	private WaitBins waits;

	@Inject
	CablecarAnalysisListener(CablecarEventsAnalysis analysis, CablecarRideAnalysis rides,
			CablecarOperationAnalysis operation, CablecarTrajectoryExporter trajectories, CablecarSpecification spec,
			OutputDirectoryHierarchy io, Config config) {
		this.analysis = analysis;
		this.rides = rides;
		this.operation = operation;
		this.trajectories = trajectories;
		this.spec = spec;
		this.io = io;
		this.config = config;
		this.stats = new CablecarStatsWriter(config.global().getDefaultDelimiter());
	}

	@Override
	public void notifyStartup(StartupEvent event) {
		if (ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).isWriteGeometry()) {
			CablecarGeometryExporter.write(spec, CablecarGeometryExporter.toWgs84(config, spec),
					io.getOutputFilename(CablecarGeometryExporter.FILE));
		}
	}

	@Override
	public void notifyIterationStarts(IterationStartsEvent event) {
		int iteration = event.getIteration();
		int interval = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getWriteAnalysisInterval();
		writing = OutputGates.isAnalysisIteration(iteration, config.controller().getFirstIteration(),
				event.isLastIteration(), interval);
		// in every iteration: the ride analysis takes its mode baseline from its first call
		rides.startIteration(iteration);
		operation.startIteration(iteration);
		PassengerRowSink sink = PassengerRowSink.NONE;
		waits = null;
		if (writing) {
			PassengerFile file = CablecarReportWriter.openPassengers(
					io.getIterationFilename(iteration, CablecarReportWriter.PASSENGERS_FILE),
					config.global().getDefaultDelimiter());
			WaitBins bins = new WaitBins(spec);
			passengers = file;
			waits = bins;
			sink = row -> {
				file.accept(row);
				bins.accept(row);
			};
		}
		analysis.startIteration(iteration, sink);
	}

	@Override
	public void notifyIterationEnds(IterationEndsEvent event) {
		int iteration = event.getIteration();
		double endTime = analysis.lastEventTime();
		Result result = analysis.finish(Double.isFinite(endTime) ? endTime : 0);
		CablecarRideAnalysis.Result rideResult = rides.finish();
		CablecarOperationAnalysis.Result operationResult = operation.finish();
		if (writing) {
			// closed before anything that may throw, so that the file is never left truncated
			passengers.close();
			passengers = null;
		}
		List<StationEvaluation> evaluations = CablecarEvaluator.evaluate(result.measures(), spec);

		stats.add(CablecarKpis.compute(iteration, spec, evaluations, rideResult, operationResult));
		stats.write(io.getOutputFilename(CablecarStatsWriter.STATS_FILE),
				io.getOutputFilename(CablecarStatsWriter.STATION_STATS_FILE),
				io.getOutputFilename(CablecarStatsWriter.MODE_SHIFT_FILE));
		boolean charts = OutputGates.chartsActive(iteration, event.isLastIteration(),
				config.controller().getCreateGraphsInterval());
		List<IterationKpis> history = stats.history();
		if (charts && history.size() >= 2) {
			CablecarCharts.writeStatsCharts(history, spec, io::getOutputFilename);
		}

		if (!writing) {
			return;
		}
		String delimiter = config.global().getDefaultDelimiter();
		CablecarReportWriter.writeStations(evaluations, io.getIterationFilename(iteration, CablecarReportWriter.STATIONS_FILE),
				delimiter);
		CablecarReportWriter.writeQueuePerMinute(evaluations,
				io.getIterationFilename(iteration, CablecarReportWriter.QUEUE_PER_MINUTE_FILE), delimiter);
		trajectories.write(io.getIterationFilename(iteration, CablecarTrajectoryExporter.FILE));
		CablecarDayWriter.writeBoardings(rideResult, io.getIterationFilename(iteration, CablecarDayWriter.BOARDINGS_FILE),
				delimiter);
		CablecarDayWriter.writeWaits(waits.bins(), io.getIterationFilename(iteration, CablecarDayWriter.WAITS_FILE),
				delimiter);
		CablecarDayWriter.writeSectionLoads(operationResult,
				io.getIterationFilename(iteration, CablecarDayWriter.SECTION_LOADS_FILE), delimiter);
		CablecarDayWriter.writeTransfers(rideResult, io.getIterationFilename(iteration, CablecarDayWriter.TRANSFERS_FILE),
				delimiter);
		CablecarDayWriter.writeOd(rideResult, io.getIterationFilename(iteration, CablecarDayWriter.OD_FILE), delimiter);
		CablecarDayWriter.writeOperation(operationResult,
				io.getIterationFilename(iteration, CablecarDayWriter.OPERATION_FILE), delimiter);
		if (charts) {
			CablecarCharts.writeDayCharts(iteration, spec, evaluations, rideResult, waits.bins(), operationResult,
					name -> io.getIterationFilename(iteration, name));
		}
		waits = null;
	}
}
