package com.bliss.mythics;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class BlissMythicsPlugin extends JavaPlugin implements Listener {

    private NamespacedKey gemKey;
    private NamespacedKey weaponKey;

    private final Map<UUID, Integer> playerEnergy = new HashMap<>();
    private final Map<String, Long> abilityCooldowns = new HashMap<>();
    private final Map<UUID, Long> auratusAegis = new HashMap<>();
    private final Map<UUID, UUID> bloodLinks = new HashMap<>();
    private final Map<UUID, Long> gemDisabledUntil = new HashMap<>();

    private static final String PRISMATIC_ID = "PRISMATIC_EDGE";
    private final Map<UUID, Long> pillarCooldown = new HashMap<>();
    private final Map<UUID, Long> parryWindow = new HashMap<>();
    private final Map<UUID, Long> parryCooldown = new HashMap<>();
    private final Map<UUID, Long> dashCooldown = new HashMap<>();

    public enum GemType {
        STRENGTH("Strength Gem", TextColor.color(0xD92626), Material.REDSTONE, false,
                "Passive: Strength I", "Right-Click: Frailer (Withering Aura)", "Shift+Right: Charged Crit Strike"),
        SPEED("Speed Gem", TextColor.color(0xFFE033), Material.GLOWSTONE_DUST, false,
                "Passive: Speed I", "Right-Click: Thunder Step (Teleport)", "Shift+Right: Speed Storm (Speed III + Lightning)"),
        LIFE("Life Gem", TextColor.color(0xFF66B2), Material.APPLE, false,
                "Passive: +2 Max Hearts", "Right-Click: Heart Drainer (Steal 4 HP)", "Shift+Right: Circle of Life (Heal Zone)"),
        PUFF("Puff Gem", TextColor.color(0xE6F7FF), Material.FEATHER, false,
                "Passive: No Fall Damage", "Right-Click: Wind Dash (Damage on pass)", "Shift+Right: Breezy Bash (Launch & Slam)"),
        FIRE("Fire Gem", TextColor.color(0xFF6A00), Material.BLAZE_POWDER, false,
                "Passive: Fire Resistance", "Right-Click: Explosive Fireball", "Shift+Right: Cosy Campfire (Regen IV)"),
        FLUX("Flux Gem", TextColor.color(0x33CCFF), Material.PRISMARINE_CRYSTALS, false,
                "Passive: Conduit Grace", "Right-Click: Electric Wave (Chain Zap)", "Shift+Right: Kinetic Push & Flashbang"),
        ASTRA("Astra Gem", TextColor.color(0x9933FF), Material.ENDER_EYE, false,
                "Passive: Night Vision", "Right-Click: Phantom Daggers (Disable Gem)", "Shift+Right: Dimensional Drift (Invis + Speed)"),
        WEALTH("Wealth Gem", TextColor.color(0x33CC33), Material.EMERALD, false,
                "Passive: Luck II & Hero of Village", "Right-Click: Midas Touch (Golden Hearts)", "Shift+Right: Fortune Aura (Auto-Repair)"),

        GOLD("Mythic Gold Gem", TextColor.color(0xFFD700), Material.GOLD_INGOT, true,
                "MYTHIC: Drops on Death", "Passive: Absorption & Resistance", "Right-Click: Gilded Shockwave", "Shift+Right: Royal Decree (Buff & Cleanse)"),
        HERETIC("Mythic Heretic Gem", TextColor.color(0x800020), Material.NETHER_WART, true,
                "MYTHIC: Drops on Death", "Passive: Auto-Crit & 7-Heart Damage Cap", "Right-Click: Bloodsaws (Bleed Spore)", "Shift+Right: Bloodlinking (Shared Damage)"),
        AURATUS("Mythic Auratus Gem", TextColor.color(0xFFF099), Material.NETHER_STAR, true,
                "MYTHIC: Drops on Death", "Passive: Feathered Fall & Reach", "Right-Click: Venerated Perforators (Grapple Chain)", "Shift+Right: Echoing Aegis (1s Damage Parry)");

        public final String displayName;
        public final TextColor color;
        public final Material icon;
        public final boolean mythic;
        public final List<String> loreLines;

        GemType(String displayName, TextColor color, Material icon, boolean mythic, String... loreLines) {
            this.displayName = displayName;
            this.color = color;
            this.icon = icon;
            this.mythic = mythic;
            this.loreLines = List.of(loreLines);
        }

        public ItemStack createItem(NamespacedKey key) {
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(displayName, color));
            meta.lore(loreLines.stream().map(line -> Component.text(line, NamedTextColor.GRAY)).toList());
            meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, this.name());
            item.setItemMeta(meta);
            return item;
        }
    }

    @Override
    public void onEnable() {
        gemKey = new NamespacedKey(this, "bliss_gem");
        weaponKey = new NamespacedKey(this, "bliss_weapon");
        Bukkit.getPluginManager().registerEvents(this, this);

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                GemType gem = getHeldOrInventoryGem(p);
                int energy = playerEnergy.getOrDefault(p.getUniqueId(), 5);
                if (gem != null && (gem.mythic || energy > 0)) {
                    applyPassives(p, gem);
                }
                double baseHealth = (gem == GemType.LIFE && energy > 0) ? 24.0 : 20.0;
                if (p.getAttribute(Attribute.MAX_HEALTH) != null) {
                    p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(baseHealth);
                }
            }
        }, 20L, 40L);
    }

    private ItemStack createPrismaticEdge() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.displayName(Component.text("Prismatic Edge", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        meta.lore(List.of(
                Component.text("Mythic Weapon of the Energy Games", NamedTextColor.GOLD),
                Component.text("Right-Click: Prismatic Parry (0.5s)", NamedTextColor.AQUA),
                Component.text("Shift + Right-Click: Rainbow Pillar Strike", NamedTextColor.YELLOW),
                Component.text("Shift + Left-Click: Prismatic Dash", NamedTextColor.GREEN)
        ));
        meta.addEnchant(Enchantment.SHARPNESS, 7, true);
        meta.addEnchant(Enchantment.UNBREAKING, 3, true);
        meta.addEnchant(Enchantment.MENDING, 1, true);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, PRISMATIC_ID);
        sword.setItemMeta(meta);
        return sword;
    }

    private boolean isPrismaticEdge(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return PRISMATIC_ID.equals(item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING));
    }

    private GemType getGemFromItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(gemKey, PersistentDataType.STRING);
        if (id == null) return null;
        try {
            return GemType.valueOf(id);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private GemType getHeldOrInventoryGem(Player p) {
        GemType off = getGemFromItem(p.getInventory().getItemInOffHand());
        if (off != null) return off;
        for (ItemStack item : p.getInventory().getContents()) {
            GemType g = getGemFromItem(item);
            if (g != null) return g;
        }
        return null;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        playerEnergy.putIfAbsent(p.getUniqueId(), 5);
        if (getHeldOrInventoryGem(p) == null) {
            GemType[] standard = Arrays.stream(GemType.values()).filter(g -> !g.mythic).toArray(GemType[]::new);
            GemType randomGem = standard[ThreadLocalRandom.current().nextInt(standard.length)];
            p.getInventory().addItem(randomGem.createItem(gemKey));
            p.sendMessage(Component.text("You awakened with the " + randomGem.displayName + "!", randomGem.color));
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack main = p.getInventory().getItemInMainHand();
        ItemStack off = p.getInventory().getItemInOffHand();
        Action act = e.getAction();

        if (isPrismaticEdge(main)) {
            if (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK) {
                if (p.isSneaking()) triggerRainbowPillar(p);
                else triggerParry(p);
            } else if ((act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK) && p.isSneaking()) {
                triggerDash(p);
            }
        }

        GemType gem = getGemFromItem(main) != null ? getGemFromItem(main) : getGemFromItem(off);
        if (gem != null && (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK)) {
            int energy = playerEnergy.getOrDefault(p.getUniqueId(), 5);
            if (!gem.mythic && energy <= 0) {
                p.sendActionBar(Component.text("Your Gem is Broken (0 Energy)!", NamedTextColor.RED));
                return;
            }
            executeAbility(p, gem, p.isSneaking());
        }
    }

    private void triggerParry(Player p) {
        long now = System.currentTimeMillis();
        if (parryCooldown.getOrDefault(p.getUniqueId(), 0L) > now) return;
        parryWindow.put(p.getUniqueId(), now + 500L);
        parryCooldown.put(p.getUniqueId(), now + 6000L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.5f);
        p.sendActionBar(Component.text("✦ Prismatic Parry Active! ✦", NamedTextColor.AQUA));
    }

    private boolean checkParryBlock(Player defender, LivingEntity attacker) {
        long now = System.currentTimeMillis();
        if (parryWindow.getOrDefault(defender.getUniqueId(), 0L) >= now) {
            parryWindow.remove(defender.getUniqueId());
            defender.getWorld().playSound(defender.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.5f, 1.8f);
            if (attacker != null) {
                attacker.damage(6.0, defender);
                Vector knock = attacker.getLocation().toVector().subtract(defender.getLocation().toVector()).normalize().multiply(1.4).setY(0.5);
                attacker.setVelocity(knock);
            }
            return true;
        }
        return false;
    }

    private void triggerRainbowPillar(Player p) {
        long now = System.currentTimeMillis();
        if (pillarCooldown.getOrDefault(p.getUniqueId(), 0L) > now) return;
        pillarCooldown.put(p.getUniqueId(), now + 25000L);

        Location origin = p.getLocation();
        Vector dir = origin.getDirection().setY(0).normalize();
        Color[] rainbow = new Color[]{Color.RED, Color.ORANGE, Color.YELLOW, Color.GREEN, Color.AQUA, Color.PURPLE};

        for (int i = 1; i <= 10; i++) {
            Location step = origin.clone().add(dir.clone().multiply(i));
            Particle.DustOptions dust = new Particle.DustOptions(rainbow[i % rainbow.length], 2.0f);
            p.getWorld().spawnParticle(Particle.DUST, step.clone().add(0, 1, 0), 15, 0.4, 1.2, 0.4, dust);

            for (LivingEntity target : step.getNearbyLivingEntities(1.6)) {
                if (target.equals(p)) continue;
                target.damage(8.0, p);
                target.setVelocity(new Vector(0, 0.9, 0));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 10));
            }
        }
        p.getWorld().playSound(origin, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.6f);
    }

    private void triggerDash(Player p) {
        long now = System.currentTimeMillis();
        if (dashCooldown.getOrDefault(p.getUniqueId(), 0L) > now) return;
        dashCooldown.put(p.getUniqueId(), now + 4000L);
        p.setVelocity(p.getLocation().getDirection().normalize().multiply(1.55).setY(0.25));
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 20, 0.3, 0.3, 0.3, 0.05);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_SLIDE, 1.0f, 1.4f);
    }

    private boolean checkCooldown(Player p, String tag, int seconds) {
        long now = System.currentTimeMillis();
        if (gemDisabledUntil.getOrDefault(p.getUniqueId(), 0L) > now) {
            p.sendActionBar(Component.text("✖ Gem Disabled!", NamedTextColor.RED));
            return false;
        }
        String key = p.getUniqueId() + "_" + tag;
        if (abilityCooldowns.getOrDefault(key, 0L) > now) {
            long left = (abilityCooldowns.get(key) - now) / 1000 + 1;
            p.sendActionBar(Component.text("Cooldown: " + left + "s", NamedTextColor.GRAY));
            return false;
        }
        abilityCooldowns.put(key, now + (seconds * 1000L));
        return true;
    }

    private void executeAbility(Player p, GemType gem, boolean secondary) {
        switch (gem) {
            case STRENGTH -> {
                if (!secondary && checkCooldown(p, "STR_1", 20)) {
                    p.getNearbyEntities(7, 7, 7).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> ((LivingEntity) e).addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1)));
                    p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 1f, 0.8f);
                } else if (secondary && checkCooldown(p, "STR_2", 25)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 2));
                }
            }
            case SPEED -> {
                if (!secondary && checkCooldown(p, "SPD_1", 12)) {
                    Location target = p.getLocation().add(p.getLocation().getDirection().normalize().multiply(5));
                    if (target.getBlock().isPassable()) p.teleport(target);
                    p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.5f);
                } else if (secondary && checkCooldown(p, "SPD_2", 30)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 2));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 160, 1));
                    p.getNearbyEntities(6, 6, 6).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> p.getWorld().strikeLightning(e.getLocation()));
                }
            }
            case LIFE -> {
                if (!secondary && checkCooldown(p, "LIFE_1", 25)) {
                    RayTraceResult res = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 8, e -> e instanceof LivingEntity && e != p);
                    if (res != null && res.getHitEntity() instanceof LivingEntity target) {
                        target.damage(4.0, p);
                        double max = Objects.requireNonNull(p.getAttribute(Attribute.MAX_HEALTH)).getValue();
                        p.setHealth(Math.min(max, p.getHealth() + 4.0));
                    }
                } else if (secondary && checkCooldown(p, "LIFE_2", 35)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 1));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 120, 1));
                }
            }
            case PUFF -> {
                if (!secondary && checkCooldown(p, "PUFF_1", 10)) {
                    p.setVelocity(p.getLocation().getDirection().normalize().multiply(1.6).setY(0.4));
                    p.getNearbyEntities(3, 3, 3).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> ((LivingEntity) e).damage(6.0, p));
                } else if (secondary && checkCooldown(p, "PUFF_2", 20)) {
                    p.getNearbyEntities(5, 5, 5).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> e.setVelocity(new Vector(0, 1.35, 0)));
                }
            }
            case FIRE -> {
                if (!secondary && checkCooldown(p, "FIRE_1", 15)) {
                    Fireball fb = p.launchProjectile(Fireball.class);
                    fb.setYield(2.0f);
                } else if (secondary && checkCooldown(p, "FIRE_2", 30)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 3));
                    p.getWorld().spawnParticle(Particle.FLAME, p.getLocation(), 40, 2, 0.5, 2, 0.05);
                }
            }
            case FLUX -> {
                if (!secondary && checkCooldown(p, "FLUX_1", 18)) {
                    p.getNearbyEntities(8, 8, 8).stream().filter(e -> e instanceof LivingEntity && e != p).limit(3)
                            .forEach(e -> {
                                ((LivingEntity) e).damage(6.0, p);
                                p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, e.getLocation().add(0, 1, 0), 25);
                            });
                } else if (secondary && checkCooldown(p, "FLUX_2", 25)) {
                    p.getNearbyEntities(6, 6, 6).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> {
                                ((LivingEntity) e).addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0));
                                e.setVelocity(e.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.5).setY(0.4));
                            });
                }
            }
            case ASTRA -> {
                if (!secondary && checkCooldown(p, "ASTRA_1", 20)) {
                    RayTraceResult res = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 18, e -> e instanceof Player && e != p);
                    if (res != null && res.getHitEntity() instanceof Player target) {
                        target.damage(6.0, p);
                        gemDisabledUntil.put(target.getUniqueId(), System.currentTimeMillis() + 10000L);
                        target.sendMessage(Component.text("Your gem was disabled by Phantom Daggers!", NamedTextColor.DARK_PURPLE));
                    }
                } else if (secondary && checkCooldown(p, "ASTRA_2", 25)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 140, 0));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 140, 2));
                }
            }
            case WEALTH -> {
                if (!secondary && checkCooldown(p, "WLTH_1", 25)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 300, 2));
                } else if (secondary && checkCooldown(p, "WLTH_2", 40)) {
                    for (ItemStack armor : p.getInventory().getArmorContents()) {
                        if (armor != null && armor.getItemMeta() instanceof Damageable dmg) {
                            dmg.setDamage(0);
                            armor.setItemMeta(dmg);
                        }
                    }
                    p.sendActionBar(Component.text("Armor Mended!", NamedTextColor.GREEN));
                }
            }
            case GOLD -> {
                if (!secondary && checkCooldown(p, "GOLD_1", 15)) {
                    p.getNearbyEntities(7, 7, 7).stream().filter(e -> e instanceof LivingEntity && e != p)
                            .forEach(e -> {
                                ((LivingEntity) e).damage(8.0, p);
                                e.setVelocity(new Vector(0, 1.1, 0));
                            });
                    p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation(), 40);
                } else if (secondary && checkCooldown(p, "GOLD_2", 25)) {
                    p.getActivePotionEffects().forEach(eff -> p.removePotionEffect(eff.getType()));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 400, 3));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 200, 1));
                }
            }
            case HERETIC -> {
                if (!secondary && checkCooldown(p, "HER_1", 14)) {
                    RayTraceResult res = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 16, e -> e instanceof LivingEntity && e != p);
                    if (res != null && res.getHitEntity() instanceof LivingEntity target) {
                        target.damage(8.0, p);
                        target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 2));
                        p.getWorld().spawnParticle(Particle.CRIMSON_SPORE, target.getLocation(), 50, 1, 1, 1);
                    }
                } else if (secondary && checkCooldown(p, "HER_2", 25)) {
                    List<Player> nearby = p.getNearbyEntities(10, 10, 10).stream()
                            .filter(e -> e instanceof Player && e != p).map(e -> (Player) e).limit(2).toList();
                    if (nearby.size() == 2) {
                        bloodLinks.put(nearby.get(0).getUniqueId(), nearby.get(1).getUniqueId());
                        bloodLinks.put(nearby.get(1).getUniqueId(), nearby.get(0).getUniqueId());
                        p.sendMessage(Component.text("Bloodlinked " + nearby.get(0).getName() + " & " + nearby.get(1).getName(), NamedTextColor.DARK_RED));
                    }
                }
            }
            case AURATUS -> {
                if (!secondary && checkCooldown(p, "AUR_1", 10)) {
                    RayTraceResult res = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 20, e -> e instanceof LivingEntity && e != p);
                    if (res != null && res.getHitEntity() instanceof LivingEntity target) {
                        target.damage(4.0, p);
                        target.setVelocity(p.getLocation().toVector().subtract(target.getLocation().toVector()).normalize().multiply(1.6).setY(0.4));
                    } else {
                        p.setVelocity(p.getLocation().getDirection().normalize().multiply(1.8).setY(0.6));
                    }
                    p.getWorld().playSound(p.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 1.4f);
                } else if (secondary && checkCooldown(p, "AUR_2", 14)) {
                    auratusAegis.put(p.getUniqueId(), System.currentTimeMillis() + 1000L);
                    p.sendActionBar(Component.text("✦ Echoing Aegis Active! ✦", NamedTextColor.GOLD));
                    p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.8f);
                }
            }
        }
    }

    private void applyPassives(Player p, GemType gem) {
        if (gem == null) return;
        switch (gem) {
            case STRENGTH -> p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 0, true, false));
            case SPEED -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false));
            case FIRE -> p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 60, 0, true, false));
            case FLUX -> p.addPotionEffect(new PotionEffect(PotionEffectType.CONDUIT_POWER, 60, 0, true, false));
            case ASTRA -> p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 260, 0, true, false));
            case WEALTH -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, 60, 1, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HERO_OF_THE_VILLAGE, 60, 0, true, false));
            }
            case GOLD -> p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 0, true, false));
            case AURATUS -> {
                if (p.isSneaking()) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 1, true, false));
            }
            default -> {}
        }
    }

    @EventHandler
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        LivingEntity attacker = (e.getDamager() instanceof LivingEntity le) ? le : null;

        if (isPrismaticEdge(victim.getInventory().getItemInMainHand())) {
            if (checkParryBlock(victim, attacker)) {
                e.setCancelled(true);
                return;
            }
        }

        if (auratusAegis.getOrDefault(victim.getUniqueId(), 0L) >= System.currentTimeMillis()) {
            auratusAegis.remove(victim.getUniqueId());
            e.setCancelled(true);
            double max = Objects.requireNonNull(victim.getAttribute(Attribute.MAX_HEALTH)).getValue();
            victim.setHealth(Math.min(max, victim.getHealth() + 4.0));
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 2));
            victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.5f, 1.5f);
            if (attacker != null) attacker.damage(e.getFinalDamage(), victim);
            return;
        }

        if (attacker instanceof Player atkPlayer) {
            if (getHeldOrInventoryGem(atkPlayer) == GemType.HERETIC) {
                e.setDamage(e.getDamage() * 1.5);
            }
        }
        if (getHeldOrInventoryGem(victim) == GemType.HERETIC && e.getDamage() > 14.0) {
            e.setDamage(14.0);
        }

        UUID linkedId = bloodLinks.get(victim.getUniqueId());
        if (linkedId != null) {
            Player linkedPlayer = Bukkit.getPlayer(linkedId);
            if (linkedPlayer != null && linkedPlayer.isOnline()) {
                bloodLinks.remove(victim.getUniqueId());
                linkedPlayer.damage(e.getFinalDamage() * 0.75);
                bloodLinks.put(victim.getUniqueId(), linkedId);
            }
        }
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            GemType gem = getHeldOrInventoryGem(p);
            if (gem == GemType.PUFF || gem == GemType.AURATUS) e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player dead = e.getEntity();
        Player killer = dead.getKiller();

        e.getDrops().removeIf(item -> {
            GemType g = getGemFromItem(item);
            return g != null && !g.mythic;
        });

        int deadEnergy = Math.max(0, playerEnergy.getOrDefault(dead.getUniqueId(), 5) - 1);
        playerEnergy.put(dead.getUniqueId(), deadEnergy);
        dead.sendMessage(Component.text("You lost 1 Energy! Current Energy: " + deadEnergy, NamedTextColor.RED));

        if (killer != null) {
            int killerEnergy = Math.min(10, playerEnergy.getOrDefault(killer.getUniqueId(), 5) + 1);
            playerEnergy.put(killer.getUniqueId(), killerEnergy);
            killer.sendMessage(Component.text("You gained 1 Energy! Current Energy: " + killerEnergy, NamedTextColor.GREEN));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || args.length < 2) return false;
        if (args[0].equalsIgnoreCase("give")) {
            if (args[1].equalsIgnoreCase("prismatic")) {
                p.getInventory().addItem(createPrismaticEdge());
                p.sendMessage(Component.text("Granted Prismatic Edge!", NamedTextColor.LIGHT_PURPLE));
                return true;
            }
            try {
                GemType type = GemType.valueOf(args[1].toUpperCase());
                p.getInventory().addItem(type.createItem(gemKey));
                p.sendMessage(Component.text("Granted " + type.displayName, type.color));
            } catch (IllegalArgumentException ex) {
                p.sendMessage(Component.text("Valid items: STRENGTH, SPEED, LIFE, PUFF, FIRE, FLUX, ASTRA, WEALTH, GOLD, HERETIC, AURATUS, PRISMATIC", NamedTextColor.RED));
            }
            return true;
        }
        return false;
    }
}
