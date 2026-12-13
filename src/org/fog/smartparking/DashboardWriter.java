package org.fog.smartparking;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Produces the interactive results dashboard.
 *
 * The page design lives in {@link DashboardTemplate} (generated from
 * dashboard/dashboard_template.html). This class only serialises the recorded
 * runs to JSON and injects them into that page, so the output is a single
 * self-contained HTML file that works offline.
 */
final class DashboardWriter {

    private DashboardWriter() { }

    static String render(List<SimulationResult> all, String currentTopology) {
        String json = toJson(all, currentTopology);
        return DashboardTemplate.html().replace(DashboardTemplate.DATA_PLACEHOLDER, json);
    }

    /* ------------------------------------------------------------------ */
    /*  JSON (hand-written to avoid any extra dependency)                 */
    /* ------------------------------------------------------------------ */
    static String toJson(List<SimulationResult> all, String currentTopology) {
        StringBuilder j = new StringBuilder(4096);
        j.append('{');
        field(j, "generated", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm").format(new Date())).append(',');
        field(j, "current", currentTopology).append(',');
        j.append("\"latency\":{");
        num(j, "proxyToCloud", ParkingConfig.LAT_PROXY_TO_CLOUD).append(',');
        num(j, "gatewayToProxy", ParkingConfig.LAT_GATEWAY_TO_PROXY).append(',');
        num(j, "ctrlToGateway", ParkingConfig.LAT_CTRL_TO_GATEWAY).append(',');
        num(j, "sensor", ParkingConfig.LAT_SENSOR).append(',');
        num(j, "actuator", ParkingConfig.LAT_ACTUATOR);
        j.append("},\"runs\":[");
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) {
                j.append(',');
            }
            run(j, all.get(i));
        }
        j.append("]}");
        // Never let "</script>" inside data close the page's script element
        return j.toString().replace("</", "<\\/");
    }

    private static void run(StringBuilder j, SimulationResult r) {
        j.append('{');
        field(j, "mode", r.mode.name()).append(',');
        field(j, "topology", r.topology).append(',');
        num(j, "zones", r.zones).append(',');
        num(j, "sections", r.sections).append(',');
        num(j, "slots", r.slotsPerSection).append(',');
        num(j, "fogDevices", r.fogDevices).append(',');
        num(j, "sensors", r.sensors).append(',');
        num(j, "actuators", r.actuators).append(',');
        num(j, "guidance", r.guidanceLoopMs).append(',');
        num(j, "gate", r.gateLoopMs).append(',');
        num(j, "sync", r.syncLoopMs).append(',');
        j.append("\"energy\":{");
        num(j, "cloud", r.energyCloud).append(',');
        num(j, "proxy", r.energyProxy).append(',');
        num(j, "gateways", r.energyGateways).append(',');
        num(j, "edge", r.energyEdge);
        j.append("},");
        num(j, "cost", r.cloudCost).append(',');
        num(j, "network", r.networkUsage).append(',');
        num(j, "simTime", r.simulatedTime).append(',');
        num(j, "wallMs", r.wallClockMs).append(',');
        num(j, "tuples", r.tuplesExecuted).append(',');
        field(j, "timestamp", r.timestamp).append(',');
        j.append("\"placement\":{");
        boolean first = true;
        for (Map.Entry<String, String> e : r.placementSummary.entrySet()) {
            if (!first) {
                j.append(',');
            }
            field(j, e.getKey(), e.getValue());
            first = false;
        }
        j.append("}}");
    }

    private static StringBuilder field(StringBuilder j, String key, String value) {
        return j.append(quote(key)).append(':').append(quote(value));
    }

    private static StringBuilder num(StringBuilder j, String key, double v) {
        j.append(quote(key)).append(':');
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return j.append("null");
        }
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            return j.append((long) v);
        }
        return j.append(String.format(Locale.US, "%.6g", v));
    }

    private static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder q = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  q.append("\\\""); break;
                case '\\': q.append("\\\\"); break;
                case '\n': q.append("\\n"); break;
                case '\r': q.append("\\r"); break;
                case '\t': q.append("\\t"); break;
                default:
                    if (c < 0x20 || c > 0x7e) {
                        q.append(String.format("\\u%04x", (int) c));
                    } else {
                        q.append(c);
                    }
            }
        }
        return q.append('"').toString();
    }
}
