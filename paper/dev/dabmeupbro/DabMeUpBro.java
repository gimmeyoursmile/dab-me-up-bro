package dev.dabmeupbro;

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
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import java.util.*;
import static dev.dabmeupbro.Board.*;
import static dev.dabmeupbro.Wire.*;

public final class DabMeUpBro extends JavaPlugin implements Listener, PluginMessageListener {
    private final VoiceGroups groups = new VoiceGroups();
    private Gestures gestures;
    private CoopEffects fx;
    private ClientUpdates updates;
    private final Set<UUID> quick=new HashSet<>();
    final Features features=new Features();
    private DabSettings settings;
    private final Map<UUID,Integer> inputTick = new HashMap<>();
    private final Map<UUID, Long> lastPing = new HashMap<>();
    private final Map<UUID, Frame> sent = new HashMap<>();
    private Board board;
    private long lifetime, cooldown;
    private int range, cycles;
    private boolean fallback;

    @Override public void onEnable() {
        if (getServer().getPluginManager().getPlugin("VoicePings")!=null)
            throw new IllegalStateException("Убери старый JAR VoicePings перед запуском Dab Me Up Bro");
        var data=getDataFolder().toPath();
        try {
            Upgrade.copyConfig(data.resolveSibling("VoicePings").resolve("config.yml"),data.resolve("config.yml"));
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Не удалось перенести config.yml",ex);
        }
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        applySettings();
        var service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) throw new IllegalStateException("Simple Voice Chat API unavailable");
        service.registerPlugin(groups);
        fx = new CoopEffects(this);
        gestures = new Gestures(this, groups, fx);
        settings=new DabSettings(this);
        getServer().getPluginManager().registerEvents(gestures, this);
        getServer().getPluginManager().registerEvents(gestures.downed, this);
        getServer().getPluginManager().registerEvents(this, this);
        var channels = getServer().getMessenger();
        for (String channel : List.of(REQUEST,TrialWire.INPUT)) {
            channels.registerIncomingPluginChannel(this,channel,this);
            channels.registerIncomingPluginChannel(this,Compatibility.legacy(channel),this);
        }
        for (String channel : List.of(TrialWire.DISPLAY,SYNC,CoopWire.CHANNEL)) {
            channels.registerOutgoingPluginChannel(this,channel);
            channels.registerOutgoingPluginChannel(this,Compatibility.legacy(channel));
        }
        channels.registerOutgoingPluginChannel(this,ChainWire.CHANNEL);
        channels.registerOutgoingPluginChannel(this,ParkourWire.CHANNEL);
        channels.registerOutgoingPluginChannel(this,UpdateWire.OFFER);
        channels.registerOutgoingPluginChannel(this,UpdateWire.DATA);
        channels.registerIncomingPluginChannel(this,UpdateWire.GET,this);
        getServer().getScheduler().runTaskTimer(this, gestures::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, this::sync, 1L, 3L);
    }

    void applySettings() {
        boolean github=features.on(Setting.GITHUB);
        Object cache=features.value(Setting.CACHE);
        features.load(getConfig()::get);
        lifetime=features.integer(Setting.TIME)*1_000_000_000L;
        cooldown=features.integer(Setting.COOLDOWN)*1_000_000L;
        range=features.integer(Setting.RANGE);
        fallback=features.on(Setting.FALLBACK);
        int limit=features.integer(Setting.COUNT);
        if (board==null || !features.pings) board=new Board(limit);
        else board.limit(limit);
        if (!features.quickKey) quick.clear();
        if (updates!=null && (!features.on(Setting.UPDATES) || github!=features.on(Setting.GITHUB)
                || !Objects.equals(cache,features.value(Setting.CACHE)))) {
            updates.close(); updates=null;
        }
        if (updates==null && features.on(Setting.UPDATES)) updates=new ClientUpdates(this);
        if (gestures==null) return;
        gestures.refresh();
        sent.clear();
        for (var p:getServer().getOnlinePlayers()) {
            if (!features.compass) fx.compass(p,null);
            if (channel(p,TrialWire.DISPLAY)!=null) gestures.hello(p);
        }
    }

    private Room room(Player player) {
        UUID group = groups.group(player);
        return group == null || !canPing(player) || player.isDead() ? null : new Room(group, player.getWorld().getUID());
    }

    private boolean canPing(Player p) {
        return p.hasPermission("dabmeupbro.use") && (!p.isPermissionSet("voicepings.use") || p.hasPermission("voicepings.use"));
    }
    static String channel(Player p,String name) { return Compatibility.subscribed(p.getListeningPluginChannels(),name); }
    private boolean modded(Player p) { return channel(p,SYNC)!=null; }

    private void sync() {
        var online = getServer().getOnlinePlayers();
        Map<UUID, Room> members = new HashMap<>();
        for (Player p : online) members.put(p.getUniqueId(), room(p));
        var marks = board.update(System.nanoTime(), members, this::track);
        boolean heartbeat = ++cycles % 13 == 0;
        for (Player p : online) {
            UUID id = p.getUniqueId();
            if (updates!=null) updates.sync(p);
            if (channel(p,TrialWire.DISPLAY)!=null && (heartbeat || !sent.containsKey(id)))
                gestures.hello(p);
            Room room = members.get(id);
            String destination=channel(p,SYNC);
            boolean sync=destination!=null;
            boolean coop=CoopEffects.supports(p);
            var regular=room==null ? List.<Mark>of() : marks.getOrDefault(room,List.of());
            var all=room==null ? regular : gestures.downed.withSOS(p,room.group(),regular);
            if (features.compass) fx.compass(p,Compatibility.focus(all,sync,coop,p.getX(),p.getY(),p.getZ()));
            if (!sync) { sent.remove(id); continue; }
            Frame next = room == null || (!features.pings && !features.sos) ? Frame.OFF : new Frame(true, coop ? all : regular);
            if (!next.equals(sent.get(id)) || (heartbeat && next.enabled())) {
                p.sendPluginMessage(this, destination, encode(next));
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
        if (!features.enabled) return;
        if (UpdateWire.GET.equals(channel)) {
            if (updates!=null) updates.request(player,data);
            return;
        }
        if (TrialWire.INPUT.equals(channel) || Compatibility.legacy(TrialWire.INPUT).equals(channel)) {
            if (data.length!=1 || channel(player,TrialWire.DISPLAY)==null) return;
            // A quick release can arrive in the very same tick as the initial gesture.
            if (data[0]==TrialWire.RELEASE || data[0]==TrialWire.HOLD) {
                gestures.hold(player,data[0]==TrialWire.HOLD);
                return;
            }
            int tick=Bukkit.getCurrentTick();
            if (Objects.equals(inputTick.put(player.getUniqueId(),tick),tick)) return;
            switch (data[0]) {
                case TrialWire.USE, TrialWire.GESTURE -> gestures.contextClick(player,data[0]==TrialWire.USE);
                case TrialWire.STANCE -> gestures.stanceKey(player);
                case TrialWire.TAP -> gestures.tap(player);
                case TrialWire.CANCEL -> gestures.cancel(player);
            }
            return;
        }
        if (!(REQUEST.equals(channel) || Compatibility.legacy(REQUEST).equals(channel)) || !modded(player)) return;
        Point map;
        try { map = readRequest(data); } catch (IllegalArgumentException ignored) { return; }
        ping(player, map);
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        if (!features.enabled) { player.sendActionBar(Component.text("Dab Me Up Bro выключен")); return true; }
        if (cmd.getName().equalsIgnoreCase("vping") && !canPing(player)) {
            player.sendMessage(Component.text("Нет права на метки"));
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("hand")) {
            if (args.length==1 && args[0].equalsIgnoreCase("info")) { info(player); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("quick")) {
                if (!features.quickKey) { player.sendMessage(Component.text("Быстрая кнопка отключена на сервере")); return true; }
                if (quick.add(player.getUniqueId())) player.sendMessage(Component.text("Пустая рука + ")
                        .append(Component.keybind("key.swapOffhand")).append(Component.text(" — жест или пинг до выхода. Выключить: /hand quick")));
                else { quick.remove(player.getUniqueId()); player.sendMessage(Component.text("Быстрая кнопка выключена")); }
                return true;
            }
            if (args.length==1 && args[0].equalsIgnoreCase("cancel")) { gestures.cancel(player); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("tap")) { gestures.tap(player); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("streak")) { gestures.trials.showStreak(player); return true; }
            if (args.length!=0) return false;
            if (!gestures.use(player, null, true)) player.sendActionBar(Component.text("Нужна пустая рука и игрок в прицеле до 4 м"));
            return true;
        }
        if (args.length == 0) ping(player, null);
        else if (args.length == 1 && args[0].equalsIgnoreCase("clear")) {
            board.clear(player.getUniqueId());
            player.sendActionBar(Component.text("Свои метки убраны"));
        } else return false;
        return true;
    }

    private void info(Player p) {
        boolean hud=channel(p,TrialWire.DISPLAY)!=null;
        p.sendMessage(Component.text("Dab Me Up Bro • "+(hud?"клиентский QTE":"текстовый QTE")
                +" • "+(modded(p)?"метки Xaero":features.compass?"указатель":"без указателя")
                +" • группа Simple Voice Chat: "+(groups.group(p)!=null?"есть":"нет"),NamedTextColor.AQUA));
        p.sendMessage(Component.text("Пустая рука: /hand • Пинг: /vping • Отмена: /hand cancel"));
        if (features.shoulders) p.sendMessage(Component.text("ПКМ пустой рукой — на плечи • ")
                .append(Component.keybind("key.sneak")).append(Component.text(" — встать • прыжок или /hand tap")));
        if (features.boost) p.sendMessage(Component.text("Подсадка: присядь на ровном месте и /hand • Друг бежит на тебя спринтом"
                +(features.catchFalls ? " или падает сверху" : "")));
        p.sendMessage(Component.text("QTE: ").append(hud ? Component.text("кнопка Dab Me Up Bro") : fx.tapKey())
                .append(Component.text(features.quickKey ? " • /hand quick: "+(quick.contains(p.getUniqueId())?"вкл":"выкл") : "")));
        if (features.pull) p.sendMessage(Component.text("Цепочка: присядь на краю и /hand • Тянут все: ")
                .append(CoopEffects.chainHud(p) ? Component.text("кнопка QTE") : fx.tapKey()));
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void swap(PlayerSwapHandItemsEvent e) {
        var p=e.getPlayer();
        if (!Gestures.available(p) || gestures.downed.down(p) || gestures.downed.helping(p)) return;
        var action=gestures.trials.swap(p,quick.contains(p.getUniqueId()) && Gestures.freeHand(p));
        if (action==Compatibility.Swap.NORMAL) return;
        e.setCancelled(true);
        if (action==Compatibility.Swap.TAP) gestures.trials.tap(p);
        else gestures.contextClick(p,action==Compatibility.Swap.USE && features.pings && canPing(p));
    }

    void ping(Player player, Point map) {
        if (!features.pings || (map != null && !features.map)) return;
        if (gestures.crouching(player)) return;
        if (gestures.downed.down(player) || player.isDead()) return;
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
        UUID owner = player.getUniqueId();
        UUID target = mob == null ? null : mob.getUniqueId();
        if (board.removeMatching(room, owner, target, pos)) {
            sync();
            player.sendActionBar(Component.text("Метка убрана"));
            return;
        }
        long now = System.nanoTime();
        Long last = lastPing.get(owner);
        if (last != null && now - last < cooldown) return;
        lastPing.put(owner, now);
        String type = mob == null ? "" : mob.getType().getKey().getKey();
        var ping = board.add(room, owner, target, now+lifetime, pos, player.getName(), type);
        if (fallback) notifyGroup(ping, world);
    }

    private void notifyGroup(Ping ping, World world) {
        var mark = ping.mark();
        var pt = mark.point();
        String y = pt.y() == UNKNOWN_Y ? "?" : Integer.toString(pt.y());
        var target = Component.text(Compatibility.target(mark));
        var message = Component.text(mark.author() + " → ", NamedTextColor.AQUA).append(target)
                .append(Component.text("  " + pt.x() + " " + y + " " + pt.z(), NamedTextColor.YELLOW));
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getWorld().equals(world) && modded(p)) continue;
            Room other = room(p);
            if (other != null && other.group().equals(ping.room().group()) && !gestures.occupied(p))
                p.sendActionBar(p.getWorld().equals(world) ? message : message.append(Component.text("  [" + world.getName() + "]")));
        }
    }

    @EventHandler public void changeWorld(PlayerChangedWorldEvent event) { forget(event.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent event) {
        if (updates!=null) updates.quit(event.getPlayer().getUniqueId());
        quick.remove(event.getPlayer().getUniqueId());
        forget(event.getPlayer());
    }
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void death(PlayerDeathEvent event) { forget(event.getEntity()); }
    private void forget(Player p) {
        fx.compass(p,null);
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
        if (settings!=null) settings.close();
        if (updates!=null) updates.close();
        if (gestures != null) for (Player p : getServer().getOnlinePlayers()) forget(p);
        if (isEnabled() && board != null && getServer().getMessenger().isOutgoingChannelRegistered(this, SYNC)) {
            for (Player p : getServer().getOnlinePlayers()) {
                String destination=channel(p,SYNC);
                if (destination!=null) p.sendPluginMessage(this,destination,encode(Frame.OFF));
            }
        }
    }
}
