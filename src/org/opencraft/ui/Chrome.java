package org.opencraft.ui;

import org.opencraft.Icons;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.RoundRectangle2D;

/**
 * 自绘深色标题栏：把系统的白色标题条换成和界面同色的一条，左边图标+标题，右边三个窗口按钮。
 * 窗口本身 setUndecorated(true)，拖拽、双击最大化自己实现。
 */
public final class Chrome {

    static final Color BAR = new Color(0x0C1119);
    static final Color BAR_HI = new Color(0x1B2431);
    static final Color LINE = new Color(0x25303E);
    static final Color TEXT = new Color(0xDCE6F2);
    static final Color TEXT_DIM = new Color(0x7C8998);
    static final Color CLOSE_HI = new Color(0xB8423A);
    static final int BAR_H = 40;

    private Chrome() {}

    /** 主窗口：无边框 + 深色标题栏 + 应用图标。 */
    public static void decorateFrame(JFrame f, String title) {
        f.setUndecorated(true);
        wrap(f, title, true, true);
    }

    /** 子窗口：同样无边框，只有关闭按钮。 */
    public static void decorateDialog(JDialog d, String title) {
        d.setUndecorated(true);
        wrap(d, title, false, true);
    }

    private static void wrap(Window win, String title, boolean isFrame, boolean closable) {
        JComponent old = (JComponent) ((javax.swing.RootPaneContainer) win).getContentPane();

        JPanel body = new JPanel(new BorderLayout());
        body.setBackground(old.getBackground() == null ? BAR : old.getBackground());
        body.setBorder(BorderFactory.createLineBorder(LINE, 1));
        body.add(old, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BAR);
        root.add(bar(win, title, isFrame, closable), BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        ((javax.swing.RootPaneContainer) win).setContentPane(root);
    }

    private static JPanel bar(Window win, String title, boolean isFrame, boolean closable) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(BAR);
        bar.setPreferredSize(new Dimension(10, BAR_H));
        bar.setBorder(new EmptyBorder(0, 10, 0, 6));

        java.awt.image.BufferedImage ic = Icons.appIcon(20);
        JPanel left = new JPanel(new BorderLayout(8, 0));
        left.setOpaque(false);
        JLabel icon = new JLabel();
        if (ic != null) icon.setIcon(new javax.swing.ImageIcon(ic));
        icon.setPreferredSize(new Dimension(22, 22));
        JLabel name = new JLabel(title);
        name.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 12));
        name.setForeground(TEXT);
        left.add(icon, BorderLayout.WEST);
        left.add(name, BorderLayout.CENTER);
        bar.add(left, BorderLayout.WEST);

        JPanel rights = new JPanel();
        rights.setOpaque(false);
        rights.setLayout(new BoxLayout(rights, BoxLayout.X_AXIS));
        if (isFrame) {
            rights.add(new WinButton(WinButton.MIN, win, null));
            rights.add(new WinButton(WinButton.MAX, win, null));
        }
        if (closable) rights.add(new WinButton(WinButton.CLOSE, win, null));
        bar.add(rights, BorderLayout.EAST);

        // 拖拽 / 双击最大化（同一个监听器同时挂 press 与 drag）
        MouseAdapter drag = new MouseAdapter() {
            private Point origin;

            @Override
            public void mousePressed(MouseEvent e) {
                origin = e.getPoint();
                if (e.getClickCount() == 2 && isFrame) toggleMax(win);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                origin = null;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (origin == null) return;
                if (win instanceof Frame && ((Frame) win).getExtendedState() == Frame.MAXIMIZED_BOTH) return;
                Point cur = win.getLocation();
                win.setLocation(cur.x + e.getX() - origin.x, cur.y + e.getY() - origin.y);
            }
        };
        bar.addMouseListener(drag);
        bar.addMouseMotionListener(drag);
        for (Component c : new Component[]{left, icon, name}) {
            c.addMouseListener(drag);
            c.addMouseMotionListener(drag);
        }
        icon.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        name.setCursor(new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR));
        return bar;
    }

    private static void toggleMax(Window win) {
        if (!(win instanceof Frame)) return;
        Frame f = (Frame) win;
        f.setExtendedState(f.getExtendedState() == Frame.MAXIMIZED_BOTH
                ? Frame.NORMAL : Frame.MAXIMIZED_BOTH);
    }

    /** 标题栏右上角的三个自绘按钮。 */
    static final class WinButton extends JButton {
        static final int MIN = 0, MAX = 1, CLOSE = 2;
        private final int kind;
        private final Window win;

        WinButton(int kind, Window win, String tip) {
            this.kind = kind;
            this.win = win;
            setPreferredSize(new Dimension(kind == CLOSE ? 42 : 38, 30));
            setMaximumSize(getPreferredSize());
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            if (tip != null) setToolTipText(tip);
            addActionListener(e -> {
                if (kind == CLOSE) {
                    if (win instanceof JFrame && ((JFrame) win).getDefaultCloseOperation() == JFrame.EXIT_ON_CLOSE) {
                        System.exit(0);
                    }
                    win.dispatchEvent(new java.awt.event.WindowEvent(win, java.awt.event.WindowEvent.WINDOW_CLOSING));
                } else if (kind == MIN) {
                    win.setVisible(false);
                    if (win instanceof Frame) ((Frame) win).setState(Frame.ICONIFIED);
                } else {
                    toggleMax(win);
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean hot = getModel().isRollover();
            if (hot) {
                g2.setColor(kind == CLOSE ? CLOSE_HI : BAR_HI);
                g2.fill(new RoundRectangle2D.Float(1, 3, getWidth() - 2, getHeight() - 6, 8, 8));
            }
            g2.setColor(kind == CLOSE && hot ? Color.WHITE : TEXT_DIM);
            g2.setStroke(new BasicStroke(1.4f));
            int cx = getWidth() / 2, cy = getHeight() / 2;
            int s = 5;
            if (kind == MIN) {
                g2.drawLine(cx - s, cy + 1, cx + s, cy + 1);
            } else if (kind == MAX) {
                boolean maxed = win instanceof Frame && ((Frame) win).getExtendedState() == Frame.MAXIMIZED_BOTH;
                if (maxed) {
                    g2.drawRect(cx - s, cy - s + 2, s + 3, s + 3);
                    g2.drawLine(cx - s + 3, cy - s, cx - s + 3, cy - s + 3);
                    g2.drawLine(cx - s + 3, cy - s, cx + s, cy - s);
                } else {
                    g2.drawRect(cx - s, cy - s, s * 2, s * 2);
                }
            } else {
                g2.drawLine(cx - s, cy - s, cx + s, cy + s);
                g2.drawLine(cx - s, cy + s, cx + s, cy - s);
            }
            g2.dispose();
        }
    }

    // ---------------- 深色提示框（替代 JOptionPane 的白底白框） -------------

    /** 深色确认框；返回 true = 用户点了第一个按钮。 */
    public static boolean confirm(Window owner, String title, String message, String yes, String no) {
        return ask(owner, title, message, new String[]{yes, no}) == 0;
    }

    /** 深色消息框。 */
    public static void info(Window owner, String title, String message) {
        ask(owner, title, message, new String[]{"知道了"});
    }

    /** 通用：返回被点按钮的下标。 */
    public static int ask(Window owner, String title, String message, String[] options) {
        final int[] result = {-1};
        JDialog d = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);
        decorateDialog(d, title);
        JPanel p = new JPanel();
        p.setBackground(new Color(0x151B24));
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(18, 20, 18, 20));

        JLabel body = new JLabel(html(message));
        body.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        p.add(body);
        p.add(Box.createVerticalStrut(16));

        JPanel row = new JPanel(new java.awt.GridLayout(1, options.length, 8, 0));
        row.setOpaque(false);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            JButton b = flat(options[i]);
            b.addActionListener(e -> {
                result[0] = idx;
                d.dispose();
            });
            row.add(b);
        }
        p.add(row);
        d.setContentPane(p);
        d.pack();
        int needH = p.getPreferredSize().height + BAR_H + 2;
        d.setSize(470, Math.max(needH, d.getHeight()));
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
        return result[0];
    }

    private static String html(String raw) {
        String esc = raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><body style='width:380px;color:#C6D2E2'>"
                + esc.replace("\n", "<br>") + "</body></html>";
    }

    private static JButton flat(String text) {
        JButton b = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getModel().isRollover() ? new Color(0x2C3A4C) : new Color(0x232C39));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 9, 9));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setForeground(TEXT);
        b.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setPreferredSize(new Dimension(120, 32));
        b.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }
}
