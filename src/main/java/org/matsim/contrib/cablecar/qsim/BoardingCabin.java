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
import org.matsim.vehicles.Vehicle;

/** A cabin whose boarding window is open at a stop, as seen by the other cabins of that stop (§5.5). */
interface BoardingCabin {

	Id<Vehicle> vehicleId();

	double boardingClose();

	boolean hasFreeSeat();

	/**
	 * The earliest virtual time at which this cabin could start boarding the head:
	 * {@code max(channelFreeAt, boardingOpen, station.eligibleFrom(head), station.lastBoardingStart())}. The station gives
	 * the head to the boarding cabin with the smallest value, ties to the cabin that closes first (§5.5).
	 */
	double earliestStart(PassengerRef head);
}
