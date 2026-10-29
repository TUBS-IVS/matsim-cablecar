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

import com.google.inject.Inject;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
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

	private final CablecarSpecification spec;
	private final OutputDirectoryHierarchy io;
	private final Config config;
	private final CablecarIterationWriter writer;
	private final MobsimEndTime mobsimEndTime;

	@Inject
	CablecarAnalysisListener(CablecarEventsAnalysis analysis, CablecarRideAnalysis rides,
			CablecarOperationAnalysis operation, CablecarTrajectoryExporter trajectories, CablecarSpecification spec,
			OutputDirectoryHierarchy io, Config config, MobsimEndTime mobsimEndTime) {
		this.mobsimEndTime = mobsimEndTime;
		this.spec = spec;
		this.io = io;
		this.config = config;
		this.writer = new CablecarIterationWriter(analysis, rides, operation, trajectories, spec,
				config.global().getDefaultDelimiter(), new CablecarIterationWriter.Files() {
					@Override
					public String output(String name) {
						return io.getOutputFilename(name);
					}

					@Override
					public String iteration(int iteration, String name) {
						return io.getIterationFilename(iteration, name);
					}
				});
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
		writer.startIteration(iteration, OutputGates.isAnalysisIteration(iteration,
				config.controller().getFirstIteration(), event.isLastIteration(), interval));
	}

	@Override
	public void notifyIterationEnds(IterationEndsEvent event) {
		int iteration = event.getIteration();
		writer.finishIteration(iteration, OutputGates.chartsActive(iteration, event.isLastIteration(),
				config.controller().getCreateGraphsInterval()), mobsimEndTime.endTime());
	}
}
