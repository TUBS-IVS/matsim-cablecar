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

package org.matsim.contrib.cablecar.simwrapper;

import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;

/**
 * What the dashboard can count on: whether the per-iteration files of the analysis exist. A run that is starting has no
 * file yet and does not know its last iteration (a termination criterion may end it early), so the dashboard names no file
 * of an iteration: {@link DashboardDataCommand} copies the ones it shows from the last iteration the run has, when the run
 * ends, and the dashboard names the copies ({@link DashboardData#VEHICLES}, {@link DashboardData#TRANSFERS},
 * {@link DashboardData#COSTS}).
 */
public abstract class DashboardPlan {

	private final String analysisDir;

	private DashboardPlan(String analysisDir) {
		this.analysisDir = analysisDir;
	}

	/**
	 * The plan of a run that is starting (the provider path): every per-iteration file will be there if the cable car
	 * analysis is on. The last iteration always writes its files, whatever the analysis interval is, also when a
	 * termination criterion ends the run early.
	 */
	public static DashboardPlan live(Config config) {
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		boolean analysis = group.isAnalysis() && group.getWriteAnalysisInterval() > 0;
		int iteration = config.controller().getLastIteration();
		return new DashboardPlan("") {
			@Override
			public boolean analysis() {
				return analysis;
			}

			@Override
			public int iteration() {
				return iteration;
			}

			@Override
			public boolean hasIterationFile(String name) {
				return analysis;
			}
		};
	}

	/**
	 * The plan for a finished run: the files that exist in {@code files}.
	 *
	 * @param analysisDir the analysis directory relative to the run directory, empty if it is the run directory
	 */
	public static DashboardPlan finished(RunFiles files, String analysisDir) {
		return new DashboardPlan(analysisDir) {
			@Override
			public boolean analysis() {
				return files.lastIteration().isPresent();
			}

			@Override
			public int iteration() {
				return files.lastIteration().orElse(0);
			}

			@Override
			public boolean hasIterationFile(String name) {
				return files.iterationFile(name).isPresent();
			}
		};
	}

	/** Whether the cable car analysis files will be, or are, there at all. */
	public abstract boolean analysis();

	/** The last iteration of the run (the planned one while the run starts), which sizes the charts over the iterations. */
	public abstract int iteration();

	/**
	 * Whether the run has, or will write, the file {@code name} (such as {@code cablecar_costs.csv}) in its last iteration.
	 * A view whose file the run cannot make is replaced by a text block.
	 */
	public abstract boolean hasIterationFile(String name);

	/** The arguments of the data command: where the analysis files are. */
	public String[] commandArgs() {
		return analysisDir.isEmpty() ? new String[0] : new String[] { "--analysis-dir", analysisDir };
	}
}
