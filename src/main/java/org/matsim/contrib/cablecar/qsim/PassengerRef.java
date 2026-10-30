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
import org.matsim.api.core.v01.population.Person;

/**
 * A passenger on one leg of their plan. {@code companion} is 0 for the MATSim agent itself and 1 to n for the
 * companions the agent brings at a sample size below 1 (§11.2); a companion carries its agent's person id and leg.
 */
public record PassengerRef(Id<Person> personId, int legIndex, int companion) {

	public PassengerRef {
		if (companion < 0) {
			throw new IllegalArgumentException("the companion index must not be negative, but is " + companion);
		}
	}

	/** The agent itself, companion 0. */
	public static PassengerRef agent(Id<Person> personId, int legIndex) {
		return new PassengerRef(personId, legIndex, 0);
	}

	public boolean isCompanion() {
		return companion > 0;
	}

	/**
	 * The id of this passenger in the events and in the station state: the agent's person id, or
	 * {@code <agentId>#c<k>} for companion <i>k</i>.
	 */
	public Id<Person> id() {
		return isCompanion() ? Companions.companionId(personId, companion) : personId;
	}
}
