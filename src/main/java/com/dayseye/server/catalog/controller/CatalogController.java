package com.dayseye.server.catalog.controller;

import com.dayseye.server.book.dto.BookRules;
import com.dayseye.server.catalog.dto.CatalogAlternativeList;
import com.dayseye.server.catalog.dto.CatalogBookDetail;
import com.dayseye.server.catalog.dto.CatalogBookPage;
import com.dayseye.server.catalog.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 도서 검색 API (국립중앙도서관 Open API). 승인된 사용자 모두, 결과는 저장하지 않는다 */
@Tag(name = "도서 검색")
@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    @Operation(summary = "도서 정보 검색 (국립중앙도서관 ISBN 서지정보)")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/books")
    public CatalogBookPage searchCatalogBooks(
            @Parameter(description = "도서명 (부분 일치)") @RequestParam(required = false)
            @Size(min = 1, max = 100, message = "1~100자") String title,
            @Parameter(description = "ISBN-10 또는 13, 하이픈 없이") @RequestParam(required = false)
            @Pattern(regexp = BookRules.ISBN, message = BookRules.ISBN_REASON) String isbn,
            @Parameter(description = "저자 (추가 조건)") @RequestParam(required = false)
            @Size(max = 100, message = "100자 이하") String author,
            @Parameter(description = "출판사 (추가 조건)") @RequestParam(required = false)
            @Size(max = 100, message = "100자 이하") String publisher,
            @Parameter(description = "0부터 시작") @RequestParam(defaultValue = "0")
            @Min(value = 0, message = "0 이상이어야 합니다") int page,
            @RequestParam(defaultValue = "10")
            @Min(value = 1, message = "1~50") @Max(value = 50, message = "1~50") int size) {
        return catalogService.search(title, isbn, author, publisher, page, size);
    }

    @Operation(summary = "도서 정보 상세 (ISBN 한 권, 목차 포함)")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/books/{isbn}")
    public CatalogBookDetail getCatalogBook(
            @Parameter(description = "ISBN-10 또는 13, 하이픈 없이") @PathVariable
            @Pattern(regexp = BookRules.ISBN, message = BookRules.ISBN_REASON) String isbn) {
        return catalogService.detail(isbn);
    }

    @Operation(summary = "이미 만들어진 점자·대체자료 찾기 (중복 제작 확인)")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/alternatives")
    public CatalogAlternativeList searchCatalogAlternatives(
            @Parameter(description = "ISBN-10 또는 13, 하이픈 없이") @RequestParam(required = false)
            @Pattern(regexp = BookRules.ISBN, message = BookRules.ISBN_REASON) String isbn,
            @Parameter(description = "도서명 (isbn이 없을 때)") @RequestParam(required = false)
            @Size(min = 1, max = 100, message = "1~100자") String title,
            @Parameter(description = "저자 (title과 함께, 추가 조건)") @RequestParam(required = false)
            @Size(max = 100, message = "100자 이하") String author) {
        return catalogService.alternatives(isbn, title, author);
    }
}
