package org.fog.smartparking;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable-ish snapshot of every metric collected at the end of a run.
 * One instance becomes one row of {@code results/summary.csv}.
 */
public final class SimulationResult {

    /** CSV header; keep in sync with {@link #toCsvRow()} and {@link #fromCsvRow(String)}. */
    public static final String CSV_HEADER =
            "mode,topology,zones,sections,slotsPerSection,fogDevices,sensors,actuators,"
          + "guidanceLoopMs,gateLoopMs,syncLoopMs,"
          + "energyCloudJ,energyProxyJ,energyGatewaysJ,energyEdgeJ,energyTotalJ,"
          + "cloudCost,networkUsage,simulatedTime,wallClockMs,timestamp,tuplesExecuted,placement";

    public PlacementMode mode;
    public String topology;
    public int zones, sections, slotsPerSection;
    public int fogDevices, sensors, actuators;

    public double guidanceLoopMs = Double.NaN;
    public double gateLoopMs = Double.NaN;
    public double syncLoopMs = Double.NaN;

    public double energyCloud, energyProxy, energyGateways, energyEdge;
    public double cloudCost;
    public double networkUsage;
    public double simulatedTime;
    public long wallClockMs;
    public String timestamp = "";
    public long tuplesExecuted;

    /** Detail-only data (console / text report, not persisted to CSV). */
    public final Map<String, String> placementSummary = new LinkedHashMap<String, String>();
    public final Map<String, Double> tupleCpuTime = new LinkedHashMap<String, Double>();
    public final Map<String, Integer> tupleCounts = new LinkedHashMap<String, Integer>();
    public final Map<String, Double> deviceEnergy = new LinkedHashMap<String, Double>();

    public double energyTotal() {
        return energyCloud + energyProxy + energyGateways + energyEdge;
    }

    /** Fog-layer energy = everything that is not the cloud data-centre. */
    public double energyFog() {
        return energyProxy + energyGateways + energyEdge;
    }

    public String key() {
        return mode.name() + "|" + topology;
    }

    public String toCsvRow() {
        StringBuilder sb = new StringBuilder();
        sb.append(mode.name()).append(',')
          .append(topology).append(',')
          .append(zones).append(',')
          .append(sections).append(',')
          .append(slotsPerSection).append(',')
          .append(fogDevices).append(',')
          .append(sensors).append(',')
          .append(actuators).append(',')
          .append(num(guidanceLoopMs)).append(',')
          .append(num(gateLoopMs)).append(',')
          .append(num(syncLoopMs)).append(',')
          .append(num(energyCloud)).append(',')
          .append(num(energyProxy)).append(',')
          .append(num(energyGateways)).append(',')
          .append(num(energyEdge)).append(',')
          .append(num(energyTotal())).append(',')
          .append(num(cloudCost)).append(',')
          .append(num(networkUsage)).append(',')
          .append(num(simulatedTime)).append(',')
          .append(wallClockMs).append(',')
          .append(timestamp).append(',')
          .append(tuplesExecuted).append(',')
          .append(encodePlacement());
        return sb.toString();
    }

    public static SimulationResult fromCsvRow(String line) {
        String[] f = line.split(",", -1);
        if (f.length < 21) {
            return null;
        }
        try {
            SimulationResult r = new SimulationResult();
            r.mode = PlacementMode.valueOf(f[0].trim());
            r.topology = f[1];
            r.zones = Integer.parseInt(f[2]);
            r.sections = Integer.parseInt(f[3]);
            r.slotsPerSection = Integer.parseInt(f[4]);
            r.fogDevices = Integer.parseInt(f[5]);
            r.sensors = Integer.parseInt(f[6]);
            r.actuators = Integer.parseInt(f[7]);
            r.guidanceLoopMs = parse(f[8]);
            r.gateLoopMs = parse(f[9]);
            r.syncLoopMs = parse(f[10]);
            r.energyCloud = parse(f[11]);
            r.energyProxy = parse(f[12]);
            r.energyGateways = parse(f[13]);
            r.energyEdge = parse(f[14]);
            // f[15] is the derived total
            r.cloudCost = parse(f[16]);
            r.networkUsage = parse(f[17]);
            r.simulatedTime = parse(f[18]);
            r.wallClockMs = Long.parseLong(f[19]);
            r.timestamp = f[20];
            if (f.length > 21 && !f[21].isEmpty()) {
                r.tuplesExecuted = Long.parseLong(f[21]);
            }
            if (f.length > 22) {
                r.decodePlacement(f[22]);
            }
            return r;
        } catch (RuntimeException e) {
            return null;  // tolerate hand-edited / foreign rows
        }
    }

    /** "module=12 x edge-controller/1 x cloud|module2=..." (no commas, CSV-safe). */
    private String encodePlacement() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : placementSummary.entrySet()) {
            if (sb.length() > 0) {
                sb.append('|');
            }
            sb.append(e.getKey()).append('=').append(e.getValue().replace(", ", "/").replace(',', '/'));
        }
        return sb.toString();
    }

    private void decodePlacement(String s) {
        if (s == null || s.isEmpty()) {
            return;
        }
        for (String part : s.split("\\|")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                placementSummary.put(part.substring(0, eq), part.substring(eq + 1).replace("/", ", "));
            }
        }
    }

    private static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "NaN";
        }
        return String.format(java.util.Locale.US, "%.4f", v);
    }

    private static double parse(String s) {
        if (s == null || s.isEmpty() || "NaN".equalsIgnoreCase(s)) {
            return Double.NaN;
        }
        return Double.parseDouble(s);
    }
}
