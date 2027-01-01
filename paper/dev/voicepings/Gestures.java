package dev.voicepings;

import io.papermc.paper.entity.LookAnchor;
import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;
import static dev.voicepings.CoopWire.Kind.*;

final class Gestures implements Listener {
    private final VoiceGroups groups;
    private final CoopEffects fx;
    final Downed downed;
    final Trials trials;
    private final VoicePings plugin;
    private record Pair(Player a, Player b, CoopRules.Action action, int end, Location landing) {
        boolean has(Player p) { return a == p || b == p; }
    }
    private final Set<Pair> offers = new HashSet<>(), active = new HashSet<>();
    private final Map<UUID, Integer> cooldown = new HashMap<>();
    private final Map<UUID, Integer> safeFall = new HashMap<>();
    private int now;

    Gestures(VoicePings plugin, VoiceGroups groups, CoopEffects fx) {
        this.groups = groups;
        this.plugin=plugin;
        this.fx = fx;
        downed = new Downed(plugin, groups, fx, this);
        trials = new Trials(this,fx,groups);
    }

    static boolean available(Player p) {
        return p.isOnline() && !p.isDead() && p.getHealth() > 0 && p.getGameMode() != GameMode.SPECTATOR;
    }
    static boolean freeHand(Player p) { return p.getInventory().getItemInMainHand().isEmpty() && !p.hasActiveItem(); }
    static boolean crouching(Player p) { return p.isSneaking() || p.getCurrentInput().isSneak(); }
    boolean occupied(Player p) {
        return downed.down(p) || downed.helping(p) || trials.busy(p)
                || offers.stream().anyMatch(o -> o.has(p)) || active.stream().anyMatch(o -> o.has(p));
    }
    static boolean near(Player a, Player b) {
        double dx = a.getX()-b.getX(), dz = a.getZ()-b.getZ();
        return a != b && a.getWorld() == b.getWorld() && a.canSee(b) && b.canSee(a)
                && CoopRules.near(a.getY()-b.getY(), dx*dx+dz*dz);
    }
    static boolean aiming(Player a, Player b, double tolerance) {
        Location eye = a.getEyeLocation();
        var direction = eye.getDirection();
        var hit = b.getBoundingBox().expand(tolerance).rayTrace(eye.toVector(), direction, 5.3);
        if (hit == null) return false;
        double reach = hit.getHitPosition().distance(eye.toVector());
        return reach < .05 || a.getWorld().rayTraceBlocks(eye, direction, reach, FluidCollisionMode.NEVER, true) == null;
    }
    private boolean ready(Player p) {
        return available(p) && !p.isInsideVehicle() && !p.isSleeping() && !p.isGliding() && !p.isFlying()
                && !downed.down(p) && !downed.helping(p) && !trials.busy(p) && active.stream().noneMatch(pair -> pair.has(p));
    }
    private Player find(Player p, boolean command) {
        return p.getWorld().getNearbyPlayers(p.getLocation(), 3.5).stream()
                .filter(q -> available(q) && near(p,q) && (command || groups.same(p,q) || offers.stream().anyMatch(o -> o.a == q && o.b == p)))
                .filter(q -> aiming(p,q,.24))
                .min(Comparator.comparingDouble(q -> q.getLocation().distanceSquared(p.getLocation()))).orElse(null);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void entity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (downed.down(p)) { e.setCancelled(true); return; }
        if (fx.features.rightClick && !e.isCancelled() && e.getHand() == EquipmentSlot.HAND && e.getRightClicked() instanceof Player q
                && use(p, q, false)) e.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (downed.down(p)) {
            if (e.getAction() != Action.PHYSICAL) e.setCancelled(true);
            return;
        }
        if (!fx.features.rightClick || e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) return;
        if (e.getClickedBlock() != null && e.getClickedBlock().getState(false) instanceof org.bukkit.inventory.InventoryHolder) return;
        if (use(p, null, false)) e.setCancelled(true);
    }

    void hello(Player p) { fx.meter(p,TrialWire.IDLE,0,0,1,0,null); }
    void contextClick(Player p,boolean allowPing) {
        if (!available(p) || downed.down(p)) return;
        Player q=find(p,true);
        if (q!=null && allowPing) {
            var eye=p.getEyeLocation();
            var hit=p.getWorld().rayTrace(eye,eye.getDirection(),5.3,FluidCollisionMode.NEVER,true,.1,
                    e -> e==q || (e instanceof org.bukkit.entity.Mob m && !m.isInvisible() && p.canSee(m)));
            if (hit!=null && hit.getHitEntity() instanceof org.bukkit.entity.Mob) { plugin.ping(p,null); return; }
        }
        if (q==null) { if (allowPing && !trials.busy(p)) plugin.ping(p,null); return; }
        if (!use(p,q,true,true)) p.sendActionBar(Component.text("Не получается. Для уступа присядь, для спасения освободи руку"));
    }
    boolean use(Player p,Player direct,boolean command) { return use(p,direct,command,false); }
    private boolean use(Player p, Player direct, boolean command, boolean middle) {
        if ((!ready(p) && !trials.tail(p)) || (!middle && !freeHand(p))) return false;
        Player q = direct == null ? find(p, command) : direct;
        if (q == null || !available(q) || !near(p,q) || !aiming(p,q,.28)) return false;
        if (trials.tail(p) || trials.tail(q)) {
            if (offers.stream().anyMatch(o -> o.has(p) || o.has(q))) return false;
            return trials.link(p,q,ready(p),ready(q));
        }
        if (downed.down(q)) {
            if (!groups.same(p,q)) return false;
            withdraw(p);
            return downed.start(p,q);
        }
        if (!ready(q) || cooldown.containsKey(p.getUniqueId()) || cooldown.containsKey(q.getUniqueId())) return false;
        Pair response = offers.stream().filter(o -> o.a == q && o.b == p).findFirst().orElse(null);
        if (response != null) {
            if (context(q,p) != response.action) { withdraw(p); return false; }
            withdraw(p);
            if (response.action == CoopRules.Action.CLAP) {
                if (fx.features.dabQte) trials.dab(q,p); else clap(q,p,Challenge.Outcome.PLAIN,30);
            } else if (fx.features.pullQte || fx.features.chains) trials.lift(q,p);
            else pull(q,p);
            return true;
        }
        var action = context(p,q);
        if (action == CoopRules.Action.NONE || offers.stream().anyMatch(o -> o.has(p) || o.has(q))) return false;
        boolean lift = action == CoopRules.Action.PULL;
        if (lift ? !fx.features.pull || !crouching(p) : !fx.features.dab) return false;
        offers.add(new Pair(p,q,action,now+140,null));
        fx.glow.show(q,p,true);
        fx.scene(lift ? REACH_DOWN : REACH,p,q,140);
        p.sendActionBar(Component.text("Рука протянута • 7 с"));
        q.sendActionBar(Component.text(p.getName() + (lift ? " тянет руку с уступа" : " • Дай пять!") + " • Ответь жестом или /hand"));
        return true;
    }
    private CoopRules.Action context(Player high, Player low) {
        double h = high.getY() - low.getY();
        if (h < 1.5 || h > 3.5) return CoopRules.action(h, false);
        Vector delta = low.getLocation().subtract(high.getLocation()).toVector().setY(0);
        if (delta.lengthSquared() < .15 || !supported(high) || !supported(low)) return CoopRules.Action.NONE;
        Location edge = high.getLocation().add(delta.normalize().multiply(.85)).subtract(0,.15,0);
        return CoopRules.action(h, edge.getBlock().isPassable() && edge.subtract(0,1,0).getBlock().isPassable());
    }
    static boolean supported(Player p) {
        return p.collidesAt(p.getLocation().subtract(0,.08,0));
    }
    void clap(Player a, Player b, Challenge.Outcome result, int power) {
        a.lookAt(b, LookAnchor.EYES, LookAnchor.EYES);
        b.lookAt(a, LookAnchor.EYES, LookAnchor.EYES);
        active.add(new Pair(a,b,CoopRules.Action.CLAP,now+20,null));
        for (Player p : List.of(a,b)) {
            int streak=trials.streak(p);
            if (fx.features.animations) p.swingMainHand();
            if (result==Challenge.Outcome.PERFECT && fx.features.regen) p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,50,0));
            p.sendActionBar(Component.text(switch(result) {
                case PLAIN -> "Дай пять!";
                case PERFECT -> "В ритме!"+(streak>0 ? " • Серия ×"+streak : "");
                case OVERLOAD -> "Передружба!";
            }));
            cooldown.put(p.getUniqueId(),now+60);
        }
        fx.scene(DAB_CLAP,a,b,20,power);
    }
    void pull(Player high, Player low) {
        Location start = low.getLocation();
        Location end = high.getLocation();
        Vector dir = end.toVector().subtract(start.toVector()).setY(0).normalize();
        // Aim behind the helper where possible; don't pull into a ceiling or a hole.
        Location landing = null;
        for (double offset : new double[]{.85, .45, 0}) {
            Location candidate = end.clone().add(dir.clone().multiply(offset));
            if (!low.collidesAt(candidate) && low.collidesAt(candidate.clone().subtract(0,.15,0))
                    && candidate.getWorld().getWorldBorder().isInside(candidate)) { landing = candidate; break; }
        }
        if (landing == null || !clearArc(low,start,landing)) {
            high.sendActionBar(Component.text("Нет места для подсадки"));
            low.sendActionBar(Component.text("Нет места для подсадки"));
            return;
        }
        active.add(new Pair(high,low,CoopRules.Action.PULL,now+18,landing));
        safeFall.put(low.getUniqueId(),now+36);
        low.setFallDistance(0);
        low.setVelocity(new Vector(0,.66,0));
        fx.scene(PULL,high,low,18);
    }
    private boolean clearArc(Player p, Location from, Location to) {
        Location peak = from.clone();
        peak.setY(to.getY()+.45);
        Location above = to.clone().add(0,.45,0);
        for (int i=1; i<=16; i++) {
            double t = i/16.0;
            if (p.collidesAt(from.clone().add(peak.clone().subtract(from).toVector().multiply(t)))
                    || p.collidesAt(peak.clone().add(above.clone().subtract(peak).toVector().multiply(t)))) return false;
        }
        return true;
    }
    private boolean advance(Pair pair) {
        Player p = pair.b;
        Location pos = p.getLocation();
        Vector delta = pair.landing.toVector().subtract(pos.toVector());
        double rise = delta.getY();
        delta.setY(0);
        if (delta.lengthSquared() > 25 || Math.abs(rise) > 4) return false;
        p.setFallDistance(0);
        if (rise > .03 && pair.end-now > 7) {
            p.setVelocity(new Vector(0,Math.min(.66, rise*.46+.18),0));
        } else {
            if (delta.lengthSquared() < .08) { p.setVelocity(new Vector(0,-.06,0)); return false; }
            if (delta.length() > .48) delta.normalize().multiply(.48);
            delta.setY(Math.clamp((rise+.25)*.4,-.15,.18));
            if (p.collidesAt(pos.clone().add(delta))) return false;
            p.setVelocity(delta);
        }
        return true;
    }
    boolean protectFall(Player p) { return safeFall.remove(p.getUniqueId()) != null; }
    void insure(Player p) { safeFall.put(p.getUniqueId(),now+36); p.setFallDistance(0); }
    void cancel(Player p) { withdraw(p); trials.end(p); }
    @EventHandler public void jumpInput(PlayerInputEvent e) { trials.jump(e.getPlayer(),e.getInput().isJump()); }
    @EventHandler public void jump(com.destroystokyo.paper.event.player.PlayerJumpEvent e) {
        if (trials.busy(e.getPlayer())) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void message(org.bukkit.event.entity.PlayerDeathEvent e) { trials.death(e); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent || !e.hasChangedPosition()) return;
        if (trials.locked(e.getPlayer())) { e.setCancelled(true); return; }
        for (Pair pair : active) {
            if (pair.a == e.getPlayer() || (pair.action == CoopRules.Action.CLAP && pair.b == e.getPlayer())) {
                e.setCancelled(true);
                return;
            }
        }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) { forget(e.getPlayer()); }

    void tick() {
        now++;
        downed.tick(now);
        trials.tick(now);
        safeFall.entrySet().removeIf(e -> {
            Player p = Bukkit.getPlayer(e.getKey());
            return e.getValue() <= now || p == null || (e.getValue()-now < 31 && supported(p));
        });
        cooldown.values().removeIf(until -> now >= until);
        for (Pair o : List.copyOf(offers)) {
            if (o.end <= now || !ready(o.a) || !ready(o.b) || !near(o.a,o.b)) {
                withdraw(o.a);
            } else if (now%4 == 0) {
                fx.glow.show(o.b,o.a,true);
                if (fx.features.particles) o.b.spawnParticle(Particle.END_ROD, o.a.getEyeLocation().add(o.a.getEyeLocation().getDirection().multiply(.5)), 2,.09,.1,.09,.01);
            }
        }
        for (Pair pair : List.copyOf(active)) {
            if (now >= pair.end || !available(pair.a) || !available(pair.b) || pair.a.getWorld() != pair.b.getWorld()
                    || (pair.action == CoopRules.Action.PULL && !advance(pair))) {
                active.remove(pair);
                fx.scene(STOP,pair.a,pair.b,0);
            }
        }
    }
    private void withdraw(Player p) {
        offers.removeIf(pair -> {
            if (!pair.has(p)) return false;
            fx.glow.show(pair.b,pair.a,false);
            fx.scene(STOP,pair.a,pair.b,0);
            return true;
        });
    }
    void forget(Player p) {
        trials.end(p);
        withdraw(p);
        active.removeIf(pair -> {
            if (!pair.has(p)) return false;
            safeFall.remove(pair.b.getUniqueId());
            fx.scene(STOP,pair.a,pair.b,0);
            return true;
        });
        cooldown.remove(p.getUniqueId());
        safeFall.remove(p.getUniqueId());
    }
}
