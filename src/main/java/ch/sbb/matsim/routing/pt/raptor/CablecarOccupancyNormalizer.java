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

package ch.sbb.matsim.routing.pt.raptor;

import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.core.controler.events.IterationEndsEvent;
import org.matsim.core.controler.listener.IterationEndsListener;

/**
 * Workaround of matsim-cablecar for matsim-org/matsim-libs#5236 on MATSim 2026.0; it is not part of MATSim and is
 * deleted once the MATSim version contains the fix. It lives in SwissRailRaptor's package only to reach the
 * package-private occupancy data.
 * <p>
 * {@code OccupancyData.buildCache} reads the latest waiting start per departure as {@link OccupancyTracker} recorded
 * it and skips the normalization in {@code StopData.getSortedDepartures()}. At the end of each iteration, when the
 * mobsim and its after-mobsim processing are done and before the router builds the query cache in the next
 * replanning, this listener runs that normalization for every stop, so the cache is built from normalized values. The
 * normalization is idempotent.
 */
public final class CablecarOccupancyNormalizer implements IterationEndsListener {

	private static final Logger LOG = LogManager.getLogger(CablecarOccupancyNormalizer.class);

	private final OccupancyData occupancyData;

	@Inject
	public CablecarOccupancyNormalizer(OccupancyData occupancyData) {
		this.occupancyData = occupancyData;
	}

	@Override
	public void notifyIterationEnds(IterationEndsEvent event) {
		int stops = 0;
		// buildCache synchronizes on the same object
		synchronized (occupancyData) {
			for (OccupancyData.LineData line : occupancyData.lineData.values()) {
				for (OccupancyData.RouteData route : line.routeData.values()) {
					for (OccupancyData.StopData stop : route.stopData.values()) {
						stop.getSortedDepartures();
						stops++;
					}
				}
			}
		}
		LOG.info("normalized the occupancy data of {} route stops for the query cache (workaround for matsim-libs#5236)", stops);
	}

	/** Before all other iteration-ends listeners bound by modules, in case one of them asks the router. */
	@Override
	public double priority() {
		return Double.MAX_VALUE;
	}
}
