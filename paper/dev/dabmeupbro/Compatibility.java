package dev.dabmeupbro;

import java.util.List;
import java.util.Set;
import static dev.dabmeupbro.TrialWire.*;
import static dev.dabmeupbro.Wire.*;

/** Vanilla input and navigation rules. No assumption about the proxy's protocol number. */
final class Compatibility {
    // The original mod uses the same payloads with a different namespace.
    static String legacy(String channel) { return "voicepings"+channel.substring(channel.indexOf(':')); }
    static String subscribed(Set<String> channels, String channel) {
        if (channels.contains(channel)) return channel;
        String old=legacy(channel);
        return channels.contains(old) ? old : null;
    }

    enum Swap { NORMAL, TAP, USE, EXTEND }

    static Swap swap(int mode, boolean anchor, boolean tail, boolean swapQte, boolean quick) {
        if (mode == DAB || (anchor && (mode == ANCHOR || mode == LIFT)))
            return swapQte ? Swap.TAP : Swap.NORMAL;
        if (quick && mode == IDLE) return Swap.USE;
        if (quick && mode == ANCHOR && tail) return Swap.EXTEND;
        return Swap.NORMAL;
    }

    // SOS entries come first, then ordinary pings in creation order. A v1 client
    // already renders regular marks but doesn't understand SOS marks.
    static Mark focus(List<Mark> marks, boolean sync, boolean coop, double x, double y, double z) {
        if (marks.isEmpty() || (sync && coop)) return null;
        Mark nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (var mark : marks) {
            if (!CoopWire.SOS.equals(mark.mob())) break;
            double distance = distance(mark.point(), x, y, z);
            if (distance < best) { nearest = mark; best = distance; }
        }
        return nearest != null || sync ? nearest : marks.getLast();
    }

    static double distance(Point pt, double x, double y, double z) {
        double dx = pt.x()+.5-x, dz = pt.z()+.5-z, dy = pt.y()==UNKNOWN_Y ? 0 : pt.y()-y;
        return Math.sqrt(dx*dx + dy*dy + dz*dz);
    }

    private static final String[] DIRECTIONS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    static String direction(Point pt, double x, double y, double z, float yaw) {
        double dx = pt.x()+.5-x, dz = pt.z()+.5-z;
        if (dx*dx + dz*dz < 1) {
            if (pt.y()!=UNKNOWN_Y && Math.abs(pt.y()-y)>1) return pt.y()>y ? "Выше" : "Ниже";
            return "Здесь";
        }
        // Minecraft yaw 0 faces +Z, positive turns towards -X.
        double turn = Math.toDegrees(Math.atan2(-dx,dz)) - yaw;
        return DIRECTIONS[Math.floorMod(Math.round(turn/45), 8)];
    }

    static String target(Mark mark) {
        if (mark.mob().equals(CoopWire.SOS)) return "SOS";
        // A newer entity's translation key may not exist in a 1.16 resource pack.
        return mark.mob().isEmpty() ? "Метка" : "Моб: " + mark.mob().replace('_',' ');
    }
}
