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

package org.matsim.contrib.cablecar.costs;

import java.util.Map;

/** The fare revenue of the iteration by transit line id. {@link org.matsim.contrib.cablecar.fare.PtFareHandler#revenueByLine} is one. */
@FunctionalInterface
public interface FareRevenue {

	/** No fare, no revenue. */
	FareRevenue NONE = Map::of;

	/** The revenue by transit line id; empty without a fare. */
	Map<String, Double> byLine();
}
