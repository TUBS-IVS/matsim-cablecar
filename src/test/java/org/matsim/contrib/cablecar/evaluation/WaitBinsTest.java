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

package org.matsim.contrib.cablecar.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis.PassengerRow.State;
import org.matsim.contrib.cablecar.evaluation.WaitBins.WaitBin;
import org.matsim.contrib.cablecar.io.CablecarReaderXMLv1;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;

/** The waits per 15 minutes of queue entry, from the passenger rows of the grid scenario. */
class WaitBinsTest {

	private CablecarSpecification spec;

	@BeforeEach
	void setUp() {
		spec = CablecarReaderXMLv1.read(getClass().getResource("/cablecar/grid-cablecar.xml"));
	}

	@Test
	void binsByQueueEntry() {
		WaitBins bins = new WaitBins(spec, AnalysisSettings.DEFAULTS);
		bins.accept(row(21600, 60, State.BOARDED));
		bins.accept(row(22499, 1300, State.BOARDED));
		bins.accept(row(22500, 30, State.BOARDED));
		bins.accept(row(21700, 500, State.WAITING_AT_END));

		assertThat(bins.bins()).containsExactly(
				new WaitBin("L1", "AC", "A", "cc_AC_A", 24, 3, 2, 680.0, 1300.0, 1300.0, 1),
				new WaitBin("L1", "AC", "A", "cc_AC_A", 25, 1, 1, 30.0, 30.0, 30.0, 0));
	}

	@Test
	void theConfiguredBinWidthGroupsTheQueueEntries() {
		WaitBins bins = new WaitBins(spec, new AnalysisSettings(AnalysisSettings.DEFAULTS.waitBoundsMinutes(), AnalysisSettings.DEFAULTS.areaBoundsSquareMeters(), 30, 30,
				java.util.Optional.empty(), true, true, true));
		bins.accept(row(21600, 60, State.BOARDED));
		bins.accept(row(22499, 1300, State.BOARDED));
		bins.accept(row(22500, 30, State.BOARDED));
		bins.accept(row(23400, 500, State.BOARDED));

		assertThat(bins.bins()).extracting(WaitBin::bin, WaitBin::queueEntries).containsExactly(
				org.assertj.core.groups.Tuple.tuple(12, 3), org.assertj.core.groups.Tuple.tuple(13, 1));
	}

	@Test
	void binWithoutBoardingsHasNoWaitStatistics() {
		WaitBins bins = new WaitBins(spec, AnalysisSettings.DEFAULTS);
		bins.accept(row(0, 0, State.IN_SERVICE_AT_END));

		assertThat(bins.bins()).containsExactly(
				new WaitBin("L1", "AC", "A", "cc_AC_A", 0, 1, 0, Double.NaN, Double.NaN, 0.0, 0));
	}

	/** K8: a censored wait longer than every boarded wait is the bin's waitMax; the other columns stay boarded-only. */
	@Test
	void aCensoredWaitEntersWaitMax() {
		WaitBins bins = new WaitBins(spec, AnalysisSettings.DEFAULTS);
		bins.accept(row(0, 60, State.BOARDED));
		bins.accept(row(100, 2400, State.WAITING_AT_END));

		assertThat(bins.bins()).containsExactly(
				new WaitBin("L1", "AC", "A", "cc_AC_A", 0, 2, 1, 60.0, 60.0, 2400.0, 0));
	}

	/** A row at facility {@code cc_AC_A}; the wait is the wait of a boarded row and the minimum wait of a censored one. */
	private static PassengerRow row(double queueEntry, double wait, State state) {
		return new PassengerRow("p", "A", "AC", "cc_AC_A", "cc_AC_0", queueEntry, queueEntry, queueEntry + wait,
				queueEntry + wait, 0, wait, 0, "A", state, Double.NaN);
	}
}
