# matsim-cablecar

Urban aerial cable cars (gondola lifts) for MATSim.

A cable car runs as a regular public transport line with many small vehicles.
The SBB deterministic transit engine executes it exactly on schedule, and
SwissRailRaptor routes passengers through it like any other line. A custom
transit stop handler adds what a gondola station needs: fixed boarding windows,
finite cabin capacity and per-passenger boarding and alighting times. An
event-based analysis evaluates the station queues with the level-of-service and
area rules of Flesser, Shalaby & Friedrich (2024). The alignment, towers and
heights can be exported as GeoJSON and as cabin trajectories for visualization.

## Status

Design phase, no code yet. The design spec lives in `docs/superpowers/specs/`.

- Target: MATSim 2026.0, Java 25
- First test case: a small grid scenario
- First larger application: the Sioux Falls scenario

## Reference

Flesser, M., Shalaby, A., Friedrich, B. (2024): Integration of urban aerial cable
cars into public transit: Operational capacity limits due to passenger queuing at
stations. *Journal of Public Transportation* 26, 100094.
[doi:10.1016/j.jpubtr.2024.100094](https://doi.org/10.1016/j.jpubtr.2024.100094)
