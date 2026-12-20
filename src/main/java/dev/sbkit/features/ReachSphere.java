package dev.sbkit.features;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.sbkit.Feature;
import dev.sbkit.Reach;
import dev.sbkit.Setting;
import dev.sbkit.mixin.IRenderType;
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * A sphere around you with the block reach as its radius. Glass blocks and panes inside it are tinted, so you
 * see which ones you can mine from here. Turn the whole thing off with the Enabled switch.
 */
public final class ReachSphere extends Feature {
    private static final TagKey<Block> GLASS = TagKey.create(Registries.BLOCK, Identifier.parse("c:glass_blocks"));
    private static final TagKey<Block> PANES = TagKey.create(Registries.BLOCK, Identifier.parse("c:glass_panes"));
    private static final float[] DEFAULT_COLOR = {0.33f, 1f, 1f};
    private static final float GLASS_ALPHA = 0.7f; // shortcut: fixed tint strength, make it a setting if someone wants it
    private static final float PAD = 0.002f; // keeps the tint from z-fighting the glass it covers
    private static final int LAT = 16, LON = 32, FLOATS = 7; // per vertex: x y z r g b a

    private final Setting.Int opacity = add(new Setting.Int("opacity", "Sphere opacity (%)", 20, 0, 100, 1));
    private final Setting.Text color = add(new Setting.Text("color", "Color (hex)", "55FFFF"));

    private static RenderType type;
    private List<double[]> glass = new ArrayList<>();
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
        glass = new ArrayList<>();
        cur = null;
    }

    @Override
    public void onTick(Minecraft mc) {
        if (!on() || mc.player == null || mc.level == null) {
            glass = new ArrayList<>();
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

        final List<double[]> next = new ArrayList<>();
        BlockPos base = BlockPos.containing(eye.x, eye.y, eye.z);
        int n = (int) Math.ceil(r);
        var p = new BlockPos.MutableBlockPos();
        for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) {
            p.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
            var state = mc.level.getBlockState(p);
            if (!state.is(GLASS) && !state.is(PANES)) continue;
            final double ox = p.getX(), oy = p.getY(), oz = p.getZ();
            // Per box, so a pane counts by its thin shape and not as a whole block.
            state.getShape(mc.level, p).forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
                double[] box = {ox + x1, oy + y1, oz + z1, ox + x2, oy + y2, oz + z2};
                if (Reach.dist2(eye.x, eye.y, eye.z, box) <= r2) next.add(box);
            });
        }
        glass = next;
    }

    private void render(LevelRenderContext ctx) {
        if (!on() || cur == null || type == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.pos;
        Vec3 c = prev.lerp(cur, Math.min(1.0, (System.nanoTime() - tickAt) / 50e6)); // smooth between 20 tps ticks

        float[] rgb = Reach.color(color.get(), DEFAULT_COLOR);
        boolean drawSphere = opacity.get() > 0;
        List<double[]> boxes = glass;
        Buf buf = new Buf((drawSphere ? LAT * LON * 4 : 0) + boxes.size() * 24);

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
            box(buf, ps.last(), (float) (b[3] - b[0]), (float) (b[4] - b[1]), (float) (b[5] - b[2]), rgb);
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

    /** The six faces of a box that starts at the origin. Culling is off, so the winding does not matter. */
    private static void box(Buf b, PoseStack.Pose p, float sx, float sy, float sz, float[] rgb) {
        float x1 = -PAD, y1 = -PAD, z1 = -PAD, x2 = sx + PAD, y2 = sy + PAD, z2 = sz + PAD;
        b.q(p, rgb, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2);
        b.q(p, rgb, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2);
        b.q(p, rgb, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1);
        b.q(p, rgb, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2);
        b.q(p, rgb, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1);
        b.q(p, rgb, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1);
    }

    /** Vertices already moved by the pose, exactly sized, and not reused: the renderer reads them after this frame's event. */
    private static final class Buf {
        final float[] a;
        int n;
        private final Vector3f t = new Vector3f();

        Buf(int vertices) { a = new float[vertices * FLOATS]; }

        void v(PoseStack.Pose p, float x, float y, float z, float[] rgb, float alpha) {
            p.pose().transformPosition(x, y, z, t);
            a[n++] = t.x; a[n++] = t.y; a[n++] = t.z;
            a[n++] = rgb[0]; a[n++] = rgb[1]; a[n++] = rgb[2]; a[n++] = alpha;
        }

        void q(PoseStack.Pose p, float[] rgb, float... xyz) {
            for (int i = 0; i < 12; i += 3) v(p, xyz[i], xyz[i + 1], xyz[i + 2], rgb, GLASS_ALPHA);
        }
    }
}
