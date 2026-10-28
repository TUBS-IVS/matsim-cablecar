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

/**
 * Absolute times of one cabin visit at a stop (§5.1): arrival &lt;= alighting close &lt;= boarding open &lt; boarding close.
 * {@code boards} is false at a stop where boarding is off (the last station).
 */
public record VisitWindows(double arrival, double alightingClose, double boardingOpen, double boardingClose, boolean boards) {

	/** The time from which the cabin may depart. */
	public double departure() {
		return boards ? boardingClose : alightingClose;
	}
}
