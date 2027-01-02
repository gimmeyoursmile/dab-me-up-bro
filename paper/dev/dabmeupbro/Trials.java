package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import static dev.dabmeupbro.TrialWire.*;

/** One server tick loop, one session and one tap gate per participant. */
final class Trials {
    private final Gestures gestures;
    private final CoopEffects fx;
    private final Features config;
    private final Map<Player,Session> playing=new HashMap<>();
    private final Map<UUID,Integer> streaks=new HashMap<>();
    private final Map<UUID,String> lethal=new HashMap<>();
    private int now;

    Trials(Gestures gestures,CoopEffects fx) {
        this.gestures=gestures; this.fx=fx; config=fx.features;
    }
    private abstract class Session {
        final Player anchor;
        final Map<Player,Challenge.TapGate> taps=new HashMap<>();
        final Set<Player> jumping=new HashSet<>();
        Session(Player p) { anchor=p; }
        void add(Player p) {
            playing.put(p,this);
            taps.put(p,new Challenge.TapGate());
            if (p.getCurrentInput().isJump()) jumping.add(p);
        }
        void remove(Player p) {
            playing.remove(p,this);
            taps.remove(p);
            jumping.remove(p);
        }
        boolean active() { return playing.get(anchor)==this; }
        abstract int mode();
        abstract void press(Player p);
        abstract void tick();
        abstract void close();
    }
    boolean busy(Player p) { return playing.containsKey(p); }
    void refresh() {
        if (!config.streak) streaks.clear();
        for (var s:new HashSet<>(playing.values())) {
            if (s instanceof Hold h) {
                if (!config.pull) { h.close(); continue; }
                h.line.capacity(config.chains ? config.maxLinks : 1);
                if (h.mode()==LIFT && !config.pullQte) h.line.finishChallenge();
                h.display();
            } else if (!config.dab || !config.dabQte) s.close();
        }
    }
    boolean locked(Player p) { return playing.get(p) instanceof Hold; }
    boolean freeHand(Player p) {
        return playing.get(p) instanceof Hold h && h.line.open(p);
    }
    Compatibility.Swap swap(Player p,boolean quick) {
        var s=playing.get(p);
        boolean hud=s instanceof Hold ? CoopEffects.chainHud(p) : DabMeUpBro.channel(p,DISPLAY)!=null;
        return Compatibility.swap(s==null ? IDLE : s.mode(),s!=null && s.anchor==p,config.swapQte && !hud,quick);
    }
    void jump(Player p,boolean pressed) {
        Session s=playing.get(p);
        if (s==null) return;
        if (!pressed) s.jumping.remove(p);
        else if (s.jumping.add(p)) tap(p);
    }
    void tap(Player p) {
        var s=playing.get(p);
        if (s!=null && s.taps.get(p).accept(now)) s.press(p);
    }
    void tick(int tick) {
        now=tick;
        if (!playing.isEmpty()) for (var s:new HashSet<>(playing.values())) if (s.active()) s.tick();
    }
    void cancel(Player p) {
        if (playing.get(p) instanceof Hold h && h.mode()==ANCHOR && p!=h.anchor) h.detach(p);
        else end(p);
    }
    void end(Player p) {
        var s=playing.get(p);
        if (s!=null) s.close();
    }
    void clearPlayer(Player p) { end(p); streaks.remove(p.getUniqueId()); }

    boolean open(Player p,Player target,org.bukkit.util.Vector outward) {
        int capacity=config.chains ? config.maxLinks : 1;
        var ledge=Ledge.find(gestures,p,outward,capacity);
        if (ledge==null) return false;
        var h=new Hold(p,ledge,capacity);
        h.add(p);
        h.display();
        if (target!=null) target.sendActionBar(Component.text(p.getName()+" тянет руку с уступа • жест или /hand"));
        return true;
    }
    boolean grab(Player p,Player hand) {
        return playing.get(hand) instanceof Hold h && h.line.open(hand) && h.valid() && h.attach(p);
    }

    private final class Hold extends Session {
        final Chain<Player> line;
        final Ledge ledge;
        final CoopEffects.ChainView view;
        final Set<UUID> dropping=new HashSet<>();
        Ledge.Landing landing;
        int reelTick;

        Hold(Player p,Ledge ledge,int capacity) {
            super(p);
            this.ledge=ledge;
            line=new Chain<>(p,capacity);
            view=fx.new ChainView(p);
        }
        int mode() { return line.mode(); }
        boolean eligible(Player p) {
            return gestures.canCatch(p) && Gestures.near(p,line.tail()) && line.accepts(line.tail(),p);
        }
        boolean valid() {
            for (Player p:line.members()) {
                if (!Gestures.available(p) || p.isInsideVehicle() || p.isFlying() || p.isGliding() || p.isSleeping()
                        || p.getWorld()!=anchor.getWorld()) return false;
            }
            return ledge.supported(anchor);
        }
        boolean attach(Player p) {
            Player hand=line.tail();
            if (!eligible(p) || hand.getY()-p.getY()<.75) return false;
            for (Player other:line.members()) if (!p.canSee(other) || !other.canSee(p)) return false;
            if (!ledge.attach(p,line.count()+1)) return false;
            if (!active() || !gestures.canCatch(p) || !line.join(hand,p)) { ledge.release(p); return false; }
            dropping.remove(p.getUniqueId());
            add(p);
            display();
            return true;
        }
        void catchJump() {
            if (!config.airGrab || !line.open(line.tail())) return;
            var at=ledge.slot(line.count()+1);
            dropping.removeIf(id->{
                var p=Bukkit.getPlayer(id);
                return p==null || p.getWorld()!=at.getWorld() || Gestures.supported(p)
                        || p.getLocation().distanceSquared(at)>16;
            });
            for (var p:at.getWorld().getNearbyPlayers(at,.86,1.2,.86)) {
                if (busy(p) || dropping.contains(p.getUniqueId()) || p.isInWater() || Gestures.supported(p)) continue;
                if (Chain.inReach(p.getX()-at.getX(),p.getY()-at.getY(),p.getZ()-at.getZ()) && attach(p)) return;
            }
        }
        void detach(Player from) {
            for (Player p:line.detach(from)) {
                // Until the player lands or leaves, don't catch the very fall they requested.
                if (config.airGrab) dropping.add(p.getUniqueId());
                release(p);
            }
            display();
        }
        void press(Player p) {
            if (!strong(p)) return;
            if (mode()==ANCHOR && p==anchor && line.count()>0) {
                if (!valid()) { close(); return; }
                if (ledge.landing(line.members().get(1),0)==null) {
                    anchor.sendMessage(Component.text("Нет свободного места на уступе"));
                    return;
                }
                int load=line.members().stream().skip(1).mapToInt(Trials.this::effort).sum();
                line.begin(load,config.pullQte);
                line.tap(p,now);
                display();
            } else line.tap(p,now);
        }
        void tick() {
            if (!valid() || (mode()!=REEL && !ledge.hold(line))) { close(); return; }
            if (mode()==ANCHOR) catchJump();
            if (config.hunger && line.count()>0) {
                float cost=(mode()==ANCHOR ? config.hangExhaustion : config.liftExhaustion)/20;
                for (Player p:List.copyOf(line.members())) {
                    exhaust(p,cost);
                    if (!active()) return;
                }
            }
            // Inputs accepted between scheduler calls belong to the last completed tick.
            if (!line.strain(now-1,Trials.this::strong)) {
                var falling=List.copyOf(line.members());
                close();
                ledge.slip(anchor);
                for (Player p:falling) p.sendActionBar(Component.text("Хватка ослабла — сорвались!"));
                return;
            }
            if (mode()==REEL && !reel()) {
                close();
                anchor.sendActionBar(Component.text("Путь перекрыт • хватка потеряна"));
                return;
            }
            if (active() && now%(mode()==ANCHOR ? 5 : 2)==0) display();
        }
        private boolean reel() {
            if (landing==null) {
                Player lead=line.members().get(1);
                landing=ledge.landing(lead,line.lifted());
                if (landing==null) return false;
                reelTick=0;
                display();
                fx.scene(CoopWire.Kind.PULL,anchor,lead,Chain.reelTicks(line.lifted()));
            }
            var step=Chain.step(++reelTick,line.lifted());
            if (!ledge.advance(line,step,landing) || !active()) return false;
            if (step.across()==1) {
                release(line.landed());
                landing=null;
                if (line.count()==0) close();
                else display();
            }
            return true;
        }
        void display() { view.show(line,ledge.yaw(),this::eligible,Trials.this::strong); }
        private void release(Player p) {
            ledge.release(p);
            remove(p);
            if (p.isOnline() && !CoopEffects.chainHud(p)) p.sendActionBar(Component.empty());
        }
        void close() {
            if (!active()) return;
            for (Player p:line.members()) release(p);
            view.clear();
            if (landing!=null && line.count()>0) fx.scene(CoopWire.Kind.STOP,anchor,line.members().get(1),0);
        }
    }

    private int effort(Player p) {
        if (!config.weight) return 5;
        var items=p.getInventory().getStorageContents();
        double fullness=0;
        for (var item:items) if (item!=null && !item.isEmpty()) fullness+=(double)item.getAmount()/Math.max(1,item.getMaxStackSize());
        return Challenge.effort(p.getAttribute(Attribute.ARMOR).getValue(),fullness/Math.max(1,items.length));
    }
    private boolean strong(Player p) {
        return !config.hunger || p.getGameMode()==GameMode.CREATIVE || p.getFoodLevel()>6;
    }
    private void exhaust(Player p,float amount) {
        if (amount<=0 || p.getGameMode()==GameMode.CREATIVE) return;
        var event=new EntityExhaustionEvent(p,EntityExhaustionEvent.ExhaustionReason.UNKNOWN,amount);
        if (event.callEvent() && Float.isFinite(event.getExhaustion()))
            p.setExhaustion(Math.clamp(p.getExhaustion()+event.getExhaustion(),0f,40f));
    }

    void dab(Player a,Player b) {
        var s=new Dab(a,b);
        s.add(a); s.add(b);
        fx.scene(CoopWire.Kind.DAB_QTE,a,b,60);
        s.display();
    }
    private final class Dab extends Session {
        final Player partner;
        final Challenge.Rhythm rhythm=new Challenge.Rhythm();
        final int deadline=now+60;
        Dab(Player a,Player b) { super(a); partner=b; }
        int mode() { return DAB; }
        void press(Player p) { if (now<deadline) rhythm.tap(anchor==p); }
        void tick() {
            for (var p:List.of(anchor,partner)) {
                if (!Gestures.available(p) || p.isInsideVehicle() || p.isFlying()) { close(); return; }
            }
            if (!Gestures.near(anchor,partner) || !anchor.hasLineOfSight(partner)) { close(); return; }
            rhythm.tick();
            if (now>=deadline) resolve(this);
            else if (now%2==0) display();
        }
        void display() {
            int remaining=deadline-now;
            int power=rhythm.peak>=RED ? Math.max(RED,rhythm.power) : rhythm.power;
            String text="Дэб • "+power+"% [45–70] • "+((remaining+19)/20)+" с";
            for (var p:List.of(anchor,partner)) fx.meter(p,DAB,remaining,power,100,streak(p),text);
        }
        void close() {
            fx.scene(CoopWire.Kind.STOP,anchor,partner,0);
            for (var p:List.of(anchor,partner)) {
                remove(p);
                fx.meter(p,CLEAR,0,0,1,0,"");
            }
        }
    }
    private void resolve(Dab s) {
        Player a=s.anchor, b=s.partner;
        var outcome=s.rhythm.result();
        s.close();
        for (Player p:List.of(a,b)) {
            if (config.streak && outcome==Challenge.Outcome.PERFECT) {
                streaks.merge(p.getUniqueId(),1,(x,y)->Math.min(9999,x+y));
            } else streaks.remove(p.getUniqueId());
        }
        gestures.clap(a,b,outcome,Math.min(100,10+5*(s.rhythm.first+s.rhythm.second)));
        if (outcome==Challenge.Outcome.OVERLOAD && config.damage && Boolean.TRUE.equals(a.getWorld().getGameRuleValue(GameRules.PVP))) {
            smack(a,b); smack(b,a);
        }
    }
    private void smack(Player p,Player other) {
        if (p.getGameMode()==GameMode.CREATIVE || !Gestures.available(p)) return;
        lethal.put(p.getUniqueId(),other.getName());
        try {
            // Keep damage cancellable by PvP protections and respect totems/absorption.
            p.damage(1,DamageSource.builder(DamageType.MAGIC).withCausingEntity(other).withDirectEntity(other).build());
        } finally { lethal.remove(p.getUniqueId()); }
    }
    boolean clapDamage(Player p) { return lethal.containsKey(p.getUniqueId()); }
    void death(PlayerDeathEvent event) {
        var other=lethal.get(event.getEntity().getUniqueId());
        if (other==null || !config.jokes || event.deathMessage()==null) return;
        String name=event.getEntity().getName();
        event.deathMessage(Component.text(switch (new Random().nextInt(3)) {
            case 0 -> name+" не пережил передружбу с "+other;
            case 1 -> other+" дал пять. У "+name+" было только полсердца.";
            default -> name+" и "+other+" выяснили: дружба — это не чудо, а урон.";
        }));
    }
    int streak(Player p) { return streaks.getOrDefault(p.getUniqueId(),0); }
    void showStreak(Player p) { p.sendMessage(Component.text("Серия удачных дэбов: "+streak(p))); }
}
