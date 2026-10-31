# Visualization

[← Documentation index](README.md)

The alignment, towers and heights of a cable car line are exported as GeoJSON, and every cabin run as a trajectory for animation. Both exports are for display only. This page also shows how to load the files in kepler.gl and QGIS and how to regenerate the figures of this documentation.

![The cable car line on the Sioux Falls network](img/siouxfalls-line.png)

*The line of the Sioux Falls example on the Sioux Falls network.*

## Geometry

Geometry is for display only and never changes operations: the same specification with and without `<geometry>` gives identical events, routes and scores (T19). With `writeGeometry` on, the run writes `cablecar_geometry.geojson` to the output directory at startup, a GeoJSON `FeatureCollection` in WGS84 with three layers:

| Layer | Geometry | Properties |
|---|---|---|
| `station` | `Point` | `id`, `name` |
| `alignment` | one `LineString` per section | `line`, `section`, `from`, `to`, `schematic`, `distanceMeters` (the operational distance), `geometricLength` (the 2-D arc length of the drawn line) |
| `tower` | `Point`, deduplicated by coordinate and height across all sections and lines | `section`, `heightAboveGround` |

Every feature also has the property `layer` with the name of its layer, so the three layers can be told apart in one file.

A section without `<geometry>` is a straight line between its stations and has `schematic=true`; no towers are invented. A section may be run in reverse by the opposite route (`CablecarGeometry.of(spec, section, true)`). Heights are never invented: a coordinate of an alignment carries z only if every vertex of the section, the stations included, has one; a tower carries z if its vertex has one. Missing heights stay missing. How to write the geometry in `cablecar.xml` is in [Configuration](configuration.md#geometry-towers-and-the-geo-anchor).

The coordinates are transformed with the `geoAnchor` of `cablecar.xml` if there is one, otherwise with `TransformationFactory` from `global.coordinateSystem`. The anchor is the longitude and latitude of the coordinate origin, and the display transform is equirectangular with R = 6 371 000 m: `lat = lat0 + y / R` and `lon = lon0 + x / (R cos lat0)`, in degrees. Use it for fictional CRSs such as `Atlantis`. If neither works and the geometry or analysis files are written, the validator reports `GEO_TRANSFORM`; fix it by adding a `geoAnchor` or by switching the outputs off (`writeGeometry=false`, `writeAnalysisInterval=0`).

## Cabin trajectories

In the same iterations that write the analysis files, `CablecarVehicleAnimationWriter` also writes `N.cablecar_vehicles.json.gz` for the SimWrapper dashboard (see [Dashboard](dashboard.md)). `CablecarTrajectoryExporter` writes `ITERS/it.N/N.cablecar_trajectories.json`, a GeoJSON `FeatureCollection` in the kepler.gl trip format. It uses the same WGS84 transform as the geometry export (`geoAnchor`, else `global.coordinateSystem`). Each cabin run is one `Feature` with a `LineString` of `[lon, lat, altitude, time]` points; the time is in seconds of the simulation day.

- At each stop, the station appears twice: at the arrival time and at the departure time (the dwell).
- Between two stops, every vertex of the section appears at the time `dep_i + (arr_{i+1} - dep_i) * s / length`, where `s` is the arc length along the section; a route against the direction of a section runs it reversed.
- The altitude is the interpolated height of the alignment. kepler.gl needs four values per point, so an unknown height is written as 0 and the feature has `heightsKnown=false`; it is `true` only if every section of the run has heights.
- The properties are `vehicle`, `line`, `route`, `complete` and `heightsKnown`. A run whose last event is a departure without a following arrival ends at that departure and has `complete=false`.

The trajectories come from the vehicle arrival and departure events and are for display only.

![Space-time diagram of all cabins in the evening peak, brightness by occupancy](img/space-time.png)

*Space-time diagram of all cabins in the evening peak. The brightness of a cabin shows its occupancy.*

The diagram draws the cabin runs of the evening peak from the trajectories file of iteration 100 of the Sioux Falls example, each as a line over time and position along the line. The occupancy comes from the `cablecarStopVisitClosed` events.

## Loading the files

### kepler.gl

1. Open kepler.gl in a browser, for example the demo at <https://kepler.gl/demo>, and drag a file onto the page.
2. Load `cablecar_geometry.geojson`. kepler.gl draws the stations, the alignments and the towers from the one file. Color by the property `layer` to tell them apart.
3. Load `ITERS/it.N/N.cablecar_trajectories.json`. The file is in the kepler.gl trip format, so kepler.gl offers it as a layer of the type Trip. If it picks another type, change the layer type to Trip.
4. Use the time control of kepler.gl to play the animation. The fourth value of every point is the time in seconds of the simulation day.

### QGIS

1. Add `cablecar_geometry.geojson` as a vector layer (Layer > Add Layer > Add Vector Layer). The coordinates are WGS84 (EPSG:4326).
2. The file mixes points and lines. If QGIS offers sublayers by geometry type, add the points for the stations and towers and the lines for the alignments.
3. Style the layers by the property `layer`, for example with a categorized style.
4. Add `ITERS/it.N/N.cablecar_trajectories.json` in the same way. It is a line layer with one feature per cabin run and the properties `vehicle`, `line`, `route`, `complete` and `heightsKnown`. For the animation of the cabins use kepler.gl.

## Regenerating the figures

The figures of this documentation are drawn by a script from a run of the Sioux Falls example:

```powershell
pip install -r scripts/figures/requirements.txt
python scripts/figures/make_figures.py --run output/siouxfalls-example --iteration 100
```

The script writes the PNG files to `docs/img/`. It needs Python 3.11 or later and the packages that `scripts/figures/requirements.txt` lists, among them `matplotlib`, `numpy`, `pandas` and `zstandard`. `python scripts/figures/make_figures.py --help` lists the options; `--only NAME` draws one figure.

The line is not written into the script. Stations, routes, distances and operating hours come from the `cablecar.xml` of the run: `--spec PATH`, by default a copy named `cablecar.xml` in the run directory if there is one, otherwise the file in `--scenario`. Copy the spec into the run directory when you keep a run, so that its figures can be redrawn after the scenario has changed. The station and minute that the single-station figures show are the ones with the longest queue in the analysis files; the texts of the figures are computed from the run.

The run must have written the events (`output_events.xml.zst`, which for the last iteration holds the same events as `ITERS/it.100/100.events.xml.zst`, the file the script reads) and the analysis files of that iteration, including the cabin trajectories. The Sioux Falls runner writes events every 50 iterations and the analysis files in iterations 0, 10, 20 and so on up to 100, so `--iteration 100` works for the command in [Getting started](getting-started.md#sioux-falls-example). Rerun the example first if you have no output.

| Figure | Shown on |
|---|---|
| `siouxfalls-line.png` | This page and the [Sioux Falls example](siouxfalls-cablecar-first-line.md#the-line-a-west-tangent) |
| `siouxfalls-why-here.png`, `siouxfalls-travel-times.png`, `siouxfalls-transfers.png` | The [Sioux Falls example](siouxfalls-cablecar-first-line.md#why-here); the first two need only the scenario, the third reads `output_legs` of the run |
| `space-time.png` | This page and the [Sioux Falls example](siouxfalls-cablecar-first-line.md#results-of-the-last-iteration-100) |
| `station-visit.png` | [Model](model.md#timeline-of-a-cabin-visit) |
| `sharing-rule.png` | [Model](model.md#sharing-rule) |
| `los-scales.png` | [Analysis](analysis.md#flesser-level-of-service) |
| `los-overview.png`, `arrivals-capacity.png` | [Analysis](analysis.md#reading-the-results-sioux-falls-example) and the [Sioux Falls example](siouxfalls-cablecar-first-line.md#results-of-the-last-iteration-100) |
| `ridership-iterations.png` | [Sioux Falls example](siouxfalls-cablecar-first-line.md#setup-and-command) |
| `queue-day.png`, `waits-by-minute.png`, `wait-heatmap.png` | Drawn, but not shown: the example run has no queues to speak of |

### Sample fidelity figures

`scripts/figures/samples.py` compares a run made with `--sample 0.1` with the 100 % run of the same line and seed, station by station (see [Samples](samples.md)):

```bash
python -I scripts/figures/samples.py output/6seat-100 output/6seat-10 docs/img/ > samples-tables.md
```

It writes `samples_boardings.png`, `samples_queue.png`, `samples_waits.png`, `samples_los.png` and `samples_occupancy.png` to the directory and prints one markdown table per metric group to stdout. The tables are plain ASCII, so every shell shows the same text; the notes about the runs go to stderr. The redirect above gives an ASCII file in bash and cmd. Windows PowerShell 5.1 writes UTF-16 with `>`, so there pipe into `Out-File -Encoding ascii samples-tables.md` instead. Both runs need the analysis files and the events of the iteration that is compared: the last one that both runs analysed, or the one given with `--iteration N`. The script checks every number against the `cablecar_stations.csv` of its run and stops if one differs.

### Tables of the v2 runs

`scripts/figures/v2runs.py` compares cable car runs with a run of the same scenario without a cable car, the base (made with `--no-cablecar`), at the last iteration of the runs:

```bash
python -I scripts/figures/v2runs.py --base output/base output/cablecar output/6seat output/mdg > v2-tables.md
```

For every cable car run, in the order of the command line, it prints seven markdown tables:

- the mode shares against the base, with the difference in percentage points;
- the rides, passenger-km, transfer share and share of the pt trips of the line;
- the mode before of its trips;
- the waits, the LOS shares and the maximum number of people outside the waiting area, per station and direction;
- the cost per day of the cable car with its unsourced share, and its energy per passenger-km;
- the costs of the other pt lines against the base;
- the fare revenue.

The docstring of the script says which file and column every number comes from, and the numbers are read by column name, so new columns at the end of a file change nothing. Rides, boardings and waits are persons: below 100 % the analysis files already count the companions, and the script weights nothing. The maximum outside reads `n/a` where the run's own `output_cablecar.xml` gives a stop no `waitingAreaCapacity`, because the analysis writes 0 both for nobody outside and for no limit.

The tables are plain ASCII, so every shell shows the same text. The notes about the runs go to stderr: the label of every run and where it comes from (the run id, else the name of its cable car file, else its directory), and a difference in seed, sample size or cost parameters (`output_cablecar-costs.xml`), under which the costs of the buses are not comparable. The redirect above gives an ASCII file in bash and cmd. Windows PowerShell 5.1 writes UTF-16 with `>`, so there pipe into `Out-File -Encoding ascii v2-tables.md` instead.

All runs need the analysis files of the iteration that is compared: the last one with a `cablecar_costs.csv` in every run, or the one given with `--iteration N`. The base needs its `cablecar_costs.csv` too, which a run writes with the cost model of v2, also without a cable car. A base from before the cost model has none, and the script stops with a message.

### Tests of the scripts

The tests of the figure and calibration scripts need the `pytest` line of `requirements.txt`: `python -m pytest scripts/figures scripts/calibration`. CI runs them with Python 3.13 on every push and pull request.
