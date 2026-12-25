package com.mythicpowers.fx;

import java.util.Random;

/**
 * The look from before 2.8.0 for what abilities show since then (2.12.0): the same pictures as LightArt's, put together from flat panels
 * of light with hard edges. Bars, diamonds, wedges and rings of pieces, nothing soft and nothing painted, so that they belong to the
 * panels, sparks and pillars around them. Every picture has the size and the middle of LightArt's: an ability doesn't have to know which of
 * the two it shows (LightFont).
 * <p>
 * x goes from -1 to 1 over a picture, y downwards from -1 to 1 (in the figures, which are twice as tall as wide, from -2 to 2). Angles start
 * on the right and go clockwise.
 */
final class PanelArt {

    private PanelArt() {}

    private static final double TAU = Math.PI * 2;

    /** A picture that panels are laid on, one over the other. */
    static final class Pane implements LightArt.Ink {
        private static final int FINE = 4;
        private final int w;
        private final int h;
        private final double tall;
        private final float[] alpha;
        private final float[] grey;

        Pane(int w, int h) {
            this.w = w;
            this.h = h;
            tall = h > w * 1.5 ? 2 : 1;
            alpha = new float[w * h];
            grey = new float[w * h];
        }

        @Override
        public void at(double x, double y, double[] out) {
            int i = Math.min(h - 1, (int) ((y + 1) / 2 * h)) * w + Math.min(w - 1, (int) ((x + 1) / 2 * w));
            out[0] = alpha[i];
            out[1] = grey[i];
        }

        /** One panel: how much of it there is, how bright it is, and its corners, one after the other around it (x, y, x, y ...; without a dent). */
        Pane panel(double a, double g, double... c) {
            int n = c.length / 2;
            double left = 9, right = -9, top = 9, low = -9, area = 0;
            for (int i = 0; i < n; i++) {
                double x = c[2 * i], y = c[2 * i + 1], x2 = c[(2 * i + 2) % c.length], y2 = c[(2 * i + 3) % c.length];
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                low = Math.max(low, y);
                area += x * y2 - x2 * y;
            }
            double way = area < 0 ? -1 : 1;
            int x0 = Math.max(0, (int) Math.floor((left + 1) / 2 * w)), x1 = Math.min(w - 1, (int) Math.floor((right + 1) / 2 * w));
            int y0 = Math.max(0, (int) Math.floor((top / tall + 1) / 2 * h)), y1 = Math.min(h - 1, (int) Math.floor((low / tall + 1) / 2 * h));
            for (int py = y0; py <= y1; py++) {
                for (int px = x0; px <= x1; px++) {
                    int in = 0;
                    for (int s = 0; s < FINE * FINE; s++) {
                        double x = (px + (s % FINE + 0.5) / FINE) / w * 2 - 1, y = ((py + (s / FINE + 0.5) / FINE) / h * 2 - 1) * tall;
                        boolean inside = true;
                        for (int i = 0; i < n && inside; i++) {
                            int j = (2 * i + 2) % c.length;
                            inside = way * ((c[j] - c[2 * i]) * (y - c[2 * i + 1]) - (c[j + 1] - c[2 * i + 1]) * (x - c[2 * i])) >= 0;
                        }
                        if (inside) in++;
                    }
                    if (in == 0) continue;
                    int at = py * w + px;
                    float now = (float) (a * in / (FINE * FINE)), under = alpha[at] * (1 - now), all = now + under;
                    grey[at] = ((float) g * now + grey[at] * under) / all;
                    alpha[at] = all;
                }
            }
            return this;
        }

        /** A bar from one point to another. */
        Pane bar(double a, double g, double x1, double y1, double x2, double y2, double wide) {
            return bar(a, g, x1, y1, x2, y2, wide, wide);
        }

        /** The same, but it gets thinner (or wider) on its way. */
        Pane bar(double a, double g, double x1, double y1, double x2, double y2, double wide, double end) {
            double dx = x2 - x1, dy = y2 - y1, long_ = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy)), nx = -dy / long_ / 2, ny = dx / long_ / 2;
            return panel(a, g, x1 + nx * wide, y1 + ny * wide, x2 + nx * end, y2 + ny * end, x2 - nx * end, y2 - ny * end, x1 - nx * wide, y1 - ny * wide);
        }

        /** A shape that is pointed at both ends and widest at `belly` of its length (0 to 1): a ray, a feather, a flame. */
        Pane kite(double a, double g, double x1, double y1, double x2, double y2, double wide, double belly) {
            double dx = x2 - x1, dy = y2 - y1, long_ = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy)), nx = -dy / long_ * wide / 2, ny = dx / long_ * wide / 2, mx = x1 + dx * belly, my = y1 + dy * belly;
            return panel(a, g, x1, y1, mx + nx, my + ny, x2, y2, mx - nx, my - ny);
        }

        /** A diamond, rx wide and ry tall to each side. */
        Pane gem(double a, double g, double x, double y, double rx, double ry) {
            return panel(a, g, x, y - ry, x + rx, y, x, y + ry, x - rx, y);
        }

        /** A square (from its middle to its corners: r), turned by an angle. */
        Pane square(double a, double g, double x, double y, double r, double turn) {
            return disc(a, g, x, y, r, 4, turn + TAU / 8);
        }

        /** A full shape with n equal sides. */
        Pane disc(double a, double g, double x, double y, double r, int n, double turn) {
            double[] c = new double[2 * n];
            for (int i = 0; i < n; i++) {
                c[2 * i] = x + r * cos(turn + i * TAU / n);
                c[2 * i + 1] = y + r * sin(turn + i * TAU / n);
            }
            return panel(a, g, c);
        }

        /** Two squares over each other: a star with eight points. */
        Pane star(double a, double g, double r, double turn) {
            return square(a, g, 0, 0, r, turn).square(a, g, 0, 0, r, turn + TAU / 8);
        }

        /** A ring of n pieces, with gaps between them (share: how much of the ring there is). */
        Pane ring(double a, double g, double r, int n, double share, double wide, double turn) {
            return arc(a, g, r, turn, turn + TAU, n, share, wide);
        }

        /** A part of a ring, from one angle to another. */
        Pane arc(double a, double g, double r, double from, double to, int n, double share, double wide) {
            double step = (to - from) / n;
            for (int i = 0; i < n; i++) {
                double m = from + (i + 0.5) * step, b = m - step * share / 2, e = m + step * share / 2, in = r - wide / 2, out = r + wide / 2;
                panel(a, g, in * cos(b), in * sin(b), out * cos(b), out * sin(b), out * cos(e), out * sin(e), in * cos(e), in * sin(e));
            }
            return this;
        }

        /** n rays that point away from the middle, wide where they begin and pointed at their end; one half of each is a little darker. */
        Pane rays(double a, double g, double from, double to, int n, double wide, double turn) {
            for (int i = 0; i < n; i++) {
                double m = turn + i * TAU / n, c = cos(m), s = sin(m), nx = -s * wide / 2, ny = c * wide / 2;
                panel(a, g, from * c, from * s, from * c + nx, from * s + ny, to * c, to * s);
                panel(a, g * 0.74, from * c, from * s, from * c - nx, from * s - ny, to * c, to * s);
            }
            return this;
        }

        /** n diamonds in a circle, with one corner to the middle. */
        Pane gems(double a, double g, double r, int n, double size, double turn) {
            for (int i = 0; i < n; i++) disc(a, g, r * cos(turn + i * TAU / n), r * sin(turn + i * TAU / n), size, 4, turn + i * TAU / n);
            return this;
        }
    }

    private static double sin(double a) { return StrictMath.sin(a); }

    private static double cos(double a) { return StrictMath.cos(a); }

    // ------------------------------------------------------------------ what LightArt.glows has

    static LightArt.Sheet glows() {
        LightArt.Sheet s = new LightArt.Sheet(127, 127, 6, 3);
        // GLOW: a coin of light, for a sign that is on it
        s.add(pane().disc(0.24, 1, 0, 0, 0.93, 20, 0).ring(0.95, 1, 0.95, 20, 0.72, 0.07, 0));
        // FLARE: a glint: four long points and four short ones
        s.add(pane().rays(0.8, 1, 0, 0.6, 4, 0.2, TAU / 8).rays(0.95, 1, 0, 0.98, 4, 0.17, 0).square(1, 1, 0, 0, 0.17, 0));
        // ORB, SHINE
        s.add(pane().disc(0.75, 0.75, 0, 0, 0.8, 20, 0).ring(1, 1, 0.8, 20, 0.8, 0.1, 0));
        s.add(pane().square(1, 1, 0, 0, 0.36, TAU / 8));
        // BLAST 1 to 4: a star that bursts into pieces
        s.add(pane().star(0.95, 1, 0.46, 0.2).gems(1, 1, 0.66, 8, 0.13, 0.2));
        s.add(pane().star(0.6, 0.8, 0.68, 0.35).star(0.95, 1, 0.4, 0.35).gems(1, 0.9, 0.86, 10, 0.12, 0.1));
        Pane pieces = pane(), last = pane();
        for (int i = 0; i < 13; i++) {
            double a = i * TAU / 13 + 0.3 * (chance(i, 1) - 0.5), r = 0.56 + 0.28 * chance(i, 2);
            pieces.square(0.85, 0.72 + 0.28 * chance(i, 3), r * cos(a), r * sin(a), 0.13 + 0.09 * chance(i, 4), i);
            double b = a + 0.2, q = 0.72 + 0.2 * chance(i, 5);
            last.square(0.7, 0.62 + 0.3 * chance(i, 6), q * cos(b), q * sin(b), 0.07 + 0.05 * chance(i, 7), i * 1.7);
        }
        s.add(pieces.gems(1, 1, 0.3, 7, 0.14, 0.4));
        s.add(last.gems(0.7, 0.8, 0.45, 6, 0.07, 1));
        // PUFF: see-through squares, one over the other
        s.add(pane().square(0.5, 0.8, 0.02, 0.04, 0.62, 0.2).square(0.42, 0.9, -0.36, -0.12, 0.46, 0.9).square(0.42, 0.7, 0.4, 0.2, 0.44, 0.5).square(0.42, 1, 0.18, -0.4, 0.42, 1.2)
                .square(0.42, 0.75, -0.22, 0.45, 0.4, 0.3));
        // SPLASH: what flies off a hit
        s.add(splash(pane()));
        // SPLAT: something wet that hit the ground
        Pane splat = pane();
        for (int i = 0; i < 11; i++) {
            double b = i * TAU / 11 + 0.3 * (chance(i, 11) - 0.5), r = 0.56 + 0.26 * chance(i, 12) + (i % 3 == 0 ? 0.1 : 0), wide = 0.26 + 0.12 * chance(i, 13);
            splat.kite(1, 0.8, 0, 0, r * cos(b), r * sin(b), wide, 0.55);
            if (i % 2 == 0) splat.square(1, 0.9, (r + 0.12) * cos(b + 0.05), (r + 0.12) * sin(b + 0.05), 0.035 + 0.04 * chance(i, 14), b);
        }
        splat.disc(1, 0.9, 0.02, 0.01, 0.4, 9, 0.2).disc(1, 1, -0.05, -0.06, 0.22, 7, 0.5);
        s.add(splat);
        // HALO, DISC
        s.add(pane().ring(0.95, 1, 0.62, 18, 0.74, 0.14, 0));
        s.add(pane().disc(1, 1, 0, 0, 0.88, 28, 0));
        // SHELL: a bubble: a ring of pieces, almost nothing inside, and a light on it
        s.add(pane().disc(0.13, 1, 0, 0, 0.93, 32, 0).ring(1, 1, 0.945, 32, 0.8, 0.055, 0).arc(0.85, 1, 0.76, 3.5, 4.5, 4, 0.8, 0.075).arc(0.85, 1, 0.76, 4.65, 4.85, 1, 0.8, 0.075)
                .arc(0.45, 1, 0.8, 0.4, 1.3, 4, 0.7, 0.04));
        // SKULL
        s.add(pixels(0.9, "..#######..", ".#########.", "###########", "###########", "#...###...#", "#...###...#", "##.##.##.##", "#####.#####", ".#########.", "..#.#.#.#..", "..#######..", "..#.#.#.#.."));
        // EYE: two lids, and a slit in a diamond
        Pane eye = pane().gem(0.85, 0.75, 0, 0, 0.42, 0.42).gem(1, 1, 0, 0, 0.27, 0.36).gem(1, 0.04, 0, 0, 0.075, 0.33);
        for (int lid = 0; lid < 2; lid++) {
            double up = lid == 0 ? -1 : 1, x = -0.94, y = 0;
            for (int i = 1; i <= 8; i++) {
                double nx = -0.94 + 1.88 * i / 8, ny = up * 0.52 * (1 - nx * nx / 0.8836);
                eye.bar(1, 1, x + (nx - x) * 0.08, y + (ny - y) * 0.08, nx - (nx - x) * 0.08, ny - (ny - y) * 0.08, 0.09);
                x = nx;
                y = ny;
            }
        }
        s.add(eye);
        // TARGET: somebody is marked
        Pane target = pane().gem(1, 1, 0, 0, 0.1, 0.1);
        for (int i = 0; i < 4; i++) {
            double a = i * TAU / 4;
            target.arc(1, 1, 0.68, a + 0.3, a + TAU / 4 - 0.3, 4, 0.82, 0.09).bar(1, 0.9, 0.4 * cos(a), 0.4 * sin(a), 0.96 * cos(a), 0.96 * sin(a), 0.03, 0.17);
        }
        s.add(target);
        // RIFT: space torn open
        s.add(torn(pane(), 0.32, 1, 0.07));
        return s;
    }

    private static Pane pane() {
        return new Pane(127, 127);
    }

    private static Pane splash(Pane p) {
        for (int i = 0; i < 12; i++) {
            double a = i * TAU / 12 + 0.2 * chance(i, 21), r = i % 2 == 0 ? 0.92 : 0.62 + 0.1 * chance(i, 22);
            p.kite(0.95, i % 2 == 0 ? 1 : 0.8, 0.12 * cos(a), 0.12 * sin(a), r * cos(a), r * sin(a), 0.1, 0.3);
        }
        return p.square(1, 1, 0, 0, 0.2, 0.3);
    }

    /** A drawing made of squares: every # is one. */
    private static Pane pixels(double size, String... rows) {
        Pane p = pane();
        double cell = 2 * size / Math.max(rows.length, rows[0].length());
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                if (rows[y].charAt(x) != '#') continue;
                double cx = (x - (rows[y].length() - 1) / 2.0) * cell, cy = (y - (rows.length - 1) / 2.0) * cell, r = cell * 0.47;
                p.panel(1, y < 2 ? 1 : 1 - 0.03 * y, cx - r, cy - r, cx + r, cy - r, cx + r, cy + r, cx - r, cy + r);
            }
        }
        return p;
    }

    /** A wound in the air: nothing in it, bright pieces along its edges. wide: half as wide as it is in its middle; tall: how far it goes up and down. */
    private static Pane torn(Pane p, double wide, double tall, double edge) {
        int n = 9;
        double[][] left = new double[n + 1][], right = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double v = 2.0 * i / n - 1, w = wide * Math.pow(Math.max(0, 1 - v * v), 0.7), jag = i == 0 || i == n ? 0 : (i % 2 == 0 ? 1 : -1) * wide * 0.24;
            left[i] = new double[]{-w + jag, v * tall * 0.97};
            right[i] = new double[]{w + jag, v * tall * 0.97};
        }
        for (int i = 0; i < n; i++) p.panel(0.97, 0.05, left[i][0], left[i][1], right[i][0], right[i][1], right[i + 1][0], right[i + 1][1], left[i + 1][0], left[i + 1][1]);
        for (int i = 0; i < n; i++) {
            p.bar(1, 1, left[i][0], left[i][1], left[i + 1][0], left[i + 1][1], edge);
            p.bar(1, 0.85, right[i][0], right[i][1], right[i + 1][0], right[i + 1][1], edge);
        }
        return p;
    }

    /** A number from 0 to 1 that is the same every time. */
    private static double chance(int i, int seed) {
        return new Random(i * 7919L + seed * 104729L).nextDouble();
    }

    // ------------------------------------------------------------------ what LightArt.rings has

    static LightArt.Sheet rings() {
        LightArt.Sheet s = new LightArt.Sheet(255, 255, 4, 4);
        // RING
        s.add(big().ring(1, 1, 0.9, 40, 0.78, 0.055, 0).ring(0.7, 1, 0.82, 40, 0.3, 0.025, 0));
        // WAVE: a shock wave: thick pieces, and what is left of it behind them
        s.add(big().ring(1, 1, 0.9, 26, 0.8, 0.105, 0).ring(0.55, 1, 0.78, 26, 0.42, 0.05, 0));
        // ARCS: a ring that turns: long and short arcs
        double[][] arcs = {{0.92, 0.0, 0.3, 0.056, 11}, {0.92, 0.36, 0.62, 0.056, 10}, {0.92, 0.7, 0.94, 0.056, 9}, {0.8, 0.12, 0.5, 0.03, 14}, {0.8, 0.6, 0.88, 0.03, 10}, {0.72, 0.3, 0.42, 0.045, 4}, {0.72, 0.8, 0.95, 0.045, 5}};
        Pane arc = big();
        for (double[] c : arcs) arc.arc(c[0] > 0.9 ? 1 : 0.8, 1, c[0], c[1] * TAU + TAU / 2, c[2] * TAU + TAU / 2, (int) c[4], 0.84, c[3]);
        s.add(arc);
        // POOL: light on the ground: a star of two squares in a ring
        s.add(big().star(0.26, 1, 0.86, 0).ring(0.85, 1, 0.92, 32, 0.66, 0.04, 0));
        // STAR5 and STAR7
        s.add(lines(big(), 5, 2, 0.93, 0.04, 0.07));
        s.add(lines(big(), 7, 3, 0.93, 0.032, 0.06));
        // CRACKS: the ground breaks open
        Pane cracks = big();
        for (int i = 0; i < 9; i++) {
            double a = i * TAU / 9 + 0.35 * (chance(i, 31) - 0.5), px = 0, py = 0, len = 0.66 + 0.32 * chance(i, 32), side = i % 2 == 0 ? 1 : -1;
            for (int k = 1; k <= 5; k++) {
                // from one side of its way to the other, like a crack in a stone
                double r = len * k / 5, off = k == 5 ? 0 : side * (k % 2 == 0 ? -1 : 1) * (0.035 + 0.03 * chance(i * 9 + k, 33)), nx = r * cos(a) - off * sin(a), ny = r * sin(a) + off * cos(a), wide = 0.07 * (1.2 - k / 5.0);
                cracks.bar(1, k % 2 == 0 ? 1 : 0.85, px, py, nx, ny, wide + 0.012, k == 5 ? 0 : wide);
                if (k == 2 || k == 4) {
                    double b = a + (k % 4 == 0 ? -side : side) * 0.75, far = 0.2 - 0.02 * k;
                    cracks.bar(1, 0.85, nx, ny, nx + far * cos(b), ny + far * sin(b), 0.032, 0);
                }
                px = nx;
                py = ny;
            }
        }
        s.add(cracks.disc(1, 1, 0, 0, 0.075, 6, 0.3));
        // WHIRL: everything turns around the middle and falls in
        Pane whirl = big();
        for (int arm = 0; arm < 6; arm++) {
            double r = 0.97, a = arm * TAU / 6;
            for (int k = 0; k < 10; k++) {
                double r2 = r * 0.8, a2 = a - 0.46, x = r * cos(a), y = r * sin(a), x2 = r2 * cos(a2), y2 = r2 * sin(a2);
                whirl.bar(0.55 + 0.05 * k, 0.72 + 0.03 * k, x + (x2 - x) * 0.1, y + (y2 - y) * 0.1, x2 - (x2 - x) * 0.1, y2 - (y2 - y) * 0.1, 0.13 * r, 0.12 * r2 + 0.01);
                r = r2;
                a = a2;
            }
        }
        s.add(whirl);
        // CUT: the edge of a blade that flies towards the top of the picture, and twice what is left of it behind it
        Pane cut = big();
        for (int echo = 2; echo >= 0; echo--) {
            int n = 15;
            for (int i = 0; i < n; i++) {
                double shrink = 1 - 0.16 * echo, a = (2.0 * (i + 0.06) / n - 1) * 0.99 * shrink, b = (2.0 * (i + 0.94) / n - 1) * 0.99 * shrink, back = echo * 0.24;
                double ta = 0.2 * Math.pow(Math.max(0, 1 - Math.abs(a * a * a) / Math.pow(shrink, 3)), 0.7) * (1 - 0.35 * echo), tb = 0.2 * Math.pow(Math.max(0, 1 - Math.abs(b * b * b) / Math.pow(shrink, 3)), 0.7) * (1 - 0.35 * echo);
                double ya = -0.86 + 0.9 * a * a + back, yb = -0.86 + 0.9 * b * b + back;
                cut.panel(echo == 0 ? 1 : 0.6 - 0.2 * echo + 0.05, 1, a, ya, b, yb, b, yb + tb, a, ya + ta);
            }
        }
        s.add(cut);
        // FAN: what is breathed or blown out of the bottom of the picture
        Pane fan = big();
        for (int i = -2; i <= 2; i++) {
            double a = -TAU / 4 + i * 0.2, far = 1.92 - 0.1 * Math.abs(i);
            fan.bar(0.5, i % 2 == 0 ? 1 : 0.8, 0.06 * cos(a), 1 + 0.06 * sin(a), far * cos(a), 1 + far * sin(a), 0.03, 0.34);
            for (int k = 0; k < 4; k++) {
                double r = 0.55 + 0.4 * k + 0.1 * Math.abs(i % 2), size = 0.05 + 0.035 * k;
                fan.square(0.95, 1, r * cos(a), 1 + r * sin(a), size, a + TAU / 8);
            }
        }
        s.add(fan);
        // SAW: blades that turn around a middle
        Pane saw = big().ring(1, 0.85, 0.27, 12, 0.82, 0.07, 0);
        for (int i = 0; i < 6; i++) {
            double a = i * TAU / 6;
            saw.panel(1, 1, 0.32 * cos(a), 0.32 * sin(a), 0.62 * cos(a + 0.06), 0.62 * sin(a + 0.06), 0.97 * cos(a + 0.5), 0.97 * sin(a + 0.5), 0.6 * cos(a + 0.5), 0.6 * sin(a + 0.5));
            saw.panel(0.7, 0.75, 0.32 * cos(a), 0.32 * sin(a), 0.6 * cos(a + 0.5), 0.6 * sin(a + 0.5), 0.34 * cos(a + 0.75), 0.34 * sin(a + 0.75));
        }
        s.add(saw);
        // WING 1 and 2: the right one, and the left one (it grows out of the side of the picture)
        for (int left = 0; left < 2; left++) {
            double way = left == 0 ? 1 : -1;
            Pane wing = big();
            for (int row = 0; row < 2; row++) {
                int n = 9 - 2 * row;
                for (int i = 0; i < n; i++) {
                    // from the arm of the wing, which goes up and out, down and to the side
                    double t = (i + 0.5) / n, turn = 1.62 - 1.42 * t * t, far = (0.96 - 0.38 * row) * (0.62 + 0.38 * sin(t * 2.6 + 0.25));
                    double x = armX(t), y = armY(t), x2 = x + far * cos(turn) / 0.7, y2 = y + far * sin(turn) / 1.16;
                    wing.kite(0.92, row == 1 ? 1 : i % 2 == 0 ? 0.82 : 0.68, way * x, y, way * Math.min(0.99, x2), Math.min(0.99, y2), 0.17, 0.66);
                }
            }
            for (int i = 0; i < 6; i++) wing.bar(1, 1, way * armX(i / 6.0), armY(i / 6.0), way * armX((i + 0.9) / 6), armY((i + 0.9) / 6), 0.12 - 0.012 * i);
            s.add(wing);
        }
        return s;
    }

    private static Pane big() {
        return new Pane(255, 255);
    }

    /** The arm of a wing, from the shoulder (0) to its end (1). */
    private static double armX(double t) { return (0.03 + 0.86 * t) / 0.7 - 1; }

    private static double armY(double t) { return (0.14 - 0.95 * sin(t * 2.1) * (0.8 - 0.12 * t)) / 1.16; }

    /** A star that is drawn in one go, with a diamond on every point. */
    private static Pane lines(Pane p, int points, int skip, double r, double wide, double gem) {
        for (int i = 0; i < points; i++) {
            double a = i * TAU / points - TAU / 4, b = a + skip * TAU / points;
            p.bar(0.95, 0.9, r * cos(a), r * sin(a), r * cos(b), r * sin(b), wide);
        }
        return p.gems(1, 1, r, points, gem, -TAU / 4);
    }

    // ------------------------------------------------------------------ what LightArt.figures has: y goes from -2 to 2

    static LightArt.Sheet figures() {
        LightArt.Sheet s = new LightArt.Sheet(127, 254, 3, 3);
        // WRAITH: a hood with nothing in it but two eyes, and rags
        Pane w = figure();
        double[][] rags = {{-0.52, 1.35}, {-0.27, 1.85}, {0.0, 1.5}, {0.27, 1.92}, {0.52, 1.3}};
        for (int i = 0; i < rags.length; i++) w.panel(0.85, i % 2 == 0 ? 0.6 : 0.72, rags[i][0] - 0.14, 0.2, rags[i][0] + 0.14, 0.2, rags[i][0] + 0.05, rags[i][1], rags[i][0] - 0.05, rags[i][1]);
        w.panel(0.9, 0.7, -0.34, -1.0, 0.34, -1.0, 0.64, 0.25, -0.64, 0.25);
        for (int side = -1; side <= 1; side += 2) w.panel(0.92, 0.85, side * 0.3, -1.02, side * 0.62, -0.75, side * 0.92, 0.1, side * 0.72, 0.2, side * 0.4, -0.45);
        w.panel(0.95, 0.9, -0.44, -1.0, -0.34, -1.62, 0, -1.94, 0.34, -1.62, 0.44, -1.0).panel(1, 0.04, -0.27, -1.05, -0.21, -1.5, 0, -1.68, 0.21, -1.5, 0.27, -1.05);
        s.add(w.gem(1, 1, -0.105, -1.34, 0.07, 0.07).gem(1, 1, 0.105, -1.34, 0.07, 0.07));
        // PERSON: somebody who was there a moment ago: a head, a body, two arms and two legs
        Pane p = figure();
        double[][] parts = {{-0.385, -1.8, 0.385, -1.04}, {-0.385, -1.01, 0.385, 0.14}, {-0.76, -1.01, -0.415, 0.14}, {0.415, -1.01, 0.76, 0.14}, {-0.385, 0.17, -0.015, 1.32}, {0.015, 0.17, 0.385, 1.32}};
        for (double[] b : parts) p.panel(0.72, 1, b[0], b[1], b[2], b[1], b[2], b[3], b[0], b[3]);
        s.add(p);
        // CLAWS: three long cuts through the air
        Pane c = figure();
        for (int i = -1; i <= 1; i++) {
            double x = 0, y = 0;
            int n = 6;
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n, nx = 0.55 * i + 0.62 * (t - 0.5) * (t - 0.5) * 2 - 0.2, ny = -1.9 + 0.16 * Math.abs(i) + t * (3.8 - 0.32 * Math.abs(i));
                if (k > 0) c.bar(1, 1, x, y, nx, ny, 0.3 * Math.pow(sin(Math.PI * (k - 1) / n), 0.8), 0.3 * Math.pow(Math.max(0, sin(Math.PI * k / n)), 0.8));
                x = nx;
                y = ny;
            }
        }
        s.add(c);
        // SPIKES: they shoot out of the ground, light on one side
        Pane k = figure();
        double[][] all = {{0.74, 0.2, 0.17, 0.42}, {-0.7, -0.24, 0.18, 0.36}, {0.44, 0.3, 0.25, 0.74}, {-0.42, -0.28, 0.24, 0.66}, {0.0, 0.0, 0.3, 1.0}};
        for (double[] q : all) {
            double top = 2 - 3.94 * q[3], tip = q[0] + q[1] * 0.55, mid = q[0] - 0.15 * q[2];
            k.panel(0.97, 1, q[0] - q[2], 2, mid, 2, tip, top).panel(0.97, 0.62, mid, 2, q[0] + q[2], 2, tip, top);
        }
        s.add(k);
        // HAND: something reaches up out of the ground
        Pane h = figure().bar(1, 0.7, 0.03, 2, 0, 0.6, 0.34).disc(1, 0.8, 0, 0.35, 0.42, 6, 0);
        double[][] f = {{-0.3, 0.3, -0.72, -0.1, -0.62, -0.7}, {-0.24, 0.05, -0.42, -0.75, -0.2, -1.5}, {-0.02, 0, -0.06, -0.95, 0.16, -1.85}, {0.18, 0.04, 0.3, -0.8, 0.44, -1.5}, {0.32, 0.2, 0.6, -0.35, 0.72, -0.95}};
        for (double[] q : f) h.bar(1, 0.85, q[0], q[1], q[2], q[3], 0.2, 0.17).bar(1, 1, q[2], q[3], q[4], q[5], 0.17, 0.05);
        s.add(h);
        // FUNNEL 1 and 2: a whirlwind, wide at its top
        for (int two = 0; two < 2; two++) {
            Pane x = figure();
            for (int i = 0; i < 11; i++) {
                double v = (i + 0.5) / 11, wide = 0.12 + 0.8 * Math.pow(1 - v, 1.35), y = -1.95 + 3.9 * v, tip = (i + two) % 2 == 0 ? 0.07 : -0.07, sway = 0.07 * sin(v * 7 + two * 1.6);
                x.bar(0.55, 0.75, sway - wide, y + tip, sway + wide, y - tip, 0.24);
                double at = sway + wide * (((i * 5 + two * 3) % 7) / 3.5 - 0.86) * 0.62;
                x.bar(0.95, 1, at - wide * 0.3, y + tip * 0.4, at + wide * 0.3, y - tip * 0.4, 0.11);
            }
            s.add(x);
        }
        // CROWN 1 and 2: a fire on the ground, it flickers between the two
        for (int two = 0; two < 2; two++) {
            Pane x = figure();
            double[][] tongues = {{-0.66, 0.55, 0.42}, {0.64, 0.62, 0.44}, {-0.34, 0.82, 0.52}, {0.36, 0.9, 0.52}, {0.0, 1.0, 0.6}};
            for (int i = 0; i < tongues.length; i++) flame(x, tongues[i][0], tongues[i][1] * (two == i % 2 ? 1 : 0.84), tongues[i][2], (two == 0 ? 1 : -1) * (i % 2 == 0 ? 0.2 : -0.16), 0.95, i == 4 ? 0.8 : 0.6 + 0.05 * i);
            flame(x, -0.3, two == 0 ? 0.42 : 0.52, 0.3, 0.1, 1, 1);
            flame(x, 0.32, two == 0 ? 0.55 : 0.42, 0.3, -0.1, 1, 1);
            flame(x, 0.01, two == 0 ? 0.6 : 0.68, 0.36, two == 0 ? 0.12 : -0.12, 1, 1);
            // sparks that fly off it
            for (int i = 0; i < 4; i++) {
                double size = 0.045 + 0.04 * chance(i, 45 + two);
                x.gem(1, 0.95, -0.6 + 0.4 * i + 0.2 * chance(i, 46 + two), -1.85 + 1.0 * chance(i, 47 + two), size, size * 1.5);
            }
            s.add(x);
        }
        return s;
    }

    /** One tongue of a fire that stands on the ground at x: tall goes from 0 to 1, bend is how far its tip leans. */
    private static void flame(Pane p, double x, double tall, double wide, double bend, double a, double g) {
        double top = 2 - 3.85 * tall, belly = 2 - 1.1 * tall, neck = 2 - 2.5 * tall, half = wide / 2;
        p.panel(a, g, x - half * 0.55, 2, x + half * 0.55, 2, x + half, belly, x - half, belly);
        p.panel(a, g, x - half, belly, x + half, belly, x + half * 0.5 - bend * 0.35, neck, x - half * 0.5 - bend * 0.35, neck);
        p.panel(a, g, x - half * 0.5 - bend * 0.35, neck, x + half * 0.5 - bend * 0.35, neck, x + bend, top);
    }

    private static Pane figure() {
        return new Pane(127, 254);
    }

    // ------------------------------------------------------------------ what LightArt.bars has: they fill the place of a flat panel

    static LightArt.Sheet bars() {
        LightArt.Sheet s = new LightArt.Sheet(32, 40, 6, 1);
        s.add(strip(0.92, 0.6)).add(strip(1, 0.24));
        // BLADE: light on one side
        s.add(new Pane(32, 40).panel(1, 1, -0.6, 1, -0.6, -0.7, 0, -1, 0, 1).panel(1, 0.6, 0, 1, 0, -1, 0.6, -0.7, 0.6, 1));
        s.add(strip(0.4, 0.95));
        // RAY and its middle: see-through at its sides and bright inside
        s.add(strip(0.42, 0.56).panel(0.62, 1, -0.24, -1.4, 0.24, -1.4, 0.24, 1.4, -0.24, 1.4)).add(strip(1, 0.2));
        return s;
    }

    /** A bar from the bottom to the top of a picture. */
    private static Pane strip(double a, double half) {
        return new Pane(32, 40).panel(a, 1, -half, -1.4, half, -1.4, half, 1.4, -half, 1.4);
    }

    // ------------------------------------------------------------------ the zodiac and what lies on the ground

    /** The twelve signs of the zodiac, from Aries to Pisces, written with bars. */
    static LightArt.Sheet zodiac() {
        LightArt.Sheet s = new LightArt.Sheet(127, 127, 4, 3);
        for (double[][][] sign : LightArt.signsOfTheZodiac()) {
            Pane p = pane();
            for (double[][] path : sign) {
                for (int i = 0; i + 1 < path.length; i++) {
                    double x = path[i][0] * 0.78, y = path[i][1] * 0.78, x2 = path[i + 1][0] * 0.78, y2 = path[i + 1][1] * 0.78, far = Math.max(1e-6, Math.hypot(x2 - x, y2 - y)), ex = (x2 - x) / far * 0.035, ey = (y2 - y) / far * 0.035;
                    p.bar(1, 1, x - ex, y - ey, x2 + ex, y2 + ey, 0.12);
                }
            }
            s.add(p);
        }
        return s;
    }

    /** What lies on the ground (or stands in the air) as big as an ability is: the face of a clock, a grid, ice and sand. */
    static LightArt.Sheet floors() {
        LightArt.Sheet s = new LightArt.Sheet(255, 255, 4, 1);
        // CLOCK: rings, sixty minutes, and twelve hours
        Pane c = big().disc(0.16, 1, 0, 0, 0.95, 48, 0).ring(1, 1, 0.965, 48, 0.86, 0.045, 0).ring(0.9, 1, 0.56, 24, 0.7, 0.025, 0);
        for (int i = 0; i < 60; i++) {
            double a = i * TAU / 60;
            if (i % 5 != 0) c.bar(0.85, 1, 0.87 * cos(a), 0.87 * sin(a), 0.91 * cos(a), 0.91 * sin(a), 0.02);
            else if (i % 15 != 0) c.bar(1, 1, 0.68 * cos(a), 0.68 * sin(a), 0.89 * cos(a), 0.89 * sin(a), 0.055);
            else c.kite(1, 1, 0.6 * cos(a), 0.6 * sin(a), 0.91 * cos(a), 0.91 * sin(a), 0.15, 0.68);
        }
        s.add(c);
        // GRID: a square of fine lines, some of its fields lit, with bright corners
        Pane g = big();
        for (int x = 0; x < 9; x++) {
            for (int y = 0; y < 9; y++) {
                double cx = -0.8 + 0.2 * x, cy = -0.8 + 0.2 * y, on = chance(x * 9 + y, 51);
                if (Math.abs(cx) < 0.95 && Math.abs(cy) < 0.95) g.panel(on > 0.8 ? 0.55 : on > 0.55 ? 0.3 : 0.14, 1, cx - 0.09, cy - 0.09, cx + 0.09, cy - 0.09, cx + 0.09, cy + 0.09, cx - 0.09, cy + 0.09);
            }
        }
        for (int i = 0; i < 4; i++) {
            double a = i * TAU / 4, x = cos(a), y = sin(a);
            // (each side, and one corner: a thick angle)
            for (int k = -4; k <= 4; k++) if (Math.abs(k) < 3) g.bar(0.9, 1, x * 0.94 - y * (0.21 * k - 0.085), y * 0.94 + x * (0.21 * k - 0.085), x * 0.94 - y * (0.21 * k + 0.085), y * 0.94 + x * (0.21 * k + 0.085), 0.03);
            g.bar(1, 1, x * 0.95 - y * 0.6, y * 0.95 + x * 0.6, x * 0.95 - y * 0.985, y * 0.95 + x * 0.985, 0.07).bar(1, 1, x * 0.95 + y * 0.6, y * 0.95 - x * 0.6, x * 0.95 + y * 0.985, y * 0.95 - x * 0.985, 0.07);
        }
        s.add(g);
        // ICE: a plate that is cut like a crystal, with white edges
        Pane ice = big();
        int n = 11;
        double[] out = new double[n], in = new double[n];
        for (int i = 0; i < n; i++) {
            out[i] = 0.86 + 0.1 * chance(i, 61);
            in[i] = 0.38 + 0.2 * chance(i, 62);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double a = i * TAU / n, b = (i + 1) * TAU / n, m = a + TAU / n / 2, q = (i + 0.5) * TAU / n;
            double ix = in[i] * cos(q), iy = in[i] * sin(q), jx = in[j] * cos(q + TAU / n), jy = in[j] * sin(q + TAU / n);
            ice.panel(0.72, 0.5 + 0.35 * chance(i, 63), out[i] * cos(a), out[i] * sin(a), out[j] * cos(b), out[j] * sin(b), ix, iy);
            ice.panel(0.72, 0.42 + 0.35 * chance(i, 64), out[j] * cos(b), out[j] * sin(b), jx, jy, ix, iy);
            ice.panel(0.72, 0.5 + 0.35 * chance(i, 65), 0.04, -0.03, ix, iy, jx, jy);
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double a = i * TAU / n, b = (i + 1) * TAU / n, q = (i + 0.5) * TAU / n, ix = in[i] * cos(q), iy = in[i] * sin(q), jx = in[j] * cos(q + TAU / n), jy = in[j] * sin(q + TAU / n);
            ice.bar(1, 1, out[i] * cos(a), out[i] * sin(a), out[j] * cos(b), out[j] * sin(b), 0.04);
            ice.bar(0.9, 1, ix, iy, out[j] * cos(b), out[j] * sin(b), 0.018).bar(0.9, 1, ix, iy, out[i] * cos(a), out[i] * sin(a), 0.018).bar(0.9, 1, ix, iy, jx, jy, 0.018);
            if (i % 2 == 0) ice.bar(0.9, 1, 0.04, -0.03, ix, iy, 0.018);
        }
        s.add(ice);
        // SAND: ripples that sink into the middle, broken here and there
        Pane sand = big().disc(1, 0.78, 0, 0, 0.97, 30, 0).disc(1, 0.7, 0, 0, 0.6, 24, 0).disc(1, 0.6, 0, 0, 0.34, 18, 0);
        for (int i = 0; i < 9; i++) {
            double r = 0.92 - 0.095 * i, at = i * 1.3;
            for (int k = 0; k < 7 && r > 0.1; k++) {
                double long_ = 0.45 + 0.5 * chance(i * 7 + k, 91), to = at + long_;
                sand.arc(1, 1 - 0.035 * i, r, at, to, 3, 1, 0.03).arc(1, 0.56 - 0.03 * i, r - 0.032, at + 0.03, to - 0.03, 3, 1, 0.026);
                at = to + 0.12 + 0.16 * chance(i * 7 + k, 92);
                if (at > i * 1.3 + TAU - 0.3) break;
            }
        }
        s.add(sand.disc(1, 0.25, 0, 0, 0.1, 8, 0));
        return s;
    }

    // ------------------------------------------------------------------ the wonders of Void and Eclipse

    static LightArt.Sheet wonders() {
        LightArt.Sheet s = new LightArt.Sheet(255, 255, 4, 2);
        // CORONA: rays all around something half as wide as the picture
        Pane corona = big();
        for (int i = 0; i < 24; i++) corona.rays(0.95, i % 2 == 0 ? 1 : 0.8, 0.5, i % 4 == 0 ? 0.98 : i % 2 == 0 ? 0.82 : 0.68, 1, i % 2 == 0 ? 0.14 : 0.1, i * TAU / 24);
        s.add(corona.ring(1, 1, 0.52, 36, 0.8, 0.045, 0));
        // STREAMERS: the long light around an eclipse (its hole is a quarter as wide)
        Pane streamers = big();
        for (int i = 0; i < 16; i++) {
            double a = i * TAU / 16, far = i % 4 == 0 ? 0.98 : i % 2 == 0 ? 0.78 : 0.55;
            streamers.bar(i % 2 == 0 ? 0.6 : 0.45, 1, 0.25 * cos(a), 0.25 * sin(a), far * cos(a), far * sin(a), i % 2 == 0 ? 0.085 : 0.05, 0);
        }
        s.add(streamers.ring(1, 1, 0.26, 28, 0.8, 0.025, 0));
        // ACCRETION: what falls into a black hole: rings of pieces that lean inwards, brightest right before they are gone
        Pane fall = big().ring(1, 1, 0.352, 30, 0.86, 0.05, 0);
        double[][] rings = {{0.46, 22, 0.95, 0.075}, {0.58, 22, 0.8, 0.07}, {0.7, 20, 0.65, 0.06}, {0.82, 18, 0.5, 0.05}, {0.93, 16, 0.38, 0.04}};
        for (double[] q : rings) {
            for (int i = 0; i < q[1]; i++) {
                // (every third one is missing: then they see it turn)
                if (i % 5 == 4) continue;
                double a = i * TAU / q[1] + q[0] * 9, half = TAU / q[1] * 0.4;
                fall.bar(q[2], 1 - 0.3 * (q[0] - 0.4), (q[0] - 0.035) * cos(a - half), (q[0] - 0.035) * sin(a - half), (q[0] + 0.035) * cos(a + half), (q[0] + 0.035) * sin(a + half), q[3]);
            }
        }
        s.add(fall);
        // LENS: light that a black hole bends around itself, and over it what is really behind it
        Pane lens = big().ring(1, 1, 0.5, 44, 0.86, 0.035, 0);
        double[][] arches = {{0.58, 0.32, 0.9, 0.05, 15}, {0.67, 0.55, 0.7, 0.045, 13}, {0.76, 0.85, 0.5, 0.04, 9}};
        for (double[] q : arches) lens.arc(q[2], 1, q[0], TAU / 2 + q[1], TAU - q[1], (int) q[4], 0.8, q[3]);
        s.add(lens.arc(0.7, 1, 0.57, 0.7, TAU / 2 - 0.7, 9, 0.8, 0.035));
        // THROAT: down into something that is hungry
        Pane throat = big().disc(1, 0.2, 0, 0, 0.985, 36, 0).disc(1, 0.13, 0, 0, 0.7, 28, 0).disc(1, 0.07, 0, 0, 0.48, 22, 0).disc(1, 0.02, 0, 0, 0.3, 16, 0);
        double[][] teeth = {{0.31, 0.15, 9, 0.42, 0.4}, {0.49, 0.25, 12, 0.6, 0.15}, {0.71, 0.43, 15, 0.8, 0.5}, {0.98, 0.64, 18, 1, 0}};
        for (double[] row : teeth) {
            for (int i = 0; i < row[2]; i++) {
                double part = TAU / row[2], m = (i + row[4]) * part, half = part * 0.44;
                throat.panel(1, row[3], row[0] * cos(m - half), row[0] * sin(m - half), row[0] * cos(m), row[0] * sin(m), row[1] * cos(m), row[1] * sin(m));
                throat.panel(1, row[3] * 0.62, row[0] * cos(m + half), row[0] * sin(m + half), row[0] * cos(m), row[0] * sin(m), row[1] * cos(m), row[1] * sin(m));
            }
        }
        s.add(throat);
        // SUNWHEEL: rays between rings, and twelve small suns
        Pane wheel = big().disc(0.12, 1, 0, 0, 0.96, 48, 0).ring(1, 1, 0.965, 48, 0.86, 0.035, 0).ring(1, 1, 0.77, 36, 0.8, 0.025, 0).ring(1, 1, 0.33, 20, 0.8, 0.03, 0);
        wheel.gems(1, 1, 0.866, 12, 0.062, TAU / 24);
        for (int i = 0; i < 12; i++) wheel.bar(0.8, 1, 0.8 * cos(i * TAU / 12), 0.8 * sin(i * TAU / 12), 0.93 * cos(i * TAU / 12), 0.93 * sin(i * TAU / 12), 0.022);
        wheel.rays(0.75, 0.8, 0.35, 0.62, 8, 0.12, TAU / 16).rays(1, 1, 0.35, 0.75, 8, 0.19, 0);
        s.add(wheel.star(0.75, 1, 0.25, 0).square(1, 1, 0, 0, 0.1, 0));
        // COSMOS: stars all around whoever is in the middle, where nothing is in their way
        Pane cosmos = big();
        for (int side = 0; side < 4; side++) {
            double a = side * TAU / 4, x = cos(a), y = sin(a);
            for (int k = 0; k < 3; k++) {
                double far = 0.99 - 0.13 * k, near = far - 0.13;
                cosmos.panel(0.85 - 0.22 * k, 0.06 + 0.04 * k, x * far - y * far, y * far + x * far, x * far + y * far, y * far - x * far, x * near + y * near, y * near - x * near, x * near - y * near, y * near + x * near);
            }
        }
        for (int i = 0; i < 120; i++) {
            double x = chance(i, 71) * 1.94 - 0.97, y = chance(i, 72) * 1.94 - 0.97, far = Math.max(Math.abs(x), Math.abs(y)), size = 0.012 + 0.035 * Math.pow(chance(i, 73), 3);
            if (far > 0.5) cosmos.gem(1, 0.75 + 0.25 * chance(i, 74), x, y, size, size);
        }
        s.add(cosmos);
        // TEAR: space is torn open, and behind it there are other stars
        Pane tear = big();
        for (int i = 0; i < 8; i++) {
            double at = -0.7 + i * 0.2, side = i % 2 == 0 ? 1 : -1, from = side * 0.2 * (1 - at * at), mx = from + side * (0.16 + 0.12 * chance(i, 81)), my = at + 0.1 * (chance(i, 82) - 0.5);
            tear.bar(1, 0.9, from, at, mx, my, 0.03, 0.02).bar(1, 0.9, mx, my, mx + side * (0.1 + 0.18 * chance(i, 83)), my + 0.24 * (chance(i, 84) - 0.5), 0.02, 0);
        }
        torn(tear, 0.27, 1, 0.045);
        for (int i = 0; i < 26; i++) {
            double y = chance(i, 85) * 1.6 - 0.8, x = (chance(i, 86) - 0.5) * 0.36 * (1 - y * y), size = 0.012 + 0.026 * chance(i, 87);
            tear.gem(1, 1, x, y, size, size);
        }
        s.add(tear);
        return s;
    }
}
