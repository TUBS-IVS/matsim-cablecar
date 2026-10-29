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

/**
 * Flesser's level of service for waiting time (design section 7.2, Table 3 of the paper) and for the waiting area
 * per person (section 7.3). All classes are pure functions.
 */
public final class FlesserLevelOfService {

	/** Letter grades from A (best) to F (worst). */
	public enum Grade {
		A, B, C, D, E, F
	}

	/** 20 min, the paper's acceptance bound (§7.2). */
	public static final double ACCEPTABLE_WAIT_SECONDS = 1200;

	/** The waiting-time classes apply to trips shorter than this (§7.2). */
	public static final double MAX_TRIP_SECONDS = 3600;

	private static final double REQUIRED_AREA_PER_PERSON = 0.30;

	private FlesserLevelOfService() {
	}

	/** Grade of a waiting time in unrounded seconds: A below 5 min, B below 10, C below 15, D below 20, E below 30, else F. */
	public static Grade waitingTime(double waitSeconds) {
		if (waitSeconds < 300) {
			return Grade.A;
		} else if (waitSeconds < 600) {
			return Grade.B;
		} else if (waitSeconds < 900) {
			return Grade.C;
		} else if (waitSeconds < 1200) {
			return Grade.D;
		} else if (waitSeconds < 1800) {
			return Grade.E;
		}
		return Grade.F;
	}

	/** Required waiting area: 0.30 m² per person times the maximum number of waiting persons (§7.3). */
	public static double requiredAreaSquareMeters(int maxWaiting) {
		return REQUIRED_AREA_PER_PERSON * maxWaiting;
	}

	/** Number of persons that fit on an area at 0.30 m² per person, the border between the area classes D and E (§7.3). */
	public static int personsAtAreaLimit(double squareMeters) {
		return (int) Math.floor(squareMeters / REQUIRED_AREA_PER_PERSON + 1e-9);
	}

	/** Grade of the area per waiting person; a value exactly on a bound belongs to the better class (§7.3). */
	public static Grade areaPerPerson(double squareMetersPerPerson) {
		if (squareMetersPerPerson >= 1.20) {
			return Grade.A;
		} else if (squareMetersPerPerson >= 0.90) {
			return Grade.B;
		} else if (squareMetersPerPerson >= 0.70) {
			return Grade.C;
		} else if (squareMetersPerPerson >= 0.30) {
			return Grade.D;
		} else if (squareMetersPerPerson >= 0.20) {
			return Grade.E;
		}
		return Grade.F;
	}
}
