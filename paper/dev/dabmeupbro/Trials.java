package dev.dabmeupbro;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.util.Vector;
import static dev.dabmeupbro.TrialWire.*;

/** One server tick loop, one session per participant. No flight or gravity changes. */
final class Trials {
    private final Gestures gestures;
    private final CoopEffects fx;
    private final VoiceGroups groups;
    private final Features config;
    private final Map<Player,Session> playing=new HashMap<>();
    private final Map<UUID,Integer> streaks=new HashMap<>();
    private final Map<UUID,String> lethal=new HashMap<>();
    private int now;

    private static final class Session {
        final Player anchor;
        final List<Player> links=new ArrayList<>();
        final Map<Player,Challenge.TapGate> tapsByPlayer=new HashMap<>();
        final Set<Player> jumping=new HashSet<>();
        final List<Location> slots=new ArrayList<>();
        final Challenge.Rhythm rhythm=new Challenge.Rhythm();
        int mode, deadline, goal, taps, inviteEnd;
        Player invite;
        UUID group;
        boolean chain;
        Session(Player p,int mode,int end) { anchor=p; this.mode=mode; deadline=end; }
        Player last() { return links.getLast(); }
    }
    Trials(Gestures gestures,CoopEffects fx,VoiceGroups groups) {
        this.gestures=gestures; this.fx=fx; this.groups=groups; config=fx.features;
    }
    boolean busy(Player p) { return playing.containsKey(p); }
    boolean inAnchor(Player p) {
        var s=playing.get(p);
        return s!=null && s.mode==ANCHOR;
    }
    boolean anchorOpen(Player p) {
        if (!config.chains || config.maxLinks<=1) return false;
        var s=playing.get(p);
        if (s==null || s.anchor!=p || !inAnchor(p) || s.links.size()>=config.maxLinks
                || s.group==null || !sameGroup(s,p)) return false;
        for (Player link:s.links) if (!sameGroup(s,link)) return false;
        return true;
    }
    boolean grab(Player anchor,Player responder) {
        if (!config.chains) return false;
        var s=playing.get(anchor);
        if (s==null || s.anchor!=anchor || s.mode!=ANCHOR || s.links.size()>=config.maxLinks
                || s.group==null || !sameGroup(s,anchor) || !sameGroup(s,responder)) return false;
        if (!attach(s,responder)) return false;
        s.deadline=now+120;
        if (s.links.size()==config.maxLinks) begin(s);
        display(s);
        return true;
    }
    Compatibility.Swap swap(Player p, boolean quick) {
        var s=playing.get(p);
        return Compatibility.swap(s==null?IDLE:s.mode, s!=null && s.anchor==p, tail(p),
                config.swapQte && DabMeUpBro.channel(p,DISPLAY)==null, quick);
    }
    boolean locked(Player p) { var s=playing.get(p); return s!=null && s.mode!=DAB && s.anchor==p; }
    boolean tail(Player p) {
        var s=playing.get(p);
        return s!=null && s.mode==ANCHOR && s.last()==p && s.links.size()<config.maxLinks;
    }
    private void add(Session s,Player p) {
        playing.put(p,s);
        if (p.getCurrentInput().isJump()) s.jumping.add(p);
    }
    void dab(Player a,Player b) {
        var s=new Session(a,DAB,now+60);
        s.links.add(b); add(s,a); add(s,b);
        scene(s,CoopWire.Kind.DAB_QTE,b,60);
        display(s);
    }
    void lift(Player a,Player b) {
        var s=new Session(a,ANCHOR,now+160);
        s.group=groups.group(a);
        if (!attach(s,b)) { a.sendActionBar(Component.text("Мало места над другом")); return; }
        add(s,a);
        if (!config.chains || config.maxLinks==1 || s.group==null || !s.group.equals(groups.group(b))) begin(s);
        display(s);
    }
    private boolean attach(Session s,Player p) {
        Location slot=p.getLocation();
        double top=s.links.isEmpty()?s.anchor.getY():s.slots.getLast().getY();
        if (slot.getY()>top+.25 || !Gestures.supported(p)) return false;
        slot.setY(Math.max(slot.getY()+.44,top-1.85));
        if (!clear(p,p.getLocation(),slot)) return false;
        s.slots.add(slot);
        s.links.add(p); add(s,p);
        if (s.links.size()>1) s.chain=true;
        scene(s,CoopWire.Kind.REACH_DOWN,p,160);
        p.setFallDistance(0);
        return true;
    }
    boolean link(Player p,Player q,boolean pReady,boolean qReady) {
        if (!config.chains) return false;
        Session s=playing.get(p);
        if (tail(p) && qReady && Gestures.crouching(p) && sameGroup(s,p) && sameGroup(s,q) && sameGroup(s,s.anchor)) {
            s.invite=q; s.inviteEnd=now+80;
            q.sendActionBar(Component.text(p.getName()+" зовёт в цепочку • ответь жестом или /hand"));
            return true;
        }
        s=playing.get(q);
        if (!pReady || !tail(q) || s.invite!=p || now>=s.inviteEnd || !sameGroup(s,p) || !sameGroup(s,q) || !sameGroup(s,s.anchor)) return false;
        if (!attach(s,p)) return false;
        s.invite=null;
        s.deadline=now+120;
        if (s.links.size()==config.maxLinks) begin(s);
        display(s); return true;
    }
    private boolean sameGroup(Session s, Player p) { return s.group!=null && s.group.equals(groups.group(p)); }
    private void scene(Session s, CoopWire.Kind kind, Player partner, int ticks) {
        fx.scene(kind,s.anchor,partner,ticks,0,viewer -> !s.chain || sameGroup(s,viewer));
    }
    private int effort(Player p) {
        if (!config.weight) return 5;
        var items=p.getInventory().getStorageContents();
        double fullness=0;
        for (var item:items) if (item!=null && !item.isEmpty()) fullness+=(double)item.getAmount()/Math.max(1,item.getMaxStackSize());
        return Challenge.effort(p.getAttribute(Attribute.ARMOR).getValue(),fullness/Math.max(1,items.length));
    }
    private void begin(Session s) {
        s.invite=null;
        gestures.endOffer(s.anchor);
        s.goal=s.links.stream().mapToInt(this::effort).sum();
        s.deadline=now+Challenge.duration(s.links.size());
        s.mode=LIFT;
        if (!config.pullQte) reel(s);
    }
    void jump(Player p,boolean pressed) {
        Session s=playing.get(p);
        if (s==null) return;
        if (!pressed) s.jumping.remove(p);
        else if (s.jumping.add(p)) tap(p);
    }
    void tap(Player p) {
        Session s=playing.get(p);
        if (s==null || now>=s.deadline || !s.tapsByPlayer.computeIfAbsent(p,k->new Challenge.TapGate()).accept(now)) return;
        if (s.mode==DAB) s.rhythm.tap(s.anchor==p);
        else if (p==s.anchor) {
            if (s.mode==ANCHOR) begin(s);
            if (s.mode==LIFT && ++s.taps>=s.goal) reel(s);
        }
    }
    private void reel(Session s) {
        s.mode=REEL; s.deadline=now+32;
        scene(s,CoopWire.Kind.PULL,s.links.getFirst(),24);
    }
    private boolean clear(Player p,Location from,Location to) {
        var offset=to.toVector().subtract(from.toVector());
        if (offset.lengthSquared()>36 || !p.getWorld().getWorldBorder().isInside(to)) return false;
        for (int i=1;i<=16;i++) if (p.collidesAt(from.clone().add(offset.clone().multiply(i/16d)))) return false;
        return true;
    }
    // Lift vertically before crossing the lip. Followers occupy the previous link's slot.
    private boolean motion(Session s) {
        boolean pulling=s.mode==REEL;
        boolean arrived=pulling;
        for (int i=0;i<s.links.size();i++) {
            Player p=s.links.get(i);
            Location pos=p.getLocation(), goal=s.slots.get(i).clone();
            if (pulling) {
                if (i==0) {
                    Location lip=s.anchor.getLocation();
                    Vector inward=lip.toVector().subtract(goal.toVector()).setY(0);
                    if (inward.lengthSquared()>.01) {
                        var beyond=lip.clone().add(inward.normalize().multiply(.8));
                        if (!p.collidesAt(beyond) && p.collidesAt(beyond.clone().subtract(0,.1,0))) lip=beyond;
                    }
                    goal=lip.add(0,.22,0);
                } else goal=s.slots.get(i-1).clone();
                if (goal.getY()-pos.getY()>.18) { goal.setX(pos.getX()); goal.setZ(pos.getZ()); arrived=false; }
            } else goal.add(0,.13*Math.sin((now+i*2)*.45),0);
            Vector diff=goal.toVector().subtract(pos.toVector());
            if (diff.lengthSquared()>36) return false;
            if (diff.lengthSquared()>.13 || (i==0 && pos.getY()<s.anchor.getY())) arrived=false;
            Vector velocity=diff.multiply(.46);
            if (velocity.length()>.56) velocity.normalize().multiply(.56);
            if (!clear(p,pos,pos.clone().add(velocity))) return false;
            p.setFallDistance(0);
            p.setVelocity(velocity);
        }
        if (arrived) {
            Player landed=s.links.removeFirst();
            s.slots.removeLast();
            release(s,landed);
            landed.setVelocity(new Vector(0,-.08,0));
            if (s.links.isEmpty()) { close(s); return true; }
            reel(s);
        }
        return true;
    }
    private boolean valid(Session s) {
        if (!Gestures.available(s.anchor) || s.anchor.isInsideVehicle() || s.anchor.isFlying()) return false;
        if (s.mode!=DAB && !Gestures.supported(s.anchor)) return false;
        if (s.chain && !sameGroup(s,s.anchor)) return false;
        Player last=s.anchor;
        for (Player p:s.links) {
            if (!Gestures.available(p) || p.isInsideVehicle() || p.isFlying() || p.getWorld()!=last.getWorld()
                    || p.getLocation().distanceSquared(last.getLocation())>25 || (s.chain && !sameGroup(s,p))) return false;
            last=p;
        }
        return s.mode!=DAB || Gestures.near(s.anchor,s.last()) && s.anchor.hasLineOfSight(s.last());
    }
    void tick(int tick) {
        now=tick;
        if (playing.isEmpty()) return;
        for (var s:new HashSet<>(playing.values())) {
            if (!valid(s)) { close(s); continue; }
            if (s.mode==DAB) {
                s.rhythm.tick();
                if (now>=s.deadline) { resolve(s); continue; }
            } else {
                if (s.inviteEnd<=now) s.invite=null;
                if (s.mode==ANCHOR && now>=s.deadline) begin(s);
                if (now>=s.deadline || !motion(s)) {
                    close(s);
                    s.anchor.sendActionBar(Component.text("Сорвались! Дайте руку ещё раз"));
                    continue;
                }
            }
            if (now%2==0 && playing.containsKey(s.anchor)) display(s);
        }
    }
    private void display(Session s) {
        int remaining=s.deadline-now;
        if (s.mode==DAB) {
            for (Player p:List.of(s.anchor,s.last())) {
                int power=s.rhythm.peak>=RED ? Math.max(RED,s.rhythm.power) : s.rhythm.power;
                String line="Дэб • "+power+"% [45–70] • "+((remaining+19)/20)+" с";
                fx.meter(p,DAB,remaining,power,100,streaks.getOrDefault(p.getUniqueId(),0),line);
            }
            return;
        }
        int count=s.links.size();
        String label=s.mode==ANCHOR?"Начать подъём":s.mode==LIFT?"Тяни! "+s.taps+"/"+s.goal:"Подъём!";
        fx.meter(s.anchor,s.mode,remaining,s.taps,Math.max(1,s.goal),count,label+" • ×"+count+" • "+((remaining+19)/20)+" с");
        for (Player p:s.links) {
            boolean extend=tail(p);
            fx.meter(p,HANG,remaining,s.taps,Math.max(1,s.goal),extend?count:0,extend?"Присядь и дай руку следующему":"Держись! • /hand cancel");
        }
    }
    private void resolve(Session s) {
        Player a=s.anchor, b=s.last();
        var outcome=s.rhythm.result();
        close(s);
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
    private void release(Session s,Player p) {
        playing.remove(p,s);
        fx.meter(p,CLEAR,0,0,1,0,"");
        if (s.mode!=DAB && p!=s.anchor) {
            gestures.insure(p);
            scene(s,CoopWire.Kind.STOP,p,0);
        }
    }
    private void close(Session s) {
        if (s.mode==DAB && !s.links.isEmpty()) fx.scene(CoopWire.Kind.STOP,s.anchor,s.last(),0);
        gestures.endOffer(s.anchor);
        release(s,s.anchor);
        for (var p:s.links) release(s,p);
    }
    void end(Player p) {
        var s=playing.get(p);
        if (s!=null) close(s);
        for (var open:playing.values()) if (open.invite==p) open.invite=null;
    }
    void clearPlayer(Player p) { end(p); streaks.remove(p.getUniqueId()); }
}
