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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.events.Event;
import org.matsim.api.core.v01.events.GenericEvent;
import org.matsim.api.core.v01.population.Person;
import org.matsim.contrib.cablecar.service.ServiceProcess;
import org.matsim.core.api.experimental.events.EventsManager;
import org.matsim.core.events.EventsUtils;
import org.matsim.core.events.MatsimEventsReader;
import org.matsim.core.events.algorithms.EventWriterXML;
import org.matsim.pt.transitSchedule.api.TransitStopFacility;
import org.matsim.vehicles.Vehicle;

/** The two custom event types survive a write and read cycle (K2), the walk-in of §10 included. */
class CablecarEventsTest {

	@TempDir
	Path directory;

	@Test
	void bothEventTypesSurviveAWriteAndReadCycle() {
		Id<Person> person = Id.createPersonId("p1");
		Id<Vehicle> vehicle = Id.createVehicleId("cc_1");
		Id<TransitStopFacility> stop = Id.create("cc_AB_A", TransitStopFacility.class);
		List<Event> written = List.of(
				new CablecarPassengerServiceEvent(20.5, CablecarPassengerServiceEvent.Kind.SERVICE_STARTED, person,
						vehicle, stop, ServiceProcess.BOARDING, 21.25, 29.75, 8.5),
				new CablecarPassengerServiceEvent(30.0, CablecarPassengerServiceEvent.Kind.DURATION_ASSIGNED, person,
						vehicle, stop, ServiceProcess.ALIGHTING, Double.NaN, Double.NaN, 7.125),
				new CablecarStopVisitClosedEvent(52.0, vehicle, stop, 5, 2, 6, 3, CloseReason.HEAD_DID_NOT_FIT));
		String file = directory.resolve("events.xml").toString();
		EventWriterXML writer = new EventWriterXML(file);
		written.forEach(writer::handleEvent);
		writer.closeFile();

		List<Event> read = new ArrayList<>();
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler((org.matsim.core.events.handler.BasicEventHandler) read::add);
		manager.initProcessing();
		MatsimEventsReader reader = CablecarEventsReaders.createEventsReader(manager);
		reader.readFile(file);
		manager.finishProcessing();

		assertThat(read).hasSize(3);
		CablecarPassengerServiceEvent started = (CablecarPassengerServiceEvent) read.get(0);
		assertThat(started.getTime()).isEqualTo(20.5);
		assertThat(started.getKind()).isEqualTo(CablecarPassengerServiceEvent.Kind.SERVICE_STARTED);
		assertThat(started.getPersonId()).isEqualTo(person);
		assertThat(started.getVehicleId()).isEqualTo(vehicle);
		assertThat(started.getStopId()).isEqualTo(stop);
		assertThat(started.getProcess()).isEqualTo(ServiceProcess.BOARDING);
		assertThat(started.getVirtualStart()).isEqualTo(21.25);
		assertThat(started.getVirtualEnd()).isEqualTo(29.75);
		assertThat(started.getDuration()).isEqualTo(8.5);
		CablecarPassengerServiceEvent assigned = (CablecarPassengerServiceEvent) read.get(1);
		assertThat(assigned.getKind()).isEqualTo(CablecarPassengerServiceEvent.Kind.DURATION_ASSIGNED);
		assertThat(assigned.getProcess()).isEqualTo(ServiceProcess.ALIGHTING);
		assertThat(assigned.getVirtualStart()).isNaN();
		assertThat(assigned.getVirtualEnd()).isNaN();
		assertThat(assigned.getDuration()).isEqualTo(7.125);
		CablecarStopVisitClosedEvent closed = (CablecarStopVisitClosedEvent) read.get(2);
		assertThat(closed.getTime()).isEqualTo(52.0);
		assertThat(closed.getVehicleId()).isEqualTo(vehicle);
		assertThat(closed.getStopId()).isEqualTo(stop);
		assertThat(closed.getBoarded()).isEqualTo(5);
		assertThat(closed.getAlighted()).isEqualTo(2);
		assertThat(closed.getOccupancy()).isEqualTo(6);
		assertThat(closed.getStillWaiting()).isEqualTo(3);
		assertThat(closed.getReason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT);
		// a run at 100 % writes no companionsOnBoard, and reading gives 0
		assertThat(closed.getAttributes()).doesNotContainKey(CablecarStopVisitClosedEvent.ATTRIBUTE_COMPANIONS_ON_BOARD);
		assertThat(closed.getCompanionsOnBoard()).isZero();
	}

	@Test
	void aWalkInAndTheWalkInCloseReasonSurviveAWriteAndReadCycle() {
		Id<Person> person = Id.createPersonId("p3");
		Id<Vehicle> vehicle = Id.createVehicleId("cc_2");
		Id<TransitStopFacility> stop = Id.create("cc_AB_A", TransitStopFacility.class);
		List<Event> read = writeAndRead(List.of(
				CablecarPassengerServiceEvent.walkedIn(40.0, person, vehicle, stop, 12.5, 33.25),
				new CablecarStopVisitClosedEvent(52.0, vehicle, stop, 1, 0, 1, 2, CloseReason.WALK_IN)), "walk-in.xml");

		assertThat(read).hasSize(2);
		CablecarPassengerServiceEvent walkedIn = (CablecarPassengerServiceEvent) read.get(0);
		assertThat(walkedIn.getTime()).isEqualTo(40.0);
		assertThat(walkedIn.getKind()).isEqualTo(CablecarPassengerServiceEvent.Kind.WALKED_IN);
		assertThat(walkedIn.getPersonId()).isEqualTo(person);
		assertThat(walkedIn.getVehicleId()).isEqualTo(vehicle);
		assertThat(walkedIn.getStopId()).isEqualTo(stop);
		assertThat(walkedIn.getProcess()).isEqualTo(ServiceProcess.BOARDING);
		assertThat(walkedIn.getOutsideSince()).isEqualTo(12.5);
		assertThat(walkedIn.getVirtualTime()).isEqualTo(33.25);
		assertThat(walkedIn.getVirtualStart()).isNaN();
		assertThat(walkedIn.getDuration()).isNaN();
		assertThat(walkedIn.getAttributes()).doesNotContainKeys(CablecarPassengerServiceEvent.ATTRIBUTE_DURATION,
				CablecarPassengerServiceEvent.ATTRIBUTE_VIRTUAL_START);
		assertThat(((CablecarStopVisitClosedEvent) read.get(1)).getReason()).isEqualTo(CloseReason.WALK_IN);
	}

	/**
	 * §11.2: the group event, a companion's service with {@code companionOf} and {@code leg}, and
	 * {@code companionsOnBoard}. An event without a leg reads back without one.
	 */
	@Test
	void companionEventsSurviveAWriteAndReadCycle() {
		Id<Person> agent = Id.createPersonId("p4");
		Id<Person> companion = Id.createPersonId("p4#c2");
		Id<Vehicle> vehicle = Id.createVehicleId("cc_3");
		Id<TransitStopFacility> stop = Id.create("cc_AB_A", TransitStopFacility.class);
		List<Event> read = writeAndRead(List.of(
				CablecarPassengerServiceEvent.companionsJoined(10.0, agent, vehicle, stop, 9, 3, 7),
				new CablecarPassengerServiceEvent(20.5, CablecarPassengerServiceEvent.Kind.SERVICE_STARTED, companion,
						vehicle, stop, ServiceProcess.BOARDING, 21.25, 22.0, 0.75).withCompanionOf(agent, 7),
				CablecarPassengerServiceEvent.walkedIn(21.0, companion, vehicle, stop, 10.0, 15.0).withCompanionOf(agent),
				new CablecarStopVisitClosedEvent(52.0, vehicle, stop, 6, 0, 6, 4, CloseReason.FULL, 5)), "companions.xml");

		assertThat(read).hasSize(4);
		CablecarPassengerServiceEvent joined = (CablecarPassengerServiceEvent) read.get(0);
		assertThat(joined.getKind()).isEqualTo(CablecarPassengerServiceEvent.Kind.COMPANIONS_JOINED);
		assertThat(joined.getPersonId()).isEqualTo(agent);
		assertThat(joined.getCount()).isEqualTo(9);
		assertThat(joined.getPosition()).isEqualTo(3);
		assertThat(joined.getCompanionOf()).isNull();
		assertThat(joined.getLeg()).isEqualTo(7);
		assertThat(joined.getAttributes()).doesNotContainKeys(CablecarPassengerServiceEvent.ATTRIBUTE_DURATION,
				CablecarPassengerServiceEvent.ATTRIBUTE_COMPANION_OF);
		CablecarPassengerServiceEvent started = (CablecarPassengerServiceEvent) read.get(1);
		assertThat(started.getPersonId()).isEqualTo(companion);
		assertThat(started.getCompanionOf()).isEqualTo(agent);
		assertThat(started.getVirtualStart()).isEqualTo(21.25);
		assertThat(started.getLeg()).isEqualTo(7);
		assertThat(started.getAttributes()).containsEntry(CablecarPassengerServiceEvent.ATTRIBUTE_LEG, "7");
		CablecarPassengerServiceEvent walkedIn = (CablecarPassengerServiceEvent) read.get(2);
		assertThat(walkedIn.getKind()).isEqualTo(CablecarPassengerServiceEvent.Kind.WALKED_IN);
		assertThat(walkedIn.getCompanionOf()).isEqualTo(agent);
		assertThat(walkedIn.getLeg()).isEqualTo(-1);
		assertThat(walkedIn.getAttributes()).doesNotContainKey(CablecarPassengerServiceEvent.ATTRIBUTE_LEG);
		CablecarStopVisitClosedEvent closed = (CablecarStopVisitClosedEvent) read.get(3);
		assertThat(closed.getCompanionsOnBoard()).isEqualTo(5);
		assertThat(closed.getOccupancy()).isEqualTo(6);
	}

	/** An event with a missing or an unreadable attribute fails with a message that names its type, its time and the attribute. */
	@Test
	void aMissingOrUnreadableAttributeIsNamedInTheError() throws IOException {
		Path missing = events("missing.xml", "<event time=\"52.0\" type=\"cablecarStopVisitClosed\" vehicle=\"cc_1\" stop=\"cc_AB_A\""
				+ " alighted=\"2\" occupancy=\"6\" stillWaiting=\"3\" reason=\"FULL\"/>");
		Path badReason = events("bad-reason.xml", "<event time=\"53.0\" type=\"cablecarStopVisitClosed\" vehicle=\"cc_1\""
				+ " stop=\"cc_AB_A\" boarded=\"5\" alighted=\"2\" occupancy=\"6\" stillWaiting=\"3\" reason=\"SOON\"/>");
		Path badDuration = events("bad-duration.xml", "<event time=\"20.5\" type=\"cablecarPassengerService\" kind=\"DURATION_ASSIGNED\""
				+ " person=\"p1\" vehicle=\"cc_1\" stop=\"cc_AB_A\" process=\"BOARDING\" duration=\"long\"/>");

		assertThatThrownBy(() -> read(missing.toString()))
				.hasStackTraceContaining("a cablecarStopVisitClosed event at time 52.0 has no attribute boarded");
		assertThatThrownBy(() -> read(badReason.toString()))
				.hasStackTraceContaining("a cablecarStopVisitClosed event at time 53.0 has the attribute reason = 'SOON', which cannot be read");
		assertThatThrownBy(() -> read(badDuration.toString()))
				.hasStackTraceContaining("a cablecarPassengerService event at time 20.5 has the attribute duration = 'long', which cannot be read");
	}

	private Path events(String name, String event) throws IOException {
		Path file = directory.resolve(name);
		Files.writeString(file, "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<events version=\"1.0\">\n" + event + "\n</events>\n");
		return file;
	}

	private List<Event> writeAndRead(List<Event> written, String name) {
		String file = directory.resolve(name).toString();
		EventWriterXML writer = new EventWriterXML(file);
		written.forEach(writer::handleEvent);
		writer.closeFile();
		return read(file);
	}

	/** The static converters, as MATSim's own events have them (e.g. {@code PersonDepartureEvent.convert}). */
	@Test
	void theEventClassesConvertAGenericEvent() {
		Id<Vehicle> vehicle = Id.createVehicleId("cc_9");
		Id<TransitStopFacility> stop = Id.create("cc_AB_B", TransitStopFacility.class);
		CablecarStopVisitClosedEvent original = new CablecarStopVisitClosedEvent(77.0, vehicle, stop, 4, 1, 5, 0,
				CloseReason.HEAD_DID_NOT_FIT);
		GenericEvent generic = new GenericEvent(CablecarStopVisitClosedEvent.EVENT_TYPE, 77.0);
		original.getAttributes().forEach(generic.getAttributes()::put);

		CablecarStopVisitClosedEvent converted = CablecarStopVisitClosedEvent.convert(generic);
		assertThat(converted.getBoarded()).isEqualTo(4);
		assertThat(converted.getOccupancy()).isEqualTo(5);
		assertThat(converted.getReason()).isEqualTo(CloseReason.HEAD_DID_NOT_FIT);

		CablecarPassengerServiceEvent walked = CablecarPassengerServiceEvent.walkedIn(40.0, Id.createPersonId("p9"), vehicle,
				stop, 12.5, 33.25);
		GenericEvent genericWalked = new GenericEvent(CablecarPassengerServiceEvent.EVENT_TYPE, 40.0);
		walked.getAttributes().forEach(genericWalked.getAttributes()::put);
		assertThat(CablecarPassengerServiceEvent.convert(genericWalked).getKind())
				.isEqualTo(CablecarPassengerServiceEvent.Kind.WALKED_IN);
	}

	private static List<Event> read(String file) {
		List<Event> read = new ArrayList<>();
		EventsManager manager = EventsUtils.createEventsManager();
		manager.addHandler((org.matsim.core.events.handler.BasicEventHandler) read::add);
		manager.initProcessing();
		MatsimEventsReader reader = CablecarEventsReaders.createEventsReader(manager);
		reader.readFile(file);
		manager.finishProcessing();
		return read;
	}
}
