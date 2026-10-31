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
import java.util.List;
import java.util.Optional;

import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;

/**
 * The settings of the cable car analysis, read once from the {@code cablecar} group of a config ({@link #of}) and passed to the
 * analysis, evaluation, chart and writer classes. The defaults ({@link #DEFAULTS}) are the values the analysis had before it had
 * settings, so its files stay the same.
 *
 * @param waitBoundsMinutes the waits in minutes at which Flesser's waiting time grades B to F begin; 5 values, strictly
 *            ascending, above 0
 * @param areaBoundsSquareMeters the square meters per waiting person down to which the area grades A to E reach; 5 values,
 *            strictly descending, above 0; the fourth (LOS D) also gives the required area
 * @param peakWindowMinutes the length of the peak window of a station, above 0
 * @param binMinutes the width of the bins of boardings and waits, a divisor of 60
 * @param modeShiftBaselineTrips the {@code output_trips.csv.gz} of a reference run that gives the mode before, or empty for the
 *            trips of the first iteration of the run
 * @param writePassengerFile whether {@code cablecar_passengers.csv.gz} is written
 * @param writeTrajectories whether {@code cablecar_trajectories.json} is written
 * @param writeVehicleAnimation whether {@code cablecar_vehicles.json.gz} is written
 */
public record AnalysisSettings(List<Double> waitBoundsMinutes, List<Double> areaBoundsSquareMeters, int peakWindowMinutes,
		int binMinutes, Optional<URL> modeShiftBaselineTrips, boolean writePassengerFile, boolean writeTrajectories,
		boolean writeVehicleAnimation) {

	/** The number of bounds of both lists: the grades A to F have five borders. */
	public static final int BOUNDS = 5;

	/** The default of {@code peakWindowMinutes}; a constant, so that the config comment can name it. */
	public static final int DEFAULT_PEAK_WINDOW_MINUTES = 60;
	/** The default of {@code binMinutes}. */
	public static final int DEFAULT_BIN_MINUTES = 15;

	/** Today's values: waits 5, 10, 15, 20, 30 min; areas 1.20, 0.90, 0.70, 0.30, 0.20 m² per person; 60 min; 15 min. */
	public static final AnalysisSettings DEFAULTS = new AnalysisSettings(List.of(5.0, 10.0, 15.0, 20.0, 30.0),
			List.of(1.20, 0.90, 0.70, 0.30, 0.20), DEFAULT_PEAK_WINDOW_MINUTES, DEFAULT_BIN_MINUTES, Optional.empty(), true, true, true);

	public AnalysisSettings {
		String prefix = CablecarConfigGroup.GROUP_NAME + "." + CablecarConfigGroup.EvaluationParameterSet.TYPE + ".";
		checkBounds(prefix + "waitBoundsMinutes", waitBoundsMinutes, true);
		checkBounds(prefix + "areaBoundsSquareMeters", areaBoundsSquareMeters, false);
		checkPositive(prefix + "peakWindowMinutes", peakWindowMinutes);
		checkBin(prefix + "binMinutes", binMinutes);
		waitBoundsMinutes = List.copyOf(waitBoundsMinutes);
		areaBoundsSquareMeters = List.copyOf(areaBoundsSquareMeters);
		if (modeShiftBaselineTrips == null) {
			throw new IllegalArgumentException("modeShiftBaselineTrips must be an Optional, not null");
		}
	}

	/** The settings of the {@code cablecar} group of {@code config}; a relative baseline path is resolved against the config file. */
	public static AnalysisSettings of(Config config) {
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		CablecarConfigGroup.EvaluationParameterSet analysis = group.getEvaluationParameters();
		return new AnalysisSettings(analysis.waitBounds(), analysis.areaBounds(), analysis.getPeakWindowMinutes(),
				analysis.getBinMinutes(), Optional.ofNullable(analysis.getModeShiftBaselineTripsURL(config.getContext())),
				group.isWritePassengerFile(), group.isWriteTrajectories(), group.isWriteVehicleAnimation());
	}

	/** The width of a bin in seconds. */
	public int binSeconds() {
		return binMinutes * 60;
	}

	/** The wait in seconds at which grade {@code B + i} begins, for i from 0 (B) to 4 (F). */
	public double waitBoundSeconds(int i) {
		return waitBoundsMinutes.get(i) * 60;
	}

	/** The LOS D bound of the area per person, the border between the area grades D and E; it gives the required area. */
	public double areaLimitSquareMetersPerPerson() {
		return areaBoundsSquareMeters.get(3);
	}

	/** {@code values} must be {@value #BOUNDS} finite numbers above 0, strictly ascending or strictly descending. */
	static void checkBounds(String name, List<Double> values, boolean ascending) {
		String order = ascending ? "strictly ascending" : "strictly descending";
		String what = "config parameter " + name + " must have " + BOUNDS + " values, " + order + " and above 0, but is " + values;
		if (values == null || values.size() != BOUNDS) {
			throw new IllegalArgumentException(what + ": not " + BOUNDS + " values");
		}
		for (int i = 0; i < values.size(); i++) {
			double v = values.get(i);
			if (!(v > 0) || !Double.isFinite(v)) {
				throw new IllegalArgumentException(what + ": " + v + " is not a finite number above 0");
			}
			if (i > 0 && (ascending ? v <= values.get(i - 1) : v >= values.get(i - 1))) {
				throw new IllegalArgumentException(what + ": not " + order + " at " + v);
			}
		}
	}

	/** {@code value} must be a divisor of 60, so that the bins fit the clock hours. */
	static void checkBin(String name, int value) {
		if (value <= 0 || 60 % value != 0) {
			throw new IllegalArgumentException("config parameter " + name + " must divide 60 (1, 2, 3, 4, 5, 6, 10, 12, 15, 20,"
					+ " 30 or 60), so that the bins fit the clock hours, but is " + value);
		}
	}

	/** {@code value} must be above 0. */
	static void checkPositive(String name, int value) {
		if (value <= 0) {
			throw new IllegalArgumentException("config parameter " + name + " must be above 0, but is " + value);
		}
	}
}
