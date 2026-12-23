package com.shopsphere.architecture.fixture;

import com.shopsphere.common.api.ApiVersion;
import com.shopsphere.common.api.BaseController;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lớp mẫu CỐ Ý vi phạm: {@code @ApiVersion(9)} nằm ngoài danh sách phiên bản được hỗ trợ. Khai báo {@code abstract}
 * để component scan của Spring bỏ qua, chỉ dùng chứng minh quy tắc ArchUnit bắt được (ticket 0029).
 */
@RestController
@ApiVersion(9)
public abstract class UnsupportedVersionController extends BaseController {
}
