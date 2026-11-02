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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;

/** The geometry of one section of the grid specification: A (1050, 2000) to B (2500, 2500) over a tower at (1800, 2260). */
class CablecarGeometryTest {

	private final CablecarSpecification spec = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/grid-cablecar.xml"));

	@Test
	void sectionWithGeometryIsNotSchematicAndKeepsItsHeights() {
		CablecarGeometry geometry = CablecarGeometry.of(spec, section("AB"), false);

		assertThat(geometry.schematic()).isFalse();
		assertThat(geometry.vertices()).hasSize(3);
		assertThat(geometry.heightsConsistent()).isTrue();
		assertThat(geometry.vertices()).extracting(Coord::getZ).containsExactly(80.0, 112.0, 95.0);
		assertThat(geometry.towers()).hasSize(1);
		assertThat(geometry.towers().get(0).heightAboveGround()).isEqualTo(30.0);
		assertThat(geometry.towers().get(0).z()).hasValue(112.0);
	}

	@Test
	void sectionWithoutGeometryIsASchematicStraightLine() {
		CablecarGeometry geometry = CablecarGeometry.of(spec, section("BC"), false);

		assertThat(geometry.schematic()).isTrue();
		assertThat(geometry.vertices()).hasSize(2);
		assertThat(geometry.towers()).isEmpty();
		assertThat(geometry.heightsConsistent()).isFalse();
		assertThat(geometry.heightAt(10)).isEmpty();
		assertThat(geometry.length()).isCloseTo(Math.hypot(1400, 500), within(1e-9));
	}

	@Test
	void reversedGeometryRunsBackwards() {
		List<Coord> forward = CablecarGeometry.of(spec, section("AB"), false).vertices();
		CablecarGeometry reversed = CablecarGeometry.of(spec, section("AB"), true);

		List<Coord> expected = new ArrayList<>(forward);
		Collections.reverse(expected);
		assertThat(reversed.vertices()).isEqualTo(expected);
		assertThat(reversed.towers()).hasSize(1);
		assertThat(reversed.length()).isCloseTo(CablecarGeometry.of(spec, section("AB"), false).length(), within(1e-9));
	}

	@Test
	void pointAtInterpolatesByArcLength() {
		CablecarGeometry geometry = CablecarGeometry.of(spec, section("AB"), false);
		double first = Math.hypot(750, 260);

		assertThat(geometry.length()).isCloseTo(first + Math.hypot(700, 240), within(1e-9));
		assertThat(geometry.pointAt(0).getX()).isCloseTo(1050, within(1e-9));
		assertThat(geometry.pointAt(0).getY()).isCloseTo(2000, within(1e-9));
		assertThat(geometry.pointAt(geometry.length()).getX()).isCloseTo(2500, within(1e-9));
		assertThat(geometry.pointAt(geometry.length()).getY()).isCloseTo(2500, within(1e-9));
		assertThat(geometry.pointAt(first).getX()).isCloseTo(1800, within(1e-9));
		assertThat(geometry.pointAt(first).getY()).isCloseTo(2260, within(1e-9));
		assertThat(geometry.pointAt(first / 2).getX()).isCloseTo(1425, within(1e-9));
		assertThat(geometry.heightAt(first / 2).getAsDouble()).isCloseTo(96.0, within(1e-9));
		assertThat(geometry.heightAt(first).getAsDouble()).isCloseTo(112.0, within(1e-9));
	}

	private Section section(String id) {
		return spec.lines().get(0).sections().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
	}
}
