package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import static dev.dabmeupbro.ParkourWire.Kind.*;

/** Native passenger while sitting; after Shift only the small patch under the feet is supported. */
final class Shoulders {
    private final Gestures gestures;
    private final CoopEffects fx;
    private final Map<Player,Player> above=new HashMap<>();
    private final Map<Player,Link> below=new HashMap<>();

    Shoulders(Gestures gestures,CoopEffects fx) { this.gestures=gestures; this.fx=fx; }
    boolean busy(Player p) { return below.containsKey(p) || above.containsKey(p); }
    void clear() { for (var link:List.copyOf(below.values())) link.close(); }

    boolean sit(Player rider,Player base) {
        if (!gestures.canStack(rider) || !gestures.canStack(base) || rider.isInsideVehicle()
                || !base.isEmpty() || (base.isInsideVehicle() && !below.containsKey(base))
                || (!rider.isEmpty() && !above.containsKey(rider))
                || !ParkourRules.stackable(above,base,rider)) return false;

        // A player attaches at the top of the vehicle, with their seat one player-width
        // above their feet. Reserve enough headroom to stand up again, including a tower.
        Location first=base.getLocation().add(0,base.getHeight(),0);
        Location top=first;
        for (Player p=rider;p!=null;p=above.get(p)) {
            var seat=top.clone().subtract(0,p.getWidth(),0);
            if (!Ledge.fits(p,seat) || !Ledge.clear(p,seat,top)) {
                rider.sendActionBar(Component.text("Мало места над плечами"));
                return true;
            }
            top=seat.add(0,p.getHeight(),0);
        }
        if (!base.addPassenger(rider) || rider.getVehicle()!=base) return false;
        var link=new Link(base,rider,first);
        above.put(base,rider);
        below.put(rider,link);
        link.view.show(SEAT,rider);
        if (!CoopEffects.parkourHud(rider)) rider.sendActionBar(Component.keybind("key.sneak")
                .append(Component.text(" — встать на плечах • /hand cancel — слезть")));
        if (!CoopEffects.parkourHud(base)) base.sendActionBar(Component.text("На плечах: "+rider.getName()+" • /hand cancel"));
        return true;
    }

    void dismount(EntityDismountEvent e) {
        var link=below.get(e.getEntity());
        // The event precedes the actual removal. Wait until the next tick, when vanilla
        // has finished moving the rider, and never cancel the dismount or re-seat them.
        if (link!=null && e.getDismounted()==link.base && e.isCancellable()) link.exiting=true;
    }
    boolean jump(Player p) {
        var link=below.get(p);
        if (link==null || (!link.standing && !link.exiting)) return false;
        link.jump=true;
        return true;
    }
    void cancel(Player p) {
        var link=below.get(p);
        if (link==null) link=below.get(above.get(p));
        if (link!=null) link.close();
    }
    void forget(Player p) {
        var seat=below.get(p);
        var carried=below.get(above.get(p));
        if (seat!=null) seat.close();
        if (carried!=null) carried.close();
    }
    void tick(int now) {
        if (below.isEmpty()) return;
        for (var link:List.copyOf(below.values())) {
            if (below.get(link.rider)!=link) continue;
            if (!link.tick(now)) link.close();
        }
    }

    private final class Link {
        final Player base,rider;
        final CoopEffects.ParkourView view;
        boolean standing,exiting,restoreGravity,jump;
        Location lastSafe;
        Link(Player base,Player rider,Location first) {
            this.base=base; this.rider=rider;
            lastSafe=first;
            view=fx.new ParkourView(base);
        }
        boolean tick(int now) {
            if (!gestures.canStack(base) || !gestures.canStack(rider) || base.getWorld()!=rider.getWorld()
                    || (base.isInsideVehicle() && !below.containsKey(base))) return false;
            if (!standing && rider.getVehicle()==base) {
                exiting=jump=false;
                var top=base.getLocation().add(0,base.getHeight(),0);
                if (!Ledge.fits(rider,top) || !Ledge.fits(rider,rider.getLocation())) {
                    // A moving tower can run under a roof. Let the carrier continue,
                    // but don't dismount the passenger inside the ceiling.
                    close();
                    var after=rider.getLocation();
                    if (!rider.isInsideVehicle() && after.getWorld()==lastSafe.getWorld()
                            && after.distanceSquared(lastSafe)<2.25 && !Ledge.fits(rider,after)
                            && Ledge.fits(rider,lastSafe)) gestures.reposition(rider,lastSafe);
                    return true;
                }
                lastSafe=top;
                if (now%5==0) view.show(SEAT,rider);
                return true;
            }
            if (rider.isInsideVehicle() || (!standing && !exiting && !Gestures.crouching(rider))) return false;
            var at=rider.getLocation();
            if (!ParkourRules.onShoulders(at.getX()-base.getX(),at.getZ()-base.getZ(),base.getWidth(),rider.getWidth())) return false;
            double floor=base.getBoundingBox().getMaxY(), dy=at.getY()-floor;
            // A knockback, a step off, or the carrier moving away breaks contact. Only
            // settle the feet vertically; never pin X/Z or consume walking and turning.
            if (dy>.35 || dy<-(standing ? .5 : rider.getWidth()+.3)
                    || (standing && at.getY()>lastSafe.getY()+.08)) return false;
            var feet=at.clone();
            feet.setY(floor);
            if (!Ledge.fits(rider,feet)) return false;
            if (Math.abs(dy)>.01 && (!Ledge.clear(rider,at,feet) || !gestures.reposition(rider,feet)
                    || below.get(rider)!=this)) return false;
            if (!standing) {
                standing=true;
                exiting=false;
                lastSafe=feet;
                restoreGravity=rider.hasGravity();
                if (restoreGravity) rider.setGravity(false);
                rider.setVelocity(rider.getVelocity().setY(0));
                jump|=rider.getCurrentInput().isJump();
                if (!CoopEffects.parkourHud(rider)) rider.sendActionBar(Component.text("Шаг в сторону или прыжок • /hand tap"));
                view.show(STAND,rider);
            } else if (now%5==0) view.show(STAND,rider);
            rider.resetFlyingTicks();
            rider.setFallDistance(0);
            if (jump) {
                var motion=takeoff(at);
                close(); // Restore normal gravity before the jump impulse.
                rider.setVelocity(motion);
                return true;
            }
            lastSafe=feet;
            return true;
        }
        Vector takeoff(Location at) {
            var boost=rider.getPotionEffect(PotionEffectType.JUMP_BOOST);
            double up=rider.getAttribute(Attribute.JUMP_STRENGTH).getValue()+(boost==null ? 0 : .1*(1+boost.getAmplifier()));
            var v=new Vector(at.getX()-lastSafe.getX(),0,at.getZ()-lastSafe.getZ());
            if (v.lengthSquared()>.12) v.normalize().multiply(.34);
            var ahead=at.setRotation(at.getYaw(),0).getDirection();
            // Forward + jump in the same tick has no previous walking displacement yet.
            var keys=rider.getCurrentInput();
            int forward=(keys.isForward()?1:0)-(keys.isBackward()?1:0);
            int left=(keys.isLeft()?1:0)-(keys.isRight()?1:0);
            if (v.lengthSquared()<.001 && (forward!=0 || left!=0)) {
                v=new Vector(forward*ahead.getX()+left*ahead.getZ(),0,forward*ahead.getZ()-left*ahead.getX());
                v.normalize().multiply(keys.isSneak() ? .03 : .1);
            }
            if (rider.isSprinting()) v.add(ahead.multiply(.2));
            return v.setY(up);
        }
        void close() {
            if (!below.remove(rider,this)) return;
            above.remove(base,rider);
            if (restoreGravity) rider.setGravity(true);
            view.clear();
            if (rider.getVehicle()==base) base.removePassenger(rider);
        }
    }
}
