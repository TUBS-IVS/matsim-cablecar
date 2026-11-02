# How matsim-cablecar works

[← Documentation index](../README.md)

These pages explain every part of the cable car contrib: what it does, in plain words first, and then exactly where and how the code computes it, with the classes, methods, formulas and the tests that fix the behaviour. The user pages ([Model](../model.md), [Configuration](../configuration.md), [Analysis](../analysis.md), [Costs](../costs.md), [Samples](../samples.md), [Dashboard](../dashboard.md)) say how to use the contrib; these pages say how it works inside.

## The story of one run, in plain words

A MATSim run simulates a day of a city: every simulated person (an *agent*) has a plan for the day and travels by car, bus or on foot. The contrib adds aerial cable cars to that city.

1. **Building the cable car.** Before the day starts, the contrib reads the cable car file: the stations, the lines, how often a cabin comes (the *headway*), how big the cabins are. It turns this into ordinary MATSim public transport — links, stops and a timetable — so that the route planner can offer the cable car like any bus. → [Input and supply](2-input-and-supply.md)
2. **At the station.** During the simulated day, people walk to a station and queue. Cabins arrive one after another, open their doors for a few seconds, people get out and in one at a time, and the cabin leaves. The contrib decides, second by second, who boards which cabin, when a cabin is full, and who has to wait outside a full waiting area. → [Station and cabins](1-station-and-cabins.md)
3. **Measuring.** While the day runs, every boarding and every waiting person is written down as an *event* (a timestamped message). After each simulated day, the contrib turns these events into waits, queues, level of service, loads and transfers. → [Analysis and KPIs](3-analysis-and-kpis.md)
4. **Money and energy.** From the timetable and the riders, the contrib computes what the cable car and the buses cost per day, how much electricity the cable car uses, and how much fare money comes in. → [Costs, energy and fare](4-costs-energy-fare.md)
5. **Seeing it and setting it.** All settings live in the MATSim config and two XML files; a dashboard shows the results in SimWrapper; small population samples are scaled up so that queues keep their real size. → [Dashboard, samples and configuration](5-dashboard-samples-config.md)

## Pages

| Page | What it covers |
|---|---|
| [1 Station and cabins](1-station-and-cabins.md) | The stop service: windows, service times, queue order, parallel boarding, sharing rule, close reasons, waiting area and walk-in, companions in samples, the SBB engine integration, the events it writes. |
| [2 Input and supply](2-input-and-supply.md) | The cable car file and its DTD, technologies and presets, cabins and headway, how links, stops, routes and departures are built, transfer times, and every validation rule. |
| [3 Analysis and KPIs](3-analysis-and-kpis.md) | From events to queues, waits, level of service, rides, transfers, mode before, loads; the output files and charts; the evaluation settings; re-analysis of a finished run. |
| [4 Costs, energy and fare](4-costs-energy-fare.md) | The cost parameter file, the cost model of cable cars and buses, the energy model, fare charging, revenue by line, fare classes and the routing surcharge. |
| [5 Dashboard, samples and configuration](5-dashboard-samples-config.md) | The config group and its parameter sets, how the contrib is installed, population samples end to end, the runner, and the SimWrapper dashboard. |

## How to read a page

Every page starts with **In plain words**, a short story without class names. Every feature then has the same parts: *In plain words*, then *Under the hood* — where (classes and methods, written relative to `org.matsim.contrib.cablecar`), how it is computed (step by step, with every formula and constant), inputs and outputs, when it runs, the tests that pin it, and its limits. A **Discrepancies found** section at the end of a page lists where a user page and the code disagreed when the page was written.
