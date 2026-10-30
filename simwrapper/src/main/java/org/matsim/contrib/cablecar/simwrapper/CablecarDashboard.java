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

package org.matsim.contrib.cablecar.simwrapper;

import org.matsim.simwrapper.Dashboard;
import org.matsim.simwrapper.Header;
import org.matsim.simwrapper.Layout;
import org.matsim.simwrapper.SimWrapperConfigGroup;

/**
 * The cable car dashboard (design section 13): one dashboard with seven tabs. The tabs are created here and are
 * still empty; their views are added one tab at a time (see {@code docs/dashboard.md}).
 */
public final class CablecarDashboard implements Dashboard {

	/** The tabs, in order. Their titles are English. */
	public static final String[] TABS = { "Overview", "Live", "Stations", "Riders", "Operation & costs",
		"Convergence", "Setup" };

	@Override
	public void configure(Header header, Layout layout, SimWrapperConfigGroup configGroup) {
		header.tab = "Cable car";
		header.title = "Cable car";
		header.description = "Demand, service quality, operation and costs of the cable car lines";
		for (String tab : TABS) {
			layout.tab(tab);
		}
	}
}
