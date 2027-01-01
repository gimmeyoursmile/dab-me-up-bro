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
