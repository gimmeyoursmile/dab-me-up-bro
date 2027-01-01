package dev.voicepings.mixin;

import dev.voicepings.Controls;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    @Unique private final java.util.Set<Integer> voicepings$held=new java.util.HashSet<>();
    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true,remap=false)
    private void voicepings$press(long window,int action,KeyEvent event,CallbackInfo ci) {
        if (action==0) {
            if (voicepings$held.remove(event.key())) ci.cancel();
        } else if (voicepings$held.contains(event.key())) ci.cancel();
        else if (action==1 && Controls.keyboard(window,event)) {
            voicepings$held.add(event.key()); ci.cancel();
        }
    }
}
