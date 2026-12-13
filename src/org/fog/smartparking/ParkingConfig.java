package org.fog.smartparking;

/**
 * Central configuration of the Smart Parking scenario.
 *
 * Every number that shapes the experiment lives here, so the scenario can be
 * re-parameterised from the command line without touching the model code.
 *
 * <pre>
 *   --mode      CLOUD | FOG | EDGEWARDS     placement strategy   (default FOG)
 *   --zones     N                           parking zones        (default 4)
 *   --sections  N                           sections per zone    (default 3)
 *   --slots     N                           slot sensors/section (default 6)
 *   --slotRate  ms                          slot sensor period   (default 10)
 *   --camRate   ms                          ANPR camera period   (default 20)
 *   --out       dir                         results directory    (default results-parking)
 * </pre>
 */
public final class ParkingConfig {

    /* ------------------------------------------------------------------ */
    /*  Identity                                                          */
    /* ------------------------------------------------------------------ */
    public static final String APP_ID = "smart_parking";

    /* ------------------------------------------------------------------ */
    /*  Application module names                                          */
    /* ------------------------------------------------------------------ */
    public static final String MOD_SLOT_MONITOR      = "slot_monitor";
    public static final String MOD_PLATE_RECOGNIZER  = "plate_recognizer";
    public static final String MOD_OCCUPANCY_ANALYZER = "occupancy_analyzer";
    public static final String MOD_RESERVATION_MGR   = "reservation_manager";
    public static final String MOD_CLOUD_ANALYTICS   = "cloud_analytics";

    /* ------------------------------------------------------------------ */
    /*  Sensor / actuator types (also used as edge endpoints)             */
    /* ------------------------------------------------------------------ */
    public static final String SENSOR_SLOT    = "SLOT_SENSOR";
    public static final String SENSOR_CAMERA  = "ANPR_CAMERA";
    public static final String ACT_SIGN       = "GUIDANCE_SIGN";
    public static final String ACT_BARRIER    = "BARRIER_GATE";

    /* ------------------------------------------------------------------ */
    /*  Tuple types                                                       */
    /* ------------------------------------------------------------------ */
    public static final String T_OCCUPANCY_EVENT   = "OCCUPANCY_EVENT";
    public static final String T_PLATE_DATA        = "PLATE_DATA";
    public static final String T_ZONE_AVAILABILITY = "ZONE_AVAILABILITY";
    public static final String T_SIGN_UPDATE       = "SIGN_UPDATE";
    public static final String T_GATE_COMMAND      = "GATE_COMMAND";
    public static final String T_PARKING_STATS     = "PARKING_STATS";
    public static final String T_PRICING_UPDATE    = "PRICING_UPDATE";

    /* ------------------------------------------------------------------ */
    /*  Device name prefixes                                              */
    /* ------------------------------------------------------------------ */
    public static final String DEV_CLOUD      = "cloud";
    public static final String DEV_PROXY      = "city-proxy";
    public static final String DEV_GATEWAY    = "zone-gw";      // zone-gw-<z>
    public static final String DEV_CONTROLLER = "lot-ctrl";     // lot-ctrl-<z>-<s>

    /* ------------------------------------------------------------------ */
    /*  Hardware profiles                                                 */
    /*  {mips, ram(MB), upBw, downBw, ratePerMips, busyPower, idlePower}  */
    /* ------------------------------------------------------------------ */
    public static final double[] HW_CLOUD      = {44800, 40000,   100, 10000, 0.01, 16 * 103,  16 * 83.25};
    public static final double[] HW_PROXY      = { 2800,  4000, 10000, 10000, 0.0,  107.339,   83.4333};
    public static final double[] HW_GATEWAY    = { 2800,  4000, 10000, 10000, 0.0,  107.339,   83.4333};
    public static final double[] HW_CONTROLLER = { 1500,  1000, 10000,   270, 0.0,   87.53,    82.44};

    /* ------------------------------------------------------------------ */
    /*  Link latencies (ms)                                               */
    /* ------------------------------------------------------------------ */
    public static final double LAT_PROXY_TO_CLOUD   = 100.0;  // WAN / internet backbone
    public static final double LAT_GATEWAY_TO_PROXY =   4.0;  // metro fibre
    public static final double LAT_CTRL_TO_GATEWAY  =   2.0;  // campus LAN / 5G
    public static final double LAT_SENSOR           =   1.0;  // LoRa / BLE / PoE hop
    public static final double LAT_ACTUATOR         =   1.0;

    /* ------------------------------------------------------------------ */
    /*  Module RAM (MB)                                                   */
    /* ------------------------------------------------------------------ */
    public static final int RAM_SLOT_MONITOR       = 10;
    public static final int RAM_PLATE_RECOGNIZER   = 128;
    public static final int RAM_OCCUPANCY_ANALYZER = 64;
    public static final int RAM_RESERVATION_MGR    = 64;
    public static final int RAM_CLOUD_ANALYTICS    = 512;

    /* ------------------------------------------------------------------ */
    /*  Runtime-tunable parameters                                        */
    /* ------------------------------------------------------------------ */
    private PlacementMode mode = PlacementMode.FOG_HIERARCHICAL;
    private int zones = 4;
    private int sectionsPerZone = 3;
    private int slotsPerSection = 6;
    private double slotSensorInterval = 10.0;
    private double cameraInterval = 20.0;
    private String outputDir = "results-parking";

    public static ParkingConfig fromArgs(String[] args) {
        ParkingConfig c = new ParkingConfig();
        if (args == null) {
            return c;
        }
        for (int i = 0; i < args.length; i++) {
            String key = args[i];
            String val = (i + 1 < args.length) ? args[i + 1] : null;
            switch (key) {
                case "--mode":     c.mode = PlacementMode.parse(val); i++; break;
                case "--zones":    c.zones = positiveInt(key, val); i++; break;
                case "--sections": c.sectionsPerZone = positiveInt(key, val); i++; break;
                case "--slots":    c.slotsPerSection = positiveInt(key, val); i++; break;
                case "--slotRate": c.slotSensorInterval = positiveDouble(key, val); i++; break;
                case "--camRate":  c.cameraInterval = positiveDouble(key, val); i++; break;
                case "--out":      c.outputDir = require(key, val); i++; break;
                case "--help":
                case "-h":
                    printUsage();
                    System.exit(0);
                    break;
                default:
                    // Allow a bare mode name as the first argument, e.g. "CLOUD"
                    if (i == 0 && !key.startsWith("--")) {
                        c.mode = PlacementMode.parse(key);
                    } else {
                        throw new IllegalArgumentException("Unknown option: " + key);
                    }
            }
        }
        return c;
    }

    private static String require(String key, String val) {
        if (val == null) {
            throw new IllegalArgumentException("Missing value for " + key);
        }
        return val;
    }

    private static int positiveInt(String key, String val) {
        int v = Integer.parseInt(require(key, val));
        if (v < 1) {
            throw new IllegalArgumentException(key + " must be >= 1");
        }
        return v;
    }

    private static double positiveDouble(String key, String val) {
        double v = Double.parseDouble(require(key, val));
        if (v <= 0) {
            throw new IllegalArgumentException(key + " must be > 0");
        }
        return v;
    }

    public static void printUsage() {
        System.out.println("Usage: SmartParkingSimulation [--mode CLOUD|FOG|EDGEWARDS] [--zones N]"
                + " [--sections N] [--slots N] [--slotRate ms] [--camRate ms] [--out dir]");
    }

    /* ------------------------------------------------------------------ */
    /*  Accessors                                                         */
    /* ------------------------------------------------------------------ */
    public PlacementMode getMode()          { return mode; }
    public int getZones()                   { return zones; }
    public int getSectionsPerZone()         { return sectionsPerZone; }
    public int getSlotsPerSection()         { return slotsPerSection; }
    public double getSlotSensorInterval()   { return slotSensorInterval; }
    public double getCameraInterval()       { return cameraInterval; }
    public String getOutputDir()            { return outputDir; }

    public int totalSections()  { return zones * sectionsPerZone; }
    public int totalSlots()     { return totalSections() * slotsPerSection; }

    /** Short key identifying the topology size, used to group results. */
    public String topologyKey() {
        return zones + "x" + sectionsPerZone + "x" + slotsPerSection;
    }
}
