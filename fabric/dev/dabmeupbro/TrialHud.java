package dev.dabmeupbro;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import static dev.dabmeupbro.TrialWire.*;

final class TrialHud {
    private static ClientLevel world;
    private static TrialWire server, trial;
    private static long heartbeat, update;
    static boolean connected() { return server!=null && System.nanoTime()-heartbeat<6_000_000_000L; }
    static boolean allowed(int mask) { return !connected() || server.has(mask); }
    static boolean active() { return ChainClient.local()!=null || (trial!=null && System.nanoTime()-update<1_500_000_000L); }
    static void clear() { server=null; trial=null; world=null; }
    static void receive(Minecraft mc,TrialWire state) {
        if (state==null || mc.level==null) return;
        if (world!=mc.level) clear();
        world=mc.level; server=state; heartbeat=System.nanoTime();
        if (state.mode()!=IDLE) {
            trial=state.mode()==CLEAR?null:state;
            update=heartbeat;
            if (mc.player!=null && (!Controls.on("enabled") || !Controls.on("hud") || !allowed(HUD))) {
                String hint=switch (state.mode()) {
                    case DAB -> "Дэб • "+state.value()+"% [45–70]";
                    case ANCHOR -> "Прыжок • Тянуть";
                    case LIFT -> "Подъём • "+state.value()+"/"+state.goal();
                    case HANG -> "Держись! • /hand cancel";
                    default -> "";
                };
                mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(hint));
            }
        }
    }
    static void tick(Minecraft mc) {
        if (world!=mc.level || mc.player==null || mc.player.isDeadOrDying()) clear();
    }
    static String chainTip(ChainWire s,int index) {
        String letGo="["+Controls.cancelKey()+"] Отпустить";
        if (s.mode()==REEL) return "Перехват • тянем по очереди";
        if (s.members().size()==1) return "Жди зацепа • "+letGo;
        if (s.has(ChainWire.TIRED)) return "Нет сил — поешь! • "+letGo;
        if (s.has(ChainWire.ANCHOR_TIRED)) return "Верхнему нужна еда";
        if (s.mode()==LIFT) return "["+Controls.tapKey()+"] "+(s.cps()<s.goal() ? "Быстрее!" : "Держи темп!")+" • "+letGo;
        if (index==0) return "["+Controls.tapKey()+"] Тянуть • "+letGo;
        return index==s.members().size()-1 ? letGo+" хват" : letGo+" звенья снизу";
    }
    private static void drawChain(GuiGraphicsExtractor g,ChainWire s) {
        if (!s.has(HUD)) return;
        var mc=Minecraft.getInstance();
        int index=s.members().indexOf(mc.player.getId());
        int x=g.guiWidth()/2-105, y=Math.min(g.guiHeight()-98,g.guiHeight()/2+26);
        int count=s.members().size()-1;
        boolean lift=s.mode()==LIFT, rising=s.mode()==REEL;
        boolean losing=lift && (s.cps()<s.goal() || s.has(ChainWire.ANCHOR_TIRED));
        int color=losing ? 0xffff7165 : lift || rising ? 0xff76f4ad : 0xff69dafb;
        String title=lift ? "ХВАТКА "+s.percent()+"%" : rising ? "ПОДЪЁМ" : "ЦЕПОЧКА";
        String stat=lift ? s.cps()+"/"+s.goal()+" CPS • ты "+s.own() : index==0 ? "Верхний • ×"+count : "Звено "+index+"/"+count;
        g.fill(x-6,y-5,x+216,y+33,0xe80e151c);
        g.text(mc.font,title,x,y,color);
        g.text(mc.font,stat,x+210-mc.font.width(stat),y,0xffffffff);
        if (lift) {
            g.fill(x,y+12,x+210,y+18,0xff32414f);
            g.fill(x,y+12,x+210*s.percent()/100,y+18,color);
        } else {
            int slots=count+1;
            for (int i=0;i<slots;i++) g.fill(x+210*i/slots,y+12,x+210*(i+1)/slots-1,y+18,
                    i==index ? 0xffffcf72 : color);
        }
        if (Controls.on("hints")) g.text(mc.font,mc.font.plainSubstrByWidth(chainTip(s,index),210),x,y+22,0xffd7e1e6);
    }
    static void draw(GuiGraphicsExtractor g) {
        if (!Controls.on("enabled") || !Controls.on("hud") || !allowed(HUD) || !active()) return;
        var line=ChainClient.local();
        if (line!=null) { drawChain(g,line); return; }
        var s=trial;
        int x=g.guiWidth()/2-100, y=Math.min(g.guiHeight()-98,g.guiHeight()/2+26);
        var font=Minecraft.getInstance().font;
        boolean dab=s.mode()==DAB;
        String title=switch(s.mode()) {
            case DAB -> s.value()>=RED?"ПЕРЕДРУЖБА":"ДАЙ ПЯТЬ";
            case ANCHOR -> "ЦЕПОЧКА ×"+s.extra();
            case LIFT -> "ПОДЪЁМ ×"+s.extra();
            case HANG -> "ДЕРЖИСЬ!";
            default -> "ТЯНЕМ!";
        };
        String timer=(s.ticks()/20)+"."+(s.ticks()%20)/2+" с";
        String stat=(dab && s.extra()>0?"Серия ×"+s.extra()+"  ":s.mode()==LIFT?s.value()+" / "+s.goal()+"  ":"")+timer;
        String tip=switch(s.mode()) {
            case DAB -> "["+Controls.tapKey()+"] "+(s.value()>HIGH?"Сбавь темп!":"Держи в зелёной зоне");
            case ANCHOR -> "["+Controls.tapKey()+"] Начать подъём";
            case LIFT -> "["+Controls.tapKey()+"] Тяни!";
            case HANG -> s.extra()>0?"Присед + ["+Controls.useKey()+"] Дать руку":"["+Controls.cancelKey()+"] Отпустить";
            default -> "Ещё немного…";
        };
        g.fill(x-6,y-5,x+205,y+33,0xe80e151c);
        g.text(font,title,x,y,dab && s.value()>=RED?0xffff655f:0xffffffff);
        g.text(font,stat,x+199-font.width(stat),y,0xffffcf72);
        int power=s.mode()==ANCHOR?s.ticks()*100/160:s.value()*100/s.goal();
        for (int i=0;i<20;i++) {
            boolean lit=i*5<power;
            int color=dab && i*5>=RED?(lit?0xffff655f:0xff743d47):dab && i*5>=GREEN && i*5<HIGH?
                    (lit?0xff76f4ad:0xff36765a):(lit?0xff69dafb:0xff32414f);
            g.fill(x+i*10,y+12,x+i*10+9,y+18,color);
        }
        if (Controls.on("hints")) g.text(font,font.plainSubstrByWidth(tip,199),x,y+22,0xffd7e1e6);
    }
}
