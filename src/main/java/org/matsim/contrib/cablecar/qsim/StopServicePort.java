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

import java.util.List;

import org.matsim.contrib.cablecar.service.ServiceProcess;

/**
 * What the stop service needs from the transit engine at one stop for one cabin: moving passengers,
 * the current counts, and sinks for what happened.
 */
public interface StopServicePort {

	/** Moves the passenger out of the cabin. Returns false if the engine refused. */
	boolean completeAlighting(PassengerRef p, double now);

	/** Moves the passenger from the stop into the cabin. Returns false if the engine refused. */
	boolean completeBoarding(PassengerRef p, double now);

	/** Passengers currently in the cabin. */
	int onBoard();

	/** Passengers currently waiting at the stop. */
	int waitingAtStop();

	/**
	 * The facility's full waiting list in FIFO order, people in service included. Read only at stops with a sharing
	 * rule (§5.7).
	 */
	List<PassengerRef> waitingList();

	void serviceStarted(ServiceRecord record);

	/**
	 * The person waited outside the full waiting area from {@code outsideSince} and took a free place at the virtual
	 * time {@code virtualTime} (§10.1). Reported once, just before the person's boarding starts.
	 */
	void walkedIn(PassengerRef p, double outsideSince, double virtualTime);

	/** A queue head did not fit and keeps this draw for a later cabin. Called at most once per visit. */
	void durationAssigned(PassengerRef p, ServiceProcess process, double duration);

	void visitClosed(VisitSummary summary);
}
