# Smart Parking System — Fog Computing Simulation on iFogSim

A city-wide **IoT smart parking network** modelled in [iFogSim](https://github.com/Cloudslab/iFogSim).
Bay occupancy sensors, ANPR entry cameras, LED guidance signs and automatic barrier gates are
served by a **four-tier fog hierarchy**. The same workload runs under **three module-placement
strategies**, and the project produces a formatted report, a CSV and an HTML dashboard comparing
latency, energy, network load and cloud cost.

```
                        ┌──────────────────────────────┐
  Level 0               │            cloud             │  analytics · demand forecast · dynamic pricing
                        └──────────────┬───────────────┘
                                       │ 100 ms WAN
                        ┌──────────────┴───────────────┐
  Level 1               │          city-proxy          │  municipal / ISP aggregation
                        └───┬──────────┬──────────┬────┘
                            │ 4 ms     │          │
                     ┌──────┴───┐ ┌────┴─────┐ ┌──┴───────┐
  Level 2            │ zone-gw-0│ │ zone-gw-1│ │ zone-gw-N│   occupancy aggregation · reservations
                     └──┬────┬──┘ └──────────┘ └──────────┘
                        │ 2 ms
                 ┌──────┴───────┐ ┌──────────────┐
  Level 3        │ lot-ctrl-0-0 │ │ lot-ctrl-0-1 │ ...     bay sensing · licence-plate recognition
                 └──────┬───────┘ └──────────────┘
                        ├─ SLOT_SENSOR ×N  (sensors, every 10 ms)
                        ├─ ANPR_CAMERA     (sensor, every 20 ms)
                        ├─ GUIDANCE_SIGN   (actuator)
                        └─ BARRIER_GATE    (actuator)
```

---

## Highlights

| | |
|---|---|
| **Realistic topology** | Cloud → city proxy → zone gateways → section edge controllers, with Raspberry-Pi-class edge hardware and calibrated link latencies. Fully parameterised: zones, sections, bays and sensing rates. |
| **Rich application graph** | Five modules, two sensor types, two actuator types, periodic fog↔cloud synchronisation and selectivity that models real behaviour (only bay *changes* propagate; ~80 % of camera frames contain a readable plate). |
| **Three placement strategies** | Cloud-only baseline, hand-tuned fog hierarchy, and a greedy bottom-up (edge-ward) placement. |
| **Three tracked control loops** | *Bay Guidance* (sensor → sign), *Gate Access* (ANPR → barrier), *Analytics Sync* (fog → cloud). |
| **Interactive dashboard** | A self-contained, multi-page `dashboard.html` styled like a luxury car's instrument panel. It opens on a one-screen overview and has a menu for each detail page, with a recommended set-up, speedometer dials, scorecard, plain-English findings, metro-map message routes, a placement map, a scaling chart, two themes, print and CSV/JSON export. |
| **Professional output** | Formatted console report, per-run `.txt` report and `summary.csv`; optional matplotlib figures (PNG + PDF) for papers and slides. |
| **Clean code** | Small single-purpose classes, Java 8 compatible, pure-ASCII sources (compile under any IDE encoding), no changes needed to iFogSim itself. |

---

## Application model

```
SLOT_SENSOR ─► slot_monitor ──OCCUPANCY_EVENT──► occupancy_analyzer ──SIGN_UPDATE──► GUIDANCE_SIGN
                                                       │
                                               ZONE_AVAILABILITY
                                                       ▼
ANPR_CAMERA ─► plate_recognizer ──PLATE_DATA──► reservation_manager ──GATE_COMMAND──► BARRIER_GATE
                                                   │          ▲
                                     PARKING_STATS │          │ PRICING_UPDATE
                                      (every 100)  ▼          │ (every 200)
                                                cloud_analytics
```

| Module | Role | RAM |
|---|---|---|
| `slot_monitor` | Debounces ultrasonic/magnetometer readings and emits occupancy *changes* | 10 MB |
| `plate_recognizer` | ANPR: extracts the licence plate from the entry camera frame | 128 MB |
| `occupancy_analyzer` | Maintains the live availability map, drives the LED guidance signs | 64 MB |
| `reservation_manager` | Matches plates against bookings/permits, opens the barrier, applies pricing | 64 MB |
| `cloud_analytics` | City-wide history, demand forecasting, dynamic pricing | 512 MB |

Tuple CPU and network sizes are set in `ParkingApplicationFactory.java` (a 20 KB camera frame costs
1 500 MI to process, a bay reading 100 B / 300 MI, and so on).

## Placement strategies

| Module | `CLOUD` | `FOG` | `EDGEWARDS` |
|---|---|---|---|
| slot_monitor | edge | edge | edge (pinned) |
| plate_recognizer | cloud | **edge** | automatic |
| occupancy_analyzer | cloud | **zone gateway** | automatic |
| reservation_manager | cloud | **zone gateway** | automatic |
| cloud_analytics | cloud | cloud | cloud (pinned) |

**What to look for.** In `CLOUD` mode, every camera frame crosses the 100 ms WAN, so expect
guidance and gate latencies in the hundreds of milliseconds and much higher network usage. In the
fog modes these loops close inside the zone, so latency should be far lower. The
*Analytics Sync* loop is the opposite: it is local in `CLOUD` mode and crosses the WAN in the
fog modes, which is fine because it is not time-critical.

---

## Project layout

```
SmartParking-iFogSim/
├── src/org/fog/smartparking/
│   ├── SmartParkingSimulation.java     entry point (main)
│   ├── ParkingConfig.java              every constant + command-line options
│   ├── PlacementMode.java              CLOUD_ONLY | FOG_HIERARCHICAL | EDGEWARDS
│   ├── ParkingTopologyBuilder.java     fog devices, sensors, actuators
│   ├── ParkingApplicationFactory.java  modules, edges, selectivity, loops
│   ├── PlacementStrategyFactory.java   ModuleMapping per strategy
│   ├── SmartParkingController.java     Controller subclass that collects metrics
│   ├── SimulationResult.java           metrics record + CSV (de)serialisation
│   ├── SimulationReport.java           console/txt report, CSV upsert
│   ├── DashboardWriter.java            injects results JSON into the dashboard
│   └── DashboardTemplate.java          GENERATED from dashboard/dashboard_template.html
├── dashboard/
│   └── dashboard_template.html         dashboard design (HTML, CSS, JS)
├── scripts/
│   ├── run_all.sh / run_all.bat        build + run all three strategies
│   ├── plot_results.py                 matplotlib figures (PNG + PDF)
│   └── build_dashboard_template.py     regenerates DashboardTemplate.java
├── docs/ARCHITECTURE.md                design notes and extension guide
└── results/                            created on first run
```

---

## Getting started

### Prerequisites
* JDK 8 or newer
* A checkout of **iFogSim**: `git clone https://github.com/Cloudslab/iFogSim.git`
  (the folder containing `src/` and `jars/`). The project uses only the classic iFogSim API
  (`org.fog.*`), which is also present in iFogSim2.

### Option A: Eclipse / IntelliJ (most common)
1. Import iFogSim as a Java project and make sure its `jars/` are on the build path
   (the stock examples such as `VRGameFog` should run).
2. Copy the folder `src/org/fog/smartparking` into iFogSim's `src/org/fog/`.
3. Run `org.fog.smartparking.SmartParkingSimulation` as a Java application.
4. To choose a strategy, open *Run Configurations → Arguments*: `--mode CLOUD`, `--mode FOG`
   or `--mode EDGEWARDS`. Run each one once, then open `results-parking/dashboard.html`.

### Option B: command line (all three strategies in one go)
```bash
# Linux / macOS
IFOGSIM_HOME=~/iFogSim ./scripts/run_all.sh

# Windows
set IFOGSIM_HOME=C:\iFogSim
scripts\run_all.bat
```

### Options
```
--mode      CLOUD | FOG | EDGEWARDS   placement strategy        (default FOG)
--zones     N                         parking zones             (default 4)
--sections  N                         sections per zone         (default 3)
--slots     N                         bay sensors per section   (default 6)
--slotRate  ms                        bay sensor period         (default 10)
--camRate   ms                        ANPR camera period        (default 20)
--out       dir                       results directory         (default results-parking)
```
Example scalability study: `./scripts/run_all.sh --zones 8 --slots 10`.
Each topology size is stored separately in `summary.csv`.

### Figures for a report or paper
```bash
pip install matplotlib
python scripts/plot_results.py             # → results-parking/figures/comparison_<topology>.png/.pdf
```

---

## Output

**Console / `results-parking/<MODE>_<topology>_report.txt`**: strategy, topology and where each module
was actually placed, followed by loop latencies, energy per tier, cloud cost, network usage and
per-tuple CPU time and execution counts.

**`results-parking/summary.csv`**: one row per (strategy, topology). Re-running a strategy replaces its row.

**`results-parking/dashboard.html`**: a single file that opens offline in any browser. It is styled like
a premium car's instrument panel, with serif type and brass accents. It opens in a clean white
theme on every page; a Dark button switches to racing green. A side menu switches between pages; only the page you choose is shown.

| Page | What it shows |
|---|---|
| Dashboard (opens first) | A clean one-screen overview: the recommended set-up with scores, two speedometer dials, and four cards (gate access, bay guidance, network load, cloud cost) comparing it with cloud-only. Click a card to open its page |
| Scorecard | Every measure for every set-up, with the best value in brass |
| Findings | The results in plain English |
| Response routes | Response times against a 100 ms "drivers notice" line, plus a metro-map route for every message |
| Energy and cost | Energy split by layer, network load and cloud cost |
| Placement | Where each piece of software runs, from cloud to car park |
| Scaling | Results against the number of bays, once two or more sizes have been run |
| Data | Every run, CSV and JSON download, and a glossary |

The browser's back button works between pages, and you can link straight to a page
(for example `dashboard.html#findings`). The Dashboard page fits one screen at 1280x720 and
above; on phones the panels stack.

To change the dashboard design, edit `dashboard/dashboard_template.html` and run
`python scripts/build_dashboard_template.py`. You don't need this step just to run simulations.

---

## Notes
* iFogSim keeps global static state and the stock controller ends the JVM when a simulation
  finishes, so **run one strategy per launch**. The scripts handle this for you.
* `SmartParkingController` intercepts `STOP_SIMULATION` to write the reports. It does not change
  how the simulation behaves.
* Simulation length comes from iFogSim's `Config.MAX_SIMULATION_TIME`.
* If a loop shows `n/a`, no tuple completed that loop within the simulated time. Increase
  `MAX_SIMULATION_TIME` or reduce the load.

See **docs/ARCHITECTURE.md** for design rationale and how to extend the model, for example with
EV-charging bays, mobile users or a new placement policy.
