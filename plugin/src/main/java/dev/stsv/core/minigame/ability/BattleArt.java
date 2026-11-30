package dev.stsv.core.minigame.ability;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import java.time.Duration;

/**
 * The match's pictures from the resource pack (tools/assetgen/ability_art.py draws them into content/stsv/assets/stsv):
 * <ul>
 *   <li>stsv:ability_ui: the slot machine's frame (the big title words are plain bold text, {@link #banner})</li>
 *   <li>stsv:ability/&lt;id&gt;: each ability's icon as one letter (beside its name in the titles), the reveal's reels</li>
 * </ul>
 * The characters here and the script's must agree (AbilityArtTest). Without the pack the titles fall back to words.
 */
public final class BattleArt {

    public static final Key UI = Key.key("stsv", "ability_ui");
    public static final char FIGHT = '', VICTORY = '', OUT = '', ULT = '', REVEAL = '', FRAME = '';
    /** Each ability's card: this character in the font stsv:ability/&lt;id&gt;. */
    public static final char CARD = '';

    private BattleArt() {}

    public static Key cardFont(String id) {
        return Key.key("stsv", "ability/" + id);
    }

    /** Just the ability's icon, at the size of a letter (stsv:ability/&lt;id&gt;). */
    public static Component card(String id) {
        return Component.text(String.valueOf(CARD)).font(cardFont(id)).color(NamedTextColor.WHITE);
    }

    /** The ability as the title shows it: its icon beside its name, bold in its colour, in Minecraft's own font. */
    public static Component badge(dev.stsv.core.minigame.ability.kit.AbilitySpec s) {
        net.kyori.adventure.text.format.TextColor c = net.kyori.adventure.text.format.TextColor.fromHexString(s.color());
        return Component.text().append(card(s.id())).append(Component.text(" "))
                .append(Component.text(s.name(), c == null ? NamedTextColor.WHITE : c, net.kyori.adventure.text.format.TextDecoration.BOLD)).build();
    }

    /** The weapon's name in grey, for under {@link #badge}. */
    public static Component weaponLine(dev.stsv.core.minigame.ability.kit.AbilitySpec s) {
        return Component.text(s.weapon().name(), NamedTextColor.GRAY);
    }

    /**
     * The big title words, in Minecraft's own font (bold, one colour each): the drawn banners in stsv:ability_ui
     * looked pasted on next to everything else on screen.
     */
    public static Component banner(char c) {
        String word;
        net.kyori.adventure.text.format.TextColor colour;
        switch (c) {
            case FIGHT -> { word = "전투 시작!"; colour = NamedTextColor.GOLD; }
            case VICTORY -> { word = "승리!"; colour = NamedTextColor.YELLOW; }
            case OUT -> { word = "탈락"; colour = NamedTextColor.GRAY; }
            case ULT -> { word = "궁극기!"; colour = NamedTextColor.LIGHT_PURPLE; }
            case REVEAL -> { word = "능력 공개"; colour = NamedTextColor.AQUA; }
            default -> { return Component.text(String.valueOf(c)).font(UI).color(NamedTextColor.WHITE); }
        }
        return Component.text(word, colour, net.kyori.adventure.text.format.TextDecoration.BOLD);
    }

    public static Title title(Component big, Component sub, int fadeIn, int stay, int fadeOut) {
        return Title.title(big, sub == null ? Component.empty() : sub,
                Title.Times.times(Duration.ofMillis(fadeIn * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(fadeOut * 50L)));
    }

    /** The item model of an ability's weapon (stsv:&lt;model&gt;). */
    public static org.bukkit.NamespacedKey weaponModel(String model) {
        return new org.bukkit.NamespacedKey("stsv", model);
    }

    /** The item model of an ability's icon (stsv:ability_icon_&lt;id&gt;: a flat picture, for menus and the reveal). */
    public static org.bukkit.NamespacedKey iconModel(String id) {
        return new org.bukkit.NamespacedKey("stsv", "ability_icon_" + id);
    }
}
