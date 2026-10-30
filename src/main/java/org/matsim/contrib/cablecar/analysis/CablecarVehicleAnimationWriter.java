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

package org.matsim.contrib.cablecar.analysis;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Writes the cabin runs of an iteration, gzipped, in the data format of SimWrapper's {@code vehicles} view, the DRT vehicle
 * animation ({@code docs/dashboard.md} records the format and its sources):
 * <pre>
 * {"trips": [{"id": "...", "path": [[lon, lat], ...], "timestamps": [s, ...], "passengers": [0..4, ...], "vendor": 0, ...}],
 *  "drtRequests": []}
 * </pre>
 * {@code path}, {@code timestamps} and {@code passengers} have one entry per point; {@code passengers[i]} belongs to the
 * segment from point {@code i} to point {@code i + 1}. The viewer colours a cabin by {@code passengers}, and it knows the
 * colours 0 to 4 only, so the value is the load class of the cabin: 0 for an empty cabin, otherwise 1 to 4 for up to
 * 25, 50, 75 and 100 % of its capacity. The extras {@code occupancy} (persons on board, same indexing) and
 * {@code capacity}, {@code line}, {@code route} and {@code complete} are ignored by the viewer. The points are those of
 * {@link CablecarTrajectoryExporter}, without the altitude.
 */
public final class CablecarVehicleAnimationWriter {

	public static final String FILE = "cablecar_vehicles.json.gz";

	/** The viewer knows the passenger classes 0 to {@value}. */
	static final int MAX_CLASS = 4;

	/**
	 * One cabin run. {@code points} are {@code [lon, lat, altitude, time]}; {@code occupancy} has one entry per point and
	 * belongs to the segment that starts there.
	 */
	public record Run(String id, String line, String route, int capacity, boolean complete,
			List<List<Double>> points, List<Integer> occupancy) {
	}

	private CablecarVehicleAnimationWriter() {
	}

	/** The load class of a cabin: 0 if empty, else 1 to 4 for up to 25, 50, 75 and 100 % of its capacity. */
	static int loadClass(int occupancy, int capacity) {
		if (occupancy <= 0) {
			return 0;
		}
		if (capacity <= 0) {
			return MAX_CLASS;
		}
		return Math.min(MAX_CLASS, (int) Math.ceil(MAX_CLASS * (double) occupancy / capacity));
	}

	/** Writes {@code runs} to {@code file}. */
	public static void write(List<Run> runs, String file) {
		List<Map<String, Object>> trips = new ArrayList<>();
		for (Run run : runs) {
			List<List<Double>> path = new ArrayList<>();
			List<Double> timestamps = new ArrayList<>();
			List<Integer> classes = new ArrayList<>();
			for (int i = 0; i < run.points().size(); i++) {
				List<Double> point = run.points().get(i);
				path.add(List.of(round(point.get(0), 1e6), round(point.get(1), 1e6)));
				timestamps.add(round(point.get(3), 10));
				classes.add(loadClass(run.occupancy().get(i), run.capacity()));
			}
			Map<String, Object> trip = new LinkedHashMap<>();
			trip.put("id", run.id());
			trip.put("path", path);
			trip.put("timestamps", timestamps);
			trip.put("passengers", classes);
			trip.put("vendor", 0);
			trip.put("occupancy", run.occupancy());
			trip.put("capacity", run.capacity());
			trip.put("line", run.line());
			trip.put("route", run.route());
			trip.put("complete", run.complete());
			trips.add(trip);
		}
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("trips", trips);
		root.put("drtRequests", List.of());
		try {
			try (OutputStream out = new GZIPOutputStream(new FileOutputStream(file))) {
				new ObjectMapper().writeValue(out, root);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot write " + file, e);
		}
	}

	private static double round(double value, double scale) {
		return Math.round(value * scale) / scale;
	}
}
