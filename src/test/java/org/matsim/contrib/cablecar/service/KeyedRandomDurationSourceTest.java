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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;

class KeyedRandomDurationSourceTest {

	private static List<ServiceKey> keys() {
		List<ServiceKey> keys = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			keys.add(new ServiceKey(Id.create("p" + i, Person.class), i % 5, "S" + (i % 7),
					i % 2 == 0 ? ServiceProcess.BOARDING : ServiceProcess.ALIGHTING));
		}
		return keys;
	}

	private static double[] draws(long seed, List<ServiceKey> keys) {
		return keys.stream().mapToDouble(k -> KeyedRandomDurationSource.uniform(seed, k)).toArray();
	}

	@Test
	void sameSeedGivesSameDraws() {
		assertThat(draws(4711, keys())).containsExactly(draws(4711, keys()));
	}

	@Test
	void otherSeedGivesOtherDraws() {
		double[] a = draws(4711, keys());
		double[] b = draws(4712, keys());
		int differ = 0;
		for (int i = 0; i < a.length; i++) {
			if (a[i] != b[i]) {
				differ++;
			}
		}
		assertThat(differ).isGreaterThanOrEqualTo(95);
	}

	@Test
	void drawsDoNotDependOnOrder() {
		List<ServiceKey> keys = keys();
		double[] forward = draws(4711, keys);
		List<ServiceKey> reversed = new ArrayList<>(keys);
		Collections.reverse(reversed);
		double[] backward = draws(4711, reversed);
		for (int i = 0; i < forward.length; i++) {
			assertThat(backward[forward.length - 1 - i]).isEqualTo(forward[i]);
		}
	}

	@Test
	void legIndexSeparatesDraws() {
		Id<Person> p = Id.create("p1", Person.class);
		double a = KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 1, "A", ServiceProcess.BOARDING));
		double b = KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 3, "A", ServiceProcess.BOARDING));
		assertThat(a).isNotEqualTo(b);
	}

	/** Literal computed independently in Python (FNV-1a 64 over the UTF-8 key, SplitMix64, 53-bit double). */
	@Test
	void goldenValueIsPinned() {
		Id<Person> p = Id.create("p1", Person.class);
		double u = KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 3, "A", ServiceProcess.BOARDING));
		assertThat(u).isEqualTo(0.33232165591295726);
	}

	/** Companion 0 is the agent and keeps the golden value; companion k hashes the agent's text plus {@code |c<k>}. */
	@Test
	void companionsHaveTheirOwnDraws() {
		Id<Person> p = Id.create("p1", Person.class);
		assertThat(KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 3, "A", ServiceProcess.BOARDING, 0)))
				.isEqualTo(0.33232165591295726)
				.isEqualTo(KeyedRandomDurationSource.uniform(4711, "p1|3|A|BOARDING"));
		double c1 = KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 3, "A", ServiceProcess.BOARDING, 1));
		double c2 = KeyedRandomDurationSource.uniform(4711, new ServiceKey(p, 3, "A", ServiceProcess.BOARDING, 2));
		assertThat(c1).isEqualTo(KeyedRandomDurationSource.uniform(4711, "p1|3|A|BOARDING|c1"))
				.isNotEqualTo(0.33232165591295726).isNotEqualTo(c2);
		assertThat(c2).isEqualTo(KeyedRandomDurationSource.uniform(4711, "p1|3|A|BOARDING|c2"));
	}
}
