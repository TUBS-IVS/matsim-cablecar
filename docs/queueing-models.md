# Queueing models at a gondola station

The passenger at the front of the queue gets the first chance to board. Whether they take the last place in a cabin depends on the boarding rule. Under stochastic sharing, an eight-seat cabin can leave full even when nobody is waiting behind that passenger. With queue pressure enabled, a longer queue makes them more likely to take the place.

[Documentation index](README.md) · [Configuration examples](../README.md#configure-stochastic-sharing) · [Sensitivity analysis for bus, BRT and metro](../README.md#how-sensitive-are-the-results)

## One queue, several cabins

Each station has one first-in, first-out queue per direction. Each cabin can board one person at a time. When the boarding windows of two cabins overlap, both can serve the same queue at once.

For passenger *i*, let *aᵢ* be the time they join the queue, *sᵢ* the time they start boarding and *dᵢ* their boarding duration, all in seconds. Their wait ends as soon as boarding starts. The queue length at time *t* counts everyone who has arrived and is still waiting at that instant.

![Waiting time wᵢ equals sᵢ − aᵢ. Queue length W(t) counts the passengers for whom aᵢ ≤ t < sᵢ.](img/queueing-wait.png)

Suppose 50 people arrive together and two immediately start boarding. Just before the first start, 49 people stand behind the first passenger. After both starts, 48 people remain in the queue. This is why the pressure at boarding and the queue length plotted at the same timestamp can differ.

A cabin first observes a passenger on a simulation call at the stop. At each boarding decision, the **observed queue** includes everyone already seen who has yet to start boarding, including the person at the front. People waiting outside a limited waiting area also contribute to pressure. Walking in can delay their earliest boarding time. [Waiting area and walk-in time](model.md#waiting-area-limit)

Boarding requires a free place and enough time to finish. If the cabin closes at time *c*, a passenger can start at *sᵢ* only if *sᵢ* + *dᵢ* ≤ *c*. The earliest start accounts for the door opening, the boarding channel becoming free, the passenger walking in, the previous boarding start at the station and the sharing rule. The passenger takes the eligible cabin that can start first. Ties go to the cabin that closes first, then to the smaller vehicle ID. If the front passenger cannot board any cabin, everyone behind them waits. [Parallel boarding](model.md#parallel-boarding)

## Four boarding settings

| Setting | Who takes an available place? | Configuration |
|---|---|---|
| FIFO · capacity only | The front passenger boards whenever there is time. | Set `boardingModel=fifo` in the cablecar module and leave the stop without a local sharing rule. |
| Step rule | The passenger boards if current occupancy is below the fill limit *L(q)*. | Define a `sharingRule` in `cablecar.xml` and reference its ID on a boarding route stop. |
| Random, no pressure | Willingness to share varies between cabin visits and is independent of queue length. | In the MATSim `config.xml`, add `stochasticSharing` to the `cablecar` module and set `beta` to zero. |
| Random, with pressure (default) | Each additional passenger behind the front passenger increases the chance that the place is accepted. | Omit the coefficient set for β = 1.4 or enter a positive value. |

A local step rule takes precedence over global stochastic sharing at that stop. Both rules represent the tendency to share a cabin with strangers. The model tracks individual passengers without assigning them to named travel parties. [Step rule XML](configuration.md#sharing-rule-element) · [Stochastic sharing XML](configuration.md#parameter-set-stochasticsharing)

### Capacity-only FIFO

With capacity-only FIFO, the fill limit equals cabin capacity at every queue length. Every place is acceptable while someone is waiting, there is space and boarding can finish in time. An empty cabin serving an isolated group of *m* people with sufficient time leaves with min(*m*, *C*) riders. A stochastic setting of β = 0 still draws a sharing threshold for each visit.

[![Queue lengths under capacity-only FIFO and the three sharing rules for bus, BRT and metro arrivals.](img/boarding-queues.png)](img/boarding-queues.png)

In the first BRT wave, 50 passengers have all started boarding **42.7 s** after the feeder arrives under FIFO. With β = 0, the same wave takes **100.5 s** at seed 4711. [Four-rule feeder comparison](../scenarios/flesser-bus-mdg/README.md#bus-brt-and-metro-feeder-benchmark)

### How the step rule counts demand

The step rule counts the observed queue plus everyone who has already started boarding **this cabin during this visit**. Their sum is *q*. When a passenger starts boarding this cabin, they move from one part of the sum to the other. Through passengers count toward current occupancy *n* and contribute zero to *q*.

The fill limit starts at the party size *g* (`partySize`) and reaches cabin capacity *C* at the upper queue threshold (`fullFromQueue`). Between the lower threshold (`aloneUpToQueue`) and the upper threshold, the limit increases in whole places. The floor brackets round the increase down.

![The fill limit is g up to the lower threshold qₐ, then g plus the floor of (C − g) times the fraction of the interval covered, and C at or above the upper threshold.](img/queueing-step.png)

The front passenger can board while *n* < *L(q)*. Take an eight-seat cabin with a party size of two and thresholds of five and twenty. With 16 people waiting, the limit is 2 + floor(6 × 11/15) = **6 places**. If four more arrive before boarding closes, the limit rises to eight. [Fill limit implementation](../src/main/java/org/matsim/contrib/cablecar/qsim/FillLimit.java)

### How stochastic pressure works

Here *Q* counts the observed passengers **behind** the person at the front. Once someone starts boarding, they stop contributing to pressure. Occupancy *n* includes through passengers and a place claimed by a boarding in progress. In a sampled population, companions count as passengers. [Sample companions](model.md#samples-below-100-)

For a cabin with capacity *C* and at least one occupied place, the model combines willingness to share, queue pressure and crowding. The resulting probability *P(n, Q)* is the share of all possible visit draws that would accept the next place at that occupancy and queue length.

![Pressure F(Q) = βQ/C. The score z = α + F(Q) − γn/(C − 1). The acceptance probability is 1/(1 + exp(−z)) for 1 ≤ n < C.](img/queueing-sharing.png)

| Parameter | Effect on boarding |
|---|---|
| α · willingness to share | A higher baseline makes every additional place more acceptable. |
| β · queue pressure | One more person behind the front passenger adds β/C to the score. A full cabin load of waiting passengers adds β. |
| γ · crowding | Sharing becomes less attractive as the cabin fills. At the last free place, the model subtracts the full value of γ. |

Pressure acts on the log odds. Each additional person behind the front passenger multiplies the odds of acceptance, *P*/(1 − *P*), by exp(β/C). When *z* = 0, the probability is 50%. The first place in an empty cabin is always acceptable, including in a single-seat cabin. A full cabin has no place to offer.

**What is random?** Each cabin visit receives one uniform random draw *U* between zero and one. A place is acceptable when *U* < *P(n, Q)*. The cabin keeps that same draw for every place and every retry during the visit. The global seed, vehicle, station and scheduled arrival determine the draw. The coefficient α is fixed across passengers. With positive β, new arrivals can raise acceptance above the visit's threshold while there is still time to board. [Acceptance calculation](../src/main/java/org/matsim/contrib/cablecar/config/StochasticSharing.java) · [Boarding decision](../src/main/java/org/matsim/contrib/cablecar/qsim/CablecarStopService.java)

## Worked example with eight seats

The packaged BRT example uses α = 2.6, β = 1.4 and γ = 4. With seven places occupied, the score simplifies to *z* = −1.4 + 1.4 × *Q*/8. If eight people stand behind the front passenger, the score is zero and the last place is acceptable for 50% of visit draws. With a stronger β of 2.8, four people behind the front passenger suffice. These coefficients are scenario assumptions. [BRT example configuration](../src/main/resources/cablecar/examples/grouping-brt/config.xml)

Now consider **one empty cabin** with enough boarding time. Everyone is already waiting, nobody else arrives and no other cabin serves the queue. If *m* people are initially waiting, then before place *k* is offered, *k* − 1 places are occupied and *m* − *k* people stand behind the front passenger. Each successive place is at least as hard to accept as the preceding one. Because the cabin keeps a single draw, accepting the eighth place implies that all seven earlier places were acceptable too.

| Initially waiting | 8 people | 16 people | 24 people |
|---|---:|---:|---:|
| Behind the passenger for place eight | 0 | 8 | 16 |
| FIFO · people on board | 8 | 8 | 8 |
| Step rule · people on board | 3 | 6 | 8 |
| Chance of a full cabin · β = 0 | 19.8% | 19.8% | 19.8% |
| Chance of a full cabin · β = 1.4 | 19.8% | 50.0% | 80.2% |
| Chance of a full cabin · β = 2.8 | 19.8% | 80.2% | 98.5% |

**What about a 60-seat cabin?** With one place left, *n*/(*C* − 1) = 1 for any cabin size. If exactly 60 people are waiting for one empty 60-seat cabin, nobody stands behind the passenger for the last place. Under the same assumptions, the chance of a full departure is again **19.8%**. To reach 50% with the BRT coefficients, *Q/C* must equal one. That takes 120 people initially waiting, leaving 60 behind the passenger for the final place.

### How many people produce a given probability?

For a target probability *p* between zero and one, first convert *p* to log odds. At the last place, the score α + β × *Q/C* − γ must reach those log odds. Solving for *Q* and rounding up gives the smallest whole number of people needed **behind** the front passenger.

![For positive β, the minimum queue behind the front passenger is the larger of zero and the ceiling of (C/β) × (ℓ − α + γ), where ℓ = ln(p/(1 − p)).](img/queueing-target.png)

With the BRT coefficients, **16 people behind the front passenger** give the last place in an eight-seat cabin at least an 80% chance of acceptance. With β = 0, the probability for that place stays the same at every queue length.

### How often does a cabin leave partly full?

Under the same single-cabin assumptions, at least one person is waiting and *K* = min(*m*, *C*) is the largest possible load. Let *pₖ* be the probability of reaching place *k*. The first place is always accepted, so *p₁* = 1. For places 2 through *K*, evaluate *P(k − 1, m − k)*. Set the probability of reaching place *K* + 1 to zero. Then the chance of departing with exactly *k* passengers is the difference between the probabilities of reaching places *k* and *k* + 1.

![For departure load N, Pr(N ≥ k) = pₖ and Pr(N = k) = pₖ − pₖ₊₁ for 1 ≤ k ≤ K. The expected load is the sum of pₖ from 1 to K.](img/queueing-occupancy.png)

**Individual cabins can leave full even at zero pressure.** For a place in a partly occupied cabin, finite coefficients and a finite queue give a theoretical probability below 100%. Every cabin in a finite sample could still depart full. In service, arrival waves, parallel boarding and the time before doors close also affect the observed loads.

The Valisera field comparison uses the **expected load** in the equation above. Divide it by ten to get the mean share of occupied places in a ten-seat cabin. For each assumed initial queue, solve for the β values that give 75% and 80% with α and γ fixed. The probability of a completely full departure is a separate quantity, the probability of reaching place ten. [Valisera data, figure and parameter ranges](../README.md#choosing-the-queue-pressure-coefficient)

## One hour at Valley

[![Valley from 07:30 to 08:30. The panels show the queue, the pressure at each boarding start and the load of every departing gondola.](img/grouping-hour.png)](img/grouping-hour.png)

In the run with seed 4711, twelve BRT vehicles each bring 50 passengers. The first person to board has 49 people behind them, giving a pressure term of 1.4 × 49/8 = **8.575**. Amber dots show that term at each boarding start. Magenta marks show cabin loads at departure. Gondolas continue to run between buses.

| Valley, 07:30 up to 08:30 | FIFO · capacity only | Packaged sharing rule · β = 1.4 |
|---|---:|---:|
| Occupied departures that left full | 66 / 84 (78.6%) | 50 / 95 (52.6%) |
| All departures that left full | 66 / 450 (14.7%) | 50 / 450 (11.1%) |
| Offered places used | 600 / 3,600 (16.7%) | 600 / 3,600 (16.7%) |

With FIFO, the 600 passengers waited an average of **17.5 s** and the 95th percentile was **38.5 s**. With the packaged sharing rule, these rose to **18.4 s** and **42.5 s**. The sensitivity study repeats the comparison with different feeders, headways and sharing coefficients. [Reproduce the hourly plot](visualization.md#one-hour-at-valley) · [Compare boarding settings](../README.md#how-sensitive-are-the-results)
