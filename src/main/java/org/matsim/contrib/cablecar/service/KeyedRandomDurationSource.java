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

import java.nio.charset.StandardCharsets;

import org.apache.commons.rng.simple.RandomSource;

/**
 * Draws service durations from a uniform number that depends only on the global seed and the
 * {@link ServiceKey}, never on the order of the draws.
 *
 * <p>Key function: let {@code h} be the FNV-1a 64-bit hash of the UTF-8 string
 * {@code personId|legIndex|stationId|process}, with {@code |c<k>} appended for companion <i>k</i> &gt; 0 (§11.2), so
 * the agent's own draws do not depend on the sample size. The uniform number is
 * {@code RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble()}.
 */
public final class KeyedRandomDurationSource implements ServiceDurationSource {

	private static final long FNV_OFFSET = 0xcbf29ce484222325L;
	private static final long FNV_PRIME = 0x100000001b3L;

	private final long globalSeed;

	public KeyedRandomDurationSource(long globalSeed) {
		this.globalSeed = globalSeed;
	}

	@Override
	public double draw(ServiceKey key, PassengerServiceTimeModel model) {
		return model.quantile(uniform(globalSeed, key));
	}

	static double uniform(long globalSeed, ServiceKey key) {
		String text = key.personId() + "|" + key.legIndex() + "|" + key.stationId() + "|" + key.process();
		if (key.companion() > 0) {
			text += "|c" + key.companion();
		}
		return uniform(globalSeed, text);
	}

	/**
	 * The uniform number in [0, 1) of a key text: the FNV-1a 64-bit hash of its UTF-8 bytes, XOR the global seed, seeds
	 * SplitMix64. The other keyed draws of the contrib (§11.2) use it with texts of their own.
	 */
	public static double uniform(long globalSeed, String text) {
		long h = FNV_OFFSET;
		for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
			h ^= (b & 0xffL);
			h *= FNV_PRIME;
		}
		return RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble();
	}
}
