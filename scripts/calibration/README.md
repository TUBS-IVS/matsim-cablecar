# Calibration of the Sioux Falls base

`calibrate.py` calibrates the mode constants of car and pt (walk stays 0) of `scenarios/siouxfalls/config.xml`
to the modal split of Chakirov and Fourie (2014), Tab. 10, Case 1: car 0.6390, pt 0.2642, walk 0.0968. Each
run is the base run of the runner (`--no-cablecar`) with capacity learning on. Runs are chained: a run starts
from the plans of the previous one. See `PROVENANCE.md` for what differs from the sibling repository.

## Set up (once)

From the repository root:

    python -m venv .venv
    .venv/Scripts/pip install -r scripts/calibration/requirements.txt
    ./mvnw -o -B -Prunner -DskipTests package

The script finds a JDK 25 by itself (`JAVA_HOME` if it names one, else `C:\Program Files\Eclipse Adoptium\jdk-25*`).

## Test

    .venv/Scripts/python -I -m pytest scripts/calibration/test_calibrate.py

## Dry run (a few minutes)

    .venv/Scripts/python scripts/calibration/calibrate.py --name dryrun --iterations 2 --trials 1

It writes `calibration/dryrun/runs/000/000.output_trips.csv.gz` and the constants of the run in
`calibration/dryrun/params/run0.yaml` (the constants of the next run, `run1.yaml`, are written when a second run starts).
`calibration/` is git-ignored.

## The real study (Task 18)

    .venv/Scripts/python scripts/calibration/calibrate.py --name base-case1 --iterations 500 --trials 15 --lr adaptive --threads 8

- `--name` is the study directory under `calibration/`. A study of the same name is resumed; the settings in its
  `study.json` must then match, otherwise the script stops.
- `--warm-start <plans>` starts the first run from the given plans (passed as `--plans`); without it, from the
  plans of the config. `--asc-car` and `--asc-pt` set other start constants (default -0.246 and +0.052).
- The study ends when every mode is within +-0.5 pp of the target and the selected plans have settled (drift
  at most 0.3 pp in the 50 iterations before the annealer's switch-off), or after `--trials` runs.
- Start it in the background and keep the console output; it prints one line per run with shares, constants and drift.

All options of `calibrate.py`:

| Option | Default | Meaning |
|---|---|---|
| `--name` | `asc-case1-v2` | Study name, the directory under `calibration/`. |
| `--config` | `scenarios/siouxfalls/config.xml` | The MATSim scenario config. |
| `--iterations` | 400 | MATSim iterations per calibration run. |
| `--trials` | 15 | Upper bound on the number of runs. |
| `--lr` | `fixed` | `fixed` keeps the rate constant, `adaptive` halves it when the sign of an update changes. |
| `--lr-base` | 0.5 | The (initial) rate of the ASC updates. |
| `--asc-car` | -0.246 | Initial ASC of car. |
| `--asc-pt` | 0.052 | Initial ASC of pt. |
| `--threads` | 1 | `global.numberOfThreads`, the replanning threads. |
| `--qsim-threads` | 1 | `qsim.numberOfThreads`, the mobsim threads. |
| `--jvm-args` | `-Xmx8g` | JVM arguments of the runs. |
| `--warm-start` | none | Initial plans of the first run, passed as `--plans`. |

## Watching it

- Console: one `[Run nnn]` line per finished run.
- `calibration/<name>/progress.png`: mode shares over all chained iterations and the constants per run, redrawn
  after every run.
- `calibration/<name>/runs/<nnn>/`: the output of run nnn (`<nnn>.modestats.csv`, `<nnn>.output_trips.csv.gz`,
  `<nnn>.output_plans.xml.gz`); `calibration/<name>/params/run<n>.yaml`: the constants of run n.
- Dashboard of the study database, in a second terminal:
  `.venv/Scripts/optuna-dashboard sqlite:///calibration/<name>/<name>.db` (the file name is the one the tool
  created in the study directory; check with `ls calibration/<name>`).
