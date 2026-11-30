package dev.stsv.core.minigame.ability.kit;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One ability as its file (contents/&lt;pack&gt;/abilities/&lt;id&gt;.yml) describes it: its name and colour, its weapon
 * (the one item a player holds: left click attacks with it, right click is the active, F the ultimate), its three skills
 * (name, text with {param} numbers, the active's cooldown) and its numbers. The code ({@link Ability}) only acts; every
 * number and every word is here, so the owner can tune and reword without a build. See docs/admin/능력자_대전_능력_만들기.md.
 */
public record AbilitySpec(String id, String name, String color, String group, int difficulty, Weapon weapon, Skill passive,
                          Skill active, Skill ultimate, Params params, Vfx.Palette palette) {

    /** A skill: its name, its text (MiniMessage, {param} numbers), and for the active its cooldown in seconds. */
    public record Skill(String name, String text, double cooldown) {}

    /** How the weapon attacks on a left click. */
    public enum Attack {
        /** a vanilla hit, with this weapon's damage, speed and reach */
        MELEE,
        /** a short-range magic bolt (a staff): damage, interval, range, speed */
        BOLT
    }

    /**
     * The weapon. model: the item model (stsv:&lt;model&gt;); damage: per hit; speed: MELEE attacks a second at full
     * charge; reach: MELEE blocks; interval: BOLT ticks between bolts; range: BOLT blocks; boltSpeed: BOLT blocks a tick.
     * text: one line about how it fights (lore). fx: how its basic attack looks ({@link BasicFx}: slash, thrust, smash,
     * fist for melee; a bolt's look for a staff), slash or orb when the file names none.
     */
    public record Weapon(String name, String model, Attack attack, double damage, double speed, double reach, int interval, double range,
                         double boltSpeed, String text, BasicFx.Style fx) {

        /** Damage a second at the weapon's best rhythm (the plan keeps these close: docs/plans/능력자_대전_기획안.md §4). */
        public double dps() {
            return attack == Attack.MELEE ? damage * speed : damage * 20.0 / Math.max(1, interval);
        }
    }

    /** Reads a file. Throws IllegalArgumentException with the reason when something needed is missing or wrong. */
    public static AbilitySpec parse(String id, ConfigurationSection y) {
        String name = req(y, "name", id);
        String color = y.getString("color", "#ffffff");
        if (!color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException(id + ": color 는 #rrggbb");
        Map<String, Double> nums = new LinkedHashMap<>();
        ConfigurationSection ps = y.getConfigurationSection("params");
        if (ps != null) for (String k : ps.getKeys(false)) {
            if (!ps.isInt(k) && !ps.isDouble(k) && !ps.isLong(k)) throw new IllegalArgumentException(id + ": params." + k + " 은 숫자여야 함");
            nums.put(k, ps.getDouble(k));
        }
        Params params = new Params(nums);
        ConfigurationSection w = y.getConfigurationSection("weapon");
        if (w == null) throw new IllegalArgumentException(id + ": weapon 이 없음");
        Attack attack;
        try {
            attack = Attack.valueOf(w.getString("attack", "melee").toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(id + ": weapon.attack 은 melee 또는 bolt");
        }
        Weapon weapon = new Weapon(req(w, "name", id), req(w, "model", id), attack, w.getDouble("damage", 4), w.getDouble("speed", 1.2),
                w.getDouble("reach", 3), w.getInt("interval", 12), w.getDouble("range", 14), w.getDouble("bolt-speed", 1.4), w.getString("text", ""),
                BasicFx.Style.parse(w.getString("fx"), attack == Attack.MELEE, id));
        AbilitySpec spec = new AbilitySpec(id, name, color, y.getString("group", ""), Math.clamp(y.getInt("difficulty", 1), 1, 3), weapon,
                skill(y, "passive", id, false), skill(y, "active", id, true), skill(y, "ultimate", id, false), params,
                Vfx.Palette.parse(y.getStringList("palette"), color, id));
        spec.lore();   // every {param} the texts name must be there
        return spec;
    }

    private static String req(ConfigurationSection y, String key, String id) {
        String s = y.getString(key);
        if (s == null || s.isBlank()) throw new IllegalArgumentException(id + ": " + y.getCurrentPath() + "." + key + " 이 없음");
        return s;
    }

    private static Skill skill(ConfigurationSection y, String key, String id, boolean cooldown) {
        ConfigurationSection s = y.getConfigurationSection(key);
        if (s == null) throw new IllegalArgumentException(id + ": " + key + " 가 없음");
        double cd = s.getDouble("cooldown", 0);
        if (cooldown && cd <= 0) throw new IllegalArgumentException(id + ": active.cooldown 이 없음");
        return new Skill(req(s, "name", id), req(s, "text", id), cd);
    }

    /** The active's cooldown in ticks. */
    public int cooldownTicks() {
        return Math.max(1, (int) Math.round(active.cooldown() * 20));
    }

    /**
     * The lore of the weapon item and the reveal: the three skills with their numbers, the controls beside them
     * (MiniMessage lines, no italics).
     */
    public List<String> lore() {
        List<String> out = new ArrayList<>();
        String c = "<" + color + ">";
        out.add("<gray>" + "★".repeat(difficulty) + "<dark_gray>" + "★".repeat(3 - difficulty) + " <gray>" + group);
        out.add("");
        out.add("<white>좌클릭</white> <gray>" + weapon.name() + (weapon.text().isBlank() ? "" : " · " + params.fill(weapon.text())));
        out.add("<dark_gray> " + weaponLine());
        out.add(c + "<b>패시브</b> " + passive.name());
        wrap(out, params.fill(passive.text()));
        out.add(c + "<b>우클릭</b> " + active.name() + " <dark_gray>(" + Params.format(active.cooldown()) + "초)");
        wrap(out, params.fill(active.text()));
        out.add(c + "<b>F</b> " + ultimate.name() + " <dark_gray>(궁극기)");
        wrap(out, params.fill(ultimate.text()));
        return out;
    }

    /** The weapon's numbers: damage and rhythm (and a bolt's reach). */
    public String weaponLine() {
        if (weapon.attack() == Attack.BOLT)
            return "피해 " + Params.format(weapon.damage()) + " · " + Params.format(weapon.interval() / 20.0) + "초마다 · " + Params.format(weapon.range()) + "칸";
        return "피해 " + Params.format(weapon.damage()) + " · 초당 " + Params.format(weapon.speed()) + "번 · 사거리 " + Params.format(weapon.reach()) + "칸";
    }

    /** A skill's text under its name: grey, cut into lines of about 28 letters at spaces. */
    static void wrap(List<String> out, String text) {
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + word.length() > 28) {
                out.add("<gray> " + line);
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add("<gray> " + line);
    }
}
