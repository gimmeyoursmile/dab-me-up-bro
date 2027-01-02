package dev.dabmeupbro;

import java.util.*;
import java.util.function.Predicate;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import static dev.dabmeupbro.CoopWire.Kind.*;

final class CoopEffects {
    private final DabMeUpBro plugin;
    final PrivateGlow glow;
    final Features features;
    private final Map<UUID,BossBar> compasses=new HashMap<>();
    CoopEffects(DabMeUpBro plugin) {
        this.plugin = plugin;
        features=plugin.features;
        glow = new PrivateGlow(plugin.getLogger(),features.glow);
    }
    static boolean supports(Player p) { return DabMeUpBro.channel(p,CoopWire.CHANNEL)!=null; }
    void meter(Player p, int mode, int ticks, int value, int goal, int extra, String text) {
        if (!plugin.isEnabled() || !p.isOnline()) return;
        String destination=DabMeUpBro.channel(p,TrialWire.DISPLAY);
        if (destination!=null) {
            var status=new TrialWire(mode,ticks,value,goal,extra,features.flags);
            p.sendPluginMessage(plugin,destination,status.encode());
        } else if (text!=null) {
            var color=NamedTextColor.AQUA;
            if (mode==TrialWire.DAB) {
                if (value>=TrialWire.RED) color=NamedTextColor.RED;
                else if (value>TrialWire.HIGH) color=NamedTextColor.GOLD;
                else if (value>=TrialWire.GREEN) color=NamedTextColor.GREEN;
            }
            var line=Component.text(text,color);
            if (mode==TrialWire.DAB) line=line.append(Component.text(" • ")).append(tapKey());
            p.sendActionBar(line);
        }
    }
    Component tapKey() {
        return features.swapQte ? Component.keybind("key.swapOffhand") : Component.text("/hand tap");
    }

    static boolean parkourHud(Player p) { return p.getListeningPluginChannels().contains(ParkourWire.CHANNEL); }
    /** One persistent link per pair. Refreshes also reach players who arrive after the mount. */
    final class ParkourView {
        private final Set<Player> sent=new HashSet<>(), glowing=new HashSet<>();
        private final Player base;
        private final int id;
        ParkourView(Player base) { this.base=base; id=base.getEntityId(); }

        void show(ParkourWire.Kind kind,Player partner) {
            if (!plugin.isEnabled()) return;
            boolean launch=kind==ParkourWire.Kind.LAUNCH;
            int flags=features.flags & (TrialWire.ANIM|TrialWire.HUD|TrialWire.SOUND|TrialWire.PARTICLES);
            var packet=new ParkourWire(kind,id,partner.getEntityId(),flags).encode();
            var here=base.getLocation();
            var visible=new HashSet<Player>();
            var lit=new HashSet<Player>();
            for (var v:here.getWorld().getNearbyPlayers(here,32)) {
                if (v!=base && v!=partner) {
                    if (!v.canSee(base) || !v.canSee(partner) || v.getLocation().distanceSquared(here)>1024) continue;
                    if (kind==ParkourWire.Kind.READY && features.glow && Gestures.available(v)
                            && !v.isInsideVehicle() && Gestures.near(v,base)) {
                        lit.add(v);
                        if (glowing.add(v)) glow.show(v,base,true);
                    }
                    if (!features.animations && !launch) continue;
                }
                if (parkourHud(v)) {
                    v.sendPluginMessage(plugin,ParkourWire.CHANNEL,packet);
                    visible.add(v);
                } else if (launch) {
                    if (features.sounds) v.playSound(here,Sound.ENTITY_PLAYER_ATTACK_SWEEP,.65f,1.25f);
                    if (features.particles) v.spawnParticle(Particle.CLOUD,here.clone().add(0,.7,0),5,.17,.12,.17,.04);
                }
            }
            withdraw(visible,lit);
            sent.addAll(visible);
        }
        void clear() { withdraw(Set.of(),Set.of()); }
        private void withdraw(Set<Player> visible,Set<Player> lit) {
            glowing.removeIf(v->{
                if (lit.contains(v)) return false;
                glow.show(v,base,false);
                return true;
            });
            sent.removeIf(v->{
                if (visible.contains(v)) return false;
                if (plugin.isEnabled() && v.isOnline() && parkourHud(v))
                    v.sendPluginMessage(plugin,ParkourWire.CHANNEL,new ParkourWire(ParkourWire.Kind.CLEAR,id,id,0).encode());
                return true;
            });
        }
    }

    static boolean chainHud(Player p) { return p.getListeningPluginChannels().contains(ChainWire.CHANNEL); }
    // A single snapshot replaces the entire line, including both hands of a middle player.
    // Remember recipients to explicitly withdraw poses on group changes and detachments.
    final class ChainView {
        private final Set<Player> sent=new HashSet<>();
        private final Map<Player,Player> glowing=new HashMap<>();
        private final int root;
        ChainView(Player anchor) { root=anchor.getEntityId(); }

        void show(Chain<Player> line,float yaw,Predicate<Player> audience,Predicate<Player> eligible,
                  Predicate<Player> strong) {
            if (!plugin.isEnabled()) return;
            var players=line.members();
            var ids=players.stream().map(Player::getEntityId).toList();
            var here=line.anchor().getLocation();
            var tail=line.tail();
            var visible=new HashSet<Player>();
            var lit=new HashSet<Player>();
            int common=features.flags & (TrialWire.ANIM|TrialWire.HUD);
            boolean tired=!strong.test(line.anchor());
            var recipients=new LinkedHashSet<>(players);
            recipients.addAll(here.getWorld().getNearbyPlayers(here,32));
            for (var v:recipients) {
                if (!v.isOnline() || !audience.test(v)) continue;
                int index=players.indexOf(v);
                if (index<0) {
                    if (v.getLocation().distanceSquared(here)>1024
                            || players.stream().anyMatch(p->!v.canSee(p))) continue;
                    if (features.glow && line.mode()==TrialWire.ANCHOR && Gestures.near(v,tail)
                            && v.getLocation().distanceSquared(tail.getLocation())<=16 && eligible.test(v)) {
                        lit.add(v);
                        Player previous=glowing.put(v,tail);
                        if (previous!=tail) {
                            if (previous!=null) glow.show(v,previous,false);
                            glow.show(v,tail,true);
                        }
                    }
                    if (!features.animations || !chainHud(v)) continue;
                }
                int flags=common;
                if (index>=0 && tired) flags|=ChainWire.ANCHOR_TIRED;
                if (index>=0 && !strong.test(v)) flags|=ChainWire.TIRED;
                var state=index<0 ? new ChainWire(line.mode(),yaw,line.lifted(),0,0,0,0,TrialWire.ANIM,ids)
                        : new ChainWire(line.mode(),yaw,line.lifted(),line.percent(),line.cps(),line.goal(),line.own(v),flags,ids);
                if (chainHud(v)) {
                    v.sendPluginMessage(plugin,ChainWire.CHANNEL,state.encode());
                    visible.add(v);
                } else if (index>=0) {
                    // Including 3.3 clients: a v3 ANCHOR/LIFT packet would draw a bogus countdown.
                    var text=Component.text(state.status(index),NamedTextColor.AQUA);
                    if (!tired && strong.test(v) && (line.mode()==TrialWire.LIFT || (line.mode()==TrialWire.ANCHOR && index==0 && line.count()>0)))
                        text=text.append(Component.text(" • ")).append(tapKey()).append(Component.text(" — тяни!"));
                    else if (line.mode()==TrialWire.ANCHOR) text=text.append(Component.text(" • /hand cancel"));
                    v.sendActionBar(text);
                }
            }
            withdraw(visible,lit);
            sent.addAll(visible);
        }
        void clear() { withdraw(Set.of(),Set.of()); }
        private void withdraw(Set<Player> visible,Set<Player> lit) {
            glowing.entrySet().removeIf(e->{
                if (lit.contains(e.getKey())) return false;
                glow.show(e.getKey(),e.getValue(),false);
                return true;
            });
            sent.removeIf(v->{
                if (visible.contains(v)) return false;
                if (plugin.isEnabled() && v.isOnline() && chainHud(v))
                    v.sendPluginMessage(plugin,ChainWire.CHANNEL,ChainWire.clear(root).encode());
                return true;
            });
        }
    }

    // A vanilla boss bar is private to its recipient and leaves the action bar for interactions.
    void compass(Player p, Wire.Mark mark) {
        var id=p.getUniqueId();
        if (mark==null) {
            var previous=compasses.remove(id);
            if (previous!=null) p.hideBossBar(previous);
            return;
        }
        var pt=mark.point();
        String dir=Compatibility.direction(pt,p.getX(),p.getY(),p.getZ(),p.getYaw());
        long meters=Math.round(Compatibility.distance(pt,p.getX(),p.getY(),p.getZ()));
        boolean sos=CoopWire.SOS.equals(mark.mob());
        var color=sos ? BossBar.Color.RED : BossBar.Color.BLUE;
        var name=Component.text(dir+"  "+meters+" м • "+Compatibility.target(mark)+" • "+mark.author(),
                sos ? NamedTextColor.RED : NamedTextColor.AQUA);
        var bar=compasses.get(id);
        if (bar==null) {
            bar=BossBar.bossBar(name,1f,color,BossBar.Overlay.PROGRESS);
            compasses.put(id,bar);
            p.showBossBar(bar);
        } else {
            if (!bar.name().equals(name)) bar.name(name);
            if (bar.color()!=color) bar.color(color);
        }
    }
    void send(Player p, CoopWire e) {
        if (!plugin.isEnabled() || !p.isOnline()) return;
        String destination=DabMeUpBro.channel(p,CoopWire.CHANNEL);
        if (destination!=null) p.sendPluginMessage(plugin,destination,e.encode());
    }
    void scene(CoopWire.Kind kind, Player a, Player b, int duration) {
        scene(kind,a,b,duration,0);
    }
    void scene(CoopWire.Kind kind, Player a, Player b, int duration, int power) {
        scene(kind,a,b,duration,power,viewer -> true);
    }
    void scene(CoopWire.Kind kind, Player a, Player b, int duration, int power, Predicate<Player> audience) {
        var packet = new CoopWire(kind, a.getEntityId(), b.getEntityId(), duration, power*70/100);
        if (kind == STOP) {
            Set<UUID> delivered = new HashSet<>();
            for (Player center : List.of(a,b)) {
                if (!center.isOnline()) continue;
                for (Player viewer : center.getWorld().getNearbyPlayers(center.getLocation(), 32)) {
                    if (viewer.getLocation().distanceSquared(center.getLocation()) > 1024
                            || !viewer.canSee(center) || !audience.test(viewer)) continue;
                    if (delivered.add(viewer.getUniqueId()) && supports(viewer)) send(viewer,packet);
                }
            }
            for (Player target : List.of(a,b)) {
                if (target.isOnline() && delivered.add(target.getUniqueId())
                        && supports(target) && audience.test(target)) send(target,packet);
            }
            return;
        }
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
            if (viewer.getLocation().distanceSquared(center) > 1024 || !viewer.canSee(a) || !viewer.canSee(b) || !audience.test(viewer)) continue;
            if (supports(viewer)) send(viewer, packet);
            else if (kind == DAB_CLAP || kind == DAB_OVERLOAD || kind == PULL) {
                boolean knockback = kind != PULL;
                if (features.sounds) viewer.playSound(center, knockback ? Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK : Sound.BLOCK_NOTE_BLOCK_PLING, .5f+power*.008f, kind == DAB_OVERLOAD ? 1.1f : 1.3f);
                if (features.particles) {
                    viewer.spawnParticle(Particle.CRIT, center.clone().add(0,1.3,0), 5+power/5+(kind == DAB_OVERLOAD ? 4 : 0), .25,.15,.25,.06);
                    if (kind == DAB_OVERLOAD) viewer.spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(0,1.3,0), 8, .3,.2,.3,.08);
                }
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
        private final Map<UUID,Entity> viewers = new HashMap<>();
        private Entity sign, legacy;
        private final Player victim;
        Beacon(Player p) { victim = p; }
        private void prepare(Entity e) {
            e.setVisibleByDefault(false);
            e.setPersistent(false);
            e.setInvulnerable(true);
        }
        private Entity place(Entity current, boolean simple) {
            var loc=victim.getLocation().add(0, simple ? .95 : 1.25, 0);
            if (current!=null && current.isValid()) {
                if (current.getWorld()!=loc.getWorld() || current.getLocation().distanceSquared(loc)>.0025) current.teleport(loc);
                return current;
            }
            if (simple) return loc.getWorld().spawn(loc, ArmorStand.class, stand -> {
                prepare(stand);
                stand.setVisible(false);
                stand.setMarker(true);
                stand.setGravity(false);
                stand.setCollidable(false);
                stand.setCanPickupItems(false);
                stand.customName(Component.text("SOS • "+victim.getName(),NamedTextColor.RED));
                stand.setCustomNameVisible(true);
            });
            return loc.getWorld().spawn(loc, TextDisplay.class, d -> {
                prepare(d);
                d.setBillboard(Display.Billboard.CENTER);
                d.setSeeThrough(true);
                d.setShadowed(true);
                d.setTeleportDuration(3);
                d.text(Component.text("SOS • Нужна помощь\n" + victim.getName(), NamedTextColor.RED));
            });
        }
        void update(UUID originalGroup, VoiceGroups groups) {
            boolean grouped = originalGroup.equals(groups.group(victim));
            boolean usedSign=false, usedLegacy=false;
            for (var p : Bukkit.getOnlinePlayers()) {
                boolean allowed = grouped && p != victim && !p.isDead() && p.getWorld() == victim.getWorld()
                        && p.canSee(victim) && originalGroup.equals(groups.group(p));
                if (!allowed) { drop(p); continue; }
                boolean simple=features.legacySos && !supports(p);
                if (simple && !usedLegacy) { legacy=place(legacy,true); usedLegacy=true; }
                if (!simple && !usedSign) { sign=place(sign,false); usedSign=true; }
                Entity next=simple ? legacy : sign;
                if (viewers.get(p.getUniqueId())==next) continue;
                drop(p);
                if (next.isValid()) {
                    p.showEntity(plugin,next);
                    viewers.put(p.getUniqueId(),next);
                }
            }
            if (!usedLegacy && legacy!=null) { legacy.remove(); legacy=null; }
            if (!usedSign && sign!=null) { sign.remove(); sign=null; }
        }
        void drop(Player p) {
            var previous=viewers.remove(p.getUniqueId());
            if (previous!=null && previous.isValid()) p.hideEntity(plugin,previous);
        }
        void remove() {
            if (sign != null) sign.remove();
            if (legacy != null) legacy.remove();
            viewers.clear();
        }
    }
}
