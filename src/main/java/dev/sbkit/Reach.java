package dev.sbkit;

/** Pure helpers for the reach sphere. No Minecraft types, so SettingCheck can run them. */
public final class Reach {
    private Reach() {}

    /** "#RRGGBB" or "RRGGBB" as {r, g, b} in 0..1; anything else gives the fallback. */
    public static float[] color(String hex, float[] fallback) {
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (!s.matches("[0-9a-fA-F]{6}")) return fallback;
        int v = Integer.parseInt(s, 16);
        return new float[] {(v >> 16 & 255) / 255f, (v >> 8 & 255) / 255f, (v & 255) / 255f};
    }

    /** Squared distance from a point to the box {x1, y1, z1, x2, y2, z2}; 0 when the point is inside. */
    public static double dist2(double px, double py, double pz, double[] b) {
        double dx = Math.max(Math.max(b[0] - px, 0), px - b[3]);
        double dy = Math.max(Math.max(b[1] - py, 0), py - b[4]);
        double dz = Math.max(Math.max(b[2] - pz, 0), pz - b[5]);
        return dx * dx + dy * dy + dz * dz;
    }

    /** Squared distance from a point to the farthest corner of the box. */
    public static double far2(double px, double py, double pz, double[] b) {
        double dx = Math.max(Math.abs(px - b[0]), Math.abs(px - b[3]));
        double dy = Math.max(Math.abs(py - b[1]), Math.abs(py - b[4]));
        double dz = Math.max(Math.abs(pz - b[2]), Math.abs(pz - b[5]));
        return dx * dx + dy * dy + dz * dz;
    }

    public interface Sink { void cell(double[] rect); }

    /**
     * Cuts a flat rectangle (a box with one zero-size axis) at a sphere and hands every piece inside it to the sink.
     * A rectangle that lies fully inside is one piece. Only the ones on the edge are split, down to {@code minCell},
     * and kept when their middle is inside, so the cut follows the sphere to about that size.
     */
    public static void clip(double[] f, double cx, double cy, double cz, double r, double minCell, Sink out) {
        double r2 = r * r;
        if (dist2(cx, cy, cz, f) > r2) return;
        if (far2(cx, cy, cz, f) <= r2) { out.cell(f); return; }
        int a = -1, b = -1; // the two axes the rectangle spans
        for (int k = 0; k < 3; k++) if (f[k + 3] > f[k]) { if (a < 0) a = k; else if (b < 0) b = k; }
        boolean sa = a >= 0 && f[a + 3] - f[a] > minCell, sb = b >= 0 && f[b + 3] - f[b] > minCell;
        if (!sa && !sb) { // small enough: keep it if its middle is inside
            double mx = (f[0] + f[3]) / 2 - cx, my = (f[1] + f[4]) / 2 - cy, mz = (f[2] + f[5]) / 2 - cz;
            if (mx * mx + my * my + mz * mz <= r2) out.cell(f);
            return;
        }
        for (int i = 0; i < (sa ? 2 : 1); i++) for (int j = 0; j < (sb ? 2 : 1); j++) {
            double[] c = f.clone();
            if (sa) { double m = (f[a] + f[a + 3]) / 2; if (i == 0) c[a + 3] = m; else c[a] = m; }
            if (sb) { double m = (f[b] + f[b + 3]) / 2; if (j == 0) c[b + 3] = m; else c[b] = m; }
            clip(c, cx, cy, cz, r, minCell, out);
        }
    }

    /** The four corners of a flat rectangle in drawing order, as x, y, z each. */
    public static double[] corners(double[] f) {
        if (f[0] == f[3]) return new double[] {f[0], f[1], f[2], f[0], f[4], f[2], f[0], f[4], f[5], f[0], f[1], f[5]};
        if (f[1] == f[4]) return new double[] {f[0], f[1], f[2], f[3], f[1], f[2], f[3], f[1], f[5], f[0], f[1], f[5]};
        return new double[] {f[0], f[1], f[2], f[3], f[1], f[2], f[3], f[4], f[2], f[0], f[4], f[2]};
    }

    /** A sphere of radius r around the origin as quads: 4 vertices of x, y, z per quad, {@code lat * lon} quads. */
    public static float[] sphere(double r, int lat, int lon) {
        float[] out = new float[lat * lon * 4 * 3];
        int n = 0;
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                int[][] corner = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] c : corner) {
                    double theta = Math.PI * c[0] / lat, phi = 2 * Math.PI * c[1] / lon;
                    out[n++] = (float) (r * Math.sin(theta) * Math.cos(phi));
                    out[n++] = (float) (r * Math.cos(theta));
                    out[n++] = (float) (r * Math.sin(theta) * Math.sin(phi));
                }
            }
        }
        return out;
    }
}
