package dev.dabmeupbro;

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
import static dev.dabmeupbro.CoopWire.Kind.*;

final class Gestures implements Listener {
    private final VoiceGroups groups;
    private final CoopEffects fx;
    final Downed downed;
    final Trials trials;
    private final DabMeUpBro plugin;
    private record Pair(Player a, Player b, CoopRules.Action action, int end, Location landing) {
        boolean has(Player p) { return a == p || b == p; }
    }
    private static final class Offer {
        final Player actor, initialTarget;
        final CoopRules.Action action;
        final int end;
        final Set<UUID> viewers = new LinkedHashSet<>();
        Offer(Player actor, CoopRules.Action action, int end, Player initialTarget) {
            this.actor = actor; this.action = action; this.end = end; this.initialTarget = initialTarget;
        }
    }
    private record Pending(Player offerer, Player responder, int end) {}
    private static final int PENDING_TICKS = 6, OFFER_TICKS = 140;
    private final Map<UUID, Offer> offers = new LinkedHashMap<>();
    private final Set<Pair> active = new HashSet<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Integer> cooldown = new HashMap<>();
    private final Map<UUID, Integer> safeFall = new HashMap<>();
    private int now;

    Gestures(DabMeUpBro plugin, VoiceGroups groups, CoopEffects fx) {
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
    private boolean inPending(Player p) {
        return pending.values().stream().anyMatch(x -> x.offerer == p || x.responder == p);
    }
    boolean occupied(Player p) {
        return downed.down(p) || downed.helping(p) || trials.busy(p) || inPending(p)
                || offers.values().stream().anyMatch(o -> o.actor == p) || active.stream().anyMatch(o -> o.has(p));
    }
    static boolean near(Player a, Player b) {
        double dx = a.getX()-b.getX(), dz = a.getZ()-b.getZ();
        return a != b && a.getWorld() == b.getWorld() && a.canSee(b) && b.canSee(a)
                && CoopRules.near(a.getY()-b.getY(), dx*dx+dz*dz);
    }
    static boolean aiming(Player a, Player b, double tolerance) {
        Location eye = a.getEyeLocation();
        var direction = eye.getDirection();
        var hit = b.getBoundingBox().expand(tolerance).rayTrace(eye.toVector(), direction, 5.6);
        if (hit == null) return false;
        double reach = hit.getHitPosition().distance(eye.toVector());
        return reach < .05 || a.getWorld().rayTraceBlocks(eye, direction, reach, FluidCollisionMode.NEVER, true) == null;
    }
    private boolean ready(Player p) {
        return available(p) && !p.isInsideVehicle() && !p.isSleeping() && !p.isGliding() && !p.isFlying()
                && !downed.down(p) && !downed.helping(p) && !trials.busy(p) && !inPending(p)
                && active.stream().noneMatch(pair -> pair.has(p));
    }
    private boolean pendingTo(Player responder, Player offerer) {
        Pending x = pending.get(responder.getUniqueId());
        return x != null && x.offerer == offerer;
    }
    private Player find(Player p, boolean command) {
        return p.getWorld().getNearbyPlayers(p.getLocation(), 4.0).stream()
                .filter(q -> available(q) && near(p,q) && (command || groups.same(p,q)
                        || offers.containsKey(q.getUniqueId()) || pendingTo(p,q)))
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
        boolean sneak = crouching(p);
        Player q = find(p,true);
        if (q != null && allowPing && !sneak) {
            var eye=p.getEyeLocation();
            var hit=p.getWorld().rayTrace(eye,eye.getDirection(),5.6,FluidCollisionMode.NEVER,true,.1,
                    e -> e==q || (e instanceof org.bukkit.entity.Mob m && !m.isInvisible() && p.canSee(m)));
            if (hit!=null && hit.getHitEntity() instanceof org.bukkit.entity.Mob) { plugin.ping(p,null); return; }
        }
        if (q==null) {
            if (allowPing && !sneak && !occupied(p)) plugin.ping(p,null);
            return;
        }
        if (!use(p,q,true,true)) p.sendActionBar(Component.text(
                "Не получается. Для подсадки присядь и смотри на нижнего игрока; для спасения освободи руку"));
    }
    boolean use(Player p,Player direct,boolean command) { return use(p,direct,command,false); }
    private boolean use(Player p, Player direct, boolean command, boolean middle) {
        boolean pullOnly = middle && crouching(p);
        Player q = direct == null ? find(p, command) : direct;
        Pending waiting = pending.get(p.getUniqueId());
        if (waiting != null) {
            if (now < waiting.end && q == waiting.offerer && !pullOnly && available(p) && available(q)
                    && near(p,q) && aiming(p,q,.28) && pendingValid(waiting)) {
                pending.remove(p.getUniqueId());
                if (fx.features.dab) trials.dab(q,p);
                return true;
            }
            return false;
        }
        if ((!ready(p) && !trials.tail(p)) || (!middle && !freeHand(p))) return false;
        if (q == null || !available(q) || !near(p,q) || !aiming(p,q,.28)) return false;
        if (trials.tail(p) || trials.tail(q)) {
            if (offers.containsKey(p.getUniqueId()) || offers.containsKey(q.getUniqueId())) return false;
            return trials.link(p,q,ready(p),ready(q));
        }
        Offer offer = offers.get(q.getUniqueId());
        if (offer != null && !offerAlive(offer)) {
            endOffer(offer);
            offer = null;
        }
        if (offer != null) {
            if (pullOnly && offer.action != CoopRules.Action.PULL) return false;
            if (context(q,p) != offer.action) return false;
            if (cooldown.containsKey(p.getUniqueId()) || cooldown.containsKey(q.getUniqueId())) return false;
            if (offer.action == CoopRules.Action.PULL) {
                if (trials.anchorOpen(q)) {
                    if (!groups.same(q,p) || !ready(p)) return false;
                    endOffer(p);
                    if (!trials.grab(q,p)) return false;
                    if (!trials.anchorOpen(q)) endOffer(q);
                    return true;
                }
                if (!ready(q)) {
                    if (trials.busy(q)) endOffer(q);
                    return false;
                }
                endOffer(p);
                trials.lift(q,p);
                if (!trials.anchorOpen(q)) endOffer(q);
                return true;
            }
            if (!ready(q)) return false;
            endOffer(p);
            endOffer(offer);
            if (fx.features.dabQte) {
                pending.put(p.getUniqueId(), new Pending(q,p,now+PENDING_TICKS));
                p.sendActionBar(Component.text("Ещё раз — и дэб"));
                q.sendActionBar(Component.text("Ещё раз — и дэб"));
            } else clap(q,p,Challenge.Outcome.PLAIN,30);
            return true;
        }
        if (downed.down(q)) {
            if (pullOnly || !groups.same(p,q)) return false;
            endOffer(p);
            return downed.start(p,q);
        }
        if (offers.containsKey(p.getUniqueId()) || offers.containsKey(q.getUniqueId())
                || cooldown.containsKey(p.getUniqueId()) || cooldown.containsKey(q.getUniqueId())
                || !ready(q)) return false;
        var action = context(p,q);
        if (action == CoopRules.Action.NONE || (pullOnly && action != CoopRules.Action.PULL)) return false;
        boolean lift = action == CoopRules.Action.PULL;
        if (lift ? !fx.features.pull || !crouching(p) : !fx.features.dab) return false;
        Offer opened = new Offer(p,action,now+OFFER_TICKS,q);
        offers.put(p.getUniqueId(), opened);
        refreshViewers(opened);
        fx.scene(lift ? REACH_DOWN : REACH,p,q,OFFER_TICKS);
        p.sendActionBar(Component.text("Рука протянута • 7 с"));
        q.sendActionBar(Component.text(p.getName() + (lift ? " тянет руку с уступа" : " • Дай пять!") + " • Ответь жестом или /hand"));
        return true;
    }
    private CoopRules.Action context(Player high, Player low) {
        double h = high.getY() - low.getY();
        if (h < 1.5 || h > 4.0) return CoopRules.action(h, false);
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
        boolean overload = result == Challenge.Outcome.OVERLOAD;
        fx.scene(overload ? DAB_OVERLOAD : DAB_CLAP, a, b, overload ? 34 : 20, power);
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
    void cancel(Player p) {
        pending.values().removeIf(x -> x.offerer == p || x.responder == p);
        withdraw(p);
        trials.end(p);
    }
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
        resolvePending();
        safeFall.entrySet().removeIf(e -> {
            Player p = Bukkit.getPlayer(e.getKey());
            return e.getValue() <= now || p == null || (e.getValue()-now < 31 && supported(p));
        });
        cooldown.values().removeIf(until -> now >= until);
        for (Offer o : List.copyOf(offers.values())) {
            if (!offerAlive(o)) {
                endOffer(o);
            } else if (now%4 == 0) {
                refreshViewers(o);
                if (fx.features.particles) {
                    var eye = o.actor.getEyeLocation();
                    o.actor.getWorld().spawnParticle(Particle.END_ROD, eye.add(eye.getDirection().multiply(.5)), 2,.09,.1,.09,.01);
                }
            }
        }
        for (Pair pair : List.copyOf(active)) {
            boolean expired = now >= pair.end;
            boolean invalid = !available(pair.a) || !available(pair.b) || pair.a.getWorld() != pair.b.getWorld();
            boolean failed = !expired && !invalid && pair.action == CoopRules.Action.PULL && !advance(pair);
            if (expired || invalid || failed) {
                active.remove(pair);
                // The overload animation is longer than the 20-tick movement pair and settles on its own.
                if (!(expired && !invalid && pair.action == CoopRules.Action.CLAP)) {
                    fx.scene(STOP,pair.a,pair.b,0);
                }
            }
        }
    }
    private boolean pendingValid(Pending x) {
        return available(x.offerer) && available(x.responder)
                && !downed.down(x.offerer) && !downed.down(x.responder)
                && !downed.helping(x.offerer) && !downed.helping(x.responder)
                && !trials.busy(x.offerer) && !trials.busy(x.responder)
                && near(x.offerer,x.responder)
                && active.stream().noneMatch(pair -> pair.has(x.offerer) || pair.has(x.responder));
    }
    private void resolvePending() {
        for (Pending x : List.copyOf(pending.values())) {
            if (pending.get(x.responder.getUniqueId()) != x) continue;
            if (now >= x.end) {
                pending.remove(x.responder.getUniqueId(), x);
                if (pendingValid(x)) clap(x.offerer,x.responder,Challenge.Outcome.PLAIN,30);
            } else if (!pendingValid(x)) {
                pending.remove(x.responder.getUniqueId(), x);
            }
        }
    }
    private boolean offerAlive(Offer o) {
        if (!offerValid(o)) return false;
        return o.end > now || (o.action == CoopRules.Action.PULL && trials.anchorOpen(o.actor));
    }
    private boolean offerValid(Offer o) {
        Player actor = o.actor;
        if (!available(actor) || downed.down(actor) || downed.helping(actor)) return false;
        if (o.action == CoopRules.Action.PULL) {
            if (trials.anchorOpen(actor)) return true;
            if (trials.busy(actor)) return false;
        }
        return ready(actor);
    }
    private void refreshViewers(Offer o) {
        Set<UUID> wanted = new LinkedHashSet<>();
        for (Player v : o.actor.getWorld().getNearbyPlayers(o.actor.getLocation(), 4.0)) {
            if (v == o.actor || !available(v) || !ready(v)) continue;
            if (o.actor.getLocation().distanceSquared(v.getLocation()) > 16.0 || !near(o.actor,v)) continue;
            wanted.add(v.getUniqueId());
        }
        for (UUID id : wanted) if (o.viewers.add(id)) {
            Player v = Bukkit.getPlayer(id);
            if (v != null) fx.glow.show(v,o.actor,true);
        }
        for (UUID id : List.copyOf(o.viewers)) {
            if (wanted.contains(id)) continue;
            o.viewers.remove(id);
            Player v = Bukkit.getPlayer(id);
            if (v != null) fx.glow.show(v,o.actor,false);
        }
    }
    private void endOffer(Offer o) {
        if (o == null || !offers.remove(o.actor.getUniqueId(), o)) return;
        for (UUID id : o.viewers) {
            Player v = Bukkit.getPlayer(id);
            if (v != null) fx.glow.show(v,o.actor,false);
        }
        o.viewers.clear();
        fx.scene(STOP,o.actor,o.initialTarget,0);
    }
    void endOffer(Player actor) {
        Offer o = offers.get(actor.getUniqueId());
        if (o != null) endOffer(o);
    }
    private void withdraw(Player p) {
        endOffer(p);
        for (Offer o : offers.values()) {
            if (o.viewers.remove(p.getUniqueId())) fx.glow.show(p,o.actor,false);
        }
    }
    void forget(Player p) {
        trials.end(p);
        pending.values().removeIf(x -> x.offerer == p || x.responder == p);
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
