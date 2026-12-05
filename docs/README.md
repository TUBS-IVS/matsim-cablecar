# matsim-cablecar documentation

Reference documentation for matsim-cablecar, a MATSim extension for urban aerial cable cars (gondola lifts). New readers can run the Grid with the [tutorial](tutorial.md). The project README compares the boarding rules and shows how queue pressure affects waits and cabin loads. [Model overview](../README.md#how-full-will-the-next-cabin-be)

A cable car runs as a regular public transport line with many small vehicles. The SBB deterministic transit engine executes it exactly on schedule, and SwissRailRaptor routes passengers through it like any other line. A custom transit stop handler adds what a gondola station needs: fixed boarding windows, finite cabin capacity and per-passenger boarding and alighting times. An event-based analysis evaluates the station queues with the level-of-service and area rules of Flesser, Shalaby & Friedrich (2024). The alignment, towers and heights can be exported as GeoJSON and as cabin trajectories for visualization.

![Architecture: cablecar.xml and config, supply builder, SwissRailRaptor, SBB engine with the cable car stop handler, events, analysis, geometry and trajectories](img/architecture.png)

*How the pieces fit: standard MATSim parts route and move the cabins; the extension adds the station and measures everything from the events.*

## Pages

| Page | What you find there |
|---|---|
| [Queueing models](queueing-models.md) | Derive the waiting time, queue pressure and cabin occupancy for all four boarding settings. Compare exact probabilities for an eight-seat cabin with a simulated BRT hour at Valley. |
| [Boarding parameter evidence](../README.md#choosing-the-queue-pressure-coefficient) | Compare modelled occupancy with peak loads on the Valisera gondola and see which observations would help estimate α, β and γ at another station. |
| [Tutorial](tutorial.md) | The grid example step by step: the scenario, the build, the first run, which output to open first, the dashboard, changing the line, the three profiles and a sample run. |
| [Feeder queues example](../scenarios/flesser-bus-mdg/README.md) | Run a full bus-to-gondola transfer and compare queue length, waiting time and station area across 24 published operating points. |
| [Grouping example](../README.md#run-the-grouping-example) | Run twelve BRT arrivals at Valley, vary the sharing parameters and inspect cabin closures. [Packaged scenario inputs](../src/main/resources/cablecar/examples/grouping-brt) |
| [Boarding sensitivity](../README.md#how-sensitive-are-the-results) | Compare capacity-only FIFO with the sharing rules across three feeders and three headways, then explore 27 stochastic coefficient combinations. |
| [Getting started](getting-started.md) | Requirements, build, the activation code of a runner, the validator's settings in short, the runners `RunCablecarGrid` and `RunCablecar`, the runner jar, and where the outputs land. |
| [Configuration](configuration.md) | The `cablecar` config group with the `fare` parameter set, the settings other config groups must have, the `cablecar.xml` format with an annotated example, an element reference, technology presets, station access times, the waiting area limit, the validation codes, service time profiles with keyed draws, and the `sharingRule` element. |
| [Reference](reference.md) | How the cable car file is checked, keyed random draws and every validation code |
| [Model](model.md) | How a station works: offsets relative to the cabin's arrival, alighting and boarding, serial service, close reasons, parallel boarding, the sharing rule, the waiting area limit, samples and companions, station access, departure time and SwissRailRaptor, and the custom events. |
| [Analysis](analysis.md) | The analysis files with every column, the cost and energy files, re-analysing a finished run, how a passenger is measured, the Flesser level of service, and how to read the results. |
| [Visualization](visualization.md) | The GeoJSON geometry export, the cabin trajectories, loading both in kepler.gl and QGIS, and regenerating the figures. |
| [Dashboard](dashboard.md) | The SimWrapper dashboard module, the command that writes it for a finished run, and the cabin animation file `cablecar_vehicles.json.gz` with the format of SimWrapper's vehicle animation. |
| [Costs](costs.md) | The cost parameter file with its provenance (status and source of every default), the EU and US price levels, the conversion to USD 2025, and the doubts. |
| [Samples](samples.md) | Running a scenario as a population sample: what `--sample` changes, how the companions make up the rest, and what it cannot do. |
| [Known limitations](limitations.md) | Capacity learning and matsim-org/matsim-libs#5236, the Raptor timetable bound, one service channel, samples and companions, the residual of the queue head, the doubts of the energy model, why the extension needs its own stop handler, the hard QSim requirements, and the placeholders in the examples. |
| [How it works (technical reference)](internals/README.md) | How each part of the contrib works inside: the stop, the input and supply, the analysis, the costs and energy, and the configuration and dashboard wiring, with classes, formulas and tests. |

The grouping scenario follows the layout used by MATSim's Parking contrib for runnable inputs. Its integration test launches the scenario from `src/test/java`, as in the DRT contrib, and checks feeder transfers and the exported alignment. [Parking example resources](https://github.com/matsim-org/matsim-libs/tree/main/contribs/parking/src/main/resources/parkingsearch) · [DRT example test](https://github.com/matsim-org/matsim-libs/blob/main/contribs/drt/src/test/java/org/matsim/contrib/drt/run/examples/RunDrtExampleIT.java) · [Cable car example test](../src/test/java/org/matsim/contrib/cablecar/examples/GroupingBrtExampleTest.java)

## Design and plan

The [archived design history](https://github.com/TUBS-IVS/matsim-cablecar/tree/11001b86c8a757cb0d4280ef21b435f167dd6956/docs/superpowers)
contains the v1 and v2 designs, acceptance tests and implementation plans.

Test ids such as T13 or T19 in these pages refer to the acceptance tests in section 12 of the v1 design spec there.

## Status

Version **2026.4** includes stochastic cabin sharing, the BRT grouping example and the sensitivity study. [Release notes and figures](releases/2026.4.md)

- Target: MATSim 2026.0, Java 25
- Example: the grid scenario, run by `RunCablecarGrid` in three profiles, see the [Tutorial](tutorial.md)
- Capacity learning is off by default; with it on, a local workaround covers matsim-org/matsim-libs#5236, see [Known limitations](limitations.md)

## License and reference

GPL-2.0-or-later, see [`LICENSE`](../LICENSE).

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit: Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094. [doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
