package com.dayseye.server.production.dto;

import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.book.dto.BookJob;

/** 책 단위 작업을 등록했다는 응답 (202) */
public record JobAccepted(BookStatus bookStatus, BookJob job) {
}
