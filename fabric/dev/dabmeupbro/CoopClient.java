package dev.dabmeupbro;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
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
    private static final ConcurrentHashMap<Integer,DabAnim.Focus> focus=new ConcurrentHashMap<>();
    private static final RenderStateDataKey<DabAnim.Pose> POSE=RenderStateDataKey.create(()->"dabmeupbro:gesture");
    private static final ConcurrentLinkedQueue<Impact> impacts = new ConcurrentLinkedQueue<>();
    private static ClientLevel world;
    private static CoopWire status;
    private static long received;

    static void init() {
        HudElementRegistry.addLast(Identifier.parse("dabmeupbro:rescue"), (g, delta) -> {
            if (!TrialHud.compact()) return;
            var s = status;
            if (s == null) { TrialHud.draw(g); return; }
            boolean rescue = s.progress() > 0;
            int percent=rescue ? s.progress()*100/70 : s.ticks()/10;
            String text=(s.kind()==HELPING ? "Поднимаешь" : rescue ? "Тебя поднимают" : "Нок")
                    +(rescue ? " "+percent+"%" : "")+" · "+((s.ticks()+19)/20)+" с";
            TrialHud.rescue(g,text,percent,rescue ? QteMeter.MINT : QteMeter.CORAL);
        });
    }
    static void clear() { world = null; poses.clear(); focus.clear(); impacts.clear(); status = null; }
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
        focus.entrySet().removeIf(e->e.getValue().expired(now/1_000_000L) || world.getEntity(e.getKey())==null
                || world.getEntity(e.getValue().partner())==null);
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
            long now=System.nanoTime()/1_000_000L;
            focus.replaceAll((id,f)->samePair(id,f.partner(),event) ? f.stop(now) : f);
            impacts.removeIf(i -> samePair(i.actor(), i.partner(), event));
            return;
        }
        if (event.ticks() <= 0) return;
        var a = world.getEntity(event.actor());
        var b = world.getEntity(event.partner());
        if (a == null || b == null) return;
        Motion m = new Motion(event, System.nanoTime());
        if (DabAnim.turnsTowardPartner(kind)) {
            long now=m.start()/1_000_000L;
            focus.compute(event.actor(),(id,f)->DabAnim.Focus.begin(f,event.partner(),now,event.ticks()));
            focus.compute(event.partner(),(id,f)->DabAnim.Focus.begin(f,event.actor(),now,event.ticks()));
        }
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

    static float partnerTurn(int id,float yaw) {
        var f=focus.get(id);
        if (world==null || f==null) return 0;
        var self=world.getEntity(id);
        var other=world.getEntity(f.partner());
        return self==null || other==null ? 0 : DabAnim.faceDelta((float)(other.getX()-self.getX()),
                (float)(other.getZ()-self.getZ()),yaw,180);
    }

    /** Sample once per rendered avatar. Head, helmet, held arm and root share the same frame. */
    public static void extract(AvatarRenderState state,float partial) {
        var data=(FabricRenderState)state;
        if (data.getData(POSE)!=null) data.setData(POSE,null);
        if (world==null || !canAnimate() || ChainClient.pose(state)!=null || ParkourClient.pose(state)!=null) return;
        Motion m=poses.get(state.id);
        var f=focus.get(state.id);
        if (m==null && f==null) return;
        var pose=DabAnim.Pose.ZERO;
        if (m!=null) {
            var event=m.event();
            if (event.kind()==REVIVE && state.id!=event.actor()) return;
            pose=DabAnim.pose(event.kind(),m.phase(),event.progress(),state.id==event.actor());
            if (!DabAnim.turnsTowardPartner(event.kind())) f=null;
        }
        if (f!=null) {
            var self=world.getEntity(state.id);
            var other=world.getEntity(f.partner());
            if (self!=null && other!=null) {
                var delta=other.getEyePosition(partial).subtract(self.getEyePosition(partial));
                var facing=DabAnim.facing((float)delta.x,(float)delta.y,(float)delta.z,state.bodyRot,state.yRot,state.xRot,
                        pose,f.weight(System.nanoTime()/1_000_000L));
                pose=pose.withTurn(facing.turn());
                state.yRot=facing.headYaw();
                state.xRot=facing.pitch();
            }
        }
        data.setData(POSE,pose);
    }
    public static DabAnim.Pose pose(AvatarRenderState state) {
        return ((FabricRenderState)state).getData(POSE);
    }
}
