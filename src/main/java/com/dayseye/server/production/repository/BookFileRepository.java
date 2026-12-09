package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.BookFile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookFileRepository extends JpaRepository<BookFile, Long> {

    Optional<BookFile> findFirstByBookIdOrderByVersionDesc(long bookId);

    /** 마지막으로 최종 승인한 파일 (다시 열어 새로 변환한 파일은 승인 전까지 빠진다) */
    Optional<BookFile> findFirstByBookIdAndApprovedAtIsNotNullOrderByVersionDesc(long bookId);
}
