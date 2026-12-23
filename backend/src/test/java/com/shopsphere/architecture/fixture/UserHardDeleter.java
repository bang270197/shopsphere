package com.shopsphere.architecture.fixture;

import com.shopsphere.identity.repository.UserRepository;
import java.util.UUID;

/** Lớp mẫu CỐ Ý vi phạm (chỉ có trong test): gọi xóa cứng user, dùng để chứng minh quy tắc ArchUnit bắt được. */
public class UserHardDeleter {

    private final UserRepository users;

    /** Nhận repository cần dùng thử. */
    public UserHardDeleter(UserRepository users) {
        this.users = users;
    }

    /** Vi phạm: xóa cứng theo id. */
    public void byId(UUID id) {
        users.deleteById(id);
    }

    /** Vi phạm: xóa toàn bộ. */
    public void everything() {
        users.deleteAll();
    }
}
