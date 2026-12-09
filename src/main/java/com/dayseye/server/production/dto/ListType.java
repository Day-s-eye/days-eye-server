package com.dayseye.server.production.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** list_item 블록의 목록 모양: 글머리표·번호 */
public enum ListType {
    @JsonProperty("bullet") BULLET,
    @JsonProperty("number") NUMBER
}
