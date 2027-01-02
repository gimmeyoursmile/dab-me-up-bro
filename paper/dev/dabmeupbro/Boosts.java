package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import static dev.dabmeupbro.ParkourWire.Kind.*;

/** One helper, one explicitly paired runner, one launch. Neither player is movement-locked. */
final class Boosts {
    private final CoopEffects fx;
    private final Map<Player,Boost> playing=new HashMap<>();

    Boosts(CoopEffects fx) { this.fx=fx; }
    boolean busy(Player p) { return playing.containsKey(p); }
    boolean waiting(Player p) {
        var boost=playing.get(p);
        return boost!=null && boost.runner==null;
    }
    private static boolean mobile(Player p) {
        return Gestures.available(p) && !p.isInsideVehicle() && p.isEmpty() && !p.isFlying()
                && !p.isGliding() && !p.isSleeping() && !p.isSwimming() && !p.isInWater();
    }
    boolean offer(Player base) {
        if (!fx.features.boost || busy(base) || !mobile(base) || !Gestures.supported(base)) return false;
        var boost=new Boost(base);
        playing.put(base,boost);
        boost.display();
        return true;
    }
    boolean pair(Player runner,Player base) {
        var boost=playing.get(base);
        if (boost==null || boost.runner!=null || busy(runner) || !boost.valid() || !mobile(runner)
                || Math.abs(base.getY()-runner.getY())>1 || !Gestures.near(runner,base)) return false;
        boost.runner=runner;
        boost.run=new ParkourRules.RunUp(runner.getX(),runner.getZ());
        playing.put(runner,boost);
        boost.display();
        return true;
    }
    void cancel(Player p) {
        var boost=playing.get(p);
        if (boost!=null) boost.close(false);
    }
    void tick(int now) {
        if (!playing.isEmpty()) for (var boost:new HashSet<>(playing.values())) boost.tick(now);
    }

    private final class Boost {
        final Player base;
        final Location spot;
        final CoopEffects.ParkourView view;
        Player runner;
        ParkourRules.RunUp run;
        Boost(Player base) {
            this.base=base;
            spot=base.getLocation();
            view=fx.new ParkourView(base);
        }
        boolean valid() {
            return mobile(base) && base.getWorld()==spot.getWorld() && base.getLocation().distanceSquared(spot)<.64
                    && Gestures.supported(base) && (runner==null || (mobile(runner) && runner.getWorld()==base.getWorld()
                    && base.canSee(runner) && runner.canSee(base) && runner.getLocation().distanceSquared(spot)<=100));
        }
        void display() {
            view.show(runner==null ? READY : RUN,runner==null ? base : runner);
            if (!CoopEffects.parkourHud(base)) base.sendActionBar(Component.text(
                    (runner==null ? "Буст • жди напарника" : "Буст • разбегается "+runner.getName())+" • /hand cancel"));
            if (runner!=null && !CoopEffects.parkourHud(runner))
                runner.sendActionBar(Component.text("Разбегись к "+base.getName()+" • /hand cancel"));
        }
        void tick(int now) {
            if (!valid()) { close(false); return; }
            if (now%5==0) display();
            if (runner==null) return;
            var at=runner.getLocation();
            var launch=run.step(at.getX(),at.getZ(),base.getX(),base.getZ(),runner.isSprinting());
            if (launch==null || Math.abs(at.getY()-base.getY())>.65 || !Gestures.supported(runner)
                    || !runner.hasLineOfSight(base)) return;
            // Use a real velocity, not a teleport over the wall. Check the first two
            // blocks of headroom; vanilla collisions handle the rest of the arc.
            if (!Ledge.clear(runner,at,at.clone().add(0,2.1,0))) {
                close(false);
                for (var p:List.of(base,runner)) p.sendActionBar(Component.text("Слишком низкий потолок для буста"));
                return;
            }
            close(true);
            runner.setVelocity(new Vector(launch.x(),launch.y(),launch.z()));
        }
        void close(boolean launch) {
            if (!playing.remove(base,this)) return;
            if (runner!=null) playing.remove(runner,this);
            if (base.isOnline() && !CoopEffects.parkourHud(base)) base.sendActionBar(Component.empty());
            if (runner!=null && runner.isOnline() && !CoopEffects.parkourHud(runner)) runner.sendActionBar(Component.empty());
            // No gesture cooldown: the runner can immediately offer a ledge grip.
            if (launch) view.show(LAUNCH,runner);
            else view.clear();
        }
    }
}
