package com.nekolb.lbv.Model;

import com.nekolb.lbv.Proxy.LbAlgorithm;
import jakarta.persistence.*;
import lombok.Data;


import java.util.ArrayList;
import java.util.List;

@Entity
@Data
@Table(name = "virtual_server")
public class VirtualServer {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Integer id;

   @Column(nullable = false, unique = true)
   private String virtualServerName;

   @Column(nullable = false)
   private String virtualServerIP;

   @Column(nullable = false)
   private Integer port;

   /**
    * Backend services in "ip:port" format.
    * e.g. ["192.168.1.10:8080", "192.168.1.11:8080"]
    *
    * Stored in a separate join table: virtual_server_services
    * Each string is one row in that table.
    */
   @ElementCollection(fetch = FetchType.EAGER)
   @CollectionTable(
           name = "virtual_server_services",
           joinColumns = @JoinColumn(name = "virtual_server_id")
   )
   @Column(name = "service_address")
   private List<String> virtualServerServices = new ArrayList<>();

   @Enumerated(EnumType.STRING)
   @Column(nullable = false)
   private LbAlgorithm lbAlgorithm = LbAlgorithm.ROUND_ROBIN;
}
