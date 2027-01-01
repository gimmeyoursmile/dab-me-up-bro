package dev.dabmeupbro.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dabmeupbro.CoopClient;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarPoseMixin {
    @Inject(method="setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at=@At("TAIL"), remap=false)
    private void dabmeupbro$rootPose(AvatarRenderState state, PoseStack stack, float ageInTicks, float partialTicks, CallbackInfo ci) {
        var pose = CoopClient.pose(state.id, state.bodyRot);
        if (pose == null) return;
        if (pose.turn() != 0f) stack.rotateDegrees(Axis.YP, -pose.turn());
        if (pose.lift() != 0f || pose.step() != 0f) stack.translate(0f, pose.lift(), -pose.step());
        if (pose.lean() != 0f) stack.rotateDegrees(Axis.XP, -pose.lean());
        if (pose.roll() != 0f) stack.rotateDegrees(Axis.ZP, pose.roll());
    }
}
