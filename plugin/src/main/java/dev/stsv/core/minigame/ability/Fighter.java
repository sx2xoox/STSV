package dev.stsv.core.minigame.ability;

import dev.stsv.core.minigame.ability.kit.Ability;
import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.minigame.ability.kit.Ctx;
import dev.stsv.core.minigame.ability.kit.UltGauge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/** One player in a match: their ability, its state, and what they did. */
final class Fighter {

    final UUID id;
    String name;
    boolean ready;
    /** in the arena (state saved, things put away); false while in the waiting room */
    boolean entered;
    boolean alive = true;
    /** left the match (quit, /나가기): never comes back into it */
    boolean gone;
    int place;
    AbilitySpec spec;
    Ability ability;
    Ctx ctx;
    /** the basic attack's look (its combo); made for spec when first needed */
    dev.stsv.core.minigame.ability.kit.BasicFx basic;
    UltGauge gauge;
    long cooldownUntil;
    int rerolls;
    int kills, assists;
    double dealt, taken;
    long lastBolt = Long.MIN_VALUE / 2, lastRightClick = Long.MIN_VALUE / 2, lastSwing = Long.MIN_VALUE / 2;
    /** Whom the vanilla hit of this tick's swing landed on (the sweep leaves them out), and when. */
    java.util.UUID basicVictim;
    long basicVictimAt = Long.MIN_VALUE / 2;
    long lastHurt = Long.MIN_VALUE / 2;
    boolean ultReadyTold;
    int spawn;
    int arrowsLeft;
    boolean started;
    // the reveal's reel: its turn, the chosen card, the faces, the card in front now
    double reelTurn;
    int reelChosen = -1, reelShown = -1;
    java.util.List<String> reelFaces = java.util.List.of();

    Fighter(Player p) {
        this.id = p.getUniqueId();
        this.name = p.getName();
    }

    Player player() {
        return Bukkit.getPlayer(id);
    }

    int cooldownLeft(long now) {
        return (int) Math.max(0, cooldownUntil - now);
    }

    /** The MVP score: kills count most, then damage, then assists. */
    double score() {
        return kills * 100 + dealt * 2 + assists * 30;
    }
}
