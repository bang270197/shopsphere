package com.shopsphere.common.captcha;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Vẽ ảnh CAPTCHA PNG bằng Java AWT ở chế độ headless: nền sáng, mỗi ký tự xoay nhẹ và lệch vị trí, kèm vài đường và
 * chấm nhiễu. Chỉ chống bot đơn giản, không đảm bảo chống OCR (ngoài phạm vi ticket 0035). Dùng font logic
 * {@link Font#SANS_SERIF} nên không phụ thuộc font cài trên máy.
 */
@Component
public class CaptchaImageRenderer {

    /** Chiều rộng ảnh (pixel). */
    static final int WIDTH = 180;

    /** Chiều cao ảnh (pixel). */
    static final int HEIGHT = 64;

    static {
        // Máy chủ không có màn hình: bắt buộc headless trước khi AWT khởi tạo.
        System.setProperty("java.awt.headless", "true");
    }

    /**
     * Vẽ {@code text} thành ảnh PNG.
     *
     * @param text đáp án cần vẽ (không log, không lưu)
     * @return nội dung tệp PNG
     * @throws IllegalStateException nếu ảnh không mã hóa được (xử lý thành 500 ở ranh giới cuối)
     */
    public byte[] renderPng(String text) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245 + random.nextInt(10), 245 + random.nextInt(10), 245 + random.nextInt(10)));
            g.fillRect(0, 0, WIDTH, HEIGHT);
            drawNoiseLines(g, random, 4);
            drawText(g, random, text);
            drawNoiseLines(g, random, 3);
            drawNoiseDots(g, random, 120);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, "png", out)) {
                throw new IllegalStateException("Không có bộ mã hóa PNG");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Không mã hóa được ảnh CAPTCHA", e);
        }
        return out.toByteArray();
    }

    /** Vẽ từng ký tự với màu tối ngẫu nhiên, góc xoay nhỏ và độ lệch dọc. */
    private static void drawText(Graphics2D g, ThreadLocalRandom random, String text) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 36));
        FontMetrics metrics = g.getFontMetrics();
        int slot = (WIDTH - 20) / Math.max(text.length(), 1);
        for (int i = 0; i < text.length(); i++) {
            g.setColor(new Color(random.nextInt(110), random.nextInt(110), random.nextInt(110)));
            AffineTransform saved = g.getTransform();
            int x = 10 + i * slot + random.nextInt(5);
            int y = HEIGHT / 2 + metrics.getAscent() / 2 - 4 + random.nextInt(-6, 7);
            g.rotate(Math.toRadians(random.nextInt(-22, 23)), x + slot / 2.0, HEIGHT / 2.0);
            g.drawString(String.valueOf(text.charAt(i)), x, y);
            g.setTransform(saved);
        }
    }

    /** Vẽ {@code count} đường nhiễu cắt ngang ảnh. */
    private static void drawNoiseLines(Graphics2D g, ThreadLocalRandom random, int count) {
        for (int i = 0; i < count; i++) {
            g.setColor(new Color(random.nextInt(60, 200), random.nextInt(60, 200), random.nextInt(60, 200)));
            g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT), random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }
    }

    /** Rải {@code count} chấm nhiễu. */
    private static void drawNoiseDots(Graphics2D g, ThreadLocalRandom random, int count) {
        for (int i = 0; i < count; i++) {
            g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
            g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT), 2, 2);
        }
    }
}
