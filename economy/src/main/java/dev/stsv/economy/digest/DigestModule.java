package dev.stsv.economy.digest;

import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.EcoModule;
import dev.stsv.economy.EcoPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Set;
import java.util.UUID;

/**
 * "자리 비운 사이" (while you were away): modules post what happened to a player who was not online (a land's chunks
 * released, an auction sold, a request paid, the week's ranking); on their next join it is shown once as one short block
 * in chat with a toast, then cleared. Kept in the database (eco_digest), so a restart loses nothing.
 *
 * <pre>
 *   eco.digest().tell(player, DigestModule.AUCTION, text)          // online: one chat line now; offline: kept for the join
 *   eco.digest().postIfOffline(player, DigestModule.RANK, text)    // offline: kept (true); online: nothing (false)
 *   eco.digest().post(player, DigestModule.STOCK, text)            // always kept for the next join
 * </pre>
 * text is MiniMessage with its values filled in (e.g. Lang.raw("...", "price", ...)), one short line, no prefix. kind names
 * the label shown before it (messages.yml digest.kind.&lt;kind&gt;).
 */
public final class DigestModule extends EcoModule {

    public static final String LAND = "land", AUCTION = "auction", REQUEST = "request", RANK = "rank", STOCK = "stock", DRIVER = "driver",
            CONSIGN = "consign";
    private static final Set<String> KINDS = Set.of(LAND, AUCTION, REQUEST, RANK, STOCK, DRIVER, CONSIGN);
    /** Lines shown at most; the rest is counted. */
    public static final int MAX_LINES = 8;
    /** Ticks after joining: after the join messages, the mailbox line and the land notice. */
    private static final long DELAY = 60L;

    private DigestStore store;

    public DigestModule(EcoPlugin eco) {
        super(eco);
    }

    @Override
    public String id() {
        return "eco-digest";
    }

    @Override
    protected void start() {
        store = new DigestStore(core.db());
        store.init();
        eco.onReset(store::reset);
    }

    /** Kept for the player's next join, online or not. */
    public void post(UUID player, String kind, String text) {
        if (player == null || text == null || text.isBlank()) return;
        store.add(player, kind == null ? "" : kind, text, now());
    }

    /** Kept only when the player is offline (true); an online player is told by the caller as before (false). */
    public boolean postIfOffline(UUID player, String kind, String text) {
        if (player == null || Bukkit.getPlayer(player) != null) return false;
        post(player, kind, text);
        return true;
    }

    /** Online: one chat line now. Offline: kept for the next join. */
    public void tell(UUID player, String kind, String text) {
        if (player == null) return;
        Player p = Bukkit.getPlayer(player);
        if (p != null) p.sendMessage(Lang.msg("digest.now", "kind", label(kind), "text", text));
        else post(player, kind, text);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(eco, () -> show(p), DELAY);
    }

    /** Shows what is waiting (if anything) and clears it. */
    public void show(Player p) {
        if (!p.isOnline()) return;
        UUID u = p.getUniqueId();
        store.list(u).thenAccept(entries -> sync(() -> {
            if (entries.isEmpty() || !p.isOnline()) return;
            Digest.Summary s = Digest.compact(entries, MAX_LINES);
            p.sendMessage(Lang.msg("digest.header", "count", s.total()));
            for (Digest.Line l : s.lines()) {
                p.sendMessage(Lang.mm(l.times() > 1 ? "digest.line-times" : "digest.line", "kind", label(l.kind()), "text", l.text(), "times", l.times()));
            }
            if (s.more() > 0) p.sendMessage(Lang.mm("digest.more", "count", s.more()));
            HudModule.flash(p, Lang.mm("digest.toast", "count", s.total()), 5000);
            p.playSound(p.getLocation(), Sound.UI_TOAST_IN, 0.8f, 1f);
            store.clear(u, Digest.lastId(entries));
        }));
    }

    private static String label(String kind) {
        return Lang.raw("digest.kind." + (KINDS.contains(kind) ? kind : "other"));
    }
}
