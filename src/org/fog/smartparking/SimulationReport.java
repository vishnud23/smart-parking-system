package org.fog.smartparking;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Presents a {@link SimulationResult} three ways:
 * <ol>
 *   <li>a formatted console report (also saved as a .txt file),</li>
 *   <li>an upserted row in {@code summary.csv} (one row per mode and topology),</li>
 *   <li>a self-contained {@code dashboard.html} comparing every strategy run on
 *       the current topology.</li>
 * </ol>
 */
public final class SimulationReport {

    private static final int W = 78;

    private SimulationReport() { }

    public static void publish(SimulationResult r, ParkingConfig cfg) {
        String text = render(r);
        System.out.println(text);

        File dir = new File(cfg.getOutputDir());
        if (!dir.exists() && !dir.mkdirs()) {
            System.err.println("[report] Cannot create output directory " + dir.getAbsolutePath());
            return;
        }
        try {
            File txt = new File(dir, r.mode.name() + "_" + r.topology + "_report.txt");
            write(txt, text);

            File csv = new File(dir, "summary.csv");
            List<SimulationResult> all = upsertCsv(csv, r);

            File html = new File(dir, "dashboard.html");
            write(html, DashboardWriter.render(all, r.topology));

            System.out.println("  Results written to " + dir.getAbsolutePath());
            System.out.println("    - " + txt.getName());
            System.out.println("    - " + csv.getName());
            System.out.println("    - " + html.getName() + "   (open in a browser)");
            System.out.println();
        } catch (IOException e) {
            System.err.println("[report] Failed to write results: " + e.getMessage());
        }
    }

    /* ------------------------------------------------------------------ */
    /*  Console / text report                                             */
    /* ------------------------------------------------------------------ */
    static String render(SimulationResult r) {
        StringWriter sw = new StringWriter();
        PrintWriter o = new PrintWriter(sw);

        o.println();
        o.println(line('='));
        o.println(center("SMART PARKING  |  iFogSim EVALUATION REPORT"));
        o.println(line('='));
        kv(o, "Placement strategy", r.mode.label());
        kv(o, "Topology", r.zones + " zones x " + r.sections + " sections x "
                + r.slotsPerSection + " bays  (" + (r.zones * r.sections * r.slotsPerSection) + " bays)");
        kv(o, "Infrastructure", r.fogDevices + " fog devices, " + r.sensors + " sensors, "
                + r.actuators + " actuators");
        kv(o, "Simulated time", fmt(r.simulatedTime, 0) + " time units");
        kv(o, "Wall-clock time", r.wallClockMs + " ms");
        kv(o, "Completed at", r.timestamp);

        section(o, "MODULE PLACEMENT");
        for (Map.Entry<String, String> e : r.placementSummary.entrySet()) {
            kv(o, e.getKey(), e.getValue());
        }

        section(o, "END-TO-END CONTROL LOOP LATENCY");
        kv(o, ParkingApplicationFactory.LOOP_GUIDANCE, ms(r.guidanceLoopMs));
        kv(o, ParkingApplicationFactory.LOOP_GATE, ms(r.gateLoopMs));
        kv(o, ParkingApplicationFactory.LOOP_SYNC, ms(r.syncLoopMs));

        section(o, "ENERGY CONSUMPTION (Joules)");
        kv(o, "Cloud data-centre", fmt(r.energyCloud, 2));
        kv(o, "City proxy", fmt(r.energyProxy, 2));
        kv(o, "Zone gateways (all)", fmt(r.energyGateways, 2));
        kv(o, "Edge controllers (all)", fmt(r.energyEdge, 2));
        kv(o, "TOTAL", fmt(r.energyTotal(), 2));

        section(o, "COST & NETWORK");
        kv(o, "Cloud execution cost", fmt(r.cloudCost, 2));
        kv(o, "Network usage", fmt(r.networkUsage, 2) + " (bytes x latency / time)");

        if (!r.tupleCpuTime.isEmpty()) {
            section(o, "TUPLE PROCESSING");
            o.println(String.format(Locale.US, "  %-28s %14s %16s", "Tuple type", "Executed", "Avg CPU time"));
            o.println("  " + repeat('-', W - 4));
            for (Map.Entry<String, Double> e : r.tupleCpuTime.entrySet()) {
                Integer n = r.tupleCounts.get(e.getKey());
                o.println(String.format(Locale.US, "  %-28s %14s %16s",
                        e.getKey(), n == null ? "-" : String.valueOf(n), fmt(e.getValue(), 4)));
            }
        }

        o.println(line('='));
        o.flush();
        return sw.toString();
    }

    private static void section(PrintWriter o, String title) {
        o.println();
        o.println("  " + title);
        o.println("  " + repeat('-', W - 4));
    }

    private static void kv(PrintWriter o, String k, String v) {
        o.println(String.format(Locale.US, "  %-34s %s", k, v));
    }

    private static String line(char c) {
        return repeat(c, W);
    }

    private static String center(String s) {
        int pad = Math.max(0, (W - s.length()) / 2);
        return repeat(' ', pad) + s;
    }

    static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    static String fmt(double v, int decimals) {
        if (Double.isNaN(v)) {
            return "n/a";
        }
        return String.format(Locale.US, "%,." + decimals + "f", v);
    }

    static String ms(double v) {
        return Double.isNaN(v) ? "n/a (loop not completed)" : fmt(v, 3) + " ms";
    }

    /* ------------------------------------------------------------------ */
    /*  CSV persistence                                                   */
    /* ------------------------------------------------------------------ */
    private static List<SimulationResult> upsertCsv(File csv, SimulationResult current) throws IOException {
        Map<String, SimulationResult> rows = new LinkedHashMap<String, SimulationResult>();
        if (csv.exists()) {
            List<String> lines = Files.readAllLines(csv.toPath(), StandardCharsets.UTF_8);
            for (int i = 1; i < lines.size(); i++) {
                SimulationResult old = SimulationResult.fromCsvRow(lines.get(i));
                if (old != null) {
                    rows.put(old.key(), old);
                }
            }
        }
        rows.put(current.key(), current);

        StringBuilder sb = new StringBuilder(SimulationResult.CSV_HEADER).append('\n');
        for (SimulationResult r : rows.values()) {
            sb.append(r.toCsvRow()).append('\n');
        }
        write(csv, sb.toString());
        return new ArrayList<SimulationResult>(rows.values());
    }

    private static void write(File f, String content) throws IOException {
        Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
