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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.config.Config;
import org.matsim.core.utils.geometry.CoordinateTransformation;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.testcases.MatsimTestUtils;
import org.matsim.vehicles.Vehicle;

/** T21: the cabin trajectories on synthetic events at the stops of the grid specification. */
class CablecarTrajectoryExporterTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	private Config config;
	private CablecarSpecification spec;
	private CablecarServiceIndex index;
	private CablecarTrajectoryExporter exporter;

	@BeforeEach
	void setUp() {
		config = CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "grid-cablecar.xml");
		Scenario scenario = CreateCablecarGridExample.createScenario(config);
		spec = (CablecarSpecification) scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		index = CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
		exporter = new CablecarTrajectoryExporter(index, spec, config);
		exporter.reset(0);
	}

	@Test
	void t21ProgressIsMonotone() throws IOException {
		run("AC", 0, 100, 112, 340, 352, 600, 612);

		JsonNode feature = write().get(0);
		List<double[]> points = points(feature);
		assertThat(feature.get("properties").get("complete").asBoolean()).isTrue();
		assertThat(points).hasSize(7); // A twice, the vertex in AB, B twice, C twice
		for (int i = 1; i < points.size(); i++) {
			assertThat(points.get(i)[3]).isGreaterThanOrEqualTo(points.get(i - 1)[3]);
		}
		// the arc length along the route never decreases; the cabin runs A, vertex, B, C and does not turn back
		CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
		double[] arcs = new double[points.size()];
		Coord last = null;
		double length = 0;
		for (int i = 0; i < points.size(); i++) {
			Coord c = toWgs84Inverse(points.get(i), toWgs84);
			if (last != null) {
				length += Math.hypot(c.getX() - last.getX(), c.getY() - last.getY());
			}
			arcs[i] = length;
			last = c;
		}
		for (int i = 1; i < arcs.length; i++) {
			assertThat(arcs[i]).isGreaterThanOrEqualTo(arcs[i - 1]);
		}
		assertThat(arcs[arcs.length - 1]).isCloseTo(Math.hypot(750, 260) + Math.hypot(700, 240) + Math.hypot(1400, 500),
			within(1.0));
		// the stations are visited in order: only the dwell points repeat a position
		assertThat(arcs[1]).isEqualTo(arcs[0]);
	}

	@Test
	void t21EndpointsAreTheStations() throws IOException {
		run("AC", 0, 100, 112, 340, 352, 600, 612);

		List<double[]> points = points(write().get(0));
		CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
		Coord a = toWgs84.transform(new Coord(1050, 2000));
		Coord c = toWgs84.transform(new Coord(3900, 3000));
		assertThat(points.get(0)[0]).isCloseTo(a.getX(), within(1e-9));
		assertThat(points.get(0)[1]).isCloseTo(a.getY(), within(1e-9));
		assertThat(points.get(0)[2]).isEqualTo(80.0);
		assertThat(points.get(0)[3]).isEqualTo(100.0);
		assertThat(points.get(1)[3]).isEqualTo(112.0);
		double[] end = points.get(points.size() - 1);
		assertThat(end[0]).isCloseTo(c.getX(), within(1e-9));
		assertThat(end[1]).isCloseTo(c.getY(), within(1e-9));
		assertThat(end[2]).isEqualTo(0.0); // C has no height
		assertThat(end[3]).isEqualTo(612.0);
		// between the stops the vertex in AB is passed in proportion to its arc length
		double fraction = Math.hypot(750, 260) / (Math.hypot(750, 260) + Math.hypot(700, 240));
		assertThat(points.get(2)[3]).isCloseTo(112 + (340 - 112) * fraction, within(1e-9));
		assertThat(points.get(2)[2]).isEqualTo(112.0);
	}

	@Test
	void t21ReverseDirectionRunsBackwards() throws IOException {
		run("CA", 0, 100, 112, 340, 352, 600, 612);

		JsonNode feature = write().get(0);
		List<double[]> points = points(feature);
		CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
		Coord vertex = toWgs84.transform(new Coord(1800, 2260));
		// C twice, B twice, the vertex of AB between B and A, A twice; the BC part has no interior vertex
		assertThat(points).hasSize(7);
		assertThat(points.get(4)[0]).isCloseTo(vertex.getX(), within(1e-9));
		assertThat(points.get(4)[1]).isCloseTo(vertex.getY(), within(1e-9));
		assertThat(points.get(4)[3]).isBetween(352.0, 600.0);
		assertThat(feature.get("properties").get("route").asText()).isEqualTo("CA");
		assertThat(feature.get("properties").get("line").asText()).isEqualTo("L1");
	}

	@Test
	void t21MissingArrivalIsIncomplete() throws IOException {
		exporter.handleEvent(arrives("AC", 0, 0, 100));
		exporter.handleEvent(departs("AC", 0, 0, 112));

		JsonNode feature = write().get(0);
		List<double[]> points = points(feature);
		assertThat(feature.get("properties").get("complete").asBoolean()).isFalse();
		assertThat(points).hasSize(2);
		assertThat(points.get(1)[3]).isEqualTo(112.0);
		assertThat(points.get(1)[0]).isEqualTo(points.get(0)[0]);
		assertThat(points.get(1)[1]).isEqualTo(points.get(0)[1]);
		assertThat(feature.get("properties").get("vehicle").asText()).isEqualTo(CablecarIds.vehicle("AC", 0).toString());
		assertThat(feature.get("properties").get("heightsKnown").asBoolean()).isTrue(); // only AB, which has heights
	}

	@Test
	void unknownHeightsBecomeZeroAndAreFlagged() throws IOException {
		run("AC", 0, 100, 112, 340, 352, 600, 612);

		JsonNode feature = write().get(0);
		assertThat(feature.get("properties").get("heightsKnown").asBoolean()).isFalse(); // BC has no heights
	}

	@Test
	void singleVisitOnASectionWithoutHeightsIsFlagged() throws IOException {
		exporter.handleEvent(arrives("AC", 0, 1, 340)); // B starts section BC, which has no heights

		JsonNode feature = write().get(0);
		assertThat(feature.get("properties").get("heightsKnown").asBoolean()).isFalse();
		assertThat(feature.get("properties").get("complete").asBoolean()).isFalse();
		assertThat(points(feature)).hasSize(1);
	}

	@Test
	void visitsThatSkipAStopMakeTheRunIncompleteWithoutAborting() throws IOException {
		exporter.handleEvent(arrives("AC", 0, 0, 100));
		exporter.handleEvent(departs("AC", 0, 0, 112));
		exporter.handleEvent(arrives("AC", 0, 2, 600));
		run("AC", 1, 100, 112, 340, 352, 600, 612);

		JsonNode features = write();
		assertThat(features).hasSize(2);
		assertThat(features.get(0).get("properties").get("complete").asBoolean()).isFalse();
		assertThat(features.get(1).get("properties").get("complete").asBoolean()).isTrue();
	}

	@Test
	void runNotStartingAtTheFirstStopIsIncomplete() throws IOException {
		exporter.handleEvent(arrives("AC", 0, 1, 340));
		exporter.handleEvent(departs("AC", 0, 1, 352));
		exporter.handleEvent(arrives("AC", 0, 2, 600));

		assertThat(write().get(0).get("properties").get("complete").asBoolean()).isFalse();
	}

	@Test
	void resetDiscardsTheRunsOfThePreviousIteration() throws IOException {
		run("AC", 0, 100, 112, 340, 352, 600, 612);
		exporter.reset(1);

		assertThat(write()).isEmpty();
	}

	/**
	 * The exports go through MATSim's IOUtils: the trajectories are plain JSON, the animation is gzip chosen by the file
	 * extension, and both equal what Jackson and {@code GZIPOutputStream} wrote before. The directory has a space, as a
	 * Windows path can.
	 */
	@Test
	void theExportsThroughIoUtilsEqualTheDirectStreamOutput() throws IOException {
		run("AC", 0, 100, 112, 340, 352, 600, 612);
		java.nio.file.Path directory = java.nio.file.Files.createDirectories(
				java.nio.file.Path.of(utils.getOutputDirectory()).resolve("a directory with spaces"));
		String trajectories = directory.resolve("cablecar_trajectories.json").toString();
		String animation = directory.resolve(CablecarVehicleAnimationWriter.FILE).toString();

		exporter.write(trajectories);
		exporter.writeVehicles(animation);

		ObjectMapper mapper = new ObjectMapper();
		byte[] plain = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(trajectories));
		assertThat(plain).isEqualTo(mapper.writeValueAsBytes(mapper.readTree(plain)));
		byte[] gzipped = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(animation));
		byte[] json;
		try (java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(gzipped))) {
			json = in.readAllBytes();
		}
		assertThat(json).isEqualTo(mapper.writeValueAsBytes(mapper.readTree(json)));
		assertThat(mapper.readTree(json).get("trips")).hasSize(1);
		java.io.ByteArrayOutputStream old = new java.io.ByteArrayOutputStream();
		try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(old)) {
			out.write(json);
		}
		assertThat(gzipped).as("the file is the gzip stream the old code wrote").isEqualTo(old.toByteArray());
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	/** One run: arrival and departure times at the three stops in turn. */
	private void run(String route, int k, double... times) {
		for (int stop = 0; stop < 3; stop++) {
			exporter.handleEvent(arrives(route, k, stop, times[2 * stop]));
			exporter.handleEvent(departs(route, k, stop, times[2 * stop + 1]));
		}
	}

	private Id<TransitStopFacility> facility(String route, int k, int stop) {
		return index.forVehicle(CablecarIds.vehicle(route, k)).orElseThrow().route().stops().get(stop).facilityId();
	}

	private VehicleArrivesAtFacilityEvent arrives(String route, int k, int stop, double time) {
		Id<Vehicle> vehicle = CablecarIds.vehicle(route, k);
		return new VehicleArrivesAtFacilityEvent(time, vehicle, facility(route, k, stop), 0.0);
	}

	private VehicleDepartsAtFacilityEvent departs(String route, int k, int stop, double time) {
		Id<Vehicle> vehicle = CablecarIds.vehicle(route, k);
		return new VehicleDepartsAtFacilityEvent(time, vehicle, facility(route, k, stop), 0.0);
	}

	private JsonNode write() throws IOException {
		String file = utils.getOutputDirectory() + "cablecar_trajectories.json";
		exporter.write(file);
		JsonNode json = new ObjectMapper().readTree(new File(file));
		assertThat(json.get("type").asText()).isEqualTo("FeatureCollection");
		return json.get("features");
	}

	/** Approximate planar position in metres: the anchor transform is linear, so differences scale uniformly per axis. */
	private Coord toWgs84Inverse(double[] point, CoordinateTransformation toWgs84) {
		Coord origin = toWgs84.transform(new Coord(0, 0));
		Coord unit = toWgs84.transform(new Coord(1, 1));
		return new Coord((point[0] - origin.getX()) / (unit.getX() - origin.getX()),
			(point[1] - origin.getY()) / (unit.getY() - origin.getY()));
	}

	private static List<double[]> points(JsonNode feature) {
		assertThat(feature.get("geometry").get("type").asText()).isEqualTo("LineString");
		List<double[]> points = new ArrayList<>();
		for (JsonNode p : feature.get("geometry").get("coordinates")) {
			assertThat(p).hasSize(4);
			points.add(new double[] { p.get(0).asDouble(), p.get(1).asDouble(), p.get(2).asDouble(), p.get(3).asDouble() });
		}
		return points;
	}
}
