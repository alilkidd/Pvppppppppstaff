package com.outlands.pvpstaff;

import java.util.List;
import java.util.Map;

public final class PunishmentLadder {
    public enum Type { BAN, MUTE }

    public record Step(String duration, long millis, boolean permanent, boolean warning,
                       long extraBanMillis, boolean extraBanPermanent) {}

    public record Reason(String id, String name, Type type, List<Step> steps) {}

    private final Map<String, Reason> reasons;

    public PunishmentLadder(Map<String, Reason> reasons) {
        this.reasons = Map.copyOf(reasons);
    }

    public Map<String, Reason> reasons() { return reasons; }
    public Reason get(String id) { return reasons.get(id); }
}
