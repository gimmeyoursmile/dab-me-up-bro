import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.api.EnvType;
import java.util.Arrays;
import java.nio.file.*;

class Smoke {
    public static void main(String[] args) throws Exception {
        ClassLoader cl = new Knot(EnvType.CLIENT).init(new String[] {"--gameDir", "."});
        for (String name : new String[]{"net.minecraft.client.MouseHandler", "net.minecraft.client.KeyboardHandler", "net.minecraft.client.player.KeyboardInput",
                "net.minecraft.client.Camera", "net.minecraft.client.model.HumanoidModel",
                "net.minecraft.client.renderer.entity.player.AvatarRenderer", "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer"}) {
            var target = cl.loadClass(name);
            if (Arrays.stream(target.getDeclaredMethods()).noneMatch(m -> m.getName().contains("dabmeupbro")))
                throw new AssertionError(name);
            if (name.endsWith(".MouseHandler") && Arrays.stream(target.getDeclaredMethods()).noneMatch(m->m.getName().contains("dabmeupbro$orbit")))
                throw new AssertionError("Free camera input");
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
        if (args.length==2) {
            // Verify a real publisher-signed release and let the normal JVM shutdown hook install
            // it into the isolated profile. No network, no player or active game directory needed.
            var wire=cl.loadClass("dev.dabmeupbro.UpdateWire");
            var info=wire.getMethod("authenticate",byte[].class).invoke(null,(Object)Files.readAllBytes(Path.of(args[0])));
            var updater=cl.loadClass("dev.dabmeupbro.ClientUpdater");
            var prepare=updater.getDeclaredMethod("prepare",wire,byte[].class);
            prepare.setAccessible(true);
            prepare.invoke(null,info,Files.readAllBytes(Path.of(args[1])));
            var ready=updater.getDeclaredField("pending");
            ready.setAccessible(true);
            if (ready.get(null)==null) throw new AssertionError("Update not staged");
            System.out.println("OK: active Fabric origin, dependencies and staging");
        }
    }
}
