package com.dayseye.server.production.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** DAISY 구조 전체 (S3 metadata/v{version}.json과 같은 모양) */
public record MetadataDocument(
        @Valid @NotNull(message = "필수 입력입니다") Biblio biblio,
        @NotNull(message = "필수 입력입니다") List<@Valid @NotNull(message = "필수 입력입니다") MetadataBlock> blocks) {

    /** 확인 필요 블록·서지 항목 수 (화면 안내용) */
    public int needsCheckCount() {
        int blockCount = (int) blocks.stream().filter(MetadataBlock::needsCheck).count();
        return blockCount + (biblio == null ? 0 : biblio.needsCheck().size());
    }
}
