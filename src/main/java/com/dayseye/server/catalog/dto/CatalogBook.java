package com.dayseye.server.catalog.dto;

import java.time.LocalDate;

/**
 * 국립중앙도서관 ISBN 서지정보 한 권 (명세 CatalogBook). 외부 값이 비어 있으면 null.
 * title·author·publisher·isbn은 책 추가 요청과 같은 이름이라 고른 결과를 그대로 넣을 수 있다
 */
public record CatalogBook(
        String isbn,
        String title,
        String author,
        String publisher,
        Integer publishYear,
        LocalDate publishDate,
        String coverUrl,
        Integer totalPages,
        String edition,
        String volume,
        String seriesTitle,
        String seriesNo,
        String setIsbn,
        String setExpression) {
}
