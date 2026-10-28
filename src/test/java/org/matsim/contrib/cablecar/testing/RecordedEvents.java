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

import java.util.ArrayList;
import java.util.List;

import org.matsim.api.core.v01.events.Event;
import org.matsim.core.events.handler.BasicEventHandler;

/** Event handler that keeps every event of a run, grouped by iteration. */
public final class RecordedEvents implements BasicEventHandler {

	private final List<List<Event>> byIteration = new ArrayList<>();
	private final List<Event> all = new ArrayList<>();

	@Override
	public void reset(int iteration) {
		while (byIteration.size() <= iteration) {
			byIteration.add(new ArrayList<>());
		}
	}

	@Override
	public void handleEvent(Event event) {
		if (byIteration.isEmpty()) {
			reset(0);
		}
		byIteration.getLast().add(event);
		all.add(event);
	}

	/** All events of all iterations in the order they were handled. */
	public List<Event> all() {
		return List.copyOf(all);
	}

	/** The events of one iteration. */
	public List<Event> iteration(int iteration) {
		return List.copyOf(byIteration.get(iteration));
	}

	/** All events of the given type, over all iterations. */
	public <T extends Event> List<T> ofType(Class<T> type) {
		return all.stream().filter(type::isInstance).map(type::cast).toList();
	}
}
