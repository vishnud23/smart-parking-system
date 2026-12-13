package org.fog.smartparking;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import org.cloudbus.cloudsim.Host;
import org.cloudbus.cloudsim.Pe;
import org.cloudbus.cloudsim.Storage;
import org.cloudbus.cloudsim.power.PowerHost;
import org.cloudbus.cloudsim.provisioners.RamProvisionerSimple;
import org.cloudbus.cloudsim.sdn.overbooking.BwProvisionerOverbooking;
import org.cloudbus.cloudsim.sdn.overbooking.PeProvisionerOverbooking;
import org.fog.entities.Actuator;
import org.fog.entities.FogDevice;
import org.fog.entities.FogDeviceCharacteristics;
import org.fog.entities.Sensor;
import org.fog.policy.AppModuleAllocationPolicy;
import org.fog.scheduler.StreamOperatorScheduler;
import org.fog.utils.FogLinearPowerModel;
import org.fog.utils.FogUtils;
import org.fog.utils.distribution.DeterministicDistribution;

/**
 * Builds the four-tier physical infrastructure of a city-wide smart parking
 * network:
 *
 * <pre>
 *  Level 0   cloud                     city data-centre (analytics, pricing)
 *              |  100 ms WAN
 *  Level 1   city-proxy                ISP / municipal aggregation gateway
 *              |  4 ms metro fibre
 *  Level 2   zone-gw-z                 one fog gateway per parking zone
 *              |  2 ms LAN / 5G
 *  Level 3   lot-ctrl-z-s              edge controller per parking section
 *              |  1 ms
 *            +- SLOT_SENSOR x N        ultrasonic / magnetometer bay sensors
 *            +- ANPR_CAMERA            licence-plate camera at section entry
 *            +- GUIDANCE_SIGN          LED "spaces free" variable message sign
 *            `- BARRIER_GATE           automated entry barrier
 * </pre>
 */
public final class ParkingTopologyBuilder {

    private final ParkingConfig config;
    private final int userId;

    private final List<FogDevice> fogDevices = new ArrayList<FogDevice>();
    private final List<Sensor> sensors = new ArrayList<Sensor>();
    private final List<Actuator> actuators = new ArrayList<Actuator>();

    private final List<FogDevice> gateways = new ArrayList<FogDevice>();
    private final List<FogDevice> controllers = new ArrayList<FogDevice>();
    private FogDevice cloud;
    private FogDevice proxy;

    public ParkingTopologyBuilder(ParkingConfig config, int userId) {
        this.config = config;
        this.userId = userId;
    }

    public ParkingTopologyBuilder build() {
        cloud = createFogDevice(ParkingConfig.DEV_CLOUD, ParkingConfig.HW_CLOUD, 0);
        cloud.setParentId(-1);
        fogDevices.add(cloud);

        proxy = createFogDevice(ParkingConfig.DEV_PROXY, ParkingConfig.HW_PROXY, 1);
        proxy.setParentId(cloud.getId());
        proxy.setUplinkLatency(ParkingConfig.LAT_PROXY_TO_CLOUD);
        fogDevices.add(proxy);

        for (int z = 0; z < config.getZones(); z++) {
            FogDevice gateway = createFogDevice(ParkingConfig.DEV_GATEWAY + "-" + z,
                    ParkingConfig.HW_GATEWAY, 2);
            gateway.setParentId(proxy.getId());
            gateway.setUplinkLatency(ParkingConfig.LAT_GATEWAY_TO_PROXY);
            fogDevices.add(gateway);
            gateways.add(gateway);

            for (int s = 0; s < config.getSectionsPerZone(); s++) {
                buildSection(gateway, z, s);
            }
        }
        return this;
    }

    /** One parking section: an edge controller plus its field devices. */
    private void buildSection(FogDevice gateway, int zone, int section) {
        String id = zone + "-" + section;
        FogDevice ctrl = createFogDevice(ParkingConfig.DEV_CONTROLLER + "-" + id,
                ParkingConfig.HW_CONTROLLER, 3);
        ctrl.setParentId(gateway.getId());
        ctrl.setUplinkLatency(ParkingConfig.LAT_CTRL_TO_GATEWAY);
        fogDevices.add(ctrl);
        controllers.add(ctrl);

        String appId = ParkingConfig.APP_ID;

        for (int b = 0; b < config.getSlotsPerSection(); b++) {
            Sensor bay = new Sensor("bay-" + id + "-" + b, ParkingConfig.SENSOR_SLOT, userId, appId,
                    new DeterministicDistribution(config.getSlotSensorInterval()));
            bay.setGatewayDeviceId(ctrl.getId());
            bay.setLatency(ParkingConfig.LAT_SENSOR);
            sensors.add(bay);
        }

        Sensor camera = new Sensor("anpr-" + id, ParkingConfig.SENSOR_CAMERA, userId, appId,
                new DeterministicDistribution(config.getCameraInterval()));
        camera.setGatewayDeviceId(ctrl.getId());
        camera.setLatency(ParkingConfig.LAT_SENSOR);
        sensors.add(camera);

        Actuator sign = new Actuator("sign-" + id, userId, appId, ParkingConfig.ACT_SIGN);
        sign.setGatewayDeviceId(ctrl.getId());
        sign.setLatency(ParkingConfig.LAT_ACTUATOR);
        actuators.add(sign);

        Actuator barrier = new Actuator("barrier-" + id, userId, appId, ParkingConfig.ACT_BARRIER);
        barrier.setGatewayDeviceId(ctrl.getId());
        barrier.setLatency(ParkingConfig.LAT_ACTUATOR);
        actuators.add(barrier);
    }

    /**
     * Creates a fog device from a hardware profile
     * {mips, ram, upBw, downBw, ratePerMips, busyPower, idlePower}.
     */
    private static FogDevice createFogDevice(String name, double[] hw, int level) {
        long mips = (long) hw[0];
        int ram = (int) hw[1];
        long upBw = (long) hw[2];
        long downBw = (long) hw[3];
        double ratePerMips = hw[4];
        double busyPower = hw[5];
        double idlePower = hw[6];

        List<Pe> peList = new ArrayList<Pe>();
        peList.add(new Pe(0, new PeProvisionerOverbooking(mips)));

        int hostId = FogUtils.generateEntityId();
        long storage = 1000000;  // 1 TB
        int bw = 10000;

        PowerHost host = new PowerHost(
                hostId,
                new RamProvisionerSimple(ram),
                new BwProvisionerOverbooking(bw),
                storage,
                peList,
                new StreamOperatorScheduler(peList),
                new FogLinearPowerModel(busyPower, idlePower));

        List<Host> hostList = new ArrayList<Host>();
        hostList.add(host);

        String arch = "x86";
        String os = "Linux";
        String vmm = "Xen";
        double timeZone = 5.5;          // IST
        double cost = 3.0;              // per second of processing
        double costPerMem = 0.05;
        double costPerStorage = 0.001;
        double costPerBw = 0.0;
        LinkedList<Storage> storageList = new LinkedList<Storage>();

        FogDeviceCharacteristics characteristics = new FogDeviceCharacteristics(
                arch, os, vmm, host, timeZone, cost, costPerMem, costPerStorage, costPerBw);

        FogDevice device;
        try {
            device = new FogDevice(name, characteristics, new AppModuleAllocationPolicy(hostList),
                    storageList, 10, upBw, downBw, 0, ratePerMips);
        } catch (Exception e) {
            throw new IllegalStateException("Could not create fog device " + name, e);
        }
        device.setLevel(level);
        return device;
    }

    /* ------------------------------------------------------------------ */
    public List<FogDevice> getFogDevices()   { return fogDevices; }
    public List<Sensor> getSensors()         { return sensors; }
    public List<Actuator> getActuators()     { return actuators; }
    public List<FogDevice> getGateways()     { return gateways; }
    public List<FogDevice> getControllers()  { return controllers; }
    public FogDevice getCloud()              { return cloud; }
    public FogDevice getProxy()              { return proxy; }
}
