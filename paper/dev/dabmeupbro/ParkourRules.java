package dev.dabmeupbro;

import java.util.Map;

/** Geometry in blocks and server ticks. A shoulder link never inherits the ledge load rules. */
final class ParkourRules {
    static <T> boolean stackable(Map<T,T> above,T base,T rider) {
        if (above.containsKey(base) || above.containsValue(rider)) return false;
        // The rider can already be carrying the bottom of another tower.
        for (T p=rider;p!=null;p=above.get(p)) if (base.equals(p)) return false;
        return true;
    }
    static boolean onShoulders(double dx,double dz,double baseWidth,double riderWidth) {
        double radius=.4*(baseWidth+riderWidth);
        return dx*dx+dz*dz<=radius*radius;
    }

    record Launch(double x,double y,double z) {}
    /** Measure the runner's own displacement, not their gaze or the helper moving towards them. */
    static final class RunUp {
        private double x,z,run;
        RunUp(double x,double z) { this.x=x; this.z=z; }
        Launch step(double nextX,double nextZ,double baseX,double baseZ,boolean sprinting) {
            double vx=nextX-x, vz=nextZ-z, dx=baseX-x, dz=baseZ-z;
            x=nextX; z=nextZ;
            double speed=Math.hypot(vx,vz), distance=Math.hypot(dx,dz);
            if (!sprinting || speed>.95 || distance<.01) { run=0; return null; }
            if (speed<.01) return null; // No movement packet this tick.
            double closing=(vx*dx+vz*dz)/distance;
            double remaining=Math.hypot(baseX-x,baseZ-z);
            if (closing<.65*speed || speed<.10 || remaining>=distance) { run=0; return null; }
            run+=distance-remaining;
            if (run<.45 || remaining>1.0) return null;
            // At normal gravity .59 clears two blocks, .70 clears the lip of a three-block wall.
            double up=.59+.11*Math.clamp((run-.45)/1.05,0,1);
            double scale=Math.min(1,.34/speed);
            return new Launch(vx*scale,up,vz*scale);
        }
    }
}
