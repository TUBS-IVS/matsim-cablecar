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

import org.matsim.contrib.cablecar.specification.CablecarSpecification.SharingRule;

/** The fill limit of a cabin visit under a sharing rule (§5.7). */
final class FillLimit {

	private FillLimit() {
	}

	/**
	 * L(q) of design §5.7: the party size up to {@code aloneUpToQueue}, the capacity from {@code fullFromQueue} on,
	 * and {@code p + floor((capacity - p) (q - qa) / (qf - qa))} in between. A null rule gives the capacity.
	 */
	static int of(SharingRule rule, int queuePressure, int capacity) {
		if (rule == null || queuePressure >= rule.fullFromQueue()) {
			return capacity;
		}
		int p = rule.partySize();
		if (queuePressure <= rule.aloneUpToQueue()) {
			return p;
		}
		return p + (capacity - p) * (queuePressure - rule.aloneUpToQueue())
				/ (rule.fullFromQueue() - rule.aloneUpToQueue());
	}
}
