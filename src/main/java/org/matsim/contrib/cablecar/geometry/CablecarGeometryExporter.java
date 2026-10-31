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

package org.matsim.contrib.cablecar.geometry;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.geometry.CablecarGeometry.Tower;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.Config;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.geometry.CoordinateTransformation;
import org.matsim.core.utils.geometry.transformations.TransformationFactory;

/** Writes stations, alignments and towers as one GeoJSON FeatureCollection in WGS84 (design section 8). */
public final class CablecarGeometryExporter {

	public static final String FILE = "cablecar_geometry.geojson";

	private static final Logger LOG = LogManager.getLogger(CablecarGeometryExporter.class);

	private CablecarGeometryExporter() {
	}

	/**
	 * The transformation to WGS84: the {@code geoAnchor} if the specification gives one, otherwise the one that
	 * {@link TransformationFactory} finds for {@code global.coordinateSystem}.
	 *
	 * @throws IllegalArgumentException if there is no anchor and the CRS is fictional (Atlantis) or unknown to the factory
	 */
	public static CoordinateTransformation toWgs84(Config config, CablecarSpecification spec) {
		if (spec.geoAnchor() != null) {
			return new GeoAnchorTransformation(spec.geoAnchor());
		}
		String crs = config.global().getCoordinateSystem();
		if (crs == null || TransformationFactory.ATLANTIS.equals(crs)) {
			throw new IllegalArgumentException("the coordinate system '" + crs + "' is fictional and has no geoAnchor");
		}
		return TransformationFactory.getCoordinateTransformation(crs, TransformationFactory.WGS84);
	}

	public static void write(CablecarSpecification spec, CoordinateTransformation toWgs84, String file) {
		List<Map<String, Object>> features = new ArrayList<>();
		for (Station station : spec.stations()) {
			Map<String, Object> properties = new LinkedHashMap<>();
			properties.put("layer", "station");
			properties.put("id", station.id());
			properties.put("name", station.name());
			Coord coord = CablecarGeometry.stationCoord(station);
			features.add(feature("Point", position(toWgs84, coord, true), properties));
		}
		// towers are deduplicated by (x, y, height); the first tower at a position names the section
		Set<List<Double>> seenTowers = new HashSet<>();
		List<Map<String, Object>> towers = new ArrayList<>();
		for (Line line : spec.lines()) {
			for (Section section : line.sections()) {
				CablecarGeometry geometry = CablecarGeometry.of(spec, section, false);
				alignment(spec, line, section, geometry, toWgs84).ifPresent(features::add);
				for (Tower tower : geometry.towers()) {
					if (seenTowers.add(List.of(tower.coord().getX(), tower.coord().getY(), tower.heightAboveGround()))) {
						Map<String, Object> properties = new LinkedHashMap<>();
						properties.put("layer", "tower");
						properties.put("section", section.id());
						properties.put("heightAboveGround", tower.heightAboveGround());
						towers.add(feature("Point", position(toWgs84, tower.coord(), true), properties));
					}
				}
			}
		}
		features.addAll(towers);
		Map<String, Object> collection = new LinkedHashMap<>();
		collection.put("type", "FeatureCollection");
		collection.put("features", features);
		try {
			try (OutputStream out = IOUtils.getOutputStream(IOUtils.getFileUrl(file), false)) {
				new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(out, collection);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot write " + file, e);
		}
	}

	/** Empty, with a warning, if the section has one point after deduplication: a LineString needs two. */
	private static Optional<Map<String, Object>> alignment(CablecarSpecification spec, Line line, Section section,
			CablecarGeometry geometry, CoordinateTransformation toWgs84) {
		List<List<Double>> coordinates = new ArrayList<>();
		for (Coord vertex : geometry.vertices()) {
			coordinates.add(position(toWgs84, vertex, geometry.heightsConsistent()));
		}
		// the written coordinates stay as they are; only the count of distinct points over the whole section decides (a
		// point that repeats anywhere counts once, so A, B, A has two and is kept)
		long distinct = coordinates.stream().distinct().count();
		if (distinct < 2) {
			LOG.warn("cable car section '{}' is left out of {}: it has one point after deduplication", section.id(), FILE);
			return Optional.empty();
		}
		Station from = spec.station(section.fromStation());
		Station to = spec.station(section.toStation());
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("layer", "alignment");
		properties.put("line", line.id());
		properties.put("section", section.id());
		properties.put("from", section.fromStation());
		properties.put("to", section.toStation());
		properties.put("schematic", geometry.schematic());
		// the operational distance, as the supply builder takes it
		properties.put("distanceMeters", section.distanceMeters().orElse(Math.hypot(to.x() - from.x(), to.y() - from.y())));
		properties.put("geometricLength", geometry.length());
		return Optional.of(feature("LineString", coordinates, properties));
	}

	private static Map<String, Object> feature(String type, Object coordinates, Map<String, Object> properties) {
		Map<String, Object> geometry = new LinkedHashMap<>();
		geometry.put("type", type);
		geometry.put("coordinates", coordinates);
		Map<String, Object> feature = new LinkedHashMap<>();
		feature.put("type", "Feature");
		feature.put("geometry", geometry);
		feature.put("properties", properties);
		return feature;
	}

	/** [lon, lat] and, if requested and known, the height. */
	private static List<Double> position(CoordinateTransformation toWgs84, Coord coord, boolean withHeight) {
		Coord wgs84 = toWgs84.transform(coord);
		List<Double> position = new ArrayList<>(3);
		position.add(wgs84.getX());
		position.add(wgs84.getY());
		if (withHeight && coord.hasZ()) {
			position.add(coord.getZ());
		}
		return position;
	}
}
