# Provenance of the calibration scripts

`calibrate.py` and `test_calibrate.py` are copies of `python/calibrate.py` and `python/test_calibrate.py` of the
sibling repository `matsim-siouxfalls-ptopt`, commit `a580ee21af6e`. They were read with `git show`; the
sibling repository was not changed.

## Changes to the copy

- `ROOT` is two levels up (`scripts/calibration/`). `CONFIG` is `scenarios/siouxfalls/config.xml`. The runner jar is the one
  `target/cablecar-*-runner.jar` (`runner_jar`; none or several stop the script; build: `./mvnw -o -B -Prunner -DskipTests package`).
- The runner is called through matsim-tools' `custom_cli` (`runner_command`):
  `java <jvm args> -jar <jar> run --no-cablecar --config ... --yaml ... --output ... --runId ... <args>`.
  `--yaml` and `--output` are made absolute, because the runner resolves `--config:` overrides relative to the
  config file.
- Start constants are car -0.246 and pt +0.052; checked: they equal the `constant` values of the car and pt
  `modeParams` in `scenarios/siouxfalls/config.xml` (walk 0.0). `TARGET` is unchanged: car 0.6390,
  pt 0.2642, walk 0.0968.
- Every run gets `--config:swissRailRaptor.useCapacityConstraints=true` (design spec 8.4).
- `--warm-start` is passed to the first run as `--plans`. Without it, the first run keeps the plans of the config
  (the ptopt default, the newest 3000-iteration equilibrium on the 2014 network, is gone with `find_equilibrium_plans`).
  Later runs chain the output plans of the previous run with `--config:plans.inputPlansFile=<absolute path>`,
  which wins over `--plans`.
- `use_jdk25` keeps a JAVA_HOME that already names a JDK 25 and always puts its `bin` first on the PATH.
- The study metadata records `warm_start: null` for a start without `--warm-start`.
- Tests: the two `bench_threads` tests are dropped (that module is not part of this copy); the command-line tests
  follow the new defaults, and new tests cover the runner command, `--plans`, and the capacity learning argument.
- Not changed: the stop rule, the annealed-run drift estimate, the damping, the progress plot and the study files.

## Dependencies

`requirements.txt` pins the versions of the sibling's `.venv` (read from the `*.dist-info` folder names):
`matsim-tools==0.0.22`, `optuna==5.0.0`, `optuna-dashboard==0.21.0`, `pandas==3.0.6`, `numpy==2.5.3`,
`matplotlib==3.11.2`, `pytest==9.1.1` and their dependencies. Python 3.13 was used here.
