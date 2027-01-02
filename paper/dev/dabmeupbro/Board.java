package dev.dabmeupbro;

import java.util.*;
import java.util.function.Function;
import static dev.dabmeupbro.Wire.*;

/** Main-thread state. A ping stays bound to its original group and world. */
final class Board {
    record Room(UUID group, UUID world) {}
    record Ping(Room room, UUID owner, UUID target, long expires, Mark mark) {}
    private final List<Ping> active = new ArrayList<>();
    private int perOwner;
    private int serial;

    Board(int perOwner) { this.perOwner = perOwner; }

    void limit(int limit) {
        if (limit>=perOwner) { perOwner=limit; return; }
        perOwner=limit;
        var kept=new HashMap<UUID,Integer>();
        for (var it=active.listIterator(active.size());it.hasPrevious();) {
            if (kept.merge(it.previous().owner,1,Integer::sum)>limit) it.remove();
        }
    }

    Ping add(Room room, UUID owner, UUID target, long expires, Point point, String author, String mob) {
        int mine = 0, total = 0;
        for (var it = active.listIterator(active.size()); it.hasPrevious();) {
            Ping p = it.previous();
            if (p.owner.equals(owner) && (!p.room.equals(room) || ++mine >= perOwner)) it.remove();
            else if (p.room.equals(room) && ++total >= MAX_MARKS) it.remove();
        }
        Ping ping = new Ping(room, owner, target, expires, new Mark(++serial, point, author, mob));
        active.add(ping);
        return ping;
    }

    void clear(UUID owner) { active.removeIf(p -> p.owner.equals(owner)); }

    boolean removeMatching(Room room, UUID owner, UUID target, Point point) {
        return active.removeIf(p -> p.owner.equals(owner) && p.room.equals(room)
                && (target != null ? target.equals(p.target)
                : p.target == null && Objects.equals(point, p.mark.point())));
    }

    Map<Room, List<Mark>> update(long now, Map<UUID, Room> members, Function<Ping, Point> track) {
        Map<Room, List<Mark>> byRoom = new HashMap<>();
        for (var it = active.listIterator(); it.hasNext();) {
            Ping p = it.next();
            if (now >= p.expires || !p.room.equals(members.get(p.owner))) {
                it.remove();
                continue;
            }
            Mark m = p.mark;
            if (p.target != null) {
                Point pos = track.apply(p);
                if (pos == null) { it.remove(); continue; }
                m = new Mark(m.id(), pos, m.author(), m.mob());
            }
            byRoom.computeIfAbsent(p.room, k -> new ArrayList<>()).add(m);
        }
        return byRoom;
    }
}
