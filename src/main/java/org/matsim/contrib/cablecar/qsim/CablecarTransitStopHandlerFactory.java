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

package org.matsim.contrib.cablecar.qsim;

import java.util.HashMap;
import java.util.Map;

import com.google.inject.Inject;
import com.google.inject.name.Named;
import org.matsim.api.core.v01.Message;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.config.StochasticSharing;
import org.matsim.contrib.cablecar.service.DistributionServiceTimeModel;
import org.matsim.contrib.cablecar.service.PassengerServiceTimeModel;
import org.matsim.contrib.cablecar.service.ServiceTimeRegistry;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.ProfileSpec;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.mobsim.qsim.pt.TransitStopAgentTracker;
import org.matsim.core.mobsim.qsim.pt.TransitStopHandler;
import org.matsim.core.mobsim.qsim.pt.TransitStopHandlerFactory;
import org.matsim.vehicles.Vehicle;

/**
 * Gives every cable car vehicle of the {@link CablecarServiceIndex} its own {@link CablecarTransitStopHandler} and
 * leaves every other vehicle to the delegate, the factory that would be used without the cable car module.
 * <p>
 * Not thread-safe: the handler counters and the shared service time models are plain fields. That holds because the
 * contrib requires one QSim thread ({@code qsim.numberOfThreads} = 1, validation code {@code THREADS}).
 */
public final class CablecarTransitStopHandlerFactory implements TransitStopHandlerFactory {

	/** Qualifier of the delegate factory binding. */
	public static final String DELEGATE = "cablecarDelegate";

	private final TransitStopHandlerFactory delegate;
	private final CablecarServiceIndex index;
	private final CablecarStationStates stations;
	private final ServiceTimeRegistry registry;
	private final EventsManager events;
	private final TransitStopAgentTracker tracker;
	private final double outsideWaitingUtilsPerHour;
	private final double sampleSize;
	private final long seed;
	private final StochasticSharing stochasticSharing;
	/** One model per profile, shared by all handlers of the QSim. */
	private final Map<ProfileSpec, PassengerServiceTimeModel> models = new HashMap<>();
	/** Handlers created for cabins and handlers delegated to the default factory; the QSim has one thread. */
	private int cabinHandlers;
	private int delegatedHandlers;

	@Inject
	CablecarTransitStopHandlerFactory(@Named(DELEGATE) TransitStopHandlerFactory delegate, CablecarServiceIndex index,
			CablecarStationStates stations, ServiceTimeRegistry registry, EventsManager events,
			TransitStopAgentTracker tracker, Config config) {
		this.delegate = delegate;
		this.index = index;
		this.stations = stations;
		this.registry = registry;
		this.events = events;
		this.tracker = tracker;
		CablecarConfigGroup cablecar = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class);
		this.outsideWaitingUtilsPerHour = cablecar.getOutsideWaitingUtilsPerHour();
		this.sampleSize = cablecar.getSampleSize();
		this.stochasticSharing = cablecar.getStochasticSharing().orElse(null);
		this.seed = config.global().getRandomSeed();
	}

	@Override
	public TransitStopHandler createTransitStopHandler(Vehicle vehicle) {
		return index.forVehicle(vehicle.getId())
				.<TransitStopHandler> map(service -> {
					cabinHandlers++;
					return new CablecarTransitStopHandler(service, stations, registry, events, tracker, this::model,
							outsideWaitingUtilsPerHour, sampleSize, seed, stochasticSharing);
				})
				.orElseGet(() -> {
					delegatedHandlers++;
					return delegate.createTransitStopHandler(vehicle);
				});
	}

	/** Handlers created for cabins so far in this QSim. */
	public int cabinHandlers() {
		return cabinHandlers;
	}

	/** Handlers delegated to the default factory so far in this QSim. */
	public int delegatedHandlers() {
		return delegatedHandlers;
	}

	/** DSim restores handlers from messages; cable car handlers never produce one, so this is always the delegate. */
	@Override
	public TransitStopHandler createTransitStopHandler(Message message) {
		return delegate.createTransitStopHandler(message);
	}

	private PassengerServiceTimeModel model(ProfileSpec profile) {
		return models.computeIfAbsent(profile, DistributionServiceTimeModel::of);
	}
}
