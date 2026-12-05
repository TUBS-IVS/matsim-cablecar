<p align="center">
  <img src="docs/img/hero.svg" width="100%" alt="matsim-cablecar: gondolas gliding over a neon city">
</p>

<p align="center">
  <b>Urban aerial cable cars for <a href="https://matsim.org">MATSim</a></b><br>
  Scheduled gondolas, passenger queues and station performance
</p>

<p align="center">
  <a href="docs/releases/2026.4.md">Cablecar 2026.4</a> · MATSim 2026.0 · Java 25 · GPL-2.0-or-later ·
  <a href="https://github.com/TUBS-IVS/matsim-cablecar/actions/workflows/ci.yml">CI checks</a>
</p>

<p align="center">
  <a href="#run-the-grid">Run the Grid</a> ·
  <a href="#how-full-will-the-next-cabin-be">Boarding rules</a> ·
  <a href="#choosing-the-queue-pressure-coefficient">Parameter evidence</a> ·
  <a href="#run-the-grouping-example">Run the grouping example</a> ·
  <a href="#how-sensitive-are-the-results">Sensitivity atlas</a> ·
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

## How full will the next cabin be?

A passenger reaches the front of the queue. There is one place left in the cabin, and another cabin is approaching. The sharing rule determines whether the passenger can take that place. Every rule uses the same first-in, first-out queue per station and direction. Boarding needs a free place and enough time before the doors close. Where several cabins are open, the passenger goes to the eligible cabin that can start boarding them first. [Station model](docs/model.md#parallel-boarding)

[![Four boarding rules on the same queue. The white capacity-only FIFO trace clears the first bus, BRT and metro waves at 12.5, 42.7 and 217.8 seconds after the first feeder arrives.](docs/img/boarding-queues.png)](docs/img/boarding-queues.png)

The white line is **FIFO with sharing disabled**. After the first bus arrives, its 20 transferring passengers have all started boarding by **12.5 s** under FIFO, **25.8 s** with the default stochastic pressure (β = 1.4), **32.9 s** with the step rule and **42.7 s** with random sharing at β = 0. All four keep the same passenger order. [Event-level queue traces](scenarios/flesser-bus-mdg/results/feeder-benchmark/pulses.csv)

| Boarding rule | What happens at the door | Where to configure it |
|---|---|---|
| **FIFO · capacity only** | Every available place can be used until boarding closes. | Set `<param name="boardingModel" value="fifo"/>` in the MATSim `cablecar` module and leave the stop without a local rule. |
| **Step rule** | The permitted load rises in integer steps from a small party to a full cabin as demand grows. | Define a `sharingRule` in `cablecar.xml` and reference its ID on a boarding route stop. |
| **Random, no pressure** | Willingness to share varies between cabin visits. A full cabin is possible even with nobody waiting behind the front passenger. | In MATSim `config.xml`, add `stochasticSharing` to module `cablecar` with `<param name="beta" value="0"/>`. |
| **Random, with pressure** (default) | More people waiting behind the front passenger make it more likely that the next place is taken. | Omit the boarding settings for α = 2.6, β = 1.4 and γ = 4, or set the coefficients explicitly. |

A **local step rule takes precedence** over global stochastic sharing. Grouping represents the tendency to share space with strangers through the load of each cabin. Travelling parties have no individual group identity in this model. A separate setting controls how many people physically fit inside the station waiting area. Set `waitingAreaCapacity` on the route stop, or use `auto` with `waitingAreaSquareMeters`. People waiting outside enter in queue order as space opens. [Waiting area and walk-in time](docs/model.md#waiting-area-limit)

### Configure stochastic sharing

For a worked comparison of all four settings, follow queues of 8, 16 and 24 people through the boarding decisions. [Eight-seat cabin example](docs/queueing-models.md#worked-example-with-eight-seats)

The contrib defaults to **α = 2.6, β = 1.4 and γ = 4**. Imagine eight-seat cabins arriving with seven through passengers. Across visits, the last place is acceptable about **20%** of the time with nobody behind the front passenger, **50%** with eight behind and **80%** with sixteen behind. The stronger comparison β of **2.8** reaches 50% with four behind. The Valisera gondola provides a field comparison for these scenario values. [Choosing the queue pressure coefficient](#choosing-the-queue-pressure-coefficient)

```xml
<module name="cablecar">
    <param name="cablecarFile" value="cablecar.xml"/>
    <parameterset type="stochasticSharing">
        <param name="alpha" value="2.6"/>
        <param name="beta" value="1.4"/>
        <param name="gamma" value="4.0"/>
    </parameterset>
</module>
```

| Parameter | What a higher value does | Default value |
|---|---|---:|
| `alpha` · willingness to share | Raises acceptance across occupancy levels. | 2.6 |
| `beta` · queue pressure | Raises acceptance as the queue behind the front passenger grows. Zero turns off the pressure effect. | 1.4 |
| `gamma` · crowding | Lowers acceptance as the cabin fills. | 4.0 |

<details>
<summary><b>The equation, the random draw and the local step-rule XML</b></summary>

For a cabin with capacity **C**, **n** places occupied and **Q** people waiting behind the front passenger, the probability across cabin visits is

**P(accept place n + 1) = logistic(α + β × Q/C − γ × n/(C − 1)).**

The first place is always accepted. Through passengers count toward occupancy. The coefficient α is fixed across passengers. Each cabin draws one uniform random number per station visit and compares it with the probability at each decision. New arrivals can increase the probability while the doors are open. The draw stays with that visit. The global MATSim random seed makes it reproducible. [Equation and assumptions](docs/model.md#stochastic-sharing)

For the step rule, place the definition before the stations in `cablecar.xml`. Add the reference to the existing stop inside the relevant route. These two fragments use the boarding window and service profile of the grouping example.

```xml
<sharingRule id="leisure" partySize="2" aloneUpToQueue="5" fullFromQueue="20"/>
```

```xml
<stop station="A" boardingOpen="0" boardingClose="16" ropeCoupling="16"
      boardingProfile="board" sharingRule="leisure"/>
```

At demand up to five the permitted load is two. From twenty it is the full capacity. Between those thresholds the limit rises in whole places. For this rule, demand counts people waiting plus those who have already started boarding this cabin during the visit. [Worked step-rule example](docs/model.md#example) · [XML reference](docs/configuration.md#sharing-rule-element)

</details>

### Choosing the queue pressure coefficient

The operator of the **10-seat Valisera gondola** reports **75–80% peak occupancy on section I** and **up to 95% on section II**. We use section I as a target of **7.5–8 occupied seats per departure on average**. The report gives neither a count of full departures nor the number of people waiting as each cabin opens. [Silvretta Montafon, OITAF 2024, slide 22](https://oitaf2024.com/wp-content/uploads/2024/07/OITAF2024_AURO_v2-LOW.pdf#page=22)

[![The upper chart shows mean occupancy at three pressure settings and under FIFO. The lower chart gives the beta values that match the reported Valisera range for 12, 15, 20 or 30 people initially waiting.](docs/img/valisera-queue-pressure.png)](docs/img/valisera-queue-pressure.png)

Suppose **15 people** stand in front of one empty cabin. Nobody else arrives, all ten places are available and everyone has time to board. With α = 2.6 and γ = 4 fixed, **β ≈ 1.36** reproduces the middle of the operator's range (77.5%). The example's **β = 1.4** gives **77.9%**. At the same β, doubling the queue to 30 people raises mean occupancy to **95.2%**.

| People waiting when the cabin opens | Mean occupancy at β = 1.4 | β giving 75–80% mean occupancy |
|---:|---:|---:|
| 12 | 72.5% | 1.81–2.82 |
| **15** | **77.9%** | **1.10–1.64** |
| 20 | 85.6% | 0.67–0.97 |
| 30 | 95.2% | 0.37–0.54 |

Each interval shows which values reproduce the two ends of the reported range **for that assumed queue**. Even the stronger β = 2.8 fits if twelve people are waiting. The missing queue counts leave the station's β uncertain, and the calculation holds α and γ fixed. For a new scenario, compare β = **0, 1.4 and 2.8**, alongside **capacity-only FIFO**. At β = 0, passengers can still wait for the next cabin because of crowding. Under FIFO, all ten places fill in this isolated example. [Derivation of the mean load](docs/queueing-models.md#how-often-does-a-cabin-leave-partly-full) · [Reproduce the chart and table](scripts/figures/valisera_queue_pressure.py)

**What other stations and surveys tell us**

| Evidence | What it tells us about boarding |
|---|---|
| **La Plagne, France · ski lift** | From half-hourly gate counts on the busy six-seat Blanchet chairlift, the authors infer about one empty place per chair on average. This gives another example of unused capacity under heavy demand. [Poulhès & Mirial, Fig. 5 and preceding text](https://arxiv.org/pdf/2011.11976#page=15) |
| **Ecatepec, Mexico · urban gondola** | Even with peak waits of 5–10 minutes, the operator periodically sent empty cabins through the first station to provide places downstream. A calibration needs to identify these reserved cabins before attributing empty places to passenger choices. [Erharter & Abed, p. 7](https://oitaf2024.com/wp-content/uploads/2024/07/The-transport-capacity-of-a-cable-car-system-in-public-transportation_DEF-1.pdf#page=7) |
| **Kraków, Poland · bus and tram survey** | With moderate standing crowding, 10–30% of respondents would skip the vehicle. Under extreme crowding, 50–70% would consider doing so. This supports a crowding penalty (γ). Its size for a gondola remains an assumption. [Drabicki et al.](https://doi.org/10.1016/j.rtbm.2023.100963) |
| **Medellín, Colombia · Metrocable Line K survey** | The 228 morning-peak surveys relate perceived waiting time to the choice between Metrocable and bus. Estimating β would require observing whether someone takes a free place or waits for the next cabin as the queue behind them changes. [Jurado & Mesa-Arango](https://papers.ssrn.com/sol3/papers.cfm?abstract_id=4238047) |
| **Self-service queue experiment** | Participants saw either one or sixteen people waiting behind them. In the main experiment, those facing the longer queue chose a shorter service time only after the longest wait tested. This motivates recording who stands behind the passenger and leaves the size of the gondola pressure effect open. [Kim, Lee & Park](https://www.mdpi.com/2076-3387/8/4/75) |

**How to calibrate a station.** Start with the last free place. Count how often the front passenger takes it with **0, 5 or 15 people behind them**, comparing cabins of the same size with time left to board. A difference across these queues helps estimate β. With nobody behind, the model's last-place threshold depends on **α − γ**. Repeat the observation in lightly loaded and half-full cabins to separate baseline willingness (α) from sensitivity to crowding (γ). Record the cabin visit, people already aboard, queue behind the passenger, time before closing, alternative open cabins and any staff restrictions. Keep decisions from the same visit together when fitting the model, since they share one random draw. [Boarding probabilities and visit draws](docs/queueing-models.md#how-stochastic-pressure-works)

## Run the grouping example

Twelve BRT vehicles arrive in Valley at five-minute intervals starting at **07:30**. Fifty passengers per vehicle step off at the gondola entrance. Eight-seat cabins depart every eight seconds for Middle. The example uses the Grid road network and its **1,540 m Valley–Middle section**, including the tower and the four-minute section travel time. The config, plans, vehicles, timetable, network and alignment ship together as resources of the contrib. [Open the example](src/main/resources/cablecar/examples/grouping-brt) · [Edit the grouping parameters](src/main/resources/cablecar/examples/grouping-brt/config.xml) · [Inspect the geometry](src/main/resources/cablecar/examples/grouping-brt/cablecar.xml)

```powershell
. .\scripts\env.ps1
.\mvnw.cmd -Prunner -DskipTests package
java -jar target/cablecar-2026.4-runner.jar run --config src/main/resources/cablecar/examples/grouping-brt/config.xml --output output/grouping-brt --iterations 0
```

With just the runner JAR, extract the six inputs into a working directory and run the same example there.

```sh
jar xf cablecar-2026.4-runner.jar cablecar/examples/grouping-brt
java -jar cablecar-2026.4-runner.jar run --config cablecar/examples/grouping-brt/config.xml --output output/grouping-brt --iterations 0
```

With the supplied seed **4711**, all **600** passengers boarded at Valley and alighted at Middle under all four settings. For the FIFO control with a runner built from this source, set `boardingModel=fifo` in the example config. With the published 2026.4 runner, remove the `stochasticSharing` parameter set. Both controls use a Valley route stop without a `sharingRule`.

| Valley boarding rule | Mean wait | P95 wait | Full / occupied cabins | Departures closed by sharing | Passengers confirmed to have taken another cabin |
|---|---:|---:|---:|---:|---:|
| FIFO · capacity only | 17.5 s | 38.5 s | 66 / 84 | 0 | 0 |
| Local step rule (2 places, thresholds 5 and 20) | 19.1 s | 50.9 s | 48 / 120 | 48 | 30 |
| Random, β = 0 | 32.2 s | 71.8 s | 19 / 132 | 95 | 83 |
| **Packaged example, β = 1.4** | **18.4 s** | **42.5 s** | **50 / 95** | **22** | **14** |

Both stochastic runs use α = 2.6 and γ = 4. In the packaged example, 45 occupied cabins left with free places. The station file `ITERS/it.0/0.cablecar_stations.csv` counts sharing closures. A confirmed deferral counts an individual who later boarded another cabin after a sharing closure. Parallel boarding makes this person-level count a lower bound. Open the vehicle replay just after 07:30 to see the first wave. [Replay instructions](docs/visualization.md#replay-a-grid-run-offline)

### One hour at Valley

[![One hour of BRT transfers at Valley. Twelve waves in queue length and boarding pressure align with cabin departures. A zoom shows the first eight occupied cabins leaving with 6, 8, 8, 7, 8, 3, 8 and 2 riders.](docs/img/grouping-hour.png)](docs/img/grouping-hour.png)

The first BRT arrives at **07:30:00**. Two seconds later, 50 people join the queue and two immediately start boarding parallel cabins. The cyan trace shows the 48 still waiting after those starts. Each amber dot reconstructs the pressure term **β × people behind the head / capacity** immediately before one boarding starts. The first person has 49 behind them (1.4 × 49 / 8 = **8.575**). For the last person the term is **zero**. Magenta marks show the load when each occupied cabin actually departs. Grey ticks include the empty departures between buses. [Figure inputs and reproduction](docs/visualization.md#one-hour-at-valley)

## How sensitive are the results?

The testbench holds the eight-seat gondola service fixed and varies the feeder. A bus brings **20** transferring passengers, a BRT **50** and a metro **225**, each at **5, 7.5 or 10 minutes**. Halving the feeder interval doubles the hourly demand. Cohorts join the queue together. The transfer counts and coefficients are scenario assumptions.

| Five-minute feeder | FIFO · capacity only | Step rule | Random, β = 0 | Default, β = 1.4 |
|---|---:|---:|---:|---:|
| Bus · P95 wait | 10 s | 30 s | 27 s | 17.5 s |
| BRT · P95 wait | 38.5 s | 51 s | 74 s | 42.7 s |
| Metro · P95 wait | 3.41 min | 3.43 min | 16.14 min | 3.44 min |

P95 measures time from queue entry until boarding begins. The stochastic results average the five run-level percentiles at α = 2.6 and γ = 4. The deterministic controls use seed 4711. With the five-minute metro, FIFO filled **93.1%** of occupied cabins, the step rule **79.7%** and default stochastic pressure **86.4%**, despite similar P95 waits. In the separate overloaded one-bus-per-minute comparison, FIFO, the step rule and the stronger β = 2.8 setting each filled **448 of 450** scheduled peak-hour departures. The difference reappeared as the queue drained. [Cabin-by-cabin comparison](scenarios/flesser-bus-mdg/results/sharing/departures.png) · [Feeder results](scenarios/flesser-bus-mdg/results/feeder-benchmark/comparison.csv)

![Metro P95 waiting time falls toward the dotted capacity-only FIFO reference as pressure increases. The adjacent chart separates the effects of willingness, queue pressure, crowding and their interactions for bus, BRT and metro.](docs/img/boarding-sensitivity.png)

**When does the next train encounter a queue?** At the five-minute metro with α = 2.6 and γ = 4, people from the preceding train were still waiting at **55 of 55** subsequent arrivals with β = 0, **50 of 55** with β = 0.05, **2 of 55** with β = 0.10 and **0 of 55** with β = 0.20. Stronger pressure continued to shorten waits within each wave. These counts describe the five paired seeds at this operating point. [Metro pressure sweep](scenarios/flesser-bus-mdg/results/sensitivity/metro-druck.png)

![Separate FIFO control markers show 42.9%, 78.6% and 93.1% full for bus, BRT and metro. A dashed line marks 100% full occupied departures. At saturated pressure the curves end at 38.7% for bus, 67.6% for BRT and 91.9% for metro. The lower panel shows confirmed deferrals.](docs/img/boarding-occupancy.png)

**When do all occupied cabins leave full?** With sharing disabled, **42.9% of occupied bus-fed cabins, 78.6% of BRT-fed cabins and 93.1% of metro-fed cabins** left full. Capacity-only FIFO still has finite boarding windows and gaps between feeder waves. In 60 additional runs, the share levels off at **38.7% for bus, 67.6% for BRT and 91.9% for metro** at β = 320, averaged over five seeds. At this setting any passenger with someone waiting behind them accepts an available place. The last person in the queue feels zero pressure, and boarding still needs time. A bus brings 20 people to eight-seat cabins. Even if they fit into just three cabins, their loads would be 8, 8 and 4. In the first simulated bus wave at seed 4711, overlapping boarding windows spread them over four cabins with loads of 6, 8, 5 and 1. [High-pressure runs and cabin-load counts](scenarios/flesser-bus-mdg/results/sensitivity/pressure-limit.csv)

With **225 transfers per metro**, increasing β from 0 to the example value of 1.4 raised the share of full occupied cabins from **19.4% to 86.4%**. The share of passengers observed taking another cabin after a sharing closure fell from **16.38% to 0.50%**. These percentages have different denominators. A single refused cabin can affect several passengers in the queue. [Five-seed results and ranges](scenarios/flesser-bus-mdg/results/sensitivity/cells.csv) · [Download the twelve-page figure atlas](scenarios/flesser-bus-mdg/results/sensitivity/sensitivitaet.pdf)

**What should a station measure?** Record the queue behind the next passenger, the number already aboard and whether boarding starts while time and space remain. Three parameter pairs in the experiment give the same 20% acceptance for the last place with zero pressure, yet produce metro P95 waits of **25.15, 16.14 and 10.63 minutes**. Observations across several occupancy levels can distinguish those settings. [Occupancy distributions](scenarios/flesser-bus-mdg/results/sensitivity/platzverteilung.png) · [Empirical background](docs/model.md#stochastic-sharing)

<details>
<summary><b>Explore all nine operating points, parameter interactions and reproducible runs</b></summary>

The full design crosses **α = 1.6 / 2.6 / 3.6**, **β = 0 / 1.4 / 2.8** and **γ = 3 / 4 / 5**. Each of the 27 combinations runs with five common seeds per operating point. Nine deterministic references and thirty additional metro runs bring the total to **1,254 runs and 1,124,120 completed transfers**, including 99 reused benchmark runs. The nine additional FIFO controls in the figures come from the feeder benchmark and sit outside the coefficient grid. In the five-minute metro, P95 spanned **4.08–56.55 minutes** across α and γ at β = 0 and **3.41–3.50 minutes** at β = 1.4. This interaction matters when estimating the coefficients from observations.

| Explore | Results |
|---|---|
| Waits and full cabins across all parameter combinations | [12-page figure atlas](scenarios/flesser-bus-mdg/results/sensitivity/sensitivitaet.pdf) · [Results and interpretation](scenarios/flesser-bus-mdg/results/sensitivity/auswertung.md) |
| Which coefficients drive each outcome? | [Main effects and interactions](scenarios/flesser-bus-mdg/results/sensitivity/einfluss.png) · [Paired effect sizes](scenarios/flesser-bus-mdg/results/sensitivity/paired-effects.csv) · [Variance shares](scenarios/flesser-bus-mdg/results/sensitivity/variance.csv) |
| How often does someone let a cabin pass? | [Free places, queues and confirmed deferrals](scenarios/flesser-bus-mdg/results/sensitivity/einstieg.png) |
| Reanalyse or run another case | [243 cell means and seed ranges](scenarios/flesser-bus-mdg/results/sensitivity/cells.csv) · [Raw run metrics](scenarios/flesser-bus-mdg/results/sensitivity/runs.csv) · [Additional metro runs](scenarios/flesser-bus-mdg/results/sensitivity/metro-detail.csv) · [Reproduction commands](scenarios/flesser-bus-mdg/README.md#sensitivity-of-stochastic-boarding) |

</details>

## Model features

| | |
|---|---|
| **Deterministic cabins** | One vehicle per departure, run by the SBB engine without delay. Cabins never bunch or wait. |
| **Real stations** | Alighting and boarding windows relative to the cabin's arrival, keyed random service times, parallel boarding of several cabins from one queue. |
| **Cabin sharing** | Capacity-only boarding, local step limits and stochastic acceptance with configurable queue pressure. [Compare the rules](#how-full-will-the-next-cabin-be) |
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

All four boarding settings serve the same FIFO queue. In the stochastic model, each person waiting behind the front passenger adds β/C to the log odds of accepting the next place, where C is cabin capacity. The same random draw applies to every place during a cabin visit.

| Page | What you find there |
|---|---|
| [Queueing models](docs/queueing-models.md) | FIFO, waiting time, step and stochastic rules, configuration, and the probability of a full departure |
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

### Comparing the two Sioux Falls alignments

The site comparison uses one operating plan on each alignment. L1-West connects South, Middle and North over 3.85 km. The Southeast alignment connects Avera, Lowell and Lewis over 2.35 km. Both use the regular monocable gondola (`MDG`), with eight seats, an eight-second cabin interval and a rope speed of 6 m/s. These are planning assumptions for the proposed lines. [Technology and station windows](docs/configuration.md#technologies)

Use the default stochastic boarding coefficients (α = 2.6, β = 1.4, γ = 4) and the existing full-population Sioux Falls routing settings. **Boarding** decides whether the next passenger can take a place in the open cabin. **Capacity learning** lets SwissRailRaptor use boarding conditions observed in earlier iterations when routing future trips. The Sioux Falls comparison enables it with `swissRailRaptor.useCapacityConstraints=true`. [Capacity learning and population samples](docs/limitations.md#capacity-learning)

Updating this comparison requires **two new runs**, one per alignment. Each uses the v2026.4 bus network, the same equilibrium input plans, seed 4711, full demand and a final iteration of 500. The corresponding capacity-only runs supply the FIFO comparisons for each alignment. The shared bus-only run supplies the reference for mode share. The five-technology study answers a separate question. [Original west alignment and technology study](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/siouxfalls-cablecar-first-line.md)

The [Sioux Falls cable car study](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar) is maintained in its own
repository, with [provenance for the scenario and figure scripts](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/PROVENANCE.md).
The study's [historical run results](https://github.com/TUBS-IVS/matsim-siouxfalls-cablecar/blob/main/docs/siouxfalls-v2-runs.md)
record their own run context.

## Status

In this source revision, boarding stops use stochastic sharing by default. When upgrading a 2026.4 scenario that relied on capacity-only boarding, set `boardingModel=fifo`. A 2026.4 stochastic configuration that relied on its implicit β of 2.8 can retain that value explicitly. [Release notes and figures](docs/releases/2026.4.md)
The contrib targets MATSim 2026.0 and Java 25. Capacity learning in SwissRailRaptor is off by default; it is not
supported with samples. With it on, a local workaround covers
[matsim-org/matsim-libs#5236](https://github.com/matsim-org/matsim-libs/issues/5236) until MATSim contains the fix; see
[known limitations](docs/limitations.md).

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable cars into public transit:
Operational capacity limits due to passenger queuing at stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)

## License

GPL-2.0-or-later, see [LICENSE](LICENSE).
