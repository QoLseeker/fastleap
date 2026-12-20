package dev.sbkit.mixin;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** RenderType.create is not public, and a custom translucent type needs it. */
@Mixin(RenderType.class)
public interface IRenderType {
    @Invoker("create")
    static RenderType invokeCreate(String name, RenderSetup state) {
        throw new AssertionError();
    }
}
