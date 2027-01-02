package dev.dabmeupbro;

import java.util.*;
import java.io.IOException;
import java.nio.file.Files;
import static dev.dabmeupbro.Wire.*;
import static dev.dabmeupbro.Compatibility.*;
import static dev.dabmeupbro.TrialWire.*;

class Checks {
    public static void main(String[] args) throws IOException {
        coop();
        challenge();
        hotbar();
        chain();
        grip();
        animation();
        ParkourChecks.run();
        compatibility();
        upgrade();
        var here = new Point(-19000, UNKNOWN_Y, 12345);
        assert readRequest(request(null)) == null;
        assert readRequest(request(here)).equals(here);
        for (var bad : List.of(new byte[0], new byte[]{1}, new byte[13], new byte[14])) {
            try { readRequest(bad); throw new AssertionError(); } catch (IllegalArgumentException expected) {}
        }
        var owner = UUID.randomUUID();
        var room = new Board.Room(UUID.randomUUID(), UUID.randomUUID());
        var other = new Board.Room(UUID.randomUUID(), room.world());
        var nether = new Board.Room(room.group(), UUID.randomUUID());
        var board = new Board(2);
        var members = Map.of(owner, room);
        var moved = new Point(100, -42, -100);
        board.add(room, owner, null, 100, here, "tester", "");
        board.add(room, owner, UUID.randomUUID(), 80, here, "tester", "zombie");
        var frames = board.update(1, members, ping -> moved);
        assert frames.size() == 1 && frames.get(room).size() == 2;
        assert !frames.containsKey(other) && !frames.containsKey(nether);
        assert frames.get(room).get(1).point().equals(moved);
        var frame = new Frame(true, frames.get(room));
        assert decode(encode(frame)).equals(frame);
        assert decode(encode(Frame.OFF)).equals(Frame.OFF);
        try { decode(Arrays.copyOf(encode(frame), 8)); throw new AssertionError(); } catch (IOException expected) {}
        assert board.update(2, members, ping -> null).get(room).size() == 1;
        assert board.update(100, members, ping -> moved).isEmpty();
        for (var changed : List.of(other, nether)) {
            board.add(room, owner, null, 200, here, "tester", "");
            assert board.update(125, Map.of(owner, changed), ping -> moved).isEmpty();
            assert board.update(126, members, ping -> moved).isEmpty();
        }
        for (int i = 0; i < 10; i++) board.add(room, owner, null, 250, here, "tester", "");
        assert board.update(150, members, ping -> moved).get(room).size() == 2;
        assert board.update(151, Map.of(), ping -> moved).isEmpty();
        var toggle = new Board(10);
        var target = UUID.randomUUID();
        var stranger = UUID.randomUUID();
        var spotA = new Point(1, 64, 1);
        var spotB = new Point(2, 64, 2);
        var both = Map.of(owner, room, stranger, room);
        toggle.add(room, owner, null, 100, spotA, "tester", "");
        toggle.add(room, owner, null, 100, spotA, "tester", "");
        toggle.add(room, stranger, null, 100, spotA, "other", "");
        toggle.add(room, owner, null, 100, spotB, "tester", "");
        toggle.add(room, owner, target, 100, spotB, "tester", "zombie");
        toggle.add(room, owner, target, 100, spotA, "tester", "zombie");
        assert toggle.update(1, both, ping -> spotA).get(room).size() == 6;
        assert !toggle.removeMatching(other, owner, null, spotA);
        assert !toggle.removeMatching(room, owner, null, new Point(9, 64, 9));
        assert toggle.removeMatching(room, owner, null, spotA);
        assert toggle.update(2, both, ping -> spotA).get(room).size() == 4;
        toggle.add(room, owner, null, 100, spotA, "tester", "");
        assert toggle.removeMatching(room, owner, null, spotA)
                && toggle.update(3, both, ping -> spotA).get(room).size() == 4;
        assert toggle.removeMatching(room, owner, target, spotA);
        assert toggle.update(4, both, ping -> spotA).get(room).size() == 2;
        assert !toggle.removeMatching(room, owner, target, spotB);
        toggle.add(room, owner, target, 100, spotA, "tester", "zombie");
        assert !toggle.removeMatching(room, stranger, target, spotA);
        assert toggle.removeMatching(room, owner, null, spotB);
        assert toggle.update(5, both, ping -> spotA).get(room).size() == 2;
        assert toggle.removeMatching(room, owner, target, spotB);
        assert toggle.update(6, both, ping -> spotA).get(room).size() == 1;
        System.out.println("OK: group isolation, dimensions, leaving, mob movement, expiry, limits, protocol, ping toggle-off");
    }

    static void upgrade() throws IOException {
        for (String name : List.of(SYNC,DISPLAY,CoopWire.CHANNEL)) {
            String previous="voicepings:"+name.split(":")[1];
            assert subscribed(Set.of(),name)==null;
            assert subscribed(Set.of(previous),name).equals(previous);
            assert subscribed(Set.of(previous,name),name).equals(name);
        }
        var dir=Files.createTempDirectory("dabmeupbro-");
        var old=dir.resolve("old.yml");
        var current=dir.resolve("new/config.yml");
        try {
            Upgrade.copyConfig(old,current);
            assert !Files.exists(current);
            Files.writeString(old,"enabled: false");
            Upgrade.copyConfig(old,current);
            assert Files.readString(current).equals("enabled: false");
            Files.writeString(current,"enabled: true");
            Upgrade.copyConfig(old,current);
            assert Files.readString(current).equals("enabled: true");
            assert Files.readString(old).equals("enabled: false");
        } finally {
            Files.deleteIfExists(current);
            Files.deleteIfExists(current.getParent());
            Files.deleteIfExists(old);
            Files.deleteIfExists(dir);
        }
        System.out.println("OK: legacy channel selection and non-destructive settings migration");
    }

    static void compatibility() {
        assert swap(IDLE,false,true,false)==Swap.NORMAL;
        assert swap(IDLE,false,true,true)==Swap.USE;
        for (int mode : new int[]{DAB,ANCHOR,LIFT}) {
            assert swap(mode,true,true,true)==Swap.TAP;
            assert swap(mode,true,false,true)==Swap.NORMAL;
        }
        assert swap(DAB,false,true,false)==Swap.TAP;
        assert swap(ANCHOR,false,true,false)==Swap.NORMAL;
        assert swap(ANCHOR,false,true,true)==Swap.NORMAL;
        assert swap(LIFT,false,true,true)==Swap.TAP;
        assert swap(LIFT,false,false,false)==Swap.NORMAL;
        assert swap(REEL,true,true,true)==Swap.NORMAL;
        var a=new Challenge.TapGate();
        var b=new Challenge.TapGate();
        assert a.accept(0) && b.accept(0);
        assert !a.accept(0) && !a.accept(1) && a.accept(2);
        var south=new Point(0,64,10);
        assert direction(south,.5,64,.5,0).equals("↑");
        assert direction(south,.5,64,.5,90).equals("←");
        assert direction(south,.5,64,.5,-90).equals("→");
        assert direction(south,.5,64,.5,540).equals("↓");
        assert direction(south,.5,72,10.5,0).equals("Ниже");
        assert distance(new Point(3,UNKNOWN_Y,4),.5,-20,.5)==5;
        var ping=new Mark(1,south,"A","");
        var mob=new Mark(2,new Point(10,63,0),"B","new_mob");
        var far=new Mark(-3,new Point(0,128,0),"C",CoopWire.SOS);
        var near=new Mark(-4,new Point(3,64,4),"D",CoopWire.SOS);
        var marks=List.of(far,near,ping,mob);
        assert focus(marks,false,false,.5,64,.5)==near;
        assert focus(marks,false,false,.5,128,.5)==far;
        assert focus(marks,true,false,.5,64,.5)==near;
        assert focus(marks,true,true,.5,64,.5)==null;
        assert focus(List.of(ping,mob),false,false,0,64,0)==mob;
        assert focus(List.of(ping,mob),true,false,0,64,0)==null;
        assert focus(List.of(),false,false,0,64,0)==null;
        System.out.println("OK: vanilla controls, tap deduplication, yaw, unknown altitude, mixed client SOS priority");
    }

    static void challenge() {
        var emote=new Challenge.Rhythm();
        emote.tap(true);
        assert emote.result()==Challenge.Outcome.PLAIN;
        for (int i=0;i<15;i++) emote.tap(true);
        assert emote.result()==Challenge.Outcome.PLAIN : "one player cannot hurt a passive partner";
        var overload=new Challenge.Rhythm();
        for (int i=0;i<6;i++) { overload.tap(true); overload.tap(false); overload.tick(); overload.tick(); }
        for (int i=0;i<48;i++) overload.tick();
        assert overload.result()==Challenge.Outcome.OVERLOAD;
        var rhythm=new Challenge.Rhythm();
        for (int t=0;t<60;t++) {
            if (t<18 && t%3==0 || t>=20 && t%7==0) rhythm.tap(t%2==0);
            rhythm.tick();
        }
        assert rhythm.result()==Challenge.Outcome.PERFECT : rhythm.power+" "+rhythm.greenTicks;
        assert Challenge.effort(0,0)<Challenge.effort(20,0);
        assert Challenge.effort(20,0)<Challenge.effort(20,1);
        assert Challenge.effort(20,1)==12;
        var trial=new TrialWire(TrialWire.LIFT,105,22,28,3,53);
        assert trial.equals(TrialWire.read(trial.encode()));
        assert TrialWire.read(new byte[24])==null;
        assert TrialWire.read(new TrialWire(1,10,101,100,3,0).encode())==null;
        System.out.println("OK: plain / perfect / overload, solo spam, load and trial packets");
    }

    static void chain() {
        assert Chain.inReach(.2,-1,.2) && Chain.inReach(0,.4,.5);
        assert !Chain.inReach(.7,0,.7) && !Chain.inReach(0,.8,0) && !Chain.inReach(0,-1.2,0);
        var line=new Chain<>("top",3);
        line.begin(0,true);
        assert line.mode()==ANCHOR && line.join("top","one");
        assert !line.join("top","two") && !line.join("one","top");
        assert line.join("one","two") && line.join("two","three");
        assert !line.join("three","four");
        for (int t=0;t<12000;t++) {
            line.tap("three",t);
            assert line.strain(t,p->false) && line.mode()==ANCHOR && line.cps()==0;
        }
        assert line.detach("three").equals(List.of("three"));
        assert line.members().equals(List.of("top","one","two")) && line.open("two");
        line.capacity(1);
        assert !line.open("two") && line.count()==2 : "reducing the limit must not drop anybody";
        line.capacity(3);
        assert line.join("two","three");
        line.begin(15,true);
        assert line.mode()==LIFT && line.percent()>0 && line.goal()==10 && !line.open("three");
        for (int t=0;t<150 && line.mode()==LIFT;t++) {
            if (t%5==0) for (String p:line.members()) line.tap(p,t);
            line.tap("outsider",t);
            assert line.strain(t,p->true);
            if (t==24) assert line.cps()==16 && line.own("top")==4 && line.own("three")==4 && line.own("outsider")==0;
        }
        assert line.mode()==REEL && line.percent()==100;
        int previous=100;
        for (String name:List.of("one","two","three")) {
            int t=0;
            Chain.Step step=Chain.step(0,line.lifted());
            while (step.across()<1 && t<30) {
                var next=Chain.step(++t,line.lifted());
                assert next.rise()>=step.rise() && next.across()>=step.across();
                assert next.across()==0 || next.rise()==1 : "must clear the lip first";
                if (next.across()<.5) assert Math.abs(next.followerRise(1.32)-next.rise()*1.32)<1e-7;
                step=next;
            }
            assert t<previous && t==Chain.reelTicks(line.lifted()) && step.rise()==1 && step.across()==1;
            assert Math.abs(step.followerRise(1.70)-Chain.GAP)<1e-7;
            previous=t;
            assert line.landed().equals(name);
        }
        assert line.count()==0;

        var drop=new Chain<>(1,2);
        assert drop.join(1,2);
        drop.begin(5,true);
        for (int t=0;t<30;t++) {
            if (t%4==0) { drop.tap(1,t); drop.tap(2,t); }
            assert drop.strain(t,p->true);
        }
        int tension=drop.percent();
        assert drop.strain(30,p->p!=1) && drop.own(1)==0 && drop.own(2)>0 && drop.percent()<tension;
        assert drop.strain(50,p->true) && drop.cps()==0 : "old clicks must expire";
        boolean holding=true;
        for (int t=51;t<180 && holding;t++) holding=drop.strain(t,p->true);
        assert !holding && drop.percent()==0;

        var pair=new Chain<>(1,1);
        assert pair.join(1,2);
        assert !pair.open(2) && pair.detach(2).equals(List.of(2));
        assert pair.tail()==1 && pair.join(1,2);
        pair.begin(12,false);
        assert pair.mode()==REEL && pair.goal()>drop.goal();
        System.out.println("OK: air grip, tail release/rejoin, unlimited hold, pooled CPS, exhaustion, slip and depth boost");
    }

    static void hotbar() {
        for (int percent:new int[]{0,44,45,70,71,84,85,100}) {
            var meter=QteMeter.dab(percent,27,2);
            assert (meter.accent()==QteMeter.MINT)==(percent>=45 && percent<=70);
            assert (meter.accent()==QteMeter.CORAL)==(percent>=85);
            var text=new StringBuilder();
            meter.hotbar((part,color)->text.append(part));
            assert text.toString().contains("45–70%") && text.toString().contains("1,4 с") && text.toString().contains("×2");
            assert text.chars().filter(c->c=='█').count()==1 && text.chars().filter(c->c=='▌').count()==19;
        }
        var fast=QteMeter.lift(new ChainWire(LIFT,0,0,67,10,10,4,HUD,List.of(1,2,3,4)));
        var slow=QteMeter.lift(new ChainWire(LIFT,0,0,60,8,10,3,HUD,List.of(1,2,3,4)));
        assert fast.accent()==QteMeter.MINT && slow.accent()==QteMeter.CORAL;
        assert slow.detail().contains("8/10 CPS") && slow.detail().contains("ты 3") && slow.title().contains("60%");
        assert !slow.detail().contains(" с");
        System.out.println("OK: hotbar QTE target, overload threshold, timing and live team contribution");
    }

    // Forward-transform the arm cuboid's actual end face, including the slim-skin pivot offset.
    static double[] palm(ChainAnim.Feet feet,ChainAnim.Pose pose,boolean left,boolean slim) {
        var arm=left ? pose.leftArm() : pose.rightArm();
        float x=(left ? 1 : -1)*(slim ? .5f : 1);
        var p=arm.model(x);
        double y=10*arm.stretch()*Math.cos(p.xRot()), z=10*arm.stretch()*Math.sin(p.xRot());
        double c=Math.cos(p.zRot()), s=Math.sin(p.zRot());
        double u=p.x()+x*c-y*s, v=24.016-p.y()-x*s-y*c, f=-p.z()-z;
        double a=Math.toRadians(pose.yaw()), k=.9375*feet.scale()/16;
        return new double[]{feet.x()+k*(u*Math.cos(a)-f*Math.sin(a)),feet.y()+k*v,feet.z()+k*(f*Math.cos(a)+u*Math.sin(a))};
    }
    static void grip() {
        var ids=List.of(19,3,45,16,9,8);
        for (int mode:new int[]{ANCHOR,LIFT,REEL}) for (float yaw:new float[]{0,90,-131,179}) {
            var state=new ChainWire(mode,yaw,0,50,18,16,4,ANIM|HUD,ids);
            assert state.equals(ChainWire.read(state.encode()));
            for (double drop:new double[]{1.32,1.5,1.70}) for (double reach:new double[]{.86,1.18}) {
                var feet=new ChainAnim.Feet[ids.size()];
                var poses=new ChainAnim.Pose[ids.size()];
                feet[0]=new ChainAnim.Feet(-19374,92,11244,1);
                for (int i=1;i<ids.size();i++) feet[i]=new ChainAnim.Feet(feet[0].x()-reach*Math.sin(Math.toRadians(yaw)),
                        feet[0].y()-drop-(i-1)*Chain.GAP,feet[0].z()+reach*Math.cos(Math.toRadians(yaw)),1);
                for (int i=0;i<ids.size();i++) poses[i]=ChainAnim.pose(state,i,feet,18.2,.5f);
                for (int i=1;i<ids.size();i++) {
                    boolean lowerLeft=state.leftUp(i);
                    var upperPalm=palm(feet[i-1],poses[i-1],i==1 ? !lowerLeft : lowerLeft,i%2==1);
                    var lowerPalm=palm(feet[i],poses[i],lowerLeft,i%2==0);
                    for (int j=0;j<3;j++) assert Math.abs(upperPalm[j]-lowerPalm[j])<.0001 : "gap at "+i+" yaw "+yaw;
                }
            }
        }
        assert ChainWire.read(new byte[0])==null;
        assert ChainWire.read(new ChainWire(LIFT,0,0,30,2,5,3,HUD,List.of(1,2)).encode())==null;
        assert ChainWire.read(new ChainWire(ANCHOR,Float.NaN,0,0,0,0,0,0,List.of(1)).encode())==null;
        assert ChainWire.read(new ChainWire(ANCHOR,0,0,0,0,0,0,0,List.of(1,1)).encode())==null;
        assert ChainWire.clear(5).equals(ChainWire.read(ChainWire.clear(5).encode()));
        System.out.println("OK: shared hand contact across six avatars, classic/slim skins, ledge offsets, yaw and chain protocol");
    }

    static void animation() {
        assert DabAnim.wrapDegrees(0f)==0f;
        assert near(DabAnim.wrapDegrees(190f), -170f);
        assert near(DabAnim.wrapDegrees(-190f), 170f);
        assert near(DabAnim.wrapDegrees(540f), -180f);
        assert near(DabAnim.faceDelta(0f, 1f, 0f, 34f), 0f);
        assert near(DabAnim.faceDelta(1f, 0f, 0f, 34f), -34f);
        assert near(DabAnim.faceDelta(-1f, 0f, 0f, 34f), 34f);
        assert near(DabAnim.faceDelta(0f, -1f, 170f, 34f), 10f);
        assert DabAnim.faceDelta(0f, 0f, 123f, 34f)==0f;
        assert DabAnim.faceDelta(0f, 1f, 0f, 0f)==0f;
        assert near(DabAnim.smooth(-1f), 0f) && near(DabAnim.smooth(.5f), .5f) && near(DabAnim.smooth(2f), 1f);
        assert near(DabAnim.ramp(.5f, .5f, 1f), 0f) && near(DabAnim.ramp(.75f, .5f, 1f), .5f);
        assert DabAnim.ramp(.2f, .5f, .5f)==0f && DabAnim.ramp(.6f, .5f, .5f)==1f;
        assert near(DabAnim.edge(0f, .2f, .8f), 0f) && near(DabAnim.edge(.5f, .2f, .8f), 1f)
                && near(DabAnim.edge(1f, .2f, .8f), 0f);
        assert DabAnim.contact(CoopWire.Kind.DAB_CLAP)==DabAnim.CLAP_CONTACT;
        assert DabAnim.contact(CoopWire.Kind.DAB_OVERLOAD)==DabAnim.OVERLOAD_CONTACT;
        assert DabAnim.contact(CoopWire.Kind.PULL)<0f && DabAnim.contact(CoopWire.Kind.REACH)<0f;
        var joint = new DabAnim.Joint(.1f, .2f, .3f, 4f, 5f, 6f);
        var mirrored = joint.mirror();
        assert near(mirrored.xRot(), .1f) && near(mirrored.yRot(), -.2f) && near(mirrored.zRot(), -.3f);
        assert near(mirrored.x(), -4f) && near(mirrored.y(), 5f) && near(mirrored.z(), 6f);
        assert DabAnim.Joint.ZERO.isZero() && DabAnim.Pose.ZERO.isZero();
        assert !DabAnim.Pose.ZERO.withTurn(1f).isZero();
        for (var kind : List.of(CoopWire.Kind.DAB_QTE, CoopWire.Kind.DAB_CLAP, CoopWire.Kind.DAB_OVERLOAD)) {
            assert DabAnim.turnsTowardPartner(kind);
            for (boolean actor : new boolean[]{true, false}) {
                assert DabAnim.pose(kind, 0f, 70, actor).isZero();
                assert DabAnim.pose(kind, 1f, 70, actor).isZero();
            }
            var actor = DabAnim.pose(kind, .5f, 70, true);
            var partner = DabAnim.pose(kind, .5f, 70, false);
            assert !actor.isZero();
            assert partner.equals(actor.mirror()) : kind;
            var turned = actor.withTurn(12.5f);
            assert turned.turn()==12.5f && turned.rightArm().equals(actor.rightArm())
                    && turned.lean()==actor.lean();
        }
        for (var kind : List.of(CoopWire.Kind.REACH, CoopWire.Kind.REACH_DOWN, CoopWire.Kind.PULL,
                CoopWire.Kind.REVIVE, CoopWire.Kind.SAVED)) {
            assert !DabAnim.turnsTowardPartner(kind);
        }
        for (var kind : List.of(CoopWire.Kind.STOP, CoopWire.Kind.BLEED, CoopWire.Kind.HELPING, CoopWire.Kind.HIDE)) {
            assert DabAnim.pose(kind, .5f, 70, true).isZero();
        }
        var q1 = DabAnim.pose(CoopWire.Kind.DAB_QTE, .42f, 40, true);
        var q2 = DabAnim.pose(CoopWire.Kind.DAB_QTE, .50f, 40, true);
        assert !q1.equals(q2) : "QTE must bounce and sway";
        assert !q1.body().isZero() && !q1.head().isZero() && !q1.rightArm().isZero()
                && !q1.leftArm().isZero() && !q1.rightLeg().isZero() && !q1.leftLeg().isZero();
        assert q1.rightArm().xRot() < -.2f && q1.body().xRot() > 0f && q1.lean() > 0f && q1.roll() != 0f;
        var clapDraw = DabAnim.pose(CoopWire.Kind.DAB_CLAP, .20f, 70, true);
        var clapWeak = DabAnim.pose(CoopWire.Kind.DAB_CLAP, DabAnim.CLAP_CONTACT, 0, true);
        var clapHit = DabAnim.pose(CoopWire.Kind.DAB_CLAP, DabAnim.CLAP_CONTACT, 70, true);
        assert clapDraw.lean() < 0f && clapDraw.step() < 0f && clapDraw.body().yRot() > 0f;
        assert clapHit.lean() > 0f && clapHit.step() > 0f && clapHit.body().yRot() < 0f;
        assert clapHit.rightArm().xRot() < -.5f && clapHit.leftArm().xRot() > 0f;
        assert Math.abs(clapHit.rightArm().xRot()) > Math.abs(clapWeak.rightArm().xRot());
        assert Math.abs(clapHit.lean()) > Math.abs(clapWeak.lean());
        var wind = DabAnim.pose(CoopWire.Kind.DAB_OVERLOAD, .28f, 70, true);
        var hit = DabAnim.pose(CoopWire.Kind.DAB_OVERLOAD, DabAnim.OVERLOAD_CONTACT, 70, true);
        assert wind.rightArm().xRot() > .3f && wind.body().yRot() > 0f;
        assert wind.lean() < 0f && wind.step() < 0f && wind.reach() < 0f;
        assert hit.rightArm().xRot() < -.8f && hit.body().yRot() < 0f;
        assert hit.lean() > 0f && hit.step() > 0f && hit.reach() > 0f;
        assert Math.abs(hit.rightArm().xRot()) > Math.abs(clapHit.rightArm().xRot());
        assert hit.lean() > clapHit.lean() && hit.step() > clapHit.step() && hit.reach() > clapHit.reach();
        var reach = DabAnim.pose(CoopWire.Kind.REACH, .5f, 0, true);
        assert near(reach.reach(), 1f) && near(reach.rightArm().xRot(), -1.42f)
                && near(reach.rightArm().yRot(), -.18f) && near(reach.rightArm().zRot(), .06f);
        var reachDown = DabAnim.pose(CoopWire.Kind.REACH_DOWN, .5f, 0, true);
        assert near(reachDown.reach(), .68f) && near(reachDown.rightArm().xRot(), -.77f)
                && near(reachDown.rightArm().yRot(), -.12f) && near(reachDown.rightArm().zRot(), .1f);
        var pullActor = DabAnim.pose(CoopWire.Kind.PULL, .5f, 0, true);
        assert near(pullActor.reach(), 1f) && near(pullActor.rightArm().xRot(), -1.55f)
                && near(pullActor.leftArm().xRot(), -.9f) && near(pullActor.rightArm().zRot(), .13f);
        var pullPartner = DabAnim.pose(CoopWire.Kind.PULL, .5f, 0, false);
        assert near(pullPartner.reach(), 1f) && near(pullPartner.rightArm().xRot(), -2.75f)
                && near(pullPartner.leftArm().xRot(), -2.75f);
        var revive = DabAnim.pose(CoopWire.Kind.REVIVE, .5f, 0, true);
        assert near(revive.reach(), .68f+.14f*(float)Math.sin(12.5f)) && near(revive.rightArm().xRot(), -.9f)
                && near(revive.leftArm().xRot(), -.9f);
        var saved = DabAnim.pose(CoopWire.Kind.SAVED, .5f, 0, true);
        assert near(saved.reach(), 1f) && near(saved.rightArm().xRot(), -2.2f)
                && near(saved.rightArm().zRot(), .32f) && near(saved.leftArm().xRot(), -2.2f);
        System.out.println("OK: dab, clap, overload wind-up, partner mirroring, turn math and legacy poses");
    }

    static boolean near(float a, float b) {
        return Math.abs(a-b)<1e-4f;
    }

    static void coop() throws IOException {
        var group = UUID.randomUUID();
        assert CoopRules.allyInReach(group,group,true,625);
        assert !CoopRules.allyInReach(group,group,true,625.01);
        assert !CoopRules.allyInReach(null,null,true,0);
        assert !CoopRules.allyInReach(group,null,true,1) : "a nearby ungrouped player cannot trigger a knockdown";
        assert !CoopRules.allyInReach(group,group,false,1) : "a dead or downed teammate cannot trigger a knockdown";
        assert !CoopRules.allyInReach(group,UUID.randomUUID(),true,9);
        assert !CoopRules.allyInReach(group,group,false,9);
        assert CoopRules.action(1,false) == CoopRules.Action.CLAP;
        assert CoopRules.action(1.5,true) == CoopRules.Action.PULL;
        assert CoopRules.action(3.5,true) == CoopRules.Action.PULL;
        assert CoopRules.action(3.51,true) == CoopRules.Action.PULL;
        assert CoopRules.action(4.0,true) == CoopRules.Action.PULL;
        assert CoopRules.action(4.01,true) == CoopRules.Action.NONE;
        assert CoopRules.action(2,false) == CoopRules.Action.NONE;
        assert CoopRules.action(-2,true) == CoopRules.Action.NONE;
        assert CoopRules.near(3.5, 1.5*1.5) && CoopRules.near(-3.5, 1.5*1.5);
        assert CoopRules.near(4.0, 3.12*3.12) && CoopRules.near(-4.0, 3.12*3.12);
        assert !CoopRules.near(4.01, 0) && !CoopRules.near(0, 4.01*4.01);
        var clock = new CoopRules.Clock();
        for (int i=0;i<19;i++) clock.tick(false);
        assert clock.grace == 1;
        clock.tick(false);
        assert clock.grace == 0;
        for (int i=0;i<69;i++) assert clock.tick(true)==CoopRules.Clock.Result.ACTIVE;
        assert clock.left==980;
        clock.tick(false);
        assert clock.progress==0 && clock.left==979;
        for (int i=0;i<978;i++) assert clock.tick(false)==CoopRules.Clock.Result.ACTIVE;
        for (int i=0;i<69;i++) assert clock.tick(true)==CoopRules.Clock.Result.ACTIVE;
        assert clock.left==1 && clock.tick(true)==CoopRules.Clock.Result.SAVED;
        var bleed = new CoopRules.Clock();
        for (int i=0;i<999;i++) assert bleed.tick(false)==CoopRules.Clock.Result.ACTIVE;
        assert bleed.tick(false)==CoopRules.Clock.Result.DEAD;
        var sos = new Frame(true,List.of(new Mark(-42,new Point(43,60,-157),"Ally",CoopWire.SOS)));
        assert decode(encode(sos)).equals(sos);
        for (var kind : CoopWire.Kind.values()) {
            var e = new CoopWire(kind,1,2,990,57);
            assert CoopWire.read(e.encode()).equals(e);
        }
        assert CoopWire.read(new byte[15]) == null;
        assert CoopWire.read(new CoopWire(CoopWire.Kind.BLEED,0,1,-1,70).encode()) == null;
        System.out.println("OK: rescue boundaries, eligibility, ledge, grace, interrupted revive, final tick, SOS and effects");
    }
}
