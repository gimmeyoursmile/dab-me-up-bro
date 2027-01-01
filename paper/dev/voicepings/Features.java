package dev.voicepings;

import org.bukkit.configuration.file.FileConfiguration;
import static dev.voicepings.TrialWire.*;

final class Features {
    final boolean pings, map, dab, pull, rightClick, downed, sos, glow, particles, sounds, animations,
            hud, dabQte, pullQte, weight, chains, damage, regen, streak, jokes, enabled;
    final int flags, maxLinks;
    final boolean swapQte, quickKey, compass, legacySos;
    Features(FileConfiguration c) {
        enabled=c.getBoolean("enabled",true);
        pings=c.getBoolean("features.pings",true);
        map=pings && c.getBoolean("features.map",true);
        rightClick=c.getBoolean("features.right-click",true);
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
        damage=c.getBoolean("dab.damage",true);
        regen=c.getBoolean("dab.regeneration",true);
        streak=c.getBoolean("dab.streak",true);
        jokes=c.getBoolean("dab.death-messages",true);
        flags=((dab||pull||downed)?HAND:0)|(pings?PING:0)|(map?MAP:0)|(sounds?SOUND:0)|
                (particles?PARTICLES:0)|(animations?ANIM:0)|(hud?HUD:0)|(damage?DAMAGE:0);
    }
}
