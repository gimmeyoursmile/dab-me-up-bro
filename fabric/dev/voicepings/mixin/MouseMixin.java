package dev.voicepings.mixin;

import dev.voicepings.PingClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Unique private boolean voicepings$pressed;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true, remap = false)
    private void voicepings$click(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (button.button() != 2) return;
        if (action == 1) {
            voicepings$pressed = !button.hasAltDown() && PingClient.click(window);
            if (voicepings$pressed) ci.cancel();
        } else if (action == 0 && voicepings$pressed) {
            voicepings$pressed = false;
            ci.cancel();
        }
    }
}
