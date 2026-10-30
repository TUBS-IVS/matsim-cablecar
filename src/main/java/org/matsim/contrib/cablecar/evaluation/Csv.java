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

import java.io.IOException;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.matsim.core.utils.io.IOUtils;
import org.matsim.core.utils.misc.Time;

/** Internal helper, not API (public only so that the cost writer in another package can use it). The CSV helpers of the analysis files (§7.5): the printer with the configured delimiter, numbers and times. */
public final class Csv {

	private Csv() {
	}

	/**
	 * Opens {@code file} for writing with {@code delimiter} between the cells and {@code header} as the first record;
	 * records end with a line feed. The caller closes the printer.
	 */
	public static CSVPrinter printer(String file, String delimiter, String... header) throws IOException {
		CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setRecordSeparator('\n').setHeader(header).get();
		return new CSVPrinter(IOUtils.getBufferedWriter(file), format);
	}

	/** Empty for NaN, a whole number without decimals, otherwise the shortest exact decimal. */
	public static String number(double value) {
		if (Double.isNaN(value)) {
			return "";
		}
		if (value == Math.rint(value) && Math.abs(value) < 1e15) {
			return Long.toString((long) value);
		}
		return Double.toString(value);
	}

	/** {@code HH:MM:SS} for a time in seconds, independent of the process-global time format. */
	public static String time(double seconds) {
		return Time.writeTime(seconds, Time.TIMEFORMAT_HHMMSS);
	}
}
