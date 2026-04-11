package com.nekolb.lbv.Dao;

import com.nekolb.lbv.Model.VirtualServer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface VirtualServerJPA extends JpaRepository<VirtualServer, Integer> {

    // Find by name — useful for checking duplicates before creating
    Optional<VirtualServer> findByVirtualServerName(String virtualServerName);

    // Check if a name is already taken
    boolean existsByVirtualServerName(String virtualServerName);
}