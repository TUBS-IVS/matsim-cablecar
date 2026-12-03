<p align="center">
  <img src="docs/img/hero.svg" width="100%" alt="matsim-cablecar: gondolas gliding over a neon city">
</p>

<p align="center">
  <b>Urban aerial cable cars for <a href="https://matsim.org">MATSim</a></b><br>
  Scheduled gondolas, passenger queues and station performance
</p>

<p align="center">
  MATSim 2026.0 · Java 25 · GPL-2.0-or-later ·
  <a href="https://github.com/TUBS-IVS/matsim-cablecar/actions/workflows/ci.yml">CI checks</a>
</p>

<p align="center">
  <a href="#run-the-grid">Run the Grid</a> ·
  <a href="#replay-your-run">Replay your run</a> ·
  <a href="#can-the-gondola-keep-up-with-the-bus">Compare feeder queues</a> ·
  <a href="#documentation">Read the docs</a>
</p>

MATSim routes passengers through the cable car with SwissRailRaptor and moves each cabin on schedule with the SBB
deterministic transit engine. The extension models what happens at the station: **fixed boarding windows, finite
cabin capacity and individual boarding and alighting times.** It measures waiting and grades station queues and
waiting areas from simulation events using the rules of Flesser, Shalaby & Friedrich (2024).

## The Grid

[![Grid map with three cable car stations, train and bus routes, and a chart of boardings at Valley](docs/img/grid-overview.png)](docs/img/grid-overview.png)

The runnable example extends MATSim’s synthetic `pt-tutorial` network with a cable car, a direct bus and a feeder.
Line L1 runs between Valley, Middle and Hill every **12 seconds**, with **10 seats** per cabin. In iteration 0 of the
default `routed` profile, all **20 cable car rides** go from Valley to Hill. Boarding starts for **11 passengers at
07:00** and **9 at 07:01**, grouped by simulation minute. The map uses the Grid’s own coordinates.
[Figure sources and regeneration](docs/visualization.md#regenerating-the-grid-figure).

## Run the Grid

Use JDK 25 and the Maven wrapper. In PowerShell, `. .\scripts\env.ps1` selects the newest Temurin 25 for your shell.

```powershell
. .\scripts\env.ps1
.\mvnw.cmd verify "-Dmatsim.preferLocalDtds=true"
.\mvnw.cmd exec:java "-Dmatsim.preferLocalDtds=true" "-Dexec.mainClass=org.matsim.contrib.cablecar.examples.RunCablecarGrid" "-Dexec.args=--output output/grid"
```

The runner writes the inputs to `output/grid/input/` and the results to `output/grid/run/`. Open
`cablecar_stats.csv` for line totals or follow the [Grid tutorial](docs/tutorial.md) for POSIX commands, output files,
and a second run with a longer headway.

## Replay your run

- **Offline cabin replay.** Open `docs/grid-replay.html` in your browser from your local checkout and choose
  `output/grid/run/ITERS/it.0/0.cablecar_vehicles.json.gz`. Scrub just past **07:00** to see the first occupied cabins
  leave Valley. [Open the local replay](docs/visualization.md#replay-a-grid-run-offline).
- **SimWrapper.** The **Live** tab replays the cabins. The **Stations** and **Riders** tabs show the queues, wait times
  and where passengers get on and off. [Generate and open the dashboard locally](docs/dashboard.md#open-the-grid-dashboard-locally).

The same output also includes [GeoJSON geometry and cabin trajectories](docs/visualization.md) for use in other viewers.

## Can the gondola keep up with the bus?

A full bus delivers **80 passengers every minute**. Watch the same 60 buses feed four different gondola systems.
Each dot is one person. Cyan shows who is still waiting at the end of the minute. The extra purple dots show
how much longer the queue was at its peak during that minute.

![Minute-by-minute replay of four MATSim runs. After 60 buses the monocable queue reaches 1,194 and the bicable queue 290. Tricable and Tri-Line clear each busload by minute end.](docs/img/feeder-queue-replay.gif)

The monocable line offers **60 seats per minute** and the bicable line **75**, so both carry a queue into the next
minute. After half an hour, **594** and **140** people are still waiting respectively. After an hour the counts
reach **1,194** and **290**. Tricable and Tri-Line clear each busload by minute end. [Minute-by-minute counts](scenarios/flesser-bus-mdg/results/minutes.csv)

For the monocable line, Flesser, Shalaby & Friedrich report **about 1,200** people waiting after one hour.
The four diamonds below mark points read from their published curve. [Study, Fig. 3](https://doi.org/10.1016/j.jpubtr.2024.100094)

![MATSim and four points read from the published regular-bus queue. At minutes 15, 30, 45 and 60, MATSim counts 293, 594, 893 and 1,194 people waiting.](docs/img/feeder-queue.png)

The station footprint depends on **when you count**. At 0.30 m² per person, the bus case needs 358.2 m² at minute
end. Immediately after the last bus unloads, **1,251 people** are waiting together. The same station needs **375.3 m²**
at that instant. Two larger feeder services show a similar difference. [Published areas, Table 5](https://doi.org/10.1016/j.jpubtr.2024.100094)

| Feeder → cable car | Published planning area | MATSim at the busiest minute end | MATSim at the busiest instant |
|---|---:|---:|---:|
| Regular bus → monocable gondola | ≥ 360 m² | 358.2 m² | 375.3 m² |
| Tram → bicable gondola | ≥ 540 m² | 537.0 m² | 558.3 m² |
| Subway → Tri-Line | ≥ 1,000 m² | 999.9 m² | 1,038.0 m² |

Run the bus case directly from the supplied config, or explore all **24 combinations of four gondola systems and
six feeder services**. [Runnable example](scenarios/flesser-bus-mdg/README.md) · [All queue profiles](scenarios/flesser-bus-mdg/results/queues.png) · [Results by operating point](scenarios/flesser-bus-mdg/results/systems.csv)

## Model features

| | |
|---|---|
| **Deterministic cabins** | One vehicle per departure, run by the SBB engine without delay. Cabins never bunch or wait. |
| **Real stations** | Alighting and boarding windows relative to the cabin's arrival, keyed random service times, parallel boarding of several cabins from one queue. |
| **Sharing rule** | Optional: while the queue is short a party keeps the cabin to itself; under pressure it takes strangers. |
| **Flesser LOS** | Waiting time grades A–F, waiting area per person, λ, μ and ρ per minute, peak hour, the 20-minute benchmark. |
| **Strict validation** | One call checks `cablecar.xml` and the config together and lists every problem with a code. |
| **Visualization** | Stations, alignment, towers and heights as GeoJSON; every cabin run as a kepler.gl trip. |
| **Technology presets** | `MDG`, `BDG`, `TDG` and `TDG_TRI` fill in cabin capacity, headway, windows and travel times; a line can give its number of cabins instead of a headway. (v2) |
| **Station access** | Walking time into and out of a station, in the pt router and in the transfer times. (v2) |
| **Waiting area limit** | A full waiting area keeps people outside; they walk in as places free up, with an optional score for waiting outside. (v2) |
| **Samples** | `--sample f` runs a population sample; companions fill the real cabins. (v2) |
| **Pt fare** | One fare per trip, a cable car surcharge, fare classes by age. (v2) |
| **Costs and energy** | Daily cost and energy of every transit line, with the status and source of every parameter. (v2) |
| **Dashboard** | A SimWrapper dashboard with seven tabs and a cabin animation, in the module `simwrapper/`. (v2) |

## How the pieces fit

<p align="center">
  <img src="docs/img/architecture.png" width="100%" alt="Architecture: cablecar.xml and config, supply builder, SwissRailRaptor, SBB engine with the cable car stop handler, events, analysis, geometry and trajectories">
</p>

## Add the contrib to your scenario

Register the SBB config group, add the cable car supply before you create the `Controler`, then install the cable
car with one call:

```java
Config config = ConfigUtils.loadConfig(path, new CablecarConfigGroup(), new SBBTransitConfigGroup());
Scenario scenario = ScenarioUtils.loadScenario(config);
CablecarSupplyBuilder.addCablecars(scenario);
Controler controler = new Controler(scenario);
Cablecar.install(controler);
controler.run();
```

`Cablecar.install` adds SBB's transit module, puts SBB's deterministic transit engine into the QSim instead of
MATSim's own one, and installs the cable car module. The pt router needs nothing extra: SwissRailRaptor is MATSim's
default. [Getting started](docs/getting-started.md) has the full setup and the runners.

## Documentation

| Page | What you find there |
|---|---|
| [Tutorial](docs/tutorial.md) | The grid example step by step: first run, the outputs, changing the line, profiles, samples |
| [Getting started](docs/getting-started.md) | Build, activation, the runners `RunCablecarGrid` and `RunCablecar`, the runner jar |
| [Configuration](docs/configuration.md) | Config group and fare, required settings, the `cablecar.xml` format with technologies |
| [Reference](docs/reference.md) | File checks, keyed draws, validation codes |
| [Station model](docs/model.md) | Windows, service times, close reasons, parallel boarding, sharing rule, events |
| [Analysis and LOS](docs/analysis.md) | Output files and columns, Flesser level of service, how to read the results |
| [Visualization](docs/visualization.md) | GeoJSON, kepler.gl trajectories, regenerating these figures |
| [Dashboard](docs/dashboard.md) | The SimWrapper dashboard module and the cabin animation |
| [Costs](docs/costs.md) | The cost parameters with status and source, the cost and energy model |
| [Samples](docs/samples.md) | Population samples, companions and what they cannot do |
| [Known limitations](docs/limitations.md) | Capacity learning, the Raptor timetable bound, samples, QSim requirements, cost and energy doubts |

The [design history](https://github.com/TUBS-IVS/matsim-cablecar/tree/11001b86c8a757cb0d4280ef21b435f167dd6956/docs/superpowers)
records the v1 and v2 designs and implementation plans.

## Related research

The [Sioux Falls cable car study](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar) is maintained in its own
repository, with [provenance for the scenario and figure scripts](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/PROVENANCE.md).
The study's [historical run results](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/siouxfalls-v2-runs.md)
record their own run context.

## Status

Version `2.0.0` is released (2026-11): the features above are built and documented, and the grid example ships with
the contrib. Target: MATSim 2026.0, Java 25. Capacity learning in SwissRailRaptor is off by default; it is not
supported with samples. With it on, a local workaround covers
[matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236) until MATSim contains the fix; see
[known limitations](docs/limitations.md).

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit:
Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)

## License

GPL-2.0-or-later, see [LICENSE](LICENSE).
