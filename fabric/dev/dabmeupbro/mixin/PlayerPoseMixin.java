package dev.dabmeupbro.mixin;

import dev.dabmeupbro.CoopClient;
import dev.dabmeupbro.DabAnim;
import net.minecraft.client.model.geom.ModelPart;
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
        apply(model.body, pose.body());
        apply(model.head, pose.head());
        apply(model.rightArm, pose.rightArm());
        apply(model.leftArm, pose.leftArm());
        apply(model.rightLeg, pose.rightLeg());
        apply(model.leftLeg, pose.leftLeg());
    }
    private static void apply(ModelPart part, DabAnim.Joint joint) {
        if (joint.isZero()) return;
        part.xRot += joint.xRot();
        part.yRot += joint.yRot();
        part.zRot += joint.zRot();
        part.x += joint.x();
        part.y += joint.y();
        part.z += joint.z();
    }
}
