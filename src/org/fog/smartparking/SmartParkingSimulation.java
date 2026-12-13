package org.fog.smartparking;

import java.util.Calendar;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.fog.entities.FogBroker;
import org.fog.placement.ModulePlacement;
import org.fog.utils.TimeKeeper;

/**
 * Entry point of the Smart Parking System simulation for iFogSim.
 *
 * <p>A city-wide parking network is modelled as a four-tier fog hierarchy
 * (cloud, city proxy, zone gateways, section edge controllers) serving bay
 * occupancy sensors, ANPR entry cameras, LED guidance signs and barrier gates.
 * The same workload is run under three module-placement strategies so that
 * latency, energy, network load and cloud cost can be compared directly.</p>
 *
 * <pre>
 *   java ... org.fog.smartparking.SmartParkingSimulation --mode FOG
 *   java ... org.fog.smartparking.SmartParkingSimulation --mode CLOUD --zones 6
 * </pre>
 *
 * Each run prints a report and updates {@code results/summary.csv} and
 * {@code results/dashboard.html}. iFogSim keeps global static state, so run
 * one strategy per JVM (the scripts in {@code scripts/} do this for you).
 */
public final class SmartParkingSimulation {

    private SmartParkingSimulation() { }

    public static void main(String[] args) {
        ParkingConfig config;
        try {
            config = ParkingConfig.fromArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            ParkingConfig.printUsage();
            System.exit(2);
            return;
        }

        banner(config);
        Log.disable();

        try {
            // 1. Initialise CloudSim / iFogSim core
            CloudSim.init(1, Calendar.getInstance(), false);

            // 2. Broker acting on behalf of the parking operator
            FogBroker broker = new FogBroker("parking-operator");

            // 3. Application graph (modules, data flows, control loops)
            ParkingApplicationFactory.ParkingApplication parkingApp =
                    ParkingApplicationFactory.create(broker.getId());
            parkingApp.getApplication().setUserId(broker.getId());

            // 4. Physical infrastructure
            ParkingTopologyBuilder topology = new ParkingTopologyBuilder(config, broker.getId()).build();
            step("Topology ready: " + topology.getFogDevices().size() + " fog devices, "
                    + topology.getSensors().size() + " sensors, "
                    + topology.getActuators().size() + " actuators");

            // 5. Placement strategy
            ModulePlacement placement = PlacementStrategyFactory.create(
                    config.getMode(), topology, parkingApp.getApplication(), config);
            step("Placement strategy: " + config.getMode().label());

            // 6. Controller + deployment
            SmartParkingController controller = new SmartParkingController(
                    "smart-parking-controller", config, topology, parkingApp);
            controller.deploy(placement);

            // 7. Run
            TimeKeeper.getInstance().setSimulationStartTime(Calendar.getInstance().getTimeInMillis());
            step("Simulation running ...");
            CloudSim.startSimulation();
            // The controller prints the report and exits when the simulation ends.
        } catch (Exception e) {
            System.err.println("Simulation aborted: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void banner(ParkingConfig c) {
        String bar = SimulationReport.repeat('=', 78);
        System.out.println(bar);
        System.out.println("   SMART PARKING SYSTEM  -  Fog Computing Simulation on iFogSim");
        System.out.println("   IoT bay sensing | ANPR gate access | dynamic guidance | cloud analytics");
        System.out.println(bar);
        System.out.println(String.format("   Strategy : %s", c.getMode().label()));
        System.out.println(String.format("   Scale    : %d zones x %d sections x %d bays = %d bays",
                c.getZones(), c.getSectionsPerZone(), c.getSlotsPerSection(), c.totalSlots()));
        System.out.println(String.format("   Sensing  : bay sensors every %.0f ms, ANPR every %.0f ms",
                c.getSlotSensorInterval(), c.getCameraInterval()));
        System.out.println(bar);
    }

    private static void step(String msg) {
        System.out.println("  > " + msg);
    }
}
