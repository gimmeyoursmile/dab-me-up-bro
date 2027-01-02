package dev.dabmeupbro;

import java.util.*;
import java.util.concurrent.*;
import org.bukkit.entity.Player;

/** Per-login handshake on the main thread; a single cached lookup for concurrent joins. */
final class ClientUpdates implements AutoCloseable {
    private final DabMeUpBro plugin;
    private final ClientReleases releases;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(Thread.ofPlatform().name("DabMeUpBro releases").daemon().factory());
    private final Set<UUID> seen=new HashSet<>();
    private final Map<UUID,Delivery> deliveries=new HashMap<>();
    private final long ttl;
    private CompletableFuture<ClientReleases.Bundle> cache;
    private long expires;

    private static final class Delivery {
        ClientReleases.Bundle bundle;
        long offered;
        int offset=-1;
    }
    ClientUpdates(DabMeUpBro plugin) {
        this.plugin=plugin;
        var config=plugin.getConfig();
        ttl=TimeUnit.MINUTES.toNanos(Math.clamp(config.getInt("updates.cache-minutes",5),1,1440));
        releases=new ClientReleases(plugin.getLogger(),config.getBoolean("updates.github",true));
    }
    void sync(Player p) {
        UUID id=p.getUniqueId();
        if (seen.contains(id) && !deliveries.containsKey(id)) return;
        var channels=p.getListeningPluginChannels();
        if (!channels.contains(UpdateWire.OFFER) || !channels.contains(UpdateWire.DATA)) {
            deliveries.remove(id);
            return;
        }
        long now=System.nanoTime();
        if (seen.add(id)) {
            if (cache==null || (cache.isDone() && now-expires>=0)) {
                expires=now+ttl;
                cache=CompletableFuture.supplyAsync(releases::load,worker);
            }
            deliveries.put(id,new Delivery());
        }
        Delivery d=deliveries.get(id);
        if (d==null) return;
        if (d.bundle==null) {
            if (!cache.isDone()) return;
            if (cache.isCompletedExceptionally() || (d.bundle=cache.getNow(null))==null) { deliveries.remove(id); return; }
            d.offered=now;
            p.sendPluginMessage(plugin,UpdateWire.OFFER,d.bundle.offer());
        } else if (now-d.offered>TimeUnit.SECONDS.toNanos(d.offset<0 ? 30 : 120)) {
            deliveries.remove(id);
        } else if (d.offset>=0) {
            // One small, ordered piece per sync. Vanilla and up-to-date clients get zero JAR bytes.
            p.sendPluginMessage(plugin,UpdateWire.DATA,UpdateWire.chunk(d.bundle.jar(),d.offset));
            d.offset+=UpdateWire.CHUNK;
            if (d.offset>=d.bundle.info().size()) deliveries.remove(id);
        }
    }
    void request(Player p,byte[] data) {
        Delivery d=deliveries.get(p.getUniqueId());
        if (d!=null && d.bundle!=null && d.offset==-1 && data.length==32
                && Arrays.equals(data,d.bundle.info().request())) d.offset=0;
    }
    void quit(UUID id) { deliveries.remove(id); seen.remove(id); }
    @Override public void close() {
        worker.shutdownNow();
        deliveries.clear(); seen.clear();
    }
}
