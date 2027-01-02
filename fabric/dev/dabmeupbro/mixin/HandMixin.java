package dev.dabmeupbro.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dabmeupbro.ChainClient;
import dev.dabmeupbro.CoopClient;
import dev.dabmeupbro.ParkourClient;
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
        var grip=ChainClient.pose(state.avatarRenderState);
        if (grip!=null) {
            boolean left=arm==HumanoidArm.LEFT;
            boolean up=grip.hanging() && left==grip.leftUp();
            stack.translate(left ? .12f : -.12f,up ? .31f : -.035f,-.17f);
            stack.rotateDegrees(Axis.XP,up ? 21f : -9f);
            return;
        }
        var parkour=ParkourClient.pose(state.avatarRenderState);
        var pose=parkour==null ? CoopClient.pose(state.avatarRenderState.id) : null;
        if (pose==null && parkour==null) return;
        float t=parkour!=null ? parkour.reach() : pose.reach();
        stack.translate((arm == HumanoidArm.LEFT ? .23f : -.23f)*t, .17f*t, -.32f*t);
    }
}
