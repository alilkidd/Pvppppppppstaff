package com.outlands.pvpstaff;

import java.util.Locale;

public enum StaffRank {
    HELPER(1, "Helper"),
    JR_MODERATOR(2, "Jr Moderator"),
    SR_MODERATOR(3, "Sr Moderator"),
    ADMIN(4, "Admin"),
    MANAGER(5, "Manager"),
    OWNER(6, "Owner");

    private final int weight;
    private final String display;

    StaffRank(int weight, String display) {
        this.weight = weight;
        this.display = display;
    }

    public int weight() { return weight; }
    public String display() { return display; }
    public boolean isAtLeast(StaffRank other) { return weight >= other.weight; }

    public static StaffRank fromString(String input) {
        String normalized = input.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "JR", "JRMOD", "JR_MOD", "JRMODERATOR" -> JR_MODERATOR;
            case "SR", "SRMOD", "SR_MOD", "SRMODERATOR" -> SR_MODERATOR;
            default -> StaffRank.valueOf(normalized);
        };
    }
}
