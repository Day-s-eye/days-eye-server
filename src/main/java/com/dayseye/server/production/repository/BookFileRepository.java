package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.BookFile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookFileRepository extends JpaRepository<BookFile, Long> {

    Optional<BookFile> findFirstByProjectIdOrderByVersionDesc(long projectId);
}
