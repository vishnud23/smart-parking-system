package org.fog.smartparking;

/**
 * Module placement strategies evaluated by the Smart Parking simulation.
 *
 * <ul>
 *   <li><b>CLOUD_ONLY</b> - only the slot monitor runs on the edge controller;
 *       analytics, ANPR, occupancy and reservation logic all run in the cloud.
 *       This is the traditional centralised IoT baseline.</li>
 *   <li><b>FOG_HIERARCHICAL</b> - a hand-tuned three-tier placement:
 *       sensing and ANPR on edge controllers, occupancy aggregation and
 *       reservation/gate control on the zone gateways, long-term analytics
 *       and dynamic pricing in the cloud.</li>
 *   <li><b>EDGEWARDS</b> - greedy bottom-up placement: each module goes on
 *       the lowest device that has enough processing power and memory,
 *       moving up a tier only when it does not fit.</li>
 * </ul>
 */
public enum PlacementMode {

    CLOUD_ONLY("Cloud-Only (centralised baseline)"),
    FOG_HIERARCHICAL("Fog Hierarchical (edge + zone gateway + cloud)"),
    EDGEWARDS("Edge-ward (greedy bottom-up placement)");

    private final String label;

    PlacementMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static PlacementMode parse(String value) {
        if (value == null) {
            return FOG_HIERARCHICAL;
        }
        String v = value.trim().toUpperCase().replace('-', '_');
        switch (v) {
            case "CLOUD":
            case "CLOUD_ONLY":
                return CLOUD_ONLY;
            case "FOG":
            case "FOG_HIERARCHICAL":
                return FOG_HIERARCHICAL;
            case "EDGE":
            case "EDGEWARD":
            case "EDGEWARDS":
                return EDGEWARDS;
            default:
                throw new IllegalArgumentException("Unknown placement mode: " + value
                        + " (use CLOUD, FOG or EDGEWARDS)");
        }
    }
}
