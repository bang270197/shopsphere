package com.shopsphere.architecture.fixture;

import org.springframework.web.bind.annotation.RestController;

/**
 * Lớp mẫu CỐ Ý vi phạm: {@code @RestController} không kế thừa {@code BaseController}. Khai báo {@code abstract} để
 * component scan của Spring bỏ qua, chỉ dùng chứng minh quy tắc ArchUnit bắt được (ticket 0029).
 */
@RestController
public abstract class NotABaseController {
}
