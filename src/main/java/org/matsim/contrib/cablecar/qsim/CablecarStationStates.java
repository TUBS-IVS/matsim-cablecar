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

package org.matsim.contrib.cablecar.qsim;

import java.util.HashMap;
import java.util.Map;

import org.matsim.api.core.v01.Id;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/** The {@link CablecarStationState} of every stop facility, one per facility (§5.5). Not thread-safe. */
public final class CablecarStationStates {

	private final Map<Id<TransitStopFacility>, CablecarStationState> states = new HashMap<>();

	/** The state of the facility; created at the first request. */
	public CablecarStationState of(Id<TransitStopFacility> facility) {
		return states.computeIfAbsent(facility, f -> new CablecarStationState());
	}
}
