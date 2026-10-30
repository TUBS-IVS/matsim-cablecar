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

import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.events.CloseReason;
import org.matsim.vehicles.Vehicle;

/**
 * Outcome of one cabin visit, reported when the cabin may depart. {@code boarded}, {@code alighted},
 * {@code occupancy} and {@code stillWaiting} count companions as persons; {@code companionsOnBoard} is the companions'
 * share of the occupancy (§11.2).
 */
public record VisitSummary(Id<Vehicle> vehicleId, int boarded, int alighted, int occupancy, int stillWaiting,
		CloseReason reason, int companionsOnBoard) {
}
