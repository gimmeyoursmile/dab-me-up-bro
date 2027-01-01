package dev.voicepings;

import de.maxhenkel.voicechat.api.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import java.util.*;
import static dev.voicepings.Board.*;
import static dev.voicepings.Wire.*;

public final class VoicePings extends JavaPlugin implements Listener, PluginMessageListener {
    private final VoiceGroups groups = new VoiceGroups();
    private Gestures gestures;
    Features features;
    private final Map<UUID,Integer> inputTick = new HashMap<>();
    private final Map<UUID, Long> lastPing = new HashMap<>();
    private final Map<UUID, Frame> sent = new HashMap<>();
    private Board board;
    private long lifetime, cooldown;
    private int range, cycles;
    private boolean fallback;

    @Override public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        features = new Features(getConfig());
        if (!features.enabled) { getServer().getPluginManager().disablePlugin(this); return; }
        lifetime = Math.clamp(getConfig().getInt("lifetime-seconds", 15), 1, 300) * 1_000_000_000L;
        cooldown = Math.clamp(getConfig().getInt("cooldown-ms", 600), 150, 10000) * 1_000_000L;
        range = Math.clamp(getConfig().getInt("aim-distance", 96), 8, 256);
        board = new Board(Math.clamp(getConfig().getInt("max-per-player", 3), 1, 10));
        fallback = getConfig().getBoolean("actionbar-fallback", true);
        var service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) throw new IllegalStateException("Simple Voice Chat API unavailable");
        service.registerPlugin(groups);
        gestures = new Gestures(this, groups, new CoopEffects(this));
        getServer().getPluginManager().registerEvents(gestures, this);
        getServer().getPluginManager().registerEvents(gestures.downed, this);
        getServer().getPluginManager().registerEvents(this, this);
        var channels = getServer().getMessenger();
        channels.registerIncomingPluginChannel(this, REQUEST, this);
        channels.registerIncomingPluginChannel(this, TrialWire.INPUT, this);
        channels.registerOutgoingPluginChannel(this, TrialWire.DISPLAY);
        channels.registerOutgoingPluginChannel(this, SYNC);
        channels.registerOutgoingPluginChannel(this, CoopWire.CHANNEL);
        getServer().getScheduler().runTaskTimer(this, gestures::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, this::sync, 1L, 3L);
    }

    private Room room(Player player) {
        UUID group = groups.group(player);
        return group == null || !player.hasPermission("voicepings.use") || player.isDead() ? null : new Room(group, player.getWorld().getUID());
    }

    private boolean modded(Player p) { return p.getListeningPluginChannels().contains(SYNC); }

    private void sync() {
        var online = getServer().getOnlinePlayers();
        Map<UUID, Room> members = new HashMap<>();
        for (Player p : online) members.put(p.getUniqueId(), room(p));
        var marks = board.update(System.nanoTime(), members, this::track);
        boolean heartbeat = ++cycles % 13 == 0;
        for (Player p : online) {
            UUID id = p.getUniqueId();
            if (p.getListeningPluginChannels().contains(TrialWire.DISPLAY) && (heartbeat || !sent.containsKey(id)))
                gestures.hello(p);
            if (!modded(p)) { sent.remove(id); continue; }
            Room room = members.get(id);
            Frame next = room == null || (!features.pings && !features.sos) ? Frame.OFF : new Frame(true, gestures.downed.withSOS(p,room.group(),marks.getOrDefault(room, List.of())));
            if (!next.equals(sent.get(id)) || (heartbeat && next.enabled())) {
                p.sendPluginMessage(this, SYNC, encode(next));
                sent.put(id, next);
            }
        }
    }

    private Point track(Ping ping) {
        Player owner = getServer().getPlayer(ping.owner());
        if (owner == null) return null;
        var target = owner.getWorld().getEntity(ping.target());
        if (!(target instanceof Mob mob) || !visible(owner, mob)) return null;
        return point(mob.getLocation());
    }

    private boolean visible(Player player, Mob mob) {
        return mob.isValid() && !mob.isDead() && !mob.isInvisible() && player.canSee(mob) && mob.isTrackedBy(player);
    }

    private static Point point(Location l) { return new Point(l.getBlockX(), l.getBlockY(), l.getBlockZ()); }

    @Override public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (TrialWire.INPUT.equals(channel)) {
            if (data.length!=1 || !player.getListeningPluginChannels().contains(TrialWire.DISPLAY)) return;
            int tick=Bukkit.getCurrentTick();
            if (Objects.equals(inputTick.put(player.getUniqueId(),tick),tick)) return;
            switch (data[0]) {
                case TrialWire.USE, TrialWire.GESTURE -> gestures.contextClick(player,data[0]==TrialWire.USE);
                case TrialWire.TAP -> gestures.trials.tap(player);
                case TrialWire.CANCEL -> gestures.cancel(player);
            }
            return;
        }
        if (!REQUEST.equals(channel) || !modded(player)) return;
        Point map;
        try { map = readRequest(data); } catch (IllegalArgumentException ignored) { return; }
        ping(player, map);
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        if (cmd.getName().equalsIgnoreCase("hand")) {
            if (args.length==1 && args[0].equalsIgnoreCase("cancel")) { gestures.cancel(player); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("tap")) { gestures.trials.tap(player); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("streak")) { gestures.trials.showStreak(player); return true; }
            if (!gestures.use(player, null, true)) player.sendActionBar(Component.text("Нужна пустая рука и игрок в прицеле до 3,5 м"));
            return true;
        }
        if (args.length == 0) ping(player, null);
        else if (args.length == 1 && args[0].equalsIgnoreCase("clear")) {
            board.clear(player.getUniqueId());
            player.sendActionBar(Component.text("Свои метки убраны"));
        } else return false;
        return true;
    }

    void ping(Player player, Point map) {
        if (!features.pings || (map!=null && !features.map)) return;
        if (gestures.downed.down(player) || player.isDead()) return;
        long now = System.nanoTime();
        UUID owner = player.getUniqueId();
        Long last = lastPing.get(owner);
        if (last != null && now - last < cooldown) return;
        lastPing.put(owner, now);
        Room room = room(player);
        if (room == null) {
            player.sendActionBar(Component.text("Подключись к группе Simple Voice Chat"));
            return;
        }
        World world = player.getWorld();
        Mob mob = null;
        Point pos;
        if (map != null) {
            // The map can refer to distant, unloaded terrain. Never load it for a marker.
            if (Math.abs((long) map.x()) >= 30000000 || Math.abs((long) map.z()) >= 30000000
                    || (map.y() != UNKNOWN_Y && (map.y() < world.getMinHeight() || map.y() >= world.getMaxHeight()))
                    || !world.getWorldBorder().isInside(new Location(world, map.x()+0.5, 0, map.z()+0.5))) {
                player.sendActionBar(Component.text("Точка за границей мира"));
                return;
            }
            pos = map;
        } else {
            Location eye = player.getEyeLocation();
            var direction = eye.getDirection();
            int distance = range;
            for (int i = 1; i <= range; i++) {
                int cx = (int)Math.floor(eye.getX() + direction.getX()*i) >> 4;
                int cz = (int)Math.floor(eye.getZ() + direction.getZ()*i) >> 4;
                if (!world.isChunkLoaded(cx, cz) || !player.isChunkSent(Chunk.getChunkKey(cx, cz))) {
                    distance = i-1;
                    break;
                }
            }
            var hit = distance < 1 ? null : world.rayTrace(eye, direction, distance, FluidCollisionMode.NEVER,
                    true, 0.12, e -> e instanceof Mob m && visible(player, m));
            if (hit != null && hit.getHitEntity() instanceof Mob m) {
                mob = m;
                pos = point(m.getLocation());
            } else if (hit != null && hit.getHitBlock() != null) pos = point(hit.getHitBlock().getLocation());
            else {
                player.sendActionBar(Component.text("Наведи прицел на моба или блок в пределах " + range + " м"));
                return;
            }
        }
        String type = mob == null ? "" : mob.getType().getKey().getKey();
        var ping = board.add(room, owner, mob == null ? null : mob.getUniqueId(), now+lifetime, pos, player.getName(), type);
        if (fallback) notifyGroup(ping, world);
    }

    private void notifyGroup(Ping ping, World world) {
        var mark = ping.mark();
        var pt = mark.point();
        String y = pt.y() == UNKNOWN_Y ? "?" : Integer.toString(pt.y());
        var target = mark.mob().isEmpty() ? Component.text("Метка") : Component.translatable("entity.minecraft." + mark.mob());
        var message = Component.text(mark.author() + " → ", NamedTextColor.AQUA).append(target)
                .append(Component.text("  " + pt.x() + " " + y + " " + pt.z(), NamedTextColor.YELLOW));
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getWorld().equals(world) && modded(p)) continue;
            Room other = room(p);
            if (other != null && other.group().equals(ping.room().group()))
                p.sendActionBar(p.getWorld().equals(world) ? message : message.append(Component.text("  [" + world.getName() + "]")));
        }
    }

    @EventHandler public void changeWorld(PlayerChangedWorldEvent event) { forget(event.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent event) { forget(event.getPlayer()); }
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void death(PlayerDeathEvent event) { forget(event.getEntity()); }
    private void forget(Player p) {
        inputTick.remove(p.getUniqueId());
        gestures.trials.clearPlayer(p);
        gestures.forget(p);
        gestures.downed.forget(p);
        UUID id = p.getUniqueId();
        board.clear(id);
        lastPing.remove(id);
        sent.remove(id);
    }
    @Override public void onDisable() {
        if (gestures != null) for (Player p : getServer().getOnlinePlayers()) forget(p);
        if (isEnabled() && board != null && getServer().getMessenger().isOutgoingChannelRegistered(this, SYNC)) {
            for (Player p : getServer().getOnlinePlayers()) if (modded(p)) p.sendPluginMessage(this, SYNC, encode(Frame.OFF));
        }
    }
}
