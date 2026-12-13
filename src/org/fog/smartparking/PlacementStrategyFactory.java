package org.fog.smartparking;

import static org.fog.smartparking.ParkingConfig.*;

import java.util.ArrayList;
import java.util.List;

import org.fog.application.Application;
import org.fog.entities.FogDevice;
import org.fog.placement.ModuleMapping;
import org.fog.placement.ModulePlacement;
import org.fog.placement.ModulePlacementMapping;

/**
 * Translates a {@link PlacementMode} into a concrete iFogSim
 * {@link ModulePlacement}.
 *
 * <table border="1">
 *   <tr><th>Module</th><th>CLOUD_ONLY</th><th>FOG_HIERARCHICAL</th><th>EDGEWARDS</th></tr>
 *   <tr><td>slot_monitor</td><td>edge</td><td>edge</td><td>edge (pinned)</td></tr>
 *   <tr><td>plate_recognizer</td><td>cloud</td><td>edge</td><td>greedy</td></tr>
 *   <tr><td>occupancy_analyzer</td><td>cloud</td><td>zone gateway</td><td>greedy</td></tr>
 *   <tr><td>reservation_manager</td><td>cloud</td><td>zone gateway</td><td>greedy</td></tr>
 *   <tr><td>cloud_analytics</td><td>cloud</td><td>cloud</td><td>cloud (pinned)</td></tr>
 * </table>
 *
 * EDGEWARDS is a greedy bottom-up placement that follows the edge-ward rule:
 * each module starts on the lowest tier its inputs come from and moves one
 * tier up only when the device there lacks processing capacity or memory.
 * iFogSim's built-in ModulePlacementEdgewards left three of the five modules
 * of this application unplaced (their control loops never completed), so the
 * same rule is applied here explicitly and handed to ModulePlacementMapping.
 */
public final class PlacementStrategyFactory {

    private PlacementStrategyFactory() { }

    public static ModulePlacement create(PlacementMode mode, ParkingTopologyBuilder topo,
                                         Application application, ParkingConfig cfg) {
        ModuleMapping mapping = ModuleMapping.createModuleMapping();

        // Pinned in every strategy: bay sensing at the edge, analytics in the cloud
        for (FogDevice ctrl : topo.getControllers()) {
            mapping.addModuleToDevice(MOD_SLOT_MONITOR, ctrl.getName());
        }
        mapping.addModuleToDevice(MOD_CLOUD_ANALYTICS, DEV_CLOUD);

        switch (mode) {
            case CLOUD_ONLY:
                mapping.addModuleToDevice(MOD_PLATE_RECOGNIZER, DEV_CLOUD);
                mapping.addModuleToDevice(MOD_OCCUPANCY_ANALYZER, DEV_CLOUD);
                mapping.addModuleToDevice(MOD_RESERVATION_MGR, DEV_CLOUD);
                break;

            case FOG_HIERARCHICAL:
                for (FogDevice ctrl : topo.getControllers()) {
                    mapping.addModuleToDevice(MOD_PLATE_RECOGNIZER, ctrl.getName());
                }
                for (FogDevice gw : topo.getGateways()) {
                    mapping.addModuleToDevice(MOD_OCCUPANCY_ANALYZER, gw.getName());
                    mapping.addModuleToDevice(MOD_RESERVATION_MGR, gw.getName());
                }
                break;

            case EDGEWARDS:
            default:
                new EdgewardPlanner(topo, cfg).plan(mapping);
                break;
        }
        return new ModulePlacementMapping(topo.getFogDevices(), application, mapping);
    }

    /* ------------------------------------------------------------------ */
    /*  Greedy bottom-up (edge-ward) planner                              */
    /* ------------------------------------------------------------------ */
    private static final class EdgewardPlanner {

        // Tier levels: 3 = section controller, 2 = zone gateway, 1 = proxy, 0 = cloud
        private final ParkingTopologyBuilder topo;
        private final double slotRate;   // bay readings per ms reaching one controller
        private final double camRate;    // camera frames per ms reaching one controller
        private final int sectionsPerZone;
        private final int totalSections;

        // Load already committed per instance at each level {mips, ramMB}
        private final double[][] used = new double[4][2];

        EdgewardPlanner(ParkingTopologyBuilder topo, ParkingConfig cfg) {
            this.topo = topo;
            this.slotRate = cfg.getSlotsPerSection() / cfg.getSlotSensorInterval();
            this.camRate = 1.0 / cfg.getCameraInterval();
            this.sectionsPerZone = cfg.getSectionsPerZone();
            this.totalSections = cfg.totalSections();
        }

        void plan(ModuleMapping mapping) {
            // The pinned bay monitor already loads every controller
            commit(3, demandSlotMonitor(1), RAM_SLOT_MONITOR);
            commit(0, 0, RAM_CLOUD_ANALYTICS);

            int plate = place(mapping, MOD_PLATE_RECOGNIZER, 3, RAM_PLATE_RECOGNIZER, 1500 * camRate);
            int occ = place(mapping, MOD_OCCUPANCY_ANALYZER, 3, RAM_OCCUPANCY_ANALYZER, 500 * slotRate * 0.5);
            int start = Math.min(plate, occ);   // data only flows upward
            place(mapping, MOD_RESERVATION_MGR, start, RAM_RESERVATION_MGR,
                    1000 * camRate * 0.8 + 300 * slotRate * 0.5 * 0.3);
        }

        /** Places a module on the lowest level (from startLevel up) where it fits. */
        private int place(ModuleMapping mapping, String module, int startLevel, int ram, double perSection) {
            for (int level = startLevel; level >= 0; level--) {
                double mips = perSection * sectionsServed(level);
                if (level == 0 || fits(level, mips, ram)) {
                    commit(level, mips, ram);
                    for (FogDevice d : devicesAt(level)) {
                        mapping.addModuleToDevice(module, d.getName());
                    }
                    return level;
                }
            }
            return 0;
        }

        private boolean fits(int level, double mips, int ram) {
            double[] hw = hardware(level);
            return used[level][0] + mips <= hw[0] && used[level][1] + ram <= hw[1];
        }

        private void commit(int level, double mips, int ram) {
            used[level][0] += mips;
            used[level][1] += ram;
        }

        private double demandSlotMonitor(int sections) {
            return 300 * slotRate * sections;
        }

        private int sectionsServed(int level) {
            switch (level) {
                case 3:  return 1;
                case 2:  return sectionsPerZone;
                default: return totalSections;
            }
        }

        private static double[] hardware(int level) {
            switch (level) {
                case 3:  return HW_CONTROLLER;
                case 2:  return HW_GATEWAY;
                case 1:  return HW_PROXY;
                default: return HW_CLOUD;
            }
        }

        private List<FogDevice> devicesAt(int level) {
            switch (level) {
                case 3:  return topo.getControllers();
                case 2:  return topo.getGateways();
                case 1: {
                    List<FogDevice> l = new ArrayList<FogDevice>();
                    l.add(topo.getProxy());
                    return l;
                }
                default: {
                    List<FogDevice> l = new ArrayList<FogDevice>();
                    l.add(topo.getCloud());
                    return l;
                }
            }
        }
    }
}
