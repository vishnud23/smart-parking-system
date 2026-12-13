# Architecture & Design Notes

## 1. Problem statement
Cruising for parking is a significant source of congestion in busy urban districts.
A smart parking system has to (a) detect bay occupancy in real time, (b) guide drivers to free
bays, (c) admit vehicles automatically at the entry gate and (d) learn demand patterns to set
prices. Steps (b) and (c) are **latency-critical**: a sign that lags reality or a barrier that
takes a second to open defeats the purpose. Step (d) needs **global, historical** data. This mix
of requirements is what fog computing is designed for, and it is what this simulation evaluates.

## 2. Physical model

| Tier | Device | MIPS | RAM | Up / Down BW | Busy / Idle W | Uplink latency |
|---|---|---|---|---|---|---|
| 0 | `cloud` | 44 800 | 40 GB | 100 / 10 000 | 1 648 / 1 332 | n/a |
| 1 | `city-proxy` | 2 800 | 4 GB | 10 000 / 10 000 | 107.3 / 83.4 | 100 ms |
| 2 | `zone-gw-z` | 2 800 | 4 GB | 10 000 / 10 000 | 107.3 / 83.4 | 4 ms |
| 3 | `lot-ctrl-z-s` | 1 500 | 1 GB | 10 000 / 270 | 87.5 / 82.4 | 2 ms |

Sensors and actuators attach to their section controller with 1 ms latency. The power figures
follow the reference values used in the iFogSim examples, so results stay comparable with
published iFogSim studies.

## 3. Application model (Distributed Data Flow)

| Edge | Type | CPU (MI) | Size (B) | Notes |
|---|---|---|---|---|
| SLOT_SENSOR → slot_monitor | sensor | 300 | 100 | every `--slotRate` ms per bay |
| ANPR_CAMERA → plate_recognizer | sensor | 1 500 | 20 000 | compressed frame |
| slot_monitor → occupancy_analyzer | module | 500 | 100 | selectivity 0.5 (changes only) |
| plate_recognizer → reservation_manager | module | 1 000 | 200 | selectivity 0.8 (readable plates) |
| occupancy_analyzer → reservation_manager | module | 300 | 200 | selectivity 0.3 (batched summary) |
| occupancy_analyzer → GUIDANCE_SIGN | actuator | 100 | 50 | every occupancy change |
| reservation_manager → BARRIER_GATE | actuator | 100 | 50 | every recognised plate |
| reservation_manager → cloud_analytics | periodic 100 | 1 000 | 1 000 | aggregated statistics |
| cloud_analytics → reservation_manager | periodic 200 | 200 | 500 | dynamic pricing tables |

### Loops
* **Bay Guidance**: `SLOT_SENSOR → slot_monitor → occupancy_analyzer → GUIDANCE_SIGN`
* **Gate Access**: `ANPR_CAMERA → plate_recognizer → reservation_manager → BARRIER_GATE`
* **Analytics Sync**: `reservation_manager → cloud_analytics`

## 4. Why these placements?
* **slot_monitor is always at the edge.** Raw bay readings are high-frequency and almost
  always unchanged, so filtering them next to the sensor removes about half of all upstream
  traffic before it leaves the section.
* **plate_recognizer at the edge (FOG).** Camera frames are the largest tuples in the system.
  Processing them locally means only a 200-byte plate string moves up the hierarchy.
* **occupancy_analyzer and reservation_manager at the zone gateway (FOG).** They need a view
  of the whole zone (all sections) to route drivers and enforce zone-level reservations, while
  staying within a few milliseconds of the signs and barriers.
* **cloud_analytics in the cloud.** It needs city-wide history and has no hard deadline.

## 5. Metrics collected
| Metric | Source in iFogSim |
|---|---|
| Loop latency | `TimeKeeper.getLoopIdToCurrentAverage()` |
| Tuple CPU time and count | `TimeKeeper.getTupleTypeToAverageCpuTime()` / `getTupleTypeToExecutedTupleCount()` |
| Energy per device and tier | `FogDevice.getEnergyConsumption()` grouped by `getLevel()` |
| Cloud cost | `FogDevice.getTotalCost()` of the cloud |
| Network usage | `NetworkUsageMonitor.getNetworkUsage() / Config.MAX_SIMULATION_TIME` |
| Actual placement | `ModulePlacement.getDeviceToModuleMap()` |

## 6. Extending the model
* **New placement policy**: add a value to `PlacementMode`, then build its `ModuleMapping` (or
  your own `ModulePlacement` subclass) in `PlacementStrategyFactory`.
* **EV-charging bays**: add a `CHARGER` sensor type and a `charge_scheduler` module on the
  gateway, an edge to a `CHARGER_CONTROL` actuator, and a new `AppLoop` in
  `ParkingApplicationFactory`.
* **Heterogeneous zones**: give `ParkingTopologyBuilder.buildSection` a per-zone hardware profile
  (for example a GPU-equipped controller at a stadium) and compare placements.
* **Mobile drivers**: model each driver's phone as a level-4 `FogDevice` with a `driver_app`
  module, following iFogSim's `VRGameFog` example.
* **Variable traffic**: replace `DeterministicDistribution` with `NormalDistribution` or
  `UniformDistribution` (`org.fog.utils.distribution`) to model rush-hour bursts.

## 7. Suggested experiments
1. **Placement comparison** (default topology): run all three strategies and compare the dashboards.
2. **Scalability**: `--zones 2, 4, 8, 16` with each strategy, then plot latency and network
   usage against the number of bays.
3. **Sensing-rate sensitivity**: `--slotRate 5 / 10 / 20` and `--camRate 10 / 20 / 40`.
4. **Edge capacity**: lower `HW_CONTROLLER` MIPS in `ParkingConfig` and watch where the
   edge-ward algorithm moves `plate_recognizer`.
