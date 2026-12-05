# Visualization

[← Documentation index](README.md)

The alignment, towers and heights of a cable car line are exported as GeoJSON, and every cabin run as a trajectory for animation. Both exports are for display only. This page also shows how to load the files in kepler.gl and QGIS and how to regenerate the figures of this documentation.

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

## Replay a Grid run offline

From a local checkout, open `docs/grid-replay.html` in your browser. In PowerShell, run
`Invoke-Item docs/grid-replay.html`; on macOS run `open docs/grid-replay.html`; on Linux run
`xdg-open docs/grid-replay.html`. The replay uses the local file directly.

Choose the exported vehicle animation file, for example
`output/grid/run/ITERS/it.0/0.cablecar_vehicles.json.gz` after the [default Grid run](tutorial.md#first-run).
Use the slider to scrub or the Play button to move through the exported cabin positions at 60× simulation time.
Occupied cabins are cyan. The background follows the exported alignment without a geographic basemap. Choose an
animation file from the iteration you want to explore. The replay runs in the browser without network access.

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

The contrib draws the figures that need no simulation run: `architecture`, `sharing-rule` and `los-scales`. They come from constants in the script.

```powershell
pip install -r scripts/figures/requirements.txt
python scripts/figures/make_figures.py [--out docs/img] [--only architecture,sharing-rule,los-scales]
```

The script writes the PNG files to `docs/img/`. It needs Python 3.11 or later and the packages that `scripts/figures/requirements.txt` lists: `matplotlib`, `numpy`, `scipy`, `pillow` and `pytest`. `python scripts/figures/make_figures.py --help` lists the options. `scripts/figures/hero.py` draws `docs/img/hero.svg`, the banner of the README.

The feeder-queue figure reads the checked-in minute counts and four points from the published curve. Regenerate it with `python scripts/figures/feeder_queue.py`. The example also includes the network, queue profiles, waiting times and areas. [Feeder queues example](../scenarios/flesser-bus-mdg/README.md)

To regenerate the four-system queue replay, run `python scripts/figures/feeder_queue_replay.py`. Each frame uses the end and maximum queue counts from the same simulated minute in all four regular-bus runs. [Minute counts](../scenarios/flesser-bus-mdg/results/minutes.csv)

Run `python scripts/figures/boarding_study.py` from the repository root to regenerate the three boarding figures. The queue traces use the same feeder arrivals and seed for all four rules. The white line shows capacity-only FIFO. The label in each panel gives the first time its queue returns to zero after that feeder arrives. The sensitivity figures use run-level percentiles, the additional metro runs, the variance decomposition and five-seed summaries of cabin loads and confirmed deferrals. [Queue traces](../scenarios/flesser-bus-mdg/results/feeder-benchmark/pulses.csv) · [Sensitivity data and figure atlas](../scenarios/flesser-bus-mdg/results/sensitivity)

| Figure | Drawn by | Shown on |
|---|---|---|
| `architecture.png` | This repository, `make_figures.py` | The [README](../README.md) and the [documentation index](README.md) |
| `feeder-queue.png` | This repository, `feeder_queue.py`, from the regular-bus example | The [README](../README.md) |
| `boarding-queues.png` | `boarding_study.py`, from the bus, BRT and metro event traces with a capacity-only FIFO control | [Boarding rules](../README.md#how-full-will-the-next-cabin-be) |
| `valisera-queue-pressure.png` | Run `python scripts/figures/valisera_queue_pressure.py` from the repository root to regenerate both panels and print the table. The calculation uses an isolated cabin and the peak occupancy range reported for Valisera I. | [Choosing the queue pressure coefficient](../README.md#choosing-the-queue-pressure-coefficient) |
| `boarding-sensitivity.png` | `boarding_study.py`, from the pressure sweep, FIFO wait reference and stochastic variance shares | [Sensitivity](../README.md#how-sensitive-are-the-results) |
| `boarding-occupancy.png` | `boarding_study.py`, from the original three pressure settings and the [four higher settings](../scenarios/flesser-bus-mdg/results/sensitivity/pressure-limit.csv) through saturation, with [capacity-only FIFO controls](../scenarios/flesser-bus-mdg/results/sensitivity/fifo-reference.csv) | [Sensitivity](../README.md#how-sensitive-are-the-results) |
| `grouping-hour.png` | `grouping_hour.py`, from the packaged BRT run at Valley | [One hour at Valley](../README.md#one-hour-at-valley) |
| `sharing-rule.png` | This repository, `make_figures.py` | [Model](model.md#sharing-rule) |
| `los-scales.png` | This repository, `make_figures.py` | [Analysis](analysis.md#flesser-level-of-service) |

### One hour at Valley

After running the [packaged grouping example](../README.md#run-the-grouping-example), run `python scripts/figures/grouping_hour.py output/grouping-brt`. The two panels show the same run over the hour starting at 07:30 (up to 08:30 exclusive) and the first 72 seconds. Feeder arrival times come from the iteration's feeder arrivals CSV. Queue entries and virtual boarding starts come from its passenger CSV. The queue is drawn after all starts at a given instant. At each successful start the script reconstructs the stochastic pressure term βQ/C from the people waiting behind that passenger just before boarding. FIFO order resolves simultaneous starts. Only successful starts receive a pressure dot. Each cabin load comes from the stop-closure event and is placed at the vehicle's actual departure time. Empty departures appear at zero.

### Regenerating the Grid figure

Run the [default Grid profile](tutorial.md#first-run) and install the figure requirements above. From the
repository root, point the figure script at the directory containing the run's `input/` and `run/` folders.

```sh
python scripts/figures/grid_overview.py output/grid
```

The map draws the network links and transit routes from `input/network.xml` and `input/transitSchedule.xml`, with
the stations and alignment from `run/output_cablecar.xml`. Its scale uses Grid metres. The diamond marks the
support on section AB. The chart uses `servicesStarted` for Valley (station A) in direction AC from
`run/ITERS/it.0/0.cablecar_queue_per_minute.csv`. It counts the start of boarding service for each passenger in
each minute. The [cable car OD file](analysis.md) records the passengers' boarding and alighting stations.
