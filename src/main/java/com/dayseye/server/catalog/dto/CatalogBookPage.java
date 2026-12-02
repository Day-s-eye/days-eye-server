package com.dayseye.server.catalog.dto;

import java.util.List;

/** 도서 정보 검색 결과 (명세 CatalogBookPage). page는 0부터 */
public record CatalogBookPage(List<CatalogBook> items, int page, int size, long totalCount) {
}
