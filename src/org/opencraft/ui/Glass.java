package org.opencraft.ui;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicSliderUI;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LinearGradientPaint;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * 液态玻璃渲染层。
 * <p>
 * 思路：背景（渐变 / 壁纸）由 Backdrop 每帧渲染成一张整窗底图并发布到这里；每块玻璃在画自己的时候，
 * 从底图对应位置抠一块「小图模糊后的版本」放大回去，再叠底色、高光、缓慢流动的流光和细边。
 * 因为模糊是在 1/5 缩略图上做的，一帧几块玻璃加起来也不到 1ms，所以能一直保持流畅。
 */
public final class Glass {

    /** 设置页「显示」里能改的全部玻璃参数，改完立刻生效。 */
    public static final class Opts {
        public boolean enabled = true;
        public int blur = 18;          // 0-40 背景模糊强度
        public int tint = 24;          // 0-80 玻璃底色浓度
        public int round = 16;         // 6-28 圆角
        public int sheen = 45;         // 0-100 流光 / 高光强度
        public int wave = 32;          // 0-100 液态起伏幅度
        public int speed = 55;         // 0-100 流动速度
        public int zoom = 6;           // 0-20 玻璃内部背景放大（折射感）
        public int hover = 10;         // 0-20 悬停放大百分比
        public int smooth = 90;        // 0-100 动画灵动度

        public void resetDefaults() {
            blur = 18;
            tint = 24;
            round = 16;
            sheen = 45;
            wave = 32;
            speed = 55;
            zoom = 6;
            hover = 10;
            smooth = 90;
        }
    }

    public static final Opts opts = new Opts();

    static final Color BASE = new Color(0x121A24);
    private static final Color EDGE_LIGHT = new Color(255, 255, 255, 58);
    private static final Color EDGE_DARK = new Color(0, 0, 0, 90);
    private static final Color ACCENT = new Color(0x4F9DFF);

    // ---------------- 底图 ----------------

    private static volatile Component SOURCE;
    private static volatile BufferedImage FULL;
    private static BufferedImage SMALL;
    private static BufferedImage SMALL_TMP;
    private static int SW, SH;
    private static int[] BLUR_A;
    private static int[] BLUR_B;
    private static volatile Color AVERAGE = new Color(0x141C26);

    private Glass() {
    }

    /** 告诉玻璃层：底图在哪个组件上（就是主窗口的背景面板）。 */
    public static void setBackdropSource(Component c) {
        SOURCE = c;
    }

    /** 背景面板每帧渲染完调用一次。 */
    public static void publish(BufferedImage full) {
        if (full == null) return;
        FULL = full;
        int sw = Math.max(24, full.getWidth() / 5);
        int sh = Math.max(16, full.getHeight() / 5);
        if (SMALL == null || SW != sw || SH != sh) {
            SMALL = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
            SMALL_TMP = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
            BLUR_A = new int[sw * sh];
            BLUR_B = new int[sw * sh];
            SW = sw;
            SH = sh;
        }
        Graphics2D g = SMALL.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(full, 0, 0, sw, sh, null);
        g.dispose();

        int radius = (int) Math.round(opts.blur * 0.2);
        if (radius > 0) blurSmall(radius);

        int all = sw * sh;
        long r = 0, gg = 0, b = 0;
        for (int i = 0; i < all; i += 7) {
            int p = BLUR_A[i];
            r += (p >> 16) & 255;
            gg += (p >> 8) & 255;
            b += p & 255;
        }
        int n = Math.max(1, all / 7);
        AVERAGE = new Color((int) (r / n), (int) (gg / n), (int) (b / n));
    }

    private static void blurSmall(int radius) {
        if (SMALL == null) return;
        int w = SW, h = SH;
        SMALL.getRGB(0, 0, w, h, BLUR_A, 0, w);
        for (int pass = 0; pass < 2; pass++) {
            blurH(BLUR_A, BLUR_B, w, h, radius);
            blurV(BLUR_B, BLUR_A, w, h, radius);
        }
        // 缩略图里做一点「柔光」，放大回去更像磨砂
        int all = w * h;
        for (int i = 0; i < all; i++) {
            int p = BLUR_A[i];
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            BLUR_A[i] = 0xFF000000 | ((r * 3 / 4 + 26) << 16) | ((g * 3 / 4 + 28) << 8) | (b * 3 / 4 + 32);
        }
        SMALL.setRGB(0, 0, w, h, BLUR_A, 0, w);
    }

    private static void blurH(int[] src, int[] dst, int w, int h, int r) {
        int span = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int base = y * w;
            int ar = 0, ag = 0, ab = 0;
            for (int i = -r; i <= r; i++) {
                int x = i < 0 ? 0 : (i >= w ? w - 1 : i);
                int p = src[base + x];
                ar += (p >> 16) & 255;
                ag += (p >> 8) & 255;
                ab += p & 255;
            }
            for (int x = 0; x < w; x++) {
                dst[base + x] = 0xFF000000 | ((ar / span) << 16) | ((ag / span) << 8) | (ab / span);
                int xo = x - r < 0 ? 0 : x - r;
                int xi = x + r + 1 >= w ? w - 1 : x + r + 1;
                int out = src[base + xo];
                int in = src[base + xi];
                ar += ((in >> 16) & 255) - ((out >> 16) & 255);
                ag += ((in >> 8) & 255) - ((out >> 8) & 255);
                ab += (in & 255) - (out & 255);
            }
        }
    }

    private static void blurV(int[] src, int[] dst, int w, int h, int r) {
        int span = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int ar = 0, ag = 0, ab = 0;
            for (int i = -r; i <= r; i++) {
                int y = i < 0 ? 0 : (i >= h ? h - 1 : i);
                int p = src[y * w + x];
                ar += (p >> 16) & 255;
                ag += (p >> 8) & 255;
                ab += p & 255;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((ar / span) << 16) | ((ag / span) << 8) | (ab / span);
                int yo = y - r < 0 ? 0 : y - r;
                int yi = y + r + 1 >= h ? h - 1 : y + r + 1;
                int out = src[yo * w + x];
                int in = src[yi * w + x];
                ar += ((in >> 16) & 255) - ((out >> 16) & 255);
                ag += ((in >> 8) & 255) - ((out >> 8) & 255);
                ab += (in & 255) - (out & 255);
            }
        }
    }

    /** 组件在底图坐标系里的左上角。 */
    private static Point originOf(Component c) {
        Component src = SOURCE;
        if (src == null) return new Point(0, 0);
        if (!c.isShowing() || !src.isShowing()) return new Point(0, 0);
        try {
            return SwingUtilities.convertPoint(c, 0, 0, src);
        } catch (RuntimeException e) {
            return new Point(0, 0);
        }
    }

    private static double phaseOf(Component c) {
        return (Math.floorMod(System.identityHashCode(c), 997)) / 997.0;
    }

    // ---------------- 画玻璃 ----------------

    /** 一块玻璃：圆角矩形。hovered 只影响边缘高亮的强度。 */
    public static void paintCard(Graphics2D g2, JComponent c, double grow) {
        int w = c.getWidth();
        int h = c.getHeight();
        if (w <= 1 || h <= 1) return;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        double r = Math.max(2, opts.round + grow);
        Shape shape = new RoundRectangle2D.Double(0.5, 0.5, w - 1.0, h - 1.0, r * 2, r * 2);

        g2.setColor(opts.enabled ? BASE : new Color(0x1A212B));
        g2.fill(shape);
        if (!opts.enabled) {
            g2.setColor(new Color(255, 255, 255, 16));
            g2.setStroke(new BasicStroke(1f));
            g2.draw(shape);
            return;
        }

        Graphics2D gs = (Graphics2D) g2.create();
        gs.clip(shape);
        paintBackdrop(gs, c, w, h);
        paintTint(gs, w, h, shape);
        paintSheen(gs, c, w, h, shape);
        gs.dispose();

        paintEdge(g2, w, h, r);
    }

    private static void paintBackdrop(Graphics2D gs, JComponent c, int w, int h) {
        BufferedImage small = SMALL;
        BufferedImage full = FULL;
        if (small == null || full == null || SW <= 0 || SH <= 0) return;
        Point p = originOf(c);
        if (p == null) return;

        double rx = (double) SW / Math.max(1, full.getWidth());
        double ry = (double) SH / Math.max(1, full.getHeight());
        double zoom = 1.0 + Math.min(20, Math.max(0, opts.zoom)) / 100.0;

        double wobPx = (opts.wave / 100.0) * Math.min(w, h) * 0.045;
        double spd = 0.12 + opts.speed / 100.0 * 0.85;
        double t = Anim.clock() * spd + phaseOf(c) * 6.283;
        double ox = wobPx == 0 ? 0 : Math.sin(t) * wobPx;
        double oy = wobPx == 0 ? 0 : Math.cos(t * 0.81 + 1.3) * wobPx;

        double bw = w * rx;
        double bh = h * ry;
        double sw = bw / zoom;
        double sh = bh / zoom;
        double sx = (p.x + ox) * rx + (bw - sw) / 2.0;
        double sy = (p.y + oy) * ry + (bh - sh) / 2.0;

        gs.setColor(AVERAGE);
        gs.fillRect(0, 0, w, h);
        gs.drawImage(small,
                (int) Math.floor(sx), (int) Math.floor(sy),
                (int) Math.ceil(sx + sw), (int) Math.ceil(sy + sh),
                0, 0, w, h, null);
    }

    private static void paintTint(Graphics2D gs, int w, int h, Shape shape) {
        int a = (int) Math.min(230, opts.tint * 2.55);
        gs.setColor(new Color(0x11, 0x1A, 0x2A, a));
        gs.fill(shape);

        // 再压一层暗：亮壁纸/视频底下也要有文字对比度，浓度越高压得越狠
        int dusk = (int) Math.min(120, 16 + opts.tint * 1.1);
        gs.setColor(new Color(0x08, 0x0C, 0x14, dusk));
        gs.fill(shape);

        // 上亮下暗，做出玻璃厚度感
        gs.setPaint(new LinearGradientPaint(
                0, 0, 0, h,
                new float[]{0f, 0.38f, 1f},
                new Color[]{new Color(255, 255, 255, 30), new Color(255, 255, 255, 8), new Color(0, 0, 0, 60)}));
        gs.fill(shape);
    }

    private static void paintSheen(Graphics2D gs, JComponent c, int w, int h, Shape shape) {
        if (opts.sheen <= 0) return;
        float peak = (float) (opts.sheen / 100.0) * 0.42f;
        double spd = 0.05 + opts.speed / 100.0 * 0.075;
        double ph = (Anim.clock() * spd + phaseOf(c) * 2.0) % 1.0;
        double span = 0.62;
        double pos = -span + (1.0 + 2 * span) * ph;
        float x1 = (float) (pos * w);
        float x2 = (float) ((pos + span) * w);
        if (x2 < -w || x1 > w * 2) return;
        gs.setPaint(new LinearGradientPaint(
                x1, 0f, x2, (float) (h * 0.75),
                new float[]{0f, 0.5f, 1f},
                new Color[]{
                        new Color(255, 255, 255, 0),
                        new Color(255, 255, 255, (int) (peak * 255)),
                        new Color(255, 255, 255, 0)}));
        gs.fill(shape);
    }

    private static void paintEdge(Graphics2D g2, int w, int h, double r) {
        Shape edge = new RoundRectangle2D.Double(0.5, 0.5, w - 1.0, h - 1.0, r * 2, r * 2);
        g2.setPaint(new LinearGradientPaint(
                0f, 0f, (float) w, (float) h,
                new float[]{0f, 0.45f, 1f},
                new Color[]{EDGE_LIGHT, new Color(255, 255, 255, 26), EDGE_DARK}));
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(edge);
        // 顶部一条 1px 反光
        g2.setColor(new Color(255, 255, 255, 40));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new java.awt.geom.Line2D.Double(r + 3, 1.0, w - r - 3, 1.0));
    }

    // ---------------- 组件 ----------------

    /** 玻璃卡片：主界面所有大块都用它，只是把原来的纯色 JPanel 换成自绘。 */
    public static final class Card extends JPanel {
        public Card() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            paintCard(g2, this, 0);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** 玻璃按钮：悬停会“长”一点点并且亮度跟着上来，用弹簧所以有惯性。 */
    public static final class Button extends JButton {
        private final Anim.Spring grow = new Anim.Spring(0);
        private final Anim.Spring press = new Anim.Spring(0);
        private boolean tracked;
        private final Anim.Tick ticker = dt -> {
            double[] p = Anim.springParams(opts.smooth);
            grow.update(dt, p[0], p[1]);
            press.update(dt, p[0] * 1.2, p[1]);
            if (grow.moving() || press.moving()) repaint();
        };

        public Button(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            setBorder(new javax.swing.border.EmptyBorder(7, 10, 7, 10));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    grow.to(1);
                    track();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    grow.to(0);
                    press.to(0);
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    press.to(1);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    press.to(0);
                }
            });
        }

        private void track() {
            if (tracked) return;
            tracked = true;
            Anim.add(ticker);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) {
                g2.dispose();
                return;
            }
            double hover = Math.max(0, Math.min(1, grow.value));
            double squash = press.value;
            double scale = 0.94 + 0.06 * hover - 0.02 * squash;   // 静止时略小，悬停长满，按下压扁
            double inset = (1.0 - scale) * w / 2.0;

            Shape shape = new RoundRectangle2D.Double(inset, (1.0 - scale) * h / 2.0,
                    w * scale, h * scale, 11, 11);

            if (opts.enabled) {
                g2.setColor(new Color(0x18, 0x21, 0x2D, 170));
                g2.fill(shape);
                Graphics2D gs = (Graphics2D) g2.create();
                gs.clip(shape);
                paintBackdrop(gs, this, w, h);
                gs.setColor(new Color(0, 0, 0, 60 + (int) (squash * 40)));
                gs.fill(shape);
                gs.dispose();
            } else {
                g2.setColor(hover > 0.5 ? new Color(0x22, 0x2B, 0x38) : new Color(0x23, 0x2C, 0x39));
                g2.fill(shape);
            }

            if (hover > 0.02) {
                g2.setColor(new Color(0x4F, 0x9D, 0xFF, (int) (hover * 78)));
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(shape);
                g2.setColor(new Color(0x4F, 0x9D, 0xFF, (int) (hover * 34)));
                g2.setStroke(new BasicStroke(6f));
                g2.draw(shape);
            } else {
                g2.setColor(new Color(255, 255, 255, 30));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(shape);
            }

            // 文字跟着一点放大
            Graphics2D gt = (Graphics2D) g.create();
            double ts = 1.0 + 0.02 * hover;
            gt.translate(w / 2.0, h / 2.0);
            gt.scale(ts, ts);
            gt.translate(-w / 2.0, -h / 2.0);
            gt.setColor(isEnabled() ? getForeground() : new Color(0x6B, 0x77, 0x86));
            super.paintComponent(gt);
            gt.dispose();
            g2.dispose();
        }
    }

    /** 深色玻璃输入框边框：填底色 + 细高光，配合非 opaque 的 JTextField 用。 */
    public static Border input() {
        return new Border() {
            @Override
            public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Shape s = new RoundRectangle2D.Double(x, y, w - 1, h - 1, 10, 10);
                g2.setColor(new Color(0x0C, 0x12, 0x1A, 150));
                g2.fill(s);
                g2.setColor(new Color(255, 255, 255, 26));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(s);
                g2.dispose();
            }

            @Override
            public Insets getBorderInsets(Component c) {
                return new Insets(6, 9, 6, 9);
            }

            @Override
            public boolean isBorderOpaque() {
                return false;
            }
        };
    }

    /** 深色圆滑滑杆，数值由外面自己显示。 */
    public static final class Slider extends JSlider {
        public Slider(int min, int max, int value) {
            super(min, max, value);
            setOpaque(false);
            setFocusable(false);
            setUI(new UI(this));
            setForeground(ACCENT);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    ((UI) getUI()).hot = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    ((UI) getUI()).hot = false;
                    repaint();
                }
            });
        }

        static final class UI extends BasicSliderUI {
            boolean hot;

            UI(JSlider b) {
                super(b);
            }

            @Override
            public void paintTrack(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int cy = trackRect.y + trackRect.height / 2;
                int th = 6;
                Shape bg = new RoundRectangle2D.Double(trackRect.x, cy - th / 2.0, trackRect.width, th, th, th);
                g2.setColor(new Color(0x0C, 0x13, 0x1C, 200));
                g2.fill(bg);

                int vx = xPositionForValue(slider.getValue());
                Shape fill = new RoundRectangle2D.Double(trackRect.x, cy - th / 2.0, Math.max(th, vx - trackRect.x), th, th, th);
                g2.setPaint(new GradientPaint(trackRect.x, 0, new Color(0x3E, 0x7E, 0xE8),
                        trackRect.x + trackRect.width, 0, new Color(0x6F, 0xB8, 0xFF)));
                g2.fill(fill);
                g2.dispose();
            }

            @Override
            public void paintThumb(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int cx = thumbRect.x + thumbRect.width / 2;
                int cy = thumbRect.y + thumbRect.height / 2;
                int r = hot ? 9 : 8;
                if (hot) {
                    g2.setColor(new Color(0x4F, 0x9D, 0xFF, 60));
                    g2.fill(new Ellipse2D.Double(cx - r - 4, cy - r - 4, (r + 4) * 2, (r + 4) * 2));
                }
                g2.setPaint(new GradientPaint(cx, cy - r, Color.WHITE, cx, cy + r, new Color(0x8C, 0xC6, 0xFF)));
                g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
                g2.setColor(new Color(0x0A, 0x10, 0x18, 160));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
                g2.dispose();
            }

            @Override
            public void paintFocus(Graphics g) {
            }

            @Override
            public void paintTicks(Graphics g) {
            }

            @Override
            public void paintLabels(Graphics g) {
            }

            @Override
            protected int getTickLength() {
                return 0;
            }
        }
    }



    /** 把滚动条也做成细窄的玻璃条，别露系统那种灰白条。 */
    public static void styleScroll(javax.swing.JScrollPane sp) {
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(null);
        sp.setVerticalScrollBarPolicy(javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        sp.getVerticalScrollBar().setUI(new ThinBar());
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getVerticalScrollBar().setPreferredSize(new java.awt.Dimension(6, 0));
        sp.getHorizontalScrollBar().setUI(new ThinBar());
        sp.getHorizontalScrollBar().setOpaque(false);
        sp.getHorizontalScrollBar().setPreferredSize(new java.awt.Dimension(0, 6));
        sp.getVerticalScrollBar().setUnitIncrement(18);
    }

    static final class ThinBar extends javax.swing.plaf.basic.BasicScrollBarUI {
        @Override
        protected JButton createDecreaseButton(int o) {
            return zero();
        }

        @Override
        protected JButton createIncreaseButton(int o) {
            return zero();
        }

        private JButton zero() {
            JButton b = new JButton();
            b.setPreferredSize(new java.awt.Dimension(0, 0));
            b.setMinimumSize(new java.awt.Dimension(0, 0));
            b.setMaximumSize(new java.awt.Dimension(0, 0));
            return b;
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle r) {
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle r) {
            if (r.height <= 0 || r.width <= 0) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover() ? new Color(0x7C, 0xC0, 0xFF, 200) : new Color(0xFF, 0xFF, 0xFF, 95));
            int w = 4;
            int x = r.x + (r.width - w) / 2;
            g2.fill(new RoundRectangle2D.Double(x, r.y + 2, w, Math.max(16, r.height - 4), w, w));
            g2.dispose();
        }
    }

    /** 深色勾选框：自绘圆角方块 + 蓝色勾，替掉系统那个白底方块。 */
    public static void styleCheck(javax.swing.JCheckBox c) {
        c.setOpaque(false);
        c.setForeground(new Color(0xE6, 0xEC, 0xF3));
        c.setFont(new java.awt.Font("Microsoft YaHei UI", java.awt.Font.PLAIN, 12));
        c.setFocusPainted(false);
        c.setBorderPainted(false);
        c.setIcon(new CheckIcon(false));
        c.setSelectedIcon(new CheckIcon(true));
        c.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        c.setBorder(new javax.swing.border.EmptyBorder(3, 0, 3, 0));
    }

    static final class CheckIcon implements javax.swing.Icon {
        private final boolean on;

        CheckIcon(boolean on) {
            this.on = on;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int s = 15;
            Shape box = new RoundRectangle2D.Double(x + 0.5, y + 0.5, s, s, 8, 8);
            if (on) {
                g2.setPaint(new GradientPaint(x, y, new Color(0x4F, 0x9D, 0xFF),
                        x + s, y + s, new Color(0x33, 0x76, 0xD9)));
                g2.fill(box);
                g2.setColor(new Color(255, 255, 255, 235));
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(new java.awt.geom.Path2D.Double() {{
                    moveTo(x + 3.5, y + 8);
                    lineTo(x + 6.5, y + 11);
                    lineTo(x + 11.5, y + 4.5);
                }});
            } else {
                g2.setColor(new Color(0x0C, 0x13, 0x1C, 200));
                g2.fill(box);
                g2.setColor(new Color(255, 255, 255, 55));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(box);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 17;
        }

        @Override
        public int getIconHeight() {
            return 17;
        }
    }

    /** 数字框的上下小箭头。 */
    static final class Arrow extends JButton {
        private final boolean up;

        Arrow(boolean up) {
            this.up = up;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setPreferredSize(new java.awt.Dimension(16, 11));
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean hot = getModel().isRollover();
            g2.setColor(hot ? new Color(0x4F, 0x9D, 0xFF) : new Color(0x8A, 0x97, 0xA8));
            int cx = getWidth() / 2, cy = getHeight() / 2;
            int w = 5, h = 3;
            int[] xs = {cx - w, cx + w, cx};
            int[] ys = up ? new int[]{cy + h, cy + h, cy - h} : new int[]{cy - h, cy - h, cy + h};
            g2.fill(new java.awt.Polygon(xs, ys, 3));
            g2.dispose();
        }
    }

    /** 带淡入 + 上移的面板，用来做页签切换（避免“啪”地一下直接换）。 */
    public static final class Fade extends JPanel {
        private final Anim.Spring appear = new Anim.Spring(1);
        private double dy;
        private final Anim.Tick tick = dt -> {
            double[] p = Anim.springParams(opts.smooth);
            appear.update(dt, p[0], p[1]);
            if (appear.moving()) repaint();
        };

        public Fade() {
            setOpaque(false);
            Anim.add(tick);
        }

        public void play() {
            appear.set(0);
            dy = 10;
            appear.to(1);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            super.paintComponent(g2);
            g2.dispose();
        }

        @Override
        public void paint(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            float a = (float) Math.max(0, Math.min(1, appear.value));
            g2.setComposite(AlphaComposite.SrcOver.derive(a));
            g2.translate(0, (1 - a) * dy);
            super.paint(g2);
            g2.dispose();
        }
    }
}
