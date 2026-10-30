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
 * the current counts, and sinks for what happened. Companions (§11.2) are no MATSim agents: the port keeps the
 * companions on board itself, by exit stop, and moves them without the engine.
 */
public interface StopServicePort {

	/** Moves the passenger, or the companion, out of the cabin. Returns false if the engine refused. */
	boolean completeAlighting(PassengerRef p, double now);

	/**
	 * Moves the passenger, or the companion, from the stop into the cabin. Returns false if the engine refused. The
	 * port checks that real passengers and companions together stay within the capacity.
	 */
	boolean completeBoarding(PassengerRef p, double now);

	/** Real passengers currently in the cabin, as the engine counts them. */
	int onBoard();

	/** Companions currently in the cabin (§11.2). */
	int companionsOnBoard();

	/** The companions on board whose exit is this stop, in the order they boarded; read at the first call of a visit. */
	List<PassengerRef> companionsLeaving();

	/** Passengers currently waiting at the stop, as the engine counts them: real persons only. */
	int waitingAtStop();

	/**
	 * The facility's full waiting list in FIFO order; people in service may be missing. Read at every call: the
	 * station builds its queue from it (K13, §11.2).
	 */
	List<PassengerRef> waitingList();

	/**
	 * The agent joined the queue with {@code count} companions and stands at {@code position} of its group (§11.2).
	 * Reported once, at the observation in which the agent joined, for groups with at least one companion.
	 */
	void companionsJoined(PassengerRef agent, int count, int position);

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
