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
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostAnalysis;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.OutputDirectoryHierarchy;
import org.matsim.core.controler.events.IterationEndsEvent;
import org.matsim.core.controler.events.IterationStartsEvent;
import org.matsim.core.controler.listener.IterationEndsListener;
import org.matsim.core.controler.listener.IterationStartsListener;

/**
 * Orchestrates the cable car analysis (design §6, §7). The geometry is not written here but at startup by
 * {@link org.matsim.contrib.cablecar.geometry.CablecarGeometryListener}. In every iteration it starts and finishes the
 * events, ride, operation and feeder visit analyses, evaluates the stations and computes the KPIs of the iteration; the analyses only
 * observe. Then:
 * <ul>
 * <li>in every iteration, whatever {@code writeAnalysisInterval} is, it adds the KPIs to the history, which starts at
 * the first iteration of this run, and rewrites the over-iteration files {@code cablecar_stats.csv},
 * {@code cablecar_station_stats.csv} and {@code cablecar_mode_shift.csv} in the output root;</li>
 * <li>if the charts are active ({@code controller.createGraphsInterval}, see {@link OutputGates#chartsActive}) and the
 * history has at least two iterations, it draws the over-iteration charts {@code cablecar_stats_*_<line>.png};</li>
 * <li>in the iterations that write outputs, it writes the v1 files (stations, queue per minute, passengers), the cabin
 * trajectories and the seven day CSVs ({@code cablecar_boardings}, {@code _waits}, {@code _section_loads},
 * {@code _transfers}, {@code _od}, {@code _operation}, {@code _feeder_arrivals}) and the two cost files
 * ({@code cablecar_costs.csv}, {@code cablecar_energy.csv}, design section 12) into {@code ITERS/it.N}, and, if the
 * charts are active, the six day charts {@code cablecar_*_<line>.png} and the stop charts {@code cablecar_stop_*.png} and
 * {@code cablecar_stop_peak_*.png}.</li>
 * </ul>
 * An iteration writes outputs if {@code writeAnalysisInterval > 0} and it is the first, the last one (as
 * {@link IterationStartsEvent#isLastIteration()} reports it, which includes an early end by a termination criterion)
 * or a multiple of the interval. A chart that fails to draw is logged and never stops the run. All CSVs use
 * {@code global.defaultDelimiter}.
 */
public final class CablecarAnalysisListener implements IterationStartsListener, IterationEndsListener {

	private final OutputDirectoryHierarchy io;
	private final Config config;
	private final CablecarIterationWriter writer;
	private final MobsimEndTime mobsimEndTime;

	@Inject
	CablecarAnalysisListener(CablecarEventsAnalysis analysis, CablecarRideAnalysis rides,
			CablecarOperationAnalysis operation, CablecarTrajectoryExporter trajectories, FeederVisitAnalysis visits,
			CablecarSpecification spec, CostAnalysis costs, OutputDirectoryHierarchy io, Config config,
			MobsimEndTime mobsimEndTime,
			AnalysisSettings settings) {
		this.mobsimEndTime = mobsimEndTime;
		this.io = io;
		this.config = config;
		this.writer = new CablecarIterationWriter(analysis, rides, operation, trajectories, visits, spec, costs,
				config.global().getDefaultDelimiter(), new CablecarIterationWriter.Files() {
					@Override
					public String output(String name) {
						return io.getOutputFilename(name);
					}

					@Override
					public String iteration(int iteration, String name) {
						return io.getIterationFilename(iteration, name);
					}
				}, settings, ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getSampleSize());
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
