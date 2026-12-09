package com.dayseye.server.production.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DAISY 구조 블록 종류. section·page_mark·heading·paragraph·illustration_omitted는 워커가 만들고,
 * list_item~caption은 웹 구조 검수에서 사람이 고른다 (2026-12-09). HWPX 변환이 서식을 못 넣는 종류는 글만 넣는다.
 */
public enum BlockType {
    @JsonProperty("section") SECTION,
    @JsonProperty("page_mark") PAGE_MARK,
    @JsonProperty("heading") HEADING,
    @JsonProperty("paragraph") PARAGRAPH,
    @JsonProperty("illustration_omitted") ILLUSTRATION_OMITTED,
    @JsonProperty("list_item") LIST_ITEM,
    @JsonProperty("quote") QUOTE,
    @JsonProperty("poem") POEM,
    @JsonProperty("sidebar") SIDEBAR,
    @JsonProperty("table") TABLE,
    @JsonProperty("caption") CAPTION
}
