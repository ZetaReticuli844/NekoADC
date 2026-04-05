package com.nekolb.lbv.Controller;

import com.nekolb.lbv.Model.VirtualServer;
import com.nekolb.lbv.Proxy.LbAlgorithm;
import com.nekolb.lbv.Proxy.ProxyEngine;
import com.nekolb.lbv.Proxy.ProxyWorker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;

import static com.nekolb.lbv.Proxy.LbAlgorithm.ROUND_ROBIN;


@RestController
@RequestMapping("/api")
public class VirtualServerController {

    @Autowired
    ProxyEngine proxyEngine;  // ← ProxyEngine, not ProxyWorker

    @PostMapping("/startVserver")
    public String startVserver() {
        VirtualServer vs = new VirtualServer();
        vs.setVirtualServerName("Test1");
        vs.setVirtualServerIP("127.0.0.1");
        vs.setPort(9090);  // avoid 443 locally — needs root/sudo
        vs.setId(1);
        vs.setVirtualServerServices(Arrays.asList("127.0.0.1:8080")); // ← must be ip:port format
        vs.setLbAlgorithm(LbAlgorithm.ROUND_ROBIN);

        try {
            proxyEngine.startVServer(vs);
            return "VServer started: " + vs.getVirtualServerName();
        } catch (IOException e) {
            return "Failed to start: " + e.getMessage();
        }
    }

    @PostMapping("/stopVserver")
    public String stopVserver() {
        proxyEngine.stopVServer("Test1");
        return "VServer stopped";
    }

    @GetMapping("/status")
    public Map<String, Boolean> status() {
        return proxyEngine.getAllVServerStatus();
    }

    @GetMapping("/connections")
    public Map<String, Integer> connections() {
        return proxyEngine.getActiveConnCounts();
    }
}