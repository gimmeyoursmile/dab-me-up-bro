package dev.dabmeupbro;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import net.minecraft.client.Minecraft;

/** One offer per plugin connection. No GitHub access, server-selected file paths or hot loading. */
final class ClientUpdater {
    private static Path mods,origin;
    private static String version;
    private static volatile UpdateInstaller.Pending pending;
    private static UpdateWire.Transfer transfer;
    private static long lastChunk;
    private static boolean offered;
    private static int connection;

    static void init() {
        var loader=FabricLoader.getInstance();
        var mod=loader.getModContainer("dabmeupbro").orElseThrow();
        version=mod.getMetadata().getVersion().getFriendlyString();
        var location=mod.getOrigin();
        if (loader.isDevelopmentEnvironment() || location.getKind()!=ModOrigin.Kind.PATH || location.getPaths().size()!=1) return;
        mods=loader.getGameDir().resolve("mods");
        origin=location.getPaths().getFirst();
    }
    private static boolean enabled() { return origin!=null && Controls.on("enabled") && Controls.on("auto-update"); }
    static String label() {
        var ready=pending;
        return "v"+version+(ready==null || !enabled() ? "" : " → "+ready.version());
    }
    static void disconnect() { connection++; offered=false; transfer=null; }
    static void tick() {
        if (transfer!=null && (!enabled() || System.nanoTime()-lastChunk>30_000_000_000L)) transfer=null;
    }

    static void offer(Minecraft mc,byte[] header,Consumer<byte[]> request) {
        if (offered || !enabled() || header.length>UpdateWire.MAX_OFFER) return;
        offered=true;
        int session=connection;
        Thread.ofVirtual().name("DabMeUpBro check").start(()->{
            try {
                var info=UpdateWire.authenticate(header);
                var ready=pending;
                if (!UpdateWire.newer(info.version(),ready==null ? version : ready.version())) return;
                mc.execute(()->{
                    if (connection!=session || mc.getConnection()==null || !enabled()) return;
                    transfer=new UpdateWire.Transfer(info);
                    lastChunk=System.nanoTime();
                    request.accept(info.request());
                });
            } catch (Exception ex) { failed(ex); }
        });
    }
    static void chunk(byte[] packet) {
        if (transfer==null || !enabled()) { transfer=null; return; }
        try {
            var current=transfer;
            current.append(packet);
            lastChunk=System.nanoTime();
            byte[] jar=current.completed();
            if (jar==null) return;
            transfer=null;
            Thread.ofVirtual().name("DabMeUpBro prepare").start(()->prepare(current.info,jar));
        } catch (IOException ex) { transfer=null; failed(ex); }
    }
    private static synchronized void prepare(UpdateWire info,byte[] jar) {
        if (!enabled() || !UpdateWire.newer(info.version(),pending==null ? version : pending.version())) return;
        try {
            checkDependencies(info.verify(jar));
            var next=UpdateInstaller.stage(mods,origin,version,info,jar);
            if (pending==null) Runtime.getRuntime().addShutdownHook(new Thread(ClientUpdater::install,"DabMeUpBro install"));
            pending=next;
            System.out.println("Dab Me Up Bro: Fabric "+info.version()+" подготовлен к следующему запуску");
        } catch (Exception ex) { failed(ex); }
    }
    private static void checkDependencies(JsonObject mod) throws Exception {
        var loader=FabricLoader.getInstance();
        for (var dep:mod.getAsJsonObject("depends").entrySet()) {
            var installed=loader.getModContainer(dep.getKey());
            if (installed.isEmpty() || !VersionPredicate.parse(dep.getValue().getAsString()).test(installed.get().getMetadata().getVersion()))
                throw new IOException("Client dependencies not satisfied");
        }
        if (mod.has("breaks")) for (var conflict:mod.getAsJsonObject("breaks").entrySet()) {
            var installed=loader.getModContainer(conflict.getKey());
            if (installed.isPresent() && VersionPredicate.parse(conflict.getValue().getAsString()).test(installed.get().getMetadata().getVersion()))
                throw new IOException("Incompatible local mod");
        }
    }
    private static synchronized void install() {
        if (pending==null || !enabled()) return;
        try { UpdateInstaller.finish(pending); }
        catch (Exception ex) { failed(ex); }
    }
    private static void failed(Exception ex) {
        System.err.println("Dab Me Up Bro: автообновление пропущено ("+ex.getClass().getSimpleName()+")");
    }
}
