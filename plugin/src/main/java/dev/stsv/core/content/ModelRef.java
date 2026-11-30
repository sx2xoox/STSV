package dev.stsv.core.content;

/**
 * Where an item's look comes from.
 *  - BBMODEL: models/&lt;name&gt;.bbmodel in the content pack
 *  - TEXTURE: textures/&lt;name&gt;.png in the content pack (flat 2D item)
 *  - RAW:     an existing item model definition id, e.g. "minecraft:diamond" or "stsv:custom/thing"
 *
 * icon: for a BBMODEL, textures/&lt;icon&gt;.png in the content pack shown as a flat 2D item in inventories and
 * menus (the "gui" display context) while hands, the ground and placed furniture show the 3D model; null = the
 * model everywhere.
 *
 * tint: how the model's tinted faces (tintindex) get their colour, or null for none. "dye" (item yml tint: dye):
 * tintindex 0 is the item's dyed_color, tintindex 1 and 2 its custom_model_data colors[0] and [1] (white when the item
 * carries none); used by the ability battle's effect sprites, one model in every ability's colours.
 */
public record ModelRef(Kind kind, String value, boolean handheld, String icon, String tint) {

    public enum Kind { BBMODEL, TEXTURE, RAW }

    public ModelRef(Kind kind, String value, boolean handheld) {
        this(kind, value, handheld, null, null);
    }

    public ModelRef(Kind kind, String value, boolean handheld, String icon) {
        this(kind, value, handheld, icon, null);
    }

    public ModelRef tinted(String tint) {
        return new ModelRef(kind, value, handheld, icon, tint);
    }

    /** Path of the generated block/item model inside the namespace (models/item/...). */
    public String modelPath() {
        return "item/" + value;
    }
}
