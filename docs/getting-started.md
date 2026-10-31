# Getting started

[← Documentation index](README.md)

Build the project, add the cable car to a MATSim runner and run the two examples: a small grid scenario and the calibrated Sioux Falls scenario. The target is MATSim 2026.0 on Java 25.

## Requirements

- JDK 25. In PowerShell, run `. .\scripts\env.ps1` first. It selects the newest Temurin 25 under `C:\Program Files\Eclipse Adoptium` for the current shell only. The script is [`scripts/env.ps1`](../scripts/env.ps1).
- Maven comes with the wrapper (`mvnw`, Maven 3.9.8).

## Build

```powershell
. .\scripts\env.ps1
.\mvnw verify
```

`verify` builds the project and runs the tests of the default build. The CI workflow sets `-Dmatsim.preferLocalDtds=true` (through `JAVA_TOOL_OPTIONS`) so that a slow DTD server of MATSim cannot fail the build; set the same property if a local build stalls on a DTD fetch. The default build includes `CapacityLearningTest`, which needs the workaround for matsim-org/matsim-libs#5236, see [Known limitations](limitations.md#capacity-learning).

## Use as a dependency

Releases are published to GitHub Packages. From v2.0.0 on, add the repository and the dependency to your `pom.xml`:

```xml
<repositories>
	<repository>
		<id>github</id>
		<url>https://maven.pkg.github.com/TUBS-IVS/matsim-cablecar</url>
	</repository>
</repositories>

<dependency>
	<groupId>org.matsim.contrib</groupId>
	<artifactId>cablecar</artifactId>
	<version>2.0.0</version>
</dependency>
```

GitHub Packages needs a login even for reading. Put a `<server>` with the id `github`, your GitHub user name and a personal access token with the `read:packages` scope into `~/.m2/settings.xml`.

The SimWrapper dashboard is a second artifact of the same release. Add it beside the contrib if your runs use SimWrapper. It brings SimWrapper and its dependencies, which the contrib does not need:

```xml
<dependency>
	<groupId>org.matsim.contrib</groupId>
	<artifactId>cablecar-simwrapper</artifactId>
	<version>2.0.0</version>
</dependency>
```

A run with `SimWrapperModule` and a cable car then gets the dashboard; see [Dashboard](dashboard.md).

A release is made by pushing a tag `v<version>`. The workflow `release.yml` has two jobs. The first sets the version from the tag in `pom.xml` and deploys the contrib. The second starts when the first has succeeded: it sets the version in `pom.xml` and in `simwrapper/pom.xml`, builds the contrib from the tag with its test jar, and deploys the dashboard module `simwrapper/` to the same repository. The contrib's release contains the jar, its sources and its javadoc; the module's contains the jar. Started by hand, the workflow only builds the runner jar and deploys nothing. Between releases both poms hold the same `X.Y.Z-SNAPSHOT` literal, so change both when you change the version in `pom.xml` (a test of the module checks that they agree); see [Dashboard](dashboard.md).

If a release stops half way, with the contrib published and the second job failed, open the run in the Actions tab of the repository and choose "Re-run failed jobs". That repeats the second job only. "Re-run all jobs" would deploy the contrib a second time, and GitHub Packages does not overwrite a published release version. If the first job itself failed during its deploy, delete that version on the Packages page of the repository before you re-run it.

## Runner jar

The profile `runner` builds a single jar with all dependencies, which runs the Sioux Falls example without Maven:

```powershell
.\mvnw -Prunner -DskipTests package
java -jar target/cablecar-2.0.0-SNAPSHOT-runner.jar --help
```

The jar does not contain the scenario files. Run it from the repository root, or pass `--config <file>`.

## Activation

Register the SBB config group before the scenario is created and add the cable car supply. Then there are two ways to put the cable car on the controller. The short one is the convenience helper `Cablecar.install`, which plays the part that `DrtControlerCreator` plays for DRT:

```java
Config config = ConfigUtils.loadConfig(path, new CablecarConfigGroup(), new SBBTransitConfigGroup());
Scenario scenario = ScenarioUtils.loadScenario(config);
CablecarSupplyBuilder.addCablecars(scenario);
Controler controler = new Controler(scenario);
Cablecar.install(controler);
controler.run();
```

The other is the MATSim way, as with the contribs of matsim-libs: install the modules yourself. These three lines are what `Cablecar.install(controler)` does for a scenario with a cable car:

```java
controler.addOverridingModule(new SBBTransitModule());
controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
controler.addOverridingModule(new CablecarModule());
```

SwissRailRaptor, the router, is MATSim's default and needs no step of its own. SBB's deterministic transit engine is not the default: it comes with the `sbb-extensions` contrib, `SBBTransitModule` only installs it, and the QSim components select it. Without that second line MATSim's own transit engine would drive the cabins on the network, and the cable car stop handler factory refuses to start with a message that names both ways. `Cablecar.install` also selects the QSim component `CablecarQSimModule.STOP_HANDLER_LOG`, which only logs the handler counts at the end of each iteration; add it to the QSim components by hand if you want that log.

`CablecarModule` is driven by the `cablecar` config group: what it binds follows the parameters there, as described in [Configuration](configuration.md). It brings the fare (`FareModule`, which binds nothing with the fare off) and the workaround for matsim-org/matsim-libs#5236 (`RaptorOccupancyFixModule`, active with capacity constraints only) with it, so a cable car run needs no other cable car module (do not add `FareModule` next to it). `Cablecar.install` adds `CablecarModule` itself: use either of the two, not both; with both the run stops at its start with "CablecarModule is installed twice; use either Cablecar.install or CablecarModule". It needs the cable car supply in the scenario: without `CablecarSupplyBuilder.addCablecars(scenario)` the run stops at its start with a message that says so and names `cablecar.cablecarFile`. For a scenario without a cable car (a base run, for example) leave the module out; `Cablecar.install` then installs only the fare, the bus costs and the workaround.

`CablecarModule` checks the configuration again, binds the specification and the keyed service time draws, and replaces the transit stop handler factory: cable car vehicles get the cable car stop handler, every other vehicle the default handler (`ComplexTransitStopHandlerFactory`); a custom stop handler factory you set for other vehicles is replaced. Loading the config group alone changes nothing. The module also installs the events analysis and the trajectory exporter, see [Analysis](analysis.md) and [Visualization](visualization.md).

The cable car and SBB classes of the snippets are:

- `org.matsim.contrib.cablecar.config.CablecarConfigGroup`
- `org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder`
- `org.matsim.contrib.cablecar.Cablecar`
- `org.matsim.contrib.cablecar.CablecarModule`
- `ch.sbb.matsim.config.SBBTransitConfigGroup`
- `ch.sbb.matsim.mobsim.qsim.SBBTransitModule`
- `ch.sbb.matsim.mobsim.qsim.pt.SBBTransitEngineQSimModule`

The example runners follow this pattern: [`RunCablecarSiouxFalls`](../src/main/java/org/matsim/contrib/cablecar/examples/RunCablecarSiouxFalls.java) shows it with a loaded config, and the grid runner [`RunCablecarExample`](../src/test/java/org/matsim/contrib/cablecar/examples/RunCablecarExample.java) with a generated one.

### What `addCablecars` adds

`CablecarSupplyBuilder.addCablecars(scenario)` reads the file named by `cablecar.cablecarFile`, validates the configuration and the file together, and builds standard MATSim public transport supply from them. If anything is invalid, it throws a `CablecarValidationException` before it changes the scenario. Call it before you create the `Controler`. It adds:

| Object | Generated id | Remark |
|---|---|---|
| Node | `cc_<station>` | One per station that a route uses. |
| Links | `cc_<route>_<i>` | Network mode `cablecar`. Link 0 is a loop of 1 m at the first station; link i joins stop i-1 and stop i. |
| Stop facility | `cc_<route>_<station>` | One per station and direction. The analysis files list it as `stopFacility`. |
| Transit line | `cc_<line>` | One per line of `cablecar.xml`. |
| Transit route | `cc_<route>` | One per route, that is one per direction. |
| Departure and vehicle | `cc_<route>_<k>` | One vehicle per departure, k counting from 0. The vehicle type `cc_<cabin type>` has the seats of the cabin and no standing room. |

All generated ids start with `cc_`. If one of them exists already, or is generated twice, `addCablecars` throws an `IllegalStateException` that lists the ids, again before it changes the scenario. The specification is kept as a scenario element, from which `CablecarModule` reads it.

## Settings the validator insists on

`addCablecars` and `CablecarModule` check the other config groups. They fail with a list of problems, and they never change a setting silently. In short:

- `SBBPt` is registered and lists `cablecar` in `deterministicServiceModes`. `cablecar` is neither a transit passenger mode (`transit.transitModes`) nor a QSim main mode (`qsim.mainModes`).
- QSim runs with a 1 s time step and one thread. The mobsim is `qsim`. Any population sample is allowed; below 100 % set `cablecar.sampleSize` to the sample, see [Model](model.md#samples-below-100-).
- Transit runs in the mobsim (`transit.useTransit` and `transit.usingTransitInMobsim`).
- The outputs have a way to WGS84: a `geoAnchor` in `cablecar.xml`, or a `global.coordinateSystem` that MATSim can transform. Otherwise switch the outputs off.

The table with the validation code of each rule is in [Configuration](configuration.md#required-settings). Passengers are routed by SwissRailRaptor; both examples set `transit.routingAlgorithmType` to `SwissRailRaptor`, see [Model](model.md#departure-time-and-swissrailraptor).

## Run the examples

Both example runners live in the test sources, `src/test/java/org/matsim/contrib/cablecar/examples/`. The POM sets the classpath scope of the exec plugin to `test`, so `exec:java` finds them. Run the commands from the repository root. Both runners delete their output directory if it exists.

In a POSIX shell, use `./mvnw` instead of `.\mvnw`.

### Grid example

`RunCablecarExample` runs MATSim's `pt-tutorial` grid (3 × 3 km, 19 nodes and 54 links in the fictional coordinate system `Atlantis`, one train line) with a cable car A-B-C in both directions, a feeder bus to A and a slower direct bus A-C. The cable car comes from `grid-cablecar.xml`: 10-seat cabins, a 12 s headway and 240 s per section. These values are synthetic placeholders.

```powershell
. .\scripts\env.ps1
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarExample" "-Dexec.args=--profile fixed --output output/grid-fixed"
```

`--profile` selects the demand and the routing:

| Profile | Demand | Iterations | Routing |
|---|---|---|---|
| `fixed` | 20 travelers with handcrafted routes on cable car route `AC`, from A to C, one every 4 s from 07:00:00 | 1 | None; the routes are given. |
| `routed` | 20 travelers whose pt leg has no route, one every 4 s from 07:00:00 | 1 | SwissRailRaptor. |
| `learning` | 100 travelers as in `routed`, one every 2 s from 07:00:00 | 11 (iterations 0 to 10), strategies BestScore (0.8) and ReRoute (0.2) | SwissRailRaptor with `swissRailRaptor.useCapacityConstraints` on. |

The `learning` profile switches capacity learning on; `Cablecar.install` then also installs the workaround for matsim-org/matsim-libs#5236 (`cablecar.raptorOccupancyFix`, default true). See [Known limitations](limitations.md#capacity-learning) for what that means on MATSim 2026.0.

### Sioux Falls example

`RunCablecarSiouxFalls` runs the calibrated Sioux Falls scenario of `scenarios/siouxfalls` (EPSG:26914, the full population of 84,110 persons) with one cable car line, `L1` with three stations, from `scenarios/siouxfalls/cablecar.xml`. It reads `scenarios/siouxfalls/config.xml` relative to the working directory. Events and plans are written every 50 iterations, the analysis files every 10 iterations and in the first and last iteration. There is no capacity learning. The inputs are copies of the calibrated scenario of the TUBS-IVS repository matsim-siouxfalls-ptopt, see [`PROVENANCE.md`](../scenarios/siouxfalls/PROVENANCE.md).

```powershell
$env:MAVEN_OPTS = '-Xmx8g'
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarSiouxFalls" "-Dexec.args=--output output/siouxfalls-example --iterations 100"
```

`RunCablecarSiouxFalls` is a `MATSimApplication` (MATSim's command line for scenarios, built on picocli, as in matsim-berlin's `OpenBerlinScenario`). Its command line, the protocol of the calibration scripts:

```
[run] [--config <file>] [--cablecar <file>] [--no-cablecar] [--yaml <file>] [--plans <file>] --output <dir>
      [--runId <id>] [--sample <f>] --iterations <n> [--config:<module>.<param>=<value> ...]
```

| Option | Meaning |
|---|---|
| `run` | The MATSimApplication command that runs the scenario. The runner adds it when it is missing. |
| `--config <file>` | The MATSim config, default `scenarios/siouxfalls/config.xml`. |
| `--output <dir>` | The output directory, `controller.outputDirectory`. Required. |
| `--iterations <n>` | The last iteration, `controller.lastIteration`. Required. |
| `--cablecar <file>` | The cable car file, replaces `cablecarFile` of the `cablecar` module. |
| `--no-cablecar` | Runs without a cable car. The fare of the config stays, so this is the base run of a calibration with prices but without the cable car. Not combinable with `--cablecar`. |
| `--yaml <file>` | Config values in the YAML form of MATSimApplication, for example the mode constants of the calibration in `scoring.scoringParameters[0].modeParams[]` (`mode`, `constant`); a parameter set is matched by its values, a mode by `mode`. The run stops before it starts if the file names a module, parameter set or parameter that the config does not know, if it holds no value, or if it sets a value that `--iterations`, `--output` or `--runId` replaces. The run logs the mode constants it uses. |
| `--plans <file>` | The input plans file, replaces `plans.inputPlansFile`. |
| `--runId <id>` | Run id; it prefixes the output files. |
| `--sample <f>` | Runs a population sample *f*, 0.001 to 1, for example `--sample 0.1`. See [Samples](samples.md). |
| `--config:<module>.<param>=<value>` | Sets any config parameter. `controller.lastIteration` and `controller.outputDirectory`, and `controller.runId` together with `--runId`, are refused, because the option would replace them; use the option. |
| `--post-processing <enabled\|disabled\|post_process_only>` | From MATSimApplication, default `enabled`. The runner has no post-processing commands, so only `post_process_only` changes anything: it skips the simulation. |
| `--help`, `-h` | Prints the options and exits. |
| `--version`, `-V` | From MATSimApplication; prints the version information, which the runner does not set, and exits. |

The config file wins over the runner. Before it reads the file, the runner sets `controller.overwriteFiles` to `deleteDirectoryIfExists`, `controller.compressionType` to `gzip`, `controller.writeEventsInterval` and `controller.writePlansInterval` to 50 and `cablecar.writeAnalysisInterval` to 10; a value the config file gives replaces each of them (`scenarios/siouxfalls/config.xml` sets the two intervals to 50 and leaves the rest to the runner). After the file the runner sets the values of its own options (`--cablecar`, `--plans`, `--sample`; `--sample` sets the values listed in [Samples](samples.md)) and what the cable car needs: `transit.routingAlgorithmType` `SwissRailRaptor` and `cablecar` as the only mode of `SBBPt.deterministicServiceModes`. Then MATSimApplication applies, in this order, the `--yaml` file, the `--config:` overrides, and `--iterations`, `--output` and `--runId`; each step wins over the ones before it. The paths of `--cablecar`, `--yaml` and `--plans` are resolved against the working directory. A path in a `--config:` override is passed on as written and is resolved like any config value, relative to the directory of the config file.

Besides `run`, MATSimApplication offers the commands `gui` (the MATSim GUI), `help <command>` and `generate-completion` (a bash/zsh completion script). A wrong option or value, or a refused `--yaml` or `--config:` value, stops the runner before the simulation with a non-zero exit code.

The prices of the config are the v2 prices of design section 9: car `monetaryDistanceRate` -0.00015, a pt fare of 1.5 per trip (`cablecar` module, parameter set `fare`), and the mode constants car -0.246 and pt 0.052. The constants are start values for the calibration (section 9.4), not calibrated ones. See [`PROVENANCE.md`](../scenarios/siouxfalls/PROVENANCE.md).

The documented run used `MAVEN_OPTS=-Xmx8g` and took about 40 minutes for iterations 0 to 100 on the development machine. The [Sioux Falls example](siouxfalls-cablecar-first-line.md#setup-and-command) page has the command in POSIX form, which also uses Maven's offline mode (`-o`), and the results of the run.

## Where the outputs land

Everything goes to the directory given by `--output`, the controller output directory:

| File | Location | Written |
|---|---|---|
| `cablecar_geometry.geojson` | Output directory | Once at startup, if `cablecar.writeGeometry` is on (the default). |
| `output_cablecar.xml` | Output directory | Once at startup. The expanded specification: technologies, cabins and defaults resolved. |
| `cablecar_stats.csv`, `cablecar_station_stats.csv`, `cablecar_mode_shift.csv` and the charts `cablecar_stats_*_<line>.png` | Output directory | The files in every iteration. The charts in the last iteration and every `controller.createGraphsInterval`-th iteration, once the run has two iterations. See [Analysis](analysis.md#over-the-iterations). |
| `N.cablecar_stations.csv`, `N.cablecar_queue_per_minute.csv`, `N.cablecar_passengers.csv.gz`, `N.cablecar_trajectories.json` | `ITERS/it.N/` | In the first iteration, in the last one as the controller reports it (also after an early end by a termination criterion) and every `cablecar.writeAnalysisInterval`-th iteration. Not at all if the interval is 0. |
| `N.cablecar_boardings.csv`, `N.cablecar_waits.csv`, `N.cablecar_section_loads.csv`, `N.cablecar_transfers.csv`, `N.cablecar_od.csv`, `N.cablecar_operation.csv` and the charts `N.cablecar_*_<line>.png` | `ITERS/it.N/` | The files in the same iterations as the files above. The charts in those iterations that `controller.createGraphsInterval` also selects. See [Analysis](analysis.md#one-day-in-detail). |
| `output_cablecarCosts.xml` | Output directory | Once at startup. The effective cost parameters of the run; the re-analysis reads them. See [Costs](costs.md). |
| `N.cablecar_costs.csv`, `N.cablecar_energy.csv` | `ITERS/it.N/` | In the same iterations as the other day files; not with `cablecar.analysis` off. See [Costs](costs.md#output-files). |
| `N.cablecar_vehicles.json.gz` | `ITERS/it.N/` | In the same iterations as the trajectories; the cabin animation of the [dashboard](dashboard.md). |
| `N.events.xml.zst` and `output_events.xml.zst` | `ITERS/it.N/` and the output directory | As `controller.writeEventsInterval` says. The analysis files do not depend on it. |

The grid runner also copies `grid-cablecar.xml` into the output directory and points the config to the copy.

The columns of the analysis files and the charts are in [Analysis](analysis.md). The geometry file and the trajectories are in [Visualization](visualization.md). The `cablecar.xml` format is in [Configuration](configuration.md).
