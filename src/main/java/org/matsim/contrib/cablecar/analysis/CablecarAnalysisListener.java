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
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator;
import org.matsim.contrib.cablecar.evaluation.CablecarEvaluator.StationEvaluation;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter;
import org.matsim.contrib.cablecar.evaluation.CablecarReportWriter.PassengerFile;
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
 * Writes the geometry once at startup if {@code writeGeometry} is on. Starts the events analysis in every iteration
 * and, in the iterations that write outputs, evaluates its measures and writes the three analysis files (§7.5) and the
 * cabin trajectories (§8.2). An iteration writes if {@code writeAnalysisInterval > 0} and it is the first, the last one
 * (as {@link IterationStartsEvent#isLastIteration()} reports it, which includes an early end by a termination criterion)
 * or a multiple of the interval. The analysis runs in every iteration; it only observes.
 */
public final class CablecarAnalysisListener implements StartupListener, IterationStartsListener, IterationEndsListener {

	private final CablecarEventsAnalysis analysis;
	private final CablecarTrajectoryExporter trajectories;
	private final CablecarSpecification spec;
	private final OutputDirectoryHierarchy io;
	private final Config config;

	private boolean writing;
	private PassengerFile passengers;

	@Inject
	CablecarAnalysisListener(CablecarEventsAnalysis analysis, CablecarTrajectoryExporter trajectories,
			CablecarSpecification spec, OutputDirectoryHierarchy io, Config config) {
		this.analysis = analysis;
		this.trajectories = trajectories;
		this.spec = spec;
		this.io = io;
		this.config = config;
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
		PassengerRowSink sink = PassengerRowSink.NONE;
		if (writing) {
			passengers = CablecarReportWriter.openPassengers(io.getIterationFilename(iteration, CablecarReportWriter.PASSENGERS_FILE),
					config.global().getDefaultDelimiter());
			sink = passengers;
		}
		analysis.startIteration(iteration, sink);
	}

	@Override
	public void notifyIterationEnds(IterationEndsEvent event) {
		double endTime = analysis.lastEventTime();
		Result result = analysis.finish(Double.isFinite(endTime) ? endTime : 0);
		if (!writing) {
			return;
		}
		passengers.close();
		passengers = null;
		int iteration = event.getIteration();
		String delimiter = config.global().getDefaultDelimiter();
		List<StationEvaluation> evaluations = CablecarEvaluator.evaluate(result.measures(), spec);
		CablecarReportWriter.writeStations(evaluations, io.getIterationFilename(iteration, CablecarReportWriter.STATIONS_FILE),
				delimiter);
		CablecarReportWriter.writeQueuePerMinute(evaluations,
				io.getIterationFilename(iteration, CablecarReportWriter.QUEUE_PER_MINUTE_FILE), delimiter);
		trajectories.write(io.getIterationFilename(iteration, CablecarTrajectoryExporter.FILE));
	}
}
