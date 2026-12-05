# Internals 5: config, wiring, samples, runner and dashboard

This page covers everything around the simulation model: the `cablecar` config group and its checks, the wiring of a run (`Cablecar.install`, `CablecarModule`), the population sample (`--sample`), the runner `RunCablecar`, and the separate SimWrapper module that turns the analysis files into a dashboard. Package names are relative to `org.matsim.contrib.cablecar` unless a path starts with `simwrapper/` (Maven module `simwrapper/`, package `...cablecar.simwrapper`) or `ch/sbb/`. User-level explanations: [configuration.md](../configuration.md), [samples.md](../samples.md), [dashboard.md](../dashboard.md). "Design" means [`specs/2026-10-29-cablecar-v2-design.md`](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/design-history/matsim-cablecar/specs/2026-10-29-cablecar-v2-design.md) in the design history of the Sioux Falls study.

## In plain words

You start a simulation of a town with a cable car. First you give it a settings file (the *config*: which cable car file, which outputs, how big a sample). The program checks the settings and refuses silly ones, such as a sample of minus 5 %. Then it plugs the cable car into MATSim (the traffic simulation this contrib extends). Plugging in is called *wiring*; one helper call does it all.

Simulating a whole city is slow. So you can simulate a *sample*, say 10 %. Each person is kept or dropped by a repeatable dice roll, roads and buses shrink to 10 % of their capacity, but the cable car cabin stays a real cabin (in the grid example, 10 seats). To make that cabin as full as in real life, every simulated person who queues brings 9 invisible companions. Example: at 10 %, 1/0.1 - 1 = 9 companions per person.

When the run ends, a *dashboard* (a web page in SimWrapper, a viewer for MATSim results) shows the results in seven tabs. The dashboard does not read the raw result files directly. A small program first computes a few extra files from them (for example "people waiting per minute, summed over all stations"), and the dashboard shows those.

## Classes at a glance

| Class (path) | Role | Key methods |
|---|---|---|
| `config/CablecarConfigGroup` | The `cablecar` config group, with nested parameter sets `FareParameterSet`, `FareClassParameterSet`, `EvaluationParameterSet`, `DashboardParameterSet` | `checkConsistency`, `addParameterSet`, `createParameterSet`, `getCablecarFileURL`, `getCostsFileURL`, `isValidSampleSize` |
| `config/AnalysisSettings` | Immutable record of the analysis settings | `of(Config)`, `checkBounds`, `checkBin`, `waitBoundSeconds`, `areaLimitSquareMetersPerPerson` |
| `config/DashboardSettings` | Immutable record of the dashboard settings | `of(Config)`, `checkRadius`, `checkBreakpoints`, `checkColor`, `checkZoom` |
| `Cablecar` | Convenience installer for a runner | `install(Controler)` |
| `CablecarModule` | Guice module of a run with a cable car; install guard | `install`, `specification`, `serviceIndex`, `InstallGuard#notifyStartup` |
| `qsim/CablecarQSimModule` | Bindings inside the QSim (the queue-based mobility simulation) | `configureQSim`, `stopHandlerFactory` |
| `routing/RaptorOccupancyFixModule` | Binds the normalizer when capacity learning and the fix are on | `install` |
| `ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer` | Workaround for matsim-libs#5236 | `notifyIterationEnds`, `priority` |
| `fare/FareModule`, `costs/CostModule` | Bind fare handler and cost analysis (computations: page 4) | `install` |
| `examples/RunCablecar` | `MATSimApplication` runner | `prepareConfig`, `prepareScenario`, `prepareControler`, `createConfig`, `applyToScenario`, `checkYaml`, `rejectReplacedOverrides` |
| `sample/PopulationSample` | The population sample (`--sample`) | `apply`, `keep`, `scaleVehicleTypes` |
| `simwrapper/CablecarDashboardProvider` | SimWrapper `DashboardProvider` | `getDashboards`, `hasCablecar` |
| `simwrapper/DashboardPlan` | What the dashboard can count on; two implementations | `live`, `finished`, `commandArgs` |
| `simwrapper/RunFiles` | Locates files and settings of a finished run | `overFile`, `iterationFile`, `shownIteration`, `lastIteration`, `runFile`, `analysisSettings`, `dashboardSettings` |
| `simwrapper/DashboardData` | Computes every derived dashboard file | `write` and one private method per file |
| `simwrapper/DashboardDataCommand` | Command `cablecar-dashboard-data` | `call` |
| `simwrapper/CablecarDashboard` | The dashboard: seven tabs | `configure`, one method per tab, `losBars`, `lineTrace`, `missing` |
| `simwrapper/CablecarDashboardCli` | Command line for the dashboard of a finished run | `main`, `write`, `dataDirectory`, `hasAnalysisFiles`, `checkIteration` |

## 1. The `cablecar` config group

### In plain words

The group is the settings page of the contrib. Every setting has a default, so an empty page works. When MATSim starts, each value is checked, and a wrong one stops the run with a message that names the setting. Example: `sampleSize = 0` stops with "must lie in [0.001, 1], but is 0.0".

### Under the hood

*What it does.* A `ReflectiveConfigGroup`: every `@Parameter` field is a config parameter and its `@Comment` goes into the config dump. Defaults are private constants and the comment texts are built from them, so comments cannot drift from defaults.

*Where.* `config/CablecarConfigGroup`; checks in `#checkConsistency` and bean validation (annotations `@PositiveOrZero`, `@Positive`, `@Min`, `@Max`, evaluated by `ReflectiveConfigGroup#checkConsistency`).

*How it is computed (checks, in order).* `Config.checkConsistency`, which the controller calls before it builds the injector (the Guice object graph), runs `super.checkConsistency` (bean validation), then:

1. `sampleSize` must satisfy `isValidSampleSize`: `MIN_SAMPLE_SIZE <= f <= 1`, `MIN_SAMPLE_SIZE = 0.001` (999 companions per person at most). NaN fails.
2. `outsideWaitingUtilsPerHour` must be finite.
3. `autoAreaPerPersonSquareMeters` must be finite and above 0.

The same check then runs on every parameter set. Every message names the full parameter `cablecar.<set>.<param>`. Checks that need the scenario stay in `supply/CablecarScenarioValidator` (page 2).

| Parameter | Type | Default | Check / use |
|---|---|---|---|
| `cablecarFile` | String | none | needed only when `getCablecarFileURL` is called (`IllegalStateException` if null or blank); resolved against the config file; its presence is what `CablecarDashboardProvider#hasCablecar` tests |
| `writeAnalysisInterval` | int | 1 | `@PositiveOrZero`; 0 switches per-iteration files off (gates: page 3, `OutputGates`) |
| `writeGeometry` | boolean | true | `geometry/CablecarGeometryListener` (page 2) |
| `analysis` | boolean | true | `CablecarModule` binds the analysis only if true; `Cablecar.install` binds `CostModule(true)` for a run without cable car only if true |
| `raptorOccupancyFix` | boolean | true | `RaptorOccupancyFixModule` |
| `outsideWaitingUtilsPerHour` | double | 0 | finite; read by `CablecarTransitStopHandlerFactory` (page 1) |
| `sampleSize` | double | 1.0 | check 1; read by the stop handler factory, `CostModel` (scale 1/f), `CablecarReanalysis`, the validator |
| `costsFile` | String | none | `getCostsFileURL` returns null if null or blank (shipped defaults apply); read by `CostModule#costParameters` |
| `autoAreaPerPersonSquareMeters` | double | `DEFAULT_AUTO_AREA_PER_PERSON = 0.30` | finite, above 0; passed to `CablecarReaderXMLv1.read` (resolves `waitingAreaCapacity="auto"`, page 2) |
| `writePassengerFile`, `writeTrajectories`, `writeVehicleAnimation` | boolean | true | into `AnalysisSettings` |

*Parameter sets.* The constructor adds default `evaluation` and `dashboard` sets so that config overrides can find them. A supplied evaluation or dashboard set replaces the corresponding default. The other two supported types, `fare` and `stochasticSharing`, are optional and each may appear once. With no fare set, `getFareParameters()` returns a fresh default with fares off. With `boardingModel=stochastic` the getter supplies default coefficients if the set is absent. With `boardingModel=fifo` it returns an empty optional. [Boarding configuration](../configuration.md#parameter-set-stochasticsharing)

`FareParameterSet` (type `fare`):

| Parameter | Default | Check |
|---|---|---|
| `fare` | 0 | not negative, not NaN |
| `cablecarSurcharge` | 0 | not negative, not NaN |
| `surchargeInRouting` | true | none |
| `transactionPartner` | `pt operator` | none |
| `classAttribute` | `age` (`DEFAULT_CLASS_ATTRIBUTE`) | not null or blank |

`FareClassParameterSet` (type `fareClass`, inside `fare`): `minAge` (0), `maxAge` (`Integer.MAX_VALUE`), `fare` (0); checks `fare >= 0` and `minAge <= maxAge`. `FareParameterSet#checkConsistency` also refuses two classes whose ages overlap: for classes i < j, `min_i <= max_j and min_j <= max_i` (messages count classes from 1 in config order). `chargesAnything()` = `fare > 0 || cablecarSurcharge > 0 || any class fare > 0`; it decides whether a fare handler is bound (section 8).

`EvaluationParameterSet` (type `evaluation`):

| Parameter | Default (in `AnalysisSettings`) | Check |
|---|---|---|
| `waitBoundsMinutes` | `5,10,15,20,30` | 5 finite values above 0, strictly ascending (`checkBounds`) |
| `areaBoundsSquareMeters` | `1.2,0.9,0.7,0.3,0.2` | 5 finite values above 0, strictly descending |
| `peakWindowMinutes` | `DEFAULT_PEAK_WINDOW_MINUTES = 60` | `@Positive` |
| `binMinutes` | `DEFAULT_BIN_MINUTES = 15` | divides 60 (`checkBin`: `value > 0 && 60 % value == 0`) |
| `modeShiftBaselineTrips` | none | none; `getModeShiftBaselineTripsURL(context)` is null if null or blank, else the trimmed path resolved against the config file |

The two lists use `@StringGetter`/`@StringSetter` instead of fields, so they stay written `5,10,15,20,30` and not `5.0, 10.0, ...` (`format` writes whole numbers without decimals; `parse` splits at commas and fails with `must be comma-separated numbers`).

`DashboardParameterSet` (type `dashboard`):

| Parameter | Default (in `DashboardSettings`) | Check |
|---|---|---|
| `enabled` | `DEFAULT_ENABLED = true` | none |
| `flowMapZoom` | `DEFAULT_FLOW_MAP_ZOOM = 11` | `@Min(1) @Max(22)` |
| `waitingRadiusMeters` | `DEFAULT_WAITING_RADIUS_METERS = 50.0` | `5 <= r <= 50` (`MIN_RADIUS`, `MAX_RADIUS`); NaN fails |
| `waitingBreakpoints` | `1,5,20` | 3 finite values above 0, strictly ascending (`BREAKPOINTS = 3`) |
| `cablecarColor` | `#00E5FF` | regex `#[0-9a-fA-F]{6}` |
| `otherPtColor` | `#888888` | same |

*Inputs and outputs.* In: the module `cablecar` of the config file, or `--config:cablecar.<param>=<value>`. Out: MATSim writes the effective group into `output_config.xml`; `RunFiles` re-reads it (section 13).

*When it runs.* `checkConsistency` at controller start, before the injector; the list setters reject non-numeric text while the file is read.

*Pinned by.* `config/CablecarConfigGroupTest`: `defaultsAndFileResolution`, `negativeIntervalIsRejected`, `cablecarFileIsOptionalWithoutACablecar`, `fareIsOffByDefault`, `theFareParameterSetsSurviveAWriteAndRead`, `costsFileIsResolvedAgainstTheConfigAndDefaultsToNone`, `aSampleSizeOutOfRangeFailsTheConsistencyCheck`, `outsideWaitingUtilsPerHourMustBeFinite`, `negativeOrOverlappingFareSettingsFailTheConsistencyCheck`, `theSampleSizeCommentNamesTheConstant`; `CablecarConfigGroupCompatibilityTest#anOldConfigLoadsAndIsWrittenUnchanged`; `ConfigurationDocsTest` (`groupCablecar`, `parameterSetEvaluation`, `parameterSetDashboard`, `parameterSetFare`, `parameterSetFareClass`, `checkFindsAMissingAndAWrongDefault`) keeps the tables of configuration.md equal to the code.

*Limits.* The group does not check that `sampleSize` equals `qsim.flowCapacityFactor`; the validator only warns (section 9). See [limitations.md](../limitations.md).

## 2. `AnalysisSettings` and `DashboardSettings`

### In plain words

The analysis and the dashboard need a handful of numbers (grade limits, bin width, zoom). They are copied once from the settings page into small read-only objects and passed around, so no class reads the raw config again.

### Under the hood

*Where.* `config/AnalysisSettings#of`, `config/DashboardSettings#of`.

*How it is computed.*
- `AnalysisSettings.of(config)` takes the lists, `peakWindowMinutes`, `binMinutes` of the evaluation set, `Optional.ofNullable(getModeShiftBaselineTripsURL(config.getContext()))` and the three `write*` switches. The compact constructor repeats the checks and copies the lists (`List.copyOf`); a null `Optional` is refused. `DEFAULTS` equal the values from before settings existed, so output files do not change.
- Derived: `binSeconds() = binMinutes * 60` (15 min gives 900 s); `waitBoundSeconds(i) = waitBoundsMinutes[i] * 60` (i = 0: grade B begins, i = 4: grade F); `areaLimitSquareMetersPerPerson() = areaBoundsSquareMeters[3]` (the LOS D bound, which also gives the required area). LOS = level of service, a grade A to F for waiting time or area.
- `DashboardSettings.of(config)` copies the dashboard set; the constructor re-checks zoom, radius, breakpoints, colors. It lives in the core so the config group needs no SimWrapper class.

*Inputs and outputs.* In: config. Out: records.

*When it runs.* `CablecarModule#installAnalysis` binds `AnalysisSettings` as an instance at module install (only with `analysis` on). The dashboard provider and `RunFiles` call `of` themselves.

*Pinned by.* `CablecarConfigGroupTest`: `theAnalysisSettingsDefaultToTodaysValues`, `theAnalysisSettingsSurviveAWriteAndReadAndTheCommandLine`, `invalidAnalysisSettingsFailTheConsistencyCheckWithTheParameterName`, `anInvalidValueInAConfigFileFailsTheConsistencyCheck`, `theDashboardSettingsDefaultToTodaysValues`, `theDashboardSettingsSurviveAWriteAndReadAndTheCommandLine`, `invalidDashboardSettingsFailTheConsistencyCheckWithTheParameterName`.

*Limits.* The lists have fixed lengths (5 and 3); another number of grades is not possible.

## 3. `Cablecar.install`: one call for the wiring

### In plain words

MATSim normally moves buses with its own engine. The cable car needs a more exact engine from the Swiss railway (SBB). One helper call swaps the engine and adds everything the cable car needs. If the scenario has no cable car, it only adds what buses still need (costs, fare).

### Under the hood

*Where.* `Cablecar#install(Controler)`.

*How it is computed (in order).*
1. `addOverridingModule(new SBBTransitModule())`.
2. `cablecars = scenario.getScenarioElement(CablecarSpecification.ELEMENT_NAME) != null`, i.e. `CablecarSupplyBuilder.addCablecars` ran before.
3. `configureQSimComponents`: `new SBBTransitEngineQSimModule().configure(components)` (replaces MATSim's `TransitQSimEngine`); if `cablecars`, also the named component `CablecarQSimModule.STOP_HANDLER_LOG` (`"cablecarStopHandlerLog"`).
4. If `cablecars`: `addOverridingModule(new CablecarModule())` and return (the module brings fare and raptor fix).
5. Else: if `cablecar.analysis` is on, `CostModule(true)` (the `true` also adds `CostListener` that writes the files); then `FareModule(false)` and `RaptorOccupancyFixModule`.

SwissRailRaptor (the pt router) is MATSim's default and needs no step. The config needs the `SBBPt` and `cablecar` groups.

*Inputs and outputs.* Reads the scenario element and `cablecar.analysis`; output: modules on the controller.

*When it runs.* After `addCablecars`, before `controler.run()` (the runner calls it in `prepareControler`).

*Pinned by.* `CablecarTest`: `installRunsTheCabinsWithTheCablecarStations`, `installWithoutACablecarSpecificationSkipsTheCablecarModuleAndKeepsTheFare`, `aRunWithoutACablecarStillWritesTheBusCosts`.

*Limits.* "Cable car or not" is decided from the scenario element at install time, not from the config.

## 4. `CablecarModule`: what is bound

### In plain words

The module is the list of parts that make a cable car run: the dice for service times, the station logic, the analysis that counts riders and waits, the cost and fare parts. If the analysis switch is off, the counting parts are left out.

### Under the hood

*Where.* `CablecarModule#install`, `#installAnalysis`, `#specification`, `#serviceIndex`.

*How it is computed (order of `install`).*
1. Install guard (section 5).
2. `CablecarScenarioValidator.requireValid(validateConfig(config))`: throws `CablecarValidationException` with all config problems (codes NOT_DETERMINISTIC, PASSENGER_MODE, MAIN_MODE, TIME_STEP, MOBSIM, THREADS, SAMPLE_SIZE, TRANSIT_OFF, TRANSFER_CALCULATION; rules: page 2).
3. `bind(ServiceDurationSource).toInstance(new KeyedRandomDurationSource(global.randomSeed))`.
4. `installOverridingQSimModule(new CablecarQSimModule())`.
5. Controller listeners `CablecarGeometryListener` and `CablecarSpecificationListener`, always (geometry also needs `writeGeometry`).
6. If `cablecar.analysis`, `installAnalysis()`: `AnalysisSettings` instance; singletons plus event handler bindings for `CablecarEventsAnalysis`, `CablecarRideAnalysis`, `CablecarOperationAnalysis`, `CablecarTrajectoryExporter`; `MobsimEndTime` (singleton, mobsim listener); `install(new CostModule(false))`; controller listener `CablecarAnalysisListener`.
7. `install(new FareModule(true))`, `install(new RaptorOccupancyFixModule())`.

`specification(...)` returns the scenario element or throws `IllegalStateException` naming the call to make (`CablecarSupplyBuilder.addCablecars(scenario)` before the `Controler`) and the value of `cablecar.cablecarFile`. `serviceIndex(...)` = `CablecarServiceIndex.build(spec, scenario.getTransitSchedule())`.

*Inputs and outputs.* Config group, `global.randomSeed`, scenario element. No file is written by the module itself.

*When it runs.* Injector creation. It installs neither SBB's transit module nor its engine; `Cablecar.install` does.

*Pinned by.* `CablecarTest`: `theModuleAloneRunsTheCablecarAndChargesTheFareOfTheConfig`, `theModuleWithoutTheSupplyFailsWithAClearMessage`, `theModuleChecksAGroupThatWasLoadedUntyped`.

## 5. Double-install guard

### In plain words

If someone adds the cable car module twice, MATSim would silently use the second copy and results could be wrong. The guard counts copies at startup and stops with a clear message.

### Under the hood

*Where.* `CablecarModule#install` (marker), `CablecarModule.InstallGuard#notifyStartup`.

*How it is computed.* Each `install()` call adds one `InstallMarker` (distinct instance) to a `Multibinder` set. `InstallGuard` is a `StartupListener` with `priority() = Double.MAX_VALUE` (first, so no file is written yet). If `markers.size() > 1` it throws `IllegalStateException`: `CablecarModule is installed twice; use either Cablecar.install or CablecarModule`. The same instance added twice also counts twice.

*When it runs.* Controller startup, before iteration 0.

*Pinned by.* `CablecarTest`: `installPlusTheModuleFailsWithAClearMessage`, `aSingleInstallationPassesTheGuard`, `theModuleAddedTwiceFailsWithAClearMessage`.

*Limits.* Detected at startup, not at configuration time.

## 6. QSim bindings

### In plain words

Every vehicle that stops somewhere asks a "stop handler" what to do. Cabins get the cable car handler. Buses get MATSim's normal handler. Station memory starts empty in each iteration (one iteration is one simulated day).

### Under the hood

*Where.* `qsim/CablecarQSimModule#configureQSim`, `#stopHandlerFactory`, `#stationStates`, `#serviceTimeRegistry`.

*How it is computed.* `TransitStopHandlerFactory` named `CablecarTransitStopHandlerFactory.DELEGATE` is bound to `ComplexTransitStopHandlerFactory`; the cable car factory and `CablecarStopHandlerLog` are singletons; `addQSimComponentBinding(STOP_HANDLER_LOG)` makes the log a named component (active only if the QSim components config names it, which `Cablecar.install` does). `stopHandlerFactory` throws `IllegalStateException` ("cable cars need the SBB transit engine in the QSim ...") unless `QSimComponentsConfig.hasNamedComponent(SBBTransitEngineQSimModule.COMPONENT_NAME)`. `CablecarStationStates` and `ServiceTimeRegistry(ServiceDurationSource)` are QSim-scope singletons; a new QSim injector per iteration means both start empty.

*Pinned by.* `CablecarTest#installRunsTheCabinsWithTheCablecarStations`; handler behavior: page 1.

## 7. Raptor occupancy workaround (matsim-libs#5236)

### In plain words

When the pt router learns how full vehicles are, MATSim 2026.0 has a bug in the data it learns from. This contrib patches the data once per iteration. It is temporary and is deleted once MATSim fixes the bug.

### Under the hood

*Where.* `routing/RaptorOccupancyFixModule#install`; `ch/sbb/matsim/routing/pt/raptor/CablecarOccupancyNormalizer#notifyIterationEnds` (in SBB's package to reach package-private data).

*How it is computed.* The module binds the normalizer as controller listener iff `swissRailRaptor.useCapacityConstraints` and `cablecar.raptorOccupancyFix` are both true. The listener loops over every line, route and stop of `OccupancyData.lineData`, calls `StopData#getSortedDepartures()` (this normalizes; idempotent) inside `synchronized (occupancyData)` (the lock `buildCache` uses), counts stops, and logs `normalized the occupancy data of N route stops ...`. `priority()` is `Double.MAX_VALUE`.

*When it runs.* Iteration end, after the mobsim and before the router builds its cache in the next replanning; before all other iteration-end listeners.

*Pinned by.* `examples/RaptorOccupancyCanaryTest` (fails once MATSim contains the fix, as the signal to delete the class); other tests of `routing/` not enumerated here.

*Limits.* Temporary ([limitations.md](../limitations.md)).

## 8. Fare and cost wiring

### In plain words

The fare (what a pt trip costs a rider) and the costs (what the lines cost to build and run) are separate parts that the module switches on only if they have something to do. A fare of 0 means no fare part at all.

### Under the hood

Computations are on page 4; this is what is bound.

- `fare/FareModule#install` reads `cablecar.fare`. If `chargesAnything()`, it binds `PtFareHandler` as event handler (an event is a timestamped message the simulation writes). If created with `cablecars = true`, `cablecarSurcharge > 0`, `surchargeInRouting` true and `useCapacityConstraints` false, it also binds `RaptorInVehicleCostCalculator` to `CablecarFareInVehicleCostCalculator`, so the router sees the surcharge. With capacity learning on, the surcharge stays out of routing (the learning tracker would charge it into the score twice); the money event and revenue stay.
- `costs/CostModule#install`: `TransitOperationAnalysis` (singleton, event handler), `CostAnalysis`; `FareRevenue` = `PtFareRevenue` if `chargesAnything()` (it wraps the handler if some module bound it; otherwise WARN and an empty map), else `FareRevenue.NONE`; `CostParametersListener` (writes `output_cablecarCosts.xml` at startup); with `standalone` also `CostListener`. Providers: `costParameters` reads `cablecar.costsFile` or the shipped defaults; `costModel` gets network, schedule, transit vehicles and `cablecar.sampleSize`.
- The FARE warning is logged once by `CablecarSupplyBuilder#addCablecars`, not by the module (MATSim may call `install` more than once).

*Pinned by.* `CablecarTest#theModuleAloneRunsTheCablecarAndChargesTheFareOfTheConfig`; others on page 4.

## 9. Samples end to end (`--sample f`)

### In plain words

Take a 10 % sample. A person stays if their personal dice roll (fixed by their id and the run's seed) is below 0.1. Roads and buses get 10 % capacity: a bus with 38 seats and 52 standing places becomes 4 and 5. The cable car cabin stays real, so each person at a station brings 9 "ghost" companions who queue, sit and ride like real people. Ghosts are not MATSim agents (an agent is a simulated person), only counted riders. In the cost table the bus passengers and passenger-km and all fare revenue (bus and cable car) are multiplied by 10 again at the end; the costs themselves and the vehicle numbers are not.

### Under the hood

*Where.* `examples/RunCablecar#prepareConfig`, `#createConfig` and `#applyToScenario` call `sample/PopulationSample#apply`, `#keep` and `#scaleVehicleTypes`; consumers `qsim/Companions`, `qsim/CablecarTransitStopHandlerFactory`, `costs/CostModel`, `supply/CablecarScenarioValidator`.

*How it is computed.*

1. `prepareConfig` checks `CablecarConfigGroup.isValidSampleSize(f)`, else `--sample must lie in [0.001, 1], but is <f>`.
2. `PopulationSample.apply(config, f, noCablecar)` (called by `createConfig`): `qsim.flowCapacityFactor = qsim.storageCapacityFactor = f` (Java setters `setFlowCapFactor`, `setStorageCapFactor`); `cablecar.sampleSize = f` also with `--no-cablecar`; if `f < 1` and `swissRailRaptor.useCapacityConstraints` is true, set it false and log INFO. `--config:` overrides are applied after this, so an explicit `true` stays and `CablecarModule` fails with code SAMPLE_SIZE (`cablecar.sampleSize f is below 1 while swissRailRaptor.useCapacityConstraints is on ...`).
3. `prepareScenario` calls `applyToScenario(scenario, noCablecar, sample)`: with a sample, `PopulationSample.keep` then `PopulationSample.scaleVehicleTypes`; then, unless `--no-cablecar`, `CablecarSupplyBuilder.addCablecars`. Cable car vehicle types are added afterwards and keep their capacity.
4. `PopulationSample.keep(population, f, seed)`, `seed = global.randomSeed`: for each person `u = KeyedRandomDurationSource.uniform(seed, "sample|" + personId)`; removed if `u >= f`. `uniform(seed, text)`: FNV-1a 64-bit hash `h` of the UTF-8 bytes (offset basis `0xcbf29ce484222325`, prime `0x100000001b3`, `h = (h XOR byte) * prime`), then `u = SplitMix64(seed = h XOR globalSeed).nextDouble()` in [0, 1). The draw ignores population order and other persons; f = 1 removes nobody. The kept share is f with binomial spread. INFO: `Sample f: kept K persons, removed R`.
5. `PopulationSample.scaleVehicleTypes(scenario, f)` rounds the sampled total capacity of each usable transit vehicle type to at least one place. Seats and standing room share that total in their original proportions, with ties going to seats. A bus with 38 seats and 52 standing places has 4 seats and 5 standing places at a 10% sample.
6. Companions at run time (`qsim/Companions#count`, page 1): mean `m = 1/f - 1`. If `|m - round(m)| < WHOLE_TOLERANCE`: `round(m)` without a draw (f = 1 gives 0). Else `n = floor(m)` and the count is `n + 1` if the keyed uniform (key person, legIndex, station, `"companions"`) `< m - n`, else `n`, so the mean is exactly m. Example f = 0.3: m = 2.333, so 2 or 3 companions, 3 with probability 0.333. The agent's place in the group: `min(groupSize - 1, floor(u * groupSize))` (key `"position"`). Companion ids are `<agentId>#c<k>`; their service-time keys append `|c<k>`, so the agent's own draws do not depend on f.
7. `CostModel#compute` scales the passengers and passenger-km of bus lines and the fare revenue of every line (cable car lines included) by `1 / sampleSize`; cable car passengers come from the ride analysis, which already counts the companions (page 4); `CablecarReanalysis` passes the sample size of its effective config to `CostModel` (page 3).

*Inputs and outputs.* In: `--sample`, `global.randomSeed`, population, transit vehicles. Out: changed config and scenario, log lines named above; no file.

*When it runs.* Config in `prepareConfig`; scenario in `prepareScenario` (loaded, before the controller exists); companions in the mobsim.

*Pinned by.* `sample/PopulationSampleTest`: `theSampleKeepsAboutTheShareOfPersonsAndIsDeterministic`, `theDrawIsIndependentOfThePopulationOrder`, `busCapacitiesAreScaled`, `aSampleSetsTheFactorsAndSwitchesCapacityLearningOff`, `anExplicitCapacityLearningStaysAndTheValidatorRefusesIt`, `aSampleWorksWithoutACableCarAndRejectsValuesOutOfRange`; `examples/RunCablecarTest#theSampleOptionReachesTheConfigAndTheScenario` (the option reaches config and scenario); `examples/GridSampleTest#aQuarterSampleReproducesTheStationLoad`; companions: page 1.

*Limits.* Capacity learning is unsupported below f = 1. `qsim.flowCapacityFactor` and `cablecar.sampleSize` are not forced equal: a difference only logs WARN (`CablecarScenarioValidator#sampleSizeWarnings`, logged by `addCablecars`: `cablecar.sampleSize f differs from qsim.flowCapacityFactor g`). A one-seat bus type stays at 1 seat. See [limitations.md](../limitations.md).

## 10. The runner `RunCablecar`

### In plain words

The runner is the "start" button for any scenario with a cable car. You give it a settings file (the MATSim config), an output folder and a number of iterations (days to simulate); it reads the settings file, applies your options and starts MATSim. It refuses mistakes early: a typo in a YAML settings file, or an override that its own option would silently overwrite.

### Under the hood

*What it does.* A picocli `MATSimApplication`: command `run` (may be left out), standard options `--config` (required, no default: without it the runner stops before it writes anything), `--output`, `--iterations`, `--runId`, `--yaml`, `--config:<module>.<param>=<value>`, plus:

| Option | Meaning |
|---|---|
| `--cablecar <file>` | replaces `cablecar.cablecarFile`; made absolute against the working directory (`absolute`), since MATSim would resolve it against the config file |
| `--no-cablecar` | no cable car supply; fare of the config stays; with `--cablecar` it fails (`--cablecar and --no-cablecar exclude each other`) |
| `--plans <file>` | replaces `plans.inputPlansFile`; made absolute |
| `--sample <f>` | section 9 |

*Where.* `examples/RunCablecar#main` (`MATSimApplication.runWithDefaults`), `#prepareConfig`, `#createScenario`, `#prepareScenario`, `#prepareControler`.

*How it is computed (`prepareConfig`, in order).*
1. `--output` required (`--output <dir> is required`).
2. `--iterations` required and `>= 0` (`--iterations must be >= 0, but is n` / `--iterations <n> is required`).
3. `--cablecar` with `--no-cablecar` refused.
4. `--sample` range.
5. `rejectReplacedOverrides`: a `--config:` or `-c:` override of `controller.lastIteration`, `controller.outputDirectory` (module name `controller` or `controler`) or, if `--runId` is given, `controller.runId` is refused, because MATSimApplication applies `--iterations`, `--output`, `--runId` after the overrides. Message: `<arg> would be replaced by <option>; use <option> instead`.
6. `createConfig(loaded.getContext(), cablecar, noCablecar, plans, sample)` (the config file is the one given with `--config`): new config with `CablecarConfigGroup` and `SBBTransitConfigGroup`; runner defaults `RUNNER_DEFAULTS`: `controller.overwriteFiles=deleteDirectoryIfExists`, `controller.compressionType=gzip`, `controller.writeEventsInterval=50`, `controller.writePlansInterval=50`, `cablecar.writeAnalysisInterval=10`; then the config file is parsed on top (a value in the file wins); `config.setContext(file)`; then `cablecar` added to the file's deterministic service modes `SBBPt.deterministicServiceModes` (the others stay; logged when the file lists others); `--cablecar`; the file's routing algorithm `transit.routingAlgorithmType` is kept, SwissRailRaptor being the default (another algorithm is only warned about); the `swissRailRaptor` group is registered (so `--config:swissRailRaptor.*` finds it); `--plans`; `PopulationSample.apply`.
7. With `--yaml`, `checkYaml`.
8. MATSimApplication then applies `--yaml`, the `--config:` overrides, `--iterations`, `--output`, `--runId`.

`checkYaml(config, file)` (before the YAML is applied): each top-level key must be a module (aliases resolved via `ConfigAliases`); each key below must be a parameter of that group; a list of objects is a list of parameter sets whose type must exist (`parameterSet`: existing set or `createParameterSet`; a typed group falling back to a plain `ConfigGroup` does not know the type); an empty list sets nothing; the file must contain at least one value; a value that an option replaces is refused (`The yaml file sets <path>, which <option> replaces`). Unknown keys give `The yaml file <file> has keys that the config does not know: [...]` (a typo would otherwise create a new module and change nothing). An unreadable file throws `UncheckedIOException`.

`createScenario` logs `Mode constants after --yaml ...` (sorted map mode to constant) when a YAML was given. `prepareControler` calls `Cablecar.install`. The public `createConfig(URL file, String output, int iterations)` builds the same config from a config file with output directory and last iteration (for tools and tests).

*Inputs and outputs.* In: options, config file, YAML. Out: a normal MATSim output directory; the runner writes nothing of its own.

*When it runs.* Picocli parse, then MATSimApplication's order: config, scenario, controller.

*Pinned by.* `RunCablecarTest` (with the nested `Probe` class, a runner that stops before the simulation): `helpPrintsTheOptionsAndDoesNotRun`, `unknownArgumentFailsAndDoesNotRun`, `outputAndIterationsAreRequired`, `aMissingConfigIsRefused`, `theGridConfigGetsWhatTheCableCarNeeds`, `yamlSetsTheModeConstants`, `noCablecarSkipsTheSupply`, `theCableCarSupplyIsAdded`, `configOverridesApply`, `theConfigFileWinsOverTheRunnersOutputSettings`, `outputIsPrefixedByTheRunId`, `theCapacityLearningOverrideReachesTheRaptorModule`, `cablecarAndNoCablecarExcludeEachOther`, `relativePlansAndCablecarPathsBecomeAbsolute`, `cablecarOptionReplacesTheFileOfTheConfig`, `noCablecarKeepsTheFare`, `theSampleOptionReachesTheConfigAndTheScenario`, `anOverrideThatAnOptionWouldReplaceIsRejected`, `aYamlKeyTheConfigDoesNotKnowIsRejected`, `aYamlWithoutValuesOrWithAValueAnOptionReplacesIsRejected`, `aYamlWithKnownKeysOfSeveralModulesApplies`, `negativeIterationsAreRejected`, `executeFailsOnABadOptionValueAndOnAnInvalidOption`, `mainExitsNonZeroAfterAnErrorAndZeroAfterTheHelp`. The grid runner `examples/RunCablecarGrid` is pinned by `RunCablecarGridTest`.

*Limits.* An example, not API. The runner takes no scenario of its own: everything comes from the config file.

## 11. SimWrapper module and dashboard provider

### In plain words

The dashboard lives in its own Maven module so that a plain run does not need SimWrapper and its many libraries. SimWrapper asks every registered provider "do you have a dashboard for this run?". Ours says yes if the run has a cable car file and the dashboard is not switched off.

### Under the hood

*What it does.* `simwrapper/` is `org.matsim.contrib:cablecar-simwrapper` (version of the contrib; depends on `cablecar` and `org.matsim.contrib:simwrapper:2026.0`). `CablecarDashboardProvider` is registered in `simwrapper/src/main/resources/META-INF/services/org.matsim.simwrapper.DashboardProvider`.

*Where.* `simwrapper/CablecarDashboardProvider#getDashboards`, `#hasCablecar`.

*How it is computed.*
1. `hasCablecar(config)`: the config has the module `cablecar` (it does not add it) and `cablecarFile != null`; else an empty list.
2. `DashboardSettings.of(config).enabled()`; if false, INFO `cablecar.dashboard.enabled is false: the run gets no cable car dashboard`, empty list.
3. Else `List.of(new CablecarDashboard(DashboardPlan.live(config)))`.

*When it runs.* When SimWrapper builds dashboards at run start, before any output exists.

*Pinned by.* `CablecarDashboardTest`: `theProviderAddsTheDashboardWhenACablecarRuns`, `theProviderReadsTheDashboardSettingsOfTheConfig`, `theModuleHasTheVersionOfTheContrib`, `theModuleDependsOnTheContribOfItsOwnVersion`.

*Limits.* A run without `cablecarFile` in its config needs the CLI (section 17).

## 12. `DashboardPlan`

### In plain words

When a run starts, nothing exists yet: no files, and nobody knows on which day the run will stop (a stop rule may end it early). So the dashboard is built from promises. The plan says what will exist. For a finished run the plan looks at the real files.

### Under the hood

*Where.* `simwrapper/DashboardPlan#live`, `#finished`, the abstract accessors, `#commandArgs`, `#readStations`, `#center`.

*How it is computed.*

| Question | `live(config)` | `finished(files, analysisDir)` |
|---|---|---|
| `analysis()` | `cablecar.analysis && writeAnalysisInterval > 0` | `files.shownIteration().isPresent()` |
| `iteration()` | `controller.lastIteration` | `files.lastIteration()` or 0 (the run's last, also when an earlier one is shown; sizes colors of charts over iterations) |
| `shownIteration()` | empty | the shown iteration |
| `hasIterationFile(name)` | `analysis && (name != VEHICLES or settings.writeVehicleAnimation())` | `files.iterationFile(name).isPresent()` |
| `settings()` / `dashboard()` | `AnalysisSettings.of` / `DashboardSettings.of` of the config | `files.analysisSettings()` / `files.dashboardSettings()` |
| `stationCenter()` | mean of the stations of the specification | `DashboardData.stationCenter(files)`: mean of the station points of the geometry file |
| `stopCount()` | sum of `route.stops().size()` over all routes of all lines of the specification | rows of `cablecar_stations.csv` of the shown iteration (`DashboardData.stopRows`) |

`readStations` (live, once, lazily): `CablecarReaderXMLv1.read(cablecarFileURL, autoAreaPerPersonSquareMeters)`; `center` transforms each station `(x, y)` to WGS 84 (lon/lat) with `CablecarGeometryExporter.toWgs84(config, spec)` and takes the plain mean of lon and of lat over stations (not stops). A `RuntimeException` while reading logs WARN `The dashboard cannot read the cable car specification ...` and gives unknown (no center, no stop count); the dashboard must not stop the run with an error of its own. An `IllegalArgumentException` from the transformation logs WARN and gives no center. `commandArgs()` = `["--analysis-dir", analysisDir]`, or empty if the directory is empty.

*Pinned by.* `CablecarDashboardTest`: `aDashboardGeneratedAtStartupNamesTheFilesTheRunWillWrite`, `aSpecificationTheDashboardCannotReadLeavesTheFlowMapUncenteredAndTheBarsAtTheDefault`, `theFlowMapIsCenteredOnTheStationsWhicheverWayTheDashboardIsMade`, `aRunThatStartsWithoutTheAnimationNamesNoAnimation`, `theLosBarsOfARunThatStartsGetAColorForEveryBarTheyCanHave`.

*Limits.* Stop count and bar colors of a live plan come from the specification; if unknown, 32 stops are assumed (section 15).

## 13. `RunFiles`

### In plain words

After a run, result files sit in folders like `ITERS/it.50/`, often with a run id in front of the name. A small finder looks them up: "give me the stations file of the last day that has one", "give me the settings the run really used".

### Under the hood

*Where.* `simwrapper/RunFiles`.

*How it is computed.*
- `find(dir, name, compressionAllowed)`: regular files whose name equals `name` or ends with `"." + name` (for `runFile` also with `.zst` or `.gz`), sorted by name, first match. Example: `grid.cablecar_stats.csv` matches `cablecar_stats.csv`.
- `overFile(name)` = `find(data, name, false)`; `runFile(base)` = `find(run, base, true)`. `data` is the run itself or `cablecar-reanalysis`.
- Iteration directories: `it.N` (pattern `it\.(\d+)`) in `data/ITERS` and `data`.
- `lastIteration()`: the highest N with a `cablecar_stations.csv`. `shownIteration()`: the iteration the object was made with if its directory has the station file; if none was given, `lastIteration()`; else empty. `iterationFile(name)`: `find` in the shown iteration's directory.
- `readSettings()` (once): `output_config.xml` of `data` wins over the run's. None: INFO and `DEFAULTS` of both. Else `ConfigUtils.loadConfig(file, new CablecarConfigGroup())` then `AnalysisSettings.of` and `DashboardSettings.of`. If that throws (a setter or check rejects a value), WARN and each is read alone (`readOne`): a temp copy of the file without the other parameter set (regex on `<parameterset type="...">`); if that fails too, WARN `... uses the defaults of that set (fallback)`. One wrong set therefore does not cost the other its values.

*Pinned by.* `CablecarDashboardTest`: `theCliShowsTheIterationItIsGiven`, `aWrongSettingOfOneParameterSetKeepsTheOthersValues`, `theWaitBoundsAndTheBinComeFromTheOutputConfig`, `theCliReadsTheDashboardSettingsOfTheOutputConfig`.

*Limits.* A run without `output_config.xml` gets default settings, which may differ from what the run used (logged).

## 14. `DashboardDataCommand` and `DashboardData`: the derived files

### In plain words

The analysis writes one row per station and minute, per line and iteration, and so on. The dashboard views want other shapes: one row per minute for all stations together, a table of links for a flow chart, a wide table with a column per hour. This step reshapes the files. If a source file is missing, the matching output is simply not written and its view shows a note.

### Under the hood

*What it does.* SimWrapper runs `cablecar-dashboard-data` (`@CommandSpec(requireRunDirectory = true, group = "cablecar", produces = ...)`) when the run ends. `call` builds `RunFiles(run, data)` (`data = run`, or `run/<--analysis-dir>`) and calls `DashboardData.write(files, <directory of the kpi tiles output>)`. The outputs are exactly `DashboardData.ALL` (22 names). The CLI calls `write` directly.

*Where.* `simwrapper/DashboardDataCommand#call`, `simwrapper/DashboardData#write`.

*How it is computed (`write`).* Creates the directory; then, in order: `statsFiles`, `modeBefore`, `map`, `riders`, `waitingPoints`, `queueTotal`, `waitsTotal`, `stationSummary`, `sectionHeatmap`, `energyHourly`, `iterationFiles`, `setup`, `gzipCopies`. A missing source skips the file silently. At the end: INFO `All 22 dashboard files ...` or WARN with count and names of the missing ones. `IOException` becomes `UncheckedIOException`.

Common rules. Files are written with `;` (a cell with `;`, `"` or newline is quoted, `"` doubled) except `WAITING_POINTS` (comma). `read` takes `;` if the header line contains one, else `,`. Missing, blank or non-numeric cells are NaN (`d`); `nz` turns NaN into 0. Formats: `num` = whole number without decimals, else `%.4f` without trailing zeros, "n/a" for NaN; `one` = `%.1f`; `two` = `%.2f` (both empty for NaN); `pct(s)` = `num(100*s)`; `pct1(s)` = `one(100*s)`; `round(v, n)` = `Math.round(v*10^n)/10^n`. `LOS` = A..F; `MODES` = cablecar, pt, car, walk, bike, ride, other; `HOURS` = `00:00`..`23:00`. Source column names are those of the analysis files (page 3).

Aggregates over the line rows of one iteration (`Aggregate`): `sum` (NaN if no value), `max` (ignores NaN), `weighted(c)` = sum(v * rides) / sum(rides) over lines with `rides > 0` and a value (NaN without weight). Example: line 1 has 100 rides and a mean wait of 60 s, line 2 has 300 rides and 100 s: weighted mean = (6000 + 30000) / 400 = 90 s.

| File | Source | Computation |
|---|---|---|
| `cablecar_history.csv` | over-iteration `cablecar_stats.csv` | one row per `iteration`: `rides` (sum), `passengerKm` (sum), `transferShare` (weighted, `pct`), `waitMean` (weighted, `num`), `waitP95` (max), `losA..F` (weighted, `pct`), `costPerDay` (sum), `kWh` (sum) |
| `cablecar_kpi_tiles.csv` | last iteration of `cablecar_stats.csv` | rows `title;value`: `Rides a day` = `num(sum rides)`; `Transfer share (%)` = `pct1(weighted transferShare)`; `Mean wait (s)` = `one(weighted waitMean)`; `95th-percentile wait (s)` = `one(max waitP95)`; `LOS A share (%)` = `pct1(weighted losA)`; `Peak section load (%)` = `pct1(max peakSectionLoad)`; `Cost per ride (<currency>)` (`two`); `kWh per passenger-km` (`%.3f`); "n/a" if NaN |
| (cost tiles) | `cablecar_costs.csv` of the shown iteration, rows with `mode == cablecar` | one row: its `costPerPassenger` and `kWhPerPassengerKm`. Several rows: `sum(total) / sum(passengers)` and `sum(kWh) / sum(passengerKm)` (NaN if denominator 0). No file or row: `costPerDay / rides` and `kWh / passengerKm` of the stats. Currency: attribute `currency` of the root of `output_cablecarCosts.xml`, else `USD` |
| `cablecar_line_kpis.csv` | last iteration of `cablecar_stats.csv` | per line: `line`, `rides`, `loadFactor (%)` (`pct1`), `cabinRuns`, `cabinKm` (`one`), `cabinHours` (`two`), `peakSectionLoad (%)` (`pct1`), `peakHour`, `maxQueue` |
| `cablecar_mode_before.csv` | `cablecar_mode_shift.csv` | sum of `cablecarTrips` per `iteration` and mode; a `modeBefore` not in `MODES` counts as `other` |
| `cablecar_map.geojson` | geometry (`runFile` `cablecar_geometry.geojson`, else `overFile`) | geometry with a property `key` per feature: `section:<section>` if it has `section`, else `station:<id>` |
| `cablecar_flow_stations.geojson` | same | only station points (a `Point` with an `id`; towers are points without one): the flow map makes a location of every feature, and sections have no id |
| `cablecar_map_stations.csv` | `cablecar_stations.csv` (shown iteration) | per `station`, `boardings` and `alightings` summed over its rows (routes, directions): `key` = `station:<id>` |
| `cablecar_map_sections.csv` | `cablecar_section_loads.csv` | per `section`: `peakLoad` = max over all hours of `100 * loadRatio` (`one`); `key` = `section:<section>` |
| `cablecar_od_stations.csv` | `cablecar_od.csv` | sum of `rides` per (`fromStation`, `toStation`); columns `from;to;rides`; rows sorted by the NUL-joined key; written only if `cablecar_od.csv` exists |
| `cablecar_sankey.csv` | `cablecar_od.csv`, `cablecar_transfers.csv` | labels tell the stages apart, so a station is a different node on each side. Order: access rows `Access: <category>` to `Board <station>` (rides of `side == access` rows); then `Board <from>` to `Alight <to>`; then `Alight <station>` to `Egress: <category>` (every row whose `side` is not `access`). Sorted as above. Without the transfers file only the station-to-station part |
| `cablecar_waiting_points.xyt.csv` | `cablecar_queue_per_minute.csv`, geometry | header `# EPSG:4326` and `time,x,y,value`. Per minute (ascending) and station (sorted) that has a position: `value = round(waitingInside + waitingOutside, 2)` summed over the station's rows. A point (time = `minute * 60` s; x, y = lon, lat with 6 decimals) is written if `value > 0` (the station joins the shown set), or, with `value == 0`, once, if the station was shown the minute before (the zero makes an emptied queue vanish from the map); otherwise none. A shown station without a row counts as empty. Needs both sources |
| `cablecar_queue_total.csv` | `cablecar_queue_per_minute.csv` | per `minute`: `waiting inside`, `waiting outside` summed over stations (`round(,2)`), time `HH:MM` |
| `cablecar_waits_total.csv` | `cablecar_waits.csv` | only rows with `boarded > 0` and a `waitMean`. Per time bin (hour of day = `HH + MM/60`, key `%06.2f`; hours past 24 stay, 25.25 is 01:15 next day): `mean wait (min)` = `sum(waitMean * boarded) / sum(boarded) / 60`; `highest 95th percentile (min)` = `max(waitP95) / 60` (`two`); then one column `LOS <B..F> from <m> min` per wait bound (`losLimitColumn`), the bound in minutes in every row |
| `cablecar_station_summary.csv` | `cablecar_stations.csv`, `cablecar_queue_per_minute.csv` | one row per station row: `station (route)`, `boardings`, `alightings`, `waitMean (s)`, `waitP95 (s)` (`one`), `losA..F`, `peakLosA..F` (`pct1`), `arrivals per minute, busiest minute (λ)` = highest `queueEntries` of any minute of the day for that station and route (0 without the queue file), `boardings per minute at busiest minute (achieved mu)` = `achievedPeakMu`, `nominal mu per minute` = `nominalMu`, `areaLos`, `requiredArea (m2)` (`one`), `areaPerPersonAtPeak (m2)` (`two`) |
| `cablecar_section_heatmap.csv` | `cablecar_section_loads.csv` | one row per section `<line> <route> <fromStation>><toStation>`, one column per clock hour; value = max of `100 * loadRatio` (`one`), 0.0 where none. A time from 24:00 on goes to column `hour % 24` (25:00 to `01:00`; the larger load stays); INFO logs how many were folded |
| `cablecar_energy_hourly.csv` | `cablecar_energy.csv` | per `hour`, summed over lines: `power drawn (kW)` = sum(`P_el` + `regenerated`) (gross, since `P_el` is net of recuperation), `power recuperated (kW)` = sum(`regenerated`), `net power (kW)` = sum(`P_el`), `energy (kWh)` = sum(`kWh`); all `one`; hour `HH:00` |
| `cablecar_vehicles.json.gz`, `cablecar_transfers.csv`, `cablecar_costs.csv` | `N.cablecar_vehicles.json.gz`, `N.cablecar_transfers.csv`, `N.cablecar_costs.csv` of the shown iteration | copied (`REPLACE_EXISTING`) without run id and iteration number (`ITERATION_FILES`) |
| `cablecar_setup.csv` | `output_cablecar.xml` (else `cablecar.xml`), `output_config.xml`, `output_cablecarCosts.xml` | rows `item;value`: every attribute of every element of the specification as `Specification <path> <attribute>` (`id` skipped, shown after the element name); every `param` of the module `cablecar` and its parameter sets as `Config cablecar.<set>.<param>`; from `qsim` and `controller` only `flowCapacityFactor`, `storageCapacityFactor`, `endTime`, `lastIteration`, `stuckTime`; the cost file as `Costs ...` without attributes `source`, `status`, `note`. Written only if some row exists. XML parsed without loading the DTD |
| `output_network.xml.gz`, `output_transitSchedule.xml.gz` | run's network and schedule | copied if the source is `.gz`, else written as gzip; a copy not older than its source is kept. Not strictly needed (SimWrapper 4.8.2 reads `.xml`, `.gz`, `.zst`), kept until the viewer was tried in a browser |

*Inputs and outputs.* Inputs: the analysis files (columns: page 3) and run files. Outputs: the 22 files in `analysis/cablecar/` next to the dashboard (SimWrapper) or in `<out>/analysis/cablecar` (CLI).

*When it runs.* At run end (SimWrapper command, after the analysis files exist) or in the CLI.

*Pinned by.* `CablecarDashboardTest`: `theCommandDeclaresExactlyTheFilesTheDataWrites`, `kpiTilesMatchTheStats`, `theCostTilesAreTheValuesOfTheCostFile`, `theSankeyHasTheRidesOnEveryStage`, `anEmptiedQueueGetsAZeroPointAndAStationNobodyWaitedAtGetsNone`, `theHeatmapShowsTheHoursAfterMidnightInTheClockHoursOfTheNextDay`, `theWaitChartKeepsTheHoursAfterMidnight`, `theEnergySeriesKeepTheGrossPowerDrawnAndTheNetPowerApart`, `theViewerFilesAreGzipForAGzipAndForAnUncompressedRun`, `theFlowMapReadsTheStationPointsAlone`, `theDashboardOfARunWithSimWrapperHasEveryFileItNamesAfterShutdown`, `theDashboardOfARunThatEndsEarlyNamesOnlyFilesThatExist`, `theCliMakesTheDashboardOfAnEarlyEndedRunInADirectoryBesideTheRun`, `aViewWhoseFilesAreMissingShowsATextBlock`.

*Limits.* Sums over lines weight by rides. The wait total takes the highest P95 of any station, which is not a P95 of the whole. The heatmap shows only the larger of two loads that fold into one clock hour.

## 15. `CablecarDashboard`: tabs and views

### In plain words

The dashboard is one web page with seven tabs: Overview (key numbers, a map), Live (cabins moving, people waiting), Stations (waits and waiting-area grades), Riders (where riders come from and go), Operation and costs, Convergence (does the result settle over the iterations), Setup (what the run assumed). If a run cannot produce a file, the view shows a short note instead of staying blank.

### Under the hood

*What it does.* `header.tab = header.title = "Cable car"`; seven tabs in the order of `TABS`. Every file is named with `extra(d, file)` = `d.compute(DashboardDataCommand.class, file, plan.commandArgs())`, which makes SimWrapper run the data command. Only where a run cannot make a file at all is a view replaced by a text block (`missing`: `<what> is not available for this run: <file> is not written.`, INFO logged).

*Where.* `simwrapper/CablecarDashboard#configure` and the private tab methods.

Colors: `CYAN = #00E5FF`, `MAGENTA = #FF2BD6`, `VIOLET = #9B7BFF`, `EMPTY = #5C6B7A`; grades A..F use `evaluation/ChartStyle.losHex` (page 3). `UNKNOWN_STOPS = 32`: if `plan.stopCount()` is empty, WARN and colors for 32 stops (a chart with more stops loses the colors of the extra bars). `iterationPoints() = plan.iteration() + 1`.

| Tab | Row id | View | Data | Settings and notes |
|---|---|---|---|---|
| Overview | `overview-tiles` | `Tile` | `KPI_TILES` | title "Key figures of iteration N" if the shown iteration is known, else "Key figures of the last iteration" |
| Overview | `overview-map` | `MapPlot` | `MAP_GEOJSON` (join `key`); datasets `stations` (`MAP_STATIONS`), `sections` (`MAP_SECTIONS`) | height 9; line color = `peakLoad` (Viridis, 5 classes); line width = `peakLoad * 0.1`; radius = `boardings * 0.02`; fill `MAGENTA` |
| Overview | `overview-rides` | `Line` | `HISTORY` | x `iteration`, column `rides` |
| Live | `live-cabins` | `Vehicles` | `VEHICLES` (`drtTrips`) | only if `hasIterationFile(VEHICLES)`, else text block; height 10 |
| Live | `live-waiting` | `XYTime` | `WAITING_POINTS` | needs analysis; height 8; `radius = waitingRadiusMeters`; breakpoints `[EMPTY, CYAN, VIOLET, MAGENTA]` over `waitingBreakpoints`; the description is built from them and says they are assumed, not a standard |
| Live | `live-pt` | `TransitViewer` | `NETWORK_GZ`, `SCHEDULE_GZ` | height 10; `customRouteTypes`: "Cable car" (`cablecarColor`, matches mode `CablecarSupplyBuilder.MODE`), then "Other pt" (`otherPtColor`, id `**`): the viewer takes the first matching rule and a list replaces its own, so without the second rule other lines would be grey and missing from the legend; always shown |
| Stations | `stations-queue` | `Area` | `QUEUE_TOTAL` | `waiting inside`, `waiting outside` |
| Stations | `stations-waits` | `Plotly` | `WAITS_TOTAL` | title "Waits per <binMinutes> minutes against the LOS bands"; solid mean (CYAN), highest P95 (MAGENTA); one dotted trace per wait bound in `losHex(g+1)` |
| Stations | `stations-los` | two `Plotly` stacked bars | `STATION_SUMMARY`, x `station` | prefixes `los` (day) and `peakLos` (title names `peakWindowMinutes`); `stopPoints()` colors |
| Stations | `stations-area-mu` | `Table` + `Bar` | `STATION_SUMMARY` | table `station`, `areaLos`, `requiredArea (m2)`, `areaPerPersonAtPeak (m2)`, no filter; bars lambda, achieved mu, nominal mu (not stacked) |
| Riders | `riders-sankey` | `Sankey` | `SANKEY` | height 9 |
| Riders | `riders-flows` | `GenericViz` `flowmap` | `FLOW_STATIONS` as `boundaries`, join column `id`; metric from `OD_STATIONS` (origin `from`, destination `to`, flow `rides`, Viridis) | height 9; `center = [lon, lat]` only if `plan.stationCenter()` is known (else the plugin goes to the first station, where stations are one blob); `zoom = flowMapZoom` |
| Riders | `riders-mode` | `Bar` stacked | `MODE_BEFORE` | x `iteration`, columns `MODES` |
| Riders | `riders-transfers` | `Table` | `TRANSFERS` | only if `hasIterationFile(TRANSFERS)`, else text block |
| Operation & costs | `operation-heatmap` | `Heatmap` | `SECTION_HEATMAP` | y `section`, columns `HOURS`, labels on |
| Operation & costs | `operation-load` | `Table` | `LINE_KPIS` | no filter |
| Operation & costs | `operation-costs` | stacked `Bar` + `Table` | `COSTS` | only if `hasIterationFile(COSTS)`; bars x `line`, columns `capital`, `staff`, `maintenance`, `insurance`, `energy`, `overhead`; table `mode`, `line`, `total`, `passengers`, `passengerKm`, `costPerPassenger`, `costPerPassengerKm`, `kWhPerPassengerKm`, `fareRevenue` |
| Operation & costs | `operation-energy` | `Area` + `Line` | `ENERGY_HOURLY` | only if `hasIterationFile("cablecar_energy.csv")`; area: drawn and recuperated; line: net power |
| Convergence | `convergence-rides-waits` | two `Line` | `HISTORY` | `rides`; `waitMean`, `waitP95` |
| Convergence | `convergence-los` | `Plotly` stacked bars | `HISTORY`, x `iteration`, prefix `los` | `iterationPoints()` colors |
| Convergence | `convergence-mode` | `Bar` stacked | `MODE_BEFORE` | as in Riders |
| Setup | `setup-table` | `Table` | `SETUP` | `showAllRows`; always shown |
| Setup | `setup-text` | `TextBlock` | none | says where the rows come from |

With `plan.analysis()` false each analysis tab is one text block (`overview-tiles`, `stations-queue`, `riders-sankey`, `operation-heatmap`, `convergence-rides-waits`; Live: `live-waiting`). `losBars` adds one `BarTrace` per grade with a color array of length `points` (Plotly applies colors point by point; a bar without a color gets the default). `lineTrace` adds a solid or dotted `ScatterTrace`.

*Inputs and outputs.* In: `DashboardPlan`. Out: the dashboard YAML written by SimWrapper (`dashboard-cablecar.yaml` for the CLI).

*When it runs.* `configure` at dashboard generation: run start, or `SimWrapper.generate` in the CLI.

*Pinned by.* `CablecarDashboardTest`: `everyTabReferencesExistingFiles`, `theDashboardFileOfADefaultRunIsTheOneOfBeforeTheSettings` and `theDashboardFileOfAFinishedDefaultRunIsPinned` (golden files `simwrapper/src/test/resources/golden/dashboard-cablecar-startup.yaml` and `dashboard-cablecar-finished.yaml`), `theYamlParses`, `withTheAnalysisOffTheViewsAreTextBlocks`, `theLosChartNamesThePeakWindowWithItsLength`, `anEarlierIterationKeepsTheColorsOfTheChartsOverTheIterations`, `everyLosTraceHasOneColorPerBarAndNoPaddedMarkerSize`.

*Limits.* The waiting-point limits are an assumption of the dashboard, not a standard. See [dashboard.md](../dashboard.md).

## 16. Dashboard settings in use

### In plain words

Five dashboard settings can be changed: on/off, map zoom, dot size, color limits, line colors.

### Under the hood

`enabled` is read only by the provider (the CLI writes the dashboard whatever it says). `flowMapZoom`, `waitingRadiusMeters`, `waitingBreakpoints` and the two colors are read via `plan.dashboard()`: the config for a run that starts, the effective `output_config.xml` for a finished one (a reanalysis's wins). Defaults, checks: section 1; use: section 15. Pinned by `theProviderReadsTheDashboardSettingsOfTheConfig`, `theCliReadsTheDashboardSettingsOfTheOutputConfig`.

## 17. `CablecarDashboardCli`

### In plain words

For a run that is already finished, you can still make the dashboard: point the command at the run folder. If the run has no analysis files (an old run), it first re-computes them from the events (the simulation's message log).

### Under the hood

*What it does.* `--run <dir> [--out <dir>] [--iteration N] [--no-reanalysis]`; `--out` defaults to the run directory; the file is `dashboard-cablecar.yaml` (`DASHBOARD_FILE`).

*Where.* `simwrapper/CablecarDashboardCli#main`, `#write`, `#dataDirectory`, `#hasAnalysisFiles`, `#checkIteration`, `#generated`.

*How it is computed (`write(run, out, iteration, reanalysis)`).*
1. `run` must be a directory. With `--iteration N`, `checkIteration`: N needs an events file (`ITERS/it.N/<prefix.>N.events.xml[.gz|.zst]`) or a `cablecar_stations.csv` in the run or in `cablecar-reanalysis`; else an error lists the iterations the run has, before anything is analysed or written.
2. `dataDirectory(run, reanalysis)`: `run` if `hasAnalysisFiles(run)`; else `run/cablecar-reanalysis` (`CablecarReanalysis.DEFAULT_OUTPUT`) if it has them; else, with `--no-reanalysis`, an error; else, if there are iterations with events files (none: error), `CablecarReanalysis.reanalyse(run, iterations, reanalysed, ["--config:cablecar.writeVehicleAnimation=true"])`.
3. `hasAnalysisFiles(dir)`: a file ending in `cablecar_stats.csv` in `dir`, and an iteration directory with `cablecar_stations.csv` and, if the config of `dir` (`RunFiles.analysisSettings().writeVehicleAnimation()`) wrote the animation, a file ending in `cablecar_vehicles.json.gz`. Files without an animation that the config wrote (a run from before the file existed) give WARN and count as missing, so the run is re-analysed. A run whose config switched the animation off keeps its files; the Live view then shows a text block.
4. `new RunFiles(run, data, iteration)`; if an iteration was given but has no station file in `data`: error.
5. `DashboardData.write(runFiles, out/analysis/cablecar)`, because a finished run has everything.
6. `SimWrapper.create()`, add `CablecarDashboard(DashboardPlan.finished(runFiles, <data relative to run, or "">))`, `generate(scratch)`; exactly one `dashboard-*.yaml` must result (`generated`, else `IllegalStateException`); it is moved to `out/dashboard-cablecar.yaml` (replace); the scratch directory is deleted.
7. Shown: the last iteration with analysis files, or N; charts over iterations still cover the run's last iteration.

Argument errors (`IllegalArgumentException` with usage text): unknown option or missing value, non-numeric `--iteration`, missing `--run`.

*Pinned by.* `CablecarDashboardTest`: `theCliWritesTheDashboardForAFinishedRun`, `theCliReanalysesARunWithoutAnalysisFiles`, `theCliShowsTheIterationItIsGiven`, `anIterationTheRunDoesNotHaveFailsBeforeAReanalysis`, `theCliFailsWithoutReanalysisOnARunWithoutAnalysisFiles`, `theCliWithNoReanalysisUsesTheFilesOfARunThatHasThem`, `theCliKeepsARunWrittenWithoutTheAnimation`, `aRunWithoutTheAnimationFileHasNoCompleteAnalysisFiles`.

*Limits.* Reanalysis needs events files; its effective config is its own (page 3).

## Data flow

```
config file / --config: / --yaml
      | Config.checkConsistency (CablecarConfigGroup + sets)
      v
RunCablecar  (--sample f)
  prepareConfig  : PopulationSample.apply: flow/storage factor = f, cablecar.sampleSize = f, capacity learning off if f<1
  prepareScenario: PopulationSample.keep (keyed draw) -> scaleVehicleTypes -> CablecarSupplyBuilder.addCablecars
  prepareControler: Cablecar.install
      v
Cablecar.install -> SBBTransitModule + SBB engine + CablecarModule
  CablecarModule -> validateConfig, KeyedRandomDurationSource, CablecarQSimModule (companions at f<1)
                 -> analysis handlers + CablecarAnalysisListener + CostModule  (if cablecar.analysis)
                 -> FareModule, RaptorOccupancyFixModule (-> CablecarOccupancyNormalizer)
      | run: events -> per-iteration analysis files (page 3)
      v
SimWrapper, run start: CablecarDashboardProvider -> CablecarDashboard(DashboardPlan.live)
SimWrapper, run end  : DashboardDataCommand -> DashboardData.write(RunFiles) -> analysis/cablecar/* (22 files)
Finished run (CLI)   : CablecarDashboardCli -> [CablecarReanalysis] -> DashboardData.write
                       -> CablecarDashboard(DashboardPlan.finished) -> dashboard-cablecar.yaml
```

## Discrepancies found

None open. The items found while writing this page were fixed on 2026-10-31: `--sample` with `--no-cablecar` (documented in `docs/configuration.md` and `docs/samples.md`), the spelling `qsim.flowCapacityFactor`, the `checkConsistency` and `getEvaluationParameters` javadocs, and the label of the lambda column (now `arrivals per minute, busiest minute (λ)`).
