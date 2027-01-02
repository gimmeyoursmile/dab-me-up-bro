package dev.dabmeupbro;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

public final class SceneCamera {
    private static CameraMotion motion=new CameraMotion();
    private static ClientLevel world;
    private static long offerUntil=Long.MIN_VALUE;

    private static void view(Minecraft mc,CameraType type) {
        mc.options.setCameraType(type);
        mc.gameRenderer.checkEntityPostEffect(type.isFirstPerson() ? mc.getCameraEntity() : null);
    }
    static void reset(Minecraft mc) {
        if (motion.owns() && mc.options.getCameraType()==CameraType.THIRD_PERSON_BACK) view(mc,CameraType.FIRST_PERSON);
        motion=new CameraMotion();
        world=null;
        offerUntil=Long.MIN_VALUE;
    }
    static void tick(Minecraft mc) {
        if (world!=null && world!=mc.level) reset(mc);
        if (mc.level==null || mc.player==null || mc.player.isDeadOrDying() || mc.player.isSpectator()
                || mc.getCameraEntity()!=mc.player || !Controls.on("enabled") || !Controls.on("auto-camera")
                || !Controls.on("animations") || !TrialHud.allowed(TrialWire.ANIM)) {
            if (world!=null) reset(mc);
            return;
        }
        world=mc.level;
        int id=mc.player.getId();
        var action=CoopClient.action(id);
        var chain=ChainClient.local();
        long now=System.nanoTime()/1_000_000L;
        // Bridge the six-tick double-click window between the offer and the clap/QTE.
        if (action==CoopWire.Kind.REACH) offerUntil=now+350;
        boolean active=action!=null || now<offerUntil || (chain!=null && chain.has(TrialWire.ANIM))
                || ParkourClient.animating(id);
        boolean pair=action!=null && DabAnim.turnsTowardPartner(action);
        var current=mc.options.getCameraType();
        boolean starting=!motion.orbiting() && motion.side(now)==0;
        switch (motion.tick(now,current.isFirstPerson(),current==CameraType.THIRD_PERSON_BACK,active,pair)) {
            case BACK -> view(mc,CameraType.THIRD_PERSON_BACK);
            case RESTORE -> view(mc,CameraType.FIRST_PERSON);
            case NONE -> {}
        }
        if (starting && motion.orbiting()) motion.startOrbit(CoopClient.partnerTurn(id,mc.player.getYRot()));
    }
    public static boolean orbit(double dx,double dy) {
        return motion.owns() && Minecraft.getInstance().options.getCameraType()==CameraType.THIRD_PERSON_BACK
                && motion.turn(dx,dy);
    }
    public static boolean owns() { return motion.owns(); }
    public static float distance(long now) { return .17f+.83f*motion.zoom(now); }
    public static float yawOffset(long now) { return motion.yawOffset(now); }
    public static float pitch(long now,float normal) { return motion.pitch(now,normal); }
}
