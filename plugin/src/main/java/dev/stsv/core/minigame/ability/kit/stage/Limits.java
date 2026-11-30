package dev.stsv.core.minigame.ability.kit.stage;

/**
 * How many displays effects may use (config.yml minigames.ability.fx): one basic attack, one active, one ultimate, all
 * of one player's at a time, the whole match's at a time; and how far they are seen (1 = 64 blocks). A cast that would
 * go over drops its least important sprites ({@link Sprite#rank}) first.
 */
public record Limits(int basic, int active, int ultimate, int perPlayer, int global, float viewRange) {

    public static final Limits DEFAULT = new Limits(16, 44, 80, 130, 420, 1.0f);

    public Limits {
        basic = Math.clamp(basic, 0, 64);
        active = Math.clamp(active, 0, 160);
        ultimate = Math.clamp(ultimate, 0, 240);
        perPlayer = Math.clamp(perPlayer, 0, 400);
        global = Math.clamp(global, 0, 1500);
        viewRange = Math.clamp(viewRange, 0.25f, 4f);
    }

    /** What a cast is. */
    public enum Tier { BASIC, ACTIVE, ULTIMATE }

    public int of(Tier tier) {
        return switch (tier) {
            case BASIC -> basic;
            case ACTIVE -> active;
            case ULTIMATE -> ultimate;
        };
    }
}
