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
        animation();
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
        assert swap(IDLE,false,false,true,false)==Swap.NORMAL;
        assert swap(IDLE,false,false,true,true)==Swap.USE;
        for (int mode : new int[]{DAB,ANCHOR,LIFT}) {
            assert swap(mode,true,false,true,true)==Swap.TAP;
            assert swap(mode,true,false,false,true)==Swap.NORMAL;
        }
        assert swap(DAB,false,false,true,false)==Swap.TAP;
        assert swap(ANCHOR,false,true,true,false)==Swap.NORMAL;
        assert swap(ANCHOR,false,true,true,true)==Swap.EXTEND;
        assert swap(LIFT,false,false,true,true)==Swap.NORMAL;
        assert swap(REEL,true,false,true,true)==Swap.NORMAL;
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
        for (int n=1;n<=5;n++) assert 12*n*2 < Challenge.duration(n);
        var trial=new TrialWire(TrialWire.LIFT,105,22,28,3,53);
        assert trial.equals(TrialWire.read(trial.encode()));
        assert TrialWire.read(new byte[24])==null;
        assert TrialWire.read(new TrialWire(1,10,101,100,3,0).encode())==null;
        System.out.println("OK: plain / perfect / overload, solo spam, load and trial packets");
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
            assert DabAnim.faceWeight(kind, 0f)==0f && DabAnim.faceWeight(kind, 1f)==0f;
            assert DabAnim.faceWeight(kind, .5f)>0f;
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
            assert !DabAnim.turnsTowardPartner(kind) && DabAnim.faceWeight(kind, .5f)==0f;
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
