import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.api.EnvType;
import java.util.Arrays;

class Smoke {
    public static void main(String[] args) throws Exception {
        ClassLoader cl = new Knot(EnvType.CLIENT).init(new String[] {"--gameDir", "."});
        for (String name : new String[]{"net.minecraft.client.MouseHandler", "net.minecraft.client.KeyboardHandler", "net.minecraft.client.player.KeyboardInput",
                "net.minecraft.client.model.HumanoidModel",
                "net.minecraft.client.renderer.entity.player.AvatarRenderer", "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer"}) {
            var target = cl.loadClass(name);
            if (Arrays.stream(target.getDeclaredMethods()).noneMatch(m -> m.getName().contains("dabmeupbro")))
                throw new AssertionError(name);
        }
        if (!cl.loadClass("net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState").isAssignableFrom(
                cl.loadClass("net.minecraft.client.renderer.entity.state.AvatarRenderState"))) throw new AssertionError("Chain pose storage");
        if (!cl.loadClass("dev.dabmeupbro.mixin.MapCursor").isAssignableFrom(cl.loadClass("xaero.map.gui.GuiMap")))
            throw new AssertionError("Xaero cursor");
        System.out.println("OK: input, Xaero and animation mixins");
        // In the game the Fabric entrypoint runs inside Minecraft's constructor, before options exist.
        // Supply an uninitialised instance only in this isolated, windowless test JVM.
        var game = cl.loadClass("net.minecraft.client.Minecraft");
        var instance = game.getDeclaredField("instance");
        instance.setAccessible(true);
        var allocator = Class.forName("sun.misc.Unsafe");
        var singleton = allocator.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        instance.set(null,allocator.getMethod("allocateInstance",Class.class).invoke(singleton.get(null),game));
        var main = cl.loadClass("dev.dabmeupbro.PingClient");
        main.getMethod("onInitializeClient").invoke(main.getConstructor().newInstance());
        var registry = cl.loadClass("net.fabricmc.fabric.impl.client.keymapping.KeyMappingRegistryImpl");
        var bindings=registry.getDeclaredField("MODDED_KEY_BINDINGS");
        bindings.setAccessible(true);
        var names=new java.util.HashSet<String>();
        for (var key : (java.util.List<?>)bindings.get(null)) names.add((String)key.getClass().getMethod("getName").invoke(key));
        for (String name: new String[]{"use","tap","cancel","settings"})
            if (!names.contains("key.dabmeupbro."+name)) throw new AssertionError(name);
        System.out.println("OK: four Dab Me Up Bro key bindings registered");
        System.out.println("OK: Fabric entrypoint, HUD and networking registration");
    }
}
