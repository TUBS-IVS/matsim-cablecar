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

package org.matsim.contrib.cablecar.costs;

import java.util.List;
import java.util.function.Supplier;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

/** Collects the warnings one class logs while an action runs, for tests of a warning path. */
final class LoggedWarnings {

	private LoggedWarnings() {
	}

	/** Runs the action and adds the warnings of the logger named after {@code of} to {@code warnings}, in order. */
	static <T> T collect(Class<?> of, List<String> warnings, Supplier<T> action) {
		String loggerName = of.getName();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		LoggerConfig loggerConfig = context.getConfiguration().getLoggerConfig(loggerName);
		AbstractAppender appender = new AbstractAppender("loggedWarnings-" + loggerName, null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().equals(loggerName) && event.getLevel() == Level.WARN) {
					warnings.add(event.getMessage().getFormattedMessage());
				}
			}
		};
		appender.start();
		loggerConfig.addAppender(appender, Level.WARN, null);
		context.updateLoggers();
		try {
			return action.get();
		} finally {
			loggerConfig.removeAppender(appender.getName());
			context.updateLoggers();
			appender.stop();
		}
	}
}
