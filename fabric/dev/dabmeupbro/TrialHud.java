package dev.dabmeupbro;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import static dev.dabmeupbro.TrialWire.*;

final class TrialHud {
    private static ClientLevel world;
    private static TrialWire server, trial;
    private static long heartbeat, update;
    static boolean connected() { return server!=null && System.nanoTime()-heartbeat<6_000_000_000L; }
    static boolean allowed(int mask) { return !connected() || server.has(mask); }
    static boolean active() { return ChainClient.local()!=null || (trial!=null && System.nanoTime()-update<1_500_000_000L); }
    static void clear() { server=null; trial=null; world=null; }
    static boolean compact() { return Controls.on("enabled") && Controls.on("hud") && allowed(HUD); }
    static void receive(Minecraft mc,TrialWire state) {
        if (state==null || mc.level==null) return;
        if (world!=mc.level) clear();
        world=mc.level; server=state; heartbeat=System.nanoTime();
        if (state.mode()==IDLE) return;
        trial=state.mode()==CLEAR ? null : state;
        update=heartbeat;
        if (mc.player==null || compact()) return;
        if (state.mode()==DAB) hotbar(mc,QteMeter.dab(state.value(),state.ticks(),state.extra()),true);
        else mc.player.sendOverlayMessage(Component.literal(legacyHint(state)));
    }
    static void tick(Minecraft mc) {
        if (world!=mc.level || mc.player==null || mc.player.isDeadOrDying()) clear();
    }
    private static String key() {
        return Controls.on("hints") ? "["+(Controls.on("enabled") ? Controls.tapKey() : "Прыжок")+"] " : "";
    }
    private static void hotbar(Minecraft mc,QteMeter meter,boolean canTap) {
        var line=Component.empty();
        if (canTap) line.append(key());
        meter.hotbar((text,rgb)->line.append(Component.literal(text).withColor(rgb)));
        mc.player.sendOverlayMessage(line);
    }
    static void chainHotbar(Minecraft mc,ChainWire s,int index) {
        if (s.mode()==LIFT) hotbar(mc,QteMeter.lift(s),!s.has(ChainWire.TIRED) && !s.has(ChainWire.ANCHOR_TIRED));
        else mc.player.sendOverlayMessage(Component.literal(chainHint(s,index)));
    }
    private static String chainHint(ChainWire s,int index) {
        if (s.mode()==REEL) return "Тянем · осталось "+(s.members().size()-1);
        String who=index==0 ? "Цепь ×"+(s.members().size()-1) : "Звено "+index+"/"+(s.members().size()-1);
        if (s.members().size()==1) who="Рука протянута";
        else if (s.has(ChainWire.TIRED)) who+=" · поешь";
        else if (s.has(ChainWire.ANCHOR_TIRED)) who+=" · верхний голоден";
        else if (index==0 && Controls.on("hints")) who+=" · "+key()+"тянуть";
        if (!Controls.on("hints")) return who;
        String cancel=Controls.on("enabled") ? "["+Controls.cancelKey()+"]" : "/hand cancel";
        return who+" · "+cancel+(index>0 && index<s.members().size()-1 ? " отпустить низ" : " отпустить");
    }
    // v3.3 servers send timed trials on display_v3 instead of chain snapshots.
    private static String legacyHint(TrialWire s) {
        return switch(s.mode()) {
            case ANCHOR -> key()+"Начать подъём · "+QteMeter.time(s.ticks());
            case LIFT -> key()+"Тяни! "+s.value()+"/"+s.goal()+" · "+QteMeter.time(s.ticks());
            case HANG -> s.extra()>0 ? "Присед + ["+Controls.useKey()+"] Дать руку" : "Держись · /hand cancel";
            case REEL -> "Тянем…";
            default -> "";
        };
    }
    private static int top(GuiGraphicsExtractor g) { return Math.min(g.guiHeight()-88,g.guiHeight()/2+23); }
    private static void caption(GuiGraphicsExtractor g,String line,int rgb) {
        var font=Minecraft.getInstance().font;
        g.centeredText(font,font.plainSubstrByWidth(line,g.guiWidth()-12),g.guiWidth()/2,top(g),0xff000000|rgb);
    }
    // Just a three-pixel track with a one-pixel shadow and a moving white needle.
    private static void track(GuiGraphicsExtractor g,int percent,int rgb,QteMeter meter) {
        int x=g.guiWidth()/2-60,y=top(g)+12;
        g.fill(x,y+1,x+120,y+4,0x88000000);
        if (meter!=null && meter.dab()) {
            int start=0, color=meter.barColor(0);
            for (int i=1;i<=120;i++) {
                int next=i==120 ? -1 : meter.barColor(i*100/120);
                if (color==next) continue;
                g.fill(x+start,y,x+i,y+3,0xff000000|color);
                color=next; start=i;
            }
        } else {
            g.fill(x,y,x+120,y+3,0xb0677484);
            g.fill(x,y,x+120*percent/100,y+3,0xff000000|rgb);
        }
        int pin=x+Math.round(119*percent/100f);
        g.fill(pin-1,y-2,pin+2,y+5,0x99000000);
        g.fill(pin,y-2,pin+1,y+5,0xffffffff);
    }
    static void rescue(GuiGraphicsExtractor g,String label,int percent,int color) {
        caption(g,label,color);
        track(g,percent,color,null);
    }
    static void draw(GuiGraphicsExtractor g) {
        if (!compact() || !active()) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null) return;
        var line=ChainClient.local();
        QteMeter meter;
        boolean canTap=true;
        if (line!=null) {
            if (!line.has(HUD)) return;
            if (line.mode()!=LIFT) {
                caption(g,chainHint(line,line.members().indexOf(mc.player.getId())),QteMeter.ICE);
                return;
            }
            meter=QteMeter.lift(line);
            canTap=!line.has(ChainWire.TIRED) && !line.has(ChainWire.ANCHOR_TIRED);
        } else if (trial.mode()==DAB) {
            meter=QteMeter.dab(trial.value(),trial.ticks(),trial.extra());
        } else {
            caption(g,legacyHint(trial),QteMeter.ICE);
            if (trial.mode()==LIFT) track(g,trial.value()*100/trial.goal(),QteMeter.ICE,null);
            return;
        }
        var title=Component.literal(canTap ? key() : "").withColor(0xd8e7ef)
                .append(Component.literal(meter.title()).withColor(meter.accent()))
                .append(Component.literal("  "+meter.detail()).withColor(QteMeter.WHITE));
        g.centeredText(mc.font,title,g.guiWidth()/2,top(g),0xffffffff);
        track(g,meter.percent(),meter.accent(),meter);
    }
}
