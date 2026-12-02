package com.dayseye.server.common.error;

import org.springframework.http.HttpStatus;

/**
 * 오류 코드 목록. docs/api/openapi.yaml의 x-error-codes와 이름·상태 코드·메시지가 같아야 한다
 * (ErrorCodeSpecTest가 명세와 비교한다). 명세에 없는 코드를 여기에 추가하지 않는다.
 */
public enum ErrorCode {
    // 400
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다"),
    CODE_MISMATCH(HttpStatus.BAD_REQUEST, "인증 코드가 일치하지 않습니다"),
    CODE_EXPIRED(HttpStatus.BAD_REQUEST, "인증 코드가 만료되었습니다"),
    CODE_ATTEMPTS_EXCEEDED(HttpStatus.BAD_REQUEST, "인증 코드 입력 횟수를 초과했습니다. 코드를 다시 받아주세요"),
    CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 일치하지 않습니다"),
    INVALID_FILE(HttpStatus.BAD_REQUEST, "지원하지 않는 파일이거나 크기가 너무 큽니다"),

    // 401
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다"),
    TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "유효하지 않은 인증 정보입니다"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 일치하지 않습니다"),
    REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"),
    SOCIAL_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "소셜 로그인 인증에 실패했습니다"),
    SIGNUP_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "가입 시간이 만료되었습니다. 소셜 로그인을 다시 진행해 주세요"),

    // 403
    NOT_APPROVED(HttpStatus.FORBIDDEN, "관리자 승인 대기 중입니다"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다"),
    ACCOUNT_REJECTED(HttpStatus.FORBIDDEN, "가입이 반려된 계정입니다"),

    // 404
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다"),
    EMAIL_NOT_FOUND(HttpStatus.NOT_FOUND, "등록되지 않은 이메일입니다"),
    PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다"),
    BOOK_NOT_FOUND(HttpStatus.NOT_FOUND, "책을 찾을 수 없습니다"),
    PAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "페이지를 찾을 수 없습니다"),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다"),
    JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "작업을 찾을 수 없습니다"),
    BOOK_FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "완성된 도서 파일이 없습니다"),
    CATALOG_BOOK_NOT_FOUND(HttpStatus.NOT_FOUND, "도서 정보를 찾을 수 없습니다"),

    // 409
    VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 수정했습니다. 최신 내용을 확인해 주세요"),
    INVALID_STATE(HttpStatus.CONFLICT, "현재 진행 단계에서는 할 수 없는 작업입니다"),
    LOGIN_ID_DUPLICATE(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다"),
    EMAIL_DUPLICATE(HttpStatus.CONFLICT, "이미 가입된 이메일입니다"),
    SOCIAL_ALREADY_LINKED(HttpStatus.CONFLICT, "이미 가입된 소셜 계정입니다"),
    NO_LOCAL_ACCOUNT(HttpStatus.CONFLICT, "소셜 로그인으로 가입한 계정입니다"),
    SEQ_DUPLICATE(HttpStatus.CONFLICT, "이미 등록된 순번입니다. 사진을 바꾸려면 재촬영을 이용해 주세요"),
    REVIEW_NOT_READY(HttpStatus.CONFLICT, "교열이 끝나지 않은 페이지는 판정할 수 없습니다"),
    PAGES_NOT_VERIFIED(HttpStatus.CONFLICT, "검증이 끝나지 않은 페이지가 있습니다"),
    METADATA_NOT_READY(HttpStatus.CONFLICT, "메타데이터가 아직 만들어지지 않았습니다"),
    JOB_IN_PROGRESS(HttpStatus.CONFLICT, "이미 진행 중인 작업이 있습니다"),
    BOOK_FILE_CHANGED(HttpStatus.CONFLICT, "확인한 파일보다 새 파일이 있습니다. 다시 확인해 주세요"),
    NOT_COMPLETED(HttpStatus.CONFLICT, "최종 승인이 끝나지 않은 도서입니다"),
    ALREADY_PROCESSED(HttpStatus.CONFLICT, "이미 승인 또는 반려된 사용자입니다"),
    JOB_NOT_RETRYABLE(HttpStatus.CONFLICT, "다시 처리할 수 없는 작업입니다"),
    LAST_ADMIN(HttpStatus.CONFLICT, "승인된 관리자가 한 명도 남지 않게 됩니다. 다른 관리자를 먼저 지정해 주세요"),

    // 423
    ACCOUNT_LOCKED(HttpStatus.LOCKED, "로그인 시도가 많아 잠시 잠겼습니다"),

    // 429
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "잠시 후 다시 시도해 주세요"),

    // 500
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다"),

    // 502
    CATALOG_API_ERROR(HttpStatus.BAD_GATEWAY, "도서 정보 서비스에 연결하지 못했습니다. 직접 입력해 주세요"),

    // 503
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서버가 준비되지 않았습니다"),
    CATALOG_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "도서 검색을 사용할 수 없습니다. 직접 입력해 주세요"),

    // 504
    CATALOG_API_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "도서 정보 서비스의 응답이 늦습니다. 잠시 후 다시 시도하거나 직접 입력해 주세요");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
