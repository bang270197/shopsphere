package com.shopsphere.architecture.fixture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lớp mẫu CỐ Ý vi phạm: dùng {@code org.slf4j} trực tiếp trong {@code com.shopsphere} (ADR 0018). Chỉ dùng chứng
 * minh quy tắc ArchUnit bắt được (ticket 0030); không phải mã production nên không bị quy tắc quét.
 */
public final class Slf4jUser {

    private static final Logger LOG = LoggerFactory.getLogger(Slf4jUser.class);

    private Slf4jUser() {
    }

    /** Dùng logger SLF4J để phụ thuộc vào {@code org.slf4j} thật sự xuất hiện trong bytecode. */
    public static void log() {
        LOG.info("vi phạm");
    }
}
