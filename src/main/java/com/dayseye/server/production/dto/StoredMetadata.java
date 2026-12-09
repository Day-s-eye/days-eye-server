package com.dayseye.server.production.dto;

import java.util.List;

/**
 * S3 metadata/v{version}.json에 저장하는 모양: MetadataDocument(biblio, blocks) + 워커가 남긴 checks.
 * 예전 파일과 사람이 처음 고친 판에는 checks가 없을 수 있다 (빈 목록으로 읽음).
 */
public record StoredMetadata(Biblio biblio, List<MetadataBlock> blocks, List<MetadataCheck> checks) {

    public StoredMetadata {
        blocks = blocks == null ? List.of() : blocks;
        checks = checks == null ? List.of() : List.copyOf(checks);
    }

    public MetadataDocument document() {
        return new MetadataDocument(biblio, blocks);
    }
}
