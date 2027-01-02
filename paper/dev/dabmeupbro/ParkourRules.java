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

    /** Invert vanilla's vertical movement: move by v, subtract gravity, then apply drag. */
    private static double impulse(double wall) {
        double low=0, high=3.8;
        for (int i=0;i<20;i++) {
            double trial=(low+high)/2, height=0;
            for (double v=trial;v>0;v=(v-.08)*.98) height+=v;
            if (height<wall+.10) low=trial; else high=trial;
        }
        return high;
    }

    /** A tap leaves one charge; a confirmed hold only stays live while both keys are down. */
    static final class Stance {
        private boolean pressed, repeating, used;
        private int last;
        Stance(boolean pressed,int tick) { this.pressed=pressed; last=tick; }
        void pulse(int tick) { if (pressed) { repeating=true; last=tick; } }
        void release() { pressed=false; }
        void serve() { used=true; }
        boolean ready() { return !used || (pressed && repeating); }
        boolean live(int tick,boolean crouching) {
            if (!crouching || tick-last>12) release();
            return pressed || (!used && !repeating);
        }
    }

    // Test the swept path of the feet, not just the last tick. A normal flat-ground jump
    // barely reaches hand height on the way down and must not consume a waiting boost.
    static boolean crossesHands(double x0,double y0,double z0,double x1,double y1,double z1,
                                double fall,double radius) {
        final double hands=1.22;
        if (y0<=hands || y1>hands || y1<-.5 || (fall<.38 && y0-y1<.25)) return false;
        double t=(y0-hands)/(y0-y1);
        double x=x0+(x1-x0)*t, z=z0+(z1-z0)*t;
        return x*x+z*z<=radius*radius;
    }

    /** Measure the runner's own displacement, not their gaze or the helper moving towards them. */
    static final class RunUp {
        private double x,z,run;
        private boolean used;
        RunUp(double x,double z) { this.x=x; this.z=z; }
        void served() { used=true; run=0; }
        Launch step(double nextX,double nextZ,double baseX,double baseZ,boolean sprinting,Features config) {
            double vx=nextX-x, vz=nextZ-z, dx=baseX-x, dz=baseZ-z;
            x=nextX; z=nextZ;
            double speed=Math.hypot(vx,vz), distance=Math.hypot(dx,dz);
            double remaining=Math.hypot(baseX-x,baseZ-z);
            if (remaining>config.radius+.55) used=false;
            if (used) return null;
            if (!sprinting || speed>.95 || distance<.01) { run=0; return null; }
            if (speed<.01) return null; // No movement packet this tick.
            double closing=(vx*dx+vz*dz)/distance;
            if (closing<.65*speed || speed<.10 || remaining>=distance) { run=0; return null; }
            run+=distance-remaining;
            if (run<.45 || remaining>config.radius) return null;
            double up=impulse(config.height*(2+Math.clamp((run-.45)/1.05,0,1))/3);
            double scale=config.horizontal/speed;
            return new Launch(vx*scale,up,vz*scale);
        }
    }
}
