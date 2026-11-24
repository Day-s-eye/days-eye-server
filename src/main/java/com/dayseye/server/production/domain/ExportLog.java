package com.dayseye.server.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** export_logs: 누가 언제 어떤 완성 파일을 내려받았는지 (내보내기 API가 남긴다) */
@Entity
@Table(name = "export_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExportLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_file_id", nullable = false, updatable = false)
    private Long bookFileId;

    @Column(name = "exported_by", nullable = false, updatable = false)
    private Long exportedBy;

    @Column(name = "exported_at", nullable = false, updatable = false)
    private LocalDateTime exportedAt;

    public static ExportLog of(long bookFileId, long userId, LocalDateTime nowUtc) {
        ExportLog log = new ExportLog();
        log.bookFileId = bookFileId;
        log.exportedBy = userId;
        log.exportedAt = nowUtc;
        return log;
    }
}
