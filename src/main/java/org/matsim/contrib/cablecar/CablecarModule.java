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

package org.matsim.contrib.cablecar;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import com.google.inject.Provides;
import com.google.inject.Singleton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.CablecarAnalysisListener;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarTrajectoryExporter;
import org.matsim.contrib.cablecar.analysis.MobsimEndTime;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModule;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryListener;
import org.matsim.contrib.cablecar.io.CablecarSpecificationListener;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;

/**
 * Activates cable car operations: binds the specification, the service index and the keyed service time draws, and
 * installs {@link CablecarQSimModule} as an overriding QSim module. It also binds the analyses as singleton event
 * handlers (the events analysis of the stations, {@link CablecarRideAnalysis} for rides and trips and
 * {@link CablecarOperationAnalysis} for cabin runs and section loads), likewise the trajectory exporter, and
 * {@link CablecarAnalysisListener}, if {@code cablecar.analysis} is on (the default). Whatever that switch says, the
 * geometry is written at startup by {@link org.matsim.contrib.cablecar.geometry.CablecarGeometryListener}, and so is
 * the expanded specification, {@code output_cablecar.xml}, by {@link CablecarSpecificationListener}. The listener writes the over-iteration KPI files in every iteration and their
 * charts when {@code controller.createGraphsInterval} allows; in the iterations that {@code writeAnalysisInterval}
 * selects it writes the v1 analysis files, the trajectories and the per-iteration KPI files and charts. It installs
 * neither SBB's transit module nor SBB's engine in the QSim; {@link Cablecar#install} installs all three. The runner
 * calls {@code CablecarSupplyBuilder.addCablecars(scenario)} before it creates the {@code Controler}.
 */
public final class CablecarModule extends AbstractModule {

	private static final Logger LOG = LogManager.getLogger(CablecarModule.class);

	@Override
	public void install() {
		CablecarScenarioValidator.requireValid(CablecarScenarioValidator.validateConfig(getConfig()));
		bind(ServiceDurationSource.class).toInstance(new KeyedRandomDurationSource(getConfig().global().getRandomSeed()));
		installOverridingQSimModule(new CablecarQSimModule());
		// the geometry is written at startup whatever cablecar.analysis says
		addControllerListenerBinding().to(CablecarGeometryListener.class);
		// likewise the expanded specification
		addControllerListenerBinding().to(CablecarSpecificationListener.class);
		if (ConfigUtils.addOrGetModule(getConfig(), CablecarConfigGroup.class).isAnalysis()) {
			installAnalysis();
		}
	}

	/**
	 * The analysis handlers, the mobsim end time and the analysis listener, and the {@link AnalysisSettings} of the config;
	 * none of them is bound with the switch off.
	 */
	private void installAnalysis() {
		resolveModeShiftBaseline(getConfig());
		bind(AnalysisSettings.class).toInstance(AnalysisSettings.of(getConfig()));
		bind(CablecarEventsAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarEventsAnalysis.class);
		bind(CablecarRideAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarRideAnalysis.class);
		bind(CablecarOperationAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarOperationAnalysis.class);
		bind(CablecarTrajectoryExporter.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarTrajectoryExporter.class);
		bind(MobsimEndTime.class).in(Singleton.class);
		addMobsimListenerBinding().to(MobsimEndTime.class);
		// the costs and the energy of the lines (design section 12); the analysis listener writes their files
		install(new CostModule(false));
		addControllerListenerBinding().to(CablecarAnalysisListener.class);
	}

	/**
	 * Replaces a relative {@code cablecar.evaluation.modeShiftBaselineTrips} by the file it names, resolved against the
	 * directory of the config file, so that the output config names the same file and a reanalysis finds it.
	 */
	public static void resolveModeShiftBaseline(Config config) {
		CablecarConfigGroup.EvaluationParameterSet evaluation = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class)
				.getEvaluationParameters();
		String written = evaluation.getModeShiftBaselineTrips();
		if (written == null || SCHEME.matcher(written).lookingAt()) {
			return; // none, or a URL already: as written, so that nothing is set and logged on every run
		}
		URL trips = encoded(evaluation.getModeShiftBaselineTripsURL(config.getContext()));
		if (trips != null && !trips.toString().equals(evaluation.getModeShiftBaselineTrips())) {
			LOG.info("cablecar.evaluation.modeShiftBaselineTrips {} resolved to {}", evaluation.getModeShiftBaselineTrips(), trips);
			evaluation.setModeShiftBaselineTrips(trips.toString());
		}
	}

	/** A URL scheme of two or more characters; a single letter is a Windows drive. */
	private static final java.util.regex.Pattern SCHEME = java.util.regex.Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]+:");

	/**
	 * The file URL with its path percent-encoded throughout: resolving a relative path against the config's URL appends it as
	 * it is, so a space in it stays one while a space in the config's directory is {@code %20}.
	 */
	private static URL encoded(URL url) {
		if (url == null || !"file".equals(url.getProtocol())) {
			return url;
		}
		try {
			return new File(URLDecoder.decode(url.getPath().replace("+", "%2B"), StandardCharsets.UTF_8)).toURI().toURL();
		} catch (MalformedURLException e) {
			throw new IllegalArgumentException("cannot encode the URL " + url, e);
		}
	}

	@Provides
	@Singleton
	CablecarSpecification specification(Scenario scenario) {
		Object spec = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		if (spec == null) {
			throw new IllegalStateException("call CablecarSupplyBuilder.addCablecars(scenario) before creating the Controler");
		}
		return (CablecarSpecification) spec;
	}

	@Provides
	@Singleton
	CablecarServiceIndex serviceIndex(CablecarSpecification spec, Scenario scenario) {
		return CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
	}
}
