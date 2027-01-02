package dev.dabmeupbro;

import dev.dabmeupbro.DabAnim.Joint;
import static dev.dabmeupbro.DabAnim.ramp;
import static dev.dabmeupbro.ParkourWire.Kind.*;

/** Time in ticks. Limbs blend towards absolute rotations, leaving the carrier's gait intact. */
public final class ParkourAnim {
    public static final int THROW_TICKS=13;
    public record Clip(ParkourWire.Kind kind,float age,float elapsed) {
        public float enter() { return ramp(age,0,4); }
        public float rise() { return kind==STAND ? ramp(elapsed,0,5) : 0; }
    }
    public record Pose(float lean,float lift,float step,float reach,float arms,float legs,
                       Joint rightArm,Joint leftArm,Joint rightLeg,Joint leftLeg) {}

    private static Joint limb(float pitch,float yaw,float roll,float x) {
        return new Joint(pitch,yaw,roll,x,0,0);
    }

    /** A middle player can be both sitting and supporting somebody else's legs. */
    public static Pose shoulders(Clip below,Clip above) {
        float riding=below==null ? 0 : below.enter();
        float rising=below==null ? 0 : below.rise();
        float seated=riding*(1-rising);
        float balance=(float)Math.sin(rising*Math.PI);
        float hold=above==null ? 0 : above.enter();
        float raised=above==null ? 0 : above.rise();
        var leg=limb(-.91f*(1-rising),.35f-.2f*rising,.14f-.08f*rising,-1.55f+.5f*rising);
        var arm=above!=null
                ? limb(-1.24f-1.72f*raised-.22f*seated,.20f-.14f*raised,.10f,0)
                : limb(-.68f+.41f*rising,-.12f,.34f+.64f*balance+.16f*rising,0);
        return new Pose(3*seated+9*balance,-.26f*seated-.06f*balance,-.21f*seated,
                hold*(.45f+.35f*raised),above!=null ? hold : riding,riding,arm,arm.mirror(),leg,leg.mirror());
    }

    public static Pose helper(Clip clip) {
        if (clip.kind()==CATCH) return catchFall(clip,true);
        float t=clip.kind()==LAUNCH ? clip.elapsed() : 0;
        float push=ramp(t,0,3.5f);
        float weight=clip.enter()*(1-ramp(t,5,THROW_TICKS));
        float crouch=1-push;
        // Palms meet low in front, then separate and follow through overhead.
        var arm=limb(-.85f-1.94f*push,-.50f*crouch,-.24f*crouch+.22f*push,0);
        var front=limb(-.56f*crouch,.12f,.14f,-.5f);
        var back=limb(.54f*crouch,-.12f,-.14f,.5f);
        return new Pose((12-19*push)*weight,-.13f*crouch*weight,0,(.5f+.5f*push)*weight,
                weight,weight,arm,arm.mirror(),front,back);
    }
    public static Pose runner(Clip clip) {
        if (clip.kind()==CATCH) return catchFall(clip,false);
        float t=clip.elapsed();
        float weight=1-ramp(t,5,THROW_TICKS);
        float leap=ramp(t,0,5);
        return new Pose((11-17*leap)*weight,0,0,.38f*weight,weight,weight,
                limb(-1.22f-1.25f*leap,0,.25f,0),limb(.84f-.76f*leap,0,-.46f,0),
                limb(-1.32f+.65f*leap,.15f,.10f,0),limb(.48f-.37f*leap,-.15f,-.08f,0));
    }

    private static Pose catchFall(Clip clip,boolean helper) {
        float t=clip.elapsed();
        float bend=ramp(t,0,3)*(1-ramp(t,4,11));
        float weight=1-ramp(t,6,THROW_TICKS);
        if (helper) {
            // Open above the shoulders, absorb the load and draw the arms in to the chest.
            var arm=limb(-2.58f+1.39f*bend,-.31f*bend,.31f-.47f*bend,0);
            var knee=limb(-.2f-.55f*bend,.06f,.19f,-.4f);
            return new Pose((-6+26*bend)*weight,-.24f*bend,-.06f*bend,.72f*weight,
                    weight,weight,arm,arm.mirror(),knee,limb(.34f+.4f*bend,0,-.2f,.45f));
        }
        var arm=limb(-.87f-.43f*bend,.17f,.76f-.22f*bend,0);
        var leg=limb(-.21f-.62f*bend,.08f,.16f,-.34f);
        return new Pose(18*bend,-.12f*bend,0,.32f*weight,weight,weight,arm,arm.mirror(),leg,leg.mirror());
    }
}
