# Visualization

[← Documentation index](README.md)

The alignment, towers and heights of a cable car line are exported as GeoJSON, and every cabin run as a trajectory for animation. Both exports are for display only. This page also shows how to load the files in kepler.gl and QGIS and how to regenerate the figures of this documentation.

![The cable car line on the Sioux Falls network](img/siouxfalls-line.png)

*The line of the Sioux Falls study on the Sioux Falls network.*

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

The diagram draws the cabin runs of the evening peak from the trajectories file of iteration 100 of a run of the Sioux Falls study, each as a line over time and position along the line. The occupancy comes from the `cablecarStopVisitClosed` events.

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

The other figures are illustrations of the Sioux Falls study ([TUBS-IVS/matsim-siouxfalls-cablecar](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar)). They are drawn by the `scripts/figures/make_figures.py` of the study from its runs, and the PNG files in `docs/img/` are copies. To redraw one, run the script of the study on a run of the study.

| Figure | Drawn by | Shown on |
|---|---|---|
| `architecture.png` | This repository, `make_figures.py` | The [README](../README.md) and the [documentation index](README.md) |
| `sharing-rule.png` | This repository, `make_figures.py` | [Model](model.md#sharing-rule) |
| `los-scales.png` | This repository, `make_figures.py` | [Analysis](analysis.md#flesser-level-of-service) |
| `siouxfalls-line.png` | The study, from its scenario | This page |
| `siouxfalls-why-here.png`, `siouxfalls-travel-times.png`, `siouxfalls-transfers.png` | The study, from its scenario and run | Not shown here; the study's pages use them |
| `space-time.png` | The study, from a run | This page |
| `station-visit.png` | The study, from a run | The [README](../README.md) and [Model](model.md#timeline-of-a-cabin-visit) |
| `los-overview.png`, `arrivals-capacity.png` | The study, from a run | [Analysis](analysis.md#reading-the-results-sioux-falls-study) |
| `ridership-iterations.png` | The study, from a run | Not shown here |
| `queue-day.png`, `waits-by-minute.png`, `wait-heatmap.png` | The study, from a run | Drawn, but not shown: the study's run has no queues to speak of |
| `stop-chart-siouxfalls-stress.png` | The study, from a stress run | [Analysis](analysis.md#the-stop-chart) |

The scripts that compare samples against the 100 % run (`samples.py`) and that tabulate cable car runs against a base run (`v2runs.py`) live in the study as well.

### Tests of the scripts

The tests of the figure and calibration scripts need the `pytest` line of `requirements.txt`: `python -m pytest scripts/figures scripts/calibration`. CI runs them with Python 3.13 on every push and pull request.
