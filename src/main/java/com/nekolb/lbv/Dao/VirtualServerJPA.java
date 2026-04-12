package com.nekolb.lbv.Dao;

import com.nekolb.lbv.Model.VirtualServer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface VirtualServerJPA extends JpaRepository<VirtualServer, Integer> {


    Optional<VirtualServer> findByVirtualServerName(String virtualServerName);

    boolean existsByVirtualServerName(String virtualServerName);
}