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

import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.events.MatsimEventsReader;

/**
 * The events reader for files with cable car events, as {@code DrtEventsReaders} is for drt. {@link MatsimEventsReader}
 * knows nothing about them and hands them on as plain events, so an analysis of an events file would find nobody served.
 */
public final class CablecarEventsReaders {

	private CablecarEventsReaders() {
	}

	/**
	 * A {@link MatsimEventsReader} that also builds {@code cablecarPassengerService} and {@code cablecarStopVisitClosed}
	 * events ({@link CablecarPassengerServiceEvent#convert}, {@link CablecarStopVisitClosedEvent#convert}).
	 */
	public static MatsimEventsReader createEventsReader(EventsManager eventsManager) {
		MatsimEventsReader reader = new MatsimEventsReader(eventsManager);
		reader.addCustomEventMapper(CablecarPassengerServiceEvent.EVENT_TYPE, CablecarPassengerServiceEvent::convert);
		reader.addCustomEventMapper(CablecarStopVisitClosedEvent.EVENT_TYPE, CablecarStopVisitClosedEvent::convert);
		return reader;
	}
}
