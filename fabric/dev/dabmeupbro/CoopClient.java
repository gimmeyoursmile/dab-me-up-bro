package dev.dabmeupbro;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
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
        float phase() {
            if (event.ticks() <= 0) return 1f;
            double elapsed = (double)(System.nanoTime() - start);
            return Math.clamp((float)(elapsed / (event.ticks() * 50_000_000.0)), 0f, 1f);
        }
    }
    private record Impact(CoopWire.Kind kind, int actor, int partner, long due,
                          double x, double y, double z, float force) {}
    private static final ConcurrentHashMap<Integer, Motion> poses = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Impact> impacts = new ConcurrentLinkedQueue<>();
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
    static void clear() { world = null; poses.clear(); impacts.clear(); status = null; }
    static CoopWire.Kind action(int id) {
        Motion m=poses.get(id);
        if (m!=null) return m.event.kind();
        // The rescued player is part of the scene without playing the helper's arm pose.
        if (status!=null && status.actor()==id && status.progress()>0) return REVIVE;
        return null;
    }
    static void tick(Minecraft mc) {
        if (world == null) return;
        if (mc.level != world || mc.player == null || mc.player.isDeadOrDying()) { clear(); return; }
        long now = System.nanoTime();
        if (now-received > 2_000_000_000L) status = null;
        boolean flush = !canAnimate();
        for (Impact impact : impacts) {
            if ((flush || now >= impact.due()) && impacts.remove(impact)) emitImpact(impact);
        }
        poses.entrySet().removeIf(e -> e.getValue().phase() >= 1f || world.getEntity(e.getKey()) == null);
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
            poses.values().removeIf(m -> samePair(m.event(), event));
            impacts.removeIf(i -> samePair(i.actor(), i.partner(), event));
            return;
        }
        if (event.ticks() <= 0) return;
        var a = world.getEntity(event.actor());
        var b = world.getEntity(event.partner());
        if (a == null || b == null) return;
        Motion m = new Motion(event, System.nanoTime());
        switch (kind) {
            case PULL -> {
                if (!ChainClient.contains(event.actor())) {
                    poses.put(event.actor(),m);
                    poses.put(event.partner(),m);
                }
            }
            case DAB_QTE, DAB_CLAP, DAB_OVERLOAD, REVIVE, SAVED -> {
                poses.put(event.actor(), m);
                poses.put(event.partner(), m);
            }
            case REACH, REACH_DOWN -> poses.put(event.actor(), m);
            default -> { return; }
        }
        double x = (a.getX()+b.getX())/2, y = (a.getY()+b.getY())/2+1.35, z = (a.getZ()+b.getZ())/2;
        float force = kind == DAB_CLAP || kind == DAB_OVERLOAD ? Math.clamp(event.progress()/70f, 0f, 1f) : .5f;
        if (kind == DAB_CLAP || kind == DAB_OVERLOAD) {
            long due = m.start() + (long)(DabAnim.contact(kind) * event.ticks() * 50_000_000.0);
            var impact = new Impact(kind, event.actor(), event.partner(), due, x, y, z, force);
            if (canAnimate()) impacts.add(impact);
            else emitImpact(impact);
        } else if (kind == PULL || kind == SAVED) {
            emitImpact(new Impact(kind, event.actor(), event.partner(), 0, x, y, z, force));
        }
    }

    private static boolean canAnimate() {
        return Controls.on("enabled") && Controls.on("animations") && TrialHud.allowed(TrialWire.ANIM);
    }
    private static boolean samePair(CoopWire a, CoopWire b) {
        return samePair(a.actor(), a.partner(), b);
    }
    private static boolean samePair(int a, int b, CoopWire other) {
        return (a == other.actor() && b == other.partner()) || (a == other.partner() && b == other.actor());
    }
    private static void emitImpact(Impact impact) {
        ClientLevel level = world;
        if (level == null) return;
        var kind = impact.kind();
        float force = impact.force();
        if (Controls.on("sounds") && TrialHud.allowed(TrialWire.SOUND)) {
            var sound = switch (kind) {
                case DAB_CLAP, DAB_OVERLOAD -> SoundEvents.PLAYER_ATTACK_KNOCKBACK;
                case PULL -> SoundEvents.FISHING_BOBBER_THROW;
                case SAVED -> SoundEvents.PLAYER_LEVELUP;
                default -> null;
            };
            if (sound != null) {
                float volume = kind == DAB_OVERLOAD ? .55f+.55f*force : .45f+force;
                float pitch = kind == DAB_OVERLOAD ? 1.25f-.45f*force : 1.4f-force*.55f;
                level.playLocalSound(impact.x(), impact.y(), impact.z(), sound, SoundSource.PLAYERS, volume, pitch, false);
            }
        }
        if (!Controls.on("particles") || !TrialHud.allowed(TrialWire.PARTICLES)) return;
        double x = impact.x(), y = impact.y(), z = impact.z();
        if (kind == DAB_OVERLOAD) {
            int sparks = 12 + (int)(force*32);
            for (int j = 0; j < sparks; j++) {
                double angle = j*Math.PI*2/sparks;
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z,
                        Math.cos(angle)*(.15+.05*(j%3)), .04+(j%3)*.04, Math.sin(angle)*(.15+.05*(j%3)));
            }
            int crits = 10 + (int)(force*22);
            for (int j = 0; j < crits; j++) {
                double angle = j*Math.PI*2/crits;
                level.addParticle(ParticleTypes.CRIT, x, y, z,
                        Math.cos(angle)*(.08+.06*(j%4)), .05+(j%3)*.05, Math.sin(angle)*(.08+.06*(j%4)));
            }
            return;
        }
        int count = 6 + (int)(force*22);
        for (int j = 0; j < count; j++) {
            double angle = j*Math.PI/8;
            level.addParticle(kind == SAVED ? ParticleTypes.HEART : ParticleTypes.ELECTRIC_SPARK, x, y, z,
                    Math.cos(angle)*.13, .03+(j%3)*.04, Math.sin(angle)*.13);
        }
    }

    /** Joint-only sample for the player model and first-person hand. */
    public static DabAnim.Pose pose(int id) {
        return sample(id, 0f, false);
    }

    /** Full sample including the root yaw adjustment toward the partner, in degrees. */
    public static DabAnim.Pose pose(int id, float currentYaw) {
        return sample(id, currentYaw, true);
    }

    private static DabAnim.Pose sample(int id, float currentYaw, boolean wantTurn) {
        if (!canAnimate()) return null;
        Motion m = poses.get(id);
        if (m == null) return null;
        float t = m.phase();
        if (t >= 1f) return null;
        var event = m.event();
        if (event.kind()==REVIVE && id!=event.actor()) return null;
        var pose = DabAnim.pose(event.kind(), t, event.progress(), id == event.actor());
        if (!wantTurn || !DabAnim.turnsTowardPartner(event.kind()) || world == null) return pose;
        int otherId = id == event.actor() ? event.partner() : event.actor();
        var self = world.getEntity(id);
        var other = world.getEntity(otherId);
        if (self == null || other == null) return pose;
        float dx = (float)(other.getX() - self.getX());
        float dz = (float)(other.getZ() - self.getZ());
        float turn = DabAnim.faceDelta(dx, dz, currentYaw, DabAnim.MAX_TURN)
                * DabAnim.faceWeight(event.kind(), t);
        return pose.withTurn(turn);
    }
}
