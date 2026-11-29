package dev.stsv.core.minigame.ability.kit;

/** What an active or ultimate did: ok (the cooldown starts / the gauge is spent), or why not (shown to the player). */
public record Result(boolean success, String reason) {

    private static final Result OK = new Result(true, null);

    public static Result ok() {
        return OK;
    }

    /** A short reason in Korean ("보이는 적이 없음"). */
    public static Result fail(String reason) {
        return new Result(false, reason);
    }
}
