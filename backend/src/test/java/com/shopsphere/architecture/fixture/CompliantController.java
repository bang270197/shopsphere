package com.shopsphere.architecture.fixture;

import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lớp mẫu HỢP LỆ: kế thừa {@code BaseController} và dùng phiên bản được hỗ trợ. Khai báo {@code abstract} để
 * component scan của Spring bỏ qua (ticket 0029).
 */
@RestController
@ApiVersion(1)
public abstract class CompliantController extends BaseController {
}
