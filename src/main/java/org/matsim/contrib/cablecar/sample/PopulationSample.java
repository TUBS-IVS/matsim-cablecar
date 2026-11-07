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

package org.matsim.contrib.cablecar.sample;

import java.util.ArrayList;
import java.util.List;

import ch.sbb.matsim.config.SwissRailRaptorConfigGroup;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.Scenario;
import org.matsim.api.core.v01.population.Person;
import org.matsim.api.core.v01.population.Population;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.vehicles.VehicleCapacity;
import org.matsim.vehicles.VehicleType;

/**
 * A population sample f in [0.001, 1]: the config ({@link #apply}), the persons ({@link #keep}) and the transit vehicle types
 * ({@link #scaleVehicleTypes}). The persons and vehicle types are sampled before the cable car supply is added, so the cable car types
 * keep the real cabin capacity; the companions of {@code cablecar.sampleSize} stand in for the persons that were removed.
 */
public final class PopulationSample {

	private static final Logger LOG = LogManager.getLogger(PopulationSample.class);

	private PopulationSample() {
	}

	/**
	 * The sample size f in the config: flow and storage capacity factors f and, with a cable car, {@code cablecar.sampleSize} f. Below 1
	 * capacity learning is switched off, because it does not support scaled vehicles with companions; a {@code --config:} override is
	 * applied afterwards, so an explicit {@code true} stays and the validator refuses the run.
	 */
	public static void apply(Config config, double f, boolean noCablecar) {
		config.qsim().setFlowCapFactor(f);
		config.qsim().setStorageCapFactor(f);
		if (!noCablecar) {
			ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).setSampleSize(f);
		}
		SwissRailRaptorConfigGroup raptor = ConfigUtils.addOrGetModule(config, SwissRailRaptorConfigGroup.class);
		if (f < 1 && raptor.isUseCapacityConstraints()) {
			raptor.setUseCapacityConstraints(false);
			LOG.info("Sample {}: swissRailRaptor.useCapacityConstraints set to false, capacity learning on scaled vehicles is not supported"
				+ " (a --config: override of it is applied afterwards)", f);
		}
	}

	/**
	 * Keeps a person if a keyed uniform draw of the seed and the person id is below f, and removes the others. The draw does not depend on
	 * the order of the population or on the other persons. The kept share is f with the usual binomial spread.
	 *
	 * @return the number of persons kept
	 */
	public static int keep(Population population, double f, long seed) {
		List<Id<Person>> remove = new ArrayList<>();
		for (Id<Person> id : population.getPersons().keySet()) {
			if (KeyedRandomDurationSource.uniform(seed, "sample|" + id) >= f) {
				remove.add(id);
			}
		}
		remove.forEach(population::removePerson);
		LOG.info("Sample {}: kept {} persons, removed {}", f, population.getPersons().size(), remove.size());
		return population.getPersons().size();
	}

	/**
	 * Multiplies seats and standing room of every transit vehicle type by f, rounded and at least 1 (a room of 0 stays 0). Types of
	 * the cable car supply are not in the schedule's vehicles at this point.
	 */
	public static void scaleVehicleTypes(Scenario scenario, double f) {
		for (VehicleType type : scenario.getTransitVehicles().getVehicleTypes().values()) {
			VehicleCapacity capacity = type.getCapacity();
			int seats = scaled(capacity.getSeats(), f);
			int standing = scaled(capacity.getStandingRoom(), f);
			LOG.info("Sample {}: vehicle type {} seats {} -> {}, standing room {} -> {}", f, type.getId(), capacity.getSeats(), seats,
				capacity.getStandingRoom(), standing);
			if (seats == 0 && standing == 0) {
				LOG.warn("Sample {}: vehicle type {} has no seats and no standing room left", f, type.getId());
			}
			capacity.setSeats(seats);
			capacity.setStandingRoom(standing);
		}
	}

	private static int scaled(int value, double f) {
		return value == 0 ? 0 : Math.max(1, (int) Math.round(value * f));
	}
}
