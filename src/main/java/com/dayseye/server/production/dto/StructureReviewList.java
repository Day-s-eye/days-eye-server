package com.dayseye.server.production.dto;

import java.util.List;

/** GET /books/{bookId}/structure-reviews: 책의 모든 쪽 (순번 순) */
public record StructureReviewList(List<StructureReview> items) {
}
