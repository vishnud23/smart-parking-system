package org.fog.smartparking;

import static org.fog.smartparking.ParkingConfig.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.fog.application.AppEdge;
import org.fog.application.AppLoop;
import org.fog.application.Application;
import org.fog.application.selectivity.FractionalSelectivity;
import org.fog.entities.Tuple;

/**
 * Defines the Smart Parking application as a Distributed Data Flow (DDF)
 * graph of iFogSim {@code AppModule}s.
 *
 * <pre>
 *  SLOT_SENSOR --> slot_monitor --OCCUPANCY_EVENT--> occupancy_analyzer --SIGN_UPDATE--> GUIDANCE_SIGN
 *                                                         |
 *                                                ZONE_AVAILABILITY
 *                                                         v
 *  ANPR_CAMERA --> plate_recognizer --PLATE_DATA--> reservation_manager --GATE_COMMAND--> BARRIER_GATE
 *                                                      |        ^
 *                                         PARKING_STATS|        |PRICING_UPDATE
 *                                          (periodic)  v        |(periodic)
 *                                                   cloud_analytics
 * </pre>
 *
 * Three control loops are tracked for end-to-end latency:
 * <ol>
 *   <li><b>Bay Guidance</b>: bay sensor -> sign refresh (driver sees a free space)</li>
 *   <li><b>Gate Access</b>: ANPR capture -> barrier opens (vehicle admitted)</li>
 *   <li><b>Analytics Sync</b>: reservation state -> cloud analytics</li>
 * </ol>
 */
public final class ParkingApplicationFactory {

    public static final String LOOP_GUIDANCE = "Bay Guidance  (sensor -> sign)";
    public static final String LOOP_GATE     = "Gate Access   (ANPR -> barrier)";
    public static final String LOOP_SYNC     = "Analytics Sync (fog -> cloud)";

    /** The application plus its named latency loops, in display order. */
    public static final class ParkingApplication {
        private final Application application;
        private final Map<String, AppLoop> loops;

        ParkingApplication(Application application, Map<String, AppLoop> loops) {
            this.application = application;
            this.loops = loops;
        }

        public Application getApplication()    { return application; }
        public Map<String, AppLoop> getLoops() { return loops; }
    }

    private ParkingApplicationFactory() { }

    public static ParkingApplication create(int userId) {
        Application app = Application.createApplication(APP_ID, userId);

        /* ---------------- Modules (name, RAM in MB) ---------------- */
        app.addAppModule(MOD_SLOT_MONITOR,       RAM_SLOT_MONITOR);
        app.addAppModule(MOD_PLATE_RECOGNIZER,   RAM_PLATE_RECOGNIZER);
        app.addAppModule(MOD_OCCUPANCY_ANALYZER, RAM_OCCUPANCY_ANALYZER);
        app.addAppModule(MOD_RESERVATION_MGR,    RAM_RESERVATION_MGR);
        app.addAppModule(MOD_CLOUD_ANALYTICS,    RAM_CLOUD_ANALYTICS);

        /* ---------------- Edges ----------------
         * addAppEdge(source, destination, tupleCpuLength(MI), tupleNwLength(bytes),
         *            tupleType, direction, edgeType)
         * periodic variant adds periodicity (ms) after destination.               */

        // Field devices -> edge
        app.addAppEdge(SENSOR_SLOT,   MOD_SLOT_MONITOR,     300,   100,   SENSOR_SLOT,   Tuple.UP, AppEdge.SENSOR);
        app.addAppEdge(SENSOR_CAMERA, MOD_PLATE_RECOGNIZER, 1500, 20000,  SENSOR_CAMERA, Tuple.UP, AppEdge.SENSOR);

        // Edge -> zone intelligence
        app.addAppEdge(MOD_SLOT_MONITOR,     MOD_OCCUPANCY_ANALYZER, 500, 100, T_OCCUPANCY_EVENT, Tuple.UP, AppEdge.MODULE);
        app.addAppEdge(MOD_PLATE_RECOGNIZER, MOD_RESERVATION_MGR,   1000, 200, T_PLATE_DATA,      Tuple.UP, AppEdge.MODULE);
        app.addAppEdge(MOD_OCCUPANCY_ANALYZER, MOD_RESERVATION_MGR,  300, 200, T_ZONE_AVAILABILITY, Tuple.UP, AppEdge.MODULE);

        // Zone intelligence -> actuators
        app.addAppEdge(MOD_OCCUPANCY_ANALYZER, ACT_SIGN,    100, 50, T_SIGN_UPDATE,  Tuple.DOWN, AppEdge.ACTUATOR);
        app.addAppEdge(MOD_RESERVATION_MGR,    ACT_BARRIER, 100, 50, T_GATE_COMMAND, Tuple.DOWN, AppEdge.ACTUATOR);

        // Fog <-> cloud periodic synchronisation
        app.addAppEdge(MOD_RESERVATION_MGR, MOD_CLOUD_ANALYTICS, 100, 1000, 1000, T_PARKING_STATS,  Tuple.UP,   AppEdge.MODULE);
        app.addAppEdge(MOD_CLOUD_ANALYTICS, MOD_RESERVATION_MGR, 200,  200,  500, T_PRICING_UPDATE, Tuple.DOWN, AppEdge.MODULE);

        /* ---------------- Tuple mappings (input -> output, selectivity) --------- */
        // Only bay state *changes* are forwarded (~50% of readings in a busy lot)
        app.addTupleMapping(MOD_SLOT_MONITOR, SENSOR_SLOT, T_OCCUPANCY_EVENT, new FractionalSelectivity(0.5));
        // ~80% of frames contain a readable plate
        app.addTupleMapping(MOD_PLATE_RECOGNIZER, SENSOR_CAMERA, T_PLATE_DATA, new FractionalSelectivity(0.8));
        // Every occupancy change refreshes the sign; zone summaries are batched
        app.addTupleMapping(MOD_OCCUPANCY_ANALYZER, T_OCCUPANCY_EVENT, T_SIGN_UPDATE, new FractionalSelectivity(1.0));
        app.addTupleMapping(MOD_OCCUPANCY_ANALYZER, T_OCCUPANCY_EVENT, T_ZONE_AVAILABILITY, new FractionalSelectivity(0.3));
        // Every recognised plate yields a gate decision (open / deny / reroute)
        app.addTupleMapping(MOD_RESERVATION_MGR, T_PLATE_DATA, T_GATE_COMMAND, new FractionalSelectivity(1.0));

        /* ---------------- Latency-critical control loops ---------------- */
        Map<String, AppLoop> loops = new LinkedHashMap<String, AppLoop>();
        loops.put(LOOP_GUIDANCE, new AppLoop(new ArrayList<String>(Arrays.asList(
                SENSOR_SLOT, MOD_SLOT_MONITOR, MOD_OCCUPANCY_ANALYZER, ACT_SIGN))));
        loops.put(LOOP_GATE, new AppLoop(new ArrayList<String>(Arrays.asList(
                SENSOR_CAMERA, MOD_PLATE_RECOGNIZER, MOD_RESERVATION_MGR, ACT_BARRIER))));
        loops.put(LOOP_SYNC, new AppLoop(new ArrayList<String>(Arrays.asList(
                MOD_RESERVATION_MGR, MOD_CLOUD_ANALYTICS))));

        List<AppLoop> loopList = new ArrayList<AppLoop>(loops.values());
        app.setLoops(loopList);

        return new ParkingApplication(app, loops);
    }
}
