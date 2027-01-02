package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.*;
import static dev.dabmeupbro.CoopWire.Kind.*;

final class Gestures implements Listener {
    private final VoiceGroups groups;
    private final CoopEffects fx;
    final Downed downed;
    final Trials trials;
    private final Shoulders shoulders;
    private final Boosts boosts;
    private final DabMeUpBro plugin;
    private record Pair(Player a, Player b, int end) {
        boolean has(Player p) { return a == p || b == p; }
    }
    private static final class Offer {
        final Player actor, initialTarget;
        final int end;
        final Set<UUID> viewers = new LinkedHashSet<>();
        Offer(Player actor, int end, Player initialTarget) {
            this.actor = actor; this.end = end; this.initialTarget = initialTarget;
        }
    }
    private record Pending(Player offerer, Player responder, int end) {}
    private static final int PENDING_TICKS = 6, OFFER_TICKS = 140;
    private final Map<UUID, Offer> offers = new LinkedHashMap<>();
    private final Set<Pair> active = new HashSet<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Integer> cooldown = new HashMap<>();
    private final Map<Player,Location> guidedMoves = new HashMap<>();
    private int now;

    Gestures(DabMeUpBro plugin, VoiceGroups groups, CoopEffects fx) {
        this.groups = groups;
        this.plugin=plugin;
        this.fx = fx;
        downed = new Downed(plugin, groups, fx, this);
        trials = new Trials(this,fx);
        shoulders=new Shoulders(this,fx);
        boosts=new Boosts(this,fx);
    }

    static boolean available(Player p) {
        return p.isOnline() && !p.isDead() && p.getHealth() > 0 && p.getGameMode() != GameMode.SPECTATOR;
    }
    void refresh() {
        var f=fx.features;
        downed.refresh();
        trials.refresh();
        if (!f.shoulders) shoulders.clear();
        if (!f.boost) boosts.clear();
        if (!f.dabQte || !f.dab) pending.clear();
        for (var o:List.copyOf(offers.values())) {
            if (!f.dab) endOffer(o); else refreshViewers(o);
        }
        if (!f.dab) {
            for (var pair:active) fx.scene(STOP,pair.a,pair.b,0);
            active.clear(); cooldown.clear();
        }
    }
    static boolean freeHand(Player p) { return p.getInventory().getItemInMainHand().isEmpty() && !p.hasActiveItem(); }
    static boolean crouching(Player p) { return p.isSneaking() || p.getCurrentInput().isSneak(); }
    private boolean inPending(Player p) {
        return pending.values().stream().anyMatch(x -> x.offerer == p || x.responder == p);
    }
    boolean occupied(Player p) {
        return shoulders.busy(p) || boosts.busy(p) || downed.down(p) || downed.helping(p) || trials.busy(p)
                || inPending(p) || offers.containsKey(p.getUniqueId()) || active.stream().anyMatch(o -> o.has(p));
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
    private boolean eligible(Player p) {
        return available(p) && !p.isSleeping() && !p.isGliding() && !p.isFlying() && !boosts.busy(p)
                && !downed.down(p) && !downed.helping(p) && !trials.busy(p) && !inPending(p)
                && active.stream().noneMatch(pair -> pair.has(p));
    }
    boolean canStack(Player p) { return eligible(p) && !p.isSwimming() && !offers.containsKey(p.getUniqueId()); }
    private boolean ready(Player p) { return eligible(p) && !p.isInsideVehicle() && !shoulders.busy(p); }
    boolean canCatch(Player p) {
        return ready(p) && !offers.containsKey(p.getUniqueId()) && !cooldown.containsKey(p.getUniqueId());
    }
    private boolean pendingTo(Player responder, Player offerer) {
        Pending x = pending.get(responder.getUniqueId());
        return x != null && x.offerer == offerer;
    }
    private Player find(Player p, boolean command) {
        return p.getWorld().getNearbyPlayers(p.getLocation(), 4.01).stream()
                .filter(q -> available(q) && near(p,q) && (command || groups.same(p,q)
                        || trials.freeHand(q) || offers.containsKey(q.getUniqueId()) || pendingTo(p,q)))
                .filter(q -> aiming(p,q,.24))
                .min(Comparator.comparingDouble(q -> q.getLocation().distanceSquared(p.getLocation()))).orElse(null);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void entity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (downed.down(p)) { e.setCancelled(true); return; }
        if (fx.features.rightClick && !e.isCancelled() && e.getHand() == EquipmentSlot.HAND && e.getRightClicked() instanceof Player q
                && rightClick(p,q)) e.setCancelled(true);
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
        if (rightClick(p,null)) e.setCancelled(true);
    }
    private boolean rightClick(Player p,Player direct) {
        if (!fx.features.shoulders) return use(p,direct,false);
        if (!freeHand(p)) return false;
        Player q=direct!=null ? direct : find(p,false);
        if (q==null || !available(q) || !near(p,q) || !aiming(p,q,.28)) return false;
        if (downed.down(q) || trials.busy(q)) return use(p,q,false);
        if (crouching(p) && context(p,q)==CoopRules.Action.PULL) return stance(p,q,false,false);
        // Only an actual entity interaction can mount. The longer air/block ray is
        // for helping a downed player or taking a hand from below a ledge.
        return direct!=null && shoulders.sit(p,q);
    }

    void hello(Player p) { fx.meter(p,TrialWire.IDLE,0,0,1,0,null); }
    void stanceKey(Player p) {
        if (crouching(p) && !occupied(p)) tryStance(p,find(p,true),true);
    }
    void hold(Player p,boolean pressed) { boosts.hold(p,pressed); }
    private void tryStance(Player p,Player q,boolean pressed) {
        if (!stance(p,q,true,pressed) && !occupied(p)) p.sendActionBar(Component.text(
                fx.features.boost ? "Для буста нужна опора, для зацепа — свободный край" : "Встань на край и смотри за уступ"));
    }
    void contextClick(Player p,boolean allowPing) {
        if (!available(p) || downed.down(p)) return;
        boolean sneak = crouching(p);
        Player q = find(p,true);
        if (sneak) {
            tryStance(p,q,false);
            return;
        }
        if (q != null && allowPing) {
            var eye=p.getEyeLocation();
            var hit=p.getWorld().rayTrace(eye,eye.getDirection(),5.6,FluidCollisionMode.NEVER,true,.1,
                    e -> e==q || (e instanceof org.bukkit.entity.Mob m && !m.isInvisible() && p.canSee(m)));
            if (hit!=null && hit.getHitEntity() instanceof org.bukkit.entity.Mob) { plugin.ping(p,null); return; }
        }
        if (q==null) {
            if (allowPing && (!occupied(p) || shoulders.busy(p))) plugin.ping(p,null);
            return;
        }
        if (!use(p,q,true,true) && !occupied(p)) p.sendActionBar(Component.text(
                "Для зацепа смотри на свободную руку, для спасения освободи руку"));
    }
    private boolean stance(Player p,Player q,boolean allowBoost,boolean pressed) {
        if (!canCatch(p)) return false;
        if (q!=null && trials.freeHand(q)) return trials.grab(p,q);
        Player lower=q!=null && context(p,q)==CoopRules.Action.PULL ? q : null;
        var outward=Ledge.lip(p,lower);
        if (outward!=null) return fx.features.pull && trials.open(p,lower,outward);
        return allowBoost && boosts.offer(p,pressed);
    }
    boolean use(Player p,Player direct,boolean command) { return use(p,direct,command,false); }
    private boolean use(Player p, Player direct, boolean command, boolean middle) {
        Player q = direct == null ? find(p, command) : direct;
        if (command && !middle && crouching(p) && (q==null || !downed.down(q)))
            return freeHand(p) && stance(p,q,true,false);
        Pending waiting = pending.get(p.getUniqueId());
        if (waiting != null) {
            if (now < waiting.end && q == waiting.offerer && available(p) && available(q)
                    && near(p,q) && aiming(p,q,.28) && pendingValid(waiting)) {
                pending.remove(p.getUniqueId());
                if (fx.features.dab) trials.dab(q,p);
                return true;
            }
            return false;
        }
        if (!ready(p) || (!middle && !freeHand(p))) return false;
        if (q == null || !available(q) || !near(p,q) || !aiming(p,q,.28)) return false;
        if (trials.busy(q)) return canCatch(p) && trials.grab(p,q);
        if (boosts.busy(q)) {
            p.sendActionBar(Component.text("Разбегись к напарнику — буст сработает сам"));
            return true;
        }
        Offer offer = offers.get(q.getUniqueId());
        if (offer != null && !offerAlive(offer)) {
            endOffer(offer);
            offer = null;
        }
        if (offer != null) {
            if (context(q,p) != CoopRules.Action.CLAP) return false;
            if (cooldown.containsKey(p.getUniqueId()) || cooldown.containsKey(q.getUniqueId())) return false;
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
            if (!groups.same(p,q)) return false;
            endOffer(p);
            return downed.start(p,q);
        }
        if (offers.containsKey(p.getUniqueId()) || offers.containsKey(q.getUniqueId())
                || cooldown.containsKey(p.getUniqueId()) || cooldown.containsKey(q.getUniqueId())
                || !ready(q)) return false;
        var action = context(p,q);
        if (action == CoopRules.Action.PULL) return crouching(p) && stance(p,q,false,false);
        if (action != CoopRules.Action.CLAP || !fx.features.dab) return false;
        Offer opened = new Offer(p,now+OFFER_TICKS,q);
        offers.put(p.getUniqueId(), opened);
        refreshViewers(opened);
        fx.scene(REACH,p,q,OFFER_TICKS);
        p.sendActionBar(Component.text("Рука протянута • 7 с"));
        q.sendActionBar(Component.text(p.getName() + " • Дай пять! • Ответь жестом или /hand"));
        return true;
    }
    private CoopRules.Action context(Player high, Player low) {
        // Ledge.find checks support and the entire grip column, including an airborne responder.
        double height=high.getY()-low.getY();
        return CoopRules.action(height,height>=1.5 && supported(high));
    }
    static boolean supported(Player p) {
        return p.collidesAt(p.getLocation().subtract(0,.08,0));
    }
    void clap(Player a, Player b, Challenge.Outcome result, int power) {
        active.add(new Pair(a,b,now+20));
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
    // Only suppress cleanup for our own exact, synchronous reposition. Other plugins may
    // still cancel or redirect it; a redirected teleport must end the grip normally.
    boolean reposition(Player p,Location to) {
        Location view=p.getLocation();
        if (to.getWorld()!=view.getWorld() || guidedMoves.containsKey(p)) return false;
        guidedMoves.put(p,to);
        try {
            return p.teleport(to.clone().setRotation(view.getYaw(),view.getPitch()),PlayerTeleportEvent.TeleportCause.PLUGIN)
                    && p.getWorld()==to.getWorld() && p.getLocation().distanceSquared(to)<.0001;
        } finally { guidedMoves.remove(p); }
    }
    void cancel(Player p) {
        boosts.cancel(p);
        shoulders.cancel(p);
        pending.values().removeIf(x -> x.offerer == p || x.responder == p);
        withdraw(p);
        trials.cancel(p);
    }
    void tap(Player p) { if (!shoulders.jump(p)) trials.tap(p); }
    @EventHandler public void jumpInput(PlayerInputEvent e) {
        if (e.getInput().isJump() && shoulders.jump(e.getPlayer())) return;
        trials.jump(e.getPlayer(),e.getInput().isJump());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void dismount(EntityDismountEvent e) { shoulders.dismount(e); }
    @EventHandler public void jump(com.destroystokyo.paper.event.player.PlayerJumpEvent e) {
        if (trials.busy(e.getPlayer())) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void message(org.bukkit.event.entity.PlayerDeathEvent e) { trials.death(e); }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void falling(PlayerMoveEvent e) {
        if (!(e instanceof PlayerTeleportEvent) && e.hasChangedPosition()) boosts.descend(e.getPlayer(),e.getFrom(),e.getTo());
    }
    // Resolve physical catches before Downed evaluates lethal damage at HIGHEST.
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void landing(EntityDamageEvent e) {
        if (e.getCause()==EntityDamageEvent.DamageCause.FALL && e.getEntity() instanceof Player p
                && boosts.landing(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent || !e.hasChangedPosition()) return;
        if (trials.locked(e.getPlayer())) { e.setCancelled(true); return; }
        for (Pair pair : active) {
            if (pair.has(e.getPlayer())) {
                e.setCancelled(true);
                return;
            }
        }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        if (e.getCause()==PlayerTeleportEvent.TeleportCause.DISMOUNT && shoulders.busy(e.getPlayer())) return;
        var expected=guidedMoves.get(e.getPlayer());
        if (expected!=null && e.getCause()==PlayerTeleportEvent.TeleportCause.PLUGIN
                && e.getTo().getWorld()==expected.getWorld() && e.getTo().distanceSquared(expected)<.0001) return;
        forget(e.getPlayer());
    }

    void tick() {
        now++;
        downed.tick(now);
        shoulders.tick(now);
        boosts.tick(now);
        trials.tick(now);
        resolvePending();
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
            if (expired || invalid) {
                active.remove(pair);
                // The overload animation is longer than the 20-tick movement pair and settles on its own.
                if (invalid) fx.scene(STOP,pair.a,pair.b,0);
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
        return o.end>now && ready(o.actor);
    }
    private void refreshViewers(Offer o) {
        Set<UUID> wanted = new LinkedHashSet<>();
        if (fx.features.glow) for (Player v : o.actor.getWorld().getNearbyPlayers(o.actor.getLocation(), 4.0)) {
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
        boosts.forget(p);
        shoulders.forget(p);
        trials.end(p);
        pending.values().removeIf(x -> x.offerer == p || x.responder == p);
        withdraw(p);
        active.removeIf(pair -> {
            if (!pair.has(p)) return false;
            fx.scene(STOP,pair.a,pair.b,0);
            return true;
        });
        cooldown.remove(p.getUniqueId());
    }
}
