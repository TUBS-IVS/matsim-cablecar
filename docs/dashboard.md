# Dashboard

[← Documentation index](README.md)

This page describes the SimWrapper dashboard of matsim-cablecar and the cabin animation file it uses. The dashboard is a separate Maven module, `simwrapper/`. It has seven tabs; the tour below says what each one shows and from which file.

## The module

`simwrapper/` is a Maven project of its own, `org.matsim.contrib:cablecar-simwrapper`, with the version of the contrib. It depends on `org.matsim.contrib:cablecar` and `org.matsim.contrib:simwrapper:2026.0`. The contrib itself does not depend on SimWrapper, so a run without a dashboard does not pull in matsim-application, emissions, noise, freight or tablesaw.

Build both in one command (the aggregator `aggregator/pom.xml` lists the contrib and `simwrapper/` as its modules; it is not their parent and is not published, and the release does not use it):

```
./mvnw -f aggregator/pom.xml verify
```

Or build the contrib first, then the module:

```
./mvnw install
./mvnw -f simwrapper/pom.xml verify
```

Release step: a tag `v<version>` makes `release.yml` run two jobs. The first sets that version in `pom.xml` and deploys the contrib. The second, which needs the first, sets it in `pom.xml` and in `simwrapper/pom.xml`, installs the contrib built from the tag with its test jar, and deploys the module to the same GitHub Packages repository, so that a failed second job can be re-run without deploying the contrib again (see [Getting started](getting-started.md#use-as-a-dependency) for a release that stops half way). The module's dependency on the contrib is `${project.version}`, so it follows the version set for the module; `CablecarDashboardTest.theModuleDependsOnTheContribOfItsOwnVersion` pins that. Between releases `simwrapper/pom.xml` repeats the version of the contrib's `pom.xml` as a literal: when the version in `pom.xml` changes, change it in `simwrapper/pom.xml` in the same commit; `CablecarDashboardTest.theModuleHasTheVersionOfTheContrib` fails otherwise. The contrib's test jar is built for the module's tests and left out of a release (profile `release`), which is why the second job builds and installs the contrib itself, without that profile, before it builds the module.

The module needs the contrib's test classes in its own tests (the grid example); `./mvnw install` therefore also installs the contrib's `test-jar`.

| Class | Job |
|---|---|
| `CablecarDashboard` | The dashboard. `configure(Header, Layout, SimWrapperConfigGroup)` creates the seven tabs and their views, and names the files they show. It does not write them. |
| `CablecarDashboardProvider` | A `DashboardProvider`, registered in `META-INF/services/org.matsim.simwrapper.DashboardProvider`. A run with `SimWrapperModule` gets the dashboard if its config has the `cablecar` group with a `cablecarFile`. |
| `CablecarDashboardCli` | Writes the dashboard of a finished run. |
| `DashboardPlan` | What the dashboard can count on: for a run that starts, that the per-iteration files will be written if the cable car analysis is on; for a finished run, which of them exist. It names no file of an iteration. It also gives the mean position of the stations (the center of the flow map) and the number of stops (the bars of the station charts): a run that starts reads them from its specification, a finished run from its geometry and station files. |
| `DashboardDataCommand` | The SimWrapper command (`MATSimAppCommand`) that writes the extra files, and copies three files of the last iteration, when the run ends. |
| `RunFiles` | Finds the files of a run: the run directory and the directory with the cable car analysis files, including the files of the last iteration. |
| `DashboardData` | Writes the small extra files the views need, and copies three files of the last iteration, into `analysis/cablecar`. |

### Writing the dashboard of a finished run

```
java -cp <classpath> org.matsim.contrib.cablecar.simwrapper.CablecarDashboardCli --run <run dir> [--out <dir>] [--iteration N] [--no-reanalysis]
```

The command writes `dashboard-cablecar.yaml` into `--out`, by default into the run directory, where SimWrapper shows it beside the run's other files. The dashboard names only files in `analysis/cablecar` next to itself, which the command writes there (see [The extra files](#the-extra-files)), so an `--out` outside the run directory works as well.

If the run has no cable car analysis files, because it is a run of v1 or `cablecar.analysis` was off, the command first runs `CablecarReanalysis` over every iteration that has an events file `ITERS/it.N/N.events.xml[.gz|.zst]`. The files go to `<run dir>/cablecar-reanalysis`, and the dashboard reads them from there. A run counts as having analysis files only if it has the over-iteration `cablecar_stats.csv` and, in one iteration, both the station file and the animation file `cablecar_vehicles.json.gz`; a run from before the animation file existed is re-analysed too, with `--config:cablecar.writeVehicleAnimation=true`, and the log says so. A run whose config switched the animation off (`cablecar.writeVehicleAnimation` false) keeps its own files: it is not re-analysed, and the Live view shows a text block in place of the cabin animation. A run that has neither analysis files nor events files is an error.

Two options change that. `--iteration N` shows iteration N instead of the last iteration with analysis files: the copies of the three per-iteration files, the key figures, the stations and the other per-iteration views are those of N; an iteration the run has neither an events file nor analysis files for is an error, checked before anything is analysed, and the tiles are titled "Key figures of iteration N". The charts over the iterations still show every iteration up to the run's last. `--no-reanalysis` makes a run without analysis files an error instead of re-analysing it; nothing is analysed or written then. A reanalysis the command made earlier (`<run dir>/cablecar-reanalysis`) is still used with it.

The LOS lines of the wait chart and its bin come from the run's settings of the analysis, the parameter set `cablecar.evaluation` ([Configuration](configuration.md#parameter-set-evaluation)): from the config for a run that starts, from `output_config.xml` for a finished run (a reanalysis writes its own, which wins over the run's), and the defaults (5, 10, 15, 20 and 30 min; 15 min) without one. A run that starts with `cablecar.writeVehicleAnimation` off gets a text block in place of the cabin animation. The chart of the LOS shares in the peak is titled "peak window" with the length of the run's `cablecar.evaluation.peakWindowMinutes` ("peak window (60 min)" by default).

### Open the Grid dashboard locally

From the repository root, build the modules and generate the dashboard from your [finished Grid run](tutorial.md#first-run).

```powershell
. .\scripts\env.ps1
.\mvnw.cmd -f aggregator/pom.xml -DskipTests install
.\mvnw.cmd -f simwrapper/pom.xml org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dmatsim.preferLocalDtds=true" "-Dexec.mainClass=org.matsim.contrib.cablecar.simwrapper.CablecarDashboardCli" "-Dexec.args=--run output/grid/run"
```

```sh
./mvnw -f aggregator/pom.xml -DskipTests install
./mvnw -f simwrapper/pom.xml org.codehaus.mojo:exec-maven-plugin:3.5.0:java -Dmatsim.preferLocalDtds=true -Dexec.mainClass=org.matsim.contrib.cablecar.simwrapper.CablecarDashboardCli "-Dexec.args=--run output/grid/run"
```

With [uv](https://docs.astral.sh/uv/getting-started/installation/) installed, run the SimWrapper app on the loopback
interface. These two commands work in PowerShell and POSIX shells.

```sh
cd output/grid/run
uvx --from simwrapper uvicorn simwrapper.ApiApp:app --host 127.0.0.1 --port 4999
```

Open [SimWrapper on this computer](http://127.0.0.1:4999), select **Server**, then open **Cable car** and select
**Live**. Scrub to **07:00** to see the boarding pulse from the default run. The animation uses the run's cabin
positions and passenger counts. The Grid uses synthetic geography, so the station positions on a geographic
basemap are illustrative. Use the [offline cabin replay](visualization.md#replay-a-grid-run-offline) when external
map resources are unavailable. SimWrapper documents [other local installation options](https://docs.simwrapper.app/docs/running-locally).

### Settings of the dashboard

The dashboard itself is set by the parameter set `cablecar.dashboard` ([Configuration](configuration.md#parameter-set-dashboard)): whether a run gets it, the zoom of the flow map, the radius and the breakpoints of the waiting points, and the colors of the cable car and of the other pt lines in the pt network view. The provider reads them from the config of the run that starts and adds no dashboard if `enabled` is false. The command reads them from the `output_config.xml` of the run (or of the reanalysis, which wins), like the settings of the analysis; it writes the dashboard whatever `enabled` says, because it was asked to. With the defaults the dashboard file is the one it was before the settings existed, except for the title of the peak chart. The other colors (the grades A to F, magenta, violet, the grey of an empty queue) are the palette of the dashboard and stay fixed.

## The tabs

The dashboard shows the last iteration that has analysis files for the per-iteration views, and every iteration for the history. A view whose files the run does not have is replaced by a text block that says "not available for this run"; a run from before the costs existed still shows the other views. The costs of a re-analysed v1 run use the shipped default parameters (see [Costs](costs.md)).

| Tab | What it shows | Files |
|---|---|---|
| Overview | Key figures of the last iteration (of the iteration the command was given with `--iteration`, named in the title) as tiles (rides a day, transfer share, mean wait and highest line P95 wait, LOS A share, peak section load, cost per ride, kWh per passenger-km). A map with the stations sized by boardings and the sections colored by peak load. Rides over the iterations. | `cablecar_kpi_tiles.csv`, `cablecar_map.geojson` with `cablecar_map_stations.csv` and `cablecar_map_sections.csv`, `cablecar_history.csv` |
| Live | The cabins over the day, colored by occupancy, over the route (in the cable car color) with the stations as magenta discs (45 m in radius) and a dark name plate right of each; the viewer has no point size, text offset or text background, so discs and plates are shapes in meters, sized for the zoom the view opens with. The people waiting at the stations as dots colored by their number; the dots are 50 m in radius by default, the most the view takes, so zoom in to the stations, and the view shows one hour at a time; radius, color limits and the colors of the pt network are [settings](#settings-of-the-dashboard). The whole pt network with the cable car and every other line in their own colors (cyan and grey by default). | `cablecar_vehicles.json.gz` (copy of the last iteration's `N.cablecar_vehicles.json.gz`), `cablecar_live_route.geojson`, `cablecar_live_stations.geojson` and `cablecar_live_labels.geojson` (made from the geometry), `cablecar_waiting_points.xyt.csv`, `output_network.xml.gz` and `output_transitSchedule.xml.gz` (gzip copies made from the run's zstd files) |
| Stations | Queue per minute, inside and outside the waiting areas. Waits per bin (15 minutes by default) against the LOS bands of the run's wait bounds. LOS A to F per station for the day and the peak window (60 minutes by default). Shares are blank when the period has no assessable queue entries. Waiting area grade. Arrivals (lambda) against the service rates (mu). | `cablecar_queue_total.csv`, `cablecar_waits_total.csv`, `cablecar_station_summary.csv` |
| Riders | Access mode, boarding station, alighting station and egress mode as a Sankey. Station-to-station flows on the map. Mode before the cable car over the iterations. The transfer table. | `cablecar_sankey.csv`, `cablecar_od_stations.csv` with `cablecar_flow_stations.geojson`, `cablecar_mode_before.csv`, `cablecar_transfers.csv` (copy of the last iteration's `N.cablecar_transfers.csv`) |
| Operation & costs | Section load per hour as a heatmap in percent of the capacity. Load factor and operation per line. Costs per day by component, cable car beside bus, and per passenger and passenger-km. Power per hour: drawn and recuperated, and the net power. | `cablecar_section_heatmap.csv`, `cablecar_line_kpis.csv`, `cablecar_costs.csv` (copy of the last iteration's `N.cablecar_costs.csv`), `cablecar_energy_hourly.csv` |
| Convergence | Rides, waits, LOS shares and the mode before over the iterations. | `cablecar_history.csv`, `cablecar_mode_before.csv` |
| Setup | The expanded specification (technology, windows, profiles, access times), the cable car group and sample size of the config, and the cost assumptions, one row per value. | `cablecar_setup.csv`, made from `output_cablecar.xml` (`cablecar.xml` for a v1 run), `output_config.xml` and `output_cablecarCosts.xml` |

Colors: the cable car is cyan (#00E5FF), magenta (#FF2BD6) and violet (#9B7BFF), the colors of the figures in these docs. The LOS bars and the LOS limits in the wait chart use the colors of the KPI charts (`ChartStyle.losHex`). SimWrapper's line, bar and area charts take no colors, so they use their own palette.

### The extra files

SimWrapper configures the dashboard when the run starts, before any output exists, and a termination criterion may end the run before `controller.lastIteration`. The dashboard therefore names no file of an iteration and does not look at the disk. It names every file through `Data.compute` of the command `DashboardDataCommand`, which SimWrapper runs when the run ends. The files go to `analysis/cablecar/` next to the dashboard file:

- the extra files below, which `DashboardData` makes from the analysis files;
- three files of the last iteration that the views show as they are, copied under their names without the iteration number: `cablecar_vehicles.json.gz` (the cabin animation), `cablecar_transfers.csv` and `cablecar_costs.csv`. The last iteration is the highest `ITERS/it.N` that has its station file, so a run that a termination criterion ended after iteration 1 shows `it.1`, whatever `controller.lastIteration` was.

A view becomes a text block "not available for this run" only where the run cannot make its file: with `cablecar.analysis` off, or, for a finished run written by the command, where the file is not there (a run without costs, say). The mode columns of `cablecar_mode_before.csv` are fixed (`cablecar`, `pt`, `car`, `walk`, `bike`, `ride`, `other`, with every other mode summed into `other`) and the heatmap has the 24 clock hours, because the columns are named before the data exist. A MATSim day may run past 24:00, so the heatmap shows a load from 24:00 on in the clock hour of the next day (25:00 in the column 01:00), and the larger load where two loads meet in a column; the log says how many loads were moved. The wait chart has no such limit: its axis is the hour of the day as a number and runs on past 24 where the run does (25.25 is 01:15 of the next day). Plotly colors a bar by the entry of its color array, so the colors of an LOS bar are made for the bars the chart can have: the iterations of the run (`controller.lastIteration` + 1) in the history, and in the station charts the stops of the specification (a run that starts) or the rows of the station file (a finished run). If the number of stops is not known, the colors are made for 32, and a chart with more stops would lose the colors of the extra bars; the log says so.

`DashboardData` makes these files from the analysis files only. They have `;` between the cells, except `cablecar_waiting_points.xyt.csv`, which is the comma-separated X/Y/time format of SimWrapper (WGS 84, `time,x,y,value`, time in seconds). Lines are summed, or weighted by their rides where that is the right mean, in the history and the tiles. A file whose source is missing is not written, and the command logs how many of its files are there and which are not. For a finished run, `CablecarDashboardCli` writes them itself into `<out>/analysis/cablecar`, because there is no run end to wait for.

The power chart of the Operation tab uses three series per hour, summed over the lines: the power drawn (gross, `P_el + regenerated`, because `P_el` of `cablecar_energy.csv` is net of the recuperation), the power recuperated, and, in a line chart of its own, the net power `P_el` (negative in an hour of net feed-in).

The mode before the cable car appears twice on purpose, in Riders and in Convergence: the design (section 13.2) lists it in both tabs, once as part of who the riders are and once as part of the history over the iterations.

In the station summary (`cablecar_station_summary.csv`), `lambda` is the highest number of queue entries in one minute of the day (`queueEntries` of `cablecar_queue_per_minute.csv`) at that station and route. It is compared with the achieved service rate `mu` (the most boardings started in one minute) and the nominal `mu`, all in persons per minute.

The cost per ride and kWh per passenger-km tiles are the `costPerPassenger` and `kWhPerPassengerKm` of the cable car row of `cablecar_costs.csv`; for several cable car lines they are the totals over the lines divided by the passengers or passenger-km. Only a run without that file takes them from `cablecar_stats.csv` instead.

The waiting points (`cablecar_waiting_points.xyt.csv`) have a row for every station and minute with someone waiting and, in the first minute after a queue has emptied, one row with the value 0. The view draws every row of a window of one hour, the newest on top, so without the zero an emptied queue would keep showing its last dot until the window has moved on. The colors follow breakpoints at 1, 5 and 20 persons: grey below 1, cyan, violet, and magenta from 20. They are an assumption of the dashboard, chosen to tell an empty queue from a few people, a cabin's worth (6 to 10 seats) and a long queue. There is no standard for them, and the settings of the lines do not give one: the waiting-area settings are per station, while the view takes one set of breakpoints. The card says so. The radius of a dot is in metres on the map, and 50 is the most the view accepts. After loading, the view moves the map to the point halfway between its first and its last point, at zoom 6, whatever the card says; a dot of 50 m is far below one pixel there, which is why one has to zoom in to see them.

The flow map reads the locations from `cablecar_flow_stations.geojson`, the station features of the geometry alone: the plugin makes a location of every feature, and the section lines have no id. The card gives a center, the mean of the stations, and zoom 11; without them the plugin goes to the first location at the zoom of the camera it shares with the other maps, where the three stations are one blob. A run that starts has the stations from its specification (`cablecar.cablecarFile`, with its `geoAnchor` or the coordinate system of the config), a finished run from its geometry file; where neither is known, the card has no center and the log says so.

The transit viewer is given gzip copies of the run's network and schedule, whatever their compression: `analysis/cablecar/output_network.xml.gz` and `output_transitSchedule.xml.gz`. The source of SimWrapper v4.8.2 reads `.xml`, `.xml.gz` and `.xml.zst` files, so the copies are not strictly needed; they stay until the viewer has run in a browser. The viewer takes the first rule of `customRouteTypes` that matches a route, and a list of rules replaces its own, so the card has a rule for the cable car (cyan) and a last rule, `Other pt` (grey, any id): without it every other line would be grey and missing from the legend.

Status: the views X/Y/time, transit viewer and flow map were desk-checked against the source of SimWrapper v4.8.2 on 2026-10-31 (the keys they read, the formats of their files, what they draw). A check in a browser is still pending. The flow map takes its locations through the card-level keys `boundaries` and `boundariesJoinCol`, which a comment in its source marks as deprecated in favour of the metrics entries; the plugin has no other way to read a geojson of locations, and the Java class of the view has no field for them, so the card is a `GenericViz`.

## The animation file

`CablecarVehicleAnimationWriter` writes `cablecar_vehicles.json.gz` (gzipped JSON), one cabin run per trip, in the same iterations as the trajectories (`ITERS/it.N/N.cablecar_vehicles.json.gz`), unless `cablecar.writeVehicleAnimation` is off. It uses the geometry and the times of `CablecarTrajectoryExporter` (arrival and departure at the stations, every vertex of a section at the time that is proportional to its arc length), so both files show the same runs. The occupancy is that of the `cablecarStopVisitClosed` event of the visit, companions included.

### The format of SimWrapper's vehicle animation

SimWrapper's `vehicles` view (the DRT vehicle animation; `org.matsim.simwrapper.viz.Vehicles`, type `vehicles`) takes one file, named in the option `drtTrips`. Its other options are `projection`, `center` (`[lon, lat]`), `zoom`, `mapIsIndependent` and `leftside`. The file is JSON, or gzipped JSON, with two top-level arrays:

```json
{
  "trips": [
    { "id": "vehicle id",
      "path": [[lon, lat], [lon, lat], ...],
      "timestamps": [seconds, seconds, ...],
      "passengers": [0, 2, 3, ...],
      "vendor": 0 }
  ],
  "drtRequests": [ [time, fromLon, fromLat, toLon, toLat, vehicleId, dropoffTime], ... ]
}
```

- `trips`: one entry per vehicle. `path`, `timestamps` and `passengers` have one entry per point. The coordinates are WGS84 longitude and latitude, with no altitude. The vehicle is drawn between two points with a linear interpolation in time.
- `passengers[i]` is the load of the vehicle on the segment from point `i` to point `i + 1`. The viewer colours the vehicle by it and knows the colours 0 to 4 only (grey, green, yellow, orange, red); a larger value has no colour. A segment whose two points are equal (a stop) is drawn as empty.
- `drtRequests`: the passenger requests, which the view shows as points. The array must exist; it may be empty.
- matsim-libs has only the view class (`Vehicles`) and uses it in its tests with a file name; it has no writer of the file. The format is that of the Python script named in the sources, which is the only producer found.

Sources, read on 2026-10-30:

- Option list of the view: https://docs.simwrapper.app/docs/matsim-drt-animation (repository file `docs/docs/matsim-drt-animation.md` of https://github.com/simwrapper/simwrapper)
- Loading and parsing (`loadFiles`, `parseVehicles`, `parseRouteTraces`): https://github.com/simwrapper/simwrapper/blob/master/src/plugins/vehicle-animation/VehicleAnimation.vue
- Colours by `passengers` (0 to 4): https://github.com/simwrapper/simwrapper/blob/master/src/plugins/vehicle-animation/DeckMapComponent.vue
- The script that writes the file, with the meaning of `trips` and `drtRequests`: https://github.com/simwrapper/simwrapper/blob/master/scripts/parse-drt-link-events.py
- The Java class of the dashboard view, with its options: https://github.com/matsim-org/matsim-libs/blob/2026.0/contribs/simwrapper/src/main/java/org/matsim/simwrapper/viz/Vehicles.java

### Decision: the Live tab uses the `vehicles` view

The viewer reads the file gzipped: for a name that does not end in `json`, `VehicleAnimation.vue` loads the file as a blob and gunzips it (`loadFiles`), and the documentation's example names `drt-vehicles.json.gz`. A cabin run is a path with timestamps, and the load is the `passengers` value. The Live tab therefore shows `cablecar_vehicles.json.gz` in a `Vehicles` view, and does not link the kepler.gl file (design section 13.3). What the file does with the three limits of the format:

- **Colours.** The viewer colours a moving cabin in its icon layer by `passengers`, with three colours only: 1 green, 2 yellow, 3 red; every other value gets its default green, and the colours of its legend (0 grey to 4 dark red) are those of the route traces, not of the cabins (`icon-layer.glsl.vert` in `src/layers/moving-icons`). `passengers` is therefore a colour code, not a number of persons: 2 (yellow) for an empty cabin, so that empty runs stand out, 1 (green) for a load up to half the capacity, 3 (red) above. The dashboard's description of the view says so. The persons on board stay in the extra field `occupancy`, with the same indexing as `passengers`.
- **Extra fields.** `occupancy`, `capacity`, `line`, `route` and `complete` per trip are not part of the format. The viewer ignores them.
- **Stops.** A cabin standing in a station is drawn grey, whatever its load, because the viewer greys out segments without movement. Only the segments between the stations show the load.

The animation has no altitude and no tower geometry; the kepler.gl file stays the way to see the heights (see [Visualization](visualization.md)).
