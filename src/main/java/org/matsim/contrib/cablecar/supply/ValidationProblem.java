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

package org.matsim.contrib.cablecar.supply;

/**
 * One problem or one warning found by the {@link CablecarScenarioValidator}.
 *
 * @param code the rule that is violated
 * @param location where, for example {@code route AC, stop B} or {@code config qsim}
 * @param message what is wrong, with the offending values
 */
public record ValidationProblem(Code code, String location, String message) {

	/**
	 * One code per rule. {@link #BOARDING_BUDGET} is only reported as a warning, {@link #WAITING_AREA} as a problem or,
	 * for a capacity below the cabin capacity, as a warning, all other codes as problems.
	 */
	public enum Code {
		MISSING_REFERENCE, WINDOW_ORDER, WHOLE_SECONDS, HEADWAY, ROUTE_DIRECTION, TRAVEL_TIME, ALIGHTING_BUDGET,
		BOARDING_SUPPORT, BOARDING_BUDGET, UNBOUNDED_PROFILE, NON_POSITIVE_DURATION, SHARING_RULE, WAITING_AREA,
		NOT_DETERMINISTIC, PASSENGER_MODE, MAIN_MODE, TIME_STEP, MOBSIM, THREADS, SAMPLE_SIZE, TRANSIT_OFF, GEO_TRANSFORM,
		TRANSFER_CALCULATION, START_TIME, TRUNCATION, PROFILE_PARAMETERS, FARE, ACCESS_TIME, TECHNOLOGY, COSTS
	}

	@Override
	public String toString() {
		return code + " at " + location + ": " + message;
	}
}
