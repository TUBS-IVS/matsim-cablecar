# Dashboard

[← Documentation index](README.md)

This page describes the SimWrapper dashboard of matsim-cablecar and the cabin animation file it uses. The dashboard is a separate Maven module, `simwrapper/`. Its seven tabs exist and are still empty; they are filled one by one.

## The module

`simwrapper/` is a Maven project of its own, `org.matsim.contrib:cablecar-simwrapper`, with the version of the contrib. It depends on `org.matsim.contrib:cablecar` and `org.matsim.contrib:simwrapper:2026.0`. The contrib itself does not depend on SimWrapper, so a run without a dashboard does not pull in matsim-application, emissions, noise, freight or tablesaw.

Build the contrib first, then the module:

```
./mvnw install
./mvnw -f simwrapper/pom.xml verify
```

Release step: `simwrapper/pom.xml` repeats the version of the contrib's `pom.xml` as a literal, and the module is not built by `release.yml`. When the version in `pom.xml` changes, change it in `simwrapper/pom.xml` in the same commit; `CablecarDashboardTest.theModuleHasTheVersionOfTheContrib` fails otherwise. The contrib's test jar is built for the module's tests and left out of a release (profile `release`).

The module needs the contrib's test classes in its own tests (the grid example); `./mvnw install` therefore also installs the contrib's `test-jar`.

| Class | Job |
|---|---|
| `CablecarDashboard` | The dashboard. `configure(Header, Layout, SimWrapperConfigGroup)` creates the tabs Overview, Live, Stations, Riders, Operation & costs, Convergence and Setup. |
| `CablecarDashboardProvider` | A `DashboardProvider`, registered in `META-INF/services/org.matsim.simwrapper.DashboardProvider`. A run with `SimWrapperModule` gets the dashboard if its config has the `cablecar` group with a `cablecarFile`. |
| `CablecarDashboardCli` | Writes the dashboard of a finished run. |

### Writing the dashboard of a finished run

```
java -cp <classpath> org.matsim.contrib.cablecar.simwrapper.CablecarDashboardCli --run <run dir> [--out <dir>]
```

The command writes `dashboard-cablecar.yaml` into `--out`, by default into the run directory, where SimWrapper shows it beside the run's other files.

If the run has no cable car analysis files, because it is a run of v1 or `cablecar.analysis` was off, the command first runs `CablecarReanalysis` over every iteration that has an events file `ITERS/it.N/N.events.xml[.gz|.zst]`. The files go to `<run dir>/cablecar-reanalysis`, and the dashboard reads them from there. A run counts as having analysis files only if it has the over-iteration `cablecar_stats.csv` and, in one iteration, both the station file and the animation file `cablecar_vehicles.json.gz`; a run from before the animation file existed is re-analysed too. A run that has neither analysis files nor events files is an error.

The tabs are empty for now. Task 35 fills them, tab by tab; the module's test then checks for each tab that has rows that its views name at least one data file, and that every named file exists.

## The animation file

`CablecarVehicleAnimationWriter` writes `cablecar_vehicles.json.gz` (gzipped JSON), one cabin run per trip, in the same iterations as the trajectories (`ITERS/it.N/N.cablecar_vehicles.json.gz`). It uses the geometry and the times of `CablecarTrajectoryExporter` (arrival and departure at the stations, every vertex of a section at the time that is proportional to its arc length), so both files show the same runs. The occupancy is that of the `cablecarStopVisitClosed` event of the visit, companions included.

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

- **Colours.** The viewer knows the load classes 0 to 4 only. A cabin holds more than four persons, so `passengers` is the load class of the cabin: 0 for an empty cabin, and 1, 2, 3 or 4 for a load up to 25, 50, 75 and 100 % of its capacity. The persons on board stay in the extra field `occupancy`, with the same indexing as `passengers`.
- **Extra fields.** `occupancy`, `capacity`, `line`, `route` and `complete` per trip are not part of the format. The viewer ignores them.
- **Stops.** A cabin standing in a station is drawn grey, whatever its load, because the viewer greys out segments without movement. Only the segments between the stations show the load.

The animation has no altitude and no tower geometry; the kepler.gl file stays the way to see the heights (see [Visualization](visualization.md)).
