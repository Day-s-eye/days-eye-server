package com.dayseye.server.catalog.dto;

import java.util.List;

/** 이미 있는 점자·대체자료 (명세 CatalogAlternativeList). items는 최대 20건, totalCount는 전체 건수 */
public record CatalogAlternativeList(List<CatalogAlternative> items, long totalCount) {
}
