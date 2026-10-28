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

import java.util.List;
import org.matsim.api.core.v01.Id;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * The measures of one station and direction, that is one stop facility, as produced by the events analysis (§7.1).
 * Waits are in seconds. Each facility has one entry per route, identified by {@code routeId} and {@code stationId}.
 *
 * @param waits waiting time per person in seconds: service start minus queue entry (§7.1)
 * @param minutes one entry per clock minute of the run, in order
 */
public record StationMeasures(String stationId, String routeId, Id<TransitStopFacility> facilityId, int boardings,
		int alightings, List<Double> waits, List<Double> waitsUntilBoarded, List<Double> waitsUntilDeparture,
		int maxWaiting, int waitsOfLongTrips, int waitsOfOpenTrips, int cabinsLeftWithFreeSeatsWhileWaiting,
		int closedBySharingLimit, double meanOccupancyAtDeparture, List<Double> censoredMinimumWaits,
		List<MinuteStats> minutes) {

	/**
	 * Clock-minute values, then the waits of the people who entered the queue in this minute.
	 *
	 * @param entriesByGrade waits of trips under 60 min only, counted per Flesser grade (index 0 is A)
	 */
	public record MinuteStats(int minute, int queueEntries, int servicesStarted, double meanWaiting, int maxWaiting,
			int waitingAtEnd, double meanInService, double meanWaitOfEntries, double maxWaitOfEntries,
			int waitsAtLeast20Min, int[] entriesByGrade) {
	}
}
