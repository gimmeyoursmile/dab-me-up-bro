package dev.dabmeupbro;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.potion.*;
import static dev.dabmeupbro.CoopWire.Kind.*;
import static dev.dabmeupbro.CoopRules.Clock;

final class Downed implements Listener {
    private final VoiceGroups groups;
    private final CoopEffects fx;
    private final NamespacedKey slow;
    private final Map<UUID, Fall> fallen = new LinkedHashMap<>();
    private final Map<UUID, Fall> rescuers = new HashMap<>();
    private final Gestures gestures;

    private final class Fall {
        final Player p;
        final UUID group;
        final Clock clock = new Clock();
        final CoopEffects.Beacon beacon;
        final Pose oldPose;
        final boolean fixed;
        Player helper;
        Fall(Player player, UUID group) {
            this.p = player;
            this.group = group;
            oldPose = p.getPose();
            fixed = p.hasFixedPose();
            beacon = fx.new Beacon(p);
        }
    }

    Downed(DabMeUpBro plugin, VoiceGroups groups, CoopEffects fx, Gestures gestures) {
        this.groups = groups;
        this.fx = fx;
        this.gestures = gestures;
        slow = new NamespacedKey(plugin, "downed");
    }

    boolean down(Player p) { return fallen.containsKey(p.getUniqueId()); }
    boolean helping(Player p) { return rescuers.containsKey(p.getUniqueId()); }
    void refresh() {
        for (var f:List.copyOf(fallen.values())) {
            if (!fx.features.downed) { remove(f); continue; }
            if (!fx.features.sos) f.beacon.remove();
            if (f.helper!=null) fx.glow.show(f.p,f.helper,fx.features.glow);
        }
    }
    private boolean alive(Player p) {
        return Gestures.available(p) && !down(p) && p.getGameMode() != GameMode.CREATIVE;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        var cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.VOID || cause == EntityDamageEvent.DamageCause.KILL
                || cause == EntityDamageEvent.DamageCause.SUICIDE) return;
        if (!fx.features.downed || gestures.trials.clapDamage(p)) return;
        if (event.getFinalDamage() <= 0) return;
        Fall f = fallen.get(p.getUniqueId());
        if (f != null) {
            event.setCancelled(true);
            if (f.clock.grace > 0) return;
            Entity attacker = event.getDamageSource().getCausingEntity();
            if (attacker instanceof Player enemy && enemy != p && !f.group.equals(groups.group(enemy))) {
                p.setKiller(enemy);
                finish(f);
            } else if (attacker instanceof Mob) finish(f);
            return;
        }
        interrupt(p);
        if (event.getFinalDamage() < p.getHealth() || !alive(p)) return;
        var inv = p.getInventory();
        if ((!inv.getItemInMainHand().isEmpty() && inv.getItemInMainHand().hasData(DataComponentTypes.DEATH_PROTECTION))
                || (!inv.getItemInOffHand().isEmpty() && inv.getItemInOffHand().hasData(DataComponentTypes.DEATH_PROTECTION))) return;
        UUID group = groups.group(p);
        if (group == null) return;
        var here = p.getLocation();
        for (Player ally : p.getWorld().getNearbyPlayers(here, 25)) {
            if (ally == p || !CoopRules.allyInReach(group, groups.group(ally), alive(ally), here.distanceSquared(ally.getLocation()))) continue;
            event.setCancelled(true);
            gestures.forget(p);
            Fall state = new Fall(p, group);
            fallen.put(p.getUniqueId(), state);
            p.closeInventory();
            if (p.isInsideVehicle()) p.leaveVehicle();
            if (p.hasActiveItem()) p.clearActiveItem();
            if (p.isGliding()) p.setGliding(false);
            if (p.isFlying()) p.setFlying(false);
            p.setSprinting(false);
            p.setAbsorptionAmount(0);
            p.setHealth(Math.min(1, p.getAttribute(Attribute.MAX_HEALTH).getValue()));
            p.setPose(Pose.SWIMMING, true);
            var speed = p.getAttribute(Attribute.MOVEMENT_SPEED);
            speed.removeModifier(slow);
            speed.addTransientModifier(new AttributeModifier(slow, -.82, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            if (fx.features.sos) for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (viewer == p || !viewer.canSee(p) || !group.equals(groups.group(viewer))) continue;
                var alert=Component.text("SOS • " + p.getName() + " • " + p.getWorld().getName() + "  "
                        + here.getBlockX()+" "+here.getBlockY()+" "+here.getBlockZ(), NamedTextColor.RED);
                if (gestures.occupied(viewer)) viewer.sendMessage(alert);
                else viewer.sendActionBar(alert);
                if (fx.features.sounds) viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, .6f);
            }
            return;
        }
    }

    boolean start(Player helper, Player target) {
        Fall f = fallen.get(target.getUniqueId());
        if (f == null || f.helper != null || helping(helper) || !valid(helper, f)) return false;
        f.helper = helper;
        rescuers.put(helper.getUniqueId(), f);
        if (fx.features.glow) fx.glow.show(target, helper, true);
        fx.scene(REVIVE, helper, target, 70);
        return true;
    }
    private boolean valid(Player helper, Fall f) {
        return alive(helper) && helper != f.p && Gestures.freeHand(helper) && !helper.isInsideVehicle()
                && f.group.equals(groups.group(helper)) && f.group.equals(groups.group(f.p))
                && Gestures.near(helper, f.p) && helper.getLocation().distanceSquared(f.p.getLocation()) <= 3.5*3.5
                && Gestures.aiming(helper, f.p, .38);
    }
    private void interrupt(Player helper) {
        Fall f = rescuers.remove(helper.getUniqueId());
        if (f == null) return;
        f.clock.progress = 0;
        f.helper = null;
        fx.glow.show(f.p, helper, false);
        var stop = new CoopWire(STOP,helper.getEntityId(),f.p.getEntityId(),0,0);
        fx.send(helper,stop);
        fx.send(f.p,stop);
        fx.hide(helper);
    }

    void tick(int tick) {
        if (fallen.isEmpty()) return;
        for (Fall f : List.copyOf(fallen.values())) {
            var p = f.p;
            if (!p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) { remove(f); continue; }
            if (f.helper != null && !valid(f.helper, f)) interrupt(f.helper);
            Clock c = f.clock;
            switch (c.tick(f.helper != null)) {
                case DEAD -> { finish(f); continue; }
                case SAVED -> {
                    Player helper = f.helper;
                    remove(f);
                    p.setHealth(Math.min(6, p.getAttribute(Attribute.MAX_HEALTH).getValue()));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0));
                    fx.scene(SAVED, helper, p, 10);
                    continue;
                }
                default -> {}
            }
            if (p.hasActiveItem()) p.clearActiveItem();
            if (p.getHealth() > 1) p.setHealth(1);
            if (p.getAbsorptionAmount() > 0) p.setAbsorptionAmount(0);
            if (p.getPose() != Pose.SWIMMING || !p.hasFixedPose()) p.setPose(Pose.SWIMMING, true);
            if (fx.features.sos && tick % 3 == 0) f.beacon.update(f.group, groups);
            if (tick % 4 != 0 && c.left != 999 && c.progress != 1) continue;
            String progress = "Поднятие: " + c.progress*100/70 + "%";
            fx.status(p, BLEED, c.left, c.progress, "Нок • " + ((c.left+19)/20) + " с" + (f.helper == null ? "" : " • " + progress));
            if (f.helper != null) {
                fx.status(f.helper, HELPING, c.left, c.progress, progress + " • " + p.getName());
                if (fx.features.glow) fx.glow.show(p, f.helper, true);
                if (fx.features.particles) f.helper.spawnParticle(Particle.HEART, p.getLocation().add(0, .8, 0), 1, .2, .05, .2, 0);
            }
        }
    }

    List<Wire.Mark> withSOS(Player viewer, UUID group, List<Wire.Mark> regular) {
        if (!fx.features.sos || fallen.isEmpty() || group == null) return regular;
        List<Wire.Mark> marks = new ArrayList<>();
        for (Fall f : fallen.values()) {
            if (!group.equals(f.group) || !group.equals(groups.group(f.p)) || viewer.getWorld() != f.p.getWorld()
                    || !viewer.canSee(f.p) || f.p == viewer) continue;
            var l = f.p.getLocation();
            marks.add(new Wire.Mark(-f.p.getEntityId(), new Wire.Point(l.getBlockX(), l.getBlockY(), l.getBlockZ()), f.p.getName(), CoopWire.SOS));
            if (marks.size() == Wire.MAX_MARKS) return marks;
        }
        marks.addAll(regular.subList(0, Math.min(regular.size(), Wire.MAX_MARKS - marks.size())));
        return marks;
    }

    private void finish(Fall f) {
        remove(f);
        if (!f.p.isDead()) f.p.setHealth(0);
    }
    private void remove(Fall f) {
        Player p = f.p;
        if (fallen.remove(p.getUniqueId()) == null) return;
        if (f.helper != null) interrupt(f.helper);
        f.beacon.remove();
        p.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(slow);
        if (p.getPose() == Pose.SWIMMING) {
            if (p.isDead()) p.unsetFixedPose();
            else p.setPose(f.fixed ? f.oldPose : Pose.STANDING, f.fixed);
        } else if (!f.fixed) p.unsetFixedPose();
        fx.hide(p);
    }
    void forget(Player player) {
        interrupt(player);
        Fall f = fallen.get(player.getUniqueId());
        if (f != null) remove(f);
        for (Fall other : fallen.values()) other.beacon.drop(player);
    }

    @EventHandler public void attack(PrePlayerAttackEntityEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void held(PlayerItemHeldEvent e) { interrupt(e.getPlayer()); }
    @EventHandler public void damageBy(EntityDamageByEntityEvent e) { if (e.getDamager() instanceof Player p && down(p)) e.setCancelled(true); }
    @EventHandler public void heal(EntityRegainHealthEvent e) { if (e.getEntity() instanceof Player p && down(p)) e.setCancelled(true); }
    @EventHandler public void place(BlockPlaceEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void destroy(BlockBreakEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void mine(BlockDamageEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void eat(PlayerItemConsumeEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void drop(PlayerDropItemEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void swap(PlayerSwapHandItemsEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void click(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p && down(p)) e.setCancelled(true); }
    @EventHandler public void drag(InventoryDragEvent e) { if (e.getWhoClicked() instanceof Player p && down(p)) e.setCancelled(true); }
    @EventHandler public void jump(PlayerJumpEvent e) { if (down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void sprint(PlayerToggleSprintEvent e) { if (e.isSprinting() && down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void flight(PlayerToggleFlightEvent e) { if (e.isFlying() && down(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void mount(EntityMountEvent e) { if (e.getEntity() instanceof Player p && down(p)) e.setCancelled(true); }
    @EventHandler public void glide(EntityToggleGlideEvent e) { if (e.isGliding() && e.getEntity() instanceof Player p && down(p)) e.setCancelled(true); }
}
