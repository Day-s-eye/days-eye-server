package com.dayseye.server.production.dto;

/**
 * 구조를 만든 워커가 남긴 "사람이 확인할 곳"과 그 이유 (2026-12-09). 워커가 S3 구조 JSON의 checks에 넣는다.
 *
 * @param pageId  어느 쪽인지 (책 전체에 대한 것이면 null)
 * @param seq     그 쪽의 순번. 응답할 때 서버가 pageId로 다시 채운다
 * @param kind    확인할 종류 (워커 값 그대로, 예: "각주 표식 없음")
 * @param why     사람이 읽을 이유
 * @param blockId 블록을 특정할 수 있으면 그 블록 id
 */
public record MetadataCheck(Long pageId, Integer seq, String kind, String why, String blockId) {

    public MetadataCheck withSeq(Integer seq) {
        return new MetadataCheck(pageId, seq, kind, why, blockId);
    }
}
