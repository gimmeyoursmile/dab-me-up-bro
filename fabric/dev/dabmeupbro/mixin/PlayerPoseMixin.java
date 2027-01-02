package dev.dabmeupbro.mixin;

import dev.dabmeupbro.ChainAnim;
import dev.dabmeupbro.ChainClient;
import dev.dabmeupbro.CoopClient;
import dev.dabmeupbro.DabAnim;
import dev.dabmeupbro.ParkourClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.player.PlayerModelType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// PlayerModel and the separately rendered armour pieces both run HumanoidModel.setupAnim.
@Mixin(HumanoidModel.class)
abstract class PlayerPoseMixin {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at=@At("TAIL"), remap=false)
    private void dabmeupbro$pose(HumanoidRenderState input, CallbackInfo ci) {
        if (!(input instanceof AvatarRenderState state)) return;
        var model=(HumanoidModel<?>)(Object)this;
        var grip=ChainClient.pose(state);
        if (grip!=null) {
            float offset=model instanceof PlayerModel && state.skin.model()==PlayerModelType.SLIM ? .5f : 1f;
            fixed(model.body,grip.body(),0);
            fixed(model.head,grip.head(),0);
            fixed(model.rightArm,grip.rightArm(),-offset);
            fixed(model.leftArm,grip.leftArm(),offset);
            fixed(model.rightLeg,grip.rightLeg(),0);
            fixed(model.leftLeg,grip.leftLeg(),0);
            return;
        }
        var parkour=ParkourClient.pose(state);
        if (parkour!=null) {
            if (!state.isUsingItem) {
                blend(model.rightArm,parkour.rightArm(),parkour.arms());
                blend(model.leftArm,parkour.leftArm(),parkour.arms());
            }
            blend(model.rightLeg,parkour.rightLeg(),parkour.legs());
            blend(model.leftLeg,parkour.leftLeg(),parkour.legs());
            return;
        }
        var pose = CoopClient.pose(state);
        if (pose == null) return;
        apply(model.body, pose.body());
        // Yaw/pitch already aim at the other face. Adding the mouse pose again twists the neck.
        model.head.zRot+=pose.head().zRot();
        apply(model.rightArm, pose.rightArm());
        apply(model.leftArm, pose.leftArm());
        apply(model.rightLeg, pose.rightLeg());
        apply(model.leftLeg, pose.leftLeg());
    }
    private static void fixed(ModelPart part,ChainAnim.Part pose,float offset) {
        var joint=pose.model(offset);
        part.setPos(joint.x(),joint.y(),joint.z());
        part.setRotation(joint.xRot(),joint.yRot(),joint.zRot());
        part.yScale=pose.stretch();
    }
    private static void blend(ModelPart part,DabAnim.Joint joint,float weight) {
        part.xRot+=(joint.xRot()-part.xRot)*weight;
        part.yRot+=(joint.yRot()-part.yRot)*weight;
        part.zRot+=(joint.zRot()-part.zRot)*weight;
        part.x+=joint.x()*weight;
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
