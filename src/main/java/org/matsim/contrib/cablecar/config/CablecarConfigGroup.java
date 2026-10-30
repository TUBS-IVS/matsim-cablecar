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

package org.matsim.contrib.cablecar.config;

import java.net.URL;
import java.util.Map;

import org.matsim.core.config.Config;
import org.matsim.core.config.ReflectiveConfigGroup;

/** The {@code cablecar} config group. */
public final class CablecarConfigGroup extends ReflectiveConfigGroup {

	public static final String GROUP_NAME = "cablecar";

	private static final String CABLECAR_FILE = "cablecarFile";
	private static final String WRITE_ANALYSIS_INTERVAL = "writeAnalysisInterval";
	private static final String WRITE_GEOMETRY = "writeGeometry";
	private static final String ANALYSIS = "analysis";
	private static final String RAPTOR_OCCUPANCY_FIX = "raptorOccupancyFix";

	private String cablecarFile;
	private int writeAnalysisInterval = 1;
	private boolean writeGeometry = true;
	private boolean analysis = true;
	private boolean raptorOccupancyFix = true;

	public CablecarConfigGroup() {
		super(GROUP_NAME);
	}

	@Override
	public Map<String, String> getComments() {
		Map<String, String> comments = super.getComments();
		comments.put(CABLECAR_FILE, "Path to cablecar.xml, relative to the config file. Required.");
		comments.put(WRITE_ANALYSIS_INTERVAL, "Write the per-iteration analysis files and charts in the first and last iteration "
				+ "and every n-th iteration. 0 switches them off. The over-iteration files (cablecar_stats.csv and others) "
				+ "are written in every iteration. Operation and events are not affected. Default: 1.");
		comments.put(WRITE_GEOMETRY, "Write the geometry once at startup. Default: true.");
		comments.put(ANALYSIS, "Switch the cable car analysis on or off. Off binds no analysis handler, listener or file, "
				+ "including the KPI files; the geometry is still written if writeGeometry is true. Operation and events "
				+ "are not affected. Calibration runs switch it off. Default: true.");
		comments.put(RAPTOR_OCCUPANCY_FIX, "Normalize SwissRailRaptor's occupancy data at the end of each iteration, the local "
				+ "workaround for matsim-org/matsim-libs#5236 on MATSim 2026.0. Only acts with swissRailRaptor.useCapacityConstraints. "
				+ "Default: true.");
		return comments;
	}

	@StringGetter(CABLECAR_FILE)
	public String getCablecarFile() {
		return cablecarFile;
	}

	@StringSetter(CABLECAR_FILE)
	public void setCablecarFile(String cablecarFile) {
		this.cablecarFile = cablecarFile;
	}

	@StringGetter(WRITE_ANALYSIS_INTERVAL)
	public int getWriteAnalysisInterval() {
		return writeAnalysisInterval;
	}

	@StringSetter(WRITE_ANALYSIS_INTERVAL)
	public void setWriteAnalysisInterval(int writeAnalysisInterval) {
		this.writeAnalysisInterval = writeAnalysisInterval;
	}

	@StringGetter(WRITE_GEOMETRY)
	public boolean isWriteGeometry() {
		return writeGeometry;
	}

	@StringSetter(WRITE_GEOMETRY)
	public void setWriteGeometry(boolean writeGeometry) {
		this.writeGeometry = writeGeometry;
	}

	@StringGetter(ANALYSIS)
	public boolean isAnalysis() {
		return analysis;
	}

	@StringSetter(ANALYSIS)
	public void setAnalysis(boolean analysis) {
		this.analysis = analysis;
	}

	@StringGetter(RAPTOR_OCCUPANCY_FIX)
	public boolean isRaptorOccupancyFix() {
		return raptorOccupancyFix;
	}

	@StringSetter(RAPTOR_OCCUPANCY_FIX)
	public void setRaptorOccupancyFix(boolean raptorOccupancyFix) {
		this.raptorOccupancyFix = raptorOccupancyFix;
	}

	@Override
	protected void checkConsistency(Config config) {
		super.checkConsistency(config);
		if (cablecarFile == null || cablecarFile.isBlank()) {
			throw new IllegalStateException("config parameter " + GROUP_NAME + "." + CABLECAR_FILE + " is required");
		}
		if (writeAnalysisInterval < 0) {
			throw new IllegalStateException("config parameter " + GROUP_NAME + "." + WRITE_ANALYSIS_INTERVAL
					+ " must not be negative, but is " + writeAnalysisInterval);
		}
	}

	/** Resolves {@code cablecarFile} against the config file's location. */
	public URL getCablecarFileURL(URL configContext) {
		if (cablecarFile == null || cablecarFile.isBlank()) {
			throw new IllegalStateException("config parameter " + GROUP_NAME + "." + CABLECAR_FILE + " is required");
		}
		return getInputFileURL(configContext, cablecarFile);
	}
}
