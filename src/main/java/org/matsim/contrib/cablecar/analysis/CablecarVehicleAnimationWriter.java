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

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.matsim.core.utils.io.IOUtils;

/**
 * Writes the cabin runs of an iteration, gzipped, in the data format of SimWrapper's {@code vehicles} view, the DRT vehicle
 * animation ({@code docs/dashboard.md} records the format and its sources):
 * <pre>
 * {"trips": [{"id": "...", "path": [[lon, lat], ...], "timestamps": [s, ...], "passengers": [1..3, ...], "vendor": 0, ...}],
 *  "drtRequests": []}
 * </pre>
 * {@code path}, {@code timestamps} and {@code passengers} have one entry per point; {@code passengers[i]} belongs to the
 * segment from point {@code i} to point {@code i + 1}. The viewer colours a moving cabin by {@code passengers}, but with
 * three colours only: 1 green, 2 yellow, 3 red, and every other value in its default green (a standing cabin is grey).
 * The value is therefore a colour code, not a number of persons: 2 (yellow) for an empty cabin, 1 (green) for a load up
 * to half its capacity, 3 (red) above. The extras {@code occupancy} (persons on board, same indexing) and
 * {@code capacity}, {@code line}, {@code route} and {@code complete} are ignored by the viewer. The points are those of
 * {@link CablecarTrajectoryExporter}, without the altitude.
 */
public final class CablecarVehicleAnimationWriter {

	public static final String FILE = "cablecar_vehicles.json.gz";

	/** The colour codes of a moving cabin in the viewer's icon layer. */
	static final int GREEN = 1;
	static final int YELLOW = 2;
	static final int RED = 3;

	/**
	 * One cabin run. {@code points} are {@code [lon, lat, altitude, time]}; {@code occupancy} has one entry per point and
	 * belongs to the segment that starts there.
	 */
	public record Run(String id, String line, String route, int capacity, boolean complete,
			List<List<Double>> points, List<Integer> occupancy) {
	}

	private CablecarVehicleAnimationWriter() {
	}

	/** The colour code of a cabin: yellow if empty, green up to half its capacity, red above. */
	static int colourCode(int occupancy, int capacity) {
		if (occupancy <= 0) {
			return YELLOW;
		}
		return 2 * occupancy <= capacity ? GREEN : RED;
	}

	/** Writes {@code runs} to {@code file}. */
	public static void write(List<Run> runs, String file) {
		List<Map<String, Object>> trips = new ArrayList<>();
		for (Run run : runs) {
			List<List<Double>> path = new ArrayList<>();
			List<Double> timestamps = new ArrayList<>();
			List<Integer> codes = new ArrayList<>();
			for (int i = 0; i < run.points().size(); i++) {
				List<Double> point = run.points().get(i);
				path.add(List.of(round(point.get(0), 1e6), round(point.get(1), 1e6)));
				timestamps.add(round(point.get(3), 10));
				codes.add(colourCode(run.occupancy().get(i), run.capacity()));
			}
			Map<String, Object> trip = new LinkedHashMap<>();
			trip.put("id", run.id());
			trip.put("path", path);
			trip.put("timestamps", timestamps);
			trip.put("passengers", codes);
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
			try (OutputStream out = IOUtils.getOutputStream(IOUtils.getFileUrl(file), false)) {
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
