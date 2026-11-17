package com.dayseye.server.common.error;

import com.dayseye.server.common.storage.ImageFile;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * 컨트롤러에서 나온 예외를 ErrorResponse { code, message, fields }로 바꾼다.
 * 필터 단계 오류(인증·승인·CloudFront)는 ErrorResponseWriter, 그 밖의 서블릿 오류는 ApiErrorController가 같은 형식으로 응답한다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Object> business(BusinessException e) {
        return ResponseEntity.status(e.errorCode().status()).body(e.responseBody());
    }

    /** @Valid 요청 본문 검증 실패 → 항목별 사유 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalidBody(MethodArgumentNotValidException e) {
        List<ErrorResponse.FieldError> fields = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldError(error.getField(), reasonOf(error.getDefaultMessage())))
                .toList();
        return respond(ErrorCode.INVALID_INPUT, fields);
    }

    /** 경로·쿼리 파라미터 검증 실패 (@Validated 메서드 파라미터) */
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> invalidParameter(HandlerMethodValidationException e) {
        List<ErrorResponse.FieldError> fields = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new ErrorResponse.FieldError(
                                result.getMethodParameter().getParameterName(), reasonOf(error.getDefaultMessage()))))
                .toList();
        return respond(ErrorCode.INVALID_INPUT, fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorResponse> constraintViolation(ConstraintViolationException e) {
        List<ErrorResponse.FieldError> fields = e.getConstraintViolations().stream()
                .map(v -> new ErrorResponse.FieldError(lastNode(v.getPropertyPath().toString()), v.getMessage()))
                .toList();
        return respond(ErrorCode.INVALID_INPUT, fields);
    }

    /**
     * JSON 형식 오류, 타입이 맞지 않는 값(예: purpose에 없는 값, agreeTerms에 문자열), 정의되지 않은 필드(거부하도록 설정한 요청만).
     * 어느 필드에서 났는지 알 수 있으면 fields에 넣는다.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        Throwable cause = e.getMostSpecificCause();
        if (cause instanceof UnrecognizedPropertyException unknown) {
            return respond(ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(unknown.getPropertyName(), "정의되지 않은 필드입니다")));
        }
        if (cause instanceof MismatchedInputException mismatch) {
            String field = mismatch.getPath().stream()
                    .map(JacksonException.Reference::getPropertyName)
                    .filter(Objects::nonNull)
                    .reduce((first, second) -> second)
                    .orElse(null);
            if (field != null) {
                return respond(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(field, "형식이 올바르지 않습니다")));
            }
        }
        return respond(ErrorCode.INVALID_INPUT, List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> typeMismatch(MethodArgumentTypeMismatchException e) {
        return respond(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(e.getName(), "형식이 올바르지 않습니다")));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorResponse> missingParameter(MissingServletRequestParameterException e) {
        return respond(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(e.getParameterName(), "필수 입력입니다")));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<ErrorResponse> missingPart(MissingServletRequestPartException e) {
        return respond(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(e.getRequestPartName(), "필수 입력입니다")));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> unsupportedMediaType(HttpMediaTypeNotSupportedException e) {
        return respond(ErrorCode.INVALID_INPUT, List.of());
    }

    /** 업로드 파일이 10MB(요청 11MB)를 넘음. 업로드 API의 파일 항목 이름은 모두 image */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorResponse> tooLarge(MaxUploadSizeExceededException e) {
        return respond(ErrorCode.INVALID_FILE, List.of(new ErrorResponse.FieldError(ImageFile.FIELD, ImageFile.REASON)));
    }

    /** multipart 형식이 깨진 요청 (크기 초과는 위의 tooLarge가 먼저 받는다) */
    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ErrorResponse> brokenMultipart(MultipartException e) {
        return respond(ErrorCode.INVALID_INPUT, List.of(new ErrorResponse.FieldError(ImageFile.FIELD, "필수 입력입니다")));
    }

    /** 정의되지 않은 경로와 메서드는 모두 404 NOT_FOUND (명세 공통 규칙 6) */
    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ErrorResponse> notFound(Exception e) {
        return respond(ErrorCode.NOT_FOUND, List.of());
    }

    /** @PreAuthorize 역할 검사 실패 (로그인은 했지만 역할이 맞지 않음) → 403 FORBIDDEN */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> accessDenied(AccessDeniedException e) {
        return respond(ErrorCode.FORBIDDEN, List.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        log.error("처리하지 못한 예외", e);
        return respond(ErrorCode.INTERNAL_ERROR, List.of());
    }

    private static ResponseEntity<ErrorResponse> respond(ErrorCode code, List<ErrorResponse.FieldError> fields) {
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code, fields));
    }

    private static String reasonOf(String message) {
        return message == null ? "올바르지 않은 값입니다" : message;
    }

    private static String lastNode(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? path : path.substring(dot + 1);
    }
}
