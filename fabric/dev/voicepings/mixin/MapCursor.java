package dev.voicepings.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import xaero.map.gui.GuiMap;

/** Xaero already accounts for pan, zoom, coordinate scale and cave layer. */
@Mixin(value = GuiMap.class, remap = false)
public interface MapCursor {
    @Accessor("mouseBlockPosX") int voicepings$x();
    @Accessor("mouseBlockPosY") int voicepings$y();
    @Accessor("mouseBlockPosZ") int voicepings$z();
    @Accessor("mouseBlockDim") ResourceKey<Level> voicepings$dimension();
}
