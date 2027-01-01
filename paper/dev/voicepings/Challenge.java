package dev.voicepings;

import static dev.voicepings.TrialWire.*;

/** Pure tick-based rules shared by vanilla and modded input paths. */
final class Challenge {
    enum Outcome { PLAIN, PERFECT, OVERLOAD }
    /** All sources (swap, jump, command and mod) share this per-participant gate. */
    static final class TapGate {
        private int last;
        private boolean started;
        boolean accept(int tick) {
            if (started && tick-last<2) return false;
            started=true;
            last=tick;
            return true;
        }
    }
    static final class Rhythm {
        int power, peak, greenTicks, first, second;
        void tap(boolean leader) {
            if (leader) first++; else second++;
            power=Math.min(100,power+10);
            peak=Math.max(peak,power);
        }
        void tick() {
            if (power>=GREEN && power<=HIGH) greenTicks++;
            power=Math.max(0,power-1);
        }
        Outcome result() {
            if (Math.min(first,second)<3) return Outcome.PLAIN;
            if (peak>=RED) return Outcome.OVERLOAD;
            return greenTicks>=16 && power>=GREEN && power<=HIGH ? Outcome.PERFECT : Outcome.PLAIN;
        }
    }
    // Body mass plus equipped armour points and proportion of occupied stack capacity.
    static int effort(double armor, double fullness) {
        return 5+(int)Math.round(3*Math.clamp(armor/20,0,1)+4*Math.clamp(fullness,0,1));
    }
    static int duration(int count) { return 70+24*(count-1); }
}
