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
import java.util.Set;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;

/**
 * The measures of one station and direction, that is one stop facility, as produced by the events analysis (§7.1).
 * Waits are in seconds. Each facility has one entry per route, identified by {@code routeId} and {@code stationId}.
 *
 * @param waits waiting time per person in seconds: service start minus queue entry (§7.1)
 * @param minutes one entry per clock minute of the run, in order
 * @param maxInside the largest number of people waiting inside the waiting area; equal to {@code maxWaiting} without
 *            a limit (§10.3)
 * @param maxOutside the largest number of people waiting outside; 0 without a limit
 * @param outsideWaits time outside in seconds of every person who walked in; people still outside at the end are not
 *            in it, because the walk-in event is missing for them
 */
public record StationMeasures(String stationId, String routeId, Id<TransitStopFacility> facilityId, int boardings,
		int alightings, List<Double> waits, List<Double> waitsUntilBoarded, List<Double> waitsUntilDeparture,
		int maxWaiting, int waitsOfLongTrips, int waitsOfOpenTrips, int cabinsLeftWithFreeSeatsWhileWaiting,
		int closedBySharingLimit, double meanOccupancyAtDeparture, List<Double> censoredMinimumWaits,
		List<MinuteStats> minutes, int maxInside, int maxOutside, List<Double> outsideWaits,
		Set<Id<Person>> lateArrivalAgents, int freeSeatStopsWithWaiting) {

	/** For tests only: a station without a waiting area limit, everybody waits inside, nobody outside. */
	public StationMeasures(String stationId, String routeId, Id<TransitStopFacility> facilityId, int boardings,
			int alightings, List<Double> waits, List<Double> waitsUntilBoarded, List<Double> waitsUntilDeparture,
			int maxWaiting, int waitsOfLongTrips, int waitsOfOpenTrips, int cabinsLeftWithFreeSeatsWhileWaiting,
			int closedBySharingLimit, double meanOccupancyAtDeparture, List<Double> censoredMinimumWaits,
			List<MinuteStats> minutes) {
		this(stationId, routeId, facilityId, boardings, alightings, waits, waitsUntilBoarded, waitsUntilDeparture,
				maxWaiting, waitsOfLongTrips, waitsOfOpenTrips, cabinsLeftWithFreeSeatsWhileWaiting,
				closedBySharingLimit, meanOccupancyAtDeparture, censoredMinimumWaits, minutes, maxWaiting, 0, List.of(), Set.of(), 0);
	}

	/** The number of people who walked in after waiting outside. */
	public int walkIns() {
		return outsideWaits.size();
	}

	/**
	 * Clock-minute values, then the waits of the people who entered the queue in this minute.
	 *
	 * @param entriesByGrade waits of trips under 60 min only, counted per Flesser grade (index 0 is A)
	 * @param waitingInside mean number waiting inside the waiting area; {@code meanWaiting} minus {@code waitingOutside}
	 * @param waitingOutside mean number waiting outside; 0 without a limit
	 */
	public record MinuteStats(int minute, int queueEntries, int servicesStarted, double meanWaiting, int maxWaiting,
			int waitingAtEnd, double meanInService, double meanWaitOfEntries, double maxWaitOfEntries,
			int waitsAtLeast20Min, int[] entriesByGrade, double waitingInside, double waitingOutside) {

		/** For tests only: a minute without a waiting area limit, everybody waits inside. */
		public MinuteStats(int minute, int queueEntries, int servicesStarted, double meanWaiting, int maxWaiting,
				int waitingAtEnd, double meanInService, double meanWaitOfEntries, double maxWaitOfEntries,
				int waitsAtLeast20Min, int[] entriesByGrade) {
			this(minute, queueEntries, servicesStarted, meanWaiting, maxWaiting, waitingAtEnd, meanInService,
					meanWaitOfEntries, maxWaitOfEntries, waitsAtLeast20Min, entriesByGrade, meanWaiting, 0.0);
		}
	}
}
