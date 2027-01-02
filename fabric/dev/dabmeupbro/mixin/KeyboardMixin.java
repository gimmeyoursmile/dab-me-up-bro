package dev.dabmeupbro.mixin;

import dev.dabmeupbro.Controls;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    @Unique private final java.util.Set<Integer> dabmeupbro$held=new java.util.HashSet<>();
    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true,remap=false)
    private void dabmeupbro$press(long window,int action,KeyEvent event,CallbackInfo ci) {
        if (action==0) {
            if (dabmeupbro$held.remove(event.key())) {
                Controls.release(false,event.key());
                ci.cancel();
            }
        } else if (dabmeupbro$held.contains(event.key())) ci.cancel();
        else if (action==1 && Controls.keyboard(window,event)) {
            dabmeupbro$held.add(event.key()); ci.cancel();
        }
    }
}
