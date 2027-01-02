package dev.dabmeupbro.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.dabmeupbro.ChainClient;
import dev.dabmeupbro.CoopClient;
import dev.dabmeupbro.ParkourClient;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarPoseMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at=@At("TAIL"), remap=false)
    private void dabmeupbro$grip(Avatar actor, AvatarRenderState state, float partial, CallbackInfo ci) {
        ChainClient.extract(state,partial);
        ParkourClient.extract(state,partial);
        CoopClient.extract(state,partial);
    }

    @Inject(method="setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at=@At("TAIL"), remap=false)
    private void dabmeupbro$rootPose(AvatarRenderState state, PoseStack stack, float ageInTicks, float partialTicks, CallbackInfo ci) {
        if (ChainClient.pose(state)!=null) return;
        var parkour=ParkourClient.pose(state);
        if (parkour!=null) {
            stack.translate(0f,parkour.lift(),-parkour.step());
            if (parkour.lean()!=0) stack.rotateDegrees(Axis.XP,-parkour.lean());
            return;
        }
        var pose = CoopClient.pose(state);
        if (pose == null) return;
        if (pose.turn() != 0f) stack.rotateDegrees(Axis.YP, -pose.turn());
        if (pose.lift() != 0f || pose.step() != 0f) stack.translate(0f, pose.lift(), -pose.step());
        if (pose.lean() != 0f) stack.rotateDegrees(Axis.XP, -pose.lean());
        if (pose.roll() != 0f) stack.rotateDegrees(Axis.ZP, pose.roll());
    }
}
