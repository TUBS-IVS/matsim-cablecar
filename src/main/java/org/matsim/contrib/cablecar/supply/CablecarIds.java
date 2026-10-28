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

package org.matsim.contrib.cablecar.supply;

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Node;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;
import org.matsim.vehicles.VehicleType;

/** The ids of everything the supply builder generates. All of them start with {@value #PREFIX}. */
public final class CablecarIds {

	public static final String PREFIX = "cc_";

	private CablecarIds() {
	}

	public static Id<Node> node(String stationId) {
		return Id.createNodeId(PREFIX + stationId);
	}

	public static Id<Link> link(String routeId, int stopIndex) {
		return Id.createLinkId(PREFIX + routeId + "_" + stopIndex);
	}

	public static Id<TransitStopFacility> facility(String routeId, String stationId) {
		return Id.create(PREFIX + routeId + "_" + stationId, TransitStopFacility.class);
	}

	public static Id<TransitLine> line(String lineId) {
		return Id.create(PREFIX + lineId, TransitLine.class);
	}

	public static Id<TransitRoute> route(String routeId) {
		return Id.create(PREFIX + routeId, TransitRoute.class);
	}

	public static Id<Departure> departure(String routeId, int k) {
		return Id.create(PREFIX + routeId + "_" + k, Departure.class);
	}

	public static Id<Vehicle> vehicle(String routeId, int k) {
		return Id.createVehicleId(PREFIX + routeId + "_" + k);
	}

	public static Id<VehicleType> vehicleType(String cabinTypeId) {
		return Id.create(PREFIX + cabinTypeId, VehicleType.class);
	}
}
