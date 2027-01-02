package dev.dabmeupbro;

import java.util.EnumMap;
import java.util.function.Function;
import static dev.dabmeupbro.Setting.*;

/** All gameplay components share this object. Reloaded synchronously on the server thread. */
final class Features {
    private final EnumMap<Setting,Object> values=new EnumMap<>(Setting.class);
    boolean pings, map, dab, pull, shoulders, boost, rightClick, downed, sos, glow, particles, sounds, animations,
            hud, dabQte, pullQte, weight, chains, damage, regen, streak, jokes, enabled;
    int flags, maxLinks;
    boolean swapQte, quickKey, compass, legacySos, airGrab, hunger;
    float hangExhaustion, liftExhaustion;
    boolean repeat, catchFalls;
    double height,horizontal,radius,catchRadius,recoil;

    Object value(Setting key) { return values.get(key); }
    boolean on(Setting key) { return enabled && (boolean)value(key); }
    int integer(Setting key) { return (int)value(key); }
    private double decimal(Setting key) { return (double)value(key); }

    void load(Function<String,Object> source) {
        for (var key:Setting.values()) values.put(key,key.fromConfig(source.apply(key.key)));
        enabled=(boolean)value(ENABLED);
        pings=on(PINGS); map=pings && on(MAP);
        rightClick=on(RIGHT_CLICK); shoulders=rightClick && on(SHOULDERS);
        boost=on(BOOST); repeat=boost && on(REPEAT); catchFalls=boost && on(CATCH);
        height=decimal(HEIGHT); horizontal=decimal(FORWARD); radius=decimal(RADIUS);
        catchRadius=decimal(CATCH_RADIUS); recoil=decimal(RECOIL);
        dab=on(DAB); pull=on(PULL);
        downed=on(DOWNED); sos=downed && on(SOS);
        glow=on(GLOW); particles=on(PARTICLES); sounds=on(SOUNDS); animations=on(ANIM);
        hud=on(HUD); swapQte=on(SWAP); quickKey=on(QUICK);
        compass=hud && on(COMPASS); legacySos=on(LEGACY);
        dabQte=on(DAB_QTE); pullQte=on(LIFT_QTE); weight=on(WEIGHT);
        chains=pull && on(CHAINS); maxLinks=integer(LINKS); airGrab=on(GRAB); hunger=on(HUNGER);
        hangExhaustion=(float)decimal(HANG_COST); liftExhaustion=(float)decimal(LIFT_COST);
        damage=on(DAMAGE); regen=on(REGEN); streak=on(STREAK); jokes=on(JOKES);
        flags=((dab||pull||boost||downed)?TrialWire.HAND:0)|(pings?TrialWire.PING:0)|(map?TrialWire.MAP:0)
                |(sounds?TrialWire.SOUND:0)|(particles?TrialWire.PARTICLES:0)|(animations?TrialWire.ANIM:0)
                |(hud?TrialWire.HUD:0)|(damage?TrialWire.DAMAGE:0)|(repeat?TrialWire.HOLD_INPUT:0);
    }
}
