package dev.voicepings;

import java.util.UUID;

final class CoopRules {
    enum Action { CLAP, PULL, NONE }
    static Action action(double height, boolean edge) {
        if (Math.abs(height) < 1.5) return Action.CLAP;
        return height >= 1.5 && height <= 3.5 && edge ? Action.PULL : Action.NONE;
    }
    static boolean allyInReach(UUID group, UUID other, boolean alive, double distanceSquared) {
        return group != null && group.equals(other) && alive && distanceSquared <= 25 * 25;
    }
    static final class Clock {
        enum Result { ACTIVE, SAVED, DEAD }
        int left = 1000, grace = 20, progress;
        Result tick(boolean helping) {
            if (grace > 0) grace--;
            if (helping) return ++progress >= 70 ? Result.SAVED : Result.ACTIVE;
            progress = 0;
            return --left <= 0 ? Result.DEAD : Result.ACTIVE;
        }
    }
}
