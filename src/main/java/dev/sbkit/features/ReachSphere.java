package dev.sbkit.features;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.sbkit.Feature;
import dev.sbkit.Reach;
import dev.sbkit.Setting;
import dev.sbkit.mixin.IRenderType;
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.tag.client.v1.ClientTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A sphere around you with the block reach as its radius. The part of each listed block inside it is highlighted,
 * so you see which ones you can mine from here. Turn the whole thing off with the Enabled switch.
 */
public final class ReachSphere extends Feature {
    private static final float[] DEFAULT_COLOR = {0.33f, 1f, 1f};
    private static final double PAD = 0.002; // keeps the tint from z-fighting the block it covers
    private static final double MIN_CELL = 1 / 16.0; // how closely the tint follows the sphere edge
    private static final int LAT = 16, LON = 32, FLOATS = 7; // per vertex: x y z r g b a
    /** Face index = axis * 2 + side: -x, +x, -y, +y, -z, +z. */
    private static final Direction[] DIRS = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};

    private final Setting.Int opacity = add(new Setting.Int("opacity", "Sphere opacity (%)", 20, 0, 100, 1));
    private final Setting.Text color = add(new Setting.Text("color", "Color (hex)", "55FFFF"));
    private final Setting.Text highlight = add(new Setting.Text("highlightColor", "Highlight (hex)", "55FFFF"));
    private final Setting.Int highlightOpacity = add(new Setting.Int("highlightOpacity", "Highlight opacity (%)", 70, 0, 100, 1));
    private final Setting.Blocks blocks = add(new Setting.Blocks("blocks", "Highlighted blocks",
        List.of("#c:glass_blocks", "#c:glass_panes")));

    // The block list, resolved once per change instead of once per block.
    private List<String> resolved;
    private final Set<Block> wanted = new HashSet<>();
    private final List<TagKey<Block>> wantedTags = new ArrayList<>();
    private boolean wantAll;

    private static RenderType type;
    private List<double[]> marked = new ArrayList<>();
    private Vec3 prev, cur; // eye position of the last two ticks; the frame position is lerped between them
    private long tickAt;
    private double sphereR = -1;
    private float[] sphere = new float[0];

    public ReachSphere() {
        super("reachsphere", "Reach Sphere", true);
    }

    @Override
    public void init() {
        // Registered once at startup like NoammAddons does, a pipeline registered later may never get compiled.
        var b = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET);
        b.withLocation(Identifier.fromNamespaceAndPath("sbkit", "pipeline/reach_sphere"));
        b.withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR);
        b.withPrimitiveTopology(PrimitiveTopology.QUADS);
        b.withCull(false); // visible from inside and outside
        type = IRenderType.invokeCreate("SBKIT_REACH_SPHERE",
            RenderSetup.builder(RenderPipelines.register(b.build())).sortOnUpload().createRenderSetup());
        LevelRenderEvents.COLLECT_SUBMITS.register(this::render);
    }

    @Override
    public void onWorldChange(Minecraft mc) {
        marked = new ArrayList<>();
        cur = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!on() || mc.player == null || mc.level == null) {
            marked = new ArrayList<>();
            cur = null;
            return;
        }
        final Vec3 eye = mc.player.getEyePosition();
        prev = cur == null ? eye : cur;
        cur = eye;
        tickAt = System.nanoTime();

        final double r = mc.player.blockInteractionRange(), r2 = r * r;
        if (r != sphereR) {
            sphereR = r;
            sphere = Reach.sphere(r, LAT, LON);
        }

        resolve();
        final List<double[]> next = new ArrayList<>();
        BlockPos base = BlockPos.containing(eye.x, eye.y, eye.z);
        int n = (int) Math.ceil(r);
        var p = new BlockPos.MutableBlockPos();
        for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) {
            p.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
            var state = mc.level.getBlockState(p);
            if (state.isAir() || !wanted(state)) continue;
            var shape = state.getShape(mc.level, p);
            final double ox = p.getX(), oy = p.getY(), oz = p.getZ();
            // A full block's face against a solid or another listed full block is never seen, so it gets no tint.
            int sealed = 0;
            if (Block.isShapeFullBlock(shape)) {
                for (int i = 0; i < 6; i++) {
                    BlockPos side = p.relative(DIRS[i]);
                    var other = mc.level.getBlockState(side);
                    if (other.isSolidRender() || wanted(other) && Block.isShapeFullBlock(other.getShape(mc.level, side))) sealed |= 1 << i;
                }
            }
            final int hidden = sealed;
            // Per box, so a pane counts by its thin shape and not as a whole block.
            shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
                double[] box = {ox + x1, oy + y1, oz + z1, ox + x2, oy + y2, oz + z2, hidden};
                if (Reach.dist2(eye.x, eye.y, eye.z, box) <= r2) next.add(box);
            });
        }
        marked = next;
    }

    private void resolve() {
        if (blocks.get() == resolved) return;
        resolved = blocks.get();
        wanted.clear();
        wantedTags.clear();
        wantAll = resolved.contains("*");
        for (String s : resolved) {
            if (s.equals("*")) continue;
            if (s.startsWith("#")) wantedTags.add(TagKey.create(Registries.BLOCK, Identifier.parse(s.substring(1))));
            else {
                Identifier id = Identifier.parse(s);
                if (BuiltInRegistries.BLOCK.containsKey(id)) wanted.add(BuiltInRegistries.BLOCK.getValue(id));
            }
        }
    }

    private boolean wanted(BlockState state) {
        if (wantAll || wanted.contains(state.getBlock())) return !state.isAir();
        for (TagKey<Block> tag : wantedTags) // Hypixel does not send c: tags, so fall back to the ones in the client's mod jars.
            if (ClientTags.isInWithLocalFallback(tag, state.getBlock())) return true;
        return false;
    }

    private void render(LevelRenderContext ctx) {
        if (!on() || cur == null || type == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos;
        Vec3 c = prev.lerp(cur, Math.min(1.0, (System.nanoTime() - tickAt) / 50e6)); // smooth between 20 tps ticks

        float[] rgb = Reach.color(color.get(), DEFAULT_COLOR);
        float[] tint = Reach.color(highlight.get(), DEFAULT_COLOR);
        float tintAlpha = highlightOpacity.get() / 100f;
        boolean drawSphere = opacity.get() > 0;
        List<double[]> boxes = tintAlpha > 0 ? marked : List.of();
        Buf buf = new Buf(drawSphere ? LAT * LON * 4 : 0);

        PoseStack ps = ctx.poseStack();
        if (drawSphere) {
            ps.pushPose();
            ps.translate(c.x - cam.x, c.y - cam.y, c.z - cam.z);
            for (int i = 0; i < sphere.length; i += 3) buf.v(ps.last(), sphere[i], sphere[i + 1], sphere[i + 2], rgb, opacity.get() / 100f);
            ps.popPose();
        }
        for (double[] b : boxes) {
            ps.pushPose();
            ps.translate(b[0] - cam.x, b[1] - cam.y, b[2] - cam.z);
            PoseStack.Pose pose = ps.last();
            for (int face = 0; face < 6; face++) {
                if ((((int) b[6]) >> face & 1) != 0) continue;
                // Only the part of the face inside the sphere is kept. Coordinates go out relative to the box, to stay precise far from 0.
                Reach.clip(face(b, face), c.x, c.y, c.z, sphereR, MIN_CELL, cell -> {
                    double[] q = Reach.corners(cell);
                    for (int i = 0; i < 12; i += 3) buf.v(pose, (float) (q[i] - b[0]), (float) (q[i + 1] - b[1]), (float) (q[i + 2] - b[2]), tint, tintAlpha);
                });
            }
            ps.popPose();
        }

        final float[] data = buf.a;
        final int count = buf.n;
        ctx.submitNodeCollector().submitCustom(SubmitRenderPhases.AFTER_TERRAIN,
            new CustomFeatureRenderer.Submit(new PoseStack().last().copy(), type, (pose, consumer) -> {
                for (int i = 0; i < count; i += FLOATS) {
                    consumer.addVertex(data[i], data[i + 1], data[i + 2]);
                    consumer.setColor(data[i + 3], data[i + 4], data[i + 5], data[i + 6]);
                }
            }));
    }

    /** One face of the box, a hair outside it, as a flat rectangle. Culling is off, so the winding does not matter. */
    private static double[] face(double[] b, int face) {
        int axis = face / 2;
        double[] f = {b[0] - PAD, b[1] - PAD, b[2] - PAD, b[3] + PAD, b[4] + PAD, b[5] + PAD};
        double plane = (face & 1) == 0 ? f[axis] : f[axis + 3];
        f[axis] = plane;
        f[axis + 3] = plane;
        return f;
    }

    /** Vertices already moved by the pose. Not reused: the renderer reads them after this frame's event. */
    private static final class Buf {
        float[] a;
        int n;
        private final Vector3f t = new Vector3f();

        Buf(int vertices) { a = new float[Math.max(vertices, 256) * FLOATS]; }

        void v(PoseStack.Pose p, float x, float y, float z, float[] rgb, float alpha) {
            if (n + FLOATS > a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            p.pose().transformPosition(x, y, z, t);
            a[n++] = t.x; a[n++] = t.y; a[n++] = t.z;
            a[n++] = rgb[0]; a[n++] = rgb[1]; a[n++] = rgb[2]; a[n++] = alpha;
        }
    }
}
