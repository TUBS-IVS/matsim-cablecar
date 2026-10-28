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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;

import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.PointVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.StationVertex;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Vertex;

/**
 * The alignment of one section in the scenario CRS, for display only (design section 8). A section without
 * {@code <geometry>} is a straight line between its stations. Heights are used only if every vertex has one.
 */
public final class CablecarGeometry {

	/** A support tower; {@code z} is the height of the rope at the tower, if known. */
	public record Tower(Coord coord, OptionalDouble z, double heightAboveGround) {
	}

	private final List<Coord> vertices;
	private final List<Tower> towers;
	private final boolean schematic;
	private final boolean heightsConsistent;
	private final double[] cumulative;

	private CablecarGeometry(List<Coord> vertices, List<Tower> towers, boolean schematic) {
		this.vertices = List.copyOf(vertices);
		this.towers = List.copyOf(towers);
		this.schematic = schematic;
		this.heightsConsistent = vertices.stream().allMatch(Coord::hasZ);
		this.cumulative = new double[vertices.size()];
		for (int i = 1; i < cumulative.length; i++) {
			cumulative[i] = cumulative[i - 1] + distance(vertices.get(i - 1), vertices.get(i));
		}
	}

	/** The geometry of {@code section}, in travel direction; {@code reversed} for the opposite route. */
	public static CablecarGeometry of(CablecarSpecification spec, Section section, boolean reversed) {
		List<Coord> vertices = new ArrayList<>();
		List<Tower> towers = new ArrayList<>();
		boolean schematic = section.geometry().isEmpty();
		if (schematic) {
			vertices.add(stationCoord(spec.station(section.fromStation())));
			vertices.add(stationCoord(spec.station(section.toStation())));
		} else {
			for (Vertex vertex : section.geometry().get().vertices()) {
				if (vertex instanceof StationVertex station) {
					vertices.add(stationCoord(spec.station(station.stationId())));
				} else if (vertex instanceof PointVertex point) {
					Coord coord = point.z().isPresent() ? new Coord(point.x(), point.y(), point.z().getAsDouble())
						: new Coord(point.x(), point.y());
					vertices.add(coord);
					if (point.supportHeight().isPresent()) {
						towers.add(new Tower(coord, point.z(), point.supportHeight().getAsDouble()));
					}
				}
			}
		}
		if (vertices.size() < 2) {
			// the reader already guarantees two vertices; this guards specifications built in code
			throw new IllegalArgumentException("the geometry of section '" + section.id() + "' needs at least two vertices, but has "
				+ vertices.size());
		}
		if (reversed) {
			Collections.reverse(vertices);
			Collections.reverse(towers);
		}
		return new CablecarGeometry(vertices, towers, schematic);
	}

	static Coord stationCoord(Station station) {
		return station.z().isPresent() ? new Coord(station.x(), station.y(), station.z().getAsDouble())
			: new Coord(station.x(), station.y());
	}

	/** The vertices in travel direction, in the scenario CRS. */
	public List<Coord> vertices() {
		return vertices;
	}

	/** Whether the section has no {@code <geometry>} and is drawn as a straight line between its stations. */
	public boolean schematic() {
		return schematic;
	}

	/** Whether every vertex, the stations included, has a height. */
	public boolean heightsConsistent() {
		return heightsConsistent;
	}

	public List<Tower> towers() {
		return towers;
	}

	/** The 2-D arc length. */
	public double length() {
		return cumulative[cumulative.length - 1];
	}

	/** The point at the arc length {@code distanceAlong} from the start, clamped to the alignment; 2-D. */
	public Coord pointAt(double distanceAlong) {
		double[] at = locate(distanceAlong);
		Coord a = vertices.get((int) at[0]);
		Coord b = vertices.get((int) at[0] + 1);
		return new Coord(a.getX() + at[1] * (b.getX() - a.getX()), a.getY() + at[1] * (b.getY() - a.getY()));
	}

	/** The height at the arc length, interpolated; empty unless {@link #heightsConsistent()}. */
	public OptionalDouble heightAt(double distanceAlong) {
		if (!heightsConsistent) {
			return OptionalDouble.empty();
		}
		double[] at = locate(distanceAlong);
		double za = vertices.get((int) at[0]).getZ();
		double zb = vertices.get((int) at[0] + 1).getZ();
		return OptionalDouble.of(za + at[1] * (zb - za));
	}

	/** The segment index and the fraction within it for an arc length. */
	private double[] locate(double distanceAlong) {
		double d = Math.max(0, Math.min(distanceAlong, length()));
		int segment = 0;
		while (segment < vertices.size() - 2 && cumulative[segment + 1] < d) {
			segment++;
		}
		double segmentLength = cumulative[segment + 1] - cumulative[segment];
		double fraction = segmentLength > 0 ? (d - cumulative[segment]) / segmentLength : 0;
		return new double[] { segment, fraction };
	}

	private static double distance(Coord a, Coord b) {
		return Math.hypot(b.getX() - a.getX(), b.getY() - a.getY());
	}
}
