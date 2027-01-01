package dev.voicepings;

import java.util.*;
import java.io.IOException;
import static dev.voicepings.Wire.*;

class Checks {
    public static void main(String[] args) throws IOException {
        coop();
        challenge();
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
        System.out.println("OK: group isolation, dimensions, leaving, mob movement, expiry, limits, protocol");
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
        assert CoopRules.action(3.51,true) == CoopRules.Action.NONE;
        assert CoopRules.action(2,false) == CoopRules.Action.NONE;
        assert CoopRules.action(-2,true) == CoopRules.Action.NONE;
        assert CoopRules.near(3.5, 1.5*1.5) && CoopRules.near(-3.5, 1.5*1.5);
        assert !CoopRules.near(3.6, 1) && !CoopRules.near(0, 3.51*3.51);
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
