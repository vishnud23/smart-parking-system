package org.fog.smartparking;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.SimEvent;
import org.fog.application.AppLoop;
import org.fog.application.AppModule;
import org.fog.entities.FogDevice;
import org.fog.placement.Controller;
import org.fog.placement.ModulePlacement;
import org.fog.utils.Config;
import org.fog.utils.FogEvents;
import org.fog.utils.NetworkUsageMonitor;
import org.fog.utils.TimeKeeper;

/**
 * Drop-in replacement for iFogSim's {@link Controller}.
 *
 * Simulation behaviour is unchanged; only the end-of-run handling differs.
 * The stock controller prints raw numbers and calls {@code System.exit};
 * this one collects every metric into a {@link SimulationResult}, prints a
 * formatted report, and writes the CSV and HTML dashboard.
 */
public class SmartParkingController extends Controller {

    private final ParkingConfig config;
    private final ParkingTopologyBuilder topology;
    private final ParkingApplicationFactory.ParkingApplication parkingApp;
    private ModulePlacement placement;

    public SmartParkingController(String name, ParkingConfig config, ParkingTopologyBuilder topology,
                                  ParkingApplicationFactory.ParkingApplication parkingApp) {
        super(name, topology.getFogDevices(), topology.getSensors(), topology.getActuators());
        this.config = config;
        this.topology = topology;
        this.parkingApp = parkingApp;
    }

    /** Submits the application and remembers the placement for reporting. */
    public void deploy(ModulePlacement modulePlacement) {
        this.placement = modulePlacement;
        submitApplication(parkingApp.getApplication(), 0, modulePlacement);
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (ev.getTag() == FogEvents.STOP_SIMULATION) {
            CloudSim.stopSimulation();
            SimulationResult result = collectResults();
            SimulationReport.publish(result, config);
            System.exit(0);
            return;
        }
        super.processEvent(ev);
    }

    /* ------------------------------------------------------------------ */
    /*  Metric collection                                                 */
    /* ------------------------------------------------------------------ */
    private SimulationResult collectResults() {
        SimulationResult r = new SimulationResult();
        TimeKeeper tk = TimeKeeper.getInstance();

        r.mode = config.getMode();
        r.topology = config.topologyKey();
        r.zones = config.getZones();
        r.sections = config.getSectionsPerZone();
        r.slotsPerSection = config.getSlotsPerSection();
        r.fogDevices = topology.getFogDevices().size();
        r.sensors = topology.getSensors().size();
        r.actuators = topology.getActuators().size();
        r.simulatedTime = Config.MAX_SIMULATION_TIME;
        r.wallClockMs = Calendar.getInstance().getTimeInMillis() - tk.getSimulationStartTime();
        r.timestamp = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss").format(new Date());

        // --- End-to-end loop latency -----------------------------------
        Map<Integer, Double> loopAvg = tk.getLoopIdToCurrentAverage();
        Map<String, AppLoop> loops = parkingApp.getLoops();
        r.guidanceLoopMs = loopValue(loopAvg, loops.get(ParkingApplicationFactory.LOOP_GUIDANCE));
        r.gateLoopMs = loopValue(loopAvg, loops.get(ParkingApplicationFactory.LOOP_GATE));
        r.syncLoopMs = loopValue(loopAvg, loops.get(ParkingApplicationFactory.LOOP_SYNC));

        // --- Energy by tier ------------------------------------------------
        for (FogDevice d : topology.getFogDevices()) {
            double e = d.getEnergyConsumption();
            switch (d.getLevel()) {
                case 0:  r.energyCloud += e; break;
                case 1:  r.energyProxy += e; break;
                case 2:  r.energyGateways += e; break;
                default: r.energyEdge += e; break;
            }
            r.deviceEnergy.put(d.getName(), e);
        }

        // --- Cost & network ------------------------------------------------
        r.cloudCost = topology.getCloud().getTotalCost();
        r.networkUsage = NetworkUsageMonitor.getNetworkUsage() / Config.MAX_SIMULATION_TIME;

        // --- Tuple statistics ----------------------------------------------
        Map<String, Double> cpu = tk.getTupleTypeToAverageCpuTime();
        if (cpu != null) {
            r.tupleCpuTime.putAll(new TreeMap<String, Double>(cpu));
        }
        Map<String, Integer> counts = tk.getTupleTypeToExecutedTupleCount();
        if (counts != null) {
            r.tupleCounts.putAll(new TreeMap<String, Integer>(counts));
            for (Integer n : counts.values()) {
                r.tuplesExecuted += (n == null ? 0 : n);
            }
        }

        // --- Where did each module actually land? ---------------------------
        summarisePlacement(r);
        return r;
    }

    private static double loopValue(Map<Integer, Double> loopAvg, AppLoop loop) {
        if (loop == null || loopAvg == null) {
            return Double.NaN;
        }
        Double v = loopAvg.get(loop.getLoopId());
        return v == null ? Double.NaN : v;
    }

    /** Builds "module -> 12 x lot-ctrl, 1 x cloud" style descriptions. */
    private void summarisePlacement(SimulationResult r) {
        if (placement == null || placement.getDeviceToModuleMap() == null) {
            return;
        }
        Map<String, Map<String, Integer>> moduleToTierCount = new LinkedHashMap<String, Map<String, Integer>>();
        String[] order = {
            ParkingConfig.MOD_SLOT_MONITOR, ParkingConfig.MOD_PLATE_RECOGNIZER,
            ParkingConfig.MOD_OCCUPANCY_ANALYZER, ParkingConfig.MOD_RESERVATION_MGR,
            ParkingConfig.MOD_CLOUD_ANALYTICS
        };
        for (String m : order) {
            moduleToTierCount.put(m, new LinkedHashMap<String, Integer>());
        }

        for (FogDevice d : topology.getFogDevices()) {
            List<AppModule> mods = placement.getDeviceToModuleMap().get(d.getId());
            if (mods == null) {
                continue;
            }
            String tier = tierName(d);
            for (AppModule m : mods) {
                Map<String, Integer> tiers = moduleToTierCount.get(m.getName());
                if (tiers == null) {
                    tiers = new LinkedHashMap<String, Integer>();
                    moduleToTierCount.put(m.getName(), tiers);
                }
                Integer c = tiers.get(tier);
                tiers.put(tier, c == null ? 1 : c + 1);
            }
        }

        for (Map.Entry<String, Map<String, Integer>> e : moduleToTierCount.entrySet()) {
            List<String> parts = new ArrayList<String>();
            for (Map.Entry<String, Integer> t : e.getValue().entrySet()) {
                parts.add(t.getValue() + " x " + t.getKey());
            }
            r.placementSummary.put(e.getKey(), parts.isEmpty() ? "(not placed)" : join(parts, ", "));
        }
    }

    private static String tierName(FogDevice d) {
        switch (d.getLevel()) {
            case 0:  return "cloud";
            case 1:  return "city-proxy";
            case 2:  return "zone-gateway";
            default: return "edge-controller";
        }
    }

    private static String join(List<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(sep);
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
