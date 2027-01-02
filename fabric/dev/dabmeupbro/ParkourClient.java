package dev.dabmeupbro;

import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import static dev.dabmeupbro.ParkourWire.Kind.*;
import static dev.dabmeupbro.TrialWire.ANIM;
import static dev.dabmeupbro.TrialWire.PARTICLES;
import static dev.dabmeupbro.TrialWire.SOUND;

public final class ParkourClient {
    private static final RenderStateDataKey<ParkourAnim.Pose> POSE=RenderStateDataKey.create(()->"dabmeupbro:parkour");
    private static final Map<Integer,Motion> above=new HashMap<>(), below=new HashMap<>();
    // A fresh READY or another runner must not cut the previous runner's jump short.
    private static final Map<Integer,Motion> impacts=new HashMap<>();
    private static ClientLevel world;
    private static final long TICK=50_000_000L;
    private record Motion(ParkourWire link,long joined,long changed,long updated,float yaw) {
        ParkourAnim.Clip clip(long now) {
            return new ParkourAnim.Clip(link.kind(),(float)(now-joined)/TICK,(float)(now-changed)/TICK);
        }
        boolean expired(long now) {
            if (link.impact()) return now-changed>=ParkourAnim.THROW_TICKS*TICK;
            return now-updated>30*TICK;
        }
    }
    static void clear() { above.clear(); below.clear(); impacts.clear(); world=null; }
    private static void remove(int id) {
        var old=above.remove(id);
        if (old!=null) below.remove(old.link.partner(),old);
    }
    private static boolean alive(int id) {
        return world.getEntity(id) instanceof LivingEntity p && !p.isDeadOrDying();
    }
    static void tick(Minecraft mc) {
        if (world==null) return;
        if (mc.level!=world || mc.player==null || mc.player.isDeadOrDying()) { clear(); return; }
        long now=System.nanoTime();
        impacts.entrySet().removeIf(e->e.getValue().expired(now) || !alive(e.getKey()));
        if (!above.isEmpty()) for (var m:List.copyOf(above.values())) {
            if (m.expired(now) || !alive(m.link.base()) || !alive(m.link.partner())) remove(m.link.base());
        }
    }
    static boolean canCancel(int id) {
        return above.containsKey(id) || below.containsKey(id);
    }
    static boolean ready(int id) { var stand=above.get(id); return stand!=null && stand.link.kind()==READY; }
    static boolean animating(int id) {
        Motion a=above.get(id), b=below.get(id), hit=impacts.get(id);
        return (a!=null && a.link.has(ANIM)) || (b!=null && b.link.has(ANIM)) || (hit!=null && hit.link.has(ANIM));
    }

    static void receive(Minecraft mc,ParkourWire link) {
        if (link==null || mc.level==null || mc.player==null) return;
        if (world!=mc.level) { clear(); world=mc.level; }
        var old=above.get(link.base());
        int id=mc.player.getId();
        if (old!=null && (link.kind()==CLEAR || link.impact()) && Controls.on("hints")
                && (old.link.base()==id || old.link.partner()==id)) mc.player.sendOverlayMessage(Component.empty());
        if (link.kind()==CLEAR) { remove(link.base()); return; }
        long now=System.nanoTime();
        boolean same=old!=null && old.link.kind()==link.kind() && old.link.partner()==link.partner();
        boolean continuing=same || (old!=null && (old.link.kind()==SEAT && link.kind()==STAND
                || old.link.kind()==READY && (link.kind()==RUN || link.impact()) || old.link.kind()==RUN && link.kind()==LAUNCH));
        var base=world.getEntity(link.base());
        var other=world.getEntity(link.partner());
        float yaw=0;
        if (link.kind()==LAUNCH && old!=null && old.link.kind()==RUN) yaw=old.yaw;
        else if (base!=null && other!=null) yaw=(float)Math.toDegrees(Math.atan2(base.getX()-other.getX(),other.getZ()-base.getZ()));
        var motion=new Motion(link,continuing ? old.joined : now,same ? old.changed : now,now,yaw);
        if (link.impact()) {
            if (old!=null && old.link.kind()==RUN) remove(link.base());
            impacts.put(link.base(),motion);
            impacts.put(link.partner(),motion);
            boolean caught=link.kind()==CATCH;
            if (base!=null && Controls.on("enabled")) {
                double x=base.getX(), y=base.getY()+.7, z=base.getZ();
                if (link.has(SOUND) && Controls.on("sounds"))
                    world.playLocalSound(x,y,z,caught ? SoundEvents.WOOL_FALL : SoundEvents.PLAYER_ATTACK_SWEEP,
                            SoundSource.PLAYERS,.65f,caught ? .85f : 1.25f,false);
                if (link.has(PARTICLES) && Controls.on("particles")) for (int i=0;i<6;i++) {
                    double angle=i*Math.PI/3;
                    world.addParticle(ParticleTypes.CLOUD,x,y,z,.08*Math.cos(angle),.08,.08*Math.sin(angle));
                }
            }
            return;
        }
        remove(link.base());
        above.put(link.base(),motion);
        if (link.base()!=link.partner()) below.put(link.partner(),motion);
        if (!same && (link.base()==id || link.partner()==id) && Controls.on("hints")) {
            String cancel=Controls.on("enabled") ? "["+Controls.cancelKey()+"]" : "/hand cancel";
            String text=switch(link.kind()) {
                case SEAT -> id==link.base() ? "Держишь напарника • "+cancel+" отпустить"
                        : "["+Controls.button(mc.options.keyShift)+"] Встать на плечах • "+cancel+" слезть";
                case STAND -> id==link.base() ? "Держишь напарника" : "["+Controls.button(mc.options.keyJump)+"] Прыгнуть или шагни в сторону";
                case READY -> "Подсадка • жди разбега • "+cancel+" отменить";
                case RUN -> (id==link.base() ? "Буст • жди разбега" : "Буст • разбегись к напарнику")+" • "+cancel+" отменить";
                default -> "";
            };
            mc.player.sendOverlayMessage(Component.literal(text));
        }
    }

    private static void face(AvatarRenderState state,float yaw,float weight) {
        float delta=DabAnim.wrapDegrees(yaw-state.bodyRot)*weight;
        state.bodyRot+=delta;
        state.yRot=Math.clamp(DabAnim.wrapDegrees(state.yRot-delta),-65,65);
    }
    public static void extract(AvatarRenderState state,float partial) {
        var data=(FabricRenderState)state;
        if (data.getData(POSE)!=null) data.setData(POSE,null);
        if (world==null || !animating(state.id) || ChainClient.pose(state)!=null
                || !Controls.on("enabled") || !Controls.on("animations")) return;
        Motion up=above.get(state.id), down=below.get(state.id), hit=impacts.get(state.id);
        long now=System.nanoTime();
        ParkourAnim.Pose pose;
        if ((up!=null && up.link.shoulders()) || (down!=null && down.link.shoulders())) {
            var seat=down!=null && down.link.shoulders() ? down.clip(now) : null;
            var hold=up!=null && up.link.shoulders() ? up.clip(now) : null;
            pose=ParkourAnim.shoulders(seat,hold);
            if (seat!=null && world.getEntity(down.link.base()) instanceof LivingEntity lower) {
                var root=lower.getRootVehicle() instanceof LivingEntity p ? p : lower;
                float yaw=root.yBodyRotO+partial*DabAnim.wrapDegrees(root.yBodyRot-root.yBodyRotO);
                face(state,yaw,seat.enter()*(1-seat.rise()));
            }
        } else if (hit!=null && hit.link.has(ANIM)) {
            if (hit.link.base()==state.id) {
                pose=ParkourAnim.helper(hit.clip(now));
                state.isCrouching=false;
                if (hit.link.kind()==LAUNCH) face(state,hit.yaw,pose.arms()*DabAnim.ramp(hit.clip(now).elapsed(),0,3));
            } else pose=ParkourAnim.runner(hit.clip(now));
        } else if (up!=null) {
            pose=ParkourAnim.helper(up.clip(now));
            state.isCrouching=false;
            if (up.link.kind()!=READY) {
                float turn=up.link.kind()==RUN ? DabAnim.ramp(up.clip(now).elapsed(),0,4) : pose.arms();
                face(state,up.yaw,turn);
            }
        } else return; // Keep the runner's natural sprint.
        if ((up!=null || hit!=null && hit.link.base()==state.id) && !state.isUsingItem) {
            state.leftHandItemState.clear();
            state.rightHandItemState.clear();
        }
        data.setData(POSE,pose);
    }
    public static ParkourAnim.Pose pose(AvatarRenderState state) { return ((FabricRenderState)state).getData(POSE); }
}
