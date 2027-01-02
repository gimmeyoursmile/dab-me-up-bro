package dev.dabmeupbro;

import static dev.dabmeupbro.CoopWire.Kind.*;

/**
 * Pure animation math shared by tests and the client. No Minecraft imports and no gameplay
 * decisions: every value here is presentation only and is sampled by elapsed phase.
 */
public final class DabAnim {
    public static final float CLAP_CONTACT = .48f;
    public static final float OVERLOAD_CONTACT = .58f;
    private static final float DEG = (float)(Math.PI / 180.0);
    private static final float TWO_PI = (float)(Math.PI * 2.0);

    /** Joint rotations in radians and translations in model pixels, added to vanilla pose. */
    public record Joint(float xRot, float yRot, float zRot, float x, float y, float z) {
        public static final Joint ZERO = new Joint(0f, 0f, 0f, 0f, 0f, 0f);

        public Joint mirror() {
            return new Joint(xRot, -yRot, -zRot, -x, y, z);
        }

        public boolean isZero() {
            return xRot == 0f && yRot == 0f && zRot == 0f && x == 0f && y == 0f && z == 0f;
        }
    }

    /**
     * One additive pose. Root turn/lean/roll are degrees; step/lift are blocks; reach feeds the
     * first-person hand offset. Joints are applied after vanilla setupAnim rotations.
     */
    public record Pose(float turn, float lean, float roll, float step, float lift, float reach,
                       Joint body, Joint head, Joint rightArm, Joint leftArm,
                       Joint rightLeg, Joint leftLeg) {
        public static final Pose ZERO = new Pose(0f, 0f, 0f, 0f, 0f, 0f,
                Joint.ZERO, Joint.ZERO, Joint.ZERO, Joint.ZERO, Joint.ZERO, Joint.ZERO);

        public Pose withTurn(float value) {
            return new Pose(value, lean, roll, step, lift, reach,
                    body, head, rightArm, leftArm, rightLeg, leftLeg);
        }

        public Pose mirror() {
            return new Pose(-turn, lean, -roll, step, lift, reach,
                    body.mirror(), head.mirror(), leftArm.mirror(), rightArm.mirror(),
                    leftLeg.mirror(), rightLeg.mirror());
        }

        public boolean isZero() {
            return turn == 0f && lean == 0f && roll == 0f && step == 0f && lift == 0f && reach == 0f
                    && body.isZero() && head.isZero() && rightArm.isZero() && leftArm.isZero()
                    && rightLeg.isZero() && leftLeg.isZero();
        }
    }

    private DabAnim() {}

    public static float smooth(float t) {
        float x = Math.clamp(t, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    public static float ramp(float phase, float start, float end) {
        if (end <= start) return phase >= end ? 1f : 0f;
        return smooth((phase - start) / (end - start));
    }

    public static float edge(float phase, float in, float out) {
        return ramp(phase, 0f, in) * (1f - ramp(phase, out, 1f));
    }

    public static float contact(CoopWire.Kind kind) {
        return switch (kind) {
            case DAB_CLAP -> CLAP_CONTACT;
            case DAB_OVERLOAD -> OVERLOAD_CONTACT;
            default -> -1f;
        };
    }

    /** Shortest signed yaw delta from currentYaw to a point, clamped to +/-limit. */
    public static float faceDelta(float dx, float dz, float currentYaw, float limit) {
        if (dx == 0f && dz == 0f) return 0f;
        float target = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        return Math.clamp(wrapDegrees(target - currentYaw), -limit, limit);
    }

    public static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }

    public static boolean turnsTowardPartner(CoopWire.Kind kind) {
        return kind == DAB_QTE || kind == DAB_CLAP || kind == DAB_OVERLOAD;
    }

    /** The focus spans QTE -> clap/overload. Replacing the clip must not reset either neck. */
    public record Focus(int partner,long start,long end) {
        public static Focus begin(Focus old,int partner,long now,int ticks) {
            long start=old!=null && old.partner==partner && !old.expired(now) ? old.start : now;
            return new Focus(partner,start,now+ticks*50L);
        }
        public Focus stop(long now) { return new Focus(partner,start,Math.min(end,now)); }
        public boolean expired(long now) { return now-end>=200; }
        public float weight(long now) { return smooth((Math.min(now,end)-start)/160f)*(1-smooth((now-end)/200f)); }
    }

    public record Facing(float turn,float headYaw,float pitch) {}

    /** Degrees relative to the vanilla body. The camera is not an input to the target. */
    public static Facing facing(float dx,float dy,float dz,float bodyYaw,float headYaw,float pitch,
                                Pose pose,float weight) {
        double distance=Math.hypot(dx,dz);
        if (distance<.025 || weight<=0) return new Facing(0,headYaw,pitch);
        // Let the torso lead a little through the wind-up. Apply the big turn to the whole
        // avatar, leaving only a small counter-rotation between head and shoulders.
        double twist=pose.body.yRot*.36+pose.head.yRot*.16;
        float turn=wrapDegrees(faceDelta(dx,dz,bodyYaw,180)-(float)Math.toDegrees(twist));
        double down=-Math.atan2(dy,distance)+pose.head.xRot*.12;
        double x=Math.sin(twist)*Math.cos(down), y=-Math.sin(down), z=-Math.cos(twist)*Math.cos(down);
        // Undo the pose stack's pitch and roll before solving for local head angles. Otherwise
        // the eyes point into the ground on impact, or off to one side when the torso sways.
        double lean=pose.lean*DEG, roll=pose.roll*DEG+pose.head.zRot;
        double u=y*Math.cos(lean)-z*Math.sin(lean), v=y*Math.sin(lean)+z*Math.cos(lean);
        double right=x*Math.cos(roll)+u*Math.sin(roll), up=u*Math.cos(roll)-x*Math.sin(roll);
        float yaw=Math.clamp((float)Math.toDegrees(Math.atan2(right,-v)),-48f,48f);
        float tilt=Math.clamp((float)Math.toDegrees(Math.atan2(-up,Math.hypot(right,v))),-54f,54f);
        return new Facing(turn*weight,headYaw+(yaw-headYaw)*weight,pitch+(tilt-pitch)*weight);
    }

    /**
     * Sample a pose for one participant. {@code progress} is the wire progress (0..70) and
     * {@code actor} distinguishes the gesture initiator from the partner.
     */
    public static Pose pose(CoopWire.Kind kind, float phase, int progress, boolean actor) {
        float t = Math.clamp(phase, 0f, 1f);
        float strength = .78f + Math.clamp(progress, 0, 70) / 140f;
        return switch (kind) {
            case DAB_QTE -> {
                Pose p = qte(t);
                yield actor ? p : p.mirror();
            }
            case DAB_CLAP -> {
                Pose p = clap(t, strength);
                yield actor ? p : p.mirror();
            }
            case DAB_OVERLOAD -> {
                Pose p = overload(t, strength);
                yield actor ? p : p.mirror();
            }
            case REACH -> reach(t);
            case REACH_DOWN -> reachDown(t);
            case PULL -> pull(t, actor);
            case REVIVE -> revive(t);
            case SAVED -> saved(t);
            default -> Pose.ZERO;
        };
    }

    private static Pose qte(float t) {
        float fade = edge(t, .12f, .86f);
        if (fade == 0f) return Pose.ZERO;
        float beat = t * TWO_PI * 6f;
        float sway = (float)Math.sin(beat * .5f);
        float bounce = (1f - (float)Math.cos(beat)) * .5f;
        float aim = (float)Math.cos(beat);
        float hover = (float)Math.sin(beat + .55f);
        float lean = (2.5f + 2.0f * sway) * fade;
        float roll = 5.0f * sway * fade;
        float step = .025f * sway * fade;
        float lift = .055f * bounce * fade;
        float reach = .055f * bounce * fade;
        Joint body = joint(rad((5.0f + 3.0f * bounce) * fade), rad(-8.0f * sway * fade),
                rad(-4.0f * sway * fade), 0f, 0f, 0f);
        Joint head = joint(rad(2.5f * (float)Math.sin(beat + .5f) * fade), rad(4.0f * sway * fade),
                rad(-3.0f * sway * fade), 0f, 0f, 0f);
        Joint rightArm = joint((-.78f - .16f * aim) * fade, (-.30f + .16f * hover) * fade,
                (.30f + .12f * aim) * fade, 0f, 0f, 0f);
        Joint leftArm = joint((-.22f + .10f * (float)Math.sin(beat + 1f)) * fade,
                .18f * sway * fade, (-.32f - .10f * aim) * fade, 0f, 0f, 0f);
        Joint rightLeg = joint((-.08f * bounce - .05f * sway) * fade, 0f,
                (.06f + .03f * bounce) * fade, 0f, 0f, 0f);
        Joint leftLeg = joint((-.08f * bounce + .05f * sway) * fade, 0f,
                (-.06f - .03f * bounce) * fade, 0f, 0f, 0f);
        return new Pose(0f, lean, roll, step, lift, reach, body, head,
                rightArm, leftArm, rightLeg, leftLeg);
    }

    private static Pose clap(float t, float strength) {
        float draw = ramp(t, .04f, .30f) * (1f - ramp(t, .30f, .45f));
        float strike = ramp(t, .32f, .47f) * (1f - ramp(t, .57f, .90f));
        float recoil = recoil(t, CLAP_CONTACT, 7f, 9f, .86f);
        float d = draw * strength, h = strike * strength, r = recoil * strength;
        if (d == 0f && h == 0f && r == 0f) return Pose.ZERO;
        float lean = -3.4f * d + 9.5f * h + 2.5f * r;
        float roll = 3.5f * d - 5.5f * h - 1.8f * r;
        float step = -.045f * d + .17f * h;
        float lift = .012f * d + .022f * h + .012f * Math.abs(r);
        float reach = .10f * d + .62f * h + .08f * r;
        Joint body = joint(rad(3.0f * d + 7.0f * h), rad(13.0f * d - 17.0f * h),
                rad(-3.0f * d + 4.5f * h), 0f, 0f, 0f);
        Joint head = joint(rad(-2.5f * d + 4.5f * h - 1.5f * r), rad(4.0f * d - 6.0f * h),
                rad(-1.5f * r), 0f, 0f, 0f);
        Joint rightArm = joint(.42f * d - 1.62f * h + .24f * r, .22f * d - .44f * h + .10f * r,
                .32f * d + .10f * h - .05f * r, 0f, 0f, 0f);
        Joint leftArm = joint(.16f * d + .30f * h + .08f * r, -.10f * d - .12f * h,
                -.22f * d - .28f * h, 0f, 0f, 0f);
        Joint rightLeg = joint(rad(-4.0f * d + 12.0f * h), 0f, rad(4.0f * h), 0f, 0f, 0f);
        Joint leftLeg = joint(rad(-4.0f * d - 15.0f * h), 0f, rad(-4.0f * h), 0f, 0f, 0f);
        return new Pose(0f, lean, roll, step, lift, reach, body, head,
                rightArm, leftArm, rightLeg, leftLeg);
    }

    private static Pose overload(float t, float strength) {
        float wind = ramp(t, .04f, .32f) * (1f - ramp(t, .35f, .50f));
        float strike = ramp(t, .36f, .575f) * (1f - ramp(t, .70f, .93f));
        float tremor = ramp(t, .20f, .29f) * (1f - ramp(t, .36f, .43f))
                * (float)Math.sin(t * TWO_PI * 14f);
        float recoil = recoil(t, OVERLOAD_CONTACT, 6f, 8f, .88f);
        float d = wind * strength, h = strike * strength, r = recoil * strength;
        if (d == 0f && h == 0f && r == 0f) return Pose.ZERO;
        float tr = tremor * .04f * strength;
        float lean = -9.0f * d + 16.0f * h + 4.0f * r;
        float roll = 4.0f * d - 6.5f * h - 2.0f * r;
        float step = -.08f * d + .23f * h + .03f * r;
        float lift = -.03f * d - .02f * h + .015f * Math.abs(r);
        float reach = -.42f * d + .88f * h + .12f * r;
        Joint body = joint(rad(2.5f * d + 12.0f * h), rad(26.0f * d - 31.0f * h),
                rad(4.5f * d - 5.5f * h), 0f, 0f, 0f);
        Joint head = joint(rad(-4.0f * d + 8.0f * h - 2.0f * r), rad(8.0f * d - 10.0f * h),
                rad(-3.0f * r), 0f, 0f, 0f);
        Joint rightArm = joint(1.05f * d - 1.95f * h + .35f * r + tr,
                .35f * d - .58f * h + .12f * r - tr * .5f,
                .42f * d + .08f * h - .08f * r + tr, 0f, 0f, 0f);
        Joint leftArm = joint(-.60f * d + .55f * h + .10f * r, .20f * d - .15f * h,
                -.18f * d - .45f * h, 0f, 0f, 0f);
        Joint rightLeg = joint(rad(-6.0f * d + 18.0f * h), 0f, rad(4.0f * d + 5.0f * h),
                0f, 0f, 0f);
        Joint leftLeg = joint(rad(-10.0f * d - 22.0f * h), 0f, rad(-5.0f * d - 5.0f * h),
                0f, 0f, 0f);
        return new Pose(0f, lean, roll, step, lift, reach, body, head,
                rightArm, leftArm, rightLeg, leftLeg);
    }

    private static float recoil(float t, float contact, float frequency, float decay, float settle) {
        if (t <= contact) return 0f;
        float dt = t - contact;
        float wave = (float)Math.sin(dt * TWO_PI * frequency) * (float)Math.exp(-dt * decay);
        return wave * (1f - ramp(t, settle, 1f));
    }

    private static Pose reach(float t) {
        float fade = oldFade(t);
        return new Pose(0f, 0f, 0f, 0f, 0f, fade, Joint.ZERO, Joint.ZERO,
                joint(-1.42f * fade, -.18f * fade, .06f * fade, 0f, 0f, 0f),
                Joint.ZERO, Joint.ZERO, Joint.ZERO);
    }

    private static Pose reachDown(float t) {
        float fade = oldFade(t);
        return new Pose(0f, 0f, 0f, 0f, 0f, .68f * fade, Joint.ZERO, Joint.ZERO,
                joint(-.77f * fade, -.12f * fade, .1f * fade, 0f, 0f, 0f),
                Joint.ZERO, Joint.ZERO, Joint.ZERO);
    }

    private static Pose pull(float t, boolean helper) {
        float fade = oldFade(t);
        float wave = (float)Math.sin(t * Math.PI);
        Joint right = joint(-(helper ? .75f + 1.6f * t : 2.75f) * fade, 0f, .13f * fade,
                0f, 0f, 0f);
        Joint left = joint(helper ? -.9f * wave : -2.75f * fade, 0f, 0f, 0f, 0f, 0f);
        return new Pose(0f, 0f, 0f, 0f, 0f, wave, Joint.ZERO, Joint.ZERO,
                right, left, Joint.ZERO, Joint.ZERO);
    }

    private static Pose revive(float t) {
        float fade = oldFade(t);
        float wave = (float)Math.sin(t * 25f);
        return new Pose(0f, 0f, 0f, 0f, 0f, (.68f + .14f * wave) * fade, Joint.ZERO, Joint.ZERO,
                joint(-.9f * fade, .1f * fade, 0f, 0f, 0f, 0f),
                joint(-.9f * fade, 0f, 0f, 0f, 0f, 0f), Joint.ZERO, Joint.ZERO);
    }

    private static Pose saved(float t) {
        float wave = (float)Math.sin(t * Math.PI);
        return new Pose(0f, 0f, 0f, 0f, 0f, wave, Joint.ZERO, Joint.ZERO,
                joint(-2.2f * wave, 0f, .32f * wave, 0f, 0f, 0f),
                joint(-2.2f * wave, 0f, 0f, 0f, 0f, 0f), Joint.ZERO, Joint.ZERO);
    }

    private static float oldFade(float t) {
        return Math.min(1f, Math.min(t, 1f - t) * 10f);
    }

    private static float rad(float degrees) {
        return degrees * DEG;
    }

    private static Joint joint(float xRot, float yRot, float zRot, float x, float y, float z) {
        return new Joint(xRot, yRot, zRot, x, y, z);
    }
}
