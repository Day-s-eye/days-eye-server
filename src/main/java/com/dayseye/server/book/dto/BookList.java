package com.dayseye.server.book.dto;

import java.util.List;

/** 프로젝트의 책 목록 (추가한 순서, 페이징 없음. 없으면 items: []) */
public record BookList(List<BookSummary> items) {
}
