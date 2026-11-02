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
import org.matsim.application.CommandSpec;
import org.matsim.application.MATSimAppCommand;
import org.matsim.application.options.InputOptions;
import org.matsim.application.options.OutputOptions;

import picocli.CommandLine;

/**
 * The command that makes the extra files of the dashboard ({@link DashboardData}). SimWrapper runs it when the run
 * ends, after the analysis files exist; the dashboard names its outputs when the run starts
 * ({@code analysis/cablecar/<file>}). {@code --analysis-dir} is the directory with the cable car analysis files
 * relative to the run directory, which is empty for a live run and {@code cablecar-reanalysis} for a re-analysed one.
 * The outputs are exactly {@link DashboardData#ALL}.
 */
@CommandLine.Command(name = "cablecar-dashboard-data", description = "Writes the extra files of the cable car dashboard")
@CommandSpec(requireRunDirectory = true, group = "cablecar", produces = { DashboardData.KPI_TILES, DashboardData.HISTORY,
	DashboardData.MODE_BEFORE, DashboardData.MAP_GEOJSON, DashboardData.MAP_STATIONS, DashboardData.MAP_SECTIONS,
	DashboardData.FLOW_STATIONS, DashboardData.LIVE_ROUTE, DashboardData.LIVE_STATIONS, DashboardData.LIVE_LABELS,
	DashboardData.SANKEY, DashboardData.OD_STATIONS, DashboardData.WAITING_POINTS,
	DashboardData.QUEUE_TOTAL, DashboardData.WAITS_TOTAL, DashboardData.STATION_SUMMARY, DashboardData.SECTION_HEATMAP,
	DashboardData.LINE_KPIS, DashboardData.ENERGY_HOURLY, DashboardData.SETUP, DashboardData.NETWORK_GZ,
	DashboardData.SCHEDULE_GZ, DashboardData.VEHICLES, DashboardData.TRANSFERS, DashboardData.COSTS })
public final class DashboardDataCommand implements MATSimAppCommand {

	@CommandLine.Mixin
	private final InputOptions input = InputOptions.ofCommand(DashboardDataCommand.class);

	@CommandLine.Mixin
	private final OutputOptions output = OutputOptions.ofCommand(DashboardDataCommand.class);

	@CommandLine.Option(names = "--analysis-dir", defaultValue = "", description = "Directory with the cable car analysis files, relative to the run directory")
	private String analysisDir;

	@Override
	public Integer call() {
		Path run = input.getRunDirectory();
		Path data = analysisDir == null || analysisDir.isEmpty() ? run : run.resolve(analysisDir);
		DashboardData.write(new RunFiles(run, data), output.getPath(DashboardData.KPI_TILES).getParent());
		return 0;
	}
}
