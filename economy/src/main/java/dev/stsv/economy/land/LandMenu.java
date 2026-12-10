package dev.stsv.economy.land;

import dev.stsv.core.STSVPlugin;
import dev.stsv.core.economy.EconomyModule;
import dev.stsv.core.gui.menu.MenuHandler;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.core.gui.menu.MenuView;
import dev.stsv.core.hud.HudModule;
import dev.stsv.core.util.Lang;
import dev.stsv.economy.EcoPlugin;
import dev.stsv.economy.event.EventModule;
import dev.stsv.economy.market.PriceInput;
import dev.stsv.economy.util.Players;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /땅: the menus (contents/economy/menus/land.yml). economy:land = a 7 x 5 chunk map round the player (north up; click a
 * free chunk to buy it, one of yours to give it up: a second click confirms) with the land's facts, tax forecast and links;
 * economy:land_members = who lives there (invite, send away, hand over); economy:land_vault = the 금고 (in, out, its log).
 * Every action goes through {@link LandModule}, the same as the chat commands.
 */
final class LandMenu {

    private static final String MAP = "economy:land", MEMBERS = "economy:land_members", VAULT = "economy:land_vault";

    private final EcoPlugin eco;
    private final LandModule land;

    LandMenu(EcoPlugin eco, LandModule land) {
        this.eco = eco;
        this.land = land;
    }

    void open(Player p) {
        STSVPlugin.get().menus().open(p, MAP, new MapView(p));
    }

    private void openLater(Player p, String id, MenuHandler h) {
        Bukkit.getScheduler().runTask(eco, () -> {
            if (p.isOnline()) STSVPlugin.get().menus().open(p, id, h);
        });
    }

    private void closeLater(MenuView v) {
        Bukkit.getScheduler().runTask(eco, v::close);
    }

    private static void click(Player p, boolean ok) {
        p.playSound(p.getLocation(), ok ? Sound.UI_BUTTON_CLICK : Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, ok ? 1.3f : 0.8f);
    }

    private static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.itemName(dev.stsv.core.util.Text.item(name));
            meta.lore(dev.stsv.core.util.Text.itemLines(lore));
        });
        return it;
    }

    /** The button as the YAML has it, named and described anew (the "none yet" and "asking" looks): message keys. */
    private static ItemStack relook(ItemStack base, String nameKey, String loreKey, Object... pairs) {
        base.editMeta(meta -> {
            meta.itemName(Lang.item(nameKey, pairs));
            meta.lore(loreKey == null ? List.of() : Lang.items(loreKey, pairs));
        });
        return base;
    }

    // ------------------------------------------------------------------------------------------
    // The map
    // ------------------------------------------------------------------------------------------

    private final class MapView implements MenuHandler {
        private String world;
        private int cx, cz;
        /** The list position asked about (a second click there goes ahead), -1 none. */
        private int asked = -1;
        private boolean askedEnd;

        MapView(Player p) {
            center(p);
        }

        private void center(Player p) {
            world = p.getWorld().getName();
            cx = p.getLocation().getBlockX() >> 4;
            cz = p.getLocation().getBlockZ() >> 4;
            asked = -1;
            askedEnd = false;
        }

        private boolean claimable(Player p) {
            return LandAccess.claimable(land.kind(p.getLocation()));
        }

        /** Claims in the wild world and its dimensions are dormant: the map shows them as nobody's. */
        private boolean counts(Player p) {
            return LandAccess.claimsCount(land.kind(p.getLocation()));
        }

        @Override
        public Map<String, String> placeholders(MenuView v) {
            Player p = v.player();
            Land l = land.store().index().home(p.getUniqueId());
            Map<String, String> m = new HashMap<>();
            LandRules r = land.rules();
            m.put("count", String.valueOf(l == null ? 0 : l.size()));
            if (l == null) return m;
            long tax = land.tax(l);
            int free = land.free(l), members = l.members.size();
            long wallet = l.owner == null ? 0 : STSVPlugin.get().economy().balance(l.owner);
            long vaultDays = LandMap.daysCovered(l.vault, tax), allDays = LandMap.daysCovered(l.vault + wallet, tax);
            m.put("owner", land.ownerName(l));
            m.put("role", Lang.raw(l.isOwner(p.getUniqueId()) ? "land.role-owner" : "land.role-member"));
            m.put("size", String.valueOf(l.size()));
            m.put("free", String.valueOf(free));
            m.put("residents", String.valueOf(land.store().index().residents(l)));
            m.put("next", EconomyModule.format(r.price(l.size(), free)));
            m.put("limit", String.valueOf(r.progressiveLimit(members)));
            int limit2 = r.progressiveLimit2(members);
            m.put("limit2", limit2 == Integer.MAX_VALUE ? "-" : String.valueOf(limit2));
            m.put("members", String.valueOf(members));
            m.put("vault", EconomyModule.format(l.vault));
            m.put("tax", EconomyModule.format(tax));
            m.put("due", EventModule.hoursText(eco.calendar().days().nextDayStart(System.currentTimeMillis()) - System.currentTimeMillis()));
            m.put("vault_days", vaultDays < 0 ? "-" : String.valueOf(vaultDays));
            m.put("all_days", allDays < 0 ? "-" : String.valueOf(allDays));
            m.put("warnings", String.valueOf(l.warnings));
            m.put("warn_days", String.valueOf(r.warnDays()));
            m.put("absent_days", r.absentDays() > 0 ? String.valueOf(r.absentDays()) : "-");
            return m;
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            Player p = v.player();
            UUID u = p.getUniqueId();
            boolean claimable = claimable(p), counts = counts(p);
            long[] quote = land.quote(u);
            List<ItemStack> out = new ArrayList<>();
            for (int i = 0; i < LandMap.COLUMNS * LandMap.ROWS; i++) {
                ChunkPos c = LandMap.at(world, cx, cz, i);
                Land l = counts ? land.store().index().at(c) : null;
                LandMap.Cell cell = LandMap.cell(l, u, claimable);
                out.add(cell(c, l, cell, i, quote));
            }
            return out;
        }

        private ItemStack cell(ChunkPos c, Land l, LandMap.Cell cell, int index, long[] quote) {
            Material m = switch (cell) {
                case MINE -> Material.LIME_CONCRETE;
                case HOME -> Material.LIGHT_BLUE_CONCRETE;
                case OTHERS -> Material.RED_CONCRETE;
                case SERVER -> Material.YELLOW_CONCRETE;
                case FREE -> Material.WHITE_CONCRETE;
                case CLOSED -> Material.GRAY_CONCRETE;
            };
            List<String> lore = new ArrayList<>();
            if (index == LandMap.center()) lore.add(Lang.raw("land.menu.cell-here"));
            lore.add(Lang.raw("land.menu.cell-where", "x", c.x(), "z", c.z(), "bx", c.minX() + 8, "bz", c.minZ() + 8));
            boolean ask = index == asked;
            switch (cell) {
                case FREE -> {
                    lore.add(quote[0] > 0 ? Lang.raw("land.menu.cell-price", "price", EconomyModule.format(quote[0]), "tax", EconomyModule.format(quote[1]))
                            : Lang.raw("land.menu.cell-price-free"));
                    lore.add(Lang.raw(ask ? "land.menu.cell-buy-again" : "land.menu.cell-buy"));
                }
                case MINE -> lore.add(Lang.raw(ask ? "land.menu.cell-abandon-again" : "land.menu.cell-abandon"));
                case CLOSED -> lore.add(Lang.raw("land.menu.cell-closed-lore"));
                default -> { }
            }
            String name = ask ? Lang.raw(cell == LandMap.Cell.FREE ? "land.menu.cell-asking-buy" : "land.menu.cell-asking-abandon")
                    : Lang.raw(switch (cell) {
                        case MINE -> "land.menu.cell-mine";
                        case HOME -> "land.menu.cell-home";
                        case OTHERS -> "land.menu.cell-others";
                        case SERVER -> "land.menu.cell-server";
                        case FREE -> "land.menu.cell-free";
                        case CLOSED -> "land.menu.cell-closed";
                    }, "owner", l == null ? "" : land.ownerName(l));
            ItemStack it = item(ask ? Material.ORANGE_CONCRETE : m, name, lore);
            if (index == LandMap.center() || ask) it.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            return it;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            Player p = v.player();
            UUID u = p.getUniqueId();
            if (!p.getWorld().getName().equals(world)) {
                closeLater(v);
                return;
            }
            ChunkPos c = LandMap.at(world, cx, cz, index);
            Land l = counts(p) ? land.store().index().at(c) : null;
            LandMap.Cell cell = LandMap.cell(l, u, claimable(p));
            if (cell != LandMap.Cell.FREE && cell != LandMap.Cell.MINE) {
                click(p, false);
                return;
            }
            askedEnd = false;
            if (asked != index) {
                asked = index;
                click(p, true);
                v.refresh();
                return;
            }
            asked = -1;
            boolean done = cell == LandMap.Cell.FREE ? land.buy(p, c, true) : land.abandon(p, c, true);
            if (!done) {
                closeLater(v);   // the reason is in chat
                return;
            }
            if (cell == LandMap.Cell.MINE) p.playSound(p.getLocation(), Sound.BLOCK_GRAVEL_BREAK, 0.8f, 0.9f);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            Player p = v.player();
            Land l = land.store().index().home(p.getUniqueId());
            String a = b.action();
            if (l == null && (b.key() == 'I' || a.equals("land:members") || a.equals("land:vault") || a.equals("land:leave") || b.key() == 'T')) {
                return relook(base, "land.menu.none-name", "land.menu.none-lore", "free", land.rules().free(1));
            }
            if (a.equals("land:leave") && l != null) {
                boolean owner = l.isOwner(p.getUniqueId());
                if (askedEnd) return relook(base, owner ? "land.menu.end-asking" : "land.menu.leave-asking",
                        owner ? "land.menu.end-asking-lore" : "land.menu.leave-asking-lore", "vault", EconomyModule.format(l.vault), "size", l.size());
                return relook(base, owner ? "land.menu.end" : "land.menu.leave", owner ? "land.menu.end-lore" : "land.menu.leave-lore");
            }
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            Land l = land.store().index().home(p.getUniqueId());
            switch (action) {
                case "land:refresh" -> {
                    center(p);
                    click(p, true);
                    v.refresh();
                }
                case "land:show" -> {
                    closeLater(v);
                    Bukkit.getScheduler().runTask(eco, () -> land.show(p));
                }
                case "land:members" -> {
                    if (l == null) click(p, false);
                    else openLater(p, MEMBERS, new MembersView());
                }
                case "land:vault" -> {
                    if (l == null) click(p, false);
                    else openLater(p, VAULT, new VaultView());
                }
                case "land:leave" -> {
                    if (l == null) {
                        click(p, false);
                        return;
                    }
                    asked = -1;
                    if (!askedEnd) {
                        askedEnd = true;
                        click(p, true);
                        v.refresh();
                        return;
                    }
                    askedEnd = false;
                    boolean done = l.isOwner(p.getUniqueId()) ? land.disband(p, true) : land.leave(p);
                    if (done) p.playSound(p.getLocation(), Sound.BLOCK_GRAVEL_BREAK, 0.8f, 0.8f);
                    closeLater(v);
                }
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Who lives there
    // ------------------------------------------------------------------------------------------

    private final class MembersView implements MenuHandler {
        private final List<UUID> shown = new ArrayList<>();
        private UUID asked;
        private boolean askedTransfer;

        @Override
        public Map<String, String> placeholders(MenuView v) {
            Land l = land.store().index().home(v.player().getUniqueId());
            return Map.of("count", String.valueOf(l == null ? 0 : l.people().size()), "owner", l == null ? "-" : land.ownerName(l),
                    "minutes", String.valueOf(land.rules().inviteMinutes()), "free", String.valueOf(land.rules().freePerPerson()));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            shown.clear();
            Player p = v.player();
            Land l = land.store().index().home(p.getUniqueId());
            List<ItemStack> out = new ArrayList<>();
            if (l == null) return out;
            boolean owner = l.isOwner(p.getUniqueId());
            long now = System.currentTimeMillis();
            for (UUID u : l.people()) {
                shown.add(u);
                boolean isOwner = l.isOwner(u);
                List<String> lore = new ArrayList<>();
                lore.add(Lang.raw(isOwner ? "land.menu.member-owner" : "land.menu.member-member",
                        "days", l.members.containsKey(u) ? (now - l.members.get(u)) / 86_400_000L : 0));
                if (owner && !isOwner) {
                    if (u.equals(asked)) lore.add(Lang.raw(askedTransfer ? "land.menu.member-transfer-again" : "land.menu.member-kick-again"));
                    else {
                        lore.add(Lang.raw("land.menu.member-kick"));
                        lore.add(Lang.raw("land.menu.member-transfer"));
                    }
                }
                ItemStack head = item(Material.PLAYER_HEAD, (u.equals(asked) ? "<gold>" : "<white>") + Players.name(u), lore);
                head.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(Bukkit.getOfflinePlayer(u)));
                out.add(head);
            }
            return out;
        }

        @Override
        public void onListClick(MenuView v, int index, ClickType click) {
            Player p = v.player();
            Land l = land.store().index().home(p.getUniqueId());
            if (l == null || !l.isOwner(p.getUniqueId()) || index >= shown.size() || l.isOwner(shown.get(index))) {
                click(p, false);
                return;
            }
            UUID u = shown.get(index);
            boolean transfer = click.isShiftClick();
            if (!u.equals(asked) || askedTransfer != transfer) {
                asked = u;
                askedTransfer = transfer;
                click(p, true);
                v.refresh();
                return;
            }
            asked = null;
            if (transfer) {
                land.transfer(p, u);
                closeLater(v);
                return;
            }
            if (land.kick(p, u)) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.8f);
            v.refresh();
        }

        @Override
        public ItemStack button(MenuView v, MenuSpec.Button b, ItemStack base) {
            Land l = land.store().index().home(v.player().getUniqueId());
            if (b.action().equals("land:invite") && (l == null || !l.isOwner(v.player().getUniqueId()))) {
                return relook(base, "land.menu.invite-owner-only", null);
            }
            return base;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            switch (action) {
                case "land:back" -> openLater(p, MAP, new MapView(p));
                case "land:invite" -> {
                    Land l = land.store().index().ownedBy(p.getUniqueId());
                    if (l == null) {
                        click(p, false);
                        return;
                    }
                    STSVPlugin.get().menus().prompt(p, Lang.msg("land.menu.invite-ask"), text -> {
                        if (text != null && !text.isBlank()) land.invite(p, text.trim().split("\\s+")[0]);
                        else if (p.isOnline()) STSVPlugin.get().menus().open(p, MEMBERS, new MembersView());
                    });
                }
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // The 금고
    // ------------------------------------------------------------------------------------------

    private final class VaultView implements MenuHandler {
        private List<LandStore.VaultEntry> log;

        @Override
        public Map<String, String> placeholders(MenuView v) {
            Land l = land.mine(v.player());
            if (l == null) return Map.of();
            long tax = land.tax(l);
            long days = LandMap.daysCovered(l.vault, tax);
            List<String> parts = new ArrayList<>();
            land.store().contributions(l).forEach((u, x) -> {
                if (parts.size() < 4) parts.add(Players.name(u) + " " + EconomyModule.format(x));
            });
            return Map.of("vault", EconomyModule.format(l.vault), "tax", EconomyModule.format(tax), "days", days < 0 ? "-" : String.valueOf(days),
                    "owner", land.ownerName(l), "shares", parts.isEmpty() ? "-" : String.join(", ", parts));
        }

        @Override
        public List<ItemStack> list(MenuView v) {
            Land l = land.mine(v.player());
            if (l == null) return List.of();
            log = land.store().history(l, 36);
            DateTimeFormatter f = DateTimeFormatter.ofPattern("MM.dd HH:mm").withZone(ZoneId.of(eco.getConfig().getString("time.zone")));
            List<ItemStack> out = new ArrayList<>();
            for (LandStore.VaultEntry e : log) {
                Material m = switch (e.kind()) {
                    case "deposit" -> Material.GOLD_NUGGET;
                    case "withdraw" -> Material.IRON_NUGGET;
                    case "tax" -> Material.PAPER;
                    default -> Material.EMERALD;
                };
                out.add(item(m, Lang.raw("land.menu.log-name", "amount", (e.amount() >= 0 ? "<green>+" : "<red>") + EconomyModule.format(e.amount()),
                                "kind", Lang.raw("land.vault-kind." + e.kind())),
                        List.of(Lang.raw("land.menu.log-lore", "player", e.player() == null ? "-" : Players.name(e.player()),
                                "at", f.format(Instant.ofEpochMilli(e.at()))))));
            }
            return out;
        }

        @Override
        public void onAction(MenuView v, String action, ClickType click) {
            Player p = v.player();
            if (action.equals("land:back")) {
                openLater(p, MAP, new MapView(p));
                return;
            }
            if (!action.startsWith("land:vault:")) return;
            String what = action.substring("land:vault:".length());
            boolean out = click.isRightClick();
            if (what.equals("type")) {
                STSVPlugin.get().menus().prompt(p, Lang.msg(out ? "land.menu.withdraw-ask" : "land.menu.deposit-ask"), text -> {
                    if (text != null) {
                        long amount = PriceInput.parse(text);
                        if (amount <= 0) p.sendMessage(Lang.msg("price.bad", "text", text));
                        else if (out) land.withdraw(p, amount);
                        else land.deposit(p, amount);
                    }
                    if (p.isOnline()) STSVPlugin.get().menus().open(p, VAULT, new VaultView());
                });
                return;
            }
            long amount;
            try {
                amount = Long.parseLong(what);
            } catch (NumberFormatException e) {
                return;
            }
            boolean ok = out ? land.withdraw(p, amount) : land.deposit(p, amount);
            if (ok) {
                p.playSound(p.getLocation(), out ? Sound.ENTITY_ITEM_PICKUP : Sound.BLOCK_CHAIN_PLACE, 0.6f, 1.2f);
                HudModule.flash(p, Lang.mm(out ? "land.menu.withdrew" : "land.menu.deposited", "amount", EconomyModule.format(amount)));
                v.refresh();
            } else closeLater(v);   // the reason is in chat
        }
    }
}
