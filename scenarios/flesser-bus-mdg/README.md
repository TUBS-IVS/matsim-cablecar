# Feeder queues at a gondola station

A full bus arrives every minute. Eighty people get off together at station A and transfer to an eight-seat gondola line with an eight-second cabin interval. By 08:30, all 60 buses have arrived and 1,194 people are still waiting. The last of the 4,800 passengers boards during the next 20 minutes.

![The feeder route and the first five bus arrivals at the gondola station](results/scenario.png)

The checked-in inputs run this regular-bus case directly. The study script also generates the other scheduled-feeder cases from Flesser, Shalaby & Friedrich. Each case has a single feeder service, one boarding station and one destination. [Flesser et al. (2024), Figs. 3–4 and Tables 4–5](https://doi.org/10.1016/j.jpubtr.2024.100094)

## Run the bus example

From the repository root, build the runner with JDK 25 and run the supplied config. The bus example needs only Java and the Maven wrapper. In a POSIX shell, use `./mvnw` in place of `.\mvnw.cmd`.

```powershell
.\mvnw.cmd -Prunner -DskipTests package
java -jar target/cablecar-2.0.0-runner.jar run --config scenarios/flesser-bus-mdg/config.xml --output output/feeder-bus --iterations 0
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
python scenarios/flesser-bus-mdg/study.py output/feeder-study --jar target/cablecar-2.0.0-runner.jar
python -m pip install -r scripts/figures/requirements.txt
python scenarios/flesser-bus-mdg/plots.py output/feeder-study
python scripts/figures/feeder_queue.py --source output/feeder-bus/bus-queue-comparison.csv --out output/feeder-bus/comparison.png
```

To vary one operating point, generate its inputs and point the Java runner at the new config. The following command generates the tricable subway case. [Generator](generate.py) · [Contrib analysis fields](../../docs/analysis.md)

```powershell
python scenarios/flesser-bus-mdg/generate.py output/feeder-subway/input --system TDG --feeder subway
```
