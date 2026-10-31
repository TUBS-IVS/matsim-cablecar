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

package org.matsim.contrib.cablecar.evaluation;

import org.matsim.contrib.cablecar.config.AnalysisSettings;

/**
 * Flesser's level of service for waiting time (design section 7.2, Table 3 of the paper) and for the waiting area
 * per person (section 7.3). All classes are pure functions. The bounds of the grades come from the {@link AnalysisSettings}
 * ({@code cablecar.evaluation.waitBoundsMinutes} and {@code areaBoundsSquareMeters}; the defaults are the paper's). The 20 min
 * acceptance bound and the 60 min trip condition are fixed.
 */
public final class FlesserLevelOfService {

	/** Letter grades from A (best) to F (worst). */
	public enum Grade {
		A, B, C, D, E, F
	}

	private static final Grade[] GRADES = Grade.values();

	/** 20 min, the paper's acceptance bound (§7.2). */
	public static final double ACCEPTABLE_WAIT_SECONDS = 1200;

	/** The waiting-time classes apply to trips shorter than this (§7.2). */
	public static final double MAX_TRIP_SECONDS = 3600;

	private FlesserLevelOfService() {
	}

	/**
	 * Grade of a waiting time in unrounded seconds: A below the first wait bound, B below the second and so on, F from the
	 * fifth on; with the defaults A below 5 min, B below 10, C below 15, D below 20, E below 30, else F.
	 */
	public static Grade waitingTime(AnalysisSettings settings, double waitSeconds) {
		for (int i = 0; i < AnalysisSettings.BOUNDS; i++) {
			if (waitSeconds < settings.waitBoundSeconds(i)) {
				return GRADES[i];
			}
		}
		return Grade.F;
	}

	/**
	 * Required waiting area: the LOS D bound of the area (default 0.30 m²) per person times the maximum number of waiting
	 * persons (§7.3).
	 */
	public static double requiredAreaSquareMeters(AnalysisSettings settings, int maxWaiting) {
		return settings.areaLimitSquareMetersPerPerson() * maxWaiting;
	}

	/** Number of persons that fit on an area at {@code squareMetersPerPerson} each, rounded down (§7.3). */
	public static int personsAtAreaLimit(double squareMeters, double squareMetersPerPerson) {
		return (int) Math.floor(squareMeters / squareMetersPerPerson + 1e-9);
	}

	/**
	 * Grade of the area per waiting person: A from the first area bound on, B from the second and so on, F below the fifth;
	 * a value exactly on a bound belongs to the better class (§7.3).
	 */
	public static Grade areaPerPerson(AnalysisSettings settings, double squareMetersPerPerson) {
		for (int i = 0; i < AnalysisSettings.BOUNDS; i++) {
			if (squareMetersPerPerson >= settings.areaBoundsSquareMeters().get(i)) {
				return GRADES[i];
			}
		}
		return Grade.F;
	}
}
