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

package org.matsim.contrib.cablecar;

import ch.sbb.matsim.mobsim.qsim.SBBTransitModule;
import ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModule;
import org.matsim.contrib.cablecar.fare.FareModule;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.routing.RaptorOccupancyFixModule;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.Controler;
import org.matsim.vehicles.VehicleCapacity;
import org.matsim.vehicles.VehicleType;
import org.matsim.vehicles.Vehicles;

/**
 * The convenience helper of a runner, like {@code DrtControlerCreator}: {@link #install} puts everything a run with cable cars
 * needs on the controller, SBB's deterministic engine included. A runner can also do it by hand, the MATSim way: install
 * {@code SBBTransitModule}, select SBB's engine in the QSim components and add {@link CablecarModule} as an overriding
 * module; see docs/getting-started.md.
 */
public final class Cablecar {

	private static final Logger LOG = LogManager.getLogger(Cablecar.class);

	private Cablecar() {
	}

	/**
	 * Scales the passenger places of original transit vehicles in memory. Call once after loading the vehicles and
	 * before adding the cable cars. Set the sample size in the config separately for demand and fare reporting.
	 * The nearest total capacity (at least one for a usable type) is split in the original proportions, with ties
	 * going to seats.
	 */
	public static void scaleTransitVehicleCapacities(Vehicles vehicles, double sampleSize) {
		if (!CablecarConfigGroup.isValidSampleSize(sampleSize)) {
			throw new IllegalArgumentException("sampleSize must lie in [" + CablecarConfigGroup.MIN_SAMPLE_SIZE + ", 1], but is " + sampleSize);
		}
		if (sampleSize == 1) {
			return;
		}
		for (VehicleType type : vehicles.getVehicleTypes().values()) {
			VehicleCapacity capacity = type.getCapacity();
			long total = (long) capacity.getSeats() + capacity.getStandingRoom();
			if (total == 0) {
				LOG.warn("Sample {}: vehicle type {} has no seats and no standing room left", sampleSize, type.getId());
				continue;
			}
			long places = Math.max(1, Math.round(total * sampleSize));
			int seats = (int) ((places * capacity.getSeats() + total / 2) / total);
			LOG.info("Sample {}: vehicle type {} seats {} -> {}, standing room {} -> {}", sampleSize, type.getId(),
				capacity.getSeats(), seats, capacity.getStandingRoom(), places - seats);
			capacity.setSeats(seats);
			capacity.setStandingRoom((int) (places - seats));
		}
	}

	/**
	 * Installs SBB's transit module, switches the QSim from MATSim's {@code TransitQSimEngine} to SBB's deterministic
	 * transit engine (with the named component {@link CablecarQSimModule#STOP_HANDLER_LOG} if there is a cable car) and
	 * installs {@link CablecarModule}, but only if the scenario holds a {@link CablecarSpecification}; the module brings the
	 * fare and the workaround for matsim-org/matsim-libs#5236 with it. Without a cable car there is nothing to operate or
	 * analyse: it then installs {@link CostModule} if {@code cablecar.analysis} is on (the buses still get their costs),
	 * {@link FareModule} (it binds nothing with the fare off) and {@link RaptorOccupancyFixModule} (active with capacity
	 * constraints only). SwissRailRaptor is MATSim's default pt router and needs no step of its own. Call it after
	 * {@link CablecarSupplyBuilder#addCablecars} and before {@code controler.run()}; the config needs the {@code SBBPt} and
	 * {@code cablecar} groups.
	 */
	public static void install(Controler controler) {
		controler.addOverridingModule(new SBBTransitModule());
		boolean cablecars = controler.getScenario().getScenarioElement(CablecarSpecification.ELEMENT_NAME) != null;
		controler.configureQSimComponents(components -> {
			new SBBTransitEngineQSimModule().configure(components);
			if (cablecars) {
				components.addNamedComponent(CablecarQSimModule.STOP_HANDLER_LOG);
			}
		});
		if (cablecars) {
			// with the fare and the #5236 workaround
			controler.addOverridingModule(new CablecarModule());
			return;
		}
		if (ConfigUtils.addOrGetModule(controler.getConfig(), CablecarConfigGroup.class).isAnalysis()) {
			// no cable car analysis here, but the buses still get their costs
			controler.addOverridingModule(new CostModule(true));
		}
		controler.addOverridingModule(new FareModule(false));
		controler.addOverridingModule(new RaptorOccupancyFixModule());
	}
}
