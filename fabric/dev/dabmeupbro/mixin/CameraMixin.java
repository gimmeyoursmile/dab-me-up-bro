package dev.dabmeupbro.mixin;

import dev.dabmeupbro.SceneCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw,float pitch);

    // Ease the requested distance BEFORE Minecraft clips it against the environment.
    @ModifyArg(method="alignWithEntity",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"),index=0,remap=false)
    private float dabmeupbro$frame(float distance) {
        if (!SceneCamera.owns()) return distance;
        long now=System.nanoTime()/1_000_000L;
        float side=SceneCamera.side(now);
        if (side>0) {
            // Offset only the render camera for a dab so neither player hides the other.
            Camera camera=(Camera)(Object)this;
            setRotation(camera.yRot()+36*side,camera.xRot()+(12-camera.xRot())*side);
        }
        return distance*SceneCamera.distance(now);
    }
}
