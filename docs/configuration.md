# Configuration

[← Documentation index](README.md)

The `cablecar` config group has twelve parameters and the parameter sets `fare`, `evaluation` and `dashboard`. The other config groups stay in charge of the simulation, and a validator checks that they allow a cable car. The cable cars themselves are described in a separate file, `cablecar.xml`, whose format, validation codes, service time profiles and sharing rule element are on this page.

## Config group `cablecar`

| Parameter | Type and default | Meaning |
|---|---|---|
| `cablecarFile` | string, required for `CablecarSupplyBuilder.addCablecars` | Path to `cablecar.xml`, relative to the config file. A run without a cable car (only the fare) needs none. |
| `writeAnalysisInterval` | int >= 0, 1 | Write the per-iteration analysis files and charts in the first and last iteration and every n-th iteration. 0 switches them off. The over-iteration files (`cablecar_stats.csv` and others) are written in every iteration. Operation and events are not affected. |
| `writeGeometry` | boolean, true | Write the geometry once at startup. A section with one point after removing repeated points is left out, with a warning, because a LineString needs two. |
| `analysis` | boolean, true | Switch the cable car analysis on or off. Off binds no analysis handler, listener or file, including the KPI files (the over-iteration files and the per-iteration files and charts). The geometry is still written if `writeGeometry` is on. Operation and events are not affected. Calibration runs switch it off. |
| `raptorOccupancyFix` | boolean, true | Install the local workaround for matsim-org/matsim-libs#5236. It acts only if `swissRailRaptor.useCapacityConstraints` is on, so with the default (capacity learning off) it changes nothing. Set it to false to test whether MATSim contains the fix; see [Known limitations](limitations.md#capacity-learning). |
| `outsideWaitingUtilsPerHour` | double, 0 | Utility per hour of waiting outside a full waiting area. A disutility is negative, for example -1. Each walk-in throws a `PersonScoreEvent` of kind `cablecarOutsideWaiting` with this rate times the hours outside. One value for all stations; 0 switches it off. Must be finite: the config check refuses NaN or an infinite value. See [Model](model.md#waiting-area-limit). |
| `sampleSize` | double in [0.001, 1], 1 | The population sample *f*; at least 0.001, which brings 999 companions per agent. Below 1, every agent who joins a cable car queue brings 1/*f* − 1 companions, who queue, take seats, ride and alight like persons but are not MATSim agents. Set it to `qsim.flowCapacityFactor`; the validator warns if they differ. Not supported with capacity learning. See [Model](model.md#samples-below-100-). |
| `costsFile` | string, none | Path to a cost parameter file, relative to the config file. It replaces the shipped defaults (`cablecar-costs.xml`) key by key; see [Costs](costs.md). A problem in it has the code `COSTS`. |
| `autoAreaPerPersonSquareMeters` | double > 0, 0.3 | Square meters per waiting person that resolve `waitingAreaCapacity="auto"` of the cable car file: the capacity is floor(`waitingAreaSquareMeters` / this). The default is Flesser's LOS D bound. It is a supply rule, applied when the cable car file is expanded; `output_cablecar.xml` holds the resulting number. See [Stop attributes](#stop-attributes). |
| `writePassengerFile` | boolean, true | Write `cablecar_passengers.csv.gz` in the iterations that write the analysis files. The wait bins of `cablecar_waits.csv` do not need it. |
| `writeTrajectories` | boolean, true | Write the cabin trajectories, `cablecar_trajectories.json`, in the iterations that write the analysis files. |
| `writeVehicleAnimation` | boolean, true | Write the cabin animation, `cablecar_vehicles.json.gz`, in the iterations that write the analysis files. With it off the dashboard shows a text block in place of the cabin animation; see [Dashboard](dashboard.md). |

In a config file the group looks like this (`costsFile` is optional; `my-costs.xml` stands for your own file, not for the shipped defaults, which need no entry):

```xml
<module name="cablecar">
	<param name="cablecarFile" value="cablecar.xml" />
	<param name="writeAnalysisInterval" value="10" />
	<param name="writeGeometry" value="true" />
	<param name="analysis" value="true" />
	<param name="raptorOccupancyFix" value="true" />
	<param name="outsideWaitingUtilsPerHour" value="0.0" />
	<param name="sampleSize" value="1.0" />
	<!-- optional: your own cost file, which replaces the shipped defaults key by key -->
	<param name="costsFile" value="my-costs.xml" />
	<param name="autoAreaPerPersonSquareMeters" value="0.3" />
	<param name="writePassengerFile" value="true" />
	<param name="writeTrajectories" value="true" />
	<param name="writeVehicleAnimation" value="true" />
</module>
```

The config check rejects a negative `writeAnalysisInterval`; `addCablecars` fails with `cablecar.cablecarFile is required` if the file is missing. The cabin trajectories are written in the same iterations as the per-iteration analysis files.

The settings of the analysis itself are in the parameter set `evaluation`, below. The KPI files and charts also use three settings of other groups: `controller.createGraphsInterval` decides in which iterations the charts are drawn (0 switches them off), `global.defaultDelimiter` is the separator of every CSV file, and `controller.firstIteration` is the baseline of the mode before in `cablecar_mode_shift.csv`, unless `evaluation.modeShiftBaselineTrips` names the trips of a reference run. The last iteration is the one the controller reports as last, so a run that a termination criterion ends early still writes its last iteration. The files and charts are in [Analysis](analysis.md).

## Parameter set `evaluation`

The parameter set `evaluation` of the `cablecar` group holds the settings of the cable car analysis. Its defaults are the values the analysis had before they could be set, so a config without the set writes the same files as before. The group always has the set: `output_config.xml` lists it with the values used, and the reanalysis, the dashboard and the figure scripts read them from there. Every value is checked by the config check (`Config.checkConsistency`, which the controller runs before the run starts), and a wrong one stops with a message that names the parameter. A list that is not comma-separated numbers is refused when it is read.

| Parameter | Type and default | Meaning |
|---|---|---|
| `waitBoundsMinutes` | 5 numbers > 0, strictly ascending, comma-separated; `5,10,15,20,30` | The waits in minutes at which Flesser's waiting time grades B, C, D, E and F begin: a wait below the first is A. They grade the waits (`losA` … `losF`, the `los` column of the passengers file) and give the LOS markers of the wait charts and the dashboard. |
| `areaBoundsSquareMeters` | 5 numbers > 0, strictly descending, comma-separated; `1.2,0.9,0.7,0.3,0.2` | The square meters per waiting person down to which the area grades A, B, C, D and E reach; below the last is F. The fourth, the LOS D bound, also gives `requiredArea` (bound × `maxWaiting`) and the LOS D/E marker of the queue charts. |
| `peakWindowMinutes` | int > 0, 60 | Length of the peak window of a station, the window with the most queue entries: `peakHourStart`, `peakLos*`, `queueAtPeakHourEnd` and `drainMinutesAfterPeakHour`. The columns keep their names. |
| `binMinutes` | int that divides 60, 15 | Width of the bins of `cablecar_boardings.csv` and `cablecar_waits.csv`, of their day charts and of the dashboard's wait chart. |
| `modeShiftBaselineTrips` | string, none | Path, relative to the config file, to the `output_trips.csv.gz` of a reference run, for example the same scenario without the cable car. The mode before of a cable car trip is then the `main_mode` of the row with the same `person` and `trip_number`. None: the trips of the first iteration of the run. See [Analysis](analysis.md#definitions) for both cases. |

```xml
<module name="cablecar">
	<parameterset type="evaluation">
		<param name="waitBoundsMinutes" value="5,10,15,20,30" />
		<param name="areaBoundsSquareMeters" value="1.2,0.9,0.7,0.3,0.2" />
		<param name="peakWindowMinutes" value="60" />
		<param name="binMinutes" value="15" />
		<!-- optional: the trips of a reference run as the baseline of the mode before -->
		<param name="modeShiftBaselineTrips" value="../base-run/output_trips.csv.gz" />
	</parameterset>
</module>
```

On the command line of `RunCablecarSiouxFalls` and `CablecarReanalysis` a parameter of the set is addressed as `--config:cablecar.evaluation[*=*].<param>=<value>`, for example `--config:cablecar.evaluation[*=*].binMinutes=30`; `[*=*]` selects the one set.

The reference trips file is MATSim's `output_trips.csv.gz` (or `.csv`). Its header must have the columns `person`, `trip_number` and `main_mode`; the delimiter (`;`, `,` or a tab) is found from the header. MATSim numbers the trips of a plan from 1 between activities that are not stage activities, as the analysis does. A trip the file lacks, or whose `main_mode` is empty, has the mode before `unknown`. A relative path is resolved against the directory of the config file when the file is read; the config itself is not changed, so `output_config.xml` holds the path as it was given. A URL (`file:/...`) is used as written. The reanalysis resolves a relative path against the run directory, where `output_config.xml` lies, and stops before it writes anything if no file is there; give the file with `--config:cablecar.evaluation[*=*].modeShiftBaselineTrips=<path>`.

## Parameter set `dashboard`

The parameter set `dashboard` of the `cablecar` group holds the settings of the SimWrapper dashboard ([Dashboard](dashboard.md)). It is part of the core group, so the config needs no SimWrapper class; the dashboard module reads it. Like `evaluation` the group always has it, `output_config.xml` lists it with the values used, and the dashboard command of a finished run reads it from there. The defaults are the values the dashboard had before they could be set. Every value is checked by the config check (`Config.checkConsistency`, which the controller runs before the run starts), and a wrong one stops with a message that names the parameter. A list that is not comma-separated numbers is refused when it is read.

| Parameter | Type and default | Meaning |
|---|---|---|
| `enabled` | boolean, true | A run with SimWrapper gets the cable car dashboard if its config has a `cablecarFile` and this is true. The dashboard command of a finished run ignores it. |
| `flowMapZoom` | int 1 to 22, 11 | Zoom of the flow map of the Riders tab; 11 shows a city. |
| `waitingRadiusMeters` | number 5 to 50, 50 | Radius in metres of the dots of the waiting points of the Live tab; 50 is the largest the view accepts. |
| `waitingBreakpoints` | 3 numbers > 0, strictly ascending, comma-separated; `1,5,20` | The numbers of waiting people that separate the four colors of the waiting points: below the first (grey), then up to the second (cyan), the third (violet) and above (magenta). An assumption of the dashboard, not a standard. |
| `cablecarColor` | `#RRGGBB`, `#00E5FF` | Color of the cable car in the pt network view of the Live tab. |
| `otherPtColor` | `#RRGGBB`, `#888888` | Color of the other pt lines in the same view. |

```xml
<module name="cablecar">
	<parameterset type="dashboard">
		<param name="enabled" value="true" />
		<param name="flowMapZoom" value="11" />
		<param name="waitingRadiusMeters" value="50.0" />
		<param name="waitingBreakpoints" value="1,5,20" />
		<param name="cablecarColor" value="#00E5FF" />
		<param name="otherPtColor" value="#888888" />
	</parameterset>
</module>
```

On the command line a parameter is addressed as `--config:cablecar.dashboard[*=*].<param>=<value>`, for example `--config:cablecar.dashboard[*=*].enabled=false`.

## Fixed in the model

Some values are part of the model or of the output format and cannot be set:

- The 20 min benchmark and the 60 min trip condition of Flesser et al. (2024): the 20 min is part of the column name `waitsAtLeast20Min`, and output columns keep their names.
- The percentiles 50 and 95 (the columns `waitMedian` and `waitP95`).
- The minute and clock-hour grids, numerical tolerances, physical constants, file and event names, id prefixes and mode strings; the one-door service channel and the FIFO order of the queue (the model definition); one cable car file per run; one fare per pt trip and the revenue split by passenger-km (design section 9); the currency and price-year rules, capex per km and staffing per technology of the costs ([Costs](costs.md)); the sizes and colours of the PNG charts.
- No standing room in a cabin: the capacity is the total, and the stop service uses it.
- `walkInSeconds` (10 s by default) is set per stop in the cable car file, `outsideWaitingUtilsPerHour` once in the group.

## Pt fare

The parameter set `fare` of the `cablecar` group charges one pt fare per trip, with an optional surcharge for trips with a cable car ride. `CablecarModule` installs it in a run with a cable car, `Cablecar.install` in a run without one; with the fare off (the default: `fare`, `cablecarSurcharge` and the fare of every `fareClass` are 0) it binds nothing and no money event is thrown. Any of them above 0 binds the fare handler, so a general fare of 0 with a class that pays charges that class.

| Parameter | Type and default | Meaning |
|---|---|---|
| `fare` | number >= 0, 0 (off) | Money per pt trip. |
| `cablecarSurcharge` | number >= 0, 0 | Extra money per pt trip with at least one cable car ride. |
| `surchargeInRouting` | boolean, true | Whether the pt router sees the surcharge: it adds the surcharge times `marginalUtilityOfMoney` to the cost of every cable car ride. It uses the global `marginalUtilityOfMoney`; values of single subpopulations are ignored. The cable car surcharge stays out of routing while capacity learning is on, because OccupancyTracker would charge it into the score a second time. |
| `transactionPartner` | string, `pt operator` | Written into the money events. |
| `classAttribute` | string, `age` | The person attribute, a whole number, that selects the `fareClass`. |
| parameter set `fareClass` | none | A fare by age: `minAge` (default 0), `maxAge` (default no limit; both inclusive) and `fare` (default 0). The age is the person attribute that `classAttribute` names, `age` by default. A person without the attribute, or outside all classes, pays `fare`. A class that pays charges its persons also when `fare` is 0. |

```xml
<module name="cablecar">
	<parameterset type="fare">
		<param name="fare" value="1.5" />
		<param name="cablecarSurcharge" value="0.0" />
		<parameterset type="fareClass">
			<param name="minAge" value="65" />
			<param name="maxAge" value="200" />
			<param name="fare" value="0.75" />
		</parameterset>
	</parameterset>
</module>
```

How it charges:

- **One fare per trip.** A trip runs from one real activity to the next; stage activities such as `pt interaction` do not end it. Transfers inside a trip are free, bus to bus and bus to cable car. A trip with transit rides pays at its first boarding, a trip of walk legs only pays nothing, and the transit drivers never pay.
- **Surcharge.** One surcharge per trip with a cable car ride, thrown at the first cable car boarding, however many cable car rides the trip has. It does not depend on the fare class: a person of a free class pays the surcharge too.
- **Money events.** `PersonMoneyEvent` with a negative amount, the purpose `pt fare` or `cablecar surcharge`, the transaction partner, and the reference `trip n` (n counts the person's trips in the iteration from 1). An amount of 0 (a free fare class) throws no event. The score adds `marginalUtilityOfMoney` times the amount.
- **Revenue by line.** `PtFareHandler.revenueByLine()` splits each fare over the rides of the trip by passenger-km: a cable car ride counts the lengths of the network links of its sections, a bus ride the lengths of the links of the transit route between the boarding and the alighting stop's link. The surcharge goes to the cable car line. A ride still on board at the time of asking counts up to the last facility its vehicle arrived at. A trip without any passenger-km splits equally; the log counts these trips.

The config check refuses a negative fare, surcharge or class fare, a class with `minAge` above `maxAge`, two classes whose ages overlap and a blank `classAttribute`, with a message that names the parameter. With the surcharge in routing and capacity learning on, the validator gives a warning with the code `FARE`, not a problem: The cable car surcharge stays out of routing while capacity learning is on, because OccupancyTracker would charge it into the score a second time. The money event stays, so the revenue is unchanged. The warning is logged once per run, when `CablecarSupplyBuilder.addCablecars` builds the supply.

## Required settings

The existing groups stay in charge, and the cable car module never changes them silently. `CablecarSupplyBuilder.addCablecars(scenario)` validates them together with `cablecar.xml` and throws a `CablecarValidationException` that lists every problem as `CODE at location: message`. Nothing is added to the scenario then. Call it before you create the `Controler`. The config must have:

| Setting | Code |
|---|---|
| `SBBPt` registered and `cablecar` in `SBBPt.deterministicServiceModes` | `NOT_DETERMINISTIC` |
| `cablecar` not in `transit.transitModes` | `PASSENGER_MODE` |
| `cablecar` not in `qsim.mainModes` | `MAIN_MODE` |
| `qsim.timeStepSize` = 1 | `TIME_STEP` |
| `controller.mobsim` = `qsim` (no DSim, no Hermes) | `MOBSIM` |
| `qsim.numberOfThreads` = 1 | `THREADS` |
| `cablecar.sampleSize` 1 while `swissRailRaptor.useCapacityConstraints` is on; a `cablecar.sampleSize` other than `qsim.flowCapacityFactor` is only a warning | `SAMPLE_SIZE` |
| `transit.useTransit` and `transit.usingTransitInMobsim` true | `TRANSIT_OFF` |
| `swissRailRaptor.transferCalculation` = `Initial` (the default); only then Raptor honours the boarding and alighting flags of the route stops | `TRANSFER_CALCULATION` |
| a `geoAnchor` in `cablecar.xml`, or a `global.coordinateSystem` that `TransformationFactory` can transform to WGS84 (a fictional CRS such as `Atlantis` cannot), while `writeGeometry` is on or `writeAnalysisInterval > 0` | `GEO_TRANSFORM` |

The QSim flow capacity is the parameter `flowCapacityFactor` of the module `qsim`; the validator's message calls it `qsim.flowCapFactor` after the Java getter. A run at any sample size is allowed; the cable car keeps its full scale through the companions of `cablecar.sampleSize`.

The values of the `cablecar` group itself are checked by the config check, `Config.checkConsistency`, which the controller runs before the run starts, as for every MATSim config group: the ranges (`sampleSize` in [0.001, 1], `writeAnalysisInterval` >= 0, a finite `outsideWaitingUtilsPerHour`, `autoAreaPerPersonSquareMeters` above 0) and the parameter sets `fare`, `evaluation` and `dashboard`. The message names the parameter. The validator checks what needs the other groups or the cable car file.

A message has one line per problem, for example:

```text
TIME_STEP at config qsim: qsim.timeStepSize must be 1, but is 0.1
```

One more requirement is not a config setting: the SBB transit engine must be among the QSim components, see [Getting started](getting-started.md#activation). Without it the stop handler factory fails with a message. `CablecarModule` repeats the config checks when it is installed. The `GEO_TRANSFORM` check belongs to `addCablecars`, because it needs `cablecar.xml`.

Why these settings are required: [Known limitations](limitations.md#hard-qsim-requirements).

## The `cablecar.xml` format

`cablecar.xml` describes the cable cars: cabin types, service time profiles, sharing rules, stations, and lines with their sections and routes, optionally with geometry. The reader checks the structure (elements, attributes, references, order). The validator checks the meaning. All offsets are seconds relative to the cabin's arrival at the station. All times and durations of the schedule (offsets, headways, travel times, departures) are whole seconds. The durations of service time profiles are the exception: they are real numbers, such as 1.4 s.

The format has version 1. Its DTD is `cablecar_v1.dtd`, which the contrib ships in `src/main/resources/dtd/`, so it is on the classpath as `dtd/cablecar_v1.dtd`. A file declares it after the XML declaration: `<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">`. `CablecarWriterXMLv1` writes this line, and the shipped files have it. `CablecarReaderXMLv1` validates a file that declares the DTD against it, as the readers of MATSim do. The parser takes the DTD from the classpath, so no network is needed. A file without the DOCTYPE, such as a v1 file written before the DTD existed, is read as before: the reader checks its structure itself (see [Structure and order](#structure-and-order)). A file that declares another DTD, such as `cablecar_v2.dtd`, is rejected.

### Annotated example

This is the file of the Sioux Falls example, `scenarios/siouxfalls/cablecar.xml`, with comments added. It describes one line with three stations and one route per direction. Cabin, headway, windows and profiles are synthetic placeholders.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">
<cablecar>
	<!-- A cabin type: an id and the number of seats. -->
	<cabinType id="cabin10" capacity="10"/>

	<!-- Service time profiles: the time in seconds that one person needs to board or to alight. -->
	<serviceTimeProfile id="board" type="triangular" min="1.0" mode="1.4" max="2.0"/>
	<serviceTimeProfile id="alight" type="triangular" min="0.6" mode="0.9" max="1.2"/>

	<!-- Stations: x and y are in the scenario's coordinate system, here EPSG:26914. -->
	<station id="S" name="South" x="681360" y="4822060"/>
	<station id="M" name="Middle" x="681220" y="4823660"/>
	<station id="N" name="North" x="681150" y="4825900"/>

	<line id="L1" cabinType="cabin10">
		<!-- Sections: the travel time in whole seconds and the operational distance in meters. -->
		<section id="SM" from="S" to="M" travelTimeSeconds="268" distanceMeters="1606"/>
		<section id="MN" from="M" to="N" travelTimeSeconds="374" distanceMeters="2241"/>

		<!-- A route is one direction. The first cabin leaves S (its boarding close) at 06:00:00, then
		     one every 12 s until 20:00:00. All offsets are seconds after the cabin's arrival. -->
		<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00" headwaySeconds="12">
			<!-- First station: boarding only, from 0 s to 24 s. Rope coupling at 28 s. -->
			<stop station="S" boardingOpen="0" boardingClose="24" ropeCoupling="28" boardingProfile="board"
				  waitingAreaSquareMeters="60"/>
			<!-- Middle station: alighting until 12 s, boarding from 12 s to 36 s, rope coupling at 40 s. -->
			<stop station="M" alightingClose="12" boardingOpen="12" boardingClose="36" ropeCoupling="40"
				  alightingProfile="alight" boardingProfile="board" waitingAreaSquareMeters="60"/>
			<!-- Last station: alighting only, so no boarding attributes. -->
			<stop station="N" alightingClose="12" alightingProfile="alight"/>
		</route>
		<!-- The opposite direction uses the same sections. -->
		<route id="NS" firstDeparture="06:00:00" lastDeparture="20:00:00" headwaySeconds="12">
			<stop station="N" boardingOpen="0" boardingClose="24" ropeCoupling="28" boardingProfile="board"
				  waitingAreaSquareMeters="60"/>
			<stop station="M" alightingClose="12" boardingOpen="12" boardingClose="36" ropeCoupling="40"
				  alightingProfile="alight" boardingProfile="board" waitingAreaSquareMeters="60"/>
			<stop station="S" alightingClose="12" alightingProfile="alight"/>
		</route>
	</line>
</cablecar>
```

Reading the example:

- A 10-seat cabin every 12 s gives a nominal capacity of 3,000 persons per hour and direction.
- The boarding windows fit a full cabin: 10 seats × 2.0 s longest boarding = 20 s, and the windows last 24 s. With a cabin every 12 s, two cabins board at the same time, see [Parallel boarding](model.md#parallel-boarding).
- `firstDeparture` and `lastDeparture` are the departures that passengers see at the first station, that is its boarding close.
- At the first station the alighting window is empty (`alightingClose` is left out, its default is 0). At the last station boarding is off.
- The file has no `geoAnchor` and no geometry. The coordinate system of the scenario can be transformed to WGS84, and the sections are drawn as straight lines.
- The waiting area is given at the stops that board. It is the area of that station and direction, and areas of different directions are never added up.

### Station access and egress times

A `station` can take two optional attributes: `accessSeconds`, the time to walk from the street into the station, and `egressSeconds`, the time to walk out of it. Both are non-negative whole seconds. `accessSeconds` defaults to 0 and `egressSeconds` defaults to `accessSeconds`. For example, `<station id="S" name="South" x="681360" y="4822060" accessSeconds="60"/>` gives 60 s both ways. The writer leaves them out when they have the default values. See [Station access](model.md#station-access).

### Geometry, towers and the geo anchor

The grid example, `src/test/resources/cablecar/grid-cablecar.xml`, has a `geoAnchor`, station heights and a section with geometry. These are the parts:

```xml
<geoAnchor lon="10.5268" lat="52.2689"/>
...
<station id="A" name="Valley" x="1050" y="2000" z="80.0"/>
<station id="B" name="Middle" x="2500" y="2500" z="95.0"/>
<station id="C" name="Hill" x="3900" y="3000"/>
...
<section id="AB" from="A" to="B" travelTimeSeconds="240" distanceMeters="1540">
	<geometry>
		<vertex station="A"/>
		<vertex x="1800" y="2260" z="112.0"><support height="30.0"/></vertex>
		<vertex station="B"/>
	</geometry>
</section>
<section id="BC" from="B" to="C" travelTimeSeconds="240"/>
```

- `geoAnchor` is the longitude and latitude of the coordinate origin. It makes a fictional coordinate system such as the grid's `Atlantis` displayable. See [Visualization](visualization.md#geometry) for the transform.
- `z` is an absolute height. Stations A and B have one, station C has none.
- The section `AB` has a geometry: station A, a point with height 112 and a tower of height 30 on it, station B. The geometry starts at the `from` station and ends at the `to` station.
- The section `BC` has no geometry. It is a straight, schematic line between its stations, and no towers are invented.
- Heights are never invented: an alignment has heights only if every vertex of the section, the stations included, has one. Here `AB` has, `BC` has not.
- The geometry is for display only. `travelTimeSeconds` is always given, and `distanceMeters` is given or defaults to the straight line between the stations. Neither is taken from the geometry.

### Structure and order

```text
cablecar
├── geoAnchor
├── cabinType
├── serviceTimeProfile
│   └── point
├── sharingRule
├── technology
├── station
└── line
    ├── section
    │   └── geometry
    │       └── vertex
    │           └── support
    └── route
        └── stop
```

The top-level elements come in the order of the tree: `geoAnchor` first, `line` last. Elements of one kind may repeat, except `geoAnchor`. The file needs at least one `cabinType`, `serviceTimeProfile`, `station` and `line`; if every line names a [technology](#technologies), it needs no `cabinType`, and if any line does, no `serviceTimeProfile`. Inside a `line`, sections and routes may come in any order; a route may precede the sections it uses.

The reader throws a `CablecarFormatException` with a message that names the element, for example `unknown station 'X' in route 'AC' of line 'L1'`. It rejects:

- an unknown element or attribute, an element in the wrong parent, and elements out of order;
- a missing required attribute, and a number or integer that does not parse;
- duplicate ids: of cabin types, profiles, sharing rules, stations and lines in the file, and of sections and routes within a line;
- a reference to something that does not exist: the cabin type of a line, the stations of a section, vertex or stop, the profiles and the sharing rule of a stop;
- two consecutive stops of a route that no section of the line joins (in either direction), and a route that visits a station twice;
- a geometry that has fewer than two vertices or does not run from the `from` station to the `to` station, a station vertex with coordinates, a point vertex without `x` and `y`, and a `support` on a station vertex or a second one on a point vertex;
- profile parameters that do not belong to the type, and profiles that break the rules under [Service time profiles](#service-time-profiles).

In a file that declares `cablecar_v1.dtd`, the DTD finds the faults of the first two items (except numbers that do not parse), an unknown profile `type`, a second geometry or support, and a geometry with fewer than two vertices before the reader does. Its message is a `CablecarFormatException` that names the file, the line and the column.

Route ids should be unique in the whole file. The generated ids start with `cc_` and contain the route id, so two routes with the same id collide, and `addCablecars` throws an `IllegalStateException` that lists the ids.

### Element reference

| Element | Attributes | Notes |
|---|---|---|
| `geoAnchor` | `lon`, `lat` | Both required. At most one. The longitude and latitude, in degrees, of the coordinate origin. With an anchor, `x` and `y` are meters from the origin. |
| `cabinType` | `id`, `capacity` | Both required. `capacity` is the number of seats, an integer. |
| `serviceTimeProfile` | `id`, `type`, the parameters of the type, optional `truncMin` and `truncMax` | See [Service time profiles](#service-time-profiles). |
| `point` | `value`, `cumulativeProbability` | Both required. A point of the CDF of an empirical profile, and only allowed there. |
| `sharingRule` | `id`, `partySize`, `aloneUpToQueue`, `fullFromQueue` | All required, all integers. See [Sharing rule element](#sharing-rule-element). |
| `technology` | `id`, optional `basedOn`, `capacity`, `headwaySeconds`, `ropeSpeedMps`, `boardingProfile`, `alightingProfile`, `ropeCouplingSeconds` | See [Technologies](#technologies). |
| `station` | `id`, `x`, `y`, optional `name`, `z`, `accessSeconds`, `egressSeconds` | `x` and `y` are in the scenario's coordinate system. `name` defaults to the id. `z` is an absolute height. `accessSeconds` and `egressSeconds` are whole seconds, not negative; see [Station access and egress times](#station-access-and-egress-times). |
| `line` | `id`, `cabinType`, optional `technology`, `cabins` | `id` is required. `cabinType` is the id of a `cabinType` and is required unless the line names a `technology`. See [Technologies](#technologies). |
| `section` | `id`, `from`, `to`, `travelTimeSeconds`, optional `distanceMeters` | `from` and `to` are station ids. `travelTimeSeconds` is the travel time in whole seconds. `distanceMeters` is the operational distance; without it the distance is the straight line between the two stations. A route may run a section in either direction. |
| `geometry` | none | At most one per section. Holds the `vertex` elements, at least two. |
| `vertex` | `station`, or `x` and `y` with an optional `z` | A station vertex names a station and takes no coordinates. A point vertex needs `x` and `y`; `z` is its absolute height. |
| `support` | `height` | Required. A tower on a point vertex, with its height above ground. At most one per vertex. |
| `route` | `id`, `firstDeparture`, `lastDeparture`, `headwaySeconds` | All required. The departure times are `hh:mm:ss`; times after 24:00:00 are allowed. `headwaySeconds` is the time between two departures in whole seconds. A line runs at one headway all day, as a cable car runs in daily operation, so all its routes have the same headway, after the technology and `cabins` are applied; and it has one route per direction, from its first to its last station. The validator checks both (`HEADWAY`, `ROUTE_DIRECTION`). |
| `stop` | `station` and optional attributes | See [Stop attributes](#stop-attributes). Each `stop` is a station visit of the route, in travel order. |

The ids of cabin types, profiles, sharing rules, stations and lines are unique in the file. The ids of sections and routes are unique within their line.

### Stop attributes

| Attribute | Required | Meaning |
|---|---|---|
| `station` | always | The station. A route visits each station once. |
| `alightingClose` | no, default 0 | End of the alighting window, in seconds after the cabin's arrival. |
| `boardingOpen` | at a stop that boards | Start of the boarding window. |
| `boardingClose` | at a stop that boards | End of the boarding window. The cabin may depart then. |
| `ropeCoupling` | no, default `boardingClose` | The time from `boardingClose` to `ropeCoupling` is added to the travel time to the next station. |
| `alightingProfile` | at every stop after the first | The service time profile of alighting. |
| `boardingProfile` | at a stop that boards | The service time profile of boarding. |
| `sharingRule` | no | A sharing rule. Only at a stop that boards. |
| `waitingAreaSquareMeters` | no | The waiting area of this station and direction in m². Only at a stop that boards, and greater than 0. Without `waitingAreaCapacity` the area is used by the analysis only. |
| `waitingAreaCapacity` | no, default no limit | The persons the waiting area holds; the others wait outside. A whole number of at least 1, or `auto`, which means ⌊`waitingAreaSquareMeters` / `cablecar.autoAreaPerPersonSquareMeters`⌋, by default / 0.30, the LOS D bound (60 m² give 200 persons). `auto` needs `waitingAreaSquareMeters`. Only at a stop that boards. The expanded file (`output_cablecar.xml`) holds the number. See [Model](model.md#waiting-area-limit). |
| `walkInSeconds` | no, default 10 | The time from taking a free place in the waiting area to the earliest boarding start. Finite and not negative. Used only with `waitingAreaCapacity`. |

A stop boards if it gives a boarding attribute (`boardingOpen`, `boardingClose`, `ropeCoupling` or `boardingProfile`) and is not the last stop of its route. The last stop only alights. At a stop that boards, the offsets must obey `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling`. [Model](model.md#timeline-of-a-cabin-visit) explains what the windows do.

### Technologies

A line may name a `technology`, which fills in what the file leaves out. The file is expanded before it is validated (`CablecarPresets.expand`), so the validator, the supply builder and the analysis only see explicit values. A file without technologies is read as before.

```xml
<line id="L1" technology="MDG">
	<section id="SM" from="S" to="M" distanceMeters="1606"/>
	<route id="SN" firstDeparture="06:00:00" lastDeparture="20:00:00">
		<stop station="S"/>
		<stop station="M"/>
		<stop station="N"/>
	</route>
</line>
```

**Built-in technologies.** All have a rope coupling of 4 s, the boarding profile `v1-board` and the alighting profile `v1-alight`.

| Id | Capacity | Headway | Rope speed |
|---|---|---|---|
| `MDG` | 8 | 8 s | 6.0 m/s |
| `BDG` | 15 | 12 s | 7.0 m/s |
| `TDG` | 35 | 21 s | 7.5 m/s |
| `TDG_TRI` | 20 | 9 s | 7.5 m/s |

`v1-board` is triangular 1.0 / 1.4 / 2.0 s and `v1-alight` is triangular 0.6 / 0.9 / 1.2 s. They are added to the expanded specification only if a technology uses them and the file does not define profiles with these ids.

**Own technologies.** A `technology` element has an `id` and any of `capacity`, `headwaySeconds`, `ropeSpeedMps`, `boardingProfile`, `alightingProfile` and `ropeCouplingSeconds`. `basedOn` names another technology that supplies what this one leaves out. A technology of the file with the id of a built-in replaces it; if it names itself in `basedOn` (for example `<technology id="MDG" basedOn="MDG" capacity="6"/>`), it is based on the built-in with that id, and is not a cycle.

**Precedence.** An explicit attribute beats the technology, and a technology beats its `basedOn`: the `cabinType` of the line, the `headwaySeconds` of a route, the `travelTimeSeconds` of a section, and the windows and profiles of a stop.

**Cabin type.** A technology line without `cabinType` gets a cabin type named like the technology, with the capacity of the technology. If the file already has a cabin type with that id, the line uses it, and the log warns if its capacity differs from the technology's.

**Windows.** They follow the effective capacity *C*, that is the capacity of the cabin type if the line gives one, else of the technology. With *B* = ceil(*C* x largest boarding duration) and *A* = ceil(*C* x largest alighting duration):

| Stop | Alighting | Boarding | `ropeCoupling` |
|---|---|---|---|
| first | none | 0 to *B* | *B* + coupling |
| middle | 0 to *A* | *A* to *A* + *B* | *A* + *B* + coupling |
| last | 0 to *A* | none | none |

For MDG (*C* = 8) the first stop boards 0 to 16 with the rope at 20, a middle stop alights 0 to 10 and boards 10 to 26 with the rope at 30. With a 6-seat cabin type on MDG, boarding is 12 s and alighting 8 s. The `ropeCoupling` of a stop is its boarding close plus the coupling, also when `boardingClose` is given. Every middle stop of a technology line boards and alights; a middle stop that only lets people out or in needs explicit attributes. Explicit stop attributes override the windows one by one. A technology whose profile has no finite maximum, or that gives no profile, cannot give windows (`TECHNOLOGY`).

**Travel time.** `travelTimeSeconds` may be left out on a technology line. It is ceil(distance / rope speed), where the distance is `distanceMeters`, else the length of the geometry, else the straight line between the stations.

**Cabins.** A line may give `cabins`, the number of cabins on the rope, instead of the headways of its routes. The round trip is the sum over the routes of the line of the arrival offset of the last stop; a line with a single route counts that route twice, because its cabins come back on the same rope. The dwell and rope coupling at the first stop of each route are already in that offset, and a cabin's arrival at the last stop of one route is its arrival at the first stop of the reverse route, so nothing is added for the turn. The headway is ceil(round trip / `cabins`) and is the same for all routes of the line. `cabins` is resolved into the headway and does not appear in `output_cablecar.xml`.

**Output.** The run writes the expanded specification to the output directory as `output_cablecar.xml` at startup, whatever `cablecar.analysis` says. It keeps the `technology` of each line, lists the technologies that were used (the built-ins too), and gives every line its cabin type, so it documents what the run used and reads back to the same specification.

The problems of an expansion have the code `TECHNOLOGY`, see [Validation codes](#validation-codes). A line without a technology keeps the v1 rules: a missing `cabinType`, `headwaySeconds` or `travelTimeSeconds` is a format error.

### Service time profiles

A `serviceTimeProfile` gives the distribution of the time, in seconds, that one person needs to board or to alight. A route stop refers to one profile for alighting (`alightingProfile`) and one for boarding (`boardingProfile`). The `type` is one of five:

| `type` | Parameters | Notes |
|---|---|---|
| `constant` | `value` | Takes no truncation. |
| `triangular` | `min`, `mode`, `max` | Bounded by `min` and `max`. |
| `gamma` | `shape`, `scale` | Unbounded without a truncation. |
| `lognormal` | `mu`, `sigma` | Unbounded without a truncation. |
| `empirical` | child elements `<point value="..." cumulativeProbability="..."/>` | The points are a table of the CDF. It is interpolated linearly between the points. |

All parameters of a type are required, and a profile may not carry a parameter of another type. The distributions are the Apache Commons Statistics distributions `TriangularDistribution`, `GammaDistribution` and `LogNormalDistribution`, built with these parameters.

A truncation restricts any profile except `constant` to an interval. Give both `truncMin` and `truncMax`, with `truncMin < truncMax`. A truncated profile is a conditional distribution, not a clipped one, see [Keyed draws](#keyed-draws). An empirical profile needs at least two points. The first has probability 0, the last probability 1, and values and probabilities increase from point to point.

```xml
<serviceTimeProfile id="g" type="gamma" shape="2.0" scale="0.5" truncMin="0.3" truncMax="4.0"/>
<serviceTimeProfile id="e" type="empirical" truncMin="0.6" truncMax="2.5">
	<point value="0.5" cumulativeProbability="0"/>
	<point value="1.0" cumulativeProbability="0.4"/>
	<point value="3.0" cumulativeProbability="1"/>
</serviceTimeProfile>
```

The validator needs every profile to be bounded and positive. A gamma or lognormal profile must have a truncation (`UNBOUNDED_PROFILE`). The smallest possible duration of every profile must be above 0 (`NON_POSITIVE_DURATION`); for a gamma or lognormal profile that means `truncMin` > 0. The validator also compares the largest possible durations with the windows (`ALIGHTING_BUDGET`, `BOARDING_SUPPORT`), see [Validation codes](#validation-codes).

### Keyed draws

Boarding and alighting durations come from the profiles of `cablecar.xml`. A truncated profile is a conditional distribution, not a clipped one: `quantile(u) = F^-1(F(lo) + u (F(hi) - F(lo)))`, where `F` is the cumulative distribution function of the profile, `lo` and `hi` are the lower and upper end of its support after truncation, and `u` is a uniform number.

Each draw is keyed, so it does not depend on the order of events and a passenger who is retried for the next cabin keeps the same draw. Key function: let `h` be the FNV-1a 64-bit hash of the UTF-8 string `personId|legIndex|stationId|process` (`process` is `BOARDING` or `ALIGHTING`). The uniform number is `RandomSource.SPLIT_MIX_64.create(h ^ globalSeed).nextDouble()`.

- `globalSeed` is `global.randomSeed` of the config. The same seed gives the same draws regardless of the order of events. Another seed gives an independent replication.
- `legIndex` is the index of the person's current plan element, the leg being travelled.
- A draw is kept until its service is complete. Open draws are new in every iteration.

### Sharing rule element

A `sharingRule` limits how full a cabin gets while the queue is short, because people often keep a cabin to their own party. [Model](model.md#sharing-rule) explains the rule and gives a worked example. The element has an `id` and three integers:

| Attribute | Meaning |
|---|---|
| `partySize` | The fill limit while the queue is short, p. At least 1, and at most the capacity of every line that uses the rule. |
| `aloneUpToQueue` | Up to this queue pressure the limit is `partySize`, qa. At least 0. |
| `fullFromQueue` | From this queue pressure on the limit is the capacity, qf. Greater than `aloneUpToQueue`. |

A route stop that boards switches the rule on through its `sharingRule` attribute, and a stop names at most one rule. A stop without the attribute fills up to the capacity: the rule is off by default. A stop that does not board must not name a rule. This is from `src/test/resources/cablecar/fixture-sharing.xml`, a file with 6-seat cabins:

```xml
<sharingRule id="pairs" partySize="2" aloneUpToQueue="4" fullFromQueue="8"/>
...
<stop station="A" boardingOpen="0" boardingClose="8" ropeCoupling="8" boardingProfile="one" sharingRule="pairs"/>
```

The grid file defines a rule `leisure` (`partySize` 2, `aloneUpToQueue` 5, `fullFromQueue` 20) for illustration only; no stop uses it. All values are placeholders until observations are available.

### Validation codes

The validator reports every problem with a code and a location, for example `route AC, stop B`, `profile board`, `sharingRule pairs` or `line L1, section WM`. The codes for the config groups are in [Required settings](#required-settings). These are the codes for `cablecar.xml`:

| Code | Rule |
|---|---|
| `MISSING_REFERENCE` | A stop that boards has no `boardingProfile`, a stop after the first has no `alightingProfile`, or a profile, rule, cabin type or section is unknown. |
| `WINDOW_ORDER` | `0 <= alightingClose <= boardingOpen < boardingClose <= ropeCoupling` is violated, the last stop has boarding attributes, a route has fewer than two stops, or `firstDeparture` is before the first `boardingClose`. |
| `WHOLE_SECONDS` | An offset, `ropeCoupling`, `headwaySeconds`, `travelTimeSeconds`, `firstDeparture` or `lastDeparture` is not a whole second, or `lastDeparture < firstDeparture`. |
| `HEADWAY` | `headwaySeconds <= 0`, or the routes of a line have different headways (a line runs at one headway). |
| `ROUTE_DIRECTION` | Two routes of a line run in the same direction, from the same first to the same last station (a line has one route per direction). |
| `TRAVEL_TIME` | `travelTimeSeconds <= 0` on a section. |
| `ALIGHTING_BUDGET` | capacity x longest alighting duration > `alightingClose`. Everyone must be able to get off. |
| `BOARDING_SUPPORT` | Longest boarding duration > `boardingClose - boardingOpen`. A queue head must fit into an empty cabin. |
| `BOARDING_BUDGET` | Warning only, the run goes on: capacity x longest boarding duration > `boardingClose - boardingOpen`. A full cabin cannot board in the window. `CablecarScenarioValidator.warnings` reports it, and `CablecarSupplyBuilder.addCablecars` logs it. |
| `UNBOUNDED_PROFILE` | A gamma or lognormal profile has no truncation. |
| `NON_POSITIVE_DURATION` | The smallest possible duration of a profile is <= 0. |
| `SHARING_RULE` | `partySize < 1`, `aloneUpToQueue < 0` or `fullFromQueue <= aloneUpToQueue`; a stop references a rule with a `partySize` above the line's capacity; or a stop that does not board references a rule. |
| `WAITING_AREA` | `waitingAreaSquareMeters <= 0`; a stop that does not board gives an area or a `waitingAreaCapacity`; `waitingAreaCapacity` is below 1; `walkInSeconds` is negative or not finite; or `waitingAreaCapacity="auto"` comes without `waitingAreaSquareMeters`, which the expansion reports before the validator runs. Warning only, the run goes on: `waitingAreaCapacity` is below the cabin capacity, so a cabin can never fill; `CablecarScenarioValidator.warnings` reports it, and `CablecarSupplyBuilder.addCablecars` logs it. |
| `START_TIME` | A defined `qsim.startTime` is after the earliest cabin arrival at the first stop of a route. The arrival is the first departure minus the boarding close (or alighting close) of that stop, as the cabins are scheduled. An undefined start time is accepted. |
| `TRUNCATION` | The truncation leaves no probability: `F(truncMax) - F(truncMin) <= 0` for a triangular, gamma, lognormal or empirical profile. A constant profile has no truncation. |
| `ACCESS_TIME` | A station has an `accessSeconds` or `egressSeconds` that is negative or not a whole second. See [Model](model.md#station-access). |
| `FARE` | A negative fare, surcharge or class fare, a fare class with `minAge` above `maxAge`, or two classes with overlapping ages. With the surcharge in routing and capacity learning on it is a warning, not a problem. See [Pt fare](#pt-fare). |
| `TECHNOLOGY` | The expansion of a technology fails: a technology or `basedOn` is unknown, `basedOn` forms a cycle, a value that is needed is missing (capacity, headway, rope speed, rope coupling, or a profile for a window), a profile has no finite maximum, `cabins` is below 1, or `cabins` comes with a `headwaySeconds` on a route of the line. All problems are reported together, and the same message only once (a missing profile is not repeated for every stop); the expansion runs before the validator. |
| `COSTS` | The cost parameter file is wrong: a parameter lacks a value, unit or source, has a status other than `sourced`, `derived` or `unsourced`, a value that is not a number or is negative; a `cablecar` or `busType` block lacks a required parameter (a `cablecar` block also the inputs of its energy mode); the three capital shares do not add up to 1; a lifetime is not positive; a `lineType` names an unknown bus type; the price level is not `EU` or `US`; a `cablecar` element has an unknown attribute, an `energyMode` other than `physics`, `perCabinHour` or `kwPerKm`, a `regeneration` other than `true` or `false`, or regeneration on with another mode than `physics`. All problems are reported together. See [Costs](costs.md). |
| `PROFILE_PARAMETERS` | The parameters of a distribution cannot be used: a triangular profile needs finite values with `min < max` and `min <= mode <= max`; a gamma profile needs a positive, finite `shape` and `scale`; a lognormal profile needs a finite `mu` and a positive, finite `sigma`; an empirical profile needs at least two finite points that increase in value and in probability, from probability 0 to 1 (the reader checks this for a file; the validator checks it for a specification built in code, and then skips the other checks of that profile). The message names the parameter. The truncation check is skipped for that profile. |
