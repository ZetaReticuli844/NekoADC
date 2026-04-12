package com.nekolb.lbv.Service;

import com.nekolb.lbv.Dao.VirtualServerJPA;
import com.nekolb.lbv.Proxy.LbAlgorithm;
import com.nekolb.lbv.Model.VirtualServer;
import com.nekolb.lbv.Proxy.ProxyEngine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class VirtualServerServiceImpl implements VirtualServerService {

    @Autowired
    VirtualServerJPA virtualServerJPA;

    @Autowired
    ProxyEngine proxyEngine;


    @Override
    public void addVirtualServer(String virtualServerName, String virtualServerIp, Integer port) {
        try {
            VirtualServer virtualServer = new VirtualServer();
            virtualServer.setVirtualServerName(virtualServerName);
            virtualServer.setVirtualServerIP(virtualServerIp);
            virtualServer.setPort(port);
            virtualServer.setLbAlgorithm(LbAlgorithm.ROUND_ROBIN);
            virtualServer.setVirtualServerServices(new ArrayList<>());
            virtualServerJPA.save(virtualServer);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    @Override
    public void updateVirtualServer(Integer id, String virtualServerName,
                                    String virtualServerIp, Integer port,
                                    LbAlgorithm lbAlgorithm) {
        try {
            VirtualServer vs = virtualServerJPA.findById(id)
                    .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

            if (proxyEngine.isRunning(vs.getVirtualServerName())) {
                proxyEngine.stopVServer(vs.getVirtualServerName());
            }

            vs.setVirtualServerName(virtualServerName);
            vs.setVirtualServerIP(virtualServerIp);
            vs.setPort(port);
            vs.setLbAlgorithm(lbAlgorithm);
            virtualServerJPA.save(vs);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    @Override
    public void deleteVirtualServer(Integer id) {
        try {
            VirtualServer vs = virtualServerJPA.findById(id)
                    .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

            if (proxyEngine.isRunning(vs.getVirtualServerName())) {
                proxyEngine.stopVServer(vs.getVirtualServerName());
            }

            virtualServerJPA.deleteById(id);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public VirtualServer getVirtualServerById(Integer id) {
        return virtualServerJPA.findById(id)
                .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));
    }

    @Override
    public List<VirtualServer> getAllVirtualServers() {
        return virtualServerJPA.findAll();
    }


    @Override
    public void bindService(Integer id, String ipPort) {
        try {
            if (ipPort == null || ipPort.isBlank()) {
                throw new IllegalArgumentException("Service address cannot be blank");
            }
            if (!ipPort.matches(".+:\\d+")) {
                throw new IllegalArgumentException("Service must be in ip:port format — got: " + ipPort);
            }

            VirtualServer vs = virtualServerJPA.findById(id)
                    .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

            List<String> services = vs.getVirtualServerServices();
            if (services == null) {
                services = new ArrayList<>();
            }

            if (services.contains(ipPort)) {
                System.out.println("[Service] Backend already bound: " + ipPort);
                return;
            }

            services.add(ipPort);
            vs.setVirtualServerServices(services);
            virtualServerJPA.save(vs);


            if (proxyEngine.isRunning(vs.getVirtualServerName())) {
                proxyEngine.restartVServer(vs);
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    @Override
    public void unbindService(Integer id, String ipPort) {
        try {
            VirtualServer vs = virtualServerJPA.findById(id)
                    .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

            List<String> services = vs.getVirtualServerServices();
            if (services == null || !services.contains(ipPort)) {
                System.out.println("[Service] Backend not found, nothing to unbind: " + ipPort);
                return;
            }

            services.remove(ipPort);
            vs.setVirtualServerServices(services);
            virtualServerJPA.save(vs);

            if (proxyEngine.isRunning(vs.getVirtualServerName())) {
                if (services.isEmpty()) {
                    // No backends left — stop entirely
                    proxyEngine.stopVServer(vs.getVirtualServerName());
                } else {
                    proxyEngine.restartVServer(vs);
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }


    @Override
    public void startVirtualServer(Integer id) throws IOException {
        VirtualServer vs = virtualServerJPA.findById(id)
                .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

        if (vs.getVirtualServerServices() == null || vs.getVirtualServerServices().isEmpty()) {
            throw new IllegalStateException(
                    "Cannot start '" + vs.getVirtualServerName() + "' — no backend services bound.");
        }

        proxyEngine.startVServer(vs);
    }


    @Override
    public void stopVirtualServer(Integer id) {
        VirtualServer vs = virtualServerJPA.findById(id)
                .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

        proxyEngine.stopVServer(vs.getVirtualServerName());
    }


    @Override
    public void restartVirtualServer(Integer id) throws IOException {
        VirtualServer vs = virtualServerJPA.findById(id)
                .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

        proxyEngine.restartVServer(vs);
    }

    @Override
    public boolean isRunning(Integer id) {
        VirtualServer vs = virtualServerJPA.findById(id)
                .orElseThrow(() -> new RuntimeException("VirtualServer not found: " + id));

        return proxyEngine.isRunning(vs.getVirtualServerName());
    }


    @Override
    public Map<String, Boolean> getAllRunningStatus() {
        return proxyEngine.getAllVServerStatus();
    }


    @Override
    public Map<String, Integer> getActiveConnectionCounts() {
        return proxyEngine.getActiveConnCounts();
    }
}