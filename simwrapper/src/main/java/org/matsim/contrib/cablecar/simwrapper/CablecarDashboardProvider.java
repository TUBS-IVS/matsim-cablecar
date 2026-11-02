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

import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.DashboardSettings;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.simwrapper.Dashboard;
import org.matsim.simwrapper.DashboardProvider;
import org.matsim.simwrapper.SimWrapper;

/**
 * Adds the {@link CablecarDashboard} to every SimWrapper run that has a cable car, that is, whose config has the
 * {@code cablecar} group with a {@code cablecarFile}, unless {@code cablecar.dashboard.enabled} is false. Registered in
 * {@code META-INF/services/org.matsim.simwrapper.DashboardProvider}.
 */
public final class CablecarDashboardProvider implements DashboardProvider {

	private static final Logger LOG = LogManager.getLogger(CablecarDashboardProvider.class);

	@Override
	public List<Dashboard> getDashboards(Config config, SimWrapper simWrapper) {
		if (!hasCablecar(config)) {
			return List.of();
		}
		if (!DashboardSettings.of(config).enabled()) {
			LOG.info("cablecar.dashboard.enabled is false: the run gets no cable car dashboard");
			return List.of();
		}
		return List.of(new CablecarDashboard(DashboardPlan.live(config)));
	}

	/** Whether the config has the cable car group with a specification file; it does not add the group if absent. */
	static boolean hasCablecar(Config config) {
		if (!config.getModules().containsKey(CablecarConfigGroup.GROUP_NAME)) {
			return false;
		}
		return ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile() != null;
	}
}
