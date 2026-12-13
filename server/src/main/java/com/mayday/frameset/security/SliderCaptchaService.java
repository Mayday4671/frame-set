package com.mayday.frameset.security;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 服务端真实拼图滑块验证码服务。
 * <p>在服务端通过 Java2D 实时绘制随机几何背景并裁切出拼图缺口与滑块图，目标横坐标仅保存在服务端内存；
 * 每次校验单次消费、校验通过后下发 2 分钟有效的一次性凭证（ticket），供登录/注册接口二次核销。</p>
 */
@Service
public class SliderCaptchaService {

    /** 背景图宽度（像素） */
    static final int BG_WIDTH = 320;
    /** 背景图高度（像素） */
    static final int BG_HEIGHT = 150;
    /** 拼图主体尺寸（像素） */
    static final int PIECE_BODY = 42;
    /** 拼图凸耳半径（像素） */
    static final int TAB_RADIUS = 8;
    /** 拼图画布总宽/高（主体 + 凸耳 + 描边留白） */
    static final int PIECE_CANVAS = PIECE_BODY + TAB_RADIUS * 2 + 4;
    /** 允许的对齐误差像素（±5px） */
    static final int TOLERANCE_PX = 5;

    private static final long CHALLENGE_TTL_MS = Duration.ofMinutes(2).toMillis();
    private static final long TICKET_TTL_MS = Duration.ofMinutes(2).toMillis();
    private static final int MAX_PENDING_ENTRIES = 2048;
    private static final long MIN_HUMAN_DURATION_MS = 120L;
    private static final long MAX_HUMAN_DURATION_MS = 60_000L;

    private static final Color[][] PALETTES = {
            {new Color(49, 46, 129), new Color(124, 58, 237), new Color(236, 72, 153)},
            {new Color(15, 118, 110), new Color(14, 165, 233), new Color(99, 102, 241)},
            {new Color(30, 58, 138), new Color(59, 130, 246), new Color(16, 185, 129)},
            {new Color(124, 45, 18), new Color(234, 88, 12), new Color(245, 158, 11)},
            {new Color(30, 41, 59), new Color(71, 85, 105), new Color(139, 92, 246)},
    };

    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, PendingChallenge> challenges = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> tickets = new ConcurrentHashMap<>();

    /**
     * 生成一次新的滑块拼图挑战（背景缺口图 + 独立拼块图，目标 X 坐标绝不返回客户端）。
     */
    public Challenge createChallenge() {
        purgeExpiredIfNeeded();
        if (challenges.size() >= MAX_PENDING_ENTRIES) {
            purgeExpired();
            if (challenges.size() >= MAX_PENDING_ENTRIES) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "验证服务繁忙，请稍后再试");
            }
        }
        int targetX = 88 + random.nextInt(BG_WIDTH - PIECE_CANVAS - 104);
        int targetY = 14 + random.nextInt(BG_HEIGHT - PIECE_CANVAS - 28);
        boolean rightTab = random.nextBoolean();
        boolean topTab = random.nextBoolean();

        BufferedImage base = drawArtwork();
        Area localShape = buildPuzzleShape(rightTab, topTab);
        BufferedImage piece = extractPiece(base, localShape, targetX, targetY);
        BufferedImage background = drawCutout(base, localShape, targetX, targetY);

        String token = UUID.randomUUID().toString();
        long createdAt = System.currentTimeMillis();
        long expiresAt = createdAt + CHALLENGE_TTL_MS;
        challenges.put(token, new PendingChallenge(targetX, createdAt, expiresAt));

        return new Challenge(
                token,
                toDataUri(background),
                toDataUri(piece),
                BG_WIDTH,
                BG_HEIGHT,
                PIECE_CANVAS,
                targetY
        );
    }

    /**
     * 校验用户拖动的滑块横坐标与拖动耗时；每次挑战单次消费，同时校验客户端声明耗时与服务端真实间隔。
     */
    public String verify(String token, int offsetX, long durationMs) {
        return verifyAt(token, offsetX, durationMs, System.currentTimeMillis());
    }

    /** 包内可见校验入口，支持单元测试传入可控时间戳校验服务端真实耗时 */
    String verifyAt(String token, int offsetX, long durationMs, long now) {
        if (token == null || token.isBlank()) {
            throw invalid("验证码已失效，请刷新滑块后重试");
        }
        PendingChallenge challenge = challenges.remove(token.strip());
        if (challenge == null || challenge.expiresAt() < now) {
            throw invalid("滑块验证已过期，请重新拖动");
        }
        long serverElapsed = now - challenge.createdAt();
        if (durationMs < MIN_HUMAN_DURATION_MS || durationMs > MAX_HUMAN_DURATION_MS
                || serverElapsed < MIN_HUMAN_DURATION_MS) {
            throw invalid("拖动行为异常，请重新拖动验证");
        }
        if (Math.abs(offsetX - challenge.targetX()) > TOLERANCE_PX) {
            throw invalid("拼图未对齐，请重试");
        }
        purgeExpiredIfNeeded();
        if (tickets.size() >= MAX_PENDING_ENTRIES) {
            purgeExpired();
            if (tickets.size() >= MAX_PENDING_ENTRIES) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "验证服务繁忙，请稍后再试");
            }
        }
        String ticket = UUID.randomUUID().toString();
        tickets.put(ticket, now + TICKET_TTL_MS);
        return ticket;
    }

    /**
     * 原子核销一次性验证凭证（仅可使用一次且须在有效期内）。
     */
    public boolean consumeTicket(String ticket) {
        if (ticket == null || ticket.isBlank()) return false;
        Long expiresAt = tickets.remove(ticket.strip());
        return expiresAt != null && expiresAt >= System.currentTimeMillis();
    }

    /**
     * 强制要求请求携带有效的滑块一次性凭证，否则抛出 400 校验异常。
     */
    public void requireValidTicket(String ticket) {
        if (!consumeTicket(ticket)) {
            throw invalid("请先完成滑块安全验证");
        }
    }

    /**
     * 每 5 分钟定时清理过期的挑战与已过期未消费凭证，防止内存堆积。
     */
    @Scheduled(initialDelay = 5, fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
    void purgeExpired() {
        long now = System.currentTimeMillis();
        challenges.entrySet().removeIf(entry -> entry.getValue().expiresAt() < now);
        tickets.entrySet().removeIf(entry -> entry.getValue() < now);
    }

    private void purgeExpiredIfNeeded() {
        if (challenges.size() > 512 || tickets.size() > 512) {
            purgeExpired();
        }
    }

    /** 绘制随机多色渐变与几何装饰背景 */
    private BufferedImage drawArtwork() {
        BufferedImage image = new BufferedImage(BG_WIDTH, BG_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            enableQuality(g);
            Color[] palette = PALETTES[random.nextInt(PALETTES.length)];
            g.setPaint(new GradientPaint(0, 0, palette[0], BG_WIDTH, BG_HEIGHT, palette[1]));
            g.fillRect(0, 0, BG_WIDTH, BG_HEIGHT);

            // 叠加柔和几何光斑与装饰线，提升拼图纹理辨识度并防简单纯色匹配。
            for (int i = 0; i < 9; i++) {
                Color tint = i % 2 == 0 ? palette[2] : Color.WHITE;
                int alpha = 28 + random.nextInt(52);
                g.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), alpha));
                int diameter = 30 + random.nextInt(95);
                int cx = random.nextInt(BG_WIDTH + 30) - 25;
                int cy = random.nextInt(BG_HEIGHT + 30) - 25;
                g.fillOval(cx, cy, diameter, diameter);
            }
            g.setColor(new Color(255, 255, 255, 34));
            g.setStroke(new BasicStroke(1.2f));
            for (int x = 24; x < BG_WIDTH; x += 32) {
                g.drawLine(x, 0, x + 18, BG_HEIGHT);
            }
            for (int i = 0; i < 4; i++) {
                g.setColor(new Color(255, 255, 255, 48));
                int w = 44 + random.nextInt(70);
                int h = 18 + random.nextInt(32);
                int rx = random.nextInt(BG_WIDTH - w);
                int ry = random.nextInt(BG_HEIGHT - h);
                g.drawRoundRect(rx, ry, w, h, 10, 10);
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    /** 构造带凸耳/凹槽的拼图轮廓（相对于拼块画布左上角） */
    private static Area buildPuzzleShape(boolean rightTab, boolean topTab) {
        int ox = TAB_RADIUS + 2;
        int oy = TAB_RADIUS + 2;
        Area area = new Area(new RoundRectangle2D.Double(ox, oy, PIECE_BODY, PIECE_BODY, 6, 6));

        double r = TAB_RADIUS;
        Shape rightKnob = new Ellipse2D.Double(ox + PIECE_BODY - r, oy + PIECE_BODY / 2.0 - r, r * 2, r * 2);
        if (rightTab) area.add(new Area(rightKnob));
        else area.subtract(new Area(rightKnob));

        Shape topKnob = new Ellipse2D.Double(ox + PIECE_BODY / 2.0 - r, oy - r, r * 2, r * 2);
        if (topTab) area.add(new Area(topKnob));
        else area.subtract(new Area(topKnob));
        return area;
    }

    /** 从原图裁切出独立透明拼块并添加高光边框 */
    private static BufferedImage extractPiece(BufferedImage base, Area localShape, int targetX, int targetY) {
        BufferedImage piece = new BufferedImage(PIECE_CANVAS, PIECE_CANVAS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = piece.createGraphics();
        try {
            enableQuality(g);
            g.setClip(localShape);
            g.drawImage(base, -targetX, -targetY, null);
            g.setClip(null);
            g.setColor(new Color(255, 255, 255, 225));
            g.setStroke(new BasicStroke(2f));
            g.draw(localShape);
        } finally {
            g.dispose();
        }
        return piece;
    }

    /** 在背景图目标位置绘制半透明深色缺口槽 */
    private static BufferedImage drawCutout(BufferedImage base, Area localShape, int targetX, int targetY) {
        BufferedImage copy = new BufferedImage(BG_WIDTH, BG_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        try {
            enableQuality(g);
            g.drawImage(base, 0, 0, null);
            g.translate(targetX, targetY);
            g.setColor(new Color(15, 23, 42, 155));
            g.fill(localShape);
            g.setColor(new Color(255, 255, 255, 190));
            g.setStroke(new BasicStroke(1.6f));
            g.draw(localShape);
        } finally {
            g.dispose();
        }
        return copy;
    }

    private static void enableQuality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    private static String toDataUri(BufferedImage image) {
        try {
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /** 仅供单元测试查询指定 token 的目标坐标（包内可见） */
    Integer targetOffsetForTest(String token) {
        PendingChallenge challenge = challenges.get(token);
        return challenge == null ? null : challenge.targetX();
    }

    /** 等待核验的滑块挑战及有效期。 */
    private record PendingChallenge(int targetX, long createdAt, long expiresAt) {}

    /** 下发给前端渲染的滑块拼图挑战对象（不含目标横坐标） */
    public record Challenge(
            String token,
            String backgroundImage,
            String pieceImage,
            int width,
            int height,
            int pieceSize,
            int y) {}
}
