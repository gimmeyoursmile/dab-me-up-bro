package dev.dabmeupbro;

import java.util.function.BiConsumer;
import static dev.dabmeupbro.TrialWire.*;

/** One set of zones and labels for the tiny Fabric gauge and both action-bar paths. */
public record QteMeter(boolean dab,int percent,String label,String detail,int accent) {
    public static final int MINT=0x62efb3, CORAL=0xff726b, GOLD=0xffca62, ICE=0x79d9ff, WHITE=0xffffff;
    private static final int GREY=0x758291;

    public static String time(int ticks) {
        int tenths=(ticks+1)/2;
        return tenths/10+","+tenths%10+" с";
    }
    public static QteMeter dab(int percent,int ticks,int streak) {
        String label=percent>=RED ? "Перегруз" : percent>HIGH ? "Сбавь" : "Дэб";
        String detail=time(ticks)+(streak>0 ? "  ×"+streak : "");
        return new QteMeter(true,percent,label,detail,zone(percent));
    }
    public static QteMeter lift(ChainWire s) {
        boolean tired=s.has(ChainWire.TIRED), anchor=s.has(ChainWire.ANCHOR_TIRED);
        boolean losing=anchor || s.cps()<s.goal();
        String label=tired ? "Поешь!" : anchor ? "Верхний голоден" : losing ? "Быстрее" : "Тянем";
        return new QteMeter(false,s.percent(),label,s.cps()+"/"+s.goal()+" CPS · ты "+s.own(),losing ? CORAL : MINT);
    }
    public static int zone(int power) {
        if (power>=RED) return CORAL;
        if (power>HIGH) return GOLD;
        return power>=GREEN ? MINT : ICE;
    }
    public String title() { return label+" "+percent+"%"; }
    public int barColor(int at) {
        if (!dab) return at<percent ? accent : GREY;
        int color=zone(at);
        if (at<percent) return color;
        return switch(color) {
            case MINT -> 0x35a979;
            case CORAL -> 0xc0515a;
            case GOLD -> 0x9a7843;
            default -> GREY;
        };
    }

    // A fixed-width thermometer, including the still-empty goal and overload bands.
    // Merge same-colour runs so the server doesn't send a component per character.
    public void hotbar(BiConsumer<String,Integer> append) {
        append.accept(title()+"  ",accent);
        int cursor=Math.min(19,percent/5);
        int start=0, previous=0;
        for (int i=0;i<=20;i++) {
            int color=i==20 ? -1 : i==cursor ? WHITE : barColor(i*5+2);
            if (color==previous) continue;
            if (i>start) append.accept(previous==WHITE ? "█" : "▌".repeat(i-start),previous);
            start=i; previous=color;
        }
        if (dab) append.accept("  "+GREEN+"–"+HIGH+"%",MINT);
        append.accept("  "+detail,WHITE);
    }
}
