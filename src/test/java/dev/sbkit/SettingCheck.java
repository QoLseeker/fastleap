package dev.sbkit;

import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.Set;

/** Run: javac -cp gson.jar -d out src/main/java/dev/sbkit/Setting.java src/main/java/dev/sbkit/Dungeon.java src/main/java/dev/sbkit/Reach.java src/test/java/dev/sbkit/SettingCheck.java && java -ea -cp out:gson.jar dev.sbkit.SettingCheck */
public final class SettingCheck {
    public static void main(String[] a) {
        var i = new Setting.Int("n", "N", 150, 50, 3000, 50);
        i.set(10_000); assert i.get() == 3000;
        i.set(-5); assert i.get() == 50;
        i.fromJson(new JsonPrimitive(700)); assert i.get() == 700;

        assert i.fromFraction(0) == 50 && i.fromFraction(1) == 3000;
        assert i.fromFraction(-1) == 50 && i.fromFraction(2) == 3000; // out of range is clamped
        assert i.fromFraction(0.5) == 800;                            // 50 + 2950 * 0.25 = 787.5, snapped to step 50

        var c = new Setting.Choice("c", "C", "Archer", List.of("Archer", "Mage", "Off"));
        c.cycle(); assert c.get().equals("Mage");
        c.cycle(); c.cycle(); assert c.get().equals("Archer");
        c.fromJson(new JsonPrimitive("Bogus")); assert c.get().equals("Archer"); // unknown option ignored

        var t = new Setting.Text("t", "T", "Golden Dragon");
        t.fromJson(t.toJson()); assert t.get().equals("Golden Dragon");

        assert Setting.Blocks.id(" Stone ").equals("minecraft:stone");
        assert Setting.Blocks.id("#c:glass_panes").equals("#c:glass_panes") && Setting.Blocks.id("*").equals("*");
        assert Setting.Blocks.id("") == null && Setting.Blocks.id("two words") == null && Setting.Blocks.id("a:b:c") == null;
        var b = new Setting.Blocks("b", "B", List.of());
        b.add("stone"); b.add("minecraft:stone"); b.add("bad id"); b.add("dirt");
        assert b.get().equals(List.of("minecraft:stone", "minecraft:dirt"));      // no duplicates, no junk
        b.remove("minecraft:stone");
        var loaded = new Setting.Blocks("b", "B", List.of("stone"));
        loaded.fromJson(b.toJson()); assert loaded.get().equals(List.of("minecraft:dirt"));

        assert Dungeon.member("[247] Thor5487 (Mage 42)")[1].equals("Mage");
        assert Dungeon.member("[247] Thor5487 (Mage 42)")[0].equals("Thor5487");
        assert Dungeon.member("Ghost") == null;
        assert Dungeon.score("Team Score: 300 (S+)") == 300 && Dungeon.score("Team Score: 0 (D)") == 0;
        assert Dungeon.score("Crypts: 5") == -1;
        String order = "Mage, healer/Tank, Mage";
        var all = Set.of("Mage", "Tank");
        assert Dungeon.pick(order, 0, all).equals(new Dungeon.Pick(0, "Mage"));
        assert Dungeon.pick(order, 1, all).equals(new Dungeon.Pick(1, "Tank")); // no Healer: falls to Tank
        assert Dungeon.pick(order, 1, Set.of("Mage")).equals(new Dungeon.Pick(2, "Mage")); // empty step is skipped
        assert Dungeon.pick(order, 3, all) == null && Dungeon.pick("", 0, all) == null;
        float[] def = {1, 1, 1};
        assert java.util.Arrays.equals(Reach.color("#FF8000", def), new float[] {1f, 128 / 255f, 0f});
        assert Reach.color(" 00ff00 ", def)[1] == 1f;
        assert Reach.color("nope", def) == def && Reach.color("#FFF", def) == def && Reach.color("", def) == def;

        double[] box = {10, 10, 10, 11, 11, 11};
        assert Reach.dist2(10.5, 10.5, 10.5, box) == 0;          // inside
        assert Reach.dist2(8, 10.5, 10.5, box) == 4;             // 2 away from a face
        assert Reach.dist2(8, 8, 8, box) == 12;                  // 2 away from a corner on every axis
        assert Reach.far2(10.5, 10.5, 10.5, box) == 0.75;        // half a block to every corner on every axis

        double[] face = {0, -1, -1, 0, 1, 1};                    // a 2 x 2 rectangle in the x = 0 plane
        var cells = new java.util.ArrayList<double[]>();
        Reach.clip(face, 0, 0, 0, 2, 1 / 16.0, cells::add);
        assert cells.size() == 1;                                // fully inside: one piece, not split
        cells.clear();
        Reach.clip(face, 5, 0, 0, 0.5, 1 / 16.0, cells::add);
        assert cells.isEmpty();                                  // fully outside
        Reach.clip(face, 0, 0, 0, 0.5, 1 / 16.0, cells::add);    // cut by a circle of radius 0.5
        double area = 0;
        for (double[] cell : cells) area += (cell[4] - cell[1]) * (cell[5] - cell[2]);
        assert Math.abs(area - Math.PI * 0.25) < 0.05 : area;    // follows the circle to about one cell
        assert cells.size() < 200;                               // only the edge is split
        double[] q = Reach.corners(new double[] {3, 1, 2, 3, 4, 6});
        assert q.length == 12 && q[0] == 3 && q[3] == 3 && q[6] == 3 && q[9] == 3;
        q = Reach.corners(new double[] {1, 7, 2, 4, 7, 6});
        assert q[1] == 7 && q[4] == 7 && q[7] == 7 && q[10] == 7;
        q = Reach.corners(new double[] {1, 2, 9, 4, 6, 9});
        assert q[2] == 9 && q[5] == 9 && q[8] == 9 && q[11] == 9;

        float[] s = Reach.sphere(4.5, 16, 32);
        assert s.length == 16 * 32 * 4 * 3;
        for (int k = 0; k < s.length; k += 3) assert Math.abs(Math.sqrt(s[k] * s[k] + s[k + 1] * s[k + 1] + s[k + 2] * s[k + 2]) - 4.5) < 1e-4;
        System.out.println("ok");
    }
}
