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
import java.util.function.Predicate;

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
     * (they are 1.21.11's, and 26.3 replaced the animation), so they go in as
     * the string /give would take, parsed by the server itself, on Spigot and
     * Paper alike. A left click aims rather than swings: no swing animation,
     * and no reach to hit anybody with, so every left click is a miss the
     * server hears.
     *
     * <p>26.3 removed {@code minecraft:swing_animation} and split it into
     * {@code minecraft:attack_animation} and {@code minecraft:interact_animation}.
     * The left click is the attack, so 26.3 is asked for
     * {@code attack_animation} with a {@code duration} of 0: there it is a
     * non-negative int, and 0 is no swing. A 1.21.11 through 26.2 server still
     * has {@code swing_animation}. Whichever the server accepts is used, and
     * if it accepts neither, the reach still goes to nothing. Each try is its
     * own string. The trigger is another string after that, so a server that
     * rejects an animation does not also drop the firing.
     */
    private static final String MARKER_REACH = "minecraft:attack_range={min_reach:0f,max_reach:0f,"
            + "min_creative_reach:0f,max_creative_reach:0f,hitbox_margin:0f}";

    /** 26.3 and newer. */
    private static final String MARKER_ATTACK_ANIMATION = "minecraft:attack_animation={type:\"none\",duration:0}";

    /** 1.21.11 through 26.2. */
    private static final String MARKER_SWING_ANIMATION = "minecraft:swing_animation={type:\"none\"}";

    /** Tried in order, newest first. The last is the reach on its own. */
    private static final List<String> MARKER_HANDS = List.of(
            MARKER_ATTACK_ANIMATION + "," + MARKER_REACH,
            MARKER_SWING_ANIMATION + "," + MARKER_REACH,
            MARKER_REACH);

    /**
     * How it fires. Right-click "eats" it for an hour with no animation and no
     * sound, which is how the server learns the trigger is held, every tick;
     * use_effects keeps the player at full speed while it is.
     */
    private static final String MARKER_TRIGGER = "minecraft:consumable={consume_seconds:3600f,animation:\"none\","
            + "sound:\"minecraft:intentionally_empty\",has_consume_particles:false},"
            + "minecraft:use_effects={can_sprint:true,speed_multiplier:1.0f,interact_vibrations:false}";

    /** The hands string this server accepted, once a marker has asked. Null when it accepted none. */
    private static String acceptedHands;
    private static boolean probedHands;
    /** Why the hands were refused, kept for the one warning. */
    private static String handsRefusal = "";

    private static boolean warnedHands;
    private static boolean warnedTrigger;

    /**
     * The hands string the server is given, then the trigger when {@code fires}.
     * {@code handsAccepted} is asked in order and the first it takes is the one
     * used; the trigger is never passed to it and never joined onto a hands
     * string, so a refused animation cannot take the firing with it.
     */
    static List<String> markerComponentPlan(boolean fires, Predicate<String> handsAccepted) {
        String hands = null;
        for (String attempt : MARKER_HANDS) {
            if (handsAccepted.test(attempt)) {
                hands = attempt;
                break;
            }
        }
        if (hands == null) return fires ? List.of(MARKER_TRIGGER) : List.of();
        return fires ? List.of(hands, MARKER_TRIGGER) : List.of(hands);
    }

    /** Said once when the animation was refused and the reach was kept. */
    static String swingWarning(String reason, boolean stillFires) {
        return "The server would not take the marker's swing component (" + reason + "). "
                + (stillFires ? "It still fires, but a left click swings instead of aiming."
                : "A left click swings instead of aiming.");
    }

    /** Said once when the reach was refused too. */
    static String handsWarning(String reason, boolean stillFires) {
        return "The server would not take the marker's hands components (" + reason + "). "
                + (stillFires ? "It still fires, but a left click swings and can hit somebody."
                : "A left click swings and can hit somebody.");
    }

    /** Said once when the trigger was refused. */
    static String triggerWarning(String reason) {
        return "The server would not take the marker's trigger (" + reason + "). The marker will not fire.";
    }

    /**
     * {@code item} with the marker's components, through the server's own item
     * parser. Hands are whichever attempt the server accepts; the trigger, when
     * {@code fires}, is parsed on its own afterwards. A refusal is said once,
     * and only for what was actually lost.
     */
    static ItemStack withComponents(ItemStack item, boolean fires) {
        ItemStack out = applyHands(item);
        if (!fires) return out;
        try {
            ItemStack triggered = parseComponents(out, MARKER_TRIGGER);
            warnHandsIfNeeded(true);
            return triggered;
        } catch (IllegalArgumentException e) {
            warnHandsIfNeeded(false);
            warnTrigger(e);
            return out;
        }
    }

    private static ItemStack applyHands(ItemStack item) {
        if (probedHands && acceptedHands != null) {
            try {
                return parseComponents(item, acceptedHands);
            } catch (IllegalArgumentException ignored) {
                // Accepted once, refused now: ask again, and still keep the trigger.
                probedHands = false;
                acceptedHands = null;
            }
        }
        if (probedHands) return item;
        StringBuilder why = new StringBuilder();
        ItemStack[] accepted = {null};
        List<String> found = markerComponentPlan(false, extra -> {
            try {
                accepted[0] = parseComponents(item, extra);
                return true;
            } catch (IllegalArgumentException e) {
                if (!why.isEmpty()) why.append("; ");
                why.append(e.getMessage());
                return false;
            }
        });
        probedHands = true;
        acceptedHands = found.isEmpty() ? null : found.get(0);
        handsRefusal = why.toString();
        return accepted[0] == null ? item : accepted[0];
    }

    private static void warnHandsIfNeeded(boolean stillFires) {
        if (warnedHands) return;
        boolean none = acceptedHands == null;
        if (!none && !MARKER_REACH.equals(acceptedHands)) return;
        warnedHands = true;
        String message = none ? handsWarning(handsRefusal, stillFires) : swingWarning(handsRefusal, stillFires);
        Bukkit.getLogger().warning("[RPEPaintball] " + message);
    }

    private static void warnTrigger(IllegalArgumentException e) {
        if (warnedTrigger) return;
        warnedTrigger = true;
        Bukkit.getLogger().warning("[RPEPaintball] " + triggerWarning(e.getMessage()));
    }

    /** {@code item} with {@code extra} components added. A refusal is thrown, so the caller can try another string. */
    private static ItemStack parseComponents(ItemStack item, String extra) {
        ItemMeta meta = item.getItemMeta();
        String own = meta == null ? "[]" : meta.getAsComponentString();
        String inner = own.length() >= 2 ? own.substring(1, own.length() - 1) : "";
        String spec = "minecraft:" + item.getType().name().toLowerCase(java.util.Locale.ROOT) + "[" + (inner.isEmpty() ? extra : inner + "," + extra) + "]";
        ItemStack out = Bukkit.getItemFactory().createItemStack(spec);
        out.setAmount(item.getAmount());
        return out;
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
        return withComponents(item, fires);
    }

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
        worn.setEquipSound(Sound.INTENTIONALLY_EMPTY);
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
