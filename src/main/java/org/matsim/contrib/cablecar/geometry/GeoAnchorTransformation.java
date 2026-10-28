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

import org.matsim.api.core.v01.Coord;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.GeoAnchor;
import org.matsim.core.utils.geometry.CoordinateTransformation;

/**
 * Display transform for scenarios in a local or fictional CRS (design section 8): an equirectangular projection
 * around the {@code geoAnchor}, the geographic position of the coordinate origin. In degrees,
 * {@code lat = lat0 + y / R} and {@code lon = lon0 + x / (R cos lat0)}, with R = 6 371 000 m. The result is
 * (lon, lat), plus the height if there is one.
 */
public final class GeoAnchorTransformation implements CoordinateTransformation {

	static final double EARTH_RADIUS = 6_371_000.0;

	private final double lon0;
	private final double lat0;
	private final double cosLat0;

	public GeoAnchorTransformation(GeoAnchor anchor) {
		this.lon0 = anchor.lon();
		this.lat0 = anchor.lat();
		this.cosLat0 = Math.cos(Math.toRadians(anchor.lat()));
	}

	@Override
	public Coord transform(Coord coord) {
		double lat = lat0 + Math.toDegrees(coord.getY() / EARTH_RADIUS);
		double lon = lon0 + Math.toDegrees(coord.getX() / (EARTH_RADIUS * cosLat0));
		return coord.hasZ() ? new Coord(lon, lat, coord.getZ()) : new Coord(lon, lat);
	}
}
