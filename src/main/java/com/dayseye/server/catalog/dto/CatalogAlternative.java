package com.dayseye.server.catalog.dto;

/** 국립중앙도서관이 가진 점자자료·장애인대체자료 한 건 (명세 CatalogAlternative) */
public record CatalogAlternative(
        String title,
        String author,
        String publisher,
        Integer publishYear,
        String typeName,
        String mediaName,
        String isbn,
        String controlNo,
        String detailUrl) {
}
