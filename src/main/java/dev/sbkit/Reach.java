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
