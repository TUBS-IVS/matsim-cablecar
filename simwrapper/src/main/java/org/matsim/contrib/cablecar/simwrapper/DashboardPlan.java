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

import java.util.Optional;

import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;

/**
 * What the dashboard can name: the per-iteration files of the run. A live run names them when it starts, before any file
 * exists, by the names the analysis will write; a finished run names the files that are there.
 */
public abstract class DashboardPlan {

	private final String analysisDir;

	private DashboardPlan(String analysisDir) {
		this.analysisDir = analysisDir;
	}

	/**
	 * The plan of a run that is starting (the provider path): the files of the last iteration, in {@code ITERS/it.N}, if the
	 * cable car analysis is on. The last iteration always writes its files, whatever the analysis interval is, unless the
	 * run ends early by a termination criterion.
	 */
	public static DashboardPlan live(Config config) {
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		boolean analysis = group.isAnalysis() && group.getWriteAnalysisInterval() > 0;
		int iteration = config.controller().getLastIteration();
		String prefix = config.controller().getRunId() == null ? "" : config.controller().getRunId() + ".";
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
			public Optional<String> iterationFile(String name) {
				return analysis ? Optional.of("ITERS/it." + iteration + "/" + prefix + iteration + "." + name) : Optional.empty();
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
			public Optional<String> iterationFile(String name) {
				return files.iterationFile(name).map(files::ref);
			}
		};
	}

	/** Whether the cable car analysis files will be, or are, there at all. */
	public abstract boolean analysis();

	/** The iteration of the per-iteration files. */
	public abstract int iteration();

	/** The reference to a per-iteration file, relative to the dashboard file, or empty if the run does not have it. */
	public abstract Optional<String> iterationFile(String name);

	/** The arguments of the data command: where the analysis files are. */
	public String[] commandArgs() {
		return analysisDir.isEmpty() ? new String[0] : new String[] { "--analysis-dir", analysisDir };
	}
}
