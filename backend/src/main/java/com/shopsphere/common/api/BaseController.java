package com.shopsphere.common.api;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Lớp cơ sở của mọi {@code @RestController} (ADR 0016): cung cấp sẵn các method dựng
 * {@code ResponseEntity<ApiResponse<...>>} nên controller con không tự khai báo {@link ApiResponseFactory}.
 * <p>
 * <b>Ngoại lệ có chủ đích với quy tắc "chỉ tiêm qua constructor":</b> {@link ApiResponseFactory} được tiêm bằng setter
 * {@code @Autowired}. Nếu tiêm qua constructor của lớp cha thì mọi controller con phải tự viết constructor để gọi
 * {@code super(...)}, không dùng được {@code @RequiredArgsConstructor}; dùng setter ở đây giữ constructor của lớp con
 * chỉ chứa dependency của chính nó. Ngoại lệ chỉ áp dụng cho lớp này.
 */
public abstract class BaseController {

    private ApiResponseFactory responseFactory;

    /** Spring tiêm {@link ApiResponseFactory} qua setter (xem lý do ở Javadoc của lớp); test gọi trực tiếp để cố định đồng hồ. */
    @Autowired
    protected void setResponseFactory(ApiResponseFactory responseFactory) {
        this.responseFactory = responseFactory;
    }

    /** Trả {@code 200 OK} với {@code data} được bao trong {@link ApiResponse} thành công. */
    protected <T> ResponseEntity<ApiResponse<T>> success(T data) {
        return ResponseEntity.ok(responseFactory.success(data));
    }

    /** Trả {@code 201 Created} với {@code data} được bao trong {@link ApiResponse} thành công. */
    protected <T> ResponseEntity<ApiResponse<T>> created(T data) {
        return ResponseEntity.status(HttpStatus.CREATED).body(responseFactory.success(data));
    }

    /** Trả {@code 200 OK} với bao thành công không có {@code data} (JSON không có khóa {@code data}). */
    protected ResponseEntity<ApiResponse<Void>> successNoData() {
        return ResponseEntity.ok(responseFactory.success(null));
    }
}
