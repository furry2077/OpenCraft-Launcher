package org.opencraft.ui;

import javax.swing.Timer;
import java.util.ArrayList;
import java.util.List;

/**
 * 全局动画时钟。
 * 所有弹簧 / 缓动都由这一个 60fps 的 Timer 驱动，避免每个组件各开定时器互相抢事件队列而变成“一卡一卡”。
 */
public final class Anim {

    public interface Tick {
        void tick(double dt);
    }

    private static final List<Tick> TICKS = new ArrayList<>();
    private static Timer timer;
    private static long lastNanos;
    private static double clock;

    private Anim() {
    }

    /** 单调递增的秒数，用来给流光、波纹之类做相位。 */
    public static double clock() {
        return clock;
    }

    public static void add(Tick t) {
        if (t == null || TICKS.contains(t)) return;
        TICKS.add(t);
        start();
    }

    public static void remove(Tick t) {
        TICKS.remove(t);
    }

    private static void start() {
        if (timer != null) return;
        lastNanos = System.nanoTime();
        timer = new Timer(16, e -> step());
        timer.setCoalesce(true);
        timer.start();
    }

    private static void step() {
        long now = System.nanoTime();
        double dt = Math.min((now - lastNanos) / 1e9, 0.06);
        lastNanos = now;
        clock += dt;
        List<Tick> snapshot = new ArrayList<>(TICKS);   // tick 里允许增删
        for (Tick t : snapshot) {
            try {
                t.tick(dt);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * 弹簧：有惯性、会一点点回弹，所以是“甩”过去的，不是线性爬过去的。
     */
    public static final class Spring {
        public double value;
        public double target;
        public double vel;

        public Spring(double v) {
            value = v;
            target = v;
        }

        public void set(double v) {
            value = v;
            target = v;
            vel = 0;
        }

        public void to(double t) {
            target = t;
        }

        public boolean moving() {
            return Math.abs(target - value) > 0.0008 || Math.abs(vel) > 0.003;
        }

        public void update(double dt, double stiffness, double damp) {
            double a = stiffness * (target - value) - damp * vel;
            vel += a * dt;
            value += vel * dt;
            if (!moving()) {
                value = target;
                vel = 0;
            }
        }

        /** 0 → 1 的一次“啪”地弹过去。 */
        public double update(double dt) {
            update(dt, 150, 21);
            return value;
        }
    }

    /** 「灵动度」0-100 → 弹簧参数；数字越大越快越利落，越小越慢越飘。 */
    public static double[] springParams(int smooth) {
        int s = Math.max(0, Math.min(100, smooth));
        double k = 30 + s * 1.6;                  // 30 .. 190
        double d = 2 * Math.sqrt(k) * 0.85;
        return new double[]{k, d};
    }

    public static double easeOutCubic(double t) {
        double u = 1 - t;
        return 1 - u * u * u;
    }

    public static double easeInOut(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    public static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }
}
