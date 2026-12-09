package com.dayseye.server.page.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 교열 워커가 "사람이 한번 봐야 한다"고 짚은 자리 (openapi TextMark, 2026-12-09). 교열 결과(PROOF)에만 있다.
 * 위치는 content 안의 UTF-16 기준 (JavaScript 문자열 위치와 같음). 워커는 코드포인트로 남기고 서버가 바꿔 준다.
 *
 * @param start      시작 위치 (포함)
 * @param length     길이
 * @param kind       표시 종류 (워커 값 그대로, 예: "따옴표 짝이 안 맞음")
 * @param suggestion 추천 글자 (없으면 null)
 * @param character  그 자리의 글자 (JSON 이름 char). 웹이 위치가 밀렸는지 확인하는 값
 */
public record TextMark(int start, int length, String kind, String suggestion, @JsonProperty("char") String character) {
}
