package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.MetadataVersion;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MetadataVersionRepository extends JpaRepository<MetadataVersion, Long> {

    Optional<MetadataVersion> findFirstByProjectIdOrderByVersionDesc(long projectId);
}
