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

package org.matsim.contrib.cablecar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.matsim.contrib.cablecar.service.ServiceProcess.BOARDING;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;

class ServiceTimeRegistryTest {

	private final PassengerServiceTimeModel model = new PassengerServiceTimeModel() {
		@Override
		public double quantile(double u) {
			return 1.0;
		}

		@Override
		public double maxDuration() {
			return 1.0;
		}
	};

	private static final class CountingSource implements ServiceDurationSource {
		private final double[] values;
		private int calls;

		CountingSource(double... values) {
			this.values = values;
		}

		@Override
		public double draw(ServiceKey key, PassengerServiceTimeModel m) {
			return values[calls++];
		}

		int calls() {
			return calls;
		}
	}

	private static ServiceKey key(String person, ServiceProcess process) {
		return new ServiceKey(Id.create(person, Person.class), 1, "A", process);
	}

	@Test
	void retryKeepsTheDraw() {
		CountingSource src = new CountingSource(1.1, 2.2);
		ServiceTimeRegistry r = new ServiceTimeRegistry(src);
		assertThat(r.durationFor(key("p1", BOARDING), model)).isEqualTo(1.1);
		assertThat(r.durationFor(key("p1", BOARDING), model)).isEqualTo(1.1);
		assertThat(src.calls()).isEqualTo(1);
	}

	@Test
	void completionReleasesTheDraw() {
		CountingSource src = new CountingSource(1.1, 2.2);
		ServiceTimeRegistry r = new ServiceTimeRegistry(src);
		r.durationFor(key("p1", BOARDING), model);
		assertThat(r.openDraws()).isEqualTo(1);
		r.complete(key("p1", BOARDING));
		assertThat(r.openDraws()).isZero();
		assertThat(r.durationFor(key("p1", BOARDING), model)).isEqualTo(2.2);
	}
}
