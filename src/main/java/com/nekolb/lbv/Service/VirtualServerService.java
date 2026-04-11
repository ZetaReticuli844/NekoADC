package com.nekolb.lbv.Service;

import com.nekolb.lbv.Model.VirtualServer;

import java.util.List;


import java.io.IOException;
import java.util.List;
import java.util.Map;

public interface VirtualServerService {

    // ── CRUD ──────────────────────────────────────────────────────────────────

    void addVirtualServer(String virtualServerName, String virtualServerIp, Integer port);

    void updateVirtualServer(Integer id, String virtualServerName,
                             String virtualServerIp, Integer port, com.nekolb.lbv.Proxy.LbAlgorithm lbAlgorithm);

    void deleteVirtualServer(Integer id);

    VirtualServer getVirtualServerById(Integer id);

    List<VirtualServer> getAllVirtualServers();

    // ── Backend service binding ───────────────────────────────────────────────

    void bindService(Integer id, String ipPort);

    void unbindService(Integer id, String ipPort);

    // ── Proxy lifecycle ───────────────────────────────────────────────────────

    void startVirtualServer(Integer id) throws IOException;

    void stopVirtualServer(Integer id);

    void restartVirtualServer(Integer id) throws IOException;

    // ── Status ────────────────────────────────────────────────────────────────

    boolean isRunning(Integer id);

    Map<String, Boolean> getAllRunningStatus();

    Map<String, Integer> getActiveConnectionCounts();
}