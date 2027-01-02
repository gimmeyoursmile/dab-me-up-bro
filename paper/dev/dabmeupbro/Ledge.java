package dev.dabmeupbro;

import java.util.*;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** One fixed line outside the lip. Player look direction is never used to move an existing line. */
final class Ledge {
    private final Gestures gestures;
    private final Location base, first;
    private final Vector outward;
    private final Set<Player> restoreGravity=new HashSet<>();

    private Ledge(Gestures gestures, Location base, Location first, Vector outward) {
        this.gestures=gestures; this.base=base; this.first=first; this.outward=outward;
    }
    // Distinguish level ground from a real lip with an obstructed grip column.
    static Vector lip(Player anchor,Player target) {
        if (!Gestures.supported(anchor)) return null;
        var base=anchor.getLocation();
        Vector out=target==null ? base.clone().setRotation(base.getYaw(),0).getDirection()
                : target.getLocation().subtract(base).toVector().setY(0);
        if (out.lengthSquared()<.15) out=base.clone().setRotation(base.getYaw(),0).getDirection();
        out.normalize();
        var edge=base.clone().add(out.clone().multiply(.85)).subtract(0,.15,0);
        if (!edge.getBlock().isPassable() || !edge.subtract(0,1,0).getBlock().isPassable()) return null;
        return out;
    }
    static Ledge find(Gestures gestures,Player anchor,Vector out,int capacity) {
        var base=anchor.getLocation();
        // Fit the first grip to the lip and the ground below before anyone jumps. Never move
        // existing links sideways or compress a pair of standing hitboxes when a new one joins.
        Ledge best=null;
        int room=0;
        for (double drop:new double[]{1.70,1.50,1.32}) for (double reach:new double[]{.86,1.02,1.18}) {
            Location top=base.clone().add(out.clone().multiply(reach));
            var line=new Ledge(gestures,base,top.clone().subtract(0,drop,0),out);
            if (!clear(anchor,top,line.first)) continue;
            int n=1;
            while (n<capacity && fits(anchor,line.slot(n+1))) n++;
            if (n>room) { room=n; best=line; }
            if (room==capacity) return best;
        }
        return best;
    }
    float yaw() { return (float)Math.toDegrees(Math.atan2(-outward.getX(),outward.getZ())); }
    Location slot(int depth) { return depth==0 ? base.clone() : first.clone().subtract(0,(depth-1)*Chain.GAP,0); }

    static boolean fits(Player p,Location at) {
        var world=at.getWorld();
        double x=at.getX(), y=at.getY(), z=at.getZ(), r=p.getWidth()/2;
        double height=Math.max(p.getHeight(),r*6); // reserve standing height even when sneaking
        return world==p.getWorld() && y>=world.getMinHeight() && y+height<=world.getMaxHeight()
                && world.isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4) && world.getWorldBorder().isInside(at)
                && !p.wouldCollideUsing(new BoundingBox(x-r,y,z-r,x+r,y+height,z+r));
    }
    static boolean clear(Player p,Location from,Location to) {
        if (from.getWorld()!=to.getWorld()) return false;
        double distance=from.distance(to);
        if (distance>6) return false;
        int steps=Math.max(1,(int)Math.ceil(distance/.16));
        for (int i=1;i<=steps;i++) if (!fits(p,between(from,to,(double)i/steps))) return false;
        return true;
    }
    private static Location between(Location from,Location to,double amount) {
        if (amount==0) return from.clone();
        if (amount==1) return to.clone();
        return from.clone().add(to.toVector().subtract(from.toVector()).multiply(amount));
    }

    boolean attach(Player p,int depth) {
        var destination=slot(depth);
        if (!clear(p,p.getLocation(),destination) || !gestures.reposition(p,destination)) return false;
        if (p.hasGravity()) { restoreGravity.add(p); p.setGravity(false); }
        p.setSprinting(false);
        p.setVelocity(new Vector());
        p.setFallDistance(0);
        return true;
    }
    void release(Player p) {
        if (restoreGravity.remove(p)) p.setGravity(true);
    }
    boolean supported(Player anchor) {
        return base.getWorld()==anchor.getWorld() && base.distanceSquared(anchor.getLocation())<.25
                && Gestures.supported(anchor) && base.getWorld().getWorldBorder().isInside(base);
    }
    private boolean position(Player p,Location at) {
        Location actual=p.getLocation();
        if (actual.getWorld()!=at.getWorld() || actual.distanceSquared(at)>1.44) return false;
        if (actual.distanceSquared(at)>1e-8 && !gestures.reposition(p,at)) return false;
        if (p.getVelocity().lengthSquared()>.00001) p.setVelocity(new Vector());
        p.setFallDistance(0);
        p.resetFlyingTicks();
        return true;
    }
    boolean hold(Chain<Player> line) {
        var anchor=line.anchor();
        if (anchor.getLocation().distanceSquared(base)>.0001 && !gestures.reposition(anchor,base)) return false;
        if (line.count()==0) return fits(anchor,first);
        for (int i=1;i<=line.count();i++) {
            var p=line.members().get(i);
            var at=slot(i);
            if (!fits(p,at) || !position(p,at)) return false;
        }
        return true;
    }

    // The lead vaults around the helper instead of crossing through them. The last choice
    // is straight back, for one-block-wide ledges without any space to the side.
    record Landing(Location top,Location corner,Location end) {
        Location across(double t) { return between(between(top,corner,t),between(corner,end,t),t); }
        boolean safe(Player p) {
            if (!p.collidesAt(end.clone().subtract(0,.08,0))) return false;
            for (int i=1;i<=24;i++) if (!fits(p,across(i/24d))) return false;
            return true;
        }
    }
    Landing landing(Player p,int lifted) {
        var top=first.clone();
        top.setY(base.getY());
        if (!clear(p,first,top)) return null;
        double[] sides={.98,-.98,1.68,-1.68,0};
        for (double back:new double[]{.76,.32}) for (int i=0;i<sides.length;i++) {
            double side=sides[(i+lifted)%sides.length];
            if (side==0 && back<.7) continue;
            var shift=new Vector(-outward.getZ()*side,0,outward.getX()*side);
            var end=base.clone().add(outward.clone().multiply(-back)).add(shift);
            var corner=side==0 ? between(top,end,.5) : top.clone().add(shift);
            var route=new Landing(top,corner,end);
            if (route.safe(p)) return route;
        }
        return null;
    }
    boolean advance(Chain<Player> line,Chain.Step step,Landing landing) {
        var lead=line.members().get(1);
        if (!lead.collidesAt(landing.end.clone().subtract(0,.08,0))) return false;
        var next=new ArrayList<Location>();
        for (int i=1;i<=line.count();i++) {
            var p=line.members().get(i);
            Location at=i==1 ? step.across()>0 ? landing.across(step.across()) : between(first,landing.top,step.rise())
                    : slot(i).add(0,step.followerRise(base.getY()-first.getY()),0);
            if (!clear(p,p.getLocation(),at)) return false;
            next.add(at);
        }
        for (int i=0;i<next.size();i++) if (!position(line.members().get(i+1),next.get(i))) return false;
        return step.across()<1 || Gestures.supported(lead);
    }
    void slip(Player anchor) {
        var over=first.clone();
        over.setY(base.getY());
        if (clear(anchor,base,over) && !anchor.collidesAt(over.clone().subtract(0,.08,0))
                && gestures.reposition(anchor,over)) anchor.setVelocity(outward.clone().multiply(.12).setY(-.08));
    }
}
