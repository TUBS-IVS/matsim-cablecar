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

import java.nio.file.Path;
import java.util.List;

import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.simwrapper.Dashboard;
import org.matsim.simwrapper.DashboardProvider;
import org.matsim.simwrapper.SimWrapper;

/**
 * Adds the {@link CablecarDashboard} to every SimWrapper run that has a cable car, that is, whose config has the
 * {@code cablecar} group with a {@code cablecarFile}. Registered in
 * {@code META-INF/services/org.matsim.simwrapper.DashboardProvider}.
 */
public final class CablecarDashboardProvider implements DashboardProvider {

	@Override
	public List<Dashboard> getDashboards(Config config, SimWrapper simWrapper) {
		return hasCablecar(config) ? List.of(new CablecarDashboard(files(config))) : List.of();
	}

	/** The files of the run, which ends in the output directory, where the dashboard file is written too. */
	private static RunFiles files(Config config) {
		Path output = Path.of(config.controller().getOutputDirectory());
		return new RunFiles(output, output, output);
	}

	/** Whether the config has the cable car group with a specification file; it does not add the group if absent. */
	static boolean hasCablecar(Config config) {
		if (!config.getModules().containsKey(CablecarConfigGroup.GROUP_NAME)) {
			return false;
		}
		return ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile() != null;
	}
}
