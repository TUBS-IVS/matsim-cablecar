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
import java.util.OptionalDouble;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Coord;
import org.matsim.api.core.v01.Id;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEvent;
import org.matsim.contrib.cablecar.events.CablecarStopVisitClosedEventHandler;
import org.matsim.contrib.cablecar.geometry.CablecarGeometry;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryExporter;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.CablecarService;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex.StopTemplate;
import org.matsim.core.api.experimental.events.VehicleArrivesAtFacilityEvent;
import org.matsim.core.api.experimental.events.VehicleDepartsAtFacilityEvent;
import org.matsim.core.api.experimental.events.handler.VehicleArrivesAtFacilityEventHandler;
import org.matsim.core.api.experimental.events.handler.VehicleDepartsAtFacilityEventHandler;
import org.matsim.core.config.Config;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.geometry.CoordinateTransformation;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/**
 * Writes the cabin runs of an iteration as GeoJSON in the kepler.gl trip format (design section 8.2): one
 * {@code Feature} per run with a {@code LineString} of {@code [lon, lat, altitude, time]} points. A station appears at
 * its arrival and at its departure time. Every vertex of the section between two stops appears at the time that is
 * proportional to its arc length. The altitude is the height of the alignment where known and 0 elsewhere (kepler.gl
 * needs four values per point); {@code heightsKnown} says whether every section of the run has heights. A run
 * that ends in a departure without a following arrival ends at that departure and has {@code complete=false}.
 *
 * <p>
 * It also remembers the occupancy of the cabin on the way out of every stop (the {@code occupancy} of the visit's
 * {@link CablecarStopVisitClosedEvent}, companions included), for the vehicle animation
 * ({@link CablecarVehicleAnimationWriter}, {@link #writeVehicles}).
 */
public final class CablecarTrajectoryExporter implements VehicleArrivesAtFacilityEventHandler,
		VehicleDepartsAtFacilityEventHandler, CablecarStopVisitClosedEventHandler {

	private static final Logger LOG = LogManager.getLogger(CablecarTrajectoryExporter.class);

	public static final String FILE = "cablecar_trajectories.json";

	/** The visit of one stop; unknown times are {@code NaN}. */
	private static final class Visit {
		final int stop;
		double arrival = Double.NaN;
		double departure = Double.NaN;
		/** Persons on board when the cabin may depart; 0 if the visit was not closed in the events. */
		int occupancy;

		Visit(int stop) {
			this.stop = stop;
		}
	}

	private final CablecarServiceIndex index;
	private final CablecarSpecification spec;
	private final Config config;
	private final Map<Id<Vehicle>, List<Visit>> runs = new LinkedHashMap<>();

	@Inject
	public CablecarTrajectoryExporter(CablecarServiceIndex index, CablecarSpecification spec, Config config) {
		this.index = index;
		this.spec = spec;
		this.config = config;
	}

	@Override
	public void reset(int iteration) {
		runs.clear();
	}

	@Override
	public void handleEvent(VehicleArrivesAtFacilityEvent event) {
		StopTemplate stop = stop(event.getVehicleId(), event.getFacilityId());
		if (stop != null) {
			List<Visit> visits = runs.computeIfAbsent(event.getVehicleId(), v -> new ArrayList<>());
			Visit visit = new Visit(stop.index());
			visit.arrival = event.getTime();
			visits.add(visit);
		}
	}

	@Override
	public void handleEvent(VehicleDepartsAtFacilityEvent event) {
		StopTemplate stop = stop(event.getVehicleId(), event.getFacilityId());
		if (stop != null) {
			List<Visit> visits = runs.computeIfAbsent(event.getVehicleId(), v -> new ArrayList<>());
			Visit last = visits.isEmpty() ? null : visits.get(visits.size() - 1);
			if (last == null || last.stop != stop.index() || !Double.isNaN(last.departure)) {
				// a departure without a seen arrival: the visit has only its departure time
				last = new Visit(stop.index());
				visits.add(last);
			}
			last.departure = event.getTime();
		}
	}

	@Override
	public void handleEvent(CablecarStopVisitClosedEvent event) {
		List<Visit> visits = runs.get(event.getVehicleId());
		Visit last = visits == null || visits.isEmpty() ? null : visits.get(visits.size() - 1);
		StopTemplate stop = stop(event.getVehicleId(), event.getStopId());
		if (last != null && stop != null && last.stop == stop.index()) {
			last.occupancy = event.getOccupancy();
		}
	}

	private StopTemplate stop(Id<Vehicle> vehicle, Id<TransitStopFacility> facility) {
		return index.isCablecarVehicle(vehicle) ? index.stopFor(facility).orElse(null) : null;
	}

	/** Writes the runs of this iteration to {@code file}. */
	public void write(String file) {
		CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
		List<Map<String, Object>> features = new ArrayList<>();
		for (Map.Entry<Id<Vehicle>, List<Visit>> run : runs.entrySet()) {
			features.add(feature(run.getKey(), run.getValue(), toWgs84));
		}
		Map<String, Object> collection = new LinkedHashMap<>();
		collection.put("type", "FeatureCollection");
		collection.put("features", features);
		try {
			try (OutputStream out = IOUtils.getOutputStream(IOUtils.getFileUrl(file), false)) {
				new ObjectMapper().writeValue(out, collection);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("cannot write " + file, e);
		}
	}

	/** Writes the runs of this iteration to {@code file} in the format of SimWrapper's vehicle animation. */
	public void writeVehicles(String file) {
		CoordinateTransformation toWgs84 = CablecarGeometryExporter.toWgs84(config, spec);
		List<CablecarVehicleAnimationWriter.Run> animated = new ArrayList<>();
		for (Map.Entry<Id<Vehicle>, List<Visit>> run : runs.entrySet()) {
			CablecarService service = index.forVehicle(run.getKey()).orElseThrow();
			Trajectory trajectory = trajectory(service, run.getValue(), toWgs84);
			animated.add(new CablecarVehicleAnimationWriter.Run(run.getKey().toString(), service.route().lineId(),
				service.route().routeId(), service.route().capacity(), trajectory.complete, trajectory.points,
				trajectory.occupancy));
		}
		CablecarVehicleAnimationWriter.write(animated, file);
	}

	/** The points of one run and what is known about them. */
	private static final class Trajectory {
		final List<List<Double>> points = new ArrayList<>();
		/** The occupancy of the segment that starts at the point of the same index. */
		final List<Integer> occupancy = new ArrayList<>();
		boolean heightsKnown = true;
		boolean complete = true;

		void add(List<Double> point, int occupancy) {
			points.add(point);
			this.occupancy.add(occupancy);
		}
	}

	private Map<String, Object> feature(Id<Vehicle> vehicle, List<Visit> visits, CoordinateTransformation toWgs84) {
		CablecarService service = index.forVehicle(vehicle).orElseThrow();
		Trajectory trajectory = trajectory(service, visits, toWgs84);
		Map<String, Object> properties = new LinkedHashMap<>();
		properties.put("vehicle", vehicle.toString());
		properties.put("line", service.route().lineId());
		properties.put("route", service.route().routeId());
		properties.put("complete", trajectory.complete);
		properties.put("heightsKnown", trajectory.heightsKnown);
		Map<String, Object> geometry = new LinkedHashMap<>();
		geometry.put("type", "LineString");
		geometry.put("coordinates", trajectory.points);
		Map<String, Object> feature = new LinkedHashMap<>();
		feature.put("type", "Feature");
		feature.put("geometry", geometry);
		feature.put("properties", properties);
		return feature;
	}

	/** The points of a run, with its {@code complete} and {@code heightsKnown} flags set. */
	private Trajectory trajectory(CablecarService service, List<Visit> visits, CoordinateTransformation toWgs84) {
		List<StopTemplate> stops = service.route().stops();
		Line line = spec.lines().stream().filter(l -> l.id().equals(service.route().lineId())).findFirst().orElseThrow();
		Trajectory trajectory = new Trajectory();

		for (int i = 0; i < visits.size(); i++) {
			Visit visit = visits.get(i);
			addStation(trajectory, line, stops, visit, toWgs84);
			if (i + 1 < visits.size()) {
				addSection(trajectory, line, stops, visit, visits.get(i + 1), toWgs84);
			}
		}
		Visit first = visits.get(0);
		Visit last = visits.get(visits.size() - 1);
		trajectory.complete = trajectory.complete && first.stop == 0 && last.stop == stops.size() - 1
			&& !Double.isNaN(last.arrival);
		return trajectory;
	}

	/** The station at its arrival and, if the cabin has left, at its departure. */
	private void addStation(Trajectory trajectory, Line line, List<StopTemplate> stops, Visit visit,
			CoordinateTransformation toWgs84) {
		// the station lies at the start of the next section, or at the end of the previous one at the last stop
		boolean lastStop = visit.stop == stops.size() - 1;
		CablecarGeometry section = lastStop ? geometry(line, stops, visit.stop - 1, visit.stop)
			: geometry(line, stops, visit.stop, visit.stop + 1);
		if (section == null) {
			trajectory.complete = false;
			return;
		}
		trajectory.heightsKnown &= section.heightsConsistent();
		Position at = position(section, lastStop ? section.length() : 0, toWgs84);
		double arrival = Double.isNaN(visit.arrival) ? visit.departure : visit.arrival;
		trajectory.add(point(at, arrival), visit.occupancy);
		if (!Double.isNaN(visit.departure)) {
			trajectory.add(point(at, visit.departure), visit.occupancy);
		}
	}

	/** The vertices between two visited stops, timed in proportion to their arc length. */
	private void addSection(Trajectory trajectory, Line line, List<StopTemplate> stops, Visit from, Visit to,
			CoordinateTransformation toWgs84) {
		CablecarGeometry section = to.stop == from.stop + 1 ? geometry(line, stops, from.stop, to.stop) : null;
		if (section == null) {
			LOG.warn("the run has no section between its visited stops {} and {}; the trajectory is incomplete",
				stops.get(from.stop).stationId(), stops.get(to.stop).stationId());
			trajectory.complete = false;
			return;
		}
		trajectory.heightsKnown &= section.heightsConsistent();
		double departure = Double.isNaN(from.departure) ? from.arrival : from.departure;
		double arrival = Double.isNaN(to.arrival) ? to.departure : to.arrival;
		List<Coord> vertices = section.vertices();
		double length = section.length();
		double s = 0;
		for (int v = 1; v < vertices.size() - 1; v++) {
			s += Math.hypot(vertices.get(v).getX() - vertices.get(v - 1).getX(),
				vertices.get(v).getY() - vertices.get(v - 1).getY());
			double fraction = length > 0 ? s / length : 0;
			trajectory.add(point(position(section, s, toWgs84), departure + (arrival - departure) * fraction),
				from.occupancy);
		}
	}

	/** The geometry of the section between two consecutive stops, reversed if the route runs against the section. */
	private CablecarGeometry geometry(Line line, List<StopTemplate> stops, int fromStop, int toStop) {
		String from = stops.get(fromStop).stationId();
		String to = stops.get(toStop).stationId();
		for (Section section : line.sections()) {
			if (section.fromStation().equals(from) && section.toStation().equals(to)) {
				return CablecarGeometry.of(spec, section, false);
			}
			if (section.fromStation().equals(to) && section.toStation().equals(from)) {
				return CablecarGeometry.of(spec, section, true);
			}
		}
		LOG.warn("line {} has no section between {} and {}", line.id(), from, to);
		return null;
	}

	private record Position(double lon, double lat, double altitude) {
	}

	private static Position position(CablecarGeometry geometry, double distanceAlong, CoordinateTransformation toWgs84) {
		Coord wgs84 = toWgs84.transform(geometry.pointAt(distanceAlong));
		OptionalDouble height = geometry.heightAt(distanceAlong);
		return new Position(wgs84.getX(), wgs84.getY(), height.orElse(0));
	}

	private static List<Double> point(Position position, double time) {
		return List.of(position.lon(), position.lat(), position.altitude(), time);
	}
}
