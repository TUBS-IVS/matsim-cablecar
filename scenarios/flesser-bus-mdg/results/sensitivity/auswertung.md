# How sensitive are gondola loads to the boarding parameters?

With 225 passengers transferring from a metro every five minutes, the queue cleared before every subsequent train in all five runs at β = 0.2. At β = 0 it persisted between every pair of trains. The pressure needed to clear a queue depends on the arrival pattern, cabin service and willingness to share. [Twelve-page figure atlas](sensitivitaet.pdf) · [243 operating points and parameter combinations](cells.csv) · [Paired effects](paired-effects.csv)

## How often do occupied cabins depart full?

Each percentage uses occupied departures as its denominator. Under the default, 86.4% of occupied cabins departed full after a metro arrival, compared with 12.1% with the regular bus. Both feeders ran every five minutes. Each metro brought 225 transferring passengers and each bus brought 20.

| Feeder | [Capacity-only FIFO](fifo-reference.csv) | Step rule | Random, β = 0 | **Default, β = 1.4** | Stronger pressure, β = 2.8 |
|---|---:|---:|---:|---:|---:|
| Bus | 42.9% | 0.0% | 9.1% | **12.1%** | 18.9% |
| BRT | 78.6% | 40.0% | 13.8% | **54.0%** | 62.0% |
| Metro | 93.1% | 79.7% | 19.4% | **86.4%** | 89.6% |

![Waiting times and full departures for all nine feeder timetables](betriebsvergleich.png)

For the metro, the share of passengers confirmed to have taken another cabin after a sharing closure fell from 16.38% at β = 0 to 0.50% at β = 1.4 and 0.09% at β = 2.8. The corresponding values were 10.67%, 5.42% and 2.33% for the bus, and 14.67%, 1.80% and 0.40% for BRT. With the bus at β = 2.8, about 33% of occupied cabins still departed partly full with passengers waiting. [Cabin loads and passenger deferrals](einstieg.png)

## Does every occupied cabin ever depart full?

Across 60 additional runs, β ranged from 5.6 to 320 at α = 2.6 and γ = 4. At β = 320, the five-run averages were **38.7%** full for the bus, **67.6%** for BRT and **91.9%** for the metro. At this setting an available place is effectively certain to be accepted while someone stands behind the front passenger. For the last person in a wave, the pressure term falls to zero. Overlapping boarding windows and the time available before departure also affect the load. The queue cleared before the next feeder in all 60 runs. [Additional runs](pressure-limit.csv) · [Occupancy through saturation](../../../../docs/img/boarding-occupancy.png)

## When does the queue persist until the next metro?

The table averages the run-level 95th-percentile time from queue entry to the start of boarding. Each of the five runs had eleven subsequent metro arrivals, giving 55 opportunities to observe a queue left by the preceding train. All rows use α = 2.6 and γ = 4.

| Queue pressure β | 95th-percentile wait | Subsequent trains arriving with a queue |
|---:|---:|---:|
| 0 | 16.14 min | 55 of 55 |
| 0.025 | 7.21 min | 55 of 55 |
| 0.05 | 5.21 min | 50 of 55 |
| 0.10 | 4.34 min | 2 of 55 |
| 0.20 | 3.88 min | 0 of 55 |
| 0.70 | 3.51 min | 0 of 55 |
| **1.40** | **3.44 min** | **0 of 55** |
| 2.80 | 3.41 min | 0 of 55 |

At β = 0.10, both remaining queues occurred in one run and held at most nine passengers. Above β = 0.20, pressure continued to shorten waits within individual waves. These thresholds describe the tested demand and seeds. [Metro pressure sweep](metro-druck.png)

## How do willingness to share and crowding interact?

At β = 0, the nine combinations of α and γ produced 95th-percentile waits of **4.08–56.55 minutes** for the five-minute metro. At β = 1.4 the range narrowed to **3.41–3.50 minutes**. High queue pressure can therefore make waiting times insensitive to comfort parameters under heavy demand.

The pairs (α, γ) = (1.6, 3), (2.6, 4) and (3.6, 5) all give about a 20% chance of accepting the last place at zero pressure. Their acceptance probabilities differ at lower occupancies. The three simulated 95th-percentile waits were **25.15**, **16.14** and **10.63 minutes**, respectively. Observations across several occupancy levels help distinguish α from γ at a real station. [Acceptance by place and the resulting cabin loads](platzverteilung.png)

## Which parameter explains the most variation?

At five-minute headways, β alone explained 44% of the variance in the 27 mean 95th-percentile waits for the bus, 61% for BRT and 43% for the metro. Interactions accounted for 39% for the metro, including 27 percentage points for α × β and 9 for β × γ. At α = 2.6 and γ = 4, increasing β from 0 to 2.8 reduced the metro's 95th-percentile wait by 10.25–14.16 minutes across paired seeds. [Parameter effects across all nine services](einfluss.png)

| Five-minute feeder | Range of mean 95th-percentile waits | Full share of occupied cabins | Share of wait variance from α / β / γ / interactions |
|---|---:|---:|---:|
| Bus | 11–46 s | 2–36% | 37 / 44 / 8 / 11% |
| BRT | 39–125 s | 3–72% | 15 / 61 / 4 / 20% |
| Metro | 3.41–56.55 min | 4–92% | 14 / 43 / 4 / 39% |

The longest mean 95th-percentile metro wait rose from **9.61 minutes** at a ten-minute headway to **22.56 minutes** at 7.5 minutes and **56.55 minutes** at five minutes. Bus and BRT queues cleared before the next feeder throughout the tested grid. [Five-minute headway](wartezeit-5min.png) · [7.5-minute headway](wartezeit-7.5min.png) · [Ten-minute headway](wartezeit-10min.png)

## What did the study compare?

Eight-seat cabins ran every eight seconds. Each feeder delivered 20 passengers by bus, 50 by BRT or 225 by metro. Keeping transfers per vehicle fixed meant that shorter headways also increased hourly demand.

The factorial grid uses α ∈ {1.6, 2.6, 3.6}, β ∈ {0, 1.4, 2.8} and γ ∈ {3, 4, 5}. Each of nine feeder timetables has 27 stochastic settings with five matched seeds and one deterministic step-rule run. Six additional pressure levels refine the five-minute metro comparison. The timetable, transfer counts, arrival punctuality and walking assumptions were fixed. The seed ranges measure variation in stochastic boarding under those assumptions.

The grid, step controls and refined metro comparison comprise **1,254 runs and 1,124,120 completed transfers**, including 99 runs reused from the feeder benchmark. The nine capacity-only FIFO controls and 60 high-pressure runs are separate comparisons. Checks covered the executed parameters, schedules, boardings, alightings, queue balance, cabin capacity and agreement between departure loads and the number of passengers served.

Occupancy statistics include occupied departures through the end of boarding for the cohort. A person already starting to board a parallel cabin counts as served when reconstructing the queue at departure. A confirmed deferral requires a passenger-level sharing deferral followed by boarding a different cabin. It gives a lower bound on the number who switched.

Paired effects compare levels within a seed, both with the other coefficients at their defaults and averaged over their nine combinations. The variance analysis gives equal weight to all 27 means within a timetable and separates three main effects, three pairwise interactions and one three-way interaction. Minima and maxima span the five observed seeds. [NIST on factorial designs and interactions](https://www.itl.nist.gov/div898/handbook/pri/section4/pri43.htm) · [Variance shares](variance.csv) · [Run-level loads](runs.csv) · [Additional metro runs](metro-detail.csv) · [Reproduction commands](../../README.md#sensitivity-of-stochastic-boarding)
