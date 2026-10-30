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

import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;

/**
 * The keyed draws of the companions (§11.2). At a sample size <i>f</i>, every agent who joins a cable car queue brings
 * 1/<i>f</i> − 1 companions and stands at a random position of its group. Both draws depend only on the global seed,
 * the person, the leg and the station, through {@link KeyedRandomDurationSource#uniform(long, String)} with the texts
 * {@code personId|legIndex|stationId|companions} and {@code personId|legIndex|stationId|position}.
 */
public final class Companions {

	/** Separates the agent's id from the companion index in a companion's person id. */
	public static final String ID_SEPARATOR = "#c";

	/** Below this distance, 1/f − 1 counts as a whole number, so a rounding error of 1/f draws nothing. */
	private static final double WHOLE_TOLERANCE = 1e-9;

	/**
	 * The smallest sample size, 0.1 %: 999 companions per agent. Below it the groups would grow without a sensible bound.
	 */
	public static final double MIN_SAMPLE_SIZE = 0.001;

	private Companions() {
	}

	/** Whether f lies in [{@value #MIN_SAMPLE_SIZE}, 1]; false for NaN. */
	public static boolean isValidSampleSize(double sampleSize) {
		return sampleSize >= MIN_SAMPLE_SIZE && sampleSize <= 1;
	}

	/**
	 * The number of companions: ⌊1/f − 1⌋, plus one if a keyed uniform draw falls below the fractional part, so the
	 * mean is exactly 1/f − 1. No draw if 1/f − 1 is a whole number, so f = 1 gives 0 and changes nothing.
	 *
	 * @throws IllegalArgumentException if f is not in [{@value #MIN_SAMPLE_SIZE}, 1]
	 */
	public static int count(double sampleSize, long seed, Id<Person> person, int legIndex, String stationId) {
		if (!isValidSampleSize(sampleSize)) {
			throw new IllegalArgumentException("the sample size must lie in [" + MIN_SAMPLE_SIZE + ", 1], but is "
					+ sampleSize);
		}
		double mean = 1 / sampleSize - 1;
		long whole = Math.round(mean);
		if (Math.abs(mean - whole) < WHOLE_TOLERANCE) {
			return Math.toIntExact(whole);
		}
		int n = Math.toIntExact((long) Math.floor(mean));
		double u = KeyedRandomDurationSource.uniform(seed, key(person, legIndex, stationId, "companions"));
		return u < mean - n ? n + 1 : n;
	}

	/** The agent's keyed position in its group, uniform from 0 to {@code groupSize} − 1; 0 without a draw if alone. */
	public static int agentPosition(int groupSize, long seed, Id<Person> person, int legIndex, String stationId) {
		if (groupSize < 1) {
			throw new IllegalArgumentException("a group holds at least the agent, but the size is " + groupSize);
		}
		if (groupSize == 1) {
			return 0;
		}
		double u = KeyedRandomDurationSource.uniform(seed, key(person, legIndex, stationId, "position"));
		return Math.min(groupSize - 1, (int) (u * groupSize));
	}

	/** The person id of companion <i>k</i> of the agent: {@code <agentId>#c<k>}. */
	public static Id<Person> companionId(Id<Person> agent, int k) {
		return Id.createPersonId(agent + ID_SEPARATOR + k);
	}

	private static String key(Id<Person> person, int legIndex, String stationId, String draw) {
		return person + "|" + legIndex + "|" + stationId + "|" + draw;
	}
}
