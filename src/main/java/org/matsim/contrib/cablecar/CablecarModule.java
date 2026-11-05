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

import java.util.Set;

import com.google.inject.Inject;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import com.google.inject.multibindings.Multibinder;
import org.matsim.api.core.v01.Scenario;
import org.matsim.contrib.cablecar.analysis.CablecarAnalysisListener;
import org.matsim.contrib.cablecar.analysis.CablecarEventsAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarRideAnalysis;
import org.matsim.contrib.cablecar.analysis.CablecarTrajectoryExporter;
import org.matsim.contrib.cablecar.analysis.FeederVisitAnalysis;
import org.matsim.contrib.cablecar.analysis.MobsimEndTime;
import org.matsim.contrib.cablecar.config.AnalysisSettings;
import org.matsim.contrib.cablecar.config.CablecarConfigGroup;
import org.matsim.contrib.cablecar.costs.CostModule;
import org.matsim.contrib.cablecar.fare.FareModule;
import org.matsim.contrib.cablecar.geometry.CablecarGeometryListener;
import org.matsim.contrib.cablecar.io.CablecarSpecificationListener;
import org.matsim.contrib.cablecar.qsim.CablecarQSimModule;
import org.matsim.contrib.cablecar.routing.RaptorOccupancyFixModule;
import org.matsim.contrib.cablecar.service.KeyedRandomDurationSource;
import org.matsim.contrib.cablecar.service.ServiceDurationSource;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.supply.CablecarScenarioValidator;
import org.matsim.contrib.cablecar.supply.CablecarServiceIndex;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigUtils;
import org.matsim.core.controler.AbstractModule;
import org.matsim.core.controler.events.StartupEvent;
import org.matsim.core.controler.listener.StartupListener;

/**
 * The cable car module, used the MATSim way: {@code controler.addOverridingModule(new CablecarModule())}. What it binds
 * follows the {@code cablecar} config group. It needs the cable car supply in the scenario
 * ({@code CablecarSupplyBuilder.addCablecars(scenario)} before the {@code Controler} is created) and SBB's deterministic
 * transit engine in the QSim, and fails with a message that says what to call if either is missing.
 * {@link Cablecar#install} is the convenience helper that also sets up SBB's engine, like {@code DrtControlerCreator}.
 * <p>
 * It activates cable car operations: binds the specification, the service index and the keyed service time draws, and
 * installs {@link CablecarQSimModule} as an overriding QSim module. It also binds the analyses as singleton event
 * handlers (the events analysis of the stations, {@link CablecarRideAnalysis} for rides and trips and
 * {@link CablecarOperationAnalysis} for cabin runs and section loads, {@link FeederVisitAnalysis} for the pt visits at the
 * feeder stops), likewise the trajectory exporter, and
 * {@link CablecarAnalysisListener}, if {@code cablecar.analysis} is on (the default). Whatever that switch says, the
 * geometry is written at startup by {@link org.matsim.contrib.cablecar.geometry.CablecarGeometryListener}, and so is
 * the expanded specification, {@code output_cablecar.xml}, by {@link CablecarSpecificationListener}. The listener writes the over-iteration KPI files in every iteration and their
 * charts when {@code controller.createGraphsInterval} allows; in the iterations that {@code writeAnalysisInterval}
 * selects it writes the v1 analysis files, the trajectories, the seven day CSVs (the last is {@code cablecar_feeder_arrivals.csv})
 * and the per-iteration KPI files and charts, among them the stop charts. It also installs
 * {@link FareModule} (it binds nothing with the fare off) and {@link RaptorOccupancyFixModule} (active with capacity
 * constraints only), so that a cable car run needs no other cable car module. It installs neither SBB's transit module nor
 * SBB's engine in the QSim; {@link Cablecar#install} does both. {@code Cablecar.install} adds this module itself, so a runner
 * uses either one or the other: both together (or the module twice) stop at the start of the run with "CablecarModule is installed
 * twice".
 */
public final class CablecarModule extends AbstractModule {

	/** The message of the error when the module is installed twice. */
	static final String INSTALLED_TWICE = "CablecarModule is installed twice; use either Cablecar.install or CablecarModule";

	@Override
	public void install() {
		// One marker per installation. Guice does not refuse a module that is added twice here (MATSim layers the overriding
		// modules, and the later binding wins), so the guard counts the markers when the run starts: before the first iteration.
		Multibinder.newSetBinder(binder(), InstallMarker.class).addBinding().toInstance(new InstallMarker());
		addControllerListenerBinding().to(InstallGuard.class);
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
		// the fare of the cablecar group and the workaround for matsim-org/matsim-libs#5236, each as its config says
		install(new FareModule(true));
		install(new RaptorOccupancyFixModule());
	}

	/**
	 * The analysis handlers, the mobsim end time and the analysis listener, and the {@link AnalysisSettings} of the config;
	 * none of them is bound with the switch off.
	 */
	private void installAnalysis() {
		// the settings resolve a relative modeShiftBaselineTrips against the config file; the config itself stays as it is
		bind(AnalysisSettings.class).toInstance(AnalysisSettings.of(getConfig()));
		bind(CablecarEventsAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarEventsAnalysis.class);
		bind(CablecarRideAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarRideAnalysis.class);
		bind(CablecarOperationAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarOperationAnalysis.class);
		bind(FeederVisitAnalysis.class).in(Singleton.class);
		addEventHandlerBinding().to(FeederVisitAnalysis.class);
		bind(CablecarTrajectoryExporter.class).in(Singleton.class);
		addEventHandlerBinding().to(CablecarTrajectoryExporter.class);
		bind(MobsimEndTime.class).in(Singleton.class);
		addMobsimListenerBinding().to(MobsimEndTime.class);
		// the costs and the energy of the lines (design section 12); the analysis listener writes their files
		install(new CostModule(false));
		addControllerListenerBinding().to(CablecarAnalysisListener.class);
	}

	@Provides
	@Singleton
	CablecarSpecification specification(Scenario scenario, Config config) {
		Object spec = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME);
		if (spec == null) {
			String file = ConfigUtils.addOrGetModule(config, CablecarConfigGroup.class).getCablecarFile();
			throw new IllegalStateException("CablecarModule needs the cable car supply, but the scenario has none: call "
					+ "CablecarSupplyBuilder.addCablecars(scenario) before creating the Controler; it reads the file of "
					+ CablecarConfigGroup.GROUP_NAME + ".cablecarFile (" + (file == null ? "not set" : file) + "). For a run "
					+ "without a cable car, use Cablecar.install(controler), which leaves CablecarModule out");
		}
		return (CablecarSpecification) spec;
	}

	@Provides
	@Singleton
	CablecarServiceIndex serviceIndex(CablecarSpecification spec, Scenario scenario) {
		return CablecarServiceIndex.build(spec, scenario.getTransitSchedule());
	}

	/** One per installation of the module; the guard counts them. */
	private static final class InstallMarker {
	}

	/**
	 * Stops a run that has the module twice, as {@link Cablecar#install} plus {@code new CablecarModule()} gives. It counts
	 * one marker per call of {@link CablecarModule#install()}, which is one per module instance and injector (MATSim and Guice
	 * call it once per added instance), so the same instance added twice counts twice as well. It has the highest priority
	 * that MATSim sorts by, so it runs before the other startup listeners of the module: no file is written when it fires.
	 */
	static final class InstallGuard implements StartupListener {

		private final Set<InstallMarker> markers;

		@Inject
		InstallGuard(Set<InstallMarker> markers) {
			this.markers = markers;
		}

		@Override
		public double priority() {
			return Double.MAX_VALUE;
		}

		@Override
		public void notifyStartup(StartupEvent event) {
			if (markers.size() > 1) {
				throw new IllegalStateException(INSTALLED_TWICE);
			}
		}
	}
}
