package com.shopsphere.common.error;

import com.shopsphere.common.api.ApiResponse;
import com.shopsphere.common.api.ApiResponseFactory;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Nơi duy nhất đổi exception thành body lỗi dạng {@link ApiResponse} (ADR 0015). Kế thừa handler gốc của Spring để
 * mọi lỗi MVC chuẩn (JSON sai, sai method, sai media type, không tìm thấy...) cũng ra cùng một dạng. Thông điệp lỗi
 * không bao giờ chứa giá trị người dùng đã nhập.
 */
@Log4j2
@RestControllerAdvice
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    ApiResponseFactory responses;

    /** Lỗi nghiệp vụ: status, mã và thông điệp lấy từ {@link ErrorCode} của exception. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Void>> handleApiException(ApiException ex) {
        log.warn("Lỗi nghiệp vụ: {} (HTTP {})", ex.getErrorCode(), ex.getErrorCode().getHttpStatus().value());
        return build(ex.getErrorCode(), ex.getDetails());
    }

    /**
     * Thiếu quyền ném từ bên trong controller (ví dụ {@code @PreAuthorize}): chưa đăng nhập là 401, đã đăng nhập là 403.
     * Cần bắt ở đây vì handler {@link Exception} bên dưới sẽ nuốt nó thành 500 trước khi tới filter bảo mật.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean anonymous = authentication == null || new AuthenticationTrustResolverImpl().isAnonymous(authentication);
        return build(anonymous ? ErrorCode.UNAUTHORIZED : ErrorCode.FORBIDDEN, Map.of());
    }

    /** Lỗi xác thực ném từ bên trong controller: 401. */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthentication(AuthenticationException ex) {
        return build(ErrorCode.UNAUTHORIZED, Map.of());
    }

    /** Ranh giới cuối: ghi log kèm exception, trả 500 chung chung, không lộ chi tiết nội bộ. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("Lỗi không mong đợi", ex);
        return build(ErrorCode.INTERNAL_SERVER_ERROR, Map.of());
    }

    /**
     * Validation thất bại: 400 {@code VALIDATION_ERROR}, {@code details} là trường → thông điệp tiếng Việt. Message của
     * constraint là tên một {@link ErrorCode} (conventions mục 5); không map được thì dùng thông điệp chung.
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> fields.putIfAbsent(e.getField(), messageOf(e.getDefaultMessage())));
        ex.getBindingResult().getGlobalErrors()
                .forEach(e -> fields.putIfAbsent(e.getObjectName(), messageOf(e.getDefaultMessage())));
        log.warn("Lỗi validation ở các trường: {}", fields.keySet()); // chỉ tên trường, không giá trị
        return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.getHttpStatus()).headers(headers)
                .body(responses.failure(ErrorCode.VALIDATION_ERROR, fields));
    }

    /**
     * Mọi lỗi MVC chuẩn còn lại (JSON sai/trường lạ → 400, 404, 405, 415...) dùng mã {@link ErrorCode} có cùng status.
     * Status không có mã tương ứng: 4xx quy về {@code VALIDATION_ERROR}, 5xx quy về {@code INTERNAL_SERVER_ERROR},
     * giữ nguyên status gốc. Body gốc của Spring (ProblemDetail, có thể chứa nội dung request) bị bỏ.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ErrorCode errorCode = Arrays.stream(ErrorCode.values())
                .filter(c -> c.getHttpStatus().value() == statusCode.value())
                .findFirst()
                .orElse(statusCode.is5xxServerError() ? ErrorCode.INTERNAL_SERVER_ERROR : ErrorCode.VALIDATION_ERROR);
        if (statusCode.is5xxServerError()) {
            log.error("Lỗi máy chủ từ framework", ex);
        }
        return ResponseEntity.status(statusCode).headers(headers).body(responses.failure(errorCode));
    }

    /** Đổi message của constraint (tên một {@link ErrorCode}) thành thông điệp thật; không nhận ra thì dùng thông điệp chung. */
    private static String messageOf(String constraintMessage) {
        return ErrorCode.fromCode(constraintMessage).map(ErrorCode::getMessage)
                .orElse(ErrorCode.VALIDATION_ERROR.getMessage());
    }

    /** Dựng response lỗi với status của mã. */
    private ResponseEntity<ApiResponse<Void>> build(ErrorCode errorCode, Map<String, String> details) {
        return ResponseEntity.status(errorCode.getHttpStatus()).body(responses.failure(errorCode, details));
    }
}
