package com.shopsphere.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Đồng hồ cho test tích hợp: mặc định chạy theo giờ thật, và có thể <b>đặt cố định</b> hoặc <b>tua tới</b> một thời điểm
 * để kiểm các mốc khóa/mở khóa mà không {@code sleep} (ticket 0031). Chỉ nên tua tới tương lai: cột {@code created_at}
 * do DB/entity đặt theo giờ thật và ràng buộc {@code expires_at > created_at} của refresh token cần mốc không lùi.
 */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> fixed = new AtomicReference<>();

    /** Quay lại chạy theo giờ thật. */
    public void useSystemTime() {
        fixed.set(null);
    }

    /** Đặt cố định tại {@code instant}. */
    public void set(Instant instant) {
        fixed.set(instant);
    }

    /** Tua tới {@code duration} so với thời điểm hiện hành của đồng hồ (cố định hoặc giờ thật). */
    public void advance(Duration duration) {
        fixed.set(instant().plus(duration));
    }

    /** {@inheritDoc} */
    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    /** UTC luôn; đồng hồ này không đổi múi giờ. */
    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    /** {@inheritDoc} */
    @Override
    public Instant instant() {
        Instant value = fixed.get();
        return value != null ? value : Instant.now();
    }
}
