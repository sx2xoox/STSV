package dev.stsv.core.minigame.ability.kit.stage;

import dev.stsv.core.minigame.ability.kit.Vfx.V;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The world a match's {@link StagePlayer} draws into: display entities, never saved, full bright, without shadow, seen
 * within the limits' view range, tagged {@value #TAG}. Item displays use the display context NONE: a model is shown
 * exactly as modelled (16 units a block, its pivot 8, 8, 8 on the pose's centre), whatever views the model defines. Every one is also handed to the match (tracked for its owner
 * with a hard lifetime), so even a display the player lost track of cannot outlive its owner or the match.
 */
public final class StageWorld implements Surface {

    /** Scoreboard tag of every stage display. */
    public static final String TAG = "stsv_stage_fx";
    private static final Display.Brightness BRIGHT = new Display.Brightness(15, 15);

    private final World world;
    private final float viewRange;
    private final BiConsumer<UUID, Entity> track;
    private final Set<Display> all = new LinkedHashSet<>();
    private final Map<String, ItemStack> stacks = new HashMap<>();

    /** track: called with each new display and its owner (the match removes it with the owner). */
    public StageWorld(World world, float viewRange, BiConsumer<UUID, Entity> track) {
        this.world = world;
        this.viewRange = viewRange;
        this.track = track;
    }

    /**
     * The pack's item model of a sprite's id. Items declared in the content (the tintable sprites, the weapons, the
     * icons, the two flat decals) are "stsv:&lt;id&gt;"; a bare 3D model of content/stsv/models (the anvil, the mask, the rift
     * ...) only has the definition every model gets, "stsv:model/&lt;id&gt;" (PackBuilder.convertModels).
     */
    static String key(String model) {
        if (model.startsWith("model/") || model.startsWith("ability_fx_sp_") || model.startsWith("ability_weapon_")
                || model.startsWith("ability_icon_") || model.equals("ability_fx_warn") || model.equals("ability_fx_clock")) return model;
        return "model/" + model;
    }

    /** The item that shows model in tint: any dyeable item, its model and three colours set (see ability_sprites.py). */
    private ItemStack stack(String model, Tint tint) {
        return stacks.computeIfAbsent(model + "|" + tint.core() + "|" + tint.body() + "|" + tint.edge(), k -> {
            ItemStack it = new ItemStack(Material.LEATHER_HORSE_ARMOR);
            it.editMeta(LeatherArmorMeta.class, m -> {
                m.setItemModel(new NamespacedKey("stsv", key(model)));
                m.setColor(Color.fromRGB(tint.body() & 0xFFFFFF));
                CustomModelDataComponent c = m.getCustomModelDataComponent();
                c.setColors(List.of(Color.fromRGB(tint.core() & 0xFFFFFF), Color.fromRGB(tint.edge() & 0xFFFFFF)));
                m.setCustomModelDataComponent(c);
            });
            return it;
        }).clone();
    }

    private static Transformation transformation(Xf xf) {
        return new Transformation(xf.translation(), xf.rotation(), xf.scale(), new Quaternionf());
    }

    @Override
    public Object spawn(UUID owner, Sprite s, V pos, Xf xf, int life) {
        Location at = new Location(world, pos.x(), pos.y(), pos.z(), 0, 0);
        Class<? extends Display> type = switch (s.kind()) {
            case BLOCK -> BlockDisplay.class;
            case ITEM -> ItemDisplay.class;
            case TEXT -> TextDisplay.class;
        };
        Display d = world.spawn(at, type, e -> {
            e.setPersistent(false);
            e.addScoreboardTag(TAG);
            e.setBrightness(BRIGHT);
            e.setShadowRadius(0);
            e.setShadowStrength(0);
            e.setViewRange(viewRange);
            e.setTeleportDuration(1);
            e.setBillboard(switch (s.facing()) {
                case FIXED -> Display.Billboard.FIXED;
                case CAMERA -> Display.Billboard.CENTER;
                case UPRIGHT -> Display.Billboard.VERTICAL;
            });
            e.setTransformation(transformation(xf));
            switch (e) {
                case BlockDisplay b -> b.setBlock(s.block().createBlockData());
                case ItemDisplay i -> {
                    i.setItemStack(stack(s.model(), s.tint()));
                    i.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                }
                case TextDisplay t -> {
                    t.text(Component.text(s.text(), TextColor.color(s.tint().body() & 0xFFFFFF)));
                    t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    t.setShadowed(false);
                    t.setSeeThrough(false);
                }
                default -> { }
            }
        });
        all.add(d);
        track.accept(owner, d);
        return d;
    }

    @Override
    public void transform(Object handle, Xf xf, int ticks) {
        Display d = (Display) handle;
        if (!d.isValid()) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(Math.max(1, ticks));
        d.setTransformation(transformation(xf));
    }

    @Override
    public void move(Object handle, V pos, int ticks) {
        Display d = (Display) handle;
        if (!d.isValid()) return;
        d.setTeleportDuration(Math.clamp(ticks, 1, 59));
        d.teleport(new Location(world, pos.x(), pos.y(), pos.z(), 0, 0));
    }

    @Override
    public void look(Object handle, Sprite s, String model, Tint tint) {
        if (handle instanceof ItemDisplay i && i.isValid()) i.setItemStack(stack(model, tint));
        else if (handle instanceof TextDisplay t && t.isValid()) t.text(Component.text(s.text(), TextColor.color(tint.body() & 0xFFFFFF)));
    }

    @Override
    public void remove(Object handle) {
        Display d = (Display) handle;
        all.remove(d);
        if (d.isValid()) d.remove();
    }

    /** Removes every display this world still holds (the match is over, the plugin stops). */
    public void clear() {
        for (Display d : all) if (d.isValid()) d.remove();
        all.clear();
    }

    /** Displays showing (tests, the admin's status line). */
    public int size() {
        all.removeIf(d -> !d.isValid());
        return all.size();
    }
}
