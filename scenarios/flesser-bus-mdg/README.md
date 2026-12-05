# Feeder queues at a gondola station

A full bus arrives every minute. Eighty people get off together at station A and transfer to an eight-seat gondola line with an eight-second cabin interval. By 08:30, all 60 buses have arrived and 1,194 people are still waiting. The last of the 4,800 passengers boards during the next 20 minutes.

![The feeder route and the first five bus arrivals at the gondola station](results/scenario.png)

The checked-in inputs select `boardingModel=fifo` to reproduce this published capacity benchmark. The study script also generates the other scheduled-feeder cases from Flesser, Shalaby & Friedrich. Each case has a single feeder service, one boarding station and one destination. The bus, BRT and metro comparison below includes the contrib's default stochastic boarding rule. [Flesser et al. (2024), Figs. 3–4 and Tables 4–5](https://doi.org/10.1016/j.jpubtr.2024.100094)

## Run the bus example

From the repository root, build the runner with JDK 25 and run the supplied config. The bus example needs only Java and the Maven wrapper. In a POSIX shell, use `./mvnw` in place of `.\mvnw.cmd`.

```powershell
.\mvnw.cmd -Prunner -DskipTests package
java -jar target/cablecar-2026.4-runner.jar run --config scenarios/flesser-bus-mdg/config.xml --output output/feeder-bus --iterations 0
```

Open `output/feeder-bus/ITERS/it.0/0.cablecar_queue_per_minute.csv` and select station `A`, route `AB`. Minute 450 starts at 07:30. Minute 509 ends at 08:30. The columns `waitingAtEnd` and `maxWaiting` give the queue at minute end and the largest queue during that minute. The companion file `0.cablecar_feeder_arrivals.csv` records 60 bus visits with 80 transfers each.

To check the transfers and write the comparison CSV for your run, use Python 3.11 or later. [Reference output for the bus case](results/bus-queue-comparison.csv)

```powershell
python scenarios/flesser-bus-mdg/compare.py output/feeder-bus
```

## From a queue to a station footprint

The regular-bus curve in Fig. 3 of the paper reaches about 1,200 waiting passengers at the end of the peak hour. The simulation also records what happens between those observations.

| Measurement | Regular bus → MDG |
|---|---:|
| Largest queue at minute end | 1,194 people |
| Corresponding waiting area at 0.30 m² per person | 358.2 m² |
| Published planning figure, Table 5 | ≥ 360 m² |
| Largest queue immediately after a bus arrival | 1,251 people |
| Waiting area at that instant | 375.3 m² |
| Mean / 95th-percentile individual wait | 10.35 / 19.35 min |

All passengers transfer at the same coordinates on two MATSim links connected by a zero-distance transfer leg. The buses release passengers as a batch, and there are no independent walk-in arrivals. The scheduled feeder trip takes 210 s. The cable-car section takes 60 s. Boarding continues after the peak hour until everyone reaches station B. Passenger waits run from queue entry to the start of boarding. The paper derives waiting time from the aggregate queue. The floor area is calculated after the run from the observed queue.

## Explore the 24 published operating points

The four cable-car systems each receive six different feeder services. Each cell below gives the feeder headway in minutes. Every feeder vehicle arrives full and everyone transfers.

| Cable car | Seats per cabin | Cabin interval | Seats/h/direction | Bus (80) | Articulated bus (100) | BRT (200) | Tram (500) | Subway (900) | Commuter rail (1,200) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Monocable (MDG) | 8 | 8 s | 3,600 | 1 | 2 | 3 | 7.5 | 15 | 20 |
| Bicable (BDG) | 15 | 12 s | 4,500 | 1 | 1 | 3 | 5 | 10 | 15 |
| Tricable (TDG) | 35 | 21 s | 6,000 | 1 | 1 | 3 | 5 | 7.5 | 10 |
| Tri-Line (TDG-TRI) | 20 | 9 s | 8,000 | 1 | 1 | 2 | 3 | 5 | 7.5 |

The timetable and cabin sizes reproduce the paper's directional capacities. The example supplies the individual service times needed by MATSim. Boarding takes 0.9 s per person for MDG, BDG and TDG, and 0.8 s for Tri-Line. Alighting takes 0.5 s per person. Boarding windows overlap and last 16, 24, 42 and 20 s respectively. The queue starts empty. The first feeder arrives in the minute corresponding to its first headway, and the remaining vehicles follow the timetable. The synthetic grid supplies the same fixed feeder travel time for all six modes.

![Minute-end and within-minute queues for six feeder services and four cable-car systems](results/queues.png)

The study checks scheduled vehicle arrivals, batch sizes, passenger transfers, cabin loads, the minute-by-minute queue balance and arrival at the destination. All 136,400 passenger journeys across the 24 cases completed. The area comparison uses the paper's rounded planning figures. Values printed as approximately zero are stored as zero in the summary CSV. [Waiting areas](results/areas.png) · [Individual waiting times](results/waits.png) · [Results by operating point](results/systems.csv) · [All 1,440 peak-hour minutes](results/minutes.csv)

### Reproduce the series and figures

Run the series with the same runner jar and Python 3.11 or later. The study writes one `input/` and one `run/` directory per operating point, plus `systems.csv` and `minutes.csv` at the top level. Running the command again in the same directory rechecks completed cases. Use a fresh directory after changing the inputs or model.

```powershell
python scenarios/flesser-bus-mdg/study.py output/feeder-study --jar target/cablecar-2026.4-runner.jar
python -m pip install -r scripts/figures/requirements.txt
python scenarios/flesser-bus-mdg/plots.py output/feeder-study
python scripts/figures/feeder_queue.py --source output/feeder-bus/bus-queue-comparison.csv --out output/feeder-bus/comparison.png
```

To vary one operating point, generate its inputs and point the Java runner at the new config. The following command generates the tricable subway case. [Generator](generate.py) · [Contrib analysis fields](../../docs/analysis.md)

```powershell
python scenarios/flesser-bus-mdg/generate.py output/feeder-subway/input --system TDG --feeder subway
```

## Stochastic sharing comparison

The regular-bus example compares capacity-only FIFO (sharing disabled) and three sharing rules at station A. Each run uses the checked-in network, population, feeder schedule, cabin timetable and service times. The observation period ends at 10:03 instead of 09:30 so that passengers still waiting after 09:30 can finish with the existing cabin service. The step rule uses the contrib's illustrative leisure settings (party size 2, short queue through 5, full from 20). Both random variants use alpha 2.6 and gamma 4.0. This archived overload comparison uses β = 0 and a high-pressure setting of β = 2.8. The feeder benchmark below uses the contrib default of 1.4. These are demonstration coefficients. [Model and parameter definitions](../../docs/model.md#stochastic-sharing)

Each variant ran with the same five MATSim seeds, 4711 through 4715. All 4,800 people completed the transfer and alighted at station B in every run. The occupancy columns cover every departure in the fixed interval 07:30–08:30 (450 per run, including empty cabins). Passenger waits cover the whole cohort, including those boarding after 08:30. The table shows arithmetic means of the five run statistics.

| Boarding rule | Mean load / 8 | Full departures | Waiting at 08:30 | Mean wait | 95th-percentile wait | Minutes to clear after 08:30 |
|---|---:|---:|---:|---:|---:|---:|
| FIFO · capacity only | 7.98 | 99.56% | 1,194 | 10.35 min | 19.35 min | 20.0 |
| Step rule | 7.98 | 99.56% | 1,194 | 10.35 min | 19.35 min | 21.0 |
| Random, beta = 0 | 4.85 | 19.24% | 2,605 | 35.67 min | 67.09 min | 70.8 |
| Random, beta = 2.8 | 7.98 | 99.56% | 1,194 | 10.35 min | 19.35 min | 20.4 |

With beta zero, the mean passenger wait ranged from 33.59 to 36.89 minutes across seeds. Queue pressure brought the mean wait down by 25.32 minutes relative to this otherwise identical model. The step and pressure rules yield nearly identical peak-hour results because the bus arrivals rapidly build a persistent queue. They differ near the end as demand subsides. This overloaded case demonstrates their operational consequences. To estimate the coefficients, observe cabin visits across short and intermediate queues, including cabins leaving with free places while people are ready to board.

![Observed station queue, occupancy at departure and individual waiting times](results/sharing/operations.png)

The second figure shows the probability implied by each rule when a cabin **arrives** with through passengers, there is enough time for boarding, and one person stands at the head. For example, with seven already aboard, four waiting behind the head raise the chance of taking the eighth place from about 20% to 50% in the pressure model. It is an illustration of the equation. It is separate from the departure counts observed at the origin in the first figure.

![Probability of accepting each place for different queue lengths](results/sharing/probabilities.png)

At 08:49:52 FIFO dispatched eight, the step rule seven and the pressure model eight in every seed. At 08:50:00 FIFO dispatched eight, the step rule four and the pressure model six to eight. This difference is visible at individual departures even though all three dispatched 448 full cabins out of 450 in the peak hour.

![Passenger counts by departure around 08:50](results/sharing/departures.png)

[All figures as a vector PDF](results/sharing/sharing-comparison.pdf) · [Per-run metrics](results/sharing/runs.csv) · [Occupancy counts](results/sharing/occupancies.csv) · [Minute-end queues](results/sharing/queues.csv) · [Waiting-time distributions](results/sharing/waits.csv) · [Cabin-level detail around 08:50](results/sharing/last-departures.csv)

To reproduce, use JDK 25 and the runner built above. Give the run command a fresh working directory. It writes one complete MATSim config and cable car file per case. Omit `--jar` to reanalyse the existing runs. Regenerating the plots needs the figure dependencies listed above.

```powershell
python scenarios/flesser-bus-mdg/sharing_study.py output/sharing-bus --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/sharing
python scenarios/flesser-bus-mdg/sharing_plots.py scenarios/flesser-bus-mdg/results/sharing
```

## Bus, BRT and metro feeder benchmark

The benchmark runs capacity-only FIFO, the local step rule and both stochastic variants with regular services every **10, 7.5 and 5 minutes**. All feeders start at 07:30 and deliver passengers for one hour. The gondola has eight places and departs every eight seconds. Holding the passengers per arrival fixed means that moving from a 10-minute to a 5-minute headway doubles the hourly demand.

| Feeder | Vehicle capacity | Assumed transfers per arrival | Transfers per hour at 10 / 7.5 / 5 min |
|---|---:|---:|---:|
| Bus | 80 | 20 | 120 / 160 / 240 |
| BRT | 200 | 50 | 300 / 400 / 600 |
| Metro | 900 | 225 | 1,350 / 1,800 / 2,700 |

Vehicle sizes follow the published feeder example. The selected intervals span urban service examples. Vancouver's RapidBus offers peak service every ten minutes or better. Metro de Medellín reported off-peak intervals of 5 min 45 s on line A and around 7 min on line B. The three intervals are controlled experiment settings. [Flesser et al.](https://doi.org/10.1016/j.jpubtr.2024.100094) · [TransLink RapidBus](https://www.translink.ca/schedules-and-maps/rapidbus) · [Metro de Medellín service intervals](https://www.metrodemedellin.gov.co/al-dia/noticias/con-los-nuevos-trenes-mejoro-la-frecuencia-en-horas-pico-y-valle)

The default transfer cohort equals one quarter of vehicle capacity. This is a scenario assumption that can be replaced with passenger counts. Only the connecting passengers are simulated. They enter the gondola queue together after alighting, as in the original experiment. Real walking distances, arrival delays and passengers arriving independently could spread or overlap these pulses.

Each operating point has two deterministic controls (FIFO and step, seed 4711) and two stochastic variants with the same five seeds (4711–4715). The benchmark checks each feeder visit, the expected cohort size, passenger identities, boardings, alightings and queue balance. It measures the passengers still waiting immediately before the next feeder's cohort arrives. Occupancy is computed over all gondolas carrying at least one member of the cohort, through the final transfer. This denominator makes runs with long empty intervals comparable. The earlier reference comparison reports all scheduled peak-hour departures.

All 92,040 transfers completed across 108 runs, including the nine capacity-only FIFO controls. The table shows the 95th percentile of passenger waiting times in the five-minute timetable, averaged over runs of each rule.

| Feeder | FIFO · capacity only | Step rule | Random without pressure | Default pressure, β = 1.4 |
|---|---:|---:|---:|---:|---:|
| Bus | 0.17 min | 0.50 min | 0.44 min | 0.29 min |
| BRT | 0.64 min | 0.85 min | 1.23 min | 0.71 min |
| Metro | 3.41 min | 3.43 min | 16.14 min | 3.44 min |

With 225 transfers per metro train and no queue pressure, the station cleared every queue before the next train at 7.5-minute intervals. At five-minute intervals, people from the previous train were still waiting at every subsequent arrival in all five runs. FIFO, the step rule and stochastic sharing with pressure cleared every queue before the next train. Smaller cohorts reveal how these two rules differ. With a bus every five minutes, occupied cabins averaged 5.71 passengers under FIFO, 3.08 under the step rule and 4.53 with default stochastic pressure.

[Two figures as PDF](results/feeder-benchmark/benchmark.pdf) · [Comparison by operating point](results/feeder-benchmark/comparison.csv) · [Per-run metrics](results/feeder-benchmark/runs.csv) · [Minute-end queues and peaks](results/feeder-benchmark/queues.csv) · [Queue events during the first three intervals](results/feeder-benchmark/pulses.csv)

![Passenger waiting times and cabin loads across feeder timetables](results/feeder-benchmark/comparison.png)

![Queue build-up and clearance in the five-minute timetable](results/feeder-benchmark/pulses.png)

Run the full benchmark with the JDK 25 runner and the Python figure dependencies. Omit `--jar` to reanalyse existing simulations. The generated inputs and each complete MATSim config remain in the working directory.

```powershell
python scenarios/flesser-bus-mdg/feeder_benchmark.py output/sharing-feeders --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/feeder-benchmark
python scenarios/flesser-bus-mdg/feeder_benchmark_plots.py scenarios/flesser-bus-mdg/results/feeder-benchmark
```

To try a measured transfer count, select any subset of modes and headways. This example compares two metro schedules with 160 transfers per train and sets the pressure coefficient to 1.4. The stochastic control always uses beta zero.

```powershell
python scenarios/flesser-bus-mdg/feeder_benchmark.py output/metro160 --jar target/cablecar-2026.4-runner.jar --results output/metro160-results --feeders metro --metro-transfers 160 --headways 10 5 --beta 1.4
python scenarios/flesser-bus-mdg/feeder_benchmark_plots.py output/metro160-results
```

## Sensitivity of stochastic boarding

The full factorial experiment runs all 27 combinations of alpha (1.6, 2.6, 3.6), beta (0, 1.4, 2.8) and gamma (3, 4, 5) on each of the nine feeder timetables above. The five paired MATSim seeds capture variation in the cabin-level draws. Each timetable also has one deterministic step-rule reference. Six additional beta values (0.025, 0.05, 0.1, 0.2, 0.35 and 0.7) resolve the transition to persistent waiting at the five-minute metro with default alpha and gamma. These levels are experimental settings.

The high-pressure supplement adds 60 runs at the five-minute headway with β = 5.6, 11.2, 22.4 and 320. At β = 320, the least favourable positive-pressure case (seven seats occupied and one person behind the head) scores 2.6 − 4 + 320/8 = 38.6. Even the largest representable uniform draw below 1 has log odds below 36.74. Increasing β further therefore gives identical boarding decisions, including for the last person in the queue, where the pressure term is always zero. The supplement uses the same seeds and is separate from the factorial variance analysis. [Run-level results](results/sensitivity/pressure-limit.csv) · [Full-cabin and deferral curves](../../docs/img/boarding-occupancy.png)

```powershell
python scenarios/flesser-bus-mdg/sharing_sensitivity.py output/boarding-pressure-limit --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/sensitivity --pressure-limit
python scripts/figures/boarding_study.py
```

[Results and interpretation](results/sensitivity/auswertung.md) · [Twelve-page figure atlas](results/sensitivity/sensitivitaet.pdf) · [All parameter combinations and seed ranges](results/sensitivity/cells.csv) · [Paired changes between levels](results/sensitivity/paired-effects.csv) · [Main effects and interactions](results/sensitivity/variance.csv)

To reproduce with JDK 25 and the figure dependencies, run the commands below. The optional `--benchmark output/sharing-feeders` reuses the nine inputs and 99 validated step and stochastic runs of the preceding benchmark. The separate `--fifo-reference` analysis reads its nine capacity-only runs. Without `--benchmark`, the script generates inputs and runs the controls in its own work directory. The FIFO points appear in the operating and boarding comparisons and have no sharing coefficients. [FIFO measurements](results/sensitivity/fifo-reference.csv)

Existing run outputs can be reanalysed by omitting `--jar`. Each new simulation keeps the passenger file and the raw MATSim events. Graphs, animations and geometry exports for individual simulations are disabled.

```powershell
python scenarios/flesser-bus-mdg/sharing_sensitivity.py output/sensitivity --benchmark output/sharing-feeders --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/sensitivity --workers 4
python scenarios/flesser-bus-mdg/sharing_sensitivity.py output/sensitivity --benchmark output/sharing-feeders --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/sensitivity --workers 4 --metro-detail
python scenarios/flesser-bus-mdg/sharing_sensitivity.py output/sensitivity --benchmark output/sharing-feeders --jar target/cablecar-2026.4-runner.jar --results scenarios/flesser-bus-mdg/results/sensitivity --fifo-reference
python scenarios/flesser-bus-mdg/sensitivity_plots.py scenarios/flesser-bus-mdg/results/sensitivity
```

Each stochastic cell is the arithmetic mean of five per-run statistics. Waiting is measured from queue entry to service start. Full and partially filled departures use occupied cabins as their denominator. A person still waiting at departure has entered the queue and has yet to start boarding any cabin, including other cabins boarding in parallel. Confirmed deferrals match a personal deferred-service event on a cabin closing for the sharing limit to subsequent boarding of another cabin. They provide a lower bound. Carryover counts the passengers still waiting immediately before a new feeder cohort arrives.

The variance decomposition uses the equally weighted 27 cell means for each feeder, timetable and outcome. Each main effect is its marginal mean minus the grand mean. Higher-order terms subtract the contributing lower-order effects from each marginal mean. The percentages describe variation within the chosen grid. Within-cell variation across seeds is exported separately. The six additional metro settings and the deterministic reference are excluded from this calculation. Paired contrasts report changes both with the other two parameters fixed at their defaults and averaged over their nine combinations.
