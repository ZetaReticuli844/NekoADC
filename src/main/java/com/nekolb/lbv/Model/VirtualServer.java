package com.nekolb.lbv.Model;


import com.nekolb.lbv.Proxy.LbAlgorithm;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.Data;

import java.util.List;

@Entity
@Data
public class VirtualServer{
   @Id
   private Integer id;
   private String virtualServerName;
   private String virtualServerIP;
   private Integer port;
   private List<String> virtualServerServices;
   private LbAlgorithm lbAlgorithm;
}
