# Configuration

[← Documentation index](README.md)

This page lists every setting of the cable car contrib: what it does, its default and where you set it. Change a setting only when you need another value; every setting except `cablecarFile` has a default.

## Quick start

A run with a cable car needs two things in your MATSim `config.xml`: the usual transit settings, and the `cablecar` module. The transit settings are the ones in [Required settings](#required-settings) (SwissRailRaptor routing, the SBB transit engine, one QSim thread, a time step of 1 s). `cablecarFile` is the only `cablecar` setting a run with a cable car must have; a run with only a fare needs none.

The `cablecar` module can be one line:

```xml
<module name="cablecar">
	<param name="cablecarFile" value="cablecar.xml" />
</module>
```

`cablecar.xml` describes the cable car, see [The `cablecar.xml` format](#the-cablecarxml-format). The path is relative to the config file. Everything else keeps its default. How to add the cable car to a run in Java is in [Getting started](getting-started.md#activation).

To change a value, add a `param` line to the module. This writes the per-iteration analysis files every 10th iteration:

```xml
<module name="cablecar">
	<param name="cablecarFile" value="cablecar.xml" />
	<param name="writeAnalysisInterval" value="10" />
</module>
```

### A complete minimal config

The modules below are the ones that matter for the cable car; your network, plans, scoring and replanning modules stay as they are. Paths are examples.

```xml
<config>
	<module name="controller">
		<param name="lastIteration" value="0" />
		<param name="outputDirectory" value="output" />
		<param name="mobsim" value="qsim" />
	</module>
	<module name="qsim">
		<param name="timeStepSize" value="00:00:01" />
		<param name="numberOfThreads" value="1" />
	</module>
	<module name="transit">
		<param name="useTransit" value="true" />
		<param name="usingTransitInMobsim" value="true" />
		<param name="transitScheduleFile" value="transitSchedule.xml.gz" />
		<param name="vehiclesFile" value="transitVehicles.xml" />
		<param name="routingAlgorithmType" value="SwissRailRaptor" />
	</module>
	<module name="SBBPt">
		<param name="deterministicServiceModes" value="cablecar" />
	</module>
	<module name="cablecar">
		<param name="cablecarFile" value="cablecar.xml" />
	</module>
</config>
```

## What can I set, and where

| What | Where | Details |
|---|---|---|
| The cable car itself: stations, lines, cabins, times | the file `cablecar.xml` | [The `cablecar.xml` format](#the-cablecarxml-format) |
| Cabin size and headway | `cablecar.xml`, by a technology or by hand | [Technologies](#technologies), [Element reference](#element-reference) |
| The run: file names, output switches, sample size | module `cablecar` of the config | [Config group `cablecar`](#config-group-cablecar) |
| The analysis: bins, wait and area grades, baseline of the mode shift | parameter set `evaluation` of the module `cablecar` | [Parameter set `evaluation`](#parameter-set-evaluation) |
| The SimWrapper dashboard: zoom, radius, colors | parameter set `dashboard` of the module `cablecar` | [Parameter set `dashboard`](#parameter-set-dashboard) |
| The pt fare and the cable car surcharge | parameter set `fare` of the module `cablecar` | [Pt fare](#pt-fare) |
| Costs: prices, lifetimes, energy | a cost file, named by `costsFile` | [Costs](costs.md) |
| Other MATSim settings that the contrib reads or requires | the usual MATSim modules | [Other MATSim settings](#other-matsim-settings), [Required settings](#required-settings) |
| Options of the programs, for example a population sample | the command line | [Command line](#command-line) |
| What you cannot set | | [Fixed in the model](#fixed-in-the-model) |
| Where the files of a run are written | the output directory of the run | [Analysis](analysis.md) |

A sample run needs one option. This simulates 10 % of the population; it also sets the QSim factors and `cablecar.sampleSize` to 0.1 (see [Samples](samples.md)):

```
run --output out --iterations 100 --sample 0.1
```

## Config group `cablecar`

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `cablecarFile` | string | `none` | The cable car file, relative to the config file; a run with a cable car needs it. |
| `boardingModel` | stochastic or fifo | `stochastic` | Global boarding policy at stops without a local step rule. Choose `fifo` for capacity-only boarding. |
| `writeAnalysisInterval` | int, 0 or more | `1` | How often the per-iteration analysis files and charts are written; 0 switches them off. |
| `writeGeometry` | boolean | `true` | Write the geometry of the cable car once at startup. |
| `analysis` | boolean | `true` | Switch the whole cable car analysis on or off. |
| `raptorOccupancyFix` | boolean | `true` | Works around a known MATSim bug; leave it on. |
| `outsideWaitingUtilsPerHour` | number | `0` | Score per hour for each person who waits outside a full waiting area; 0 switches it off. |
| `sampleSize` | number, 0.001 to 1 | `1` | The simulated population share. It determines cable car companions and the expansion of bus boardings, bus passenger-kilometres and fare revenue to full demand, including in runs without a cable car. |
| `costsFile` | string | `none` | Path to your own cost file, relative to the config file. |
| `autoAreaPerPersonSquareMeters` | number, above 0 | `0.3` | Waiting area per person that sets the capacity when a stop says `waitingAreaCapacity="auto"`. |
| `writePassengerFile` | boolean | `true` | Write `cablecar_passengers.csv.gz` in the iterations that write analysis files. |
| `writeTrajectories` | boolean | `true` | Write the cabin trajectories, `cablecar_trajectories.json`, in those iterations. |
| `writeVehicleAnimation` | boolean | `true` | Write the cabin animation, `cablecar_vehicles.json.gz`, in those iterations. |

Details:

- **`cablecarFile`.** A run with only a fare needs no file. Without it a run with a cable car stops with the message `cablecar.cablecarFile is required`.
- **`writeAnalysisInterval`.** The files are written in the first and last iteration and in every n-th one in between. The files that cover all iterations (`cablecar_stats.csv` and others) are written every iteration. Use 10 or more for big runs. A negative value is refused. The operation of the cable car is not affected.
- **`writeGeometry`.** A section with one point after removing repeated points is left out, with a warning, because a LineString needs two.
- **`analysis`.** Off binds no analysis handler, listener or file, including the KPI files (the over-iteration files and the per-iteration files and charts). The geometry is still written if `writeGeometry` is on. Operation and events are not affected. Calibration runs switch it off.
- **`raptorOccupancyFix`.** It works around matsim-org/matsim-libs#5236 and only matters with capacity learning (`swissRailRaptor.useCapacityConstraints`); without it, it changes nothing. See [Known limitations](limitations.md#capacity-learning).
- **`outsideWaitingUtilsPerHour`.** A disutility is negative, for example -1. Each person who walks in and has to wait outside gets this score per hour of waiting, as a `PersonScoreEvent` of kind `cablecarOutsideWaiting`. One value for all stations; it must be a finite number. See [Model](model.md#waiting-area-limit).
- **`sampleSize`.** Use the same value as `qsim.flowCapacityFactor` (the validator warns if they differ); the lowest value is 0.001. Below 1, every agent who joins a queue brings companions who queue, ride and alight like persons but are not MATSim agents, so the cable car runs at full size. Not supported with capacity learning. See [Model](model.md#samples-below-100-).
- **`costsFile`.** It replaces the shipped defaults (`cablecar-costs.xml`) key by key; see [Costs](costs.md). A problem in it has the code `COSTS`.
- **`autoAreaPerPersonSquareMeters`.** The waiting area of a stop divided by this value, rounded down, is the number of people allowed in. 0.3 m² per person is the limit for an acceptable crowd (LOS D, after Flesser). `output_cablecar.xml` holds the resulting number. See [Stop attributes](#stop-attributes).
- **`writePassengerFile`.** The wait bins of `cablecar_waits.csv` do not need the file.
- **`writeVehicleAnimation`.** With it off the dashboard shows a text block in place of the cabin animation; see [Dashboard](dashboard.md).

The `cablecar` module with all its parameters (`costsFile` is optional; `my-costs.xml` stands for your own file, not for the shipped defaults, which need no entry):

```xml
<module name="cablecar">
	<param name="cablecarFile" value="cablecar.xml" />
	<param name="writeAnalysisInterval" value="10" />
	<param name="writeGeometry" value="true" />
	<param name="analysis" value="true" />
	<param name="raptorOccupancyFix" value="true" />
	<param name="outsideWaitingUtilsPerHour" value="0.0" />
	<param name="sampleSize" value="1.0" />
	<!-- optional: your own cost file, which replaces the shipped defaults key by key -->
	<param name="costsFile" value="my-costs.xml" />
	<param name="autoAreaPerPersonSquareMeters" value="0.3" />
	<param name="writePassengerFile" value="true" />
	<param name="writeTrajectories" value="true" />
	<param name="writeVehicleAnimation" value="true" />
</module>
```

The KPI files and charts also use settings of other modules, listed under [Other MATSim settings](#other-matsim-settings). The files and charts are in [Analysis](analysis.md).

## Parameter set `stochasticSharing`

In the MATSim `cablecar` module, use the optional coefficient set to customise the default stochastic policy. An explicit `sharingRule` on a route stop takes precedence. For the capacity-only FIFO control, set `<param name="boardingModel" value="fifo"/>` and leave the boarding route stop without a local rule. Setting `beta` to zero instead enables stochastic sharing independent of queue length. [Compare the four settings](queueing-models.md#four-boarding-settings)

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `alpha` | number | `2.6` | Baseline willingness to share, in log odds. Any finite value. |
| `beta` | number | `1.4` | Increase in log odds per cabin capacity of people behind the queue head. Finite and nonnegative. Set to zero for stochastic sharing independent of pressure. |
| `gamma` | number | `4` | Decrease in log odds across the occupancy range. Finite and nonnegative. |

```xml
<module name="cablecar">
    <param name="cablecarFile" value="cablecar.xml"/>
    <parameterset type="stochasticSharing">
        <param name="alpha" value="2.6"/>
        <param name="beta" value="1.4"/>
        <param name="gamma" value="4.0"/>
    </parameterset>
</module>
```

The coefficients are illustrative. With one place left, the defaults give about a 20%, 50% or 80% chance of accepting it when zero, one or two cabin loads wait behind the head. [Boarding model](model.md#stochastic-sharing)

For a first grouping scenario, the packaged BRT example uses `alpha=2.6`, `beta=1.4` and `gamma=4`. These are the contrib defaults. [Runnable example config](../src/main/resources/cablecar/examples/grouping-brt/config.xml) · [Sensitivity across nine operating points](../README.md#how-sensitive-are-the-results)

## Parameter set `evaluation`

The parameter set `evaluation` holds the settings of the cable car analysis. A config without it uses the defaults below.

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `waitBoundsMinutes` | 5 numbers, ascending | `5,10,15,20,30` | The waits in minutes at which the waiting time grades B to F begin. |
| `areaBoundsSquareMeters` | 5 numbers, descending | `1.2,0.9,0.7,0.3,0.2` | The square meters per waiting person down to which the area grades A to E reach. |
| `peakWindowMinutes` | int, above 0 | `60` | Length of the peak window of a station. |
| `binMinutes` | int, divides 60 | `15` | Width of the bins of the boarding and wait files and charts. |
| `modeShiftBaselineTrips` | string | `none` | Path to the trips file of a reference run, the baseline of the mode before. |

Details:

- **`waitBoundsMinutes`.** Flesser's waiting time grades: a wait below the first value is A. They grade the waits (`losA` … `losF`, the `los` column of the passengers file) and give the LOS markers of the wait charts and the dashboard. Numbers above 0, strictly ascending, comma-separated.
- **`areaBoundsSquareMeters`.** Numbers above 0, strictly descending, comma-separated; below the last is F. The fourth, the LOS D bound, also gives `requiredArea` (bound × `maxWaiting`) and the LOS D/E marker of the queue charts.
- **`peakWindowMinutes`.** The peak window is the window with the most queue entries: `peakHourStart`, `peakLos*`, `queueAtPeakHourEnd` and `drainMinutesAfterPeakHour`. The columns keep their names.
- **`binMinutes`.** It sets the bins of `cablecar_boardings.csv` and `cablecar_waits.csv`, of their day charts and of the dashboard's wait chart.
- **`modeShiftBaselineTrips`.** The mode before of a cable car trip is the `main_mode` of the row with the same `person` and `trip_number` in this file, for example the `output_trips.csv.gz` of the same scenario without the cable car. Without it, the baseline is the trips of the first iteration of the run. See [Analysis](analysis.md#definitions) for both cases.

`output_config.xml` lists the set with the values used; the reanalysis, the dashboard and the figure scripts read them from there. A wrong value stops the run with a message that names the parameter.

```xml
<module name="cablecar">
	<parameterset type="evaluation">
		<param name="waitBoundsMinutes" value="5,10,15,20,30" />
		<param name="areaBoundsSquareMeters" value="1.2,0.9,0.7,0.3,0.2" />
		<param name="peakWindowMinutes" value="60" />
		<param name="binMinutes" value="15" />
		<!-- optional: the trips of a reference run as the baseline of the mode before -->
		<param name="modeShiftBaselineTrips" value="../base-run/output_trips.csv.gz" />
	</parameterset>
</module>
```

The reference trips file is MATSim's `output_trips.csv.gz` (or `.csv`). Its header must have the columns `person`, `trip_number` and `main_mode`; the delimiter (`;`, `,` or a tab) is found from the header. MATSim numbers the trips of a plan from 1 between activities that are not stage activities, as the analysis does. A trip the file lacks, or whose `main_mode` is empty, has the mode before `unknown`. A relative path is resolved against the directory of the config file when the file is read; the config itself is not changed, so `output_config.xml` holds the path as it was given. A URL (`file:/...`) is used as written. The reanalysis resolves a relative path against the run directory, where `output_config.xml` lies, and stops before it writes anything if no file is there.

Note: on the command line a parameter of the set is addressed as `--config:cablecar.evaluation[*=*].<param>=<value>`, for example `--config:cablecar.evaluation[*=*].binMinutes=30`; `[*=*]` selects the one set.

## Parameter set `dashboard`

The parameter set `dashboard` holds the settings of the SimWrapper dashboard ([Dashboard](dashboard.md)). It is part of the `cablecar` module, so the config needs no SimWrapper class.

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `enabled` | boolean | `true` | Whether a run with SimWrapper gets the cable car dashboard. |
| `flowMapZoom` | int, 1 to 22 | `11` | Zoom of the flow map of the Riders tab. |
| `waitingRadiusMeters` | number, 5 to 50 | `50` | Radius in meters of the dots of the waiting points of the Live tab. |
| `waitingBreakpoints` | 3 numbers, ascending | `1,5,20` | The numbers of waiting people at which the color of a waiting point changes. |
| `cablecarColor` | `#RRGGBB` | `#00E5FF` | Color of the cable car in the pt network view of the Live tab, and of the route and the name plates' border in its cabin view. |
| `otherPtColor` | `#RRGGBB` | `#888888` | Color of the other pt lines in the same view. |

Details:

- **`enabled`.** The dashboard is added if the config has a `cablecarFile` and this is true. The dashboard command of a finished run ignores it.
- **`flowMapZoom`.** 11 shows a city.
- **`waitingRadiusMeters`.** 50 is the largest radius the view accepts.
- **`waitingBreakpoints`.** Numbers above 0, strictly ascending, comma-separated. They separate the four colors of the waiting points: below the first (grey), then up to the second (cyan), the third (violet) and above (magenta). An assumption of the dashboard, not a standard.

`output_config.xml` lists the set with the values used; the dashboard command of a finished run reads it from there. A wrong value stops the run with a message that names the parameter.

```xml
<module name="cablecar">
	<parameterset type="dashboard">
		<param name="enabled" value="true" />
		<param name="flowMapZoom" value="11" />
		<param name="waitingRadiusMeters" value="50.0" />
		<param name="waitingBreakpoints" value="1,5,20" />
		<param name="cablecarColor" value="#00E5FF" />
		<param name="otherPtColor" value="#888888" />
	</parameterset>
</module>
```

Note: on the command line a parameter is addressed as `--config:cablecar.dashboard[*=*].<param>=<value>`, for example `--config:cablecar.dashboard[*=*].enabled=false`.

## Pt fare

The parameter set `fare` charges one pt fare per trip, with an optional surcharge for trips with a cable car ride. The fare is off while all fare values (`fare`, `cablecarSurcharge` and the fare of every `fareClass`) are 0: nothing is charged and no money event is thrown. If any of them is above 0, a general fare of 0 still charges a class that pays. `CablecarModule` installs the fare in a run with a cable car, `Cablecar.install` in a run without one.

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `fare` | number, 0 or more | `0` | Money per pt trip; 0 means no general fare. |
| `cablecarSurcharge` | number, 0 or more | `0` | Extra money per pt trip with at least one cable car ride. |
| `surchargeInRouting` | boolean | `true` | Whether the pt router sees the surcharge. |
| `transactionPartner` | string | `pt operator` | The transaction partner written into the money events. |
| `classAttribute` | string | `age` | The person attribute, a whole number, that selects the fare class. |

`surchargeInRouting` adds the surcharge times `marginalUtilityOfMoney` to the cost of every cable car ride in the router, so a trip with two cable car rides is estimated with two surcharges although it pays one ([Known limitations](limitations.md#surcharge-in-routing-is-per-ride)). It uses the global `marginalUtilityOfMoney`; values of single subpopulations are ignored. With capacity learning on, the surcharge stays out of routing, because it would be charged into the score twice.

### Fare classes

A parameter set `fareClass` inside `fare` sets a fare by age. The age is the person attribute that `classAttribute` names. A person without the attribute, or outside all classes, pays `fare`. A class that pays charges its persons also when `fare` is 0. There may be any number of classes, and their ages must not overlap.

| Parameter | Type | Default | Meaning |
|---|---|---|---|
| `minAge` | int | `0` | Youngest age of the class, inclusive. |
| `maxAge` | int | `no limit` | Oldest age of the class, inclusive. |
| `fare` | number, 0 or more | `0` | Money per pt trip for the persons of the class, instead of the general fare. |

```xml
<module name="cablecar">
	<parameterset type="fare">
		<param name="fare" value="1.5" />
		<param name="cablecarSurcharge" value="0.0" />
		<parameterset type="fareClass">
			<param name="minAge" value="65" />
			<param name="maxAge" value="200" />
			<param name="fare" value="0.75" />
		</parameterset>
	</parameterset>
</module>
```

### How the fare is charged

- **One fare per trip.** A trip runs from one real activity to the next; stage activities such as `pt interaction` do not end it. Transfers inside a trip are free, bus to bus and bus to cable car. A trip with transit rides pays at its first boarding, a trip of walk legs only pays nothing, and the transit drivers never pay.
- **Surcharge.** One surcharge per trip with a cable car ride, thrown at the first cable car boarding, however many cable car rides the trip has. It does not depend on the fare class: a person of a free class pays the surcharge too.
- **Money events.** `PersonMoneyEvent` with a negative amount, the purpose `pt fare` or `cablecar surcharge`, the transaction partner, and the reference `trip n` (n counts the person's trips in the iteration from 1). An amount of 0 (a free fare class) throws no event. The score adds `marginalUtilityOfMoney` times the amount.
- **Revenue by line.** Each fare is split over the rides of the trip by passenger-km, and the surcharge goes to the cable car line; the split feeds the fare revenue of the cost analysis, see [Costs](costs.md).

A negative fare, surcharge or class fare, a class with `minAge` above `maxAge`, two classes with overlapping ages and a blank `classAttribute` are refused by the config check, before the run starts, with a message that names the parameter. The validation code `FARE` is only a warning: the surcharge is above 0, `surchargeInRouting` is on and capacity learning is on. The surcharge then stays out of routing; the money event stays, so the revenue is unchanged.

## Other MATSim settings

The contrib reads these keys of other MATSim modules and never changes them silently. The ones that must have a certain value are also in [Required settings](#required-settings).

| Key | What the contrib does with it |
|---|---|
| `controller.createGraphsInterval` | Decides in which iterations the charts are drawn; 0 switches them off. |
| `controller.firstIteration` | The first iteration, which always writes the analysis files; also the baseline of the mode before unless `evaluation.modeShiftBaselineTrips` names a reference run. |
| `controller.runId` | Prefix of the output files, also in the reanalysis. |
| `global.defaultDelimiter` | The separator of every CSV file. |
| `global.randomSeed` | Seed of the keyed service time draws and of the sample of `--sample`. |
| `global.coordinateSystem` | Places the geometry on the map; if it cannot be transformed to WGS84, the cable car file needs a `geoAnchor`. |
| `qsim.startTime`, `qsim.endTime` | The start is checked against the first cabin arrival; the end closes the iteration of the reanalysis. |
| `qsim.flowCapacityFactor`, `qsim.storageCapacityFactor` | Should equal `cablecar.sampleSize`. The option `--sample` sets all three, including with `--no-cablecar`. |
| `transitRouter.additionalTransferTime`, `transitRouter.maxBeelineWalkConnectionDistance` | The shortest walk time and the radius of the transfers at stations that have access or egress times. The radius is also that of the feeder stops of the stop charts and `cablecar_feeder_arrivals.csv`, which add no parameter. |
| `routing` walk parameters (`teleportedModeSpeed`, `beelineDistanceFactor` of `transit_walk`, `non_network_walk` or `walk`) | The walk speed of the same station transfers. |
| `swissRailRaptor.useCapacityConstraints` | Capacity learning; needs `cablecar.sampleSize` 1 and decides whether `raptorOccupancyFix` acts. |
| `swissRailRaptor.transferCalculation` | Must be `Initial`. |
| `scoring.marginalUtilityOfMoney` | Turns the money of the fare and the surcharge into score. |

## Command line

A `--config:<module>.<param>=<value>` argument sets a value as `config.xml` does; for a parameter set the form is `--config:cablecar.evaluation[*=*].<param>=<value>`, as in the notes above.

### `RunCablecar`

The generic runner: it runs any scenario with a cable car from its config. It is a `MATSimApplication`:

```
[run] --config <file> [--cablecar <file>] [--no-cablecar] [--yaml <file>] [--plans <file>] --output <dir>
      [--runId <id>] [--sample <f>] --iterations <n> [--config:<module>.<param>=<value> ...]
```

| Option | Meaning |
|---|---|
| `run` | The MATSimApplication command that runs the scenario; the runner adds it when it is missing. |
| `--config <file>` | The MATSim config; required, no default. |
| `--output <dir>` | The output directory, `controller.outputDirectory`; required. |
| `--iterations <n>` | The last iteration, `controller.lastIteration`; required. |
| `--cablecar <file>` | The cable car file, replaces `cablecarFile`. |
| `--no-cablecar` | Run without a cable car, with the fare of the config; not combinable with `--cablecar`. |
| `--yaml <file>` | Config values in the YAML form of MATSimApplication. |
| `--plans <file>` | The input plans file, replaces `plans.inputPlansFile`. |
| `--runId <id>` | Run id; it prefixes the output files. |
| `--sample <f>` | Run a population sample *f*, 0.001 to 1; see [Samples](samples.md). |
| `--config:<module>.<param>=<value>` | Set any config parameter. |
| `--post-processing <enabled\|disabled\|post_process_only>` | From MATSimApplication; only `post_process_only` changes anything: it skips the simulation. |
| `--help`, `-h` | Print the options and exit. |
| `--version`, `-V` | From MATSimApplication; print the version information and exit. |

Things to know about the options:

- The paths of `--cablecar`, `--yaml` and `--plans` are resolved against the working directory. A path in a `--config:` override is resolved like any config value, relative to the config file.
- The `--yaml` file may only name modules, parameter sets and parameters that the config knows, and it must hold at least one value. The run stops otherwise, before it starts.
- `--config:` or `--yaml` values for `controller.lastIteration`, `controller.outputDirectory` and (with `--runId`) `controller.runId` are refused, because `--iterations`, `--output` and `--runId` replace them.
- A wrong option or value stops the runner before the simulation with a non-zero exit code. Besides `run`, MATSimApplication offers the commands `gui`, `help <command>` and `generate-completion`.

**The config file wins over the runner.** The runner sets these values before it reads the file, so a value the file gives replaces each of them:

| Key | The runner's value |
|---|---|
| `controller.overwriteFiles` | `deleteDirectoryIfExists` |
| `controller.compressionType` | `gzip` |
| `controller.writeEventsInterval` | `50` |
| `controller.writePlansInterval` | `50` |
| `cablecar.writeAnalysisInterval` | `10` |

Where several sources set the same value, the later one wins, in this order: the runner's values above, the config file, the runner's own options (`--cablecar`, `--plans`, `--sample`, plus `transit.routingAlgorithmType` as the file has it, `SwissRailRaptor` being the default of MATSim 2026, and `cablecar` added to the modes of `SBBPt.deterministicServiceModes`; the log says when the runner extends a value of the file or finds another routing algorithm), the `--yaml` file, the `--config:` overrides, and last `--iterations`, `--output` and `--runId`. More in the [Tutorial](tutorial.md).

### `CablecarReanalysis`

Analyses a finished run again from its events files, without a new simulation ([Analysis](analysis.md)):

```
org.matsim.contrib.cablecar.analysis.CablecarReanalysis --run <dir> --iterations 0,50,100 [--out <dir>] [--config:<module>.<param>=<value> ...]
```

| Option | Meaning |
|---|---|
| `--run <dir>` | The directory of the finished run; required. |
| `--iterations <list>` | The iterations to analyse, comma-separated and ascending; required. |
| `--out <dir>` | The output directory; default `<run>/cablecar-reanalysis`. |
| `--config:<module>.<param>=<value>` | Override a setting of the run's `output_config.xml`, for example `--config:cablecar.evaluation[*=*].binMinutes=30`. |

### `CablecarDashboardCli`

Writes the dashboard of a finished run ([Dashboard](dashboard.md)):

```
org.matsim.contrib.cablecar.simwrapper.CablecarDashboardCli --run <dir> [--out <dir>] [--iteration N] [--no-reanalysis]
```

| Option | Meaning |
|---|---|
| `--run <dir>` | The directory of the finished run; required. |
| `--out <dir>` | Where the dashboard file goes; default the run directory. |
| `--iteration N` | The iteration to show; default the last iteration with analysis files. |
| `--no-reanalysis` | Fail instead of analysing a run that has no analysis files. |

### `RunCablecarGrid`

The grid example ([Getting started](getting-started.md#grid-example), [Tutorial](tutorial.md)). It writes the scenario of a profile into `<dir>/input/` and runs it into `<dir>/run/`:

```
org.matsim.contrib.cablecar.examples.RunCablecarGrid [--profile fixed|routed|learning] --output <dir> [further RunCablecar arguments]
```

With Maven:

```
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid"
```

| Option | Meaning |
|---|---|
| `--profile <name>` | `fixed` (handcrafted routes), `routed` (SwissRailRaptor routes the travelers) or `learning` (capacity learning and ten iterations); default `routed`. |
| `--output <dir>` | The output directory; required. |

Every other argument goes on to `RunCablecar`, after the runner's own, so `--iterations <n>` replaces the iterations of the profile (0, or 10 for `learning`). `RunCablecar` refuses an argument it does not know, for example a misspelled option.

The runner writes the scenario files of the profile into `<dir>/input/` (`config.xml`, `network.xml`, `transitSchedule.xml`, `transitVehicles.xml`, `population.xml` and `cablecar.xml`, which name each other with relative paths) and then runs `RunCablecar run --config <dir>/input/config.xml --output <dir>/run --iterations <n>`. It rewrites `<dir>/input/` on every call: to run edited input files, run `RunCablecar` on them directly.

`RunCablecarGrid` ends with exit code 0 after a successful run, with exit code 2 on a wrong argument of its own (`--profile`, `--output`) and with exit code 1 if `RunCablecar` refuses an argument or the run fails.

## Fixed in the model

Some values are part of the model or of the output format and cannot be set. The reason is given with each.

- **The 20 min benchmark and the 60 min trip condition** of Flesser et al. (2024). The benchmark comes from the study, and the 20 min is part of the column name `waitsAtLeast20Min`; output columns keep their names.
- **The percentiles 50 and 95.** They are in the column names `waitMedian` and `waitP95`.
- **File and event names, id prefixes, mode strings, column names.** Other programs and your scripts read them.
- **Minute and clock-hour grids, numerical tolerances and physical constants.** They are the definition of the output, not a choice of the study.
- **The one-door service channel and the FIFO order of the queue.** They are the model definition, see [Model](model.md).
- **One cable car file per run.** The supply, the validator and the analysis all work from one specification.
- **One fare per pt trip, and the revenue split by passenger-km.** See [Pt fare](#pt-fare); the fare is a trip price, not a ride price.
- **The currency and price-year rules, the capex per km and the staffing per technology of the costs.** They come with the sources of the cost file, see [Costs](costs.md).
- **The sizes and colours of the PNG charts.** They keep the charts comparable between runs.
- **No standing room in a cabin.** The capacity is the total number of places, and the stop service uses it.
- **`walkInSeconds` (10 s by default) and `outsideWaitingUtilsPerHour`.** They have no extra setting: `walkInSeconds` is set per stop in the cable car file, and `outsideWaitingUtilsPerHour` once in the `cablecar` group.

## Required settings

The cable car needs these values in the other modules, and the contrib never changes them silently. `CablecarSupplyBuilder.addCablecars(scenario)` checks them together with `cablecar.xml` before the run; a wrong setting stops it with one line per problem, `CODE at location: message`, and nothing is added to the scenario. Call it before you create the `Controler`.

| Setting | Code |
|---|---|
| `SBBPt` registered, and `cablecar` in `SBBPt.deterministicServiceModes` | `NOT_DETERMINISTIC` |
| `cablecar` not in `transit.transitModes` | `PASSENGER_MODE` |
| `cablecar` not in `qsim.mainModes` | `MAIN_MODE` |
| `qsim.timeStepSize` is 1 | `TIME_STEP` |
| `controller.mobsim` is `qsim` (no DSim, no Hermes) | `MOBSIM` |
| `qsim.numberOfThreads` is 1 | `THREADS` |
| `swissRailRaptor.useCapacityConstraints` is off, or `cablecar.sampleSize` is 1 (a `sampleSize` below 1 with capacity learning on is the problem) | `SAMPLE_SIZE` |
| `transit.useTransit` and `transit.usingTransitInMobsim` are true | `TRANSIT_OFF` |
| `swissRailRaptor.transferCalculation` is `Initial` (the default) | `TRANSFER_CALCULATION` |
| A `geoAnchor` in `cablecar.xml`, or a `global.coordinateSystem` that can be transformed to WGS84 (a fictional one such as `Atlantis` cannot), while `writeGeometry` is on or `writeAnalysisInterval` is above 0 | `GEO_TRANSFORM` |

A `cablecar.sampleSize` that differs from `qsim.flowCapacityFactor` is only a warning, also with the code `SAMPLE_SIZE`. One more requirement is not a config setting: the SBB transit engine must be among the QSim components, see [Getting started](getting-started.md#activation). Why these settings are required: [Known limitations](limitations.md#hard-qsim-requirements).

The values of the `cablecar` module itself are checked when the config is checked, before the run starts; a wrong value stops the run with a message that names the parameter. An example of a message:

```text
TIME_STEP at config qsim: qsim.timeStepSize must be 1, but is 0.1
```

## The `cablecar.xml` format

`cablecar.xml` describes the cable cars: cabin types, service time profiles, sharing rules, stations, and lines with their sections and routes, optionally with geometry. The reader checks the structure (elements, attributes, references, order). The validator checks the meaning. All offsets are seconds relative to the cabin's arrival at the station. All times and durations of the schedule (offsets, headways, travel times, departures) are whole seconds. The durations of service time profiles are the exception: they are real numbers, such as 1.4 s.

The format has version 1. A file declares it after the XML declaration with `<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">`; the shipped files and the files the contrib writes have this line. A file without it is read as well. How the file is checked is on the [reference page](reference.md#how-the-cable-car-file-is-read).

### Grid example

The [Grid input](../scenarios/grid/cablecar.xml) defines one line with three stations and one route per direction.
The cabin, headway, windows and profiles are synthetic placeholders.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">
<cablecar>
	<geoAnchor lon="10.5268" lat="52.2689"/>
	<cabinType id="cabin10" capacity="10"/>
	<serviceTimeProfile id="board" type="triangular" min="1.0" mode="1.4" max="2.0"/>
	<serviceTimeProfile id="alight" type="triangular" min="0.6" mode="0.9" max="1.2"/>
	<!-- defined for illustration only: a route stop switches it on with sharingRule="leisure" -->
	<sharingRule id="leisure" partySize="2" aloneUpToQueue="5" fullFromQueue="20"/>
	<station id="A" name="Valley" x="1050" y="2000" z="80.0"/>
	<station id="B" name="Middle" x="2500" y="2500" z="95.0"/>
	<station id="C" name="Hill" x="3900" y="3000"/>
	<line id="L1" cabinType="cabin10">
		<section id="AB" from="A" to="B" travelTimeSeconds="240" distanceMeters="1540">
			<geometry>
				<vertex station="A"/>
				<vertex x="1800" y="2260" z="112.0"><support height="30.0"/></vertex>
				<vertex station="B"/>
			</geometry>
		</section>
		<section id="BC" from="B" to="C" travelTimeSeconds="240"/>
		<route id="AC" firstDeparture="06:00:00" lastDeparture="10:00:00" headwaySeconds="12">
			<stop station="A" boardingOpen="0" boardingClose="24" ropeCoupling="28" boardingProfile="board"
				  waitingAreaSquareMeters="60"/>
			<stop station="B" alightingClose="12" boardingOpen="12" boardingClose="36" ropeCoupling="40"
				  alightingProfile="alight" boardingProfile="board"/>
			<stop station="C" alightingClose="12" alightingProfile="alight"/>
		</route>
		<route id="CA" firstDeparture="06:00:00" lastDeparture="10:00:00" headwaySeconds="12">
			<stop station="C" boardingOpen="0" boardingClose="24" ropeCoupling="28" boardingProfile="board"
				  waitingAreaSquareMeters="40"/>
			<stop station="B" alightingClose="12" boardingOpen="12" boardingClose="36" ropeCoupling="40"
				  alightingProfile="alight" boardingProfile="board"/>
			<stop station="A" alightingClose="12" alightingProfile="alight"/>
		</route>
	</line>
</cablecar>
```

- A 10-seat cabin every 12 s gives a nominal capacity of 3,000 persons per hour and direction.
- The boarding windows fit a full cabin: 10 seats × 2.0 s longest boarding = 20 s, and the windows last 24 s. With a cabin every 12 s, two cabins board at the same time. See [Parallel boarding](model.md#parallel-boarding).
- `firstDeparture` and `lastDeparture` are the departures that passengers see at the first station, at the boarding close. Stop offsets are seconds after the cabin arrives.
- At the first station the alighting window is empty (`alightingClose` defaults to 0). The last station only alights.
- Section AB has explicit geometry with a tower. Section BC is drawn as a straight line. The `geoAnchor` locates the synthetic grid for display.
- Stations A and C declare waiting areas for their boarding directions. Areas in different directions are never added up.

### Station access and egress times

A `station` can take two optional attributes: `accessSeconds`, the time to walk from the street into the station, and `egressSeconds`, the time to walk out of it. Both are non-negative whole seconds. `accessSeconds` defaults to 0 and `egressSeconds` defaults to `accessSeconds`. For example, `<station id="S" name="South" x="681360" y="4822060" accessSeconds="60"/>` gives 60 s both ways. The writer leaves them out when they have the default values. See [Station access](model.md#station-access).

### Geometry, towers and the geo anchor

The cable car file of the grid example, the main resource `src/main/resources/cablecar/grid-cablecar.xml` (written as `scenarios/grid/cablecar.xml`), has a `geoAnchor`, station heights and a section with geometry. These are the parts:

```xml
<geoAnchor lon="10.5268" lat="52.2689"/>
...
<station id="A" name="Valley" x="1050" y="2000" z="80.0"/>
<station id="B" name="Middle" x="2500" y="2500" z="95.0"/>
<station id="C" name="Hill" x="3900" y="3000"/>
...
<section id="AB" from="A" to="B" travelTimeSeconds="240" distanceMeters="1540">
	<geometry>
		<vertex station="A"/>
		<vertex x="1800" y="2260" z="112.0"><support height="30.0"/></vertex>
		<vertex station="B"/>
	</geometry>
</section>
<section id="BC" from="B" to="C" travelTimeSeconds="240"/>
```

- `geoAnchor` is the longitude and latitude of the coordinate origin. It makes a fictional coordinate system such as the grid's `Atlantis` displayable. See [Visualization](visualization.md#geometry) for the transform.
- `z` is an absolute height. Stations A and B have one, station C has none.
- The section `AB` has a geometry: station A, a point with height 112 and a tower of height 30 on it, station B. The geometry starts at the `from` station and ends at the `to` station.
- The section `BC` has no geometry. It is a straight, schematic line between its stations, and no towers are invented.
- Heights are never invented: an alignment has heights only if every vertex of the section, the stations included, has one. Here `AB` has, `BC` has not.
- With an explicit `travelTimeSeconds`, the geometry is for display only. The network link uses `distanceMeters` or defaults to the straight-line distance between the stations.

### Structure and order

```text
cablecar
├── geoAnchor
├── cabinType
├── serviceTimeProfile
│   └── point
├── sharingRule
├── technology
├── station
└── line
    ├── section
    │   └── geometry
    │       └── vertex
    │           └── support
    └── route
        └── stop
```

The top-level elements come in the order of the tree: `geoAnchor` first, `line` last. Elements of one kind may repeat, except `geoAnchor`. The file needs at least one `cabinType`, `serviceTimeProfile`, `station` and `line`; if every line names a [technology](#technologies), it needs no `cabinType`, and if any line does, no `serviceTimeProfile`. Inside a `line`, sections and routes may come in any order; a route may precede the sections it uses.

A file the reader rejects stops with a `CablecarFormatException` that names the element, for example `unknown station 'X' in route 'AC' of line 'L1'`. The rules it checks are on the [reference page](reference.md#how-the-cable-car-file-is-read).

Route ids should be unique in the whole file. The generated ids start with `cc_` and contain the route id, so two routes with the same id collide, and `addCablecars` throws an `IllegalStateException` that lists the ids.

### Element reference

| Element | Attributes | Notes |
|---|---|---|
| `geoAnchor` | `lon`, `lat` | Both required. At most one. The longitude and latitude, in degrees, of the coordinate origin. With an anchor, `x` and `y` are meters from the origin. |
| `cabinType` | `id`, `capacity` | Both required. `capacity` is the number of seats, an integer. |
| `serviceTimeProfile` | `id`, `type`, the parameters of the type, optional `truncMin` and `truncMax` | See [Service time profiles](#service-time-profiles). |
| `point` | `value`, `cumulativeProbability` | Both required. A point of the CDF of an empirical profile, and only allowed there. |
| `sharingRule` | `id`, `partySize`, `aloneUpToQueue`, `fullFromQueue` | All required, all integers. See [Sharing rule element](#sharing-rule-element). |
| `technology` | `id`, optional `basedOn`, `capacity`, `headwaySeconds`, `ropeSpeedMps`, `boardingProfile`, `alightingProfile`, `ropeCouplingSeconds` | See [Technologies](#technologies). |
| `station` | `id`, `x`, `y`, optional `name`, `z`, `accessSeconds`, `egressSeconds` | `x` and `y` are in the scenario's coordinate system. `name` defaults to the id. `z` is an absolute height. `accessSeconds` and `egressSeconds` are whole seconds, not negative; see [Station access and egress times](#station-access-and-egress-times). |
| `line` | `id`, `cabinType`, optional `technology`, `cabins` | `id` is required. `cabinType` is the id of a `cabinType` and is required unless the line names a `technology`. See [Technologies](#technologies). |
| `section` | `id`, `from`, `to`, optional `travelTimeSeconds`, `distanceMeters` | `from` and `to` are station ids. `travelTimeSeconds` is the travel time in whole seconds; it is required unless the line names a [technology](#technologies), which gives it from the rope speed. On a line whose technology gives a rope speed, an explicit `travelTimeSeconds` must agree with it (`TRAVEL_TIME`, see [Travel time](#technologies)). `distanceMeters` is the operational distance; without it the distance is the straight line between the two stations. A route may run a section in either direction. |
| `geometry` | none | At most one per section. Holds the `vertex` elements, at least two. |
| `vertex` | `station`, or `x` and `y` with an optional `z` | A station vertex names a station and takes no coordinates. A point vertex needs `x` and `y`; `z` is its absolute height. |
| `support` | `height` | Required. A tower on a point vertex, with its height above ground. At most one per vertex. |
| `route` | `id`, `firstDeparture`, `lastDeparture`, optional `headwaySeconds` | `id`, `firstDeparture` and `lastDeparture` are required, `headwaySeconds` unless the line names a [technology](#technologies) or gives `cabins`, which supply it. The departure times are `hh:mm:ss`; times after 24:00:00 are allowed. `headwaySeconds` is the time between two departures in whole seconds. A line runs at one headway all day, as a cable car runs in daily operation, so all its routes have the same headway, after the technology and `cabins` are applied; and it has one route per direction, from its first to its last station. The validator checks both (`HEADWAY`, `ROUTE_DIRECTION`). |
| `stop` | `station` and optional attributes | See [Stop attributes](#stop-attributes). Each `stop` is a station visit of the route, in travel order. |

The ids of cabin types, profiles, sharing rules, stations and lines are unique in the file. The ids of sections and routes are unique within their line.

### Stop attributes

| Attribute | Required | Meaning |
|---|---|---|
| `station` | always | The station. A route visits each station once. |
| `alightingClose` | no, default 0 | End of the alighting window, in seconds after the cabin's arrival. |
| `boardingOpen` | at a stop that boards | Start of the boarding window. |
| `boardingClose` | at a stop that boards | End of the boarding window. The cabin may depart then. |
| `ropeCoupling` | no, default `boardingClose` | The time from `boardingClose` to `ropeCoupling` is added to the travel time to the next station. |
| `alightingProfile` | at every stop after the first | The service time profile of alighting. |
| `boardingProfile` | at a stop that boards | The service time profile of boarding. |
| `sharingRule` | no | A sharing rule. Only at a stop that boards. |
| `waitingAreaSquareMeters` | no | The waiting area of this station and direction in m². Only at a stop that boards, and greater than 0. Without `waitingAreaCapacity` the area is used by the analysis only. |
| `waitingAreaCapacity` | no, default no limit | The persons the waiting area holds; the others wait outside. A whole number of at least 1, or `auto`, which means `waitingAreaSquareMeters` divided by `cablecar.autoAreaPerPersonSquareMeters` and rounded down; by default 0.3, the LOS D bound, so 60 m² give 200 persons. `auto` needs `waitingAreaSquareMeters`. Only at a stop that boards. The expanded file (`output_cablecar.xml`) holds the number. See [Model](model.md#waiting-area-limit). |
| `walkInSeconds` | no, default 10 | The time from taking a free place in the waiting area to the earliest boarding start. Finite and not negative. Used only with `waitingAreaCapacity`. |

A stop boards if it gives a boarding attribute (`boardingOpen`, `boardingClose`, `ropeCoupling` or `boardingProfile`) and is not the last stop of its route. The last stop only alights. At a stop that boards, the offsets must obey `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling`. [Model](model.md#timeline-of-a-cabin-visit) explains what the windows do.

### Technologies

A line may name a `technology`, which fills in what the file leaves out. The file is expanded before it is validated (`CablecarPresets.expand`), so the validator, the supply builder and the analysis only see explicit values. A file without technologies is read as before.

```xml
<line id="L1" technology="MDG">
	<section id="AB" from="A" to="B" distanceMeters="1540"/>
	<section id="BC" from="B" to="C" distanceMeters="1490"/>
	<route id="AC" firstDeparture="06:00:00" lastDeparture="10:00:00">
		<stop station="A"/>
		<stop station="B"/>
		<stop station="C"/>
	</route>
</line>
```

**Built-in technologies.** All have a rope coupling of 4 s, the boarding profile `v1-board` and the alighting profile `v1-alight`.

| Id | Capacity | Headway | Rope speed |
|---|---|---|---|
| `MDG` | 8 | 8 s | 6.0 m/s |
| `BDG` | 15 | 12 s | 7.0 m/s |
| `TDG` | 35 | 21 s | 7.5 m/s |
| `TDG_TRI` | 20 | 9 s | 7.5 m/s |

`v1-board` is triangular 1.0 / 1.4 / 2.0 s and `v1-alight` is triangular 0.6 / 0.9 / 1.2 s. They are added to the expanded specification only if a technology uses them and the file does not define profiles with these ids.

**Own technologies.** A `technology` element has an `id` and any of `capacity`, `headwaySeconds`, `ropeSpeedMps`, `boardingProfile`, `alightingProfile` and `ropeCouplingSeconds`. `basedOn` names another technology that supplies what this one leaves out. A technology of the file with the id of a built-in replaces it; if it names itself in `basedOn` (for example `<technology id="MDG" basedOn="MDG" capacity="6"/>`), it is based on the built-in with that id, and is not a cycle. A `ropeSpeedMps` on the chain must be above 0 (`TECHNOLOGY`).

**Precedence.** An explicit attribute beats the technology, and a technology beats its `basedOn`: the `cabinType` of the line, the `headwaySeconds` of a route, and the windows and profiles of a stop. The `travelTimeSeconds` of a section does not beat the technology (see Travel time).

**Cabin type.** A technology line without `cabinType` gets a cabin type named like the technology, with the capacity of the technology. If the file already has a cabin type with that id, the line uses it, and the log warns if its capacity differs from the technology's.

**Windows.** They follow the effective capacity *C*, that is the capacity of the cabin type if the line gives one, else of the technology. With *B* = ceil(*C* x largest boarding duration) and *A* = ceil(*C* x largest alighting duration):

| Stop | Alighting | Boarding | `ropeCoupling` |
|---|---|---|---|
| first | none | 0 to *B* | *B* + coupling |
| middle | 0 to *A* | *A* to *A* + *B* | *A* + *B* + coupling |
| last | 0 to *A* | none | none |

For MDG (*C* = 8) the first stop boards 0 to 16 with the rope at 20, a middle stop alights 0 to 10 and boards 10 to 26 with the rope at 30. With a 6-seat cabin type on MDG, boarding is 12 s and alighting 8 s. The `ropeCoupling` of a stop is its boarding close plus the coupling, also when `boardingClose` is given. Every middle stop of a technology line boards and alights; a middle stop that only lets people out or in needs explicit attributes. Explicit stop attributes override the windows one by one. A technology whose profile has no finite maximum, or that gives no profile, cannot give windows (`TECHNOLOGY`).

**Travel time.** `travelTimeSeconds` may be left out on a technology line. It is ceil(distance / rope speed), where the distance is `distanceMeters`, else the 2-D length of the geometry, else the straight line between the stations. The resolved section records this distance for the network link and distance-based costs. An explicit `travelTimeSeconds` on a line whose technology gives a rope speed must lie within 1 s of distance / rope speed, with the same distance (`TRAVEL_TIME`); the message names the fitting time. Without this rule the timetable would use the time and the energy the rope speed, and lowering `ropeSpeedMps` for a slower variant would change only the energy. A line without a technology, or whose technology gives no rope speed, is not checked. A reanalysis of an older run does not validate: the cost model warns about such a section and costs the energy at the rope speed of the technology.

**Cabins.** A line may give `cabins`, the number of cabins on the rope, instead of the headways of its routes. The round trip is the sum over the routes of the line of the arrival offset of the last stop; a line with a single route counts that route twice, because its cabins come back on the same rope. The dwell and rope coupling at the first stop of each route are already in that offset, and a cabin's arrival at the last stop of one route is its arrival at the first stop of the reverse route, so nothing is added for the turn. The headway is ceil(round trip / `cabins`) and is the same for all routes of the line. `cabins` is resolved into the headway and does not appear in `output_cablecar.xml`.

**Output.** The run writes the expanded specification to the output directory as `output_cablecar.xml` at startup, whatever `cablecar.analysis` says. It keeps the `technology` of each line, lists the technologies that were used (the built-ins too), and gives every line its cabin type, so it documents what the run used and reads back to the same specification.

The problems of an expansion have the code `TECHNOLOGY`, see [Validation codes](reference.md#validation-codes). A line without a technology keeps the v1 rules: a missing `cabinType`, `headwaySeconds` or `travelTimeSeconds` is a format error.

### Service time profiles

A `serviceTimeProfile` gives the distribution of the time, in seconds, that one person needs to board or to alight. A route stop refers to one profile for alighting (`alightingProfile`) and one for boarding (`boardingProfile`). The `type` is one of five:

| `type` | Parameters | Notes |
|---|---|---|
| `constant` | `value` | Takes no truncation. |
| `triangular` | `min`, `mode`, `max` | Bounded by `min` and `max`. |
| `gamma` | `shape`, `scale` | Unbounded without a truncation. |
| `lognormal` | `mu`, `sigma` | Unbounded without a truncation. |
| `empirical` | child elements `<point value="..." cumulativeProbability="..."/>` | The points are a table of the CDF. It is interpolated linearly between the points. |

All parameters of a type are required, and a profile may not carry a parameter of another type. The distributions are the Apache Commons Statistics distributions `TriangularDistribution`, `GammaDistribution` and `LogNormalDistribution`, built with these parameters.

A truncation restricts any profile except `constant` to an interval. Give both `truncMin` and `truncMax`, with `truncMin < truncMax`. A truncated profile is a conditional distribution, not a clipped one, see [Keyed draws](reference.md#keyed-draws). An empirical profile needs at least two points. The first has probability 0, the last probability 1, and values and probabilities increase from point to point.

```xml
<serviceTimeProfile id="g" type="gamma" shape="2.0" scale="0.5" truncMin="0.3" truncMax="4.0"/>
<serviceTimeProfile id="e" type="empirical" truncMin="0.6" truncMax="2.5">
	<point value="0.5" cumulativeProbability="0"/>
	<point value="1.0" cumulativeProbability="0.4"/>
	<point value="3.0" cumulativeProbability="1"/>
</serviceTimeProfile>
```

The validator needs every profile to be bounded and positive. A gamma or lognormal profile must have a truncation (`UNBOUNDED_PROFILE`). The smallest possible duration of every profile must be above 0 (`NON_POSITIVE_DURATION`); for a gamma or lognormal profile that means `truncMin` > 0. The validator also compares the largest possible durations with the windows (`ALIGHTING_BUDGET`, `BOARDING_SUPPORT`), see [Validation codes](reference.md#validation-codes).

### Sharing rule element

A `sharingRule` limits how full a cabin gets while the queue is short, because people often keep a cabin to their own party. [Model](model.md#sharing-rule) explains the rule and gives a worked example. The element has an `id` and three integers:

| Attribute | Meaning |
|---|---|
| `partySize` | The fill limit while the queue is short, p. At least 1, and at most the capacity of every line that uses the rule. |
| `aloneUpToQueue` | Up to this queue pressure the limit is `partySize`, qa. At least 0. |
| `fullFromQueue` | From this queue pressure on the limit is the capacity, qf. Greater than `aloneUpToQueue`. |

A boarding route stop can name one local step rule through its `sharingRule` attribute. This overrides global stochastic sharing for that stop. If the attribute is absent, the stop uses the global stochastic model when enabled and capacity-only boarding otherwise. Only boarding stops can name a rule. The following six-seat example comes from `src/test/resources/cablecar/fixture-sharing.xml`.

```xml
<sharingRule id="pairs" partySize="2" aloneUpToQueue="4" fullFromQueue="8"/>
...
<stop station="A" boardingOpen="0" boardingClose="8" ropeCoupling="8" boardingProfile="one" sharingRule="pairs"/>
```

The grid file defines a rule `leisure` (`partySize` 2, `aloneUpToQueue` 5, `fullFromQueue` 20) for illustration only; no stop uses it. All values are placeholders until observations are available.

