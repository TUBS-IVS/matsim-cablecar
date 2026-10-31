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

package org.matsim.contrib.cablecar.events;

import java.util.Map;
import java.util.function.Function;

import org.matsim.api.core.v01.events.GenericEvent;

/** Reads the attributes of a {@link GenericEvent} for the {@code convert} methods of the cable car events, with messages. */
final class EventAttributes {

	private EventAttributes() {
	}

	static <T> T parse(Map<String, String> attributes, String name, GenericEvent event,
			Function<String, T> parser) {
		String value = required(attributes, name, event);
		try {
			return parser.apply(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("a " + event.getEventType() + " event at time " + event.getTime()
					+ " has the attribute " + name + " = '" + value + "', which cannot be read", e);
		}
	}

	static String required(Map<String, String> attributes, String name, GenericEvent event) {
		String value = attributes.get(name);
		if (value == null) {
			throw new IllegalArgumentException("a " + event.getEventType() + " event at time " + event.getTime()
					+ " has no attribute " + name);
		}
		return value;
	}
}
