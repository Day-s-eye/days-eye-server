package com.dayseye.server.catalog.dto;

import java.time.LocalDate;

/** ISBN 한 권의 서지 상세 (명세 CatalogBookDetail): CatalogBook의 필드 + 목차·분류 */
public record CatalogBookDetail(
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
        String setExpression,
        String tocText,
        String tocFileUrl,
        String kdc,
        String subject) {

    public static CatalogBookDetail of(CatalogBook b, String tocText, String tocFileUrl, String kdc, String subject) {
        return new CatalogBookDetail(b.isbn(), b.title(), b.author(), b.publisher(), b.publishYear(), b.publishDate(),
                b.coverUrl(), b.totalPages(), b.edition(), b.volume(), b.seriesTitle(), b.seriesNo(), b.setIsbn(),
                b.setExpression(), tocText, tocFileUrl, kdc, subject);
    }
}
