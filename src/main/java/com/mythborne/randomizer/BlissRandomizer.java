package com.mythborne.randomizer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;

/**
 * Bliss Randomizer
 * - Looks like a prismarine shard (with an enchant glint so it stands out).
 * - Right-click: consumes one and gives the player a random Bliss gem by
 *   running BlissSMP's own /random <player> command from the console.
 *
 * Setup:
 *   1) plugin.yml:            softdepend: [BlissSMP]
 *   2) onEnable():            getServer().getPluginManager().registerEvents(new BlissRandomizer(this), this);
 *   3) Give it to players:    BlissRandomizer.create(this, 1)   (hook into your existing give command)
 *
 * Optional config.yml (defaults shown):
 *   bliss-randomizer:
 *     command: "blisssmp:random %player%"
 */
public final class BlissRandomizer implements Listener {

    private static final String DEFAULT_COMMAND = "blisssmp:random %player%";
    private static final long COOLDOWN_MS = 750L;

    private final Plugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public BlissRandomizer(Plugin plugin) {
        this.plugin = plugin;
        this.key = keyFor(plugin);
    }

    private static NamespacedKey keyFor(Plugin plugin) {
        return new NamespacedKey(plugin, "bliss_randomizer");
    }

    /** Builds the Bliss Randomizer item. */
    public static ItemStack create(Plugin plugin, int amount) {
        ItemStack item = new ItemStack(Material.PRISMARINE_SHARD, Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();

        meta.displayName(Component.text("Bliss Randomizer", NamedTextColor.AQUA)
                .decoration(TextDecoration.BOLD, true)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Right-click to receive a", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("random Bliss gem.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(keyFor(plugin), PersistentDataType.BYTE, (byte) 1);

        item.setItemMeta(meta);
        return item;
    }

    public boolean isRandomizer(ItemStack item) {
        if (item == null || item.getType() != Material.PRISMARINE_SHARD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return; // avoid the off-hand double fire

        Player player = event.getPlayer();
        ItemStack held = event.getItem();
        if (!isRandomizer(held)) return;

        event.setCancelled(true);

        // Small cooldown so spam-clicking can't eat several in one tick burst
        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < COOLDOWN_MS) return;
        lastUse.put(player.getUniqueId(), now);

        if (!Bukkit.getPluginManager().isPluginEnabled("BlissSMP")) {
            player.sendMessage(Component.text("BlissSMP isn't running, so the Randomizer can't work.", NamedTextColor.RED));
            return;
        }

        // Take one item first, refund it if the Bliss command doesn't run
        held.setAmount(held.getAmount() - 1);

        FileConfiguration cfg = plugin.getConfig();
        String template = cfg.getString("bliss-randomizer.command", DEFAULT_COMMAND);
        String command = template.replace("%player%", player.getName());

        boolean ran;
        try {
            ran = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        } catch (Exception ex) {
            plugin.getLogger().warning("Bliss Randomizer command failed: " + ex.getMessage());
            ran = false;
        }

        if (!ran) {
            // Give the item back
            ItemStack refund = create(plugin, 1);
            player.getInventory().addItem(refund).values()
                    .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
            player.sendMessage(Component.text("The Randomizer fizzled out. Tell an admin.", NamedTextColor.RED));
            return;
        }

        player.sendMessage(Component.text("The Bliss Randomizer shatters and a new gem takes hold!", NamedTextColor.AQUA));
    }
}
