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

package org.matsim.contrib.cablecar.supply;

import java.util.List;
import java.util.stream.Collectors;

/** Thrown when the validator finds problems. The message has one line per problem. */
public final class CablecarValidationException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final transient List<ValidationProblem> problems;

	public CablecarValidationException(List<ValidationProblem> problems) {
		super(problems.stream().map(ValidationProblem::toString).collect(Collectors.joining("\n")));
		this.problems = List.copyOf(problems);
	}

	public List<ValidationProblem> problems() {
		return problems;
	}
}
