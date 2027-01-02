package com.shopsphere.common.error;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Danh mục mã lỗi của API (ADR 0015). Mã chuỗi là hợp đồng với frontend nên không đổi giữa các lần phát hành;
 * mỗi mã gắn một trạng thái HTTP và thông điệp tiếng Việt hiển thị được cho người dùng. Không hard-code mã hay
 * thông điệp ở nơi khác: thêm lỗi mới là thêm một giá trị vào đây.
 */
@Getter
public enum ErrorCode {

    /** Dữ liệu gửi lên không hợp lệ (thiếu, sai định dạng, JSON sai, trường lạ). */
    VALIDATION_ERROR("VALIDATION_ERROR", HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ"),
    /** Mật khẩu xác nhận không khớp mật khẩu. */
    PASSWORD_MISMATCH("PASSWORD_MISMATCH", HttpStatus.BAD_REQUEST, "Mật khẩu xác nhận không khớp"),
    /** Đổi mật khẩu: mật khẩu mới trùng mật khẩu hiện tại (ticket 0034, ADR 0022 điểm 3). */
    NEW_PASSWORD_SAME_AS_CURRENT("NEW_PASSWORD_SAME_AS_CURRENT", HttpStatus.BAD_REQUEST,
            "Mật khẩu mới phải khác mật khẩu hiện tại"),
    /** Tên đăng nhập đã được dùng (kể cả bởi tài khoản đã xóa mềm). */
    USERNAME_ALREADY_EXISTS("USERNAME_ALREADY_EXISTS", HttpStatus.CONFLICT, "Tên đăng nhập đã được sử dụng"),
    /** Email đã được dùng (kể cả bởi tài khoản đã xóa mềm). */
    EMAIL_ALREADY_EXISTS("EMAIL_ALREADY_EXISTS", HttpStatus.CONFLICT, "Email đã được sử dụng"),
    /** Lỗi hệ thống bất ngờ; chi tiết chỉ ghi log, không lộ cho client. */
    INTERNAL_SERVER_ERROR("INTERNAL_SERVER_ERROR", HttpStatus.INTERNAL_SERVER_ERROR,
            "Đã xảy ra lỗi hệ thống, vui lòng thử lại sau"),
    /** Chưa đăng nhập hoặc thông tin xác thực không hợp lệ. */
    UNAUTHORIZED("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập để thực hiện thao tác này"),
    /**
     * Đăng nhập thất bại: không tìm thấy tài khoản, sai mật khẩu, tài khoản xóa mềm hoặc {@code DISABLED}. Một thông
     * điệp chung duy nhất để không lộ tài khoản có tồn tại hay không (ADR 0019 điểm 3). Phải đứng sau
     * {@code UNAUTHORIZED}: lỗi 401 của framework quy về mã 401 đầu tiên.
     */
    INVALID_CREDENTIALS("INVALID_CREDENTIALS", HttpStatus.UNAUTHORIZED,
            "Tên đăng nhập, email hoặc mật khẩu không đúng"),
    /** Request tới endpoint cần xác thực Bearer mà không gửi {@code Authorization: Bearer <token>} (ADR 0020 điểm 3). */
    MISSING_ACCESS_TOKEN("MISSING_ACCESS_TOKEN", HttpStatus.UNAUTHORIZED,
            "Bạn cần gửi access token trong header Authorization để thực hiện thao tác này"),
    /** Access token sai chữ ký, sai issuer/audience, thiếu claim bắt buộc hoặc sai định dạng; không nêu lý do cụ thể. */
    INVALID_ACCESS_TOKEN("INVALID_ACCESS_TOKEN", HttpStatus.UNAUTHORIZED, "Access token không hợp lệ"),
    /** Access token đã hết hạn; client đăng nhập lại hoặc làm mới token. */
    ACCESS_TOKEN_EXPIRED("ACCESS_TOKEN_EXPIRED", HttpStatus.UNAUTHORIZED,
            "Access token đã hết hạn, vui lòng đăng nhập lại"),
    /** Token gửi lên không phải access token (ví dụ refresh token đặt vào header Bearer). */
    UNSUPPORTED_TOKEN_TYPE("UNSUPPORTED_TOKEN_TYPE", HttpStatus.UNAUTHORIZED,
            "Loại token không được hỗ trợ, cần gửi access token"),
    /**
     * Đổi mật khẩu: mật khẩu hiện tại không đúng (ticket 0034, ADR 0022 điểm 3). Cố ý là 401 theo thiết kế: frontend phải
     * phân biệt mã này với 401 của token để không kích hoạt luồng làm mới/đăng xuất. Phải đứng sau {@code UNAUTHORIZED}.
     */
    INVALID_CURRENT_PASSWORD("INVALID_CURRENT_PASSWORD", HttpStatus.UNAUTHORIZED, "Mật khẩu hiện tại không đúng"),
    /** Tài khoản đang bị khóa tạm, chỉ báo sau khi đã xác minh đúng mật khẩu (ADR 0019 điểm 2); không kèm thời điểm mở khóa. */
    ACCOUNT_TEMPORARILY_LOCKED("ACCOUNT_TEMPORARILY_LOCKED", HttpStatus.LOCKED,
            "Tài khoản của bạn đang bị khóa tạm thời, vui lòng thử lại sau"),
    /** Login v2.0: thiếu/rỗng {@code captchaId} hoặc {@code captchaAnswer}, hoặc {@code captchaId} không phải UUID (ADR 0023 điểm 5). */
    CAPTCHA_REQUIRED("CAPTCHA_REQUIRED", HttpStatus.BAD_REQUEST, "Vui lòng nhập mã CAPTCHA"),
    /** Login v2.0: CAPTCHA sai, hết hạn, đã dùng hoặc không tồn tại; gộp một mã để không lộ lý do (ADR 0023 điểm 5). */
    CAPTCHA_INVALID("CAPTCHA_INVALID", HttpStatus.BAD_REQUEST, "CAPTCHA không đúng hoặc đã hết hạn"),
    /** Vượt giới hạn tần suất; khai báo sẵn cho ticket rate limiting, chưa có nơi nào dùng (ADR 0019 điểm 15). */
    TOO_MANY_REQUESTS("TOO_MANY_REQUESTS", HttpStatus.TOO_MANY_REQUESTS,
            "Bạn thao tác quá nhiều lần, vui lòng thử lại sau"),
    /** Phụ thuộc hạ tầng (ví dụ cơ sở dữ liệu) tạm thời không dùng được; client có thể thử lại sau. */
    SERVICE_UNAVAILABLE("SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE,
            "Hệ thống tạm thời chưa sẵn sàng, vui lòng thử lại sau"),
    /** Đã đăng nhập nhưng không có quyền. */
    FORBIDDEN("FORBIDDEN", HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này"),
    /**
     * Tài khoản đã xác thực token nhưng không còn hoạt động: bị khóa tay ({@code LOCKED}), vô hiệu hóa ({@code DISABLED})
     * hoặc đã xóa mềm (ADR 0021 điểm 1, 4). Phải đứng sau {@code FORBIDDEN}: lỗi 403 của framework quy về mã 403 đầu tiên.
     */
    ACCOUNT_NOT_ACTIVE("ACCOUNT_NOT_ACTIVE", HttpStatus.FORBIDDEN,
            "Tài khoản của bạn không còn hoạt động, vui lòng liên hệ quản trị viên"),
    /** Không tìm thấy tài nguyên hoặc đường dẫn. */
    NOT_FOUND("NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên yêu cầu"),
    /**
     * Chi tiết user: không có tài khoản với id này hoặc đã xóa mềm (ticket 0039, ADR 0025 điểm 1). Đứng sau {@link #NOT_FOUND}
     * để 404 của framework vẫn quy về {@code NOT_FOUND}. Chỉ người có {@code user:read} thấy mã này (403 đến trước).
     */
    USER_NOT_FOUND("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy người dùng"),
    /**
     * Chi tiết user: {@code id} trên đường dẫn không đúng định dạng UUID (ticket 0039, ADR 0025 điểm 1). Đứng sau
     * {@link #VALIDATION_ERROR} để 400 của framework vẫn quy về {@code VALIDATION_ERROR}; thông điệp không echo giá trị gửi lên.
     */
    INVALID_UUID("INVALID_UUID", HttpStatus.BAD_REQUEST, "Mã định danh không đúng định dạng UUID"),
    /** Phương thức HTTP không được hỗ trợ cho đường dẫn này. */
    METHOD_NOT_ALLOWED("METHOD_NOT_ALLOWED", HttpStatus.METHOD_NOT_ALLOWED,
            "Phương thức HTTP không được hỗ trợ cho đường dẫn này"),
    /** Content-Type của request không được hỗ trợ. */
    UNSUPPORTED_MEDIA_TYPE("UNSUPPORTED_MEDIA_TYPE", HttpStatus.UNSUPPORTED_MEDIA_TYPE,
            "Định dạng nội dung không được hỗ trợ"),
    /**
     * Header {@code X-Client-Message-Id} thiếu, gửi nhiều lần hoặc sai định dạng (ADR 0018, ticket 0030 Phase 3). Chỉ
     * trả cho {@code /api/**}; thông điệp không bao giờ chứa lại giá trị đã gửi.
     */
    CLIENT_MESSAGE_ID_INVALID("CLIENT_MESSAGE_ID_INVALID", HttpStatus.BAD_REQUEST,
            "Header X-Client-Message-Id là bắt buộc và phải có dạng <tiền tố>-<yyyyMMddHHmmssSSS theo UTC>, "
                    + "ví dụ anonymous-20261223071904105"),

    /**
     * Body của {@code PATCH /users/{id}} không dùng được: không có body, {@code {}}, JSON hỏng, dữ liệu thừa, khóa trùng hoặc
     * không phải object (ví dụ mảng) (ticket 0040, ADR 0026 điểm 7; ticket 0041, ADR 0027 điểm 2 gộp cả body rỗng, bỏ mã riêng
     * cho body rỗng). Thông điệp không chứa lại nội dung đã gửi.
     */
    INVALID_REQUEST("INVALID_REQUEST", HttpStatus.BAD_REQUEST,
            "Nội dung yêu cầu không hợp lệ: cần một đối tượng JSON đọc được và có ít nhất một trường cần cập nhật"),
    /** Body có trường không được hỗ trợ (roles, password, id...): cả yêu cầu bị từ chối (ticket 0040, ADR 0026 điểm 7). */
    UNSUPPORTED_FIELD("UNSUPPORTED_FIELD", HttpStatus.BAD_REQUEST, "Yêu cầu chứa trường không được hỗ trợ"),
    /** ADMIN cập nhật chính tài khoản của mình qua API quản trị (ticket 0040, ADR 0026 điểm 4). */
    SELF_UPDATE_NOT_ALLOWED("SELF_UPDATE_NOT_ALLOWED", HttpStatus.FORBIDDEN,
            "Không thể tự cập nhật tài khoản của chính mình qua API quản trị"),
    /** ADMIN xóa mềm chính tài khoản của mình qua API quản trị (ticket 0042, ADR 0028 điểm 4). */
    SELF_DELETE_NOT_ALLOWED("SELF_DELETE_NOT_ALLOWED", HttpStatus.FORBIDDEN,
            "Không thể tự xóa tài khoản của chính mình qua API quản trị"),
    /** Thao tác sẽ đưa số ADMIN đang hoạt động về 0 (ticket 0040, ADR 0026 điểm 9). */
    LAST_ACTIVE_ADMIN_PROTECTED("LAST_ACTIVE_ADMIN_PROTECTED", HttpStatus.CONFLICT,
            "Không thể khóa hoặc vô hiệu hóa quản trị viên đang hoạt động cuối cùng"),
    /** Khai báo sẵn, chưa dùng: mọi chuyển đổi giữa ACTIVE, LOCKED, DISABLED đều được phép (ADR 0026 điểm 5). */
    INVALID_STATUS_TRANSITION("INVALID_STATUS_TRANSITION", HttpStatus.CONFLICT, "Không được chuyển sang trạng thái này"),

    // Mã thông điệp theo trường: dùng làm message của constraint (conventions mục 5) và hiện trong error.details,
    // không bao giờ là error.code của một response (error.code của lỗi validation luôn là VALIDATION_ERROR).

    /** Trường bắt buộc bị thiếu hoặc rỗng. */
    FIELD_REQUIRED("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Trường này là bắt buộc"),
    /** Tên đăng nhập sai định dạng hoặc độ dài. */
    USERNAME_INVALID("USERNAME_INVALID", HttpStatus.BAD_REQUEST,
            "Tên đăng nhập gồm 4 đến 50 ký tự là chữ cái không dấu, chữ số, dấu gạch dưới hoặc dấu chấm, "
                    + "và phải bắt đầu, kết thúc bằng chữ cái hoặc chữ số"),
    /** Tên đăng nhập thuộc danh sách tên dành riêng. */
    USERNAME_RESERVED("USERNAME_RESERVED", HttpStatus.BAD_REQUEST,
            "Tên đăng nhập này được dành riêng, vui lòng chọn tên khác"),
    /** Email sai định dạng hoặc quá dài. */
    EMAIL_INVALID("EMAIL_INVALID", HttpStatus.BAD_REQUEST,
            "Email không hợp lệ (cần có tên miền đầy đủ và tối đa 255 ký tự)"),
    /** Identifier đăng nhập rỗng, chỉ có khoảng trắng, quá 255 ký tự hoặc chứa ký tự NUL/surrogate lẻ. */
    IDENTIFIER_INVALID("IDENTIFIER_INVALID", HttpStatus.BAD_REQUEST,
            "Tên đăng nhập hoặc email không được để trống và tối đa 255 ký tự"),
    /** Mật khẩu ngắn hơn mức tối thiểu. */
    PASSWORD_TOO_SHORT("PASSWORD_TOO_SHORT", HttpStatus.BAD_REQUEST, "Mật khẩu phải có ít nhất 8 ký tự"),
    /** Mật khẩu vượt giới hạn 72 byte của BCrypt. */
    PASSWORD_TOO_LONG("PASSWORD_TOO_LONG", HttpStatus.BAD_REQUEST,
            "Mật khẩu quá dài (tối đa 72 byte, ký tự có dấu chiếm nhiều byte hơn)"),
    /** Mật khẩu chứa ký tự NUL (có thể bị cắt ngầm ở một số triển khai BCrypt) hoặc surrogate lẻ (bị đổi thành {@code ?}). */
    PASSWORD_INVALID("PASSWORD_INVALID", HttpStatus.BAD_REQUEST,
            "Mật khẩu không được chứa ký tự NUL hoặc ký tự Unicode không hợp lệ (surrogate lẻ)"),
    /** Họ tên rỗng, vượt 150 ký tự (code point), chứa ký tự điều khiển, surrogate lẻ hoặc ký tự tàng hình/tách dòng. */
    FULL_NAME_INVALID("FULL_NAME_INVALID", HttpStatus.BAD_REQUEST,
            "Họ và tên gồm 1 đến 150 ký tự và không được chứa ký tự điều khiển, ký tự tàng hình, "
                    + "dấu tách dòng hay ký tự Unicode không hợp lệ"),
    /** Số điện thoại sai định dạng. */
    PHONE_INVALID("PHONE_INVALID", HttpStatus.BAD_REQUEST,
            "Số điện thoại phải gồm đúng 10 chữ số và bắt đầu bằng 0"),
    /** Cập nhật user (ticket 0040): username theo hợp đồng {@code ^[A-Za-z0-9_.]{4,50}$}, khác quy tắc đăng ký nên có mã riêng. */
    UPDATE_USERNAME_INVALID("UPDATE_USERNAME_INVALID", HttpStatus.BAD_REQUEST,
            "Tên đăng nhập gồm 4 đến 50 ký tự là chữ cái không dấu, chữ số, dấu gạch dưới hoặc dấu chấm"),
    /** Cập nhật user (ticket 0040): trạng thái chỉ nhận đúng chữ hoa ACTIVE, LOCKED hoặc DISABLED. */
    STATUS_INVALID("STATUS_INVALID", HttpStatus.BAD_REQUEST, "Trạng thái phải là ACTIVE, LOCKED hoặc DISABLED"),
    /**
     * Tạo vai trò (ticket 0044, ADR 0030 điểm 2): mã trùng vai trò hiện có, đã xóa mềm hay vai trò hệ thống (không phân biệt
     * hoa/thường). Thông điệp không chứa lại giá trị {@code code} đã gửi.
     */
    ROLE_CODE_ALREADY_EXISTS("ROLE_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT, "Mã vai trò đã tồn tại hoặc từng được sử dụng"),
    /** Sửa vai trò (ticket 0045, ADR 0031 điểm 2): vai trò không tồn tại hoặc đã xóa mềm. Thông điệp không echo id. */
    ROLE_NOT_FOUND("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy vai trò"),
    /** Sửa vai trò (ticket 0045): vai trò hệ thống (ADMIN, STAFF, CUSTOMER) bất biến qua API này. */
    SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED("SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED", HttpStatus.FORBIDDEN,
            "Không được sửa vai trò hệ thống"),
    /** Sửa vai trò (ticket 0045, ADR 0031 điểm 8): vai trò vừa bị request khác sửa (khóa lạc quan); client tải lại rồi gọi lại. */
    ROLE_UPDATE_CONFLICT("ROLE_UPDATE_CONFLICT", HttpStatus.CONFLICT,
            "Vai trò vừa được một yêu cầu khác thay đổi, vui lòng tải lại và thử lại"),
    /** Xóa vai trò (ticket 0046, ADR 0032 điểm 2): vai trò hệ thống (ADMIN, STAFF, CUSTOMER) không bao giờ xóa được, kể cả khi không ai giữ. */
    SYSTEM_ROLE_DELETION_NOT_ALLOWED("SYSTEM_ROLE_DELETION_NOT_ALLOWED", HttpStatus.FORBIDDEN,
            "Không được xóa vai trò hệ thống"),
    /** Xóa vai trò (ticket 0046, ADR 0032 điểm 5): còn người dùng (chưa xóa mềm) đang giữ vai trò; không tự thu hồi. Thông điệp không echo id. */
    ROLE_IN_USE("ROLE_IN_USE", HttpStatus.CONFLICT,
            "Vai trò đang được gán cho một hoặc nhiều người dùng nên không thể xóa"),
    /** Xóa vai trò (ticket 0046, ADR 0032 điểm 2): xung đột đồng thời xác định được (hết thời gian chờ khóa, deadlock, khóa lạc quan); client thử lại. */
    ROLE_DELETE_CONFLICT("ROLE_DELETE_CONFLICT", HttpStatus.CONFLICT,
            "Vai trò đang được xử lý bởi một yêu cầu khác, vui lòng thử lại sau");

    /** Mã chuỗi ổn định trả về trong {@code error.code} (luôn trùng tên enum). */
    private final String code;

    /** Trạng thái HTTP đi kèm. */
    private final HttpStatus httpStatus;

    /** Thông điệp tiếng Việt, không chứa giá trị người dùng đã nhập. */
    private final String message;

    ErrorCode(String code, HttpStatus httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    /** Tra mã theo chuỗi; dùng để đổi {@code message} của constraint (là tên một mã) thành thông điệp thật. */
    public static Optional<ErrorCode> fromCode(String code) {
        return Arrays.stream(values()).filter(c -> c.code.equals(code)).findFirst();
    }
}
