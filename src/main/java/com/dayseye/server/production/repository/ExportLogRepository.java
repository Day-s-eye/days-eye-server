package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.ExportLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExportLogRepository extends JpaRepository<ExportLog, Long> {
}
