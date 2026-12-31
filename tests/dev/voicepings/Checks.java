package dev.voicepings;

import java.util.*;
import java.io.IOException;
import static dev.voicepings.Wire.*;

class Checks {
    public static void main(String[] args) throws IOException {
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
}
