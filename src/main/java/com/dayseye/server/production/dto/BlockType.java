package com.dayseye.server.production.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** DAISY 블록 종류 (JSON 값은 소문자: page_mark 등). AI 담당과 최종 확정 예정인 초안 */
public enum BlockType {
    @JsonProperty("section") SECTION,
    @JsonProperty("page_mark") PAGE_MARK,
    @JsonProperty("heading") HEADING,
    @JsonProperty("paragraph") PARAGRAPH,
    @JsonProperty("illustration_omitted") ILLUSTRATION_OMITTED
}
