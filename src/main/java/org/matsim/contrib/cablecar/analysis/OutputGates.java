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

/**
 * The gates that decide in which iterations the per-iteration analysis files and the charts are written (design §7).
 * All gates are pure functions. Internal helper, not API (public only so that the cost listener in another package can use it).
 */
public final class OutputGates {

	private OutputGates() {
	}

	/**
	 * Whether the per-iteration analysis files are written: the first iteration, the last one (also when a termination
	 * criterion ends the run early) and every {@code writeAnalysisInterval}-th iteration. 0 switches them off.
	 */
	public static boolean isAnalysisIteration(int iteration, int firstIteration, boolean lastIteration, int writeAnalysisInterval) {
		return writeAnalysisInterval > 0
				&& (iteration == firstIteration || lastIteration || iteration % writeAnalysisInterval == 0);
	}

	/**
	 * Whether the charts are drawn: the last iteration and every {@code createGraphsInterval}-th one, the same formula as
	 * {@code ControllerUtils.isIterationActive}. 0 switches them off.
	 */
	public static boolean chartsActive(int iteration, boolean lastIteration, int createGraphsInterval) {
		return createGraphsInterval > 0 && (lastIteration || iteration % createGraphsInterval == 0);
	}
}
