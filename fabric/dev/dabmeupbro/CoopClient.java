package dev.dabmeupbro;

import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import static dev.dabmeupbro.CoopWire.Kind.*;

/** Presentation only. Elapsed time interpolates poses, never decides gameplay outcomes. */
public final class CoopClient {
    private record Motion(CoopWire event, long start) {
        float phase() { return Math.clamp((System.nanoTime()-start)/(event.ticks()*50_000_000f), 0f, 1f); }
    }
    public record Pose(float raise, float cross, float roll, float other, float reach) {}
    private static final ConcurrentHashMap<Integer, Motion> poses = new ConcurrentHashMap<>();
    private static ClientLevel world;
    private static CoopWire status;
    private static long received;

    static void init() {
        HudElementRegistry.addLast(Identifier.parse("dabmeupbro:rescue"), (g, delta) -> {
            if (!Controls.on("enabled") || !Controls.on("hud") || !TrialHud.allowed(TrialWire.HUD)) return;
            TrialHud.draw(g);
            var s = status;
            if (s == null) return;
            int x = g.guiWidth()/2, y = g.guiHeight()*3/4 - 22;
            boolean rescue = s.progress() > 0;
            float amount = rescue ? s.progress()/70f : s.ticks()/1000f;
            int color = rescue ? 0xff58ead0 : 0xffff565e;
            String text = (s.kind() == HELPING ? "Поднимаешь" : rescue ? "Тебя поднимают" : "Нок")
                    + (rescue ? " • " + s.progress()*100/70 + "%" : "") + "  |  " + ((s.ticks()+19)/20) + " с";
            g.fill(x-91,y-5,x+91,y+19,0xcc14161e);
            g.fill(x-85,y+10,x+85,y+14,0xff393c48);
            g.fill(x-85,y+10,x-85+(int)(170*amount),y+14,color);
            g.centeredText(Minecraft.getInstance().font,text,x,y,0xffffffff);
        });
    }
    static void clear() { world = null; poses.clear(); status = null; }
    static void tick(Minecraft mc) {
        if (world == null) return;
        if (mc.level != world || mc.player == null) { clear(); return; }
        if (mc.player.isDeadOrDying() || System.nanoTime()-received > 2_000_000_000L) status = null;
        poses.entrySet().removeIf(e -> e.getValue().phase() >= 1 || world.getEntity(e.getKey()) == null);
    }
    static void receive(Minecraft mc, CoopWire event) {
        if (mc.level == null || mc.player == null) return;
        if (mc.level != world) { clear(); world = mc.level; }
        var kind = event.kind();
        if (kind == HIDE || kind == BLEED || kind == HELPING) {
            if (mc.player.getId() != event.actor()) return;
            if (!Controls.on("hud") || !Controls.on("enabled")) {
                String label=kind==HIDE?"":event.progress()>0?"Поднятие: "+event.progress()*100/70+"%":"Нок • "+((event.ticks()+19)/20)+" с";
                mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(label));
            }
            status = kind == HIDE ? null : event;
            received = System.nanoTime();
            return;
        }
        if (!Controls.on("enabled")) return;
        if (kind == STOP) {
            poses.values().removeIf(m -> m.event.actor() == event.actor() && m.event.partner() == event.partner());
            return;
        }
        if (event.ticks() <= 0) return;
        var a = world.getEntity(event.actor());
        var b = world.getEntity(event.partner());
        if (a == null || b == null) return;
        Motion m = new Motion(event, System.nanoTime());
        poses.put(event.actor(),m);
        if (kind == DAB_CLAP || kind == PULL || kind == SAVED) poses.put(event.partner(),m);
        if (kind != DAB_CLAP && kind != PULL && kind != SAVED) return;
        double x = (a.getX()+b.getX())/2, y = (a.getY()+b.getY())/2+1.35, z = (a.getZ()+b.getZ())/2;
        var sound = kind == DAB_CLAP ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : kind == PULL ? SoundEvents.FISHING_BOBBER_THROW : SoundEvents.PLAYER_LEVELUP;
        float force=kind==DAB_CLAP?event.progress()/70f:.5f;
        if (Controls.on("sounds") && TrialHud.allowed(TrialWire.SOUND)) world.playLocalSound(x,y,z,sound,SoundSource.PLAYERS,.45f+force,1.4f-force*.55f,false);
        if (!Controls.on("particles") || !TrialHud.allowed(TrialWire.PARTICLES)) return;
        for (int i = 0; i < 6+force*22; i++) {
            double angle = i*Math.PI/8;
            world.addParticle(kind == SAVED ? ParticleTypes.HEART : ParticleTypes.ELECTRIC_SPARK, x,y,z,
                    Math.cos(angle)*.13, .03+(i%3)*.04, Math.sin(angle)*.13);
        }
    }

    public static Pose pose(int id) {
        Motion m = poses.get(id);
        if (m == null || !Controls.on("enabled") || !Controls.on("animations") || !TrialHud.allowed(TrialWire.ANIM)) return null;
        float t = m.phase();
        float fade = Math.min(1,Math.min(t,1-t)*10);
        float wave = (float)Math.sin(t*Math.PI);
        boolean helper = id == m.event.actor();
        return switch (m.event.kind()) {
            case DAB_CLAP -> {
                float strength=.78f+m.event.progress()/140f;
                yield new Pose(-1.65f*wave*strength,-.48f*wave,.25f*wave,-.52f*wave*strength,wave*strength);
            }
            case REACH -> new Pose(-1.42f*fade,-.18f*fade,.06f*fade,0,fade);
            case REACH_DOWN -> new Pose(-.77f*fade,-.12f*fade,.1f*fade,0,.68f*fade);
            case PULL -> new Pose(helper ? -(.75f+1.6f*t)*fade : -2.75f*fade,0,.13f*fade,helper ? -.9f*wave : -2.75f*fade,wave);
            case REVIVE -> new Pose(-.9f*fade,.1f*fade,0,-.9f*fade,(.68f+.14f*(float)Math.sin(t*25))*fade);
            case SAVED -> new Pose(-2.2f*wave,0,.32f*wave,-2.2f*wave,wave);
            default -> null;
        };
    }
}
