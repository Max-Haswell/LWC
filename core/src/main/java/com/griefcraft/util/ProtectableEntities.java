package com.griefcraft.util;

import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import java.util.Locale;

/**
 * Decides which entities LWC can protect, and how they are named.
 * <p/>
 * LWC has always protected blocks. Item frames and paintings can be broken and
 * their contents taken, and a chest inside a minecart can be emptied, without
 * touching any block - so none of the existing block checks saw them (#392,
 * #691, #882, #813).
 * <p/>
 * The set is deliberately small and explicit. Protecting everything that
 * carries an inventory would also cover horses, donkeys and storage from mods,
 * whose contents have their own rules; those are not LWC's business yet. The
 * three kinds below are the ones actually asked for, and each has a clear
 * owner once protected.
 */
public final class ProtectableEntities {

    private ProtectableEntities() {
    }

    /**
     * Can this entity be protected at all?
     *
     * @param entity the entity
     * @return TRUE if LWC may create a protection for it
     */
    public static boolean isProtectable(Entity entity) {
        if (entity == null || entity instanceof Player) {
            return false;
        }

        // frames, including the 1.8 variants which are all ItemFrame
        if (entity instanceof ItemFrame) {
            return true;
        }

        if (entity instanceof Painting) {
            return true;
        }

        // Only carts a player can take something out of: storage and hopper
        // carts implement InventoryHolder, a plain rideable cart does not.
        if (entity instanceof Minecart) {
            return isStorageCart(entity);
        }

        return false;
    }

    /**
     * Is this a cart that can hold items?
     *
     * @param entity the entity
     * @return TRUE if a player could take something out of it
     */
    public static boolean isStorageCart(Entity entity) {
        // The 1.7.10 API has no "is this a storage cart" method, but a cart that
        // holds items is an InventoryHolder and a rideable one is not.
        return entity instanceof Minecart && entity instanceof InventoryHolder;
    }

    /**
     * Is protecting this kind of entity switched on for this server?
     * <p/>
     * Defaults to TRUE for all three supported kinds: an admin who upgrades
     * keeps the previous behaviour for blocks and gains the entity commands, and
     * the commands do nothing until a player uses them.
     *
     * @param lwc    the plugin
     * @param entity the entity
     * @return TRUE if a protection may be created
     */
    public static boolean isEnabled(com.griefcraft.lwc.LWC lwc, Entity entity) {
        String key = configurationKey(entity);

        if (key == null || lwc == null || lwc.getConfiguration() == null) {
            return false;
        }

        return lwc.getConfiguration().getBoolean("protections.entityBlocks." + key, true);
    }

    /**
     * Human readable kind of an entity, for messages
     *
     * @param entity the entity
     * @return "item frame", "painting", "minecart" or the entity type name
     */
    public static String describe(Entity entity) {
        if (entity == null) {
            return "entity";
        }

        if (entity instanceof ItemFrame) {
            return "item frame";
        }

        if (entity instanceof Painting) {
            return "painting";
        }

        if (entity instanceof Minecart) {
            return "minecart";
        }

        return entity.getType() == null ? "entity" : entity.getType().toString().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /**
     * Location-independent name of an entity for configuration lookups.
     * <p/>
     * Entity protections are switched on per kind in core.yml, e.g.
     * <code>protections.entityBlocks.itemframe: true</code>. This returns the
     * key that is looked up.
     *
     * @param entity the entity
     * @return configuration key, or null
     */
    public static String configurationKey(Entity entity) {
        if (entity instanceof ItemFrame) {
            return "itemframe";
        }

        if (entity instanceof Painting) {
            return "painting";
        }

        if (entity instanceof Minecart) {
            return "minecart";
        }

        return null;
    }

}
