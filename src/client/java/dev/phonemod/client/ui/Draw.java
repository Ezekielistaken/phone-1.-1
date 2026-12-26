package dev.phonemod.client.ui;

import net.minecraft.client.gui.GuiGraphics;

final class Draw {
    private Draw() {}

    static void round(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        gradient(g, x, y, w, h, r, color, color);
    }

    /** Rounded rectangle with a vertical gradient, drawn one row at a time. */
    static void gradient(GuiGraphics g, int x, int y, int w, int h, int r, int top, int bottom) {
        for (int row = 0; row < h; row++) {
            int edge = Math.min(row, h - 1 - row);
            int inset = 0;
            if (edge < r) {
                double d = r - edge - 0.5;
                inset = (int) Math.round(r - Math.sqrt(r * r - d * d));
            }
            g.fill(x + inset, y + row, x + w - inset, y + row + 1,
                    mix(top, bottom, h <= 1 ? 0 : row / (float) (h - 1)));
        }
    }

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 255, cb = (b >>> shift) & 255;
            out |= Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }
}
