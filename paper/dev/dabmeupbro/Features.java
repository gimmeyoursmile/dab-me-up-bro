package dev.dabmeupbro;

import org.bukkit.configuration.file.FileConfiguration;
import static dev.dabmeupbro.TrialWire.*;

final class Features {
    final boolean pings, map, dab, pull, shoulders, boost, rightClick, downed, sos, glow, particles, sounds, animations,
            hud, dabQte, pullQte, weight, chains, damage, regen, streak, jokes, enabled;
    final int flags, maxLinks;
    final boolean swapQte, quickKey, compass, legacySos, airGrab, hunger;
    final float hangExhaustion, liftExhaustion;
    Features(FileConfiguration c) {
        enabled=c.getBoolean("enabled",true);
        pings=c.getBoolean("features.pings",true);
        map=pings && c.getBoolean("features.map",true);
        rightClick=c.getBoolean("features.right-click",true);
        shoulders=rightClick && c.getBoolean("features.shoulders",true);
        boost=c.getBoolean("features.boost",true);
        dab=c.getBoolean("features.dab",true);
        pull=c.getBoolean("features.pull",true);
        downed=c.getBoolean("features.downed",true);
        sos=downed && c.getBoolean("features.sos",true);
        glow=c.getBoolean("features.glow",true);
        particles=c.getBoolean("features.particles",true);
        sounds=c.getBoolean("features.sounds",true);
        animations=c.getBoolean("features.animations",true);
        hud=c.getBoolean("features.hud",true);
        swapQte=c.getBoolean("compatibility.swap-qte",true);
        quickKey=c.getBoolean("compatibility.quick-key",true);
        compass=hud && c.getBoolean("compatibility.compass",true);
        legacySos=c.getBoolean("compatibility.legacy-sos",true);
        dabQte=c.getBoolean("dab.qte",true);
        pullQte=c.getBoolean("pull.qte",true);
        weight=c.getBoolean("pull.weight",true);
        chains=pull && c.getBoolean("pull.chains",true);
        maxLinks=Math.clamp(c.getInt("pull.max-hanging",3),1,5);
        airGrab=c.getBoolean("pull.air-grab",true);
        hunger=c.getBoolean("pull.hunger",true);
        hangExhaustion=exhaustion(c,"pull.hang-exhaustion",.12);
        liftExhaustion=exhaustion(c,"pull.lift-exhaustion",.6);
        damage=c.getBoolean("dab.damage",true);
        regen=c.getBoolean("dab.regeneration",true);
        streak=c.getBoolean("dab.streak",true);
        jokes=c.getBoolean("dab.death-messages",true);
        flags=((dab||pull||boost||downed)?HAND:0)|(pings?PING:0)|(map?MAP:0)|(sounds?SOUND:0)|
                (particles?PARTICLES:0)|(animations?ANIM:0)|(hud?HUD:0)|(damage?DAMAGE:0);
    }
    private static float exhaustion(FileConfiguration c,String key,double fallback) {
        double value=c.getDouble(key,fallback);
        return (float)(Double.isFinite(value) ? Math.clamp(value,0,4) : fallback);
    }
}
