package com.dayseye.server.production.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 서지·제작 정보.
 *
 * @param publishedDate 판권지의 마지막 판 1쇄 날짜
 * @param needsCheck    찾지 못해 확인이 필요한 항목 이름 (없으면 빈 배열)
 */
public record Biblio(String title, String author, String publisher, LocalDate publishedDate, Integer producedYear,
                     String producer, List<String> needsCheck) {

    public Biblio {
        needsCheck = needsCheck == null ? List.of() : List.copyOf(needsCheck);
    }
}
