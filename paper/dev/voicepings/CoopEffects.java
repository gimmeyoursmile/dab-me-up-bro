package dev.voicepings;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import static dev.voicepings.CoopWire.Kind.*;

final class CoopEffects {
    private final VoicePings plugin;
    final PrivateGlow glow;
    final Features features;
    CoopEffects(VoicePings plugin) {
        this.plugin = plugin;
        features=plugin.features;
        glow = new PrivateGlow(plugin.getLogger(),features.glow);
    }
    static boolean supports(Player p) { return p.getListeningPluginChannels().contains(CoopWire.CHANNEL); }
    void meter(Player p, int mode, int ticks, int value, int goal, int extra, String text) {
        if (!plugin.isEnabled() || !p.isOnline()) return;
        if (p.getListeningPluginChannels().contains(TrialWire.DISPLAY)) {
            var status=new TrialWire(mode,ticks,value,goal,extra,features.flags);
            p.sendPluginMessage(plugin,TrialWire.DISPLAY,status.encode());
        } else if (text!=null) p.sendActionBar(Component.text(text,NamedTextColor.AQUA));
    }
    void send(Player p, CoopWire e) {
        if (plugin.isEnabled() && p.isOnline() && supports(p)) p.sendPluginMessage(plugin, CoopWire.CHANNEL, e.encode());
    }
    void scene(CoopWire.Kind kind, Player a, Player b, int duration) {
        scene(kind,a,b,duration,0);
    }
    void scene(CoopWire.Kind kind, Player a, Player b, int duration, int power) {
        var packet = new CoopWire(kind, a.getEntityId(), b.getEntityId(), duration, power*70/100);
        if (kind == REVIVE || kind == SAVED) {
            for (Player p : List.of(a,b)) {
                send(p,packet);
                if (kind == SAVED && !supports(p)) {
                    if (features.sounds) p.playSound(p.getLocation(),Sound.ENTITY_PLAYER_LEVELUP,.65f,1.4f);
                    if (features.particles) p.spawnParticle(Particle.HEART,b.getLocation().add(0,1,0),6,.3,.2,.3,0);
                }
            }
            return;
        }
        var center = a.getLocation();
        for (var viewer : a.getWorld().getNearbyPlayers(center, 32)) {
            if (viewer.getLocation().distanceSquared(center) > 1024 || !viewer.canSee(a) || !viewer.canSee(b)) continue;
            if (supports(viewer)) send(viewer, packet);
            else if (kind == DAB_CLAP || kind == PULL) {
                if (features.sounds) viewer.playSound(center, kind == DAB_CLAP ? Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK : Sound.BLOCK_NOTE_BLOCK_PLING, .5f+power*.008f, 1.3f);
                if (features.particles) viewer.spawnParticle(Particle.CRIT, center.clone().add(0,1.3,0), 5+power/5,.25,.15,.25,.06);
            }
        }
    }
    void status(Player p, CoopWire.Kind kind, int left, int progress, String text) {
        if (supports(p) && features.hud) send(p, new CoopWire(kind, p.getEntityId(), 0, left, progress));
        else p.sendActionBar(Component.text(text, kind == BLEED ? NamedTextColor.RED : NamedTextColor.AQUA));
    }
    void hide(Player p) {
        if (p.isOnline()) status(p, HIDE, 0, 0, "");
    }

    final class Beacon {
        final Set<UUID> viewers = new HashSet<>();
        private TextDisplay sign;
        private final Player victim;
        Beacon(Player p) { victim = p; }
        void update(UUID originalGroup, VoiceGroups groups) {
            var loc = victim.getLocation().add(0, 1.25, 0);
            if (sign == null || !sign.isValid()) {
                viewers.clear();
                sign = loc.getWorld().spawn(loc, TextDisplay.class, d -> {
                    d.setVisibleByDefault(false);
                    d.setPersistent(false);
                    d.setInvulnerable(true);
                    d.setBillboard(Display.Billboard.CENTER);
                    d.setSeeThrough(true);
                    d.setShadowed(true);
                    d.setTeleportDuration(3);
                    d.text(Component.text("SOS • Нужна помощь\n" + victim.getName(), NamedTextColor.RED));
                });
            } else if (sign.getWorld() != loc.getWorld() || sign.getLocation().distanceSquared(loc) > .0025) sign.teleport(loc);
            boolean grouped = originalGroup.equals(groups.group(victim));
            for (var p : Bukkit.getOnlinePlayers()) {
                boolean allowed = grouped && p != victim && !p.isDead() && p.getWorld() == loc.getWorld()
                        && p.canSee(victim) && originalGroup.equals(groups.group(p));
                if (allowed && viewers.add(p.getUniqueId())) p.showEntity(plugin, sign);
                if (!allowed) drop(p);
            }
        }
        void drop(Player p) {
            if (viewers.remove(p.getUniqueId()) && sign != null && sign.isValid()) p.hideEntity(plugin, sign);
        }
        void remove() {
            if (sign != null) sign.remove();
            viewers.clear();
        }
    }
}
