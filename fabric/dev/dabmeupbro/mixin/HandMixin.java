package dev.dabmeupbro.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.dabmeupbro.CoopClient;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandMixin {
    @Inject(method="renderPlayerArm", at=@At("HEAD"), remap=false)
    private void dabmeupbro$reach(PoseStack stack, SubmitNodeCollector collector, int light, float equip,
                                 float swing, HumanoidArm arm, PlayerRenderState state, CallbackInfo ci) {
        if (state.avatarRenderState == null) return;
        var pose = CoopClient.pose(state.avatarRenderState.id);
        if (pose == null) return;
        float t = pose.reach();
        stack.translate((arm == HumanoidArm.LEFT ? .23f : -.23f)*t, .17f*t, -.32f*t);
    }
}
