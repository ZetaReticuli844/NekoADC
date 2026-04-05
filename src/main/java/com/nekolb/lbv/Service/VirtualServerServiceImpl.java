package com.nekolb.lbv.Service;

import com.nekolb.lbv.Dao.VirtualServerJPA;
import com.nekolb.lbv.Model.VirtualServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VirtualServerServiceImpl implements VirtualServerService{
    @Autowired
    VirtualServerJPA virtualServerJPA;
    @Override
    public void addVirtualServer(String virtualServerName, String virtualServerIp, Integer port) {
        try {

            VirtualServer virtualServer = new VirtualServer();
            virtualServer.setVirtualServerName(virtualServerName);
            virtualServer.setVirtualServerIP(virtualServerIp);
            virtualServer.setPort(port);
            virtualServerJPA.save(virtualServer);
        }catch (Exception e){
            e.printStackTrace();
        }
    }
}
