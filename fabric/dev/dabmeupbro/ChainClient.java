package dev.dabmeupbro;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.LivingEntity;
import static dev.dabmeupbro.TrialWire.*;

/** Persistent grips are refreshed as a group. A refresh never restarts the catch animation. */
public final class ChainClient {
    private record Link(ChainWire line,int index,long joined,long received) {}
    private static final Map<Integer,Link> links=new HashMap<>();
    private static final RenderStateDataKey<ChainAnim.Pose> POSE=RenderStateDataKey.create(()->"dabmeupbro:grip");
    private static ClientLevel world;
    private static int localId;

    static void clear() { links.clear(); world=null; }
    static void tick(Minecraft mc) {
        if (world==null) return;
        if (world!=mc.level || mc.player==null || mc.player.isDeadOrDying()) { clear(); return; }
        long now=System.nanoTime();
        // Lost snapshots, untracking or a server reload must not leave a stale pose or input lock.
        links.entrySet().removeIf(e->now-e.getValue().received>1_500_000_000L
                || !(world.getEntity(e.getKey()) instanceof LivingEntity p) || p.isDeadOrDying());
    }
    static boolean contains(int id) { return links.containsKey(id); }
    static ChainWire local() { Link l=links.get(localId); return l==null ? null : l.line; }
    public static boolean holding() { return local()!=null && Controls.on("enabled"); }
    static void receive(Minecraft mc,ChainWire line) {
        if (line==null || mc.level==null || mc.player==null || mc.player.isDeadOrDying()) return;
        if (world!=mc.level) { clear(); world=mc.level; }
        localId=mc.player.getId();
        long now=System.nanoTime();
        links.entrySet().removeIf(e->e.getValue().line.anchor()==line.anchor()
                && (line.mode()==CLEAR || !line.members().contains(e.getKey())));
        if (line.mode()==CLEAR) return;
        for (int i=0;i<line.members().size();i++) {
            int id=line.members().get(i);
            Link old=links.get(id);
            long joined=old!=null && old.line.anchor()==line.anchor() ? old.joined : now;
            links.put(id,new Link(line,i,joined,now));
            if (id==localId && (!Controls.on("enabled") || !Controls.on("hud") || !line.has(HUD))) {
                String tip=Controls.on("enabled") ? TrialHud.chainTip(line,i) : "Прыжок • /hand cancel";
                mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(line.status(i)+" • "+tip));
            }
        }
    }

    /** Resolve positions once during extraction. Body, armour and sleeves then share immutable joints. */
    public static void extract(AvatarRenderState state,float partial) {
        var data=(FabricRenderState)state;
        if (data.getData(POSE)!=null) data.setData(POSE,null);
        Link link=links.get(state.id);
        if (link==null || world==null || !link.line.has(ANIM) || !Controls.on("enabled") || !Controls.on("animations")) return;
        var ids=link.line.members();
        var feet=new ChainAnim.Feet[ids.size()];
        for (int i=0;i<feet.length;i++) {
            if (!(world.getEntity(ids.get(i)) instanceof LivingEntity p) || p.getScale()<=0) continue;
            feet[i]=new ChainAnim.Feet(p.xOld+(p.getX()-p.xOld)*partial,p.yOld+(p.getY()-p.yOld)*partial,
                    p.zOld+(p.getZ()-p.zOld)*partial,p.getScale());
        }
        if (feet[link.index]==null) return;
        var root=world.getEntity(link.line.anchor());
        double ticks=(root==null ? 0 : root.tickCount)+partial;
        float caught=(System.nanoTime()-link.joined)/300_000_000f;
        var pose=ChainAnim.pose(link.line,link.index,feet,ticks,caught);
        state.bodyRot=pose.yaw();
        // The absolute braced pose already includes the crouch; don't add vanilla's -2px offset.
        state.isCrouching=false;
        state.swimAmount=0;
        // Keep shields and blocks from hiding the contact. This only affects the third-person
        // item layer for the occupied hand; inventory and active item use are untouched.
        if (!state.isUsingItem) {
            if (link.index==0) {
                (pose.leftUp() ? state.rightHandItemState : state.leftHandItemState).clear();
            } else if (pose.hanging()) {
                boolean both=link.index<ids.size()-1;
                if (both || pose.leftUp()) state.leftHandItemState.clear();
                if (both || !pose.leftUp()) state.rightHandItemState.clear();
            }
        }
        data.setData(POSE,pose);
    }
    public static ChainAnim.Pose pose(AvatarRenderState state) {
        return ((FabricRenderState)state).getData(POSE);
    }
}
