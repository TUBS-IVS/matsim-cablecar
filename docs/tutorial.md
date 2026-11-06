# Tutorial: the grid example

[← Documentation index](README.md)

This tutorial runs a cable car on a small grid, shows where the results land, changes the line and runs it again. It needs JDK 25 and a clone of the repository; the Maven wrapper brings Maven. You do not need to know MATSim for the first run.

Every command is given twice: for PowerShell (Windows) and for a POSIX shell (Linux, macOS, Git Bash). Run the commands from the root of the repository.

## The grid

The scenario is MATSim's `pt-tutorial`: a grid of 3 × 3 km with 19 nodes and 54 links in the fictional coordinate system `Atlantis`, and one train line, the "Blue Line". The example adds three lines to it:

| Line | What it does |
|---|---|
| Feeder bus | Brings people to station A. |
| Direct bus | Runs from A to C without a stop in between, slower than the cable car. |
| Cable car `L1` | Runs A-B-C and back: the stations Valley (A), Middle (B) and Hill (C). |

The cable car is described in `cablecar.xml`: cabins with 10 seats, one every 12 s from 06:00 to 10:00 in each direction, 240 s per section, a fixed boarding window at every station and a random service time for every person who gets on or off. All these values are synthetic placeholders. The grid shows how the extension works; it says nothing about how a real cable car performs, see [Known limitations](limitations.md#placeholders-in-the-examples).

The travelers live near station A and work near station C. How many there are, and whether their routes are given or found by the router, depends on the profile, see [The profiles](#the-profiles).

## Build

```powershell
. .\scripts\env.ps1
.\mvnw verify
```

```sh
./mvnw verify
```

`. .\scripts\env.ps1` selects the newest Temurin 25 for the current PowerShell. In a POSIX shell, let `JAVA_HOME` point to a JDK 25 instead. `verify` compiles the project and runs its tests. To build without the tests:

```powershell
.\mvnw -DskipTests package
```

```sh
./mvnw -DskipTests package
```

## First run

The runner of the grid example is `RunCablecarGrid`. Through Maven:

```powershell
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid"
```

```sh
./mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid"
```

Or through the runner jar, a single jar with all dependencies, which runs without Maven once it is built. The `java` line is the same in both shells:

```powershell
.\mvnw -Prunner -DskipTests package
java -cp target/cablecar-2.0.0-runner.jar org.matsim.contrib.cablecar.examples.RunCablecarGrid --output output/grid
```

```sh
./mvnw -Prunner -DskipTests package
java -cp target/cablecar-2.0.0-runner.jar org.matsim.contrib.cablecar.examples.RunCablecarGrid --output output/grid
```

`RunCablecarGrid` does two things. It writes the scenario files of the profile `routed` into `output/grid/input/`, and then it runs them with the generic runner `RunCablecar` into `output/grid/run/`, for iteration 0 only. The jar contains the code that writes the grid, not the files of `scenarios/grid`, so the jar works in any directory.

Before the simulation starts, the extension checks `cablecar.xml` and the config together. If something is wrong, the run stops with a list of problems, each with a code; the codes are explained in [Reference](reference.md#validation-codes). `RunCablecarGrid` ends with exit code 2 if its own arguments are wrong and with exit code 1 if the run fails.

## What was written

### The scenario: `output/grid/input/`

| File | Content |
|---|---|
| `config.xml` | The MATSim config, with the `cablecar` config group and the settings the cable car needs. It names the other files with relative paths. |
| `network.xml` | The roads and rails of the grid. |
| `transitSchedule.xml` | The Blue Line and the two bus lines. The cable car is not in it: the extension builds it from `cablecar.xml` when the run starts. |
| `transitVehicles.xml` | The trains and buses. |
| `population.xml` | The travelers of the profile. |
| `cablecar.xml` | The cable car: cabins, stations, sections, routes, windows and service times. |

The repository keeps the same files of the `routed` profile in [`scenarios/grid/`](../scenarios/grid/).

### The results: `output/grid/run/`

Open `cablecar_stats.csv` first. It has one row per iteration and cable car line, and the column `rides` counts the rides of the day. The columns `waitMean`, `waitP95` and `transferShare` are next to it. The files use `;` as separator.

Then open `ITERS/it.0/0.cablecar_stations.csv`. It has one row per station and direction:

| Column | Meaning |
|---|---|
| `boardings` | People who got on here. |
| `waitMean`, `waitMedian`, `waitP95`, `waitMax` | How long they waited, in seconds. |
| `maxWaiting` | The most people waiting at once. |
| `losA` … `losF` | Share of the waits in each level of service grade of Flesser, Shalaby & Friedrich (2024); A is best. |
| `areaLos` | The grade of the waiting area per person, where the station has a waiting area. |

The charts of the day are in the same directory, one per topic: `0.cablecar_boardings_L1.png`, `0.cablecar_queue_L1.png`, `0.cablecar_waits_L1.png`, `0.cablecar_section_loads_L1.png`, `0.cablecar_transfers_L1.png` and `0.cablecar_los_L1.png`. The charts over the iterations, `cablecar_stats_*_L1.png` in the run directory, are drawn only once a run has two iterations, so this run has none; the `learning` profile draws them.

The run directory also has `cablecar_geometry.geojson` (stations, sections and towers for a map, see [Visualization](visualization.md)), `output_cablecar.xml` (the cable car with every default filled in) and MATSim's usual outputs. [Getting started](getting-started.md#where-the-outputs-land) lists every file, and [Analysis](analysis.md) explains every column and chart.

## The dashboard

The SimWrapper dashboard of a run is a separate module, `simwrapper/`. Build it and run its command `CablecarDashboardCli` with `--run output/grid/run`; [Dashboard](dashboard.md#writing-the-dashboard-of-a-finished-run) has the build and the command with its options. The command writes `dashboard-cablecar.yaml` and the folder `analysis/cablecar/` into the run directory, where SimWrapper shows the dashboard beside the run's other files.

## Changing the line

`RunCablecarGrid` rewrites `output/grid/input/` on every call. To run your own changes, edit the files there and run `RunCablecar` on them directly.

Open `output/grid/input/cablecar.xml` and set `headwaySeconds="24"` on both routes, `AC` and `CA`: a cabin every 24 s instead of every 12 s. Then run:

```powershell
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecar" "-Dexec.args=run --config output/grid/input/config.xml --output output/grid/run2 --iterations 0"
```

```sh
./mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecar" "-Dexec.args=run --config output/grid/input/config.xml --output output/grid/run2 --iterations 0"
```

With the runner jar, whose main class is `RunCablecar` (the same in both shells):

```powershell
java -jar target/cablecar-2.0.0-runner.jar run --config output/grid/input/config.xml --output output/grid/run2 --iterations 0
```

```sh
java -jar target/cablecar-2.0.0-runner.jar run --config output/grid/input/config.xml --output output/grid/run2 --iterations 0
```

Compare `output/grid/run2/cablecar_stats.csv` and `output/grid/run2/ITERS/it.0/0.cablecar_stations.csv` with the files of the first run. The column `nominalMu` of the station file is the number of people a station can board per minute at the headway of the run.

A line runs at one headway, as a real cable car does: its cabins share one rope. Set the headway on one route only and run again: the check stops the run with the code `HEADWAY`. Other things to change are the seats of the `cabinType`, the windows of a `stop` and the waiting area of a station; [Configuration](configuration.md#the-cablecarxml-format) describes every element of `cablecar.xml`, including the technology presets that fill in cabin, headway and windows for you.

To keep your edits, copy the folder first, because the next call of `RunCablecarGrid` with `--output output/grid` overwrites it. The files name each other with relative paths, so the copy runs as it is:

```powershell
Copy-Item -Recurse output/grid/input my-grid
```

```sh
cp -r output/grid/input my-grid
```

Then pass `--config my-grid/config.xml` to `RunCablecar`.

## The profiles

`--profile` selects the travelers and the routing:

| Profile | Travelers | Iterations | Routing |
|---|---|---|---|
| `fixed` | 20, with routes written by hand on the cable car route `AC`, from A to C | 0 | None; the routes are given. |
| `routed` (default) | 20, whose public transport leg has no route yet | 0 | SwissRailRaptor, MATSim's public transport router, picks the route. |
| `learning` | 100, as in `routed` | 0 to 10, with the strategies BestScore (0.8) and ReRoute (0.2) | SwissRailRaptor with capacity learning. |

```powershell
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--profile learning --output output/grid-learning"
```

```sh
./mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--profile learning --output output/grid-learning"
```

With capacity learning (`swissRailRaptor.useCapacityConstraints`), the router remembers which departures were full in the previous iteration and sends people to others. On MATSim 2026.0 the router's occupancy data has a known defect, [matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236): without a fix, departures that left nobody behind look unavailable, and the router finds no cable car route for late departures. The extension carries a local workaround (`cablecar.raptorOccupancyFix`, on by default). It works only if nothing asks the router between the end of an iteration and the next replanning, which holds for a normal run. [Known limitations](limitations.md#capacity-learning) has the details. Capacity learning is off in the other two profiles.

The learning run has eleven iterations, so its run directory has the charts over the iterations, for example `cablecar_stats_rides_L1.png`. Every further argument goes to `RunCablecar`: `--iterations 5` replaces the iterations of the profile.

```powershell
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--profile learning --output output/grid-learning --iterations 5"
```

```sh
./mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--profile learning --output output/grid-learning --iterations 5"
```

## A sample run

Large scenarios are often run as a sample of the population, 10 % for example, with the roads and buses scaled down to match. `--sample 0.5` runs half of the travelers:

```powershell
.\mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid-sample --sample 0.5"
```

```sh
./mvnw exec:java "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid-sample --sample 0.5"
```

A cabin cannot be scaled down, so the cable car keeps its real cabins. Instead, every traveler who joins a cable car queue brings companions: one at 0.5, nine at 0.1. The companions queue, board, ride and get off like people, and the analysis counts them as people, so the files have the scale of the full population. Below 1 the sample switches capacity learning off. [Samples](samples.md) explains what `--sample` changes and what it cannot do; [Model](model.md#samples-below-100-) explains the companions.

## Where to go next

- [Getting started](getting-started.md#activation): put the cable car into your own MATSim runner, or run your own scenario with `RunCablecar`.
- [Configuration](configuration.md): every setting of the `cablecar` config group, the format of `cablecar.xml`, and the [command line](configuration.md#command-line) of `RunCablecar`.
- [Model](model.md): how a station works, from the boarding window to the sharing rule.
- [Analysis](analysis.md): every output file and column, and the Flesser level of service.
- [Known limitations](limitations.md): what the extension does not do, and the placeholders in the examples.
