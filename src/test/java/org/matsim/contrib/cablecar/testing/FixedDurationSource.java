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

package org.matsim.contrib.cablecar.testing;

import java.util.Map;

import org.matsim.contrib.cablecar.service.PassengerServiceTimeModel;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.service.ServiceKey;
import org.matsim.contrib.cablecar.service.ServiceProcess;

/** Test source with fixed durations; ignores the model. */
public final class FixedDurationSource implements ServiceDurationSource {

	private final Map<String, Double> boardingByPerson;
	private final double alighting;

	private FixedDurationSource(Map<String, Double> boardingByPerson, double alighting) {
		this.boardingByPerson = Map.copyOf(boardingByPerson);
		this.alighting = alighting;
	}

	public static FixedDurationSource of(Map<String, Double> boardingByPerson, double alighting) {
		return new FixedDurationSource(boardingByPerson, alighting);
	}

	@Override
	public double draw(ServiceKey key, PassengerServiceTimeModel model) {
		if (key.process() == ServiceProcess.ALIGHTING) {
			return alighting;
		}
		Double d = boardingByPerson.get(key.personId().toString());
		if (d == null) {
			throw new IllegalArgumentException("no boarding duration for person " + key.personId());
		}
		return d;
	}
}
