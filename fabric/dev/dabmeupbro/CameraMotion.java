package dev.dabmeupbro;

/** Only take ownership of a first-person view. A manual perspective change wins for this scene. */
final class CameraMotion {
    enum Change { NONE, BACK, RESTORE }
    private static final class Ramp {
        private long start;
        private float from;
        private boolean target;
        float value(long now) {
            float t=DabAnim.smooth((now-start)/220f);
            return from+((target ? 1 : 0)-from)*t;
        }
        void to(boolean next,long now) {
            if (target==next) return;
            from=value(now); start=now; target=next;
        }
    }
    private final Ramp zoom=new Ramp(), side=new Ramp();
    private boolean owns,manual;
    boolean owns() { return owns; }
    float zoom(long now) { return zoom.value(now); }
    float side(long now) { return side.value(now); }

    Change tick(long now,boolean first,boolean back,boolean active,boolean pair) {
        if (owns && !back) { owns=false; manual=true; }
        if (!active) manual=false;
        if (!owns && active && !first) manual=true;
        zoom.to(active && !manual,now);
        side.to(active && pair && !manual,now);
        if (active && !owns && !manual) {
            owns=true;
            return Change.BACK;
        }
        if (!active && owns && zoom.value(now)==0) {
            owns=false;
            return Change.RESTORE;
        }
        return Change.NONE;
    }
}
