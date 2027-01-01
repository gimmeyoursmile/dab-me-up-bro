import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.api.EnvType;
import java.util.Arrays;

class Smoke {
    public static void main(String[] args) throws Exception {
        ClassLoader cl = new Knot(EnvType.CLIENT).init(new String[] {"--gameDir", "."});
        for (String name : new String[]{"net.minecraft.client.MouseHandler", "net.minecraft.client.KeyboardHandler", "net.minecraft.client.model.player.PlayerModel",
                "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer"}) {
            var target = cl.loadClass(name);
            if (Arrays.stream(target.getDeclaredMethods()).noneMatch(m -> m.getName().contains("voicepings")))
                throw new AssertionError(name);
        }
        if (!cl.loadClass("dev.voicepings.mixin.MapCursor").isAssignableFrom(cl.loadClass("xaero.map.gui.GuiMap")))
            throw new AssertionError("Xaero cursor");
        System.out.println("OK: input, Xaero and both animation mixins");
        var main = cl.loadClass("dev.voicepings.PingClient");
        main.getMethod("onInitializeClient").invoke(main.getConstructor().newInstance());
        System.out.println("OK: Fabric entrypoint, HUD and networking registration");
    }
}
