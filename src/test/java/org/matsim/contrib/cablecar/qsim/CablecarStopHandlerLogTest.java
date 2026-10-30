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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.Cablecar;
import org.matsim.contrib.cablecar.examples.CreateCablecarGridExample;
import org.matsim.core.controler.Controler;
import org.matsim.testcases.MatsimTestUtils;

/**
 * K9d: one line per QSim at cleanup with the cabin and delegated stop handler counts. The line exists only if the
 * QSim component is selected by {@link Cablecar#install}, so this test also pins the component name and its selection.
 */
class CablecarStopHandlerLogTest {

	@RegisterExtension
	private final MatsimTestUtils utils = new MatsimTestUtils();

	@Test
	void installLogsTheHandlerCountsOncePerQSim() {
		String loggerName = CablecarStopHandlerLog.class.getName();
		List<String> lines = new ArrayList<>();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		LoggerConfig loggerConfig = context.getConfiguration().getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("cablecarStopHandlerLogTest", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().equals(loggerName)) {
					lines.add(event.getMessage().getFormattedMessage());
				}
			}
		};
		appender.start();
		loggerConfig.addAppender(appender, Level.INFO, null);
		try {
			Scenario scenario = CreateCablecarGridExample.createScenario(
					CreateCablecarGridExample.createConfig(utils.getOutputDirectory(), "fixture-s3.xml"));
			Controler controler = new Controler(scenario);
			Cablecar.install(controler);
			controler.run();
		} finally {
			loggerConfig.removeAppender(appender.getName());
			appender.stop();
		}

		// one iteration, so one QSim: the two cabins of fixture-s3 and the delegated handlers of the other vehicles
		assertThat(lines).containsExactly("cable car stop handlers: 2 cabins, 166 delegated");
	}
}
