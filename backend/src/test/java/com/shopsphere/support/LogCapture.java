package com.shopsphere.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Property;

/**
 * Bộ bắt log dùng trong test (thay cho {@code ListAppender} của Logback, ADR 0018): gắn một appender của Log4j2 vào
 * logger gốc để gom mọi sự kiện kèm MDC tại thời điểm ghi. Đặt mức {@code com.shopsphere} tối thiểu {@code INFO} trong
 * lúc bắt (để test không phụ thuộc cấu hình mặc định) và trả về mức cũ khi {@link #close()}.
 */
public final class LogCapture implements AutoCloseable {

    /**
     * Một sự kiện log đã chụp: mức, tên logger, thông điệp đã định dạng, MDC, exception (có thể null) và tên luồng ghi
     * (để test chứng minh nhiều request cùng chạy trên một luồng).
     */
    public record Entry(Level level, String logger, String message, Map<String, String> context, Throwable thrown,
            String thread) {

        /** Dòng văn bản gồm mức, logger, thông điệp và MDC, dùng để quét nội dung cấm. */
        public String text() {
            return level + " " + logger + " " + message + " " + context
                    + (thrown == null ? "" : " " + thrown);
        }
    }

    private final List<Entry> entries = new CopyOnWriteArrayList<>();
    private final String name = "LogCapture-" + System.nanoTime();
    private final LoggerContext context = (LoggerContext) LogManager.getContext(false);
    private final Level previousLevel;
    private final Appender appender;

    /** Bắt đầu bắt log với mức {@code com.shopsphere} là {@code INFO}. */
    public LogCapture() {
        this(Level.INFO);
    }

    /** Bắt đầu bắt log với mức {@code com.shopsphere} cho trước (ví dụ {@code DEBUG} để thấy log health). */
    public LogCapture(Level level) {
        previousLevel = LogManager.getLogger("com.shopsphere").getLevel();
        Configurator.setLevel("com.shopsphere", level);
        appender = new AbstractAppender(name, null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                LogEvent copy = event.toImmutable();
                entries.add(new Entry(copy.getLevel(), copy.getLoggerName(),
                        copy.getMessage().getFormattedMessage(), copy.getContextData().toMap(), copy.getThrown(),
                        copy.getThreadName()));
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, null, null);
        context.updateLoggers();
    }

    /** Mọi sự kiện đã bắt, theo thứ tự ghi. */
    public List<Entry> entries() {
        return entries;
    }

    /** Sự kiện của logger có tên bắt đầu bằng {@code prefix}. */
    public List<Entry> from(String prefix) {
        return entries.stream().filter(e -> e.logger() != null && e.logger().startsWith(prefix))
                .collect(Collectors.toList());
    }

    /** Toàn bộ log đã bắt dưới dạng một chuỗi (để quét nội dung cấm). */
    public String allText() {
        return entries.stream().map(Entry::text).collect(Collectors.joining("\n"));
    }

    /** Gỡ appender và trả mức log {@code com.shopsphere} về như cũ. */
    @Override
    public void close() {
        context.getConfiguration().getRootLogger().removeAppender(name);
        appender.stop();
        Configurator.setLevel("com.shopsphere", previousLevel);
        context.updateLoggers();
    }
}
