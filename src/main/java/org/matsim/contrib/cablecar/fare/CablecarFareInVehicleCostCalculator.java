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

package org.matsim.contrib.cablecar.fare;

import com.google.inject.Inject;
import ch.sbb.matsim.routing.pt.raptor.DefaultRaptorInVehicleCostCalculator;
import ch.sbb.matsim.routing.pt.raptor.RaptorInVehicleCostCalculator;
import ch.sbb.matsim.routing.pt.raptor.RaptorParameters;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.vehicles.Vehicle;

/**
 * Lets SwissRailRaptor see the cable car surcharge. SwissRailRaptor passes the vehicle and takes the return value as the
 * cost of the whole ride from boarding, so a constant counts once per boarding. For a cabin this calculator adds
 * {@code cablecarSurcharge x marginalUtilityOfMoney} (a positive disutility) to the default in-vehicle cost; every other
 * vehicle costs what the default calculator says. It keeps no state, because the router factory is shared by all
 * routing threads. {@link FareModule} binds it only if the surcharge is above 0 and {@code surchargeInRouting} is on.
 * The global {@code marginalUtilityOfMoney} is used; values of single subpopulations are ignored.
 * <p>
 * Capacity learning: with {@code SwissRailRaptor.useCapacityConstraints} on, SwissRailRaptor's {@code OccupancyTracker}
 * would call this calculator too, because it is not the default one, and turn the difference to the default cost into a
 * {@code PersonScoreEvent} of the kind {@code pt-occupancy} (read from the bytecode of MATSim 2026.0). The surcharge would
 * enter the score a second time, next to the money event of {@link PtFareHandler}. The cable car surcharge therefore stays
 * out of routing while capacity learning is on, because OccupancyTracker would charge it into the score a second time:
 * {@link FareModule} does not bind this calculator then and warns under the code {@code FARE}.
 */
public final class CablecarFareInVehicleCostCalculator implements RaptorInVehicleCostCalculator {

	private final RaptorInVehicleCostCalculator delegate = new DefaultRaptorInVehicleCostCalculator();
	private final CablecarServiceIndex index;
	private final double surchargeUtils;

	@Inject
	public CablecarFareInVehicleCostCalculator(CablecarServiceIndex index, Config config) {
		this.index = index;
		double surcharge = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getFareParameters()
			.getCablecarSurcharge();
		this.surchargeUtils = surcharge * config.scoring().getMarginalUtilityOfMoney();
	}

	@Override
	public double getInVehicleCost(double inVehicleTime, double marginalUtilityOfTravelTime_utl_s, Person person,
			Vehicle vehicle, RaptorParameters parameters, RouteSegmentIterator iterator) {
		double cost = delegate.getInVehicleCost(inVehicleTime, marginalUtilityOfTravelTime_utl_s, person, vehicle, parameters,
			iterator);
		return vehicle != null && index.isCablecarVehicle(vehicle.getId()) ? cost + surchargeUtils : cost;
	}
}
