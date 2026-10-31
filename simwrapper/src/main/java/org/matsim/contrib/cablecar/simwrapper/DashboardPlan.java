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

import java.util.Optional;
import java.util.OptionalInt;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.DashboardSettings;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.geometry.CoordinateTransformation;

/**
 * What the dashboard can count on: whether the per-iteration files of the analysis exist, where the stations are and how
 * many stops there are. A run that is starting has no file yet and does not know its last iteration (a termination
 * criterion may end it early), so the dashboard names no file of an iteration: {@link DashboardDataCommand} copies the ones
 * it shows from the last iteration the run has, when the run ends, and the dashboard names the copies
 * ({@link DashboardData#VEHICLES}, {@link DashboardData#TRANSFERS}, {@link DashboardData#COSTS}). The stations and the
 * stops a run that is starting has not written either, so its plan reads them from the specification the config names.
 */
public abstract class DashboardPlan {

	private static final Logger LOG = LogManager.getLogger(DashboardPlan.class);

	/** What the specification says about the stations: their mean position, and the number of stops. */
	private record Stations(Optional<double[]> center, OptionalInt stops) {
		static final Stations UNKNOWN = new Stations(Optional.empty(), OptionalInt.empty());
	}

	private final String analysisDir;

	private DashboardPlan(String analysisDir) {
		this.analysisDir = analysisDir;
	}

	/**
	 * The plan of a run that is starting (the provider path): every per-iteration file will be there if the cable car
	 * analysis is on, but the cabin animation only with {@code cablecar.writeVehicleAnimation} on. The last iteration always
	 * writes its files, whatever the analysis interval is, also when a termination criterion ends the run early.
	 */
	public static DashboardPlan live(Config config) {
		CablecarConfigGroup group = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		boolean analysis = group.isAnalysis() && group.getWriteAnalysisInterval() > 0;
		int iteration = config.controller().getLastIteration();
		AnalysisSettings settings = AnalysisSettings.of(config);
		DashboardSettings dashboard = DashboardSettings.of(config);
		return new DashboardPlan("") {
			private Stations stations; // read when first asked, once

			@Override
			public boolean analysis() {
				return analysis;
			}

			@Override
			public int iteration() {
				return iteration;
			}

			@Override
			public OptionalInt shownIteration() {
				return OptionalInt.empty();
			}

			@Override
			public boolean hasIterationFile(String name) {
				return analysis && (!name.equals(DashboardData.VEHICLES) || settings.writeVehicleAnimation());
			}

			@Override
			public AnalysisSettings settings() {
				return settings;
			}

			@Override
			public DashboardSettings dashboard() {
				return dashboard;
			}

			@Override
			public Optional<double[]> stationCenter() {
				return stations().center();
			}

			@Override
			public OptionalInt stopCount() {
				return stations().stops();
			}

			private Stations stations() {
				if (stations == null) {
					stations = readStations(config, group);
				}
				return stations;
			}
		};
	}

	/**
	 * The stations of the specification the config names. Unknown, with a warning, if it cannot be read: the dashboard is
	 * made before the run checks the specification, and must not stop the run with an error of its own.
	 */
	private static Stations readStations(Config config, CablecarConfigGroup group) {
		try {
			CablecarSpecification spec = CablecarReaderXMLv1.read(group.getCablecarFileURL(config.getContext()),
				group.getAutoAreaPerPersonSquareMeters());
			int stops = spec.lines().stream().flatMap(line -> line.routes().stream()).mapToInt(route -> route.stops().size())
				.sum();
			return new Stations(center(config, spec), OptionalInt.of(stops));
		} catch (RuntimeException e) {
			LOG.warn("The dashboard cannot read the cable car specification {}: its flow map is not centered on the stations,"
				+ " and its station charts get colors for a default number of stops. {}", group.getCablecarFile(), e.toString());
			return Stations.UNKNOWN;
		}
	}

	/** The mean position of the stations in WGS 84, by the transformation the geometry file of the run is written with. */
	private static Optional<double[]> center(Config config, CablecarSpecification spec) {
		if (spec.stations().isEmpty()) {
			return Optional.empty();
		}
		try {
			CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
			double lon = 0;
			double lat = 0;
			for (CablecarSpecification.Station station : spec.stations()) {
				Coord wgs84 = toWgs84.transform(new Coord(station.x(), station.y()));
				lon += wgs84.getX();
				lat += wgs84.getY();
			}
			return Optional.of(new double[] { lon / spec.stations().size(), lat / spec.stations().size() });
		} catch (IllegalArgumentException e) {
			LOG.warn("The dashboard cannot place the stations on the map, so its flow map is not centered on them: {}",
				e.getMessage());
			return Optional.empty();
		}
	}

	/**
	 * The plan for a finished run: the files that exist in {@code files}.
	 *
	 * @param analysisDir the analysis directory relative to the run directory, empty if it is the run directory
	 */
	public static DashboardPlan finished(RunFiles files, String analysisDir) {
		return new DashboardPlan(analysisDir) {
			@Override
			public boolean analysis() {
				return files.shownIteration().isPresent();
			}

			@Override
			public int iteration() {
				// the run's last iteration, also when an earlier one is shown: it sizes the colors of the charts over the iterations
				return files.lastIteration().orElse(0);
			}

			@Override
			public OptionalInt shownIteration() {
				return files.shownIteration().map(OptionalInt::of).orElse(OptionalInt.empty());
			}

			@Override
			public boolean hasIterationFile(String name) {
				return files.iterationFile(name).isPresent();
			}

			@Override
			public AnalysisSettings settings() {
				return files.analysisSettings();
			}

			@Override
			public DashboardSettings dashboard() {
				return files.dashboardSettings();
			}

			@Override
			public Optional<double[]> stationCenter() {
				return DashboardData.stationCenter(files);
			}

			@Override
			public OptionalInt stopCount() {
				return DashboardData.stopRows(files);
			}
		};
	}

	/** Whether the cable car analysis files will be, or are, there at all. */
	public abstract boolean analysis();

	/** The last iteration of the run (the planned one while the run starts), which sizes the charts over the iterations. */
	public abstract int iteration();

	/** The iteration whose files the per-iteration views show, if the plan knows it: a finished run's, not that of a run that starts. */
	public abstract OptionalInt shownIteration();

	/**
	 * Whether the run has, or will write, the file {@code name} (such as {@code cablecar_costs.csv}) in its last iteration.
	 * A view whose file the run cannot make is replaced by a text block.
	 */
	public abstract boolean hasIterationFile(String name);

	/**
	 * The settings of the analysis: of the config for a run that is starting, of its output config for a finished run. The
	 * views take the wait bounds and the bin from them.
	 */
	public abstract AnalysisSettings settings();

	/**
	 * The settings of the dashboard itself ({@code cablecar.dashboard}): of the config for a run that is starting, of its output
	 * config for a finished run.
	 */
	public abstract DashboardSettings dashboard();

	/**
	 * The mean position of the stations as {@code [lon, lat]} in WGS 84, if the plan knows it: a run that is starting reads
	 * its specification, a finished run its geometry file.
	 */
	public abstract Optional<double[]> stationCenter();

	/**
	 * The number of stops (a station and a direction), which is the number of rows of the station file and so the number of
	 * bars of a chart over the stations, if the plan knows it.
	 */
	public abstract OptionalInt stopCount();

	/** The arguments of the data command: where the analysis files are. */
	public String[] commandArgs() {
		return analysisDir.isEmpty() ? new String[0] : new String[] { "--analysis-dir", analysisDir };
	}
}
