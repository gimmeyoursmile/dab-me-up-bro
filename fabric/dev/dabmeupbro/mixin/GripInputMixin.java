package dev.dabmeupbro.mixin;

import dev.dabmeupbro.ChainClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class GripInputMixin extends ClientInput {
    // Don't keep predicting a walk into the void against the server lock after a running jump.
    @Inject(method="tick",at=@At("TAIL"),remap=false)
    private void dabmeupbro$hold(CallbackInfo ci) {
        if (!ChainClient.holding()) return;
        moveVector=Vec2.ZERO;
        keyPresses=new Input(false,false,false,false,keyPresses.jump(),keyPresses.shift(),false);
    }
}
