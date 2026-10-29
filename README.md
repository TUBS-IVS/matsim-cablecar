<p align="center">
  <img src="docs/img/hero.svg" width="100%" alt="matsim-cablecar: gondolas gliding over a neon city">
</p>

<p align="center">
  <b>Urban aerial cable cars (gondola lifts) for <a href="https://matsim.org">MATSim</a></b><br>
  station queues · boarding windows · service times · Flesser level of service · GeoJSON and kepler.gl
</p>

<p align="center">
  <a href="https://github.com/TUBS-IVS/matsim-cablecar/actions/workflows/ci.yml"><img src="https://github.com/TUBS-IVS/matsim-cablecar/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/MATSim-2026.0-00E5FF?labelColor=07080D" alt="MATSim 2026.0">
  <img src="https://img.shields.io/badge/Java-25-FF2BD6?labelColor=07080D" alt="Java 25">
  <img src="https://img.shields.io/badge/license-GPL--2.0--or--later-9B7BFF?labelColor=07080D" alt="GPL-2.0-or-later">
</p>

---

A cable car runs as a regular public transport line with many small vehicles. The SBB deterministic transit engine
moves every cabin exactly on schedule, and SwissRailRaptor routes passengers through the line like any other. What a
gondola station adds sits in a custom transit stop handler: **fixed boarding windows, finite cabin capacity and a
service time for every person who gets on or off.** An event-based analysis then grades the station queues with the
level-of-service and area rules of Flesser, Shalaby & Friedrich (2024), and the line can be exported as GeoJSON and
as cabin trajectories for kepler.gl.

| | |
|---|---|
| **Deterministic cabins** | One vehicle per departure, run by the SBB engine without delay. Cabins never bunch or wait. |
| **Real stations** | Alighting and boarding windows relative to the cabin's arrival, keyed random service times, parallel boarding of several cabins from one queue. |
| **Sharing rule** | Optional: while the queue is short a party keeps the cabin to itself; under pressure it takes strangers. |
| **Flesser LOS** | Waiting time grades A–F, waiting area per person, λ, μ and ρ per minute, peak hour, the 20-minute benchmark. |
| **Strict validation** | One call checks `cablecar.xml` and the config together and lists every problem with a code. |
| **Visualization** | Stations, alignment, towers and heights as GeoJSON; every cabin run as a kepler.gl trip. |

## The station, up close

<p align="center">
  <img src="docs/img/station-visit.png" width="100%" alt="Five consecutive cabin visits at station S in the Sioux Falls example: boarding windows of 24 s open every 12 s, so two cabins board at once">
</p>

Each cabin has fixed windows relative to its arrival: alighting first, then boarding, then rope coupling. People
board one at a time per door, each with their own service time. A station is built so that a full cabin can board:
the windows last 24 s for 10 seats and at most 2 s per person, a new cabin arrives every 12 s, so two cabins board at
once, and the next person takes the cabin whose door is free first. See [the station model](docs/model.md).

## A first line on Sioux Falls

One example run on the calibrated Sioux Falls scenario: line L1, a west tangent with three stations over 3.8 km, a
cabin every 12 s from 06:00 to 20:00, 100 iterations, the full population of 84,110 persons. Every station lies at a
stop of a different bus line, so the line links bus lines that otherwise meet only in the centre instead of running
along them.

<p align="center">
  <img src="docs/img/siouxfalls-why-here.png" width="100%" alt="The west tangent links bus lines 2, 3 and 5, which touch only in the centre">
</p>

<p align="center">
  <img src="docs/img/siouxfalls-transfers.png" width="100%" alt="How riders reach and leave each station: most come from a bus or go on to one">
</p>

<p align="center">
  <img src="docs/img/space-time.png" width="100%" alt="Space-time diagram of all cabins in the evening peak, brightness by occupancy">
</p>

<p align="center">
  <img src="docs/img/los-overview.png" width="100%" alt="Flesser level of service per station and direction, whole day and peak hour, and the waiting area grade">
</p>

The line carries about 4,000 rides a day, and 83 % of them come from a bus or go on to one. Between the station
areas the bus takes 20 to 25 minutes with one or two transfers; the cable car takes 5 to 12. Nobody waits longer than
2 s, so every station stays in grade A. Cabin, headway, windows and service times are synthetic placeholders, so this
is a demonstration, not a finding about cable cars. Details:
[Sioux Falls example](docs/siouxfalls-cablecar-first-line.md).

## How the pieces fit

<p align="center">
  <img src="docs/img/architecture.png" width="100%" alt="Architecture: cablecar.xml and config, supply builder, SwissRailRaptor, SBB engine with the cable car stop handler, events, analysis, geometry and trajectories">
</p>

## Quick start

JDK 25 and the Maven wrapper are all you need. In PowerShell, `. .\scripts\env.ps1` selects the newest Temurin 25 for
the current shell.

```powershell
. .\scripts\env.ps1
.\mvnw verify
```

Register the SBB config group, add the cable car supply before you create the `Controler`, then install the SBB
engine, its QSim components and the cable car module:

```java
Config config = ConfigUtils.loadConfig(path, new CablecarConfigGroup(), new SBBTransitConfigGroup());
Scenario scenario = ScenarioUtils.loadScenario(config);
CablecarSupplyBuilder.addCablecars(scenario);
Controler controler = new Controler(scenario);
controler.addOverridingModule(new SBBTransitModule());
controler.configureQSimComponents(components -> new SBBTransitEngineQSimModule().configure(components));
controler.addOverridingModule(new CablecarModule());
controler.run();
```

Without the `configureQSimComponents` line the core transit engine would drive the cabins, and the cable car stop
handler factory refuses to start. [Getting started](docs/getting-started.md) has the full setup and the examples.

## Documentation

| Page | What you find there |
|---|---|
| [Getting started](docs/getting-started.md) | Build, activation, the grid and Sioux Falls examples |
| [Configuration](docs/configuration.md) | Config group, required settings, the `cablecar.xml` format, validation codes |
| [Station model](docs/model.md) | Windows, service times, close reasons, parallel boarding, sharing rule, events |
| [Analysis and LOS](docs/analysis.md) | Output files and columns, Flesser level of service, how to read the results |
| [Visualization](docs/visualization.md) | GeoJSON, kepler.gl trajectories, regenerating these figures |
| [Known limitations](docs/limitations.md) | Capacity learning, the Raptor timetable bound, QSim requirements |
| [Sioux Falls example](docs/siouxfalls-cablecar-first-line.md) | Placement, setup and results of the example run |

The [design spec](docs/superpowers/specs/2026-10-28-cablecar-v1-design.md) and the
[implementation plan](docs/superpowers/plans/2026-10-28-cablecar-v1.md) record how v1 was decided and built.

## Status

v1 is complete: MATSim 2026.0, Java 25, 186 tests. Capacity learning in SwissRailRaptor stays off until MATSim
contains the fix for [matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236); see
[known limitations](docs/limitations.md).

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit:
Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)

## License

GPL-2.0-or-later, see [LICENSE](LICENSE).
