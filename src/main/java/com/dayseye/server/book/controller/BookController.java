package com.dayseye.server.book.controller;

import com.dayseye.server.book.dto.BookCreateRequest;
import com.dayseye.server.book.dto.BookDetail;
import com.dayseye.server.book.dto.BookList;
import com.dayseye.server.book.dto.BookMoveRequest;
import com.dayseye.server.book.dto.BookUpdate;
import com.dayseye.server.book.dto.BookUpdateRequest;
import com.dayseye.server.book.dto.CoverResponse;
import com.dayseye.server.book.service.BookService;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

/** 책 API (/api/v1/projects/{projectId}/books, /api/v1/books/{bookId}). 역할은 @PreAuthorize, 주인 확인은 BookService */
@Tag(name = "책")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BookController {

    private final BookService bookService;

    @Operation(summary = "책 추가")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/projects/{projectId}/books")
    @ResponseStatus(HttpStatus.CREATED)
    public BookDetail createBook(@AuthenticationPrincipal AuthUser user, @PathVariable long projectId,
                                 @Valid @RequestBody BookCreateRequest request) {
        return bookService.create(user, projectId, request);
    }

    @Operation(summary = "책 목록")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/projects/{projectId}/books")
    public BookList listBooks(@AuthenticationPrincipal AuthUser user, @PathVariable long projectId) {
        return bookService.list(user, projectId);
    }

    @Operation(summary = "책을 다른 프로젝트로 옮기기 (여러 권 한 번에)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/projects/{projectId}/books/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void moveBooks(@AuthenticationPrincipal AuthUser user, @PathVariable long projectId,
                          @Valid @RequestBody BookMoveRequest request) {
        bookService.move(user, projectId, request.bookIds());
    }

    @Operation(summary = "책 상세")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/books/{bookId}")
    public BookDetail getBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return bookService.get(user, bookId);
    }

    /** "안 보냄"과 "null(지움)"을 구분해야 해서 JSON 그대로 받아 BookUpdate.parse로 검사한다 */
    @Operation(summary = "도서 정보 수정")
    @PreAuthorize("hasRole('PRODUCER')")
    @PatchMapping("/books/{bookId}")
    public BookDetail updateBook(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long bookId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = BookUpdateRequest.class)))
            @RequestBody JsonNode body) {
        return bookService.update(user, bookId, BookUpdate.parse(body));
    }

    @Operation(summary = "책 삭제")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @DeleteMapping("/books/{bookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        bookService.delete(user, bookId);
    }

    @Operation(summary = "표지 이미지 업로드")
    @PreAuthorize("hasRole('PRODUCER')")
    @PutMapping(value = "/books/{bookId}/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CoverResponse uploadBookCover(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long bookId,
            @Parameter(description = "jpg 또는 png, 10MB 이하") @RequestPart("image") MultipartFile image) {
        return bookService.uploadCover(user, bookId, ImageFile.from(image));
    }

    @Operation(summary = "표지 이미지 삭제")
    @PreAuthorize("hasRole('PRODUCER')")
    @DeleteMapping("/books/{bookId}/cover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBookCover(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        bookService.deleteCover(user, bookId);
    }
}
