package dev.stsv.core.minigame.ability;

import dev.stsv.core.minigame.ability.kit.AbilitySpec;
import dev.stsv.core.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.UseCooldown;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * The one item a fighter holds: their ability's weapon (its own model, stsv:&lt;weapon.model&gt;). Left click attacks
 * with it (a swing with its damage, speed and reach, or a bolt for a staff), right click is the active (the vanilla use
 * never happens: it is paper underneath), F the ultimate. Its cooldown overlay is the active's cooldown (the item's
 * use-cooldown group {@link #COOLDOWN}). The lore is the ability's, from its file.
 */
public final class Weapons {

    public static final NamespacedKey ITEM = new NamespacedKey("stsv", "ability_item");
    public static final Key COOLDOWN = Key.key("stsv", "ability_active");
    private static final NamespacedKey DAMAGE = new NamespacedKey("stsv", "ability_weapon_damage");
    private static final NamespacedKey SPEED = new NamespacedKey("stsv", "ability_weapon_speed");
    private static final NamespacedKey REACH = new NamespacedKey("stsv", "ability_weapon_reach");

    private Weapons() {}

    /** The base values of a player the item's modifiers are added to. */
    static final double BASE_DAMAGE = 1, BASE_SPEED = 4, BASE_REACH = 3;

    @SuppressWarnings("UnstableApiUsage")
    public static ItemStack weapon(AbilitySpec spec, boolean prep) {
        AbilitySpec.Weapon w = spec.weapon();
        ItemStack it = new ItemStack(Material.PAPER);
        it.editMeta(m -> {
            m.setItemModel(BattleArt.weaponModel(w.model()));
            m.itemName(Text.mm("<" + spec.color() + "><b>" + w.name() + "</b> <gray>· " + spec.name()));
            List<Component> lore = new ArrayList<>();
            for (String line : spec.lore()) lore.add(Text.mm(line).decoration(TextDecoration.ITALIC, false));
            if (prep) {
                lore.add(Component.empty());
                lore.add(Text.mm("<yellow>웅크리고 우클릭: 능력 다시 뽑기").decoration(TextDecoration.ITALIC, false));
            }
            m.lore(lore);
            m.setMaxStackSize(1);
            boolean melee = w.attack() == AbilitySpec.Attack.MELEE;
            m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(DAMAGE, melee ? w.damage() - BASE_DAMAGE : -BASE_DAMAGE + 0.01,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(SPEED, melee ? w.speed() - BASE_SPEED : 16,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            if (melee && Math.abs(w.reach() - BASE_REACH) > 0.01)
                m.addAttributeModifier(Attribute.ENTITY_INTERACTION_RANGE, new AttributeModifier(REACH, w.reach() - BASE_REACH,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "weapon:" + spec.id());
        });
        it.setData(DataComponentTypes.USE_COOLDOWN, UseCooldown.useCooldown(0.05f).cooldownGroup(COOLDOWN).build());
        return it;
    }

    /** What a battle item is ("weapon:pyro", "leave", ...), or null. */
    public static String kind(ItemStack it) {
        return it == null || !it.hasItemMeta() ? null : it.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
    }

    public static boolean isWeapon(ItemStack it) {
        String k = kind(it);
        return k != null && k.startsWith("weapon:");
    }

    /** A plain tool of the practice yard (바꾸기, 쿨타임, 궁극기, 나가기). */
    public static ItemStack tool(Material m, String name, String lore, String kind) {
        ItemStack it = new ItemStack(m);
        it.editMeta(x -> {
            x.itemName(Text.mm(name));
            if (lore != null) x.lore(List.of(Text.mm(lore).decoration(TextDecoration.ITALIC, false)));
            x.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, kind);
        });
        return it;
    }

    /** An ability's icon as an item (the practice yard's picker). */
    public static ItemStack icon(AbilitySpec spec) {
        ItemStack it = new ItemStack(Material.PAPER);
        it.editMeta(m -> {
            m.setItemModel(BattleArt.iconModel(spec.id()));
            m.itemName(Text.mm("<" + spec.color() + "><b>" + spec.name()));
            List<Component> lore = new ArrayList<>();
            for (String line : spec.lore()) lore.add(Text.mm(line).decoration(TextDecoration.ITALIC, false));
            m.lore(lore);
            m.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, "pick:" + spec.id());
        });
        return it;
    }
}
