package dev.stsv.core.minigame.parkour;

import dev.stsv.core.content.ContentPack;
import dev.stsv.core.util.Lang;
import dev.stsv.core.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The registration tool for courses admins build by hand in the minigame world: {@code /관리자 점프맵 등록 <id> [이름]}
 * (or 편집 an existing one) starts a session and hands over the wand; {@code 도구 <tool>} picks what a right click on a
 * block does (start, checkpoint, finish, fall height, a vanishing block, a moving platform's blocks and its way, a
 * launch pad, a portal and its target, a gate's blocks and its trigger, a low-gravity box, a timed section), left click
 * takes a gadget at that block off again; {@code 저장} writes contents/&lt;pack&gt;/parkour/&lt;id&gt;.yml and puts the
 * course in play (the gadgets' own blocks in the world become light blocks: the game draws them per runner).
 * The session's marks show as particles to the admin.
 */
final class Editor implements Listener {

    static final NamespacedKey WAND = new NamespacedKey("stsv", "parkour_wand");
    static final List<String> TOOLS = List.of("출발", "체크포인트", "도착", "낙하", "사라짐", "움직임", "움직임경로", "점프대", "문", "문목적지",
            "시간문", "시간문발판", "저중력", "시간제한");

    /** One admin's course being edited. */
    static final class Session {
        String id, name;
        String tool = "출발";
        Spot start;
        Box startPad;
        final List<Spot> checkpoints = new ArrayList<>();
        Spot finish;
        Double killY;
        final List<Gadget> gadgets = new ArrayList<>();
        // gadgets being drawn
        final List<Cell> moverShape = new ArrayList<>();
        final List<Cell> gateCells = new ArrayList<>();
        Box portalFrom;
        Cell lowA;
        double launchPower = 1.0;
        int gateDelay = 40, gateOpen = 100, timedSeconds = 30, moverStep = 6;
        int counter;
        final Map<Cell, String> original = new HashMap<>();

        String nextId(String kind) {
            return kind + (++counter);
        }
    }

    private final Parkour game;
    private final Map<UUID, Session> sessions = new HashMap<>();

    Editor(Parkour game) {
        this.game = game;
    }

    void quit(Player p) {
        sessions.remove(p.getUniqueId());
    }

    void closeAll() {
        sessions.clear();
    }

    static boolean validId(String id) {
        return id.matches("[a-z0-9_\\-]{2,24}") && !id.startsWith(DailyCourse.PREFIX);
    }

    void admin(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage(Lang.msg("common.players-only"));
            return;
        }
        Session ses = sessions.get(p.getUniqueId());
        switch (a[0]) {
            case "등록" -> {
                if (a.length < 2 || !validId(a[1])) {
                    p.sendMessage(Lang.msg("parkour.edit-id"));
                    return;
                }
                if (game.courses().containsKey(a[1])) {
                    p.sendMessage(Lang.msg("parkour.edit-exists", "course", a[1]));
                    return;
                }
                Session n = new Session();
                n.id = a[1];
                n.name = a.length > 2 ? String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length)) : a[1];
                sessions.put(p.getUniqueId(), n);
                wand(p);
                p.sendMessage(Lang.msg("parkour.edit-started", "course", n.name));
            }
            case "편집" -> {
                Course c = a.length < 2 ? null : game.courses().get(a[1]);
                if (c == null || c.blocks().size() > 0) {
                    p.sendMessage(Lang.msg("parkour.edit-only-hand"));
                    return;
                }
                Session n = new Session();
                n.id = c.id();
                n.name = c.name();
                n.start = c.start();
                n.startPad = c.startPad();
                for (Course.Checkpoint k : c.checkpoints()) n.checkpoints.add(k.spot());
                n.finish = c.finishSpot();
                n.killY = c.killY();
                n.gadgets.addAll(c.gadgets());
                n.counter = c.gadgets().size();
                sessions.put(p.getUniqueId(), n);
                wand(p);
                p.sendMessage(Lang.msg("parkour.edit-started", "course", n.name));
            }
            case "도구" -> {
                if (ses == null) {
                    p.sendMessage(Lang.msg("parkour.edit-none"));
                    return;
                }
                if (a.length < 2 || !TOOLS.contains(a[1])) {
                    p.sendMessage(Text.mm("<gray>도구: " + String.join(", ", TOOLS) + " <dark_gray>(세기 · 시간: 도구 점프대 1.4 · 도구 시간문 2 5 · 도구 시간제한 30)"));
                    return;
                }
                ses.tool = a[1];
                try {
                    if (a[1].equals("점프대") && a.length > 2) ses.launchPower = Math.clamp(Double.parseDouble(a[2]), 0.2, 4);
                    if (a[1].equals("시간문") && a.length > 3) {
                        ses.gateDelay = (int) Math.round(Double.parseDouble(a[2]) * 20);
                        ses.gateOpen = (int) Math.round(Double.parseDouble(a[3]) * 20);
                    }
                    if (a[1].equals("시간제한") && a.length > 2) ses.timedSeconds = Integer.parseInt(a[2]);
                    if (a[1].equals("움직임") && a.length > 2) ses.moverStep = Math.clamp(Integer.parseInt(a[2]), 2, 40);
                } catch (NumberFormatException e) {
                    p.sendMessage(Lang.msg("parkour.edit-number"));
                    return;
                }
                if (a[1].equals("시간제한")) {
                    int from = ses.checkpoints.size() - 1;
                    ses.gadgets.add(new Gadget.Timed(ses.nextId("timed"), from, ses.timedSeconds));
                    p.sendMessage(Lang.msg("parkour.edit-timed", "n", from + 1, "seconds", ses.timedSeconds));
                    return;
                }
                if (a[1].equals("움직임경로") && ses.moverShape.isEmpty()) {
                    p.sendMessage(Lang.msg("parkour.edit-mover-first"));
                    return;
                }
                p.sendMessage(Lang.msg("parkour.edit-tool", "tool", a[1], "help", Lang.raw("parkour.edit-help." + toolKey(a[1]))));
            }
            case "저장" -> {
                if (ses == null) {
                    p.sendMessage(Lang.msg("parkour.edit-none"));
                    return;
                }
                save(p, ses);
            }
            case "취소" -> {
                sessions.remove(p.getUniqueId());
                p.sendMessage(Lang.msg("parkour.edit-cancelled"));
            }
            case "삭제" -> {
                if (a.length < 3 || !a[2].equals("확인")) {
                    p.sendMessage(Text.mm("<gray>/관리자 점프맵 삭제 <코스> 확인"));
                    return;
                }
                Path f = file(a[1]);
                Course c = game.courses().get(a[1]);
                if (f == null || c == null || c.blocks().size() > 0) {
                    p.sendMessage(Lang.msg("parkour.edit-only-hand"));
                    return;
                }
                for (Run r : List.copyOf(game.runs().values())) if (r.course.id().equals(a[1])) game.end(r, "parkour.stopped");
                try {
                    Files.deleteIfExists(f);
                } catch (IOException e) {
                    p.sendMessage(Text.mm("<red>" + e.getMessage()));
                    return;
                }
                game.reloadCourse(a[1], null);
                p.sendMessage(Lang.msg("parkour.edit-deleted", "course", a[1]));
            }
            default -> {
            }
        }
    }

    private static String toolKey(String tool) {
        return switch (tool) {
            case "출발" -> "start";
            case "체크포인트" -> "checkpoint";
            case "도착" -> "finish";
            case "낙하" -> "fall";
            case "사라짐" -> "vanish";
            case "움직임" -> "mover";
            case "움직임경로" -> "mover-path";
            case "점프대" -> "launch";
            case "문" -> "portal";
            case "문목적지" -> "portal-target";
            case "시간문" -> "gate";
            case "시간문발판" -> "gate-trigger";
            case "저중력" -> "lowgrav";
            default -> "timed";
        };
    }

    List<String> complete(String[] a) {
        if (a.length == 2) return TOOLS;
        return List.of();
    }

    private void wand(Player p) {
        ItemStack w = new ItemStack(Material.BLAZE_ROD);
        w.editMeta(m -> {
            m.itemName(Lang.item("parkour.edit-wand"));
            m.lore(Lang.items("parkour.edit-wand-lore"));
            m.getPersistentDataContainer().set(WAND, PersistentDataType.BYTE, (byte) 1);
        });
        p.getInventory().addItem(w);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWand(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        ItemStack it = e.getItem();
        if (it == null || !it.hasItemMeta() || !it.getItemMeta().getPersistentDataContainer().has(WAND)) return;
        e.setCancelled(true);
        Block b = e.getClickedBlock();
        Cell c = new Cell(b.getX(), b.getY(), b.getZ());
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            remove(p, s, c);
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK) use(p, s, b, c);
    }

    private static double top(Block b) {
        double t = BlockShape.of(b.getBlockData().getAsString()).top();
        return t <= 0 ? 1 : t;
    }

    private void use(Player p, Session s, Block b, Cell c) {
        float yaw = Math.round(p.getLocation().getYaw() / 45f) * 45f;
        double top = c.y() + top(b);
        switch (s.tool) {
            case "출발" -> {
                s.start = new Spot(c.x() + 0.5, top, c.z() + 0.5, yaw);
                s.startPad = new Box(c.x() - 1, top - 0.3, c.z() - 1, c.x() + 2, top + 2.5, c.z() + 2);
            }
            case "체크포인트" -> s.checkpoints.add(new Spot(c.x() + 0.5, top, c.z() + 0.5, yaw));
            case "도착" -> s.finish = new Spot(c.x() + 0.5, top, c.z() + 0.5, yaw);
            case "낙하" -> s.killY = (double) c.y();
            case "사라짐" -> {
                s.original.put(c, b.getBlockData().getAsString());
                s.gadgets.add(new Gadget.Vanish(s.nextId("vanish"), List.of(c), b.getBlockData().getAsString(), 20));
            }
            case "움직임" -> {
                s.original.put(c, b.getBlockData().getAsString());
                s.moverShape.add(c);
            }
            case "움직임경로" -> {
                if (s.moverShape.isEmpty()) return;
                Cell o = s.moverShape.getFirst();
                List<Cell> shape = new ArrayList<>();
                for (Cell k : s.moverShape) shape.add(new Cell(k.x() - o.x(), k.y() - o.y(), k.z() - o.z()));
                Cell end = new Cell(c.x() - o.x(), c.y() - o.y(), c.z() - o.z());
                String block = s.original.getOrDefault(o, "yellow_concrete");
                s.gadgets.add(new Gadget.Mover(s.nextId("mover"), o, shape, List.of(new Cell(0, 0, 0), end), block, s.moverStep, 30));
                s.moverShape.clear();
            }
            case "점프대" -> {
                double r = Math.toRadians(p.getLocation().getYaw()), pitch = Math.toRadians(-p.getLocation().getPitch());
                double h = Math.cos(pitch) * s.launchPower;
                s.gadgets.add(new Gadget.Launch(s.nextId("launch"), new Box(c.x(), top, c.z(), c.x() + 1, top + 1, c.z() + 1), -Math.sin(r) * h,
                        Math.max(0.4, Math.sin(pitch) * s.launchPower + 0.4), Math.cos(r) * h));
            }
            case "문" -> s.portalFrom = new Box(c.x(), c.y() + 1, c.z(), c.x() + 1, c.y() + 3, c.z() + 1);
            case "문목적지" -> {
                if (s.portalFrom == null) {
                    p.sendMessage(Lang.msg("parkour.edit-portal-first"));
                    return;
                }
                s.gadgets.add(new Gadget.Portal(s.nextId("portal"), s.portalFrom, new Spot(c.x() + 0.5, top, c.z() + 0.5, yaw), false));
                s.portalFrom = null;
            }
            case "시간문" -> {
                s.original.put(c, b.getBlockData().getAsString());
                s.gateCells.add(c);
            }
            case "시간문발판" -> {
                if (s.gateCells.isEmpty()) {
                    p.sendMessage(Lang.msg("parkour.edit-gate-first"));
                    return;
                }
                String block = s.original.getOrDefault(s.gateCells.getFirst(), "iron_bars");
                s.gadgets.add(new Gadget.Gate(s.nextId("gate"), List.copyOf(s.gateCells), block, new Box(c.x(), top, c.z(), c.x() + 1, top + 2, c.z() + 1),
                        s.gateDelay, s.gateOpen));
                s.gateCells.clear();
            }
            case "저중력" -> {
                if (s.lowA == null) {
                    s.lowA = c;
                    p.sendMessage(Lang.msg("parkour.edit-corner"));
                    return;
                }
                s.gadgets.add(new Gadget.LowGravity(s.nextId("low"), Box.of(s.lowA, c), 2));
                s.lowA = null;
            }
            default -> {
            }
        }
        p.sendMessage(Lang.msg("parkour.edit-done", "tool", s.tool, "where", c.toString()));
    }

    private void remove(Player p, Session s, Cell c) {
        int before = s.gadgets.size();
        s.gadgets.removeIf(g -> g.cells().contains(c) || g instanceof Gadget.Launch l && l.trigger().contains(c.x() + 0.5, l.trigger().y1(), c.z() + 0.5)
                || g instanceof Gadget.Portal q && q.trigger().contains(c.x() + 0.5, c.y() + 1.5, c.z() + 0.5));
        s.checkpoints.removeIf(k -> Math.floor(k.x()) == c.x() && Math.floor(k.z()) == c.z() && Math.abs(k.y() - c.y() - 1) < 1);
        boolean drawing = s.moverShape.remove(c) | s.gateCells.remove(c);
        p.sendMessage(Lang.msg(before != s.gadgets.size() || drawing ? "parkour.edit-removed" : "parkour.edit-nothing"));
    }

    /** Shows the session's marks: the start, the checkpoints in order, the finish, every gadget's blocks. */
    void tick(long t) {
        if (t % 10 != 0) return;
        for (Map.Entry<UUID, Session> e : sessions.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Session s = e.getValue();
            if (s.start != null) p.spawnParticle(Particle.HAPPY_VILLAGER, s.start.x(), s.start.y() + 0.3, s.start.z(), 6, 0.4, 0.1, 0.4, 0);
            for (Spot k : s.checkpoints) p.spawnParticle(Particle.END_ROD, k.x(), k.y() + 0.5, k.z(), 4, 0.3, 0.4, 0.3, 0);
            if (s.finish != null) p.spawnParticle(Particle.TOTEM_OF_UNDYING, s.finish.x(), s.finish.y() + 0.5, s.finish.z(), 4, 0.4, 0.4, 0.4, 0);
            for (Gadget g : s.gadgets) for (Cell c : g.cells()) p.spawnParticle(Particle.WAX_ON, c.x() + 0.5, c.y() + 1.05, c.z() + 0.5, 1, 0.2, 0, 0.2, 0);
            for (Cell c : s.moverShape) p.spawnParticle(Particle.WAX_OFF, c.x() + 0.5, c.y() + 1.05, c.z() + 0.5, 1, 0.2, 0, 0.2, 0);
            for (Cell c : s.gateCells) p.spawnParticle(Particle.WAX_OFF, c.x() + 0.5, c.y() + 1.05, c.z() + 0.5, 1, 0.2, 0, 0.2, 0);
        }
    }

    private Path file(String id) {
        for (ContentPack pack : game.plugin().content().packs()) {
            Path f = pack.dir().resolve("parkour").resolve(id + ".yml");
            if (Files.isRegularFile(f)) return f;
        }
        return null;
    }

    /** Checks and writes the course, turns the gadgets' blocks into light blocks, puts the course in play. */
    private void save(Player p, Session s) {
        List<String> missing = new ArrayList<>();
        if (s.start == null) missing.add("출발");
        if (s.finish == null) missing.add("도착");
        if (!missing.isEmpty()) {
            p.sendMessage(Lang.msg("parkour.edit-missing", "what", String.join(", ", missing)));
            return;
        }
        List<Course.Checkpoint> cps = new ArrayList<>();
        for (Spot k : s.checkpoints) cps.add(new Course.Checkpoint(k, CourseFile.around(k)));
        double low = s.start.y();
        for (Spot k : s.checkpoints) low = Math.min(low, k.y());
        low = Math.min(low, s.finish.y());
        double killY = s.killY != null ? s.killY : low - 6;
        Course c = new Course(s.id, s.name, "", 3, 0, 0, s.start, s.startPad, cps, CourseFile.around(s.finish), s.finish, killY, List.of(),
                List.copyOf(s.gadgets), new Blocks(), List.of(), List.of(), List.of(), 6000, 0);
        Path f = file(s.id);
        if (f == null) {
            ContentPack first = game.plugin().content().packs().isEmpty() ? null : game.plugin().content().packs().getFirst();
            if (first == null) {
                p.sendMessage(Text.mm("<red>콘텐츠 팩이 없음"));
                return;
            }
            f = first.dir().resolve("parkour").resolve(s.id + ".yml");
        }
        try {
            Files.createDirectories(f.getParent());
            YamlConfiguration y = CourseFile.write(c);
            y.options().setHeader(List.of("점프맵 코스 (관리자가 지은 코스: /관리자 점프맵 편집 " + s.id + "). README \"점프맵\""));
            y.save(new File(f.toString()));
        } catch (IOException e) {
            p.sendMessage(Text.mm("<red>저장 실패: " + e.getMessage()));
            return;
        }
        // the gadgets' blocks in the world: light (each runner is sent their own)
        World w = p.getWorld();
        for (Gadget g : c.gadgets()) for (Cell k : g.cells()) w.getBlockAt(k.x(), k.y(), k.z()).setBlockData(game.data(Parkour.LIGHT), false);
        game.reloadCourse(s.id, c);
        sessions.remove(p.getUniqueId());
        p.sendMessage(Lang.msg("parkour.edit-saved", "course", s.name, "count", cps.size(), "gadgets", c.gadgets().size(), "file", f.getFileName().toString()));
    }
}
