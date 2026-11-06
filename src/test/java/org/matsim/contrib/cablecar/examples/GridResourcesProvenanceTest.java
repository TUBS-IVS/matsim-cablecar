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

package org.matsim.contrib.cablecar.examples;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * The pt-tutorial files under {@code src/main/resources/cablecar/grid/} are byte-identical copies of {@code org.matsim:matsim-examples:2026.0}
 * ({@code PROVENANCE.md} there); this test is the one place of their SHA-256.
 */
class GridResourcesProvenanceTest {

	static final Map<String, String> SHA256 = Map.of(
		"0.config.xml", "a9be392b5bd8d003a4bd264e62c3d57b5c9a861cb033069051628ce037f96561",
		"multimodalnetwork.xml", "cb91b78b1601cf854309738c1bbc23bd52497c443e95ec618cfbcd897b053ba2",
		"transitschedule.xml", "87fd74d2a0fbb20fa43e974404ea0b8f9a47bd2dbe9a9781161eb9141a85370b",
		"transitVehicles.xml", "131f82e6d719d4b635fe228c1ad07b1e9fbf77e86c3d219c4886a79aa5e05e79");

	@Test
	void theGridResourcesAreTheRecordedCopies() throws IOException, NoSuchAlgorithmException {
		for (Map.Entry<String, String> file : SHA256.entrySet()) {
			String resource = "/cablecar/grid/" + file.getKey();
			try (InputStream in = GridResourcesProvenanceTest.class.getResourceAsStream(resource)) {
				assertThat(in).as(resource).isNotNull();
				String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
				assertThat(sha).as(resource).isEqualTo(file.getValue());
			}
		}
	}
}
