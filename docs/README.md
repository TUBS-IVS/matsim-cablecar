# matsim-cablecar documentation

Reference documentation for matsim-cablecar, a MATSim extension for urban aerial cable cars (gondola lifts). New readers start with [Getting started](getting-started.md). The [project README](../README.md) is the short overview.

A cable car runs as a regular public transport line with many small vehicles. The SBB deterministic transit engine executes it exactly on schedule, and SwissRailRaptor routes passengers through it like any other line. A custom transit stop handler adds what a gondola station needs: fixed boarding windows, finite cabin capacity and per-passenger boarding and alighting times. An event-based analysis evaluates the station queues with the level-of-service and area rules of Flesser, Shalaby & Friedrich (2024). The alignment, towers and heights can be exported as GeoJSON and as cabin trajectories for visualization.

![Architecture: cablecar.xml and config, supply builder, SwissRailRaptor, SBB engine with the cable car stop handler, events, analysis, geometry and trajectories](img/architecture.png)

*How the pieces fit: standard MATSim parts route and move the cabins; the extension adds the station and measures everything from the events.*

## Pages

| Page | What you find there |
|---|---|
| [Getting started](getting-started.md) | Requirements, build, the activation code of a runner, the validator's settings in short, how to run the grid and the Sioux Falls example, and where the outputs land. |
| [Configuration](configuration.md) | The `cablecar` config group with the `fare` parameter set, the settings other config groups must have, the `cablecar.xml` format with an annotated example, an element reference, technology presets, station access times, the waiting area limit, the validation codes, service time profiles with keyed draws, and the `sharingRule` element. |
| [Reference](reference.md) | How the cable car file is checked, keyed random draws and every validation code |
| [Model](model.md) | How a station works: offsets relative to the cabin's arrival, alighting and boarding, serial service, close reasons, parallel boarding, the sharing rule, the waiting area limit, samples and companions, station access, departure time and SwissRailRaptor, and the custom events. |
| [Analysis](analysis.md) | The analysis files with every column, the cost and energy files, re-analysing a finished run, how a passenger is measured, the Flesser level of service, and how to read the charts of the Sioux Falls example. |
| [Visualization](visualization.md) | The GeoJSON geometry export, the cabin trajectories, loading both in kepler.gl and QGIS, and regenerating the figures. |
| [Dashboard](dashboard.md) | The SimWrapper dashboard module, the command that writes it for a finished run, and the cabin animation file `cablecar_vehicles.json.gz` with the format of SimWrapper's vehicle animation. |
| [Costs](costs.md) | The cost parameter file with its provenance (status and source of every default), the EU and US price levels, the conversion to USD 2025, and the doubts. |
| [Samples](samples.md) | Running Sioux Falls and the grid as a population sample: what `--sample` changes, how the companions make up the rest, and what it cannot do. |
| [Known limitations](limitations.md) | Capacity learning and matsim-org/matsim-libs#5236, the Raptor timetable bound, one service channel, samples and companions, the residual of the queue head, the doubts of the energy model, why the extension needs its own stop handler, the hard QSim requirements, and the placeholders in the examples. |
| [Sioux Falls example](siouxfalls-cablecar-first-line.md) | The first line on the calibrated Sioux Falls scenario: placement, setup, command and the results of one run. |
| [How it works (technical reference)](internals/README.md) | How each part of the contrib works inside: the stop, the input and supply, the analysis, the costs and energy, and the configuration and dashboard wiring, with classes, formulas and tests. |

## Design and plan

- [Design spec](superpowers/specs/2026-10-28-cablecar-v1-design.md): the binding design of v1 with its decisions, the station service model, the acceptance tests T0 to T27 and the questions for the paper's author.
- [Implementation plan](superpowers/plans/2026-10-28-cablecar-v1.md): the task-by-task plan that v1 is built from.
- [Design spec v2](superpowers/specs/2026-10-29-cablecar-v2-design.md): the review fixes K1 to K13, technology presets, station access, capacity learning on 2026.0, prices, the waiting area limit, samples, costs and energy, and the dashboard. Section 14 is the configuration summary.
- [Implementation plan v2](superpowers/plans/2026-10-29-cablecar-v2.md): the task-by-task plan of v2.

Test ids such as T13 or T19 in these pages refer to the acceptance tests in section 12 of the design spec.

## Status

v1 is complete. v2 is in progress: its features are built and documented in these pages, and the release follows the final review.

- Target: MATSim 2026.0, Java 25
- Examples: a small grid scenario and one run on the calibrated Sioux Falls scenario
- Capacity learning is off by default; with it on, a local workaround covers matsim-org/matsim-libs#5236, see [Known limitations](limitations.md)

## License and reference

GPL-2.0-or-later, see [`LICENSE`](../LICENSE).

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit: Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094. [doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
