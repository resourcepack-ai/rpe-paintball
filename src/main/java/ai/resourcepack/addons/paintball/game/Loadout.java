package ai.resourcepack.addons.paintball.game;

import ai.resourcepack.addons.paintball.content.Content;
import ai.resourcepack.addons.paintball.config.Messages;
import ai.resourcepack.addons.paintball.team.Paint;
import ai.resourcepack.addons.paintball.team.Skin;
import ai.resourcepack.addons.paintball.team.Team;
import ai.resourcepack.addons.paintball.text.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** What a player carries: in a match, and in the lobby. */
public final class Loadout {
    private Loadout() {
    }

    /** Marks a lobby item with what clicking it does. */
    public static NamespacedKey LOBBY_KEY;

    public static void init(org.bukkit.plugin.Plugin plugin) {
        LOBBY_KEY = new NamespacedKey(plugin, "lobby");
    }


    /** The grenade's cooldown group: its recharge greys out the grenade and nothing else (the marker is paper too). */
    public static final NamespacedKey GRENADE_COOLDOWN = new NamespacedKey("paintball", "grenade");

    /**
     * How a marker is held, as item components. Bukkit has no API for these
     * (they are 1.21.11's), so they go in as the string /give would take,
     * parsed by the server itself, on Spigot and Paper alike. A left click aims
     * rather than swings: no swing animation, and no reach to hit anybody with,
     * so every left click is a miss the server hears. Minecraft 26.1 split
     * swing_animation into attack_animation and interact_animation, so each
     * spelling is tried in turn: the first the server takes is used.
     */
    private static final String MARKER_REACH =
            "minecraft:attack_range={min_reach:0f,max_reach:0f,min_creative_reach:0f,max_creative_reach:0f,hitbox_margin:0f}";
    private static final String[] MARKER_HANDS = {
            "minecraft:attack_animation={type:\"none\"}," + MARKER_REACH,
            "minecraft:swing_animation={type:\"none\"}," + MARKER_REACH,
    };

    /**
     * How it fires. Right-click "eats" it for an hour with no animation and no
     * sound, which is how the server learns the trigger is held, every tick;
     * use_effects keeps the player at full speed while it is. The silent sound
     * is the registered minecraft:intentionally_empty up to 26.3; 26.4 removed
     * that sound event, and there it is named inline, which plays nothing.
     */
    private static final String MARKER_USE = "minecraft:use_effects={can_sprint:true,speed_multiplier:1.0f,interact_vibrations:false}";
    private static final String[] MARKER_TRIGGER = {
            "minecraft:consumable={consume_seconds:3600f,animation:\"none\",sound:\"minecraft:intentionally_empty\",has_consume_particles:false}," + MARKER_USE,
            "minecraft:consumable={consume_seconds:3600f,animation:\"none\",sound:{sound_id:\"minecraft:intentionally_empty\"},has_consume_particles:false}," + MARKER_USE,
    };
    /** Which spellings of MARKER_HANDS and MARKER_TRIGGER this server took, once found. */
    private static int handsSpelling = -1, triggerSpelling = -1;

    private static boolean warnedComponents;

    /**
     * {@code item} with {@code extra} components added, through the server's
     * own item parser: the item's components as a string, and these after them.
     * An item the parser refuses comes back unchanged, said once in the log,
     * because a marker without them still fires, only with a swing.
     */
    /** The item with these components added, or null when the server will not parse them. */
    private static ItemStack tryComponents(ItemStack item, String extra) {
        ItemMeta meta = item.getItemMeta();
        String own = meta == null ? "[]" : meta.getAsComponentString();
        String inner = own.length() >= 2 ? own.substring(1, own.length() - 1) : "";
        String spec = "minecraft:" + item.getType().name().toLowerCase(java.util.Locale.ROOT) + "[" + (inner.isEmpty() ? extra : inner + "," + extra) + "]";
        try {
            ItemStack out = Bukkit.getItemFactory().createItemStack(spec);
            out.setAmount(item.getAmount());
            return out;
        } catch (IllegalArgumentException e) {
            lastComponentError = e.getMessage();
            return null;
        }
    }

    private static String lastComponentError;

    /**
     * The marker's components, in the first spelling this server takes. Each
     * part is found once, on its own, so a later item does not try them all.
     */
    private static ItemStack withMarkerComponents(ItemStack item, boolean fires) {
        if (handsSpelling < 0) handsSpelling = firstTaken(item, MARKER_HANDS);
        if (fires && triggerSpelling < 0) triggerSpelling = firstTaken(item, MARKER_TRIGGER);
        if (handsSpelling >= MARKER_HANDS.length || (fires && triggerSpelling >= MARKER_TRIGGER.length)) {
            if (!warnedComponents) {
                warnedComponents = true;
                Bukkit.getLogger().warning("[RPEPaintball] The server would not take the marker's components ("
                        + lastComponentError + "). It still fires, but a left click swings instead of aiming.");
            }
        }
        StringBuilder extra = new StringBuilder();
        if (handsSpelling < MARKER_HANDS.length) extra.append(MARKER_HANDS[handsSpelling]);
        if (fires && triggerSpelling < MARKER_TRIGGER.length) {
            if (extra.length() > 0) extra.append(',');
            extra.append(MARKER_TRIGGER[triggerSpelling]);
        }
        if (extra.length() == 0) return item;
        ItemStack out = tryComponents(item, extra.toString());
        return out != null ? out : item;
    }

    /** The index of the first spelling the server parses, or the list's length when none. */
    private static int firstTaken(ItemStack item, String[] spellings) {
        for (int i = 0; i < spellings.length; i++) {
            if (tryComponents(item, spellings[i]) != null) return i;
        }
        return spellings.length;
    }

    public static boolean isMarker(Content content, ItemStack stack) {
        String id = content.idOf(stack);
        return id != null && id.startsWith("marker_");
    }

    /** Whether a marker is the aimed twin. */
    public static boolean isAimed(Content content, ItemStack stack) {
        String id = content.idOf(stack);
        return id != null && id.startsWith("marker_") && id.endsWith("_aim");
    }

    public static boolean isMine(Content content, ItemStack stack) {
        String id = content.idOf(stack);
        return id != null && id.startsWith("mine_");
    }

    public static boolean isGrenade(Content content, ItemStack stack) {
        String id = content.idOf(stack);
        return id != null && id.startsWith("grenade_");
    }

    /** A marker in a skin, from the hip. */
    public static ItemStack marker(Content content, Skin skin) {
        return marker(content, skin, false);
    }

    /**
     * The marker, hip or aimed. Both are PAPER, so swapping one for the other in
     * the hand does not stop a held trigger: the game only drops an item in use
     * when the item itself changes, and its components are not the item.
     */
    public static ItemStack marker(Content content, Skin skin, boolean aimed) {
        return marker(content, skin, aimed, true);
    }

    /** The marker; {@code fires} false for the lobby's, which is only to look at. */
    static ItemStack marker(Content content, Skin skin, boolean aimed, boolean fires) {
        // The name and the lore are the item's own (items/markers.yml); what is
        // added here is how it behaves.
        ItemStack item = content.item(aimed ? skin.aimedItem() : skin.item());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setMaxStackSize(1);
            item.setItemMeta(meta);
        }
        return withMarkerComponents(item, fires);
    }

    /** {@code minecraft:intentionally_empty}, or null on 26.4+, which has none. */
    private static final Sound SILENT = org.bukkit.Registry.SOUNDS.get(org.bukkit.NamespacedKey.minecraft("intentionally_empty"));

    static ItemStack mask(Content content, Paint paint) {
        ItemStack item = content.item("mask_" + paint.id());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        // Worn on the head: the model is drawn there, and the goggles' frame is
        // drawn round the wearer's own view, like a carved pumpkin's.
        EquippableComponent worn = meta.getEquippable();
        worn.setSlot(EquipmentSlot.HEAD);
        worn.setCameraOverlay(new NamespacedKey("paintball", "misc/mask_overlay"));
        worn.setSwappable(false);
        worn.setDispensable(false);
        worn.setDamageOnHurt(false);
        // Silent where the game still has its empty sound. 26.4 removed it, and
        // naming the constant there throws, so it is looked up, not named.
        if (SILENT != null) worn.setEquipSound(SILENT);
        meta.setEquippable(worn);
        item.setItemMeta(meta);
        return item;
    }

    static ItemStack armour(Material material, Paint paint) {
        ItemStack item = new ItemStack(material);
        if (item.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(paint.bukkitColor());
            meta.setUnbreakable(true);
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    static ItemStack grenade(Content content, Paint paint, int cooldownTicks) {
        ItemStack item = content.item("grenade_" + paint.id());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.setMaxStackSize(1);
        UseCooldownComponent cooldown = meta.getUseCooldown();
        cooldown.setCooldownSeconds(Math.max(0.05f, cooldownTicks / 20f));
        cooldown.setCooldownGroup(GRENADE_COOLDOWN);
        meta.setUseCooldown(cooldown);
        item.setItemMeta(meta);
        return item;
    }

    /** The mines a player has still to set, as one stack. */
    static ItemStack mine(Content content, Paint paint, int left) {
        ItemStack item = content.item("mine_" + paint.id());
        item.setAmount(Math.max(1, Math.min(99, left)));
        return item;
    }

    /** Dresses a player for the match: marker in hand, grenade beside it, any mines left, mask and suit in their paint. */
    static void equip(Content content, ai.resourcepack.addons.paintball.config.Settings s, Player p, GamePlayer gp, Skin skin) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setItem(0, marker(content, skin));
        inv.setItem(1, grenade(content, gp.paint, s.grenadeCooldownTicks));
        if (gp.minesLeft > 0) inv.setItem(2, mine(content, gp.paint, gp.minesLeft));
        inv.setHelmet(mask(content, gp.paint));
        inv.setChestplate(armour(Material.LEATHER_CHESTPLATE, gp.paint));
        inv.setLeggings(armour(Material.LEATHER_LEGGINGS, gp.paint));
        inv.setBoots(armour(Material.LEATHER_BOOTS, gp.paint));
        inv.setHeldItemSlot(0);
    }


    // ---- the lobby -----------------------------------------------------------------

    public static final String LEAVE = "leave";
    public static final String SCOREBOARD = "scoreboard";
    public static final String PICK_RED = "pick_red";
    public static final String PICK_BLUE = "pick_blue";
    public static final String COLOUR = "colour";
    public static final String PRACTICE = "practice";
    public static final String PRACTICE_LEAVE = "practice_leave";

    /**
     * In the lobby: the marker, the way down to practise when {@code practice},
     * a side to pick (lit while picked; again for neither) when the next match
     * has teams, the last scoreboard, and the way out. With {@code colours}
     * the marker is the colour picker, in the colour chosen ({@code colour},
     * null for none yet) and carrying that colour's marker ({@code skin}); a
     * right-click moves it on.
     */
    static void lobby(Content content, Messages messages, Player p, Team pick, boolean teams,
                      boolean colours, Paint colour, Skin skin, boolean practice) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        if (colours) {
            ItemStack picker = marker(content, skin, false, false);
            ItemMeta meta = picker.getItemMeta();
            if (meta != null) {
                String hex = colour == null ? "#E8EAED" : colour.color().asHexString();
                String name = colour == null ? messages.plain("colour-any") : messages.name(colour);
                // The marker's own name would win over the item name.
                meta.setDisplayName(null);
                meta.setItemName(Text.legacy(messages.component("item-colour", "colour", hex, "name", name)));
                meta.setLore(List.of(Text.legacy(messages.component("item-colour-lore")), "", Text.legacy(messages.component("item-use"))));
                meta.getPersistentDataContainer().set(LOBBY_KEY, PersistentDataType.STRING, COLOUR);
                picker.setItemMeta(meta);
            }
            inv.setItem(0, picker);
        } else {
            inv.setItem(0, marker(content, Skin.EMBER, false, false));
        }
        if (practice) inv.setItem(1, lobbyItem(new ItemStack(Material.TARGET), PRACTICE, messages, "item-practice"));
        if (teams) {
            inv.setItem(3, picked(lobbyItem(new ItemStack(Material.RED_CONCRETE), PICK_RED, messages, "item-team-red"), pick == Team.RED));
            inv.setItem(5, picked(lobbyItem(new ItemStack(Material.BLUE_CONCRETE), PICK_BLUE, messages, "item-team-blue"), pick == Team.BLUE));
        }
        inv.setItem(7, lobbyItem(new ItemStack(Material.GOLD_INGOT), SCOREBOARD, messages, "item-scoreboard"));
        inv.setItem(8, lobbyItem(new ItemStack(Material.BARRIER), LEAVE, messages, "item-leave"));
        inv.setHeldItemSlot(0);
    }

    /** While practising, in the last slot: back up to the lobby. */
    static ItemStack practiceExit(Messages messages) {
        return lobbyItem(new ItemStack(Material.FEATHER), PRACTICE_LEAVE, messages, "item-practice-leave");
    }

    private static ItemStack lobbyItem(ItemStack item, String action, Messages messages, String key) {
        ItemMeta meta = item.getItemMeta();
        meta.setItemName(Text.legacy(messages.component(key)));
        meta.setLore(List.of(Text.legacy(messages.component(key + "-lore")), "", Text.legacy(messages.component("item-use"))));
        meta.getPersistentDataContainer().set(LOBBY_KEY, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack picked(ItemStack item, boolean on) {
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(on);
        item.setItemMeta(meta);
        return item;
    }

    public static String lobbyAction(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(LOBBY_KEY, PersistentDataType.STRING);
    }
}
