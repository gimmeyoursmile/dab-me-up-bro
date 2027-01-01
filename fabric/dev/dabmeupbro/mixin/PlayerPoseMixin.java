package dev.dabmeupbro.mixin;

import dev.dabmeupbro.CoopClient;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerPoseMixin {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at=@At("TAIL"), remap=false)
    private void dabmeupbro$pose(AvatarRenderState state, CallbackInfo ci) {
        var pose = CoopClient.pose(state.id);
        if (pose == null) return;
        var model = (PlayerModel)(Object)this;
        model.rightArm.xRot = pose.raise();
        model.rightArm.yRot = pose.cross();
        model.rightArm.zRot = pose.roll();
        if (pose.other() != 0) model.leftArm.xRot = pose.other();
    }
}
