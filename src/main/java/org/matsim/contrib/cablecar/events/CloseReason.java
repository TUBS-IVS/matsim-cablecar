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

package org.matsim.contrib.cablecar.events;

/** Why a cabin visit closed. */
public enum CloseReason {
	/** The cabin left with every seat taken. */
	FULL,
	/** The queue head did not fit into the rest of the boarding window, so nobody behind it started. */
	HEAD_DID_NOT_FIT,
	/** The queue head declined the cabin under the sharing rule (§5.7), so the cabin left with free seats. */
	SHARING_LIMIT,
	/** Nobody eligible was waiting when the window closed. */
	QUEUE_EMPTY,
	/** Boarding is off at this stop; only alighting happened. */
	TERMINUS,
	/**
	 * The queue head was still walking in from the outside queue (§10.1) and could not start in time, so nobody behind it
	 * started and the cabin left with free seats.
	 */
	WALK_IN
}
