package dev.stsv.economy.secret;

import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.util.Text;
import dev.stsv.economy.bus.SecretAgent;
import dev.stsv.economy.secret.SequelState.State;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * 수첩 (/수첩, docs/admin/숨은_비밀.md "수첩"): a player who forgot where they were looks it up. It lists only the secrets
 * this player solved (the server's solver, or a tester in test mode who finished it), each with its title and one line of
 * the story (the secret's {@code journal:}), and this week's 후속 임무 (not come yet / going on and what next / done and
 * what it gave / missed, and when the week ends). The bus secret is there for its agents. Nothing solved: a plain empty
 * page that names nothing. The lines are built by {@link NotebookPage}.
 */
public final class Notebook {

    static final String MENU = "economy:notebook";

    private final SecretModule m;

    Notebook(SecretModule m) {
        this.m = m;
    }

    /** Whether this player solved this secret (as the 수첩 counts it). */
    boolean solved(Secret s, UUID u) {
        if (m.solver(s).filter(u::equals).isPresent()) return true;
        return m.test(u) && m.stage(s, u) > s.stages();
    }

    /** Every secret for this player, solved or not (the page drops the unsolved ones). */
    List<NotebookPage.Source> sources(UUID u) {
        List<NotebookPage.Source> out = new ArrayList<>();
        SecretAgent agent = m.eco().bus() == null ? null : m.eco().bus().secretAgent();
        if (agent != null) out.add(bus(agent.weekly(u)));
        for (Secret s : m.all()) {
            boolean solved = solved(s, u);
            if (!solved) {
                out.add(new NotebookPage.Source(s.id(), false, "", "", "", null));
                continue;
            }
            Sequel q = s.sequel();
            NotebookPage.Mission mission = q == null || !q.on() ? null : q.notebook(u);
            String story = s.cfg.getString("journal.story", "");
            if (mission != null) story = story.replace("{count}", String.valueOf(mission.count()));
            out.add(new NotebookPage.Source(s.id(), true, s.cfg.getString("journal.title", s.stoneTitle()), story,
                    s.cfg.getString("journal.icon", "minecraft:paper"), mission));
        }
        return out;
    }

    private NotebookPage.Source bus(SecretAgent.Weekly w) {
        ConfigurationSection c = words().getConfigurationSection("bus");
        String title = c == null ? "???" : c.getString("title", "???");
        String story = c == null ? "" : c.getString("story", "");
        String icon = c == null ? "minecraft:paper" : c.getString("icon", "minecraft:paper");
        State st = switch (w.state()) {
            case "live" -> State.ACTIVE;
            case "done" -> State.DONE;
            case "failed" -> State.FAILED;
            default -> State.NONE;
        };
        String next = c == null ? "" : c.getString("next", "").replace("{stop}", w.stop());
        String waiting = c == null ? "" : c.getString("waiting", "");
        long now = System.currentTimeMillis();
        NotebookPage.Mission mission = new NotebookPage.Mission(st, next, waiting, 0, w.reward(),
                SequelState.weekEnds(now, SecretModule.KST, false, 1) - now, false);
        return new NotebookPage.Source("bus", w.agent(), title, story, icon, mission);
    }

    private ConfigurationSection words() {
        ConfigurationSection c = m.eco().data("secrets/common.yml").getConfigurationSection("journal");
        return c != null ? c : new org.bukkit.configuration.file.YamlConfiguration();
    }

    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("empty", "<gray>아직 아무것도 적혀 있지 않다."),
            Map.entry("count", "<gray>적힌 이야기 <white>{n}</white>개"),
            Map.entry("none", "<gray>이번 주: <white>아직 소식 없음"),
            Map.entry("live", "<gray>이번 주: <yellow>하는 중"),
            Map.entry("next", "<gray>할 일: <white>{next}"),
            Map.entry("ends", "<dark_gray>월요일 0시에 사라짐 ({left} 남음)"),
            Map.entry("ends-test", "<dark_gray>테스트 주가 끝나면 사라짐 ({left} 남음)"),
            Map.entry("done", "<gray>이번 주: <green>끝냄"),
            Map.entry("got", "<gray>받은 것: <white>{reward}"),
            Map.entry("failed", "<gray>이번 주: <red>놓침 <dark_gray>· 다음 주에 다시"),
            Map.entry("again", "<dark_gray>다음 일은 월요일 0시 뒤에"),
            Map.entry("times", "<dark_gray>지금까지 {count}번"),
            Map.entry("over", "<dark_gray>더 이어지는 일은 없다."),
            Map.entry("tip", "<dark_gray>…잊어버리면 <gray>/수첩</gray> 에 적혀 있다."),
            Map.entry("title", "수첩"));

    private UnaryOperator<String> lookup() {
        ConfigurationSection c = words();
        return k -> c.getString(k, DEFAULTS.getOrDefault(k, ""));
    }

    public void open(Player p) {
        UnaryOperator<String> w = lookup();
        List<NotebookPage.Entry> entries = NotebookPage.entries(sources(p.getUniqueId()), w);
        String summary = NotebookPage.summary(entries.size(), w);
        m.core().menus().open(p, MENU, new MenuHandler() {
            @Override
            public Map<String, String> placeholders(MenuView v) {
                return Map.of("summary", summary);
            }

            @Override
            public List<ItemStack> list(MenuView v) {
                List<ItemStack> out = new ArrayList<>();
                for (NotebookPage.Entry e : entries) out.add(item(e));
                return out;
            }
        });
    }

    private static ItemStack item(NotebookPage.Entry e) {
        ItemStack it = dev.stsv.economy.util.Items.create(e.icon(), 1).orElseGet(() -> new ItemStack(Material.PAPER));
        it.editMeta(meta -> {
            meta.itemName(Text.item("<#f0e2b0>" + e.title()));
            meta.lore(Text.itemLines(e.lore()));
            meta.addItemFlags(ItemFlag.values());
        });
        return it;
    }

    /** Once ever per player, a little after their first solve or first weekly mission: where to look it up. */
    public void tip(Player p) {
        String key = "secret.notebook." + p.getUniqueId() + ".told";
        if (m.eco().kv().has(key)) return;
        m.eco().kv().set(key, System.currentTimeMillis());
        String line = lookup().apply("tip");
        if (line.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(m.eco(), () -> {
            if (p.isOnline()) p.sendMessage(Text.msg(line));
        }, 200L);
    }
}
