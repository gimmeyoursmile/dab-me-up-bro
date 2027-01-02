package dev.dabmeupbro.mixin;

import dev.dabmeupbro.Controls;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin {
    @Unique private final java.util.Set<Integer> dabmeupbro$pressed=new java.util.HashSet<>();

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true, remap = false)
    private void dabmeupbro$click(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
        if (action==1 && Controls.mouse(window,button)) {
            dabmeupbro$pressed.add(button.button()); ci.cancel();
        } else if (action==0 && dabmeupbro$pressed.remove(button.button())) {
            Controls.release(true,button.button());
            ci.cancel();
        }
    }
}
