package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import static dev.dabmeupbro.ParkourWire.Kind.*;

/** Only the helper occupies a stance. Runners and falling players never need to pair. */
final class Boosts {
    private final Gestures gestures;
    private final CoopEffects fx;
    private final Features config;
    private final Map<Player,Stand> active=new LinkedHashMap<>();
    private final Map<Player,Integer> launched=new HashMap<>();
    private final Map<Player,Landing> caught=new HashMap<>();
    private int now;

    Boosts(Gestures gestures,CoopEffects fx) { this.gestures=gestures; this.fx=fx; config=fx.features; }
    boolean busy(Player p) { return active.containsKey(p); }
    private static boolean mobile(Player p) {
        return Gestures.available(p) && !p.isInsideVehicle() && p.isEmpty() && !p.isFlying()
                && !p.isGliding() && !p.isSleeping() && !p.isSwimming() && !p.isInWater();
    }
    boolean offer(Player base,boolean pressed) {
        if (!config.boost || busy(base) || !mobile(base) || !Gestures.supported(base)) return false;
        var stand=new Stand(base,pressed && config.repeat);
        active.put(base,stand);
        stand.display();
        return true;
    }
    void hold(Player p,boolean pressed) {
        var stand=active.get(p);
        if (stand==null) return;
        if (pressed && config.repeat && Gestures.crouching(p)) stand.mode.pulse(now);
        else stand.mode.release();
        if (!stand.live()) stand.close();
    }
    void cancel(Player p) {
        var stand=active.get(p);
        if (stand!=null) stand.close();
    }
    void forget(Player p) {
        cancel(p);
        for (var s:active.values()) s.runs.remove(p);
        launched.remove(p); caught.remove(p);
    }
    void clear() {
        for (var s:List.copyOf(active.values())) s.close();
        launched.clear(); caught.clear();
    }
    void tick(int tick) {
        now=tick;
        launched.values().removeIf(t->now-t>5);
        caught.entrySet().removeIf(e->!e.getValue().sameFall(e.getKey().getLocation(),now) || Gestures.supported(e.getKey()));
        if (!active.isEmpty()) for (var s:List.copyOf(active.values())) s.tick();
    }

    // Some move packets cross the hands and land in the same tick. Only that landing is
    // protected; never give the player general invulnerability or cancel unrelated damage.
    private record Landing(Location feet,int tick) {
        boolean sameFall(Location at,int now) {
            return now-tick<=5 && at.getWorld()==feet.getWorld() && at.getY()<=feet.getY()+.08
                    && at.getY()>=feet.getY()-1.8 && at.distanceSquared(feet)<4;
        }
    }
    void descend(Player p,Location from,Location to) {
        if (to.getY()>=from.getY()) {
            if (to.getY()>from.getY()) caught.remove(p);
            return;
        }
        if (catchAt(p,from,to)) caught.put(p,new Landing(to.clone(),now));
    }
    boolean landing(Player p) {
        var saved=caught.remove(p);
        var at=p.getLocation();
        if (saved!=null && saved.sameFall(at,now)) return true;
        // Fallback when Paper has already landed the player before the final move callback.
        return catchAt(p,null,at);
    }
    private boolean catchAt(Player p,Location from,Location at) {
        if (!config.catchFalls || active.isEmpty() || caught.containsKey(p) || !mobile(p) || gestures.occupied(p)) return false;
        Stand best=null;
        double nearest=Double.POSITIVE_INFINITY;
        for (Stand s:active.values()) {
            Player base=s.base;
            if (base.getWorld()!=at.getWorld() || !s.mode.ready()) continue;
            double dx=at.getX()-base.getX(), dy=at.getY()-base.getY(), dz=at.getZ()-base.getZ();
            double d2=dx*dx+dz*dz;
            if (d2>=nearest || d2>config.catchRadius*config.catchRadius) continue;
            if (from==null) {
                if (Math.abs(dy)>.55) continue;
            } else if (!ParkourRules.crossesHands(from.getX()-base.getX(),from.getY()-base.getY(),from.getZ()-base.getZ(),
                    dx,dy,dz,p.getFallDistance(),config.catchRadius)) continue;
            if (!s.live() || !base.canSee(p) || !p.canSee(base) || !base.hasLineOfSight(p)) continue;
            best=s; nearest=d2;
        }
        if (best==null) return false;
        p.setFallDistance(0);
        if (from!=null) p.setVelocity(new Vector(0,-.06,0));
        best.recoil();
        best.serve(CATCH,p);
        return true;
    }

    private final class Stand {
        final Player base;
        final CoopEffects.ParkourView view;
        final Map<Player,ParkourRules.RunUp> runs=new HashMap<>();
        final ParkourRules.Stance mode;
        Location spot;
        int recoilUntil;
        Stand(Player p,boolean pressed) {
            base=p; spot=p.getLocation(); mode=new ParkourRules.Stance(pressed,now);
            view=fx.new ParkourView(p);
        }
        boolean live() {
            return active.get(base)==this && mobile(base) && base.getWorld()==spot.getWorld()
                    && base.getLocation().distanceSquared(spot)<.64 && Gestures.supported(base)
                    && mode.live(now,config.repeat && Gestures.crouching(base));
        }
        void display() {
            view.show(READY,base);
            if (!CoopEffects.parkourHud(base)) base.sendActionBar(Component.text(
                    config.catchFalls ? "Подсадка • жди разбега или падения • /hand cancel" : "Подсадка • жди разбега • /hand cancel"));
        }
        void tick() {
            if (!live()) { close(); return; }
            if (now<recoilUntil) spot=base.getLocation();
            if (now%5==0) display();
            if (!mode.ready()) return;
            var here=base.getLocation();
            double reach=config.radius+3;
            runs.keySet().removeIf(p->p.getWorld()!=here.getWorld() || !p.isOnline() || p.getLocation().distanceSquared(here)>reach*reach);
            for (Player p:base.getWorld().getNearbyPlayers(here,reach,1,reach)) {
                if (p==base || !mobile(p) || gestures.occupied(p) || !base.canSee(p) || !p.canSee(base)) {
                    runs.remove(p); continue;
                }
                var at=p.getLocation();
                if (at.distanceSquared(here)>reach*reach) continue;
                var run=runs.computeIfAbsent(p,k->new ParkourRules.RunUp(at.getX(),at.getZ()));
                boolean moving=p.isSprinting() && Math.abs(at.getY()-here.getY())<=.65 && !launched.containsKey(p);
                var kick=run.step(at.getX(),at.getZ(),here.getX(),here.getZ(),moving,config);
                if (kick==null || !Gestures.supported(p) || !p.hasLineOfSight(base)) continue;
                if (!Ledge.clear(p,at,at.clone().add(0,Math.min(2.1,config.height+.1),0))) {
                    p.sendActionBar(Component.text("Слишком низкий потолок для буста"));
                    continue;
                }
                run.served();
                launched.put(p,now);
                p.setVelocity(new Vector(kick.x(),kick.y(),kick.z()));
                serve(LAUNCH,p);
                if (!mode.ready()) return;
            }
        }
        void recoil() {
            var here=base.getLocation();
            var back=here.clone().setRotation(here.getYaw(),0).getDirection().multiply(-config.recoil);
            var end=here.clone().add(back.clone().multiply(2.3));
            if (config.recoil>0 && Ledge.clear(base,here,end) && base.collidesAt(end.subtract(0,.1,0))) {
                recoilUntil=now+6;
                base.setVelocity(back);
            }
        }
        void serve(ParkourWire.Kind kind,Player p) {
            mode.serve();
            view.show(kind,p);
            if (!live()) close();
        }
        void close() {
            if (!active.remove(base,this)) return;
            view.clear();
            if (base.isOnline() && !CoopEffects.parkourHud(base)) base.sendActionBar(Component.empty());
        }
    }
}
