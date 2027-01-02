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
    private boolean owns,manual,orbit;
    private float yaw,pitch;
    boolean owns() { return owns; }
    boolean orbiting() { return orbit; }
    float zoom(long now) { return zoom.value(now); }
    float side(long now) { return side.value(now); }
    float yawOffset(long now) { return yaw*side.value(now); }
    float pitch(long now,float normal) { return normal+(pitch-normal)*side.value(now); }
    void startOrbit(float toward) {
        yaw=DabAnim.wrapDegrees(toward+36);
        pitch=12;
    }
    boolean turn(double dx,double dy) {
        if (!orbit) return false;
        // Input already includes vanilla sensitivity and both inversion preferences.
        yaw+=(float)dx*.15f;
        pitch=Math.clamp(pitch+(float)dy*.15f,-82,82);
        return true;
    }

    Change tick(long now,boolean first,boolean back,boolean active,boolean pair) {
        if (owns && !back) { owns=false; manual=true; }
        if (!active) manual=false;
        if (!owns && active && !first) manual=true;
        boolean next=active && pair && !manual;
        if (orbit && !next && side.value(now)==1) yaw=DabAnim.wrapDegrees(yaw);
        orbit=next;
        zoom.to(active && !manual,now);
        side.to(orbit,now);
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
