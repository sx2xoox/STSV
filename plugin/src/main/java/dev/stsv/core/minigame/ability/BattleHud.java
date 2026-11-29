package dev.stsv.core.minigame.ability;

import dev.stsv.core.hud.HudLayout;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * What a match puts on the screen through {@link HudModule} (which owns the action bar and the first boss bar): sidebar
 * rows (the ability, its cooldown, the gauge, who is left, the zone, kills) for fighters and watchers, the board (bottom
 * right: the kill feed), and each fighter's own zone boss bar (below the HUD's). Messages go through HudModule.flash.
 * The gauge is the experience bar (level = percent), the cooldown also the weapon's overlay.
 */
final class BattleHud {

    private static final String[] ROWS = {"ability_battle_ability", "ability_battle_skill", "ability_battle_ult", "ability_battle_gap",
            "ability_battle_alive", "ability_battle_zone", "ability_battle_kills", "ability_battle_watch"};

    private final AbilityBattle battle;
    private final HudModule hud;

    BattleHud(AbilityBattle battle, HudModule hud) {
        this.battle = battle;
        this.hud = hud;
    }

    void enable() {
        if (hud == null) return;
        row(0, p -> withFighter(p, (m, f) -> f.spec == null ? null : Lang.mm("ability.side-ability", "ability", "<" + f.spec.color() + ">" + f.spec.name())));
        row(1, p -> withFighter(p, (m, f) -> f.spec == null || !f.alive || !m.fighting() ? null
                : f.cooldownLeft(m.now) > 0 ? Lang.mm("ability.side-skill-wait", "skill", f.spec.active().name(),
                "seconds", String.format(java.util.Locale.ROOT, "%.1f", f.cooldownLeft(m.now) / 20.0))
                : Lang.mm("ability.side-skill-ready", "skill", f.spec.active().name())));
        row(2, p -> withFighter(p, (m, f) -> f.spec == null || !f.alive || !m.fighting() || f.gauge == null ? null
                : f.gauge.full() ? Lang.mm("ability.side-ult-ready", "ult", f.spec.ultimate().name())
                : Lang.mm("ability.side-ult", "ult", f.spec.ultimate().name(), "percent", f.gauge.percent())));
        row(3, p -> battle.matchOf(p) != null && battle.matchOf(p).mode == Match.Mode.BATTLE ? Component.empty() : null);
        row(4, p -> {
            Match m = battle.matchOf(p);
            if (m == null || m.mode != Match.Mode.BATTLE || m.lobby()) return null;
            return Lang.mm("ability.side-alive", "alive", m.alive().size(), "total", m.fighters.size());
        });
        row(5, p -> {
            Match m = battle.matchOf(p);
            if (m == null || m.zone == null || !m.fighting()) return null;
            long t = m.fightTick;
            if (m.zone.untilShrink(t) > 0) return Lang.mm("ability.side-zone-wait", "time", MatchClock.clock(m.zone.untilShrink(t)));
            if (!m.zone.closed(t)) return Lang.mm("ability.side-zone-shrink", "time", MatchClock.clock(m.zone.untilClosed(t)));
            return Lang.mm("ability.side-zone-closed");
        });
        row(6, p -> withFighter(p, (m, f) -> m.mode != Match.Mode.BATTLE || m.lobby() ? null
                : Lang.mm("ability.side-kills", "kills", f.kills, "assists", f.assists)));
        row(7, p -> {
            Match m = battle.matchOf(p);
            if (m == null || !m.watchers.contains(p.getUniqueId()) || m.lobby()) return null;
            return Lang.mm("ability.side-time", "time", MatchClock.clock(m.fightTick < 0 ? 0 : m.fightTick));
        });
        hud.board("ability_battle", HudModule.BOARD_SEATED, p -> battle.matchOf(p) != null, this::board);
    }

    void disable() {
        if (hud == null) return;
        for (String r : ROWS) hud.removeSidebar(r);
        hud.removeBoard("ability_battle");
    }

    private void row(int i, Function<Player, Component> render) {
        hud.sidebar(ROWS[i], -200 + i, render);
    }

    private Component withFighter(Player p, java.util.function.BiFunction<Match, Fighter, Component> f) {
        Match m = battle.matchOf(p);
        if (m == null) return null;
        Fighter x = m.fighter(p.getUniqueId());
        if (x == null || !x.entered || x.gone) return null;
        return f.apply(m, x);
    }

    /** The kill feed, newest on top. */
    private HudLayout.Board board(Player p) {
        Match m = battle.matchOf(p);
        if (m == null || m.mode != Match.Mode.BATTLE || m.feed.isEmpty() || m.lobby()) return null;
        List<HudLayout.Board.Row> rows = new ArrayList<>();
        for (Component c : m.feed) rows.add(new HudLayout.Board.Row(null, c));
        return new HudLayout.Board(Lang.mm("ability.board-title"), rows);
    }

    void refreshBoard() {
        if (hud != null) hud.refreshBoard();
    }

    /** The fighters' zone bars (their own, under the HUD's first). */
    void drawAll(Match m) {
        if (m.zone == null || !m.fighting()) return;
        long t = m.fightTick;
        Component title;
        float progress;
        BossBar.Color colour;
        if (m.zone.untilShrink(t) > 0) {
            title = Lang.mm("ability.bar-zone-wait", "time", MatchClock.clock(m.zone.untilShrink(t)), "left", MatchClock.clock(m.clock.left()));
            progress = (float) m.zone.untilShrink(t) / Math.max(1, m.zone.delay());
            colour = BossBar.Color.PURPLE;
        } else if (!m.zone.closed(t)) {
            title = Lang.mm("ability.bar-zone-shrink", "time", MatchClock.clock(m.zone.untilClosed(t)), "left", MatchClock.clock(m.clock.left()));
            progress = (float) m.zone.untilClosed(t) / Math.max(1, m.zone.shrink());
            colour = BossBar.Color.RED;
        } else {
            title = Lang.mm("ability.bar-zone-closed", "left", MatchClock.clock(m.clock.left()));
            progress = 0;
            colour = BossBar.Color.RED;
        }
        m.zoneBars(title, Math.clamp(progress, 0f, 1f), colour);
    }
}
