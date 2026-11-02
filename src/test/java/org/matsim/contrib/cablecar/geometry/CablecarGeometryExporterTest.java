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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.stream.StreamSupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.GeoAnchor;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.utils.geometry.transformations.IdentityTransformation;
import org.matsim.core.utils.geometry.transformations.TransformationFactory;
import org.matsim.testcases.MatsimTestUtils;

/** T20: the GeoJSON of the grid specification. */
class CablecarGeometryExporterTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private final CablecarSpecification spec = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/grid-cablecar.xml"));
	private final GeoAnchor anchor = spec.geoAnchor();

	@Test
	void t20GeojsonIsValidWgs84() throws IOException {
		JsonNode json = export();

		assertThat(json.get("type").asText()).isEqualTo("FeatureCollection");
		assertThat(allCoordinates(json)).isNotEmpty().allSatisfy(c -> {
			assertThat(c[0]).isBetween(-180.0, 180.0);
			assertThat(c[1]).isBetween(-90.0, 90.0);
		});
		Coord expected = new GeoAnchorTransformation(anchor).transform(new Coord(1050, 2000));
		assertThat(stationPoint(json, "A")).satisfies(c -> {
			assertThat(c[0]).isCloseTo(expected.getX(), within(1e-9));
			assertThat(c[1]).isCloseTo(expected.getY(), within(1e-9));
		});
	}

	@Test
	void anchorTransformationIsEquirectangularAroundTheAnchor() {
		GeoAnchorTransformation transformation = new GeoAnchorTransformation(anchor);

		Coord origin = transformation.transform(new Coord(0, 0));
		assertThat(origin.getX()).isCloseTo(anchor.lon(), within(1e-12));
		assertThat(origin.getY()).isCloseTo(anchor.lat(), within(1e-12));
		Coord moved = transformation.transform(new Coord(1000, 1000, 5.0));
		assertThat(moved.getY()).isCloseTo(anchor.lat() + 1000 / 6_371_000.0 * 180 / Math.PI, within(1e-12));
		assertThat(moved.getX()).isCloseTo(
				anchor.lon() + 1000 / (6_371_000.0 * Math.cos(Math.toRadians(anchor.lat()))) * 180 / Math.PI, within(1e-12));
		assertThat(moved.getZ()).isEqualTo(5.0);
	}

	@Test
	void anchorWinsOverTheConfiguredCrs() {
		Config config = ConfigUtils.createConfig();
		config.global().setCoordinateSystem(TransformationFactory.WGS84);

		assertThat(CablecarGeometryExporter.toWgs84(config, spec)).isInstanceOf(GeoAnchorTransformation.class);
	}

	@Test
	void t20TowersAreDeduplicatedAcrossDirections() throws IOException {
		// both routes (AC and CA) run through AB
		List<JsonNode> towers = features(export(), "tower");

		assertThat(towers).hasSize(1);
		assertThat(towers.get(0).get("properties").get("heightAboveGround").asDouble()).isEqualTo(30.0);
		assertThat(towers.get(0).get("properties").get("section").asText()).isEqualTo("AB");
		assertThat(towers.get(0).get("geometry").get("coordinates")).hasSize(3);
	}

	@Test
	void t20HeightsAreKeptAndMissingStayMissing() throws IOException {
		JsonNode json = export();

		JsonNode ab = alignment(json, "AB").get("geometry").get("coordinates");
		assertThat(StreamSupport.stream(ab.spliterator(), false).map(c -> c.get(2).asDouble()).toList())
				.containsExactly(80.0, 112.0, 95.0);
		JsonNode bc = alignment(json, "BC").get("geometry").get("coordinates");
		assertThat(bc).hasSize(2).allSatisfy(c -> assertThat(c).hasSize(2));
	}

	@Test
	void t20SectionWithoutGeometryIsSchematic() throws IOException {
		JsonNode json = export();

		assertThat(alignment(json, "BC").get("properties").get("schematic").asBoolean()).isTrue();
		assertThat(alignment(json, "AB").get("properties").get("schematic").asBoolean()).isFalse();
		JsonNode ab = alignment(json, "AB").get("properties");
		assertThat(ab.get("line").asText()).isEqualTo("L1");
		assertThat(ab.get("from").asText()).isEqualTo("A");
		assertThat(ab.get("to").asText()).isEqualTo("B");
		assertThat(ab.get("distanceMeters").asDouble()).isEqualTo(1540.0);
		assertThat(ab.get("geometricLength").asDouble()).isCloseTo(Math.hypot(750, 260) + Math.hypot(700, 240), within(1e-6));
		// no distanceMeters given: the operational distance is the straight line
		assertThat(alignment(json, "BC").get("properties").get("distanceMeters").asDouble())
				.isCloseTo(Math.hypot(1400, 500), within(1e-6));
	}

	@Test
	void stationsCarryIdAndName() throws IOException {
		List<JsonNode> stations = features(export(), "station");

		assertThat(stations).hasSize(3);
		assertThat(stations).anySatisfy(f -> {
			assertThat(f.get("properties").get("id").asText()).isEqualTo("A");
			assertThat(f.get("properties").get("name").asText()).isEqualTo("Valley");
			assertThat(f.get("geometry").get("type").asText()).isEqualTo("Point");
		});
	}

	/** K9b: a section whose two stations share one place has one point after deduplication, so it is left out. */
	@Test
	void aSectionWithOnePointAfterDeduplicationIsLeftOut() throws IOException {
		Station a = new Station("A", "A", 0, 0, OptionalDouble.empty(), 0, 0);
		Station b = new Station("B", "B", 0, 0, OptionalDouble.empty(), 0, 0);
		Station c = new Station("C", "C", 100, 0, OptionalDouble.empty(), 0, 0);
		Section same = new Section("AB", "A", "B", 30, OptionalDouble.empty(), Optional.empty());
		Section apart = new Section("BC", "B", "C", 30, OptionalDouble.empty(), Optional.empty());
		CablecarSpecification onePoint = new CablecarSpecification(null, List.of(), List.of(), List.of(), List.of(a, b, c),
				List.of(new Line("L1", "cab", Optional.empty(), List.of(same, apart), List.of())), List.of());
		String file = utils.getOutputDirectory() + "one_point_geometry.geojson";

		CablecarGeometryExporter.write(onePoint, new IdentityTransformation(), file);

		JsonNode json = new ObjectMapper().readTree(new File(file));
		assertThat(features(json, "alignment")).extracting(f -> f.get("properties").get("section").asText())
				.containsExactly("BC");
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	/** Through MATSim's IOUtils the file equals the indented Jackson output of before, also in a directory with a space. */
	@Test
	void theGeojsonThroughIoUtilsEqualsTheDirectOutputInADirectoryWithASpace() throws IOException {
		java.nio.file.Path directory = java.nio.file.Files.createDirectories(
				java.nio.file.Path.of(utils.getOutputDirectory()).resolve("a directory with spaces"));
		String file = directory.resolve("cablecar_geometry.geojson").toString();

		CablecarGeometryExporter.write(spec, new GeoAnchorTransformation(anchor), file);

		ObjectMapper mapper = new ObjectMapper().enable(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT);
		byte[] written = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(file));
		assertThat(written).isEqualTo(mapper.writeValueAsBytes(mapper.readTree(written)));
	}

	private JsonNode export() throws IOException {
		String file = utils.getOutputDirectory() + "cablecar_geometry.geojson";
		CablecarGeometryExporter.write(spec, new GeoAnchorTransformation(anchor), file);
		return new ObjectMapper().readTree(new File(file));
	}

	private static List<JsonNode> features(JsonNode json, String layer) {
		return StreamSupport.stream(json.get("features").spliterator(), false)
				.filter(f -> f.get("properties").get("layer").asText().equals(layer)).toList();
	}

	private static JsonNode alignment(JsonNode json, String section) {
		return features(json, "alignment").stream()
				.filter(f -> f.get("properties").get("section").asText().equals(section)).findFirst().orElseThrow();
	}

	private static double[] stationPoint(JsonNode json, String id) {
		JsonNode c = features(json, "station").stream().filter(f -> f.get("properties").get("id").asText().equals(id))
				.findFirst().orElseThrow().get("geometry").get("coordinates");
		return new double[] { c.get(0).asDouble(), c.get(1).asDouble() };
	}

	private static List<double[]> allCoordinates(JsonNode json) {
		List<double[]> all = new ArrayList<>();
		for (JsonNode feature : json.get("features")) {
			collect(feature.get("geometry").get("coordinates"), all);
		}
		return all;
	}

	private static void collect(JsonNode node, List<double[]> out) {
		if (node.get(0).isNumber()) {
			out.add(new double[] { node.get(0).asDouble(), node.get(1).asDouble() });
		} else {
			node.forEach(child -> collect(child, out));
		}
	}
}
