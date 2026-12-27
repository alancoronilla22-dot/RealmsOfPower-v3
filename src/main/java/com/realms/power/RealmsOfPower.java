package com.realms.power;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.RayTraceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;

import java.util.*;

public final class RealmsOfPower extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private NamespacedKey weaponKey, tokenKey, arrowKey, slowKey, specialKey, bowKey;
    private final Map<UUID, Long> combatUntil = new HashMap<>(), classCooldown = new HashMap<>();
    private final Map<UUID, Long> slowReady = new HashMap<>();
    private final Set<UUID> specialDamage = new HashSet<>(), landedArts = new HashSet<>();
    private final Map<UUID,Long> guardUntil=new HashMap<>(), wildUntil=new HashMap<>(), stormPassiveUntil=new HashMap<>();
    private final Map<UUID,Double> guardEnergy=new HashMap<>(), wildHealed=new HashMap<>();
    private final Map<UUID,Location> echo=new HashMap<>();
    private final Map<UUID,Long> echoUntil=new HashMap<>();
    private final Set<BlockDisplay> constructs=new HashSet<>();
    private final Set<UUID> hideHud=new HashSet<>();
    private final Map<UUID,Long> castGeneration = new HashMap<>();
    private NamespacedKey snareKey;

    private static final UUID HEALTH_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000001");
    private static final UUID SPEED_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000002");
    private static final UUID KB_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000003");
    private enum Role {
        WARRIOR(Material.SHIELD, "Warrior", "+2 hearts; +5% melee; +10% knockback resistance; -5% speed"),
        ASSASSIN(Material.FEATHER, "Assassin", "-1 heart; +10% speed; /class skill: evasive dash (25s)"),
        MAGE(Material.AMETHYST_SHARD, "Mage", "10% shorter weapon active cooldowns; -10% melee"),
        ARCHER(Material.BOW, "Archer", "+10% bow damage; -10% melee; /class skill: next arrow slows (25s)");
        final Material icon; final String title, detail;
        Role(Material icon, String title, String detail) { this.icon=icon; this.title=title; this.detail=detail; }
    }
    private enum Choice { WEAPON, CLASS }
    private static final class Selection implements InventoryHolder {
        final UUID player;
        final Choice choice;
        final String pending;
        Inventory inventory;
        Selection(Player p, Choice c, String pending) { player=p.getUniqueId(); choice=c; this.pending=pending; }
        @Override public Inventory getInventory() { return inventory; }
    }
    private final Map<UUID, Long> activeCooldown = new HashMap<>();
    private final Map<UUID, Long> secondCooldown = new HashMap<>();
    private final Map<UUID, Long> ultimateCooldown = new HashMap<>();
    private final Map<UUID, Integer> ultimateCharge = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();
    private final Set<UUID> shielded = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        weaponKey = new NamespacedKey(this, "soul_weapon");
        tokenKey = new NamespacedKey(this, "switch_token");
        arrowKey = new NamespacedKey(this, "phantom_arrow");
        slowKey = new NamespacedKey(this, "slowing_arrow");
        specialKey = new NamespacedKey(this, "special_arrow");
        bowKey = new NamespacedKey(this, "bow_arrow");
        snareKey = new NamespacedKey(this,"snaring_bolt");
        Objects.requireNonNull(getCommand("class")).setExecutor(this);
        for (Player p : Bukkit.getOnlinePlayers()) { applyRole(p); refreshWeapon(p); }
        Bukkit.getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("weapon")).setExecutor(this);
        Objects.requireNonNull(getCommand("abilities")).setExecutor(this);
        Objects.requireNonNull(getCommand("rop")).setExecutor(this);
        Objects.requireNonNull(getCommand("rop")).setTabCompleter(this);
        Bukkit.getScheduler().runTaskTimer(this,this::updateHud,10L,10L);
        getLogger().info("RealmsOfPower 3.0 Legendary Combat enabled.");
    }

    @Override
    public void onDisable() {
        for(BlockDisplay d : constructs) if(d.isValid()) d.remove();
        constructs.clear();
        for (Player p : Bukkit.getOnlinePlayers()) clearRole(p);
        saveConfig();
    }

    private WeaponType getWeapon(Player player) {
        String name = getConfig().getString("players." + player.getUniqueId() + ".weapon");
        return WeaponType.fromString(name);
    }

    private boolean hasRoomForWeapon(Player p) {
        if (p.getInventory().firstEmpty() >= 0) return true;
        for (ItemStack i : p.getInventory().getStorageContents()) if (isSoulWeapon(i)) return true;
        return false;
    }

    private void setWeapon(Player player, WeaponType type) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            if (isSoulWeapon(player.getInventory().getItem(i))) player.getInventory().setItem(i, null);
        }
        player.getInventory().addItem(createWeapon(type));
        getConfig().set("players." + player.getUniqueId() + ".weapon", type.name());
        ultimateCharge.remove(player.getUniqueId());
        clearArts(player);
        saveConfig();
        player.sendMessage(ChatColor.GREEN + "Your Soul Weapon is now " + type.display() + ".");
    }

    private void refreshWeapon(Player p) {
        WeaponType selected = getWeapon(p);
        if (selected == null) return;
        for (int i=0; i<p.getInventory().getSize(); i++) {
            ItemStack item=p.getInventory().getItem(i);
            if (itemWeapon(item) == selected) {
                ItemMeta meta=item.getItemMeta();
                meta.setCustomModelData(selected.modelId());
                meta.setLore(weaponLore(selected));
                item.setItemMeta(meta);
                p.getInventory().setItem(i,item);
            }
        }
        if (!hasWeaponInInventory(p, selected) && p.getInventory().firstEmpty() >= 0)
            p.getInventory().addItem(createWeapon(selected));
    }

    private ItemStack createWeapon(WeaponType type) {
        ItemStack item = new ItemStack(type.material());
        ItemMeta meta = item.getItemMeta();
        meta.setCustomModelData(type.modelId());
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + type.display());
        meta.setLore(weaponLore(type));
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, type.name());
        item.setItemMeta(meta);
        return item;
    }

    private boolean isSoulWeapon(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(weaponKey, PersistentDataType.STRING);
    }

    private WeaponType itemWeapon(ItemStack item) {
        if (!isSoulWeapon(item)) return null;
        String value = item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return WeaponType.fromString(value);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        applyRole(p);
        refreshWeapon(p);
        if (role(p) == null) p.sendMessage(ChatColor.LIGHT_PURPLE + "Choose your permanent class with /class.");
        if (getWeapon(p) == null) p.sendMessage(ChatColor.LIGHT_PURPLE + "Choose your permanent Soul Weapon with /weapon.");
        String url = getConfig().getString("resource-pack.url", "").trim();
        String hash = getConfig().getString("resource-pack.sha1", "").trim();
        if (url.startsWith("https://") && hash.matches("[0-9a-fA-F]{40}")) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) p.setResourcePack(url, HexFormat.of().parseHex(hash));
            }, 40L);
        }
    }

    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(this, () -> { applyRole(e.getPlayer()); refreshWeapon(e.getPlayer()); });
    }

    private boolean hasWeaponInInventory(Player p, WeaponType type) {
        for (ItemStack item : p.getInventory().getContents()) {
            if (itemWeapon(item) == type) return true;
        }
        return false;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        WeaponType type = itemWeapon(event.getItem());
        if (type == null) return;
        Player p = event.getPlayer();
        if (type == WeaponType.PHANTOM_LONGBOW && getWeapon(p) == type && !p.isSneaking()) return;
        event.setCancelled(true);
        if (getWeapon(p) != type) {
            p.sendMessage(ChatColor.RED + "This is not your selected Soul Weapon.");
            return;
        }
        if (type == WeaponType.PHANTOM_LONGBOW) useSecond(p, type);
        else if (p.isSneaking()) useUltimate(p, type);
        else useActive(p, type);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        WeaponType type = itemWeapon(player.getInventory().getItemInMainHand());
        if (type == null || getWeapon(player) != type) return;
        event.setCancelled(true);
        if (type == WeaponType.PHANTOM_LONGBOW) { if (player.isSneaking()) useUltimate(player, type); else useActive(player, type); }
        else useSecond(player, type);
    }

    private void useSecond(Player p, WeaponType type) {
        if (p.isDead() || p.getGameMode()==GameMode.SPECTATOR || !p.isOnline()) return;
        if (type==WeaponType.VOID_REAPER && recall(p)) return;
        if (!ready(p,secondCooldown,16,type.activeTwo())) return;
        cast(p,type,2);
        p.sendMessage(ChatColor.GOLD+type.activeTwo()+ChatColor.GREEN+" activated.");
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void scaleDamage(EntityDamageByEntityEvent event) {
        Player attacker = attacker(event);
        if (attacker == null || specialDamage.contains(attacker.getUniqueId())) return;
        if (event.getEntity() instanceof Player victim && !opponent(attacker, victim)) {
            if(event.getDamager() instanceof AbstractArrow a && a.getPersistentDataContainer().has(specialKey,PersistentDataType.BYTE)) event.setCancelled(true);
            return;
        }
        if (event.getDamager() instanceof AbstractArrow arrow && arrow.getPersistentDataContainer().has(specialKey, PersistentDataType.BYTE)) {
            if(!attacker.isOnline() || attacker.isDead() || getWeapon(attacker)!=WeaponType.PHANTOM_LONGBOW) { event.setCancelled(true); return; }
            event.setDamage(Math.min(event.getDamage(), arrow.getPersistentDataContainer().getOrDefault(specialKey, PersistentDataType.BYTE,(byte)5)));
            return;
        }
        Role r=role(attacker);
        if (event.getDamager() instanceof Player) {
            if (r==Role.WARRIOR) event.setDamage(event.getDamage()*1.05);
            if (r==Role.MAGE || r==Role.ARCHER) event.setDamage(event.getDamage()*.9);
            if(getWeapon(attacker)==WeaponType.STORMBREAKER && itemWeapon(attacker.getInventory().getItemInMainHand())==WeaponType.STORMBREAKER
                && stormPassiveUntil.getOrDefault(attacker.getUniqueId(),0L)<=System.currentTimeMillis())
                event.setDamage(event.getDamage()+2.0);
        } else if (event.getDamager() instanceof AbstractArrow arrow) {
            if (r==Role.ARCHER && arrow.getPersistentDataContainer().has(bowKey,PersistentDataType.BYTE)) event.setDamage(event.getDamage()*1.1);
            if (arrow.getPersistentDataContainer().getOrDefault(arrowKey, PersistentDataType.BYTE,(byte)0)==2)
                event.setDamage(event.getDamage()*1.10);
        }
    }

    private Player attacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) return p;
        if (e.getDamager() instanceof Projectile a && a.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker=attacker(event);
        if (attacker==null || !(event.getEntity() instanceof LivingEntity target) || event.getFinalDamage()<=0) return;
        if (target instanceof Player victim) {
            if (!opponent(attacker,victim)) return;
            long until=System.currentTimeMillis()+15000;
            combatUntil.put(attacker.getUniqueId(),until);
            combatUntil.put(victim.getUniqueId(),until);
        }
        if (specialDamage.contains(attacker.getUniqueId())) { landedArts.add(attacker.getUniqueId()); return; }
        WeaponType type=getWeapon(attacker);
        if (event.getDamager() instanceof AbstractArrow arrow) {
            if (arrow.getPersistentDataContainer().has(specialKey,PersistentDataType.BYTE)) {
                if (target instanceof Player && arrow.getPersistentDataContainer().has(snareKey,PersistentDataType.BYTE))
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,65,1));
                return;
            }
            if (arrow.getPersistentDataContainer().has(slowKey,PersistentDataType.BYTE) && target instanceof Player)
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,40,0));
            if (type==WeaponType.PHANTOM_LONGBOW && arrow.getPersistentDataContainer().has(arrowKey,PersistentDataType.BYTE)) {
                if (target instanceof Player) charge(attacker);
                if (getConfig().getBoolean("visuals.enabled",true)) target.getWorld().spawnParticle(Particle.PORTAL,target.getLocation().add(0,1,0),3,.15,.2,.15,.01);
            }
            return;
        }
        if (!(event.getDamager() instanceof Player) || type == null || type==WeaponType.PHANTOM_LONGBOW
            || itemWeapon(attacker.getInventory().getItemInMainHand()) != type) return;
        // Passives are bounded; Stormbreaker has a separate five-second damage bonus.
        switch (type) {
            case INFERNO -> {
                if (Math.random() < 0.20) target.setFireTicks(Math.min(target.getFireTicks() + 45, 80));
                passiveParticle(Particle.FLAME, target.getLocation().add(0, 1, 0), 2, .25, .35, .25, .01);
            }
            case FROSTBITE -> {
                if (Math.random() < 0.20) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 45, 0));
                passiveParticle(Particle.SNOWFLAKE, target.getLocation().add(0, 1, 0), 2, .3, .3, .3, .01);
            }
            case VOID_REAPER -> attacker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 0, true, false));
            case STORMBREAKER -> {
                if(stormPassiveUntil.getOrDefault(attacker.getUniqueId(),0L)<=System.currentTimeMillis()) {
                    stormPassiveUntil.put(attacker.getUniqueId(),System.currentTimeMillis()+5000);
                    passiveParticle(Particle.ELECTRIC_SPARK,target.getLocation().add(0,1,0),5,.25,.3,.25,.02);
                }
            }
            case NATURES_WRATH -> {
                if (Math.random() < 0.15) attacker.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 0));
                passiveParticle(Particle.VILLAGER_HAPPY, attacker.getLocation().add(0, 1, 0), 2, .3, .3, .3, 0);
            }
            case CELESTIAL -> {
                if (Math.random() < 0.15) attacker.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 70, 0));
                passiveParticle(Particle.END_ROD, attacker.getLocation().add(0, 1, 0), 2, .25, .3, .25, .01);
            }
        }
        if (event.getEntity() instanceof Player) {
            charge(attacker);
            if(type==WeaponType.NATURES_WRATH && wildUntil.getOrDefault(attacker.getUniqueId(),0L)>System.currentTimeMillis()) {
                double remain=6-wildHealed.getOrDefault(attacker.getUniqueId(),0.0);
                if(remain>0) { double healed=heal(attacker,Math.min(2,remain)); wildHealed.merge(attacker.getUniqueId(),healed,Double::sum); }
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isSoulWeapon);
        Player victim = event.getEntity();
        clearArts(victim);
        Player killer = victim.getKiller();
        if (killer != null) {
            String path = "stats." + killer.getUniqueId() + ".kills";
            getConfig().set(path, getConfig().getInt(path) + 1);
            getConfig().set("stats." + victim.getUniqueId() + ".deaths",
                    getConfig().getInt("stats." + victim.getUniqueId() + ".deaths") + 1);
            saveConfig();
            killer.sendMessage(ChatColor.GREEN + "PvP kill! Total kills: " + getConfig().getInt(path));
        }
    }

    private boolean ready(Player p, Map<UUID, Long> cooldowns, int seconds, String label) {
        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (until > now) {
            p.sendActionBar(Component.text(label+" • "+((until-now+999)/1000)+"s remaining"));
            return false;
        }
        if (cooldowns==activeCooldown || cooldowns==secondCooldown || cooldowns==ultimateCooldown || cooldowns==classCooldown)
            combatUntil.put(p.getUniqueId(),Math.max(combatUntil.getOrDefault(p.getUniqueId(),0L),now+15000));
        cooldowns.put(p.getUniqueId(), now + Math.round(seconds * 1000L * (role(p) == Role.MAGE && (cooldowns == activeCooldown || cooldowns == secondCooldown) ? .9 : 1.0)));
        return true;
    }

    private List<LivingEntity> nearby(Player p, double radius) {
        List<LivingEntity> result = new ArrayList<>();
        for (Entity entity : p.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof LivingEntity living && entity != p && !(entity instanceof ArmorStand) && (!(living instanceof Player other) || opponent(p, other))) result.add(living);
        }
        return result;
    }

    private void useActive(Player p, WeaponType type) {
        if (p.isDead() || p.getGameMode()==GameMode.SPECTATOR || !p.isOnline()) return;
        if (!ready(p,activeCooldown,10,type.activeOne())) return;
        cast(p,type,1);
        p.sendMessage(ChatColor.GOLD+type.activeOne()+ChatColor.GREEN+" activated.");
    }

    private void useUltimate(Player p, WeaponType type) {
        if (p.isDead() || p.getGameMode()==GameMode.SPECTATOR || !p.isOnline()) return;
        int charge=ultimateCharge.getOrDefault(p.getUniqueId(),0);
        if(charge<100) { p.sendMessage(ChatColor.RED+"Ultimate charge: "+charge+"/100. Hit players to charge."); return; }
        if (!ready(p,ultimateCooldown,75,type.ultimate())) return;
        ultimateCharge.put(p.getUniqueId(),0);
        cast(p,type,3);
        p.sendMessage(ChatColor.GOLD+type.ultimate()+ChatColor.GREEN+" activated.");
    }

    private boolean isAllyOrSelf(Player caster, Player target) {
        // Team integrations can replace this later; current behavior only buffs the caster.
        return caster.getUniqueId().equals(target.getUniqueId());
    }

    private Role role(Player p) {
        try { return Role.valueOf(getConfig().getString("players."+p.getUniqueId()+".class","")); }
        catch (IllegalArgumentException ex) { return null; }
    }

    private void modifier(Player p, Attribute a, UUID id, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance=p.getAttribute(a);
        if (instance==null) return;
        for (AttributeModifier m : instance.getModifiers()) if (m.getUniqueId().equals(id)) instance.removeModifier(m);
        if (amount!=0) instance.addModifier(new AttributeModifier(id,"realms_class",amount,operation));
    }

    private void clearRole(Player p) {
        modifier(p,Attribute.GENERIC_MAX_HEALTH,HEALTH_MOD,0,AttributeModifier.Operation.ADD_NUMBER);
        modifier(p,Attribute.GENERIC_MOVEMENT_SPEED,SPEED_MOD,0,AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modifier(p,Attribute.GENERIC_KNOCKBACK_RESISTANCE,KB_MOD,0,AttributeModifier.Operation.ADD_NUMBER);
    }

    private void applyRole(Player p) {
        Role r=role(p);
        modifier(p,Attribute.GENERIC_MAX_HEALTH,HEALTH_MOD,r==Role.WARRIOR?4:r==Role.ASSASSIN?-2:0,AttributeModifier.Operation.ADD_NUMBER);
        modifier(p,Attribute.GENERIC_MOVEMENT_SPEED,SPEED_MOD,r==Role.WARRIOR?-.05:r==Role.ASSASSIN?.1:0,AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modifier(p,Attribute.GENERIC_KNOCKBACK_RESISTANCE,KB_MOD,r==Role.WARRIOR?.1:0,AttributeModifier.Operation.ADD_NUMBER);
        AttributeInstance h=p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (h!=null && !p.isDead() && p.getHealth()>h.getValue()) p.setHealth(h.getValue());
    }

    private boolean opponent(Player p, Player q) {
        if (p.equals(q) || !p.getWorld().equals(q.getWorld()) || !p.getWorld().getPVP()
            || q.getGameMode()==GameMode.SPECTATOR || q.getGameMode()==GameMode.CREATIVE) return false;
        org.bukkit.scoreboard.Team t=p.getScoreboard().getEntryTeam(p.getName());
        return t==null || t.allowFriendlyFire() || !t.hasEntry(q.getName());
    }

    private boolean abilityDamage(Player p, LivingEntity target, double value) {
        UUID id=p.getUniqueId();
        landedArts.remove(id);
        specialDamage.add(id);
        try { target.damage(value,p); return landedArts.contains(id); }
        finally { specialDamage.remove(id); landedArts.remove(id); }
    }

    private void charge(Player p) {
        int old=ultimateCharge.getOrDefault(p.getUniqueId(),0);
        int n=Math.min(100,old+Math.max(1,Math.min(100,getConfig().getInt("charge-per-hit",20))));
        ultimateCharge.put(p.getUniqueId(),n);
        if (old<100 && n==100) {
            p.sendMessage(ChatColor.LIGHT_PURPLE+"Ultimate ready!");
            p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.65f,1.5f);
        }
    }

    private void passiveParticle(Particle particle, Location at, int count, double x, double y, double z, double speed) {
        if (getConfig().getBoolean("visuals.enabled",true)) at.getWorld().spawnParticle(particle,at,count,x,y,z,speed);
    }

    private void phantomArrow(Player p, Vector direction, int cap, boolean snare) {
        if(direction.lengthSquared()<.01) return;
        Arrow arrow=p.launchProjectile(Arrow.class,direction.clone().normalize().multiply(2.5));
        arrow.setDamage(cap); arrow.setCritical(false);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        arrow.getPersistentDataContainer().set(specialKey,PersistentDataType.BYTE,(byte)cap);
        if(snare) arrow.getPersistentDataContainer().set(snareKey,PersistentDataType.BYTE,(byte)1);
        arrowTrail(arrow);
        Bukkit.getScheduler().runTaskLater(this,()->{ if (arrow.isValid()) arrow.remove(); },80L);
    }

    private void arrowTrail(AbstractArrow arrow) {
        if (!getConfig().getBoolean("visuals.enabled",true)) return;
        for (long delay=2;delay<=12;delay+=2) Bukkit.getScheduler().runTaskLater(this,()->{
            if(arrow.isValid() && !arrow.isOnGround()) arrow.getWorld().spawnParticle(Particle.PORTAL,arrow.getLocation(),1,0,0,0,0);
        },delay);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void checkBow(EntityShootBowEvent e) {
        if (e.getEntity() instanceof Player p && itemWeapon(e.getBow())==WeaponType.PHANTOM_LONGBOW && getWeapon(p)!=WeaponType.PHANTOM_LONGBOW) {
            e.setCancelled(true);
            p.sendMessage(ChatColor.RED+"This is not your selected Soul Weapon.");
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void onBow(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getProjectile() instanceof AbstractArrow a)) return;
        if (e.getBow()==null || e.getBow().getType()!=Material.BOW) return;
        a.getPersistentDataContainer().set(bowKey,PersistentDataType.BYTE,(byte)1);
        if (itemWeapon(e.getBow())==WeaponType.PHANTOM_LONGBOW && getWeapon(p)==WeaponType.PHANTOM_LONGBOW) {
            a.getPersistentDataContainer().set(arrowKey,PersistentDataType.BYTE,(byte)(e.getForce()>=.99?2:1));
            arrowTrail(a);
        }
        if (role(p)==Role.ARCHER && slowReady.getOrDefault(p.getUniqueId(),0L)>System.currentTimeMillis()) {
            a.getPersistentDataContainer().set(slowKey,PersistentDataType.BYTE,(byte)1);
            slowReady.remove(p.getUniqueId());
        }
    }

    private void classSkill(Player p) {
        if (role(p)==Role.ASSASSIN) {
            if (!ready(p,classCooldown,25,"Evasive Dash")) return;
            Vector v=p.getLocation().getDirection().setY(0);
            if (v.lengthSquared()>0) p.setVelocity(v.normalize().multiply(.95).setY(.18));
            ring(p.getLocation(),Particle.PORTAL,1.2,12);
        } else if (role(p)==Role.ARCHER) {
            if (!ready(p,classCooldown,25,"Slowing Arrow")) return;
            slowReady.put(p.getUniqueId(),System.currentTimeMillis()+10000);
            p.sendMessage(ChatColor.GREEN+"Your next bow shot within 10s slows the target.");
        } else p.sendMessage(ChatColor.YELLOW+"This class uses passive bonuses.");
    }

    private String choiceName(Player p, Choice c) {
        return c==Choice.WEAPON ? (getWeapon(p)==null?null:getWeapon(p).name()) : (role(p)==null?null:role(p).name());
    }

    private String tokenId(ItemStack stack, Choice kind) {
        if (stack==null || !stack.hasItemMeta()) return null;
        String id=stack.getItemMeta().getPersistentDataContainer().get(tokenKey,PersistentDataType.STRING);
        if (id==null || !id.matches("[0-9a-f-]{36}")) return null;
        return kind.name().equals(getConfig().getString("tokens."+id)) ? id : null;
    }

    private int findToken(Player p, Choice kind) {
        for(int i=0;i<p.getInventory().getStorageContents().length;i++)
            if(tokenId(p.getInventory().getItem(i),kind)!=null) return i;
        return -1;
    }

    private boolean canSelect(Player p, Choice c) {
        if (combatUntil.getOrDefault(p.getUniqueId(),0L)>System.currentTimeMillis()) {
            p.sendMessage(ChatColor.RED+"Wait 15 seconds after PvP before selecting or switching.");
            return false;
        }
        if (choiceName(p,c)!=null && findToken(p,c)<0) {
            p.sendMessage(ChatColor.RED+"Your "+c.name().toLowerCase(Locale.ROOT)+" is locked. You need a "+tokenName(c)+".");
            return false;
        }
        return true;
    }

    private String tokenName(Choice c) { return c==Choice.WEAPON?"Soul Reforge Token":"Class Rebirth Token"; }

    private void giveToken(Player p, Choice c, CommandSender sender) {
        if(p.getInventory().firstEmpty()<0) { sender.sendMessage("Target needs a free inventory slot."); return; }
        String id=UUID.randomUUID().toString();
        ItemStack item=new ItemStack(c==Choice.WEAPON?Material.ECHO_SHARD:Material.NETHER_STAR);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName((c==Choice.WEAPON?ChatColor.LIGHT_PURPLE:ChatColor.GOLD)+tokenName(c));
        meta.setLore(List.of(ChatColor.GRAY+"One successful "+c.name().toLowerCase(Locale.ROOT)+" switch.",
                ChatColor.GRAY+(c==Choice.WEAPON?"Use /weapon change":"Use /class change")));
        meta.getPersistentDataContainer().set(tokenKey,PersistentDataType.STRING,id);
        item.setItemMeta(meta);
        getConfig().set("tokens."+id,c.name());
        saveConfig();
        p.getInventory().addItem(item);
        sender.sendMessage("Gave "+tokenName(c)+" to "+p.getName()+".");
    }

    private ItemStack icon(Material material,String title,String detail) {
        ItemStack i=new ItemStack(material);
        ItemMeta m=i.getItemMeta();
        m.setDisplayName(ChatColor.GOLD+title);
        m.setLore(List.of(ChatColor.GRAY+detail));
        i.setItemMeta(m);
        return i;
    }

    private void openChoice(Player p, Choice c, String pending) {
        if (!canSelect(p,c)) return;
        Selection h=new Selection(p,c,pending);
        h.inventory=Bukkit.createInventory(h,27,pending==null?(c==Choice.WEAPON?"Choose Soul Weapon":"Choose Class"):"Confirm selection");
        if (pending!=null) {
            h.inventory.setItem(11,icon(Material.LIME_WOOL,"Confirm "+pending,choiceName(p,c)==null?"Free first selection":"Consumes exactly one matching token"));
            h.inventory.setItem(15,icon(Material.RED_WOOL,"Cancel","No token consumed"));
        } else if (c==Choice.WEAPON) {
            for(WeaponType t:WeaponType.values()) h.inventory.setItem(10+t.ordinal(),createWeapon(t));
        } else {
            for(Role r:Role.values()) h.inventory.setItem(11+r.ordinal(),icon(r.icon,r.title,r.detail));
        }
        p.openInventory(h.inventory);
    }

    private void commitChoice(Player p, Choice c, String pending) {
        if(!canSelect(p,c) || Objects.equals(choiceName(p,c),pending)) return;
        if(c==Choice.WEAPON && !hasRoomForWeapon(p)) {
            p.sendMessage(ChatColor.RED+"Free an inventory slot before choosing a weapon."); return;
        }
        // Check and consume on the main thread at confirmation, not on opening a menu.
        if(choiceName(p,c)!=null) {
            int slot=findToken(p,c);
            if(slot<0) return;
            ItemStack t=p.getInventory().getItem(slot);
            String id=tokenId(t,c);
            if(id==null) return;
            getConfig().set("tokens."+id,null); // duplicated copies of the same ID cannot be redeemed twice
            if(t.getAmount()==1) p.getInventory().setItem(slot,null);
            else { t.setAmount(t.getAmount()-1); p.getInventory().setItem(slot,t); }
        }
        if(c==Choice.WEAPON) setWeapon(p,WeaponType.valueOf(pending));
        else {
            getConfig().set("players."+p.getUniqueId()+".class",pending);
            slowReady.remove(p.getUniqueId());
            clearArts(p);
            applyRole(p); saveConfig();
            p.sendMessage(ChatColor.GREEN+"Class selected: "+role(p).title+".");
        }
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (isSoulWeapon(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }
    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Selection h)) {
            if (e.getWhoClicked() instanceof Player p && e.getView().getTopInventory().getType()!=InventoryType.CRAFTING) {
                // Soul Weapons cannot be deposited, shift-moved, hotbar-swapped or crafted in other inventories.
                if (isSoulWeapon(e.getCurrentItem()) || isSoulWeapon(e.getCursor())
                    || (e.getHotbarButton()>=0 && isSoulWeapon(p.getInventory().getItem(e.getHotbarButton())))
                    || (e.getClick()==ClickType.SWAP_OFFHAND && isSoulWeapon(p.getInventory().getItemInOffHand()))) e.setCancelled(true);
            } else if (e.getClickedInventory()!=null && e.getClickedInventory().getType()==InventoryType.CRAFTING
                    && (isSoulWeapon(e.getCursor()) || isSoulWeapon(e.getCurrentItem())
                    || (e.getWhoClicked() instanceof Player p && e.getHotbarButton()>=0 && isSoulWeapon(p.getInventory().getItem(e.getHotbarButton()))))) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !h.player.equals(p.getUniqueId())) return;
        int slot=e.getRawSlot();
        if(slot<0 || slot>=27 || !e.isLeftClick() || e.isShiftClick()) return;
        if(h.pending!=null) {
            if(slot==11) Bukkit.getScheduler().runTask(this,()->{
                if(!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder()!=h) return;
                commitChoice(p,h.choice,h.pending); p.closeInventory();
            });
            else if(slot==15) Bukkit.getScheduler().runTask(this,()->p.closeInventory());
            return;
        }
        String selected=null;
        if(h.choice==Choice.WEAPON && slot>=10 && slot<10+WeaponType.values().length) selected=WeaponType.values()[slot-10].name();
        if(h.choice==Choice.CLASS && slot>=11 && slot<11+Role.values().length) selected=Role.values()[slot-11].name();
        if(selected==null) return;
        if(selected.equals(choiceName(p,h.choice))) { p.sendMessage(ChatColor.YELLOW+"Already selected. No token used."); return; }
        final String value=selected;
        Bukkit.getScheduler().runTask(this,()->{ if(p.getOpenInventory().getTopInventory().getHolder()==h) openChoice(p,h.choice,value); });
    }
    @EventHandler public void onMenuDrag(InventoryDragEvent e) {
        if(e.getView().getTopInventory().getHolder() instanceof Selection || (isSoulWeapon(e.getOldCursor()) && e.getRawSlots().stream().anyMatch(i->i<e.getView().getTopInventory().getSize()))) e.setCancelled(true);
    }

    private void showAbilities(Player p) {
        WeaponType t=getWeapon(p);
        if(t==null) { p.sendMessage("Choose a Soul Weapon with /weapon."); return; }
        boolean bow=t==WeaponType.PHANTOM_LONGBOW;
        p.sendMessage(ChatColor.GOLD+"=== "+t.display()+" ===");
        p.sendMessage(ChatColor.GRAY+"Passive: "+passiveInfo(t));
        p.sendMessage((bow?"F: ":"Right-click: ")+t.activeOne()+" ("+(role(p)==Role.MAGE?"9":"10")+"s)");
        p.sendMessage((bow?"Sneak + right-click: ":"F: ")+t.activeTwo()+" ("+(role(p)==Role.MAGE?"14.4":"16")+"s)");
        p.sendMessage((bow?"Sneak + F: ":"Sneak + right-click: ")+t.ultimate()+" (75s; 100 charge)");
        p.sendMessage(ChatColor.GRAY+"  1: "+description(t,1));
        p.sendMessage(ChatColor.GRAY+"  2: "+description(t,2));
        p.sendMessage(ChatColor.GRAY+"  U: "+description(t,3));
        p.sendMessage("Charge: "+ultimateCharge.getOrDefault(p.getUniqueId(),0)+"/100");
    }
    private void showClass(Player p) {
        Role r=role(p);
        p.sendMessage(r==null?"Choose a class using /class.":ChatColor.GOLD+r.title+": "+ChatColor.GRAY+r.detail);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        if(cmd.equals("rop")) {
            if(!sender.hasPermission("realms.admin")) { sender.sendMessage("No permission."); return true; }
            if(args.length==3 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("armor")) {
                Player target=Bukkit.getPlayerExact(args[2]);
                if(target!=null) { giveArmor(target,sender); return true; }
            }
            if(args.length==4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("token")) {
                Player p=Bukkit.getPlayerExact(args[2]);
                Choice c=args[3].equalsIgnoreCase("weapon")?Choice.WEAPON:args[3].equalsIgnoreCase("class")?Choice.CLASS:null;
                if(p!=null && c!=null) { giveToken(p,c,sender); return true; }
            }
            sender.sendMessage("/rop admin token <online-player> <weapon|class> | /rop admin armor <online-player>");
            return true;
        }
        if(!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        String arg=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(cmd.equals("abilities")) {
            if(arg.equals("hud")) {
                if(!hideHud.add(p.getUniqueId())) { hideHud.remove(p.getUniqueId()); p.sendMessage("Ability HUD enabled."); }
                else { p.sendActionBar(Component.empty()); p.sendMessage("Ability HUD disabled."); }
            } else showAbilities(p);
            return true;
        }
        if(cmd.equals("weapon")) {
            if(arg.equals("stats")) {
                String path="stats."+p.getUniqueId();
                p.sendMessage("Kills: "+getConfig().getInt(path+".kills")+" | Deaths: "+getConfig().getInt(path+".deaths")); return true;
            }
            if(arg.equals("change") || (arg.isEmpty() && getWeapon(p)==null)) openChoice(p,Choice.WEAPON,null);
            else if(arg.equals("info") || arg.isEmpty()) showAbilities(p);
            else if(arg.equals("recover")) refreshWeapon(p);
            else p.sendMessage("/weapon [info|change|stats|recover]");
            return true;
        }
        if(cmd.equals("class")) {
            if(arg.equals("skill")) classSkill(p);
            else if(arg.equals("change") || (arg.isEmpty() && role(p)==null)) openChoice(p,Choice.CLASS,null);
            else if(arg.equals("info") || arg.isEmpty()) showClass(p);
            else p.sendMessage("/class [info|change|skill]");
            return true;
        }
        return false;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(!sender.hasPermission("realms.admin")) return List.of();
        if(args.length==1) return List.of("admin");
        if(args.length==2) return List.of("token","armor");
        if(args.length==3) return null;
        if(args.length==4) return List.of("weapon","class");
        return List.of();
    }

    private List<String> weaponLore(WeaponType t) {
        boolean bow=t==WeaponType.PHANTOM_LONGBOW;
        return List.of(ChatColor.GRAY+t.className(),ChatColor.DARK_GRAY+"Soulbound • Legendary combat",ChatColor.GRAY+"Passive: "+passiveInfo(t),
            "",ChatColor.YELLOW+(bow?"F: ":"Right-click: ")+t.activeOne(),ChatColor.GRAY+description(t,1),
            ChatColor.YELLOW+(bow?"Sneak + right-click: ":"F: ")+t.activeTwo(),ChatColor.GRAY+description(t,2),
            ChatColor.LIGHT_PURPLE+(bow?"Sneak + F: ":"Sneak + right-click: ")+t.ultimate(),ChatColor.GRAY+description(t,3),
            ChatColor.DARK_GRAY+"Use /abilities for details");
    }
    private String passiveInfo(WeaponType t) {
        return switch(t) {
            case INFERNO -> "Some hits ignite the target.";
            case FROSTBITE -> "Some hits slow the target.";
            case VOID_REAPER -> "Hits grant a short speed boost.";
            case STORMBREAKER -> "Charged melee hit +2 damage (5s cooldown).";
            case NATURES_WRATH -> "Some hits grant regeneration.";
            case CELESTIAL -> "Some hits grant absorption.";
            case PHANTOM_LONGBOW -> "Fully drawn arrows deal 10% more damage.";
        };
    }
    private String description(WeaponType t,int mode) {
        return switch(t) {
            case INFERNO -> mode==1?"A travelling flame blade.":mode==2?"Mark a ground seal; erupts after 0.7s.":"A falling solar core detonates after a warning.";
            case FROSTBITE -> mode==1?"Deploy a crystal mine for 5 seconds.":mode==2?"A 4-second resistance and absorption shell.":"A 4-second blizzard slows foes inside.";
            case VOID_REAPER -> mode==1?"An aimed, long-range rift slash.":mode==2?"Dash and leave an anchor; F again to recall.":"A delayed crossing slash at the aimed spot.";
            case STORMBREAKER -> mode==1?"Piercing-looking arc; strikes the first opponent.":mode==2?"Place a relay: three timed electrical pulses.":"Three marked lightning impacts ahead.";
            case NATURES_WRATH -> mode==1?"A sweeping vine strike pushes enemies.":mode==2?"Plant a 5-second healing bloom.":"Gain healing from PvP hits for 8 seconds.";
            case CELESTIAL -> mode==1?"Reduce the next hostile hit for 5 seconds.":mode==2?"Counter slash, powered by your blocked damage.":"A huge aimed light beam after a warning.";
            case PHANTOM_LONGBOW -> mode==1?"Launch a high-power magical arrow.":mode==2?"Launch a slowing magical arrow.":"Four staggered magical arrows in a fan.";
        };
    }

    private void updateHud() {
        if(!getConfig().getBoolean("ability-hud.enabled",true)) return;
        for(Player p:Bukkit.getOnlinePlayers()) {
            if(hideHud.contains(p.getUniqueId()) || p.isDead()) continue;
            WeaponType t=itemWeapon(p.getInventory().getItemInMainHand());
            if(t==null || getWeapon(p)!=t) continue;
            UUID id=p.getUniqueId();
            int ch=ultimateCharge.getOrDefault(id,0);
            String a=remaining(activeCooldown,id), b=remaining(secondCooldown,id);
            if(t==WeaponType.VOID_REAPER && echoUntil.getOrDefault(id,0L)>System.currentTimeMillis()) b="RECALL";
            String u=ch<100?ch+"%":remaining(ultimateCooldown,id);
            p.sendActionBar(Component.text(t.activeOne()+" "+a+"  |  "+t.activeTwo()+" "+b+"  |  "+t.ultimate()+" "+u));
        }
    }
    private String remaining(Map<UUID,Long> map,UUID id) {
        long d=map.getOrDefault(id,0L)-System.currentTimeMillis();
        return d<=0?"READY":((d+999)/1000)+"s";
    }
    private void clearArts(Player p) {
        UUID id=p.getUniqueId();
        castGeneration.merge(id,1L,Long::sum);
        guardUntil.remove(id); guardEnergy.remove(id); wildUntil.remove(id); stormPassiveUntil.remove(id);
        wildHealed.remove(id); echo.remove(id); echoUntil.remove(id);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { clearArts(e.getPlayer()); hideHud.remove(e.getPlayer().getUniqueId()); }

    // Guard reduces the actual Bukkit damage event instead of adding permanent armor.
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void guard(EntityDamageByEntityEvent e) {
        if(!(e.getEntity() instanceof Player victim)) return;
        Player source=attacker(e);
        if(source==null || !opponent(source,victim) || e.getDamage()<=0) return;
        UUID id=victim.getUniqueId();
        if(getWeapon(victim)==WeaponType.CELESTIAL && guardUntil.getOrDefault(id,0L)>System.currentTimeMillis()) {
            guardUntil.remove(id);
            guardEnergy.put(id,Math.min(5,e.getDamage()*.65));
            e.setDamage(e.getDamage()*.35);
            ring(victim.getLocation().add(0,1,0),Particle.END_ROD,1.25,12);
            victim.playSound(victim.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,1,1.4f);
            victim.sendMessage(ChatColor.GOLD+"Guard blocked! Radiant Counter empowered.");
        }
    }
    private double heal(Player p,double amount) {
        if(p.isDead()) return 0;
        AttributeInstance a=p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if(a==null) return 0;
        double delta=Math.max(0,Math.min(amount,a.getValue()-p.getHealth()));
        if(delta>0) p.setHealth(p.getHealth()+delta);
        return delta;
    }
    private boolean live(Player p,World w,WeaponType type) {
        return p.isOnline()&&!p.isDead()&&p.getWorld().equals(w)&&p.getGameMode()!=GameMode.SPECTATOR&&getWeapon(p)==type;
    }
    private Vector flat(Player p) {
        Vector v=p.getEyeLocation().getDirection().setY(0);
        return v.lengthSquared()<.001?new Vector(0,0,1):v.normalize();
    }
    private Location aimPoint(Player p,double range) {
        Location eye=p.getEyeLocation();
        Vector v=eye.getDirection();
        RayTraceResult trace=p.getWorld().rayTraceBlocks(eye,v,range,FluidCollisionMode.NEVER,true);
        return trace!=null?trace.getHitPosition().toLocation(p.getWorld()):eye.add(v.multiply(range));
    }
    private Location groundPoint(Player p,double range) {
        Location at=aimPoint(p,range);
        if(at.getY()>p.getLocation().getY()+3 || at.getY()<p.getLocation().getY()-4)
            at=p.getLocation().add(flat(p).multiply(range*.75));
        Location start=at.clone().add(0,3,0);
        RayTraceResult down=p.getWorld().rayTraceBlocks(start,new Vector(0,-1,0),7,FluidCollisionMode.NEVER,true);
        if(down!=null) return down.getHitPosition().toLocation(p.getWorld()).add(0,.06,0);
        return at.add(0,.08,0);
    }
    private List<Player> targets(Player p,Location at,double radius) {
        List<Player> list=new ArrayList<>();
        if(!p.getWorld().equals(at.getWorld())) return list;
        for(Entity e:at.getWorld().getNearbyEntities(at,radius,radius,radius)) {
            if(e instanceof Player q && opponent(p,q) && !q.isDead()
                && q.getLocation().add(0,.8,0).distanceSquared(at)<=radius*radius+1.5 && p.hasLineOfSight(q)) list.add(q);
        }
        list.sort(Comparator.comparingDouble(q->q.getLocation().distanceSquared(at)));
        return list.size()>8?new ArrayList<>(list.subList(0,8)):list;
    }
    private Player aimed(Player p,double range,double width) {
        Location eye=p.getEyeLocation();
        Vector v=eye.getDirection();
        Player best=null; double bestDistance=range;
        for(Player q:targets(p,eye,range)) {
            Vector d=q.getLocation().add(0,1,0).toVector().subtract(eye.toVector());
            double projected=d.dot(v);
            if(projected>0 && projected<bestDistance && d.clone().subtract(v.clone().multiply(projected)).lengthSquared()<=width*width) {
                best=q; bestDistance=projected;
            }
        }
        return best;
    }
    private void dots(Location at,Particle particle,int n) {
        if(getConfig().getBoolean("visuals.enabled",true) && at.getWorld()!=null) at.getWorld().spawnParticle(particle,at,Math.min(n,10),.18,.18,.18,.01);
    }
    private void ring(Location center,Particle particle,double radius,int count) {
        if(!getConfig().getBoolean("visuals.enabled",true)) return;
        for(int i=0;i<count;i++) {
            double a=2*Math.PI*i/count;
            center.getWorld().spawnParticle(particle,center.clone().add(Math.cos(a)*radius,.12,Math.sin(a)*radius),1,0,0,0,0);
        }
    }
    private void line(Location a,Location b,Particle particle,int count) {
        if(!getConfig().getBoolean("visuals.enabled",true) || !a.getWorld().equals(b.getWorld())) return;
        Vector delta=b.toVector().subtract(a.toVector());
        for(int i=0;i<=count;i++) a.getWorld().spawnParticle(particle,a.clone().add(delta.clone().multiply(i/(double)count)),1,0,0,0,0);
    }
    private void arc(Player p,Particle particle,double radius) {
        Location eye=p.getLocation().add(0,1,0);
        Vector dir=flat(p);
        for(int i=0;i<11;i++) {
            Vector d=dir.clone().rotateAroundY(Math.toRadians(-70+i*14));
            dots(eye.clone().add(d.multiply(radius)),particle,1);
        }
    }
    private BlockDisplay construct(Location loc,Material material,float scale,long ticks) {
        if(constructs.size()>=48 || !getConfig().getBoolean("visuals.enabled",true)) return null;
        Location at=loc.clone().add(-scale/2,0,-scale/2);
        BlockDisplay d=loc.getWorld().spawn(at,BlockDisplay.class,entity->{
            entity.setBlock(material.createBlockData()); entity.setPersistent(false);
            var transform=entity.getTransformation();
            transform.getScale().set(scale,scale,scale); entity.setTransformation(transform);
            entity.setViewRange(.65f);
        });
        constructs.add(d);
        Bukkit.getScheduler().runTaskLater(this,()->removeConstruct(d),ticks);
        return d;
    }
    private void removeConstruct(BlockDisplay d) { if(d!=null) { constructs.remove(d); if(d.isValid()) d.remove(); } }
    private void after(Player p,WeaponType t,World w,long ticks,Runnable r) {
        long generation=castGeneration.getOrDefault(p.getUniqueId(),0L);
        Bukkit.getScheduler().runTaskLater(this,()->{ if(live(p,w,t)&&castGeneration.getOrDefault(p.getUniqueId(),0L)==generation) r.run(); },ticks);
    }
    private void sound(Location at,Sound sound,float pitch) { at.getWorld().playSound(at,sound,.85f,pitch); }
    private void hitArea(Player p,Location loc,double radius,double damage,Set<UUID> hit,int slowTicks) {
        for(Player q:targets(p,loc,radius)) if(hit.add(q.getUniqueId())&&abilityDamage(p,q,damage)&&slowTicks>0)
            q.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,slowTicks,0));
    }
    private void beam(Player p,Particle particle,double range,double width,double damage,boolean all) {
        Location start=p.getEyeLocation(), end=aimPoint(p,range);
        line(start,end,particle,20);
        if(!all) {
            Player q=aimed(p,range,width);
            if(q!=null) { line(start,q.getLocation().add(0,1,0),particle,12); abilityDamage(p,q,damage); }
            return;
        }
        Vector v=end.toVector().subtract(start.toVector());
        double len=v.length(); if(len<.01) return;
        v.normalize();
        for(Player q:targets(p,start,range)) {
            Vector d=q.getLocation().add(0,1,0).toVector().subtract(start.toVector());
            double x=d.dot(v);
            if(x>0&&x<=len&&d.clone().subtract(v.clone().multiply(x)).lengthSquared()<=width*width) abilityDamage(p,q,damage);
        }
    }
    private boolean recall(Player p) {
        UUID id=p.getUniqueId();
        if(echoUntil.getOrDefault(id,0L)<=System.currentTimeMillis()) return false;
        Location to=echo.remove(id); echoUntil.remove(id);
        if(to==null||!p.getWorld().equals(to.getWorld())||p.getLocation().distanceSquared(to)>144
            ||!to.getBlock().isPassable()||!to.clone().add(0,1,0).getBlock().isPassable()) {
            p.sendMessage("Your anchor is no longer safe."); return true;
        }
        line(p.getLocation().add(0,1,0),to.clone().add(0,1,0),Particle.PORTAL,12);
        if(p.teleport(to)) sound(to,Sound.ENTITY_ENDERMAN_TELEPORT,1.1f);
        return true;
    }
    private void cast(Player p,WeaponType t,int mode) {
        World w=p.getWorld();
        Location here=p.getLocation().clone();
        UUID id=p.getUniqueId();
        switch(t) {
            case INFERNO -> {
                if(mode==1) {
                    Location start=here.clone().add(0,.75,0); Vector dir=flat(p);
                    Set<UUID> hit=new HashSet<>();
                    for(int i=1;i<=6;i++) {
                        final int step=i;
                        after(p,t,w,2L*i,()->{
                            Location at=start.clone().add(dir.clone().multiply(step*1.25));
                            if(!at.getBlock().isPassable()) return;
                            Vector cross=dir.clone().rotateAroundY(Math.PI/2);
                            line(at.clone().subtract(cross.clone().multiply(1.5)),at.clone().add(cross.clone().multiply(1.5)),Particle.FLAME,9);
                            hitArea(p,at,1.65,7,hit,0);
                        });
                    }
                    sound(here,Sound.ENTITY_BLAZE_SHOOT,1.2f);
                } else if(mode==2) {
                    Location seal=groundPoint(p,6);
                    ring(seal,Particle.FLAME,2.4,16); construct(seal,Material.MAGMA_BLOCK,.55f,17);
                    after(p,t,w,7,()->ring(seal,Particle.FLAME,2.4,16));
                    after(p,t,w,14,()->{ring(seal,Particle.LAVA,2.4,16); hitArea(p,seal,2.5,8,new HashSet<>(),0); sound(seal,Sound.ENTITY_GENERIC_EXPLODE,.9f);});
                } else {
                    Location aim=groundPoint(p,9);
                    ring(aim,Particle.FLAME,3.4,20);
                    BlockDisplay core=construct(aim.clone().add(0,6,0),Material.MAGMA_BLOCK,.9f,22);
                    for(int i=1;i<=5;i++) { final int n=i; after(p,t,w,3L*i,()->{
                        Location at=aim.clone().add(0,6-n*1.05,0);
                        if(core!=null&&core.isValid()) core.teleport(at.clone().add(-.45,0,-.45));
                        dots(at,Particle.FLAME,8); ring(aim,Particle.FLAME,3.4,12);
                    }); }
                    after(p,t,w,18,()->{removeConstruct(core); ring(aim,Particle.LAVA,3.4,20); hitArea(p,aim,3.5,12,new HashSet<>(),0); sound(aim,Sound.ENTITY_GENERIC_EXPLODE,.6f);});
                }
            }
            case FROSTBITE -> {
                if(mode==1) {
                    Location at=groundPoint(p,5); BlockDisplay mine=construct(at,Material.PACKED_ICE,.65f,100);
                    Set<UUID> hit=new HashSet<>(); boolean[] triggered={false};
                    for(int i=0;i<10;i++) after(p,t,w,10L*i,()->{
                        if(triggered[0]) return;
                        ring(at,Particle.SNOWFLAKE,1.8,12);
                        if(!targets(p,at,1.8).isEmpty()) {
                            triggered[0]=true; removeConstruct(mine); hitArea(p,at,2.2,8,hit,65);
                            dots(at.clone().add(0,1,0),Particle.SNOWFLAKE,10); sound(at,Sound.BLOCK_GLASS_BREAK,.65f);
                        }
                    });
                } else if(mode==2) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE,80,1));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,80,0));
                    for(int i=0;i<4;i++) after(p,t,w,20L*i,()->ring(p.getLocation(),Particle.SNOWFLAKE,1,12));
                    sound(here,Sound.BLOCK_GLASS_PLACE,.8f);
                } else {
                    Location at=groundPoint(p,6); Set<UUID> hit=new HashSet<>();
                    for(int i=0;i<8;i++) after(p,t,w,10L*i,()->{
                        ring(at,Particle.SNOWFLAKE,4,20); dots(at.clone().add(0,1,0),Particle.SNOWFLAKE,8);
                        hitArea(p,at,4,10,hit,80);
                    });
                    sound(at,Sound.BLOCK_GLASS_BREAK,.6f);
                }
            }
            case VOID_REAPER -> {
                if(mode==1) { beam(p,Particle.PORTAL,10,1.15,9,false); sound(here,Sound.ENTITY_ENDERMAN_TELEPORT,1.5f); }
                else if(mode==2) {
                    echo.put(id,here); echoUntil.put(id,System.currentTimeMillis()+5000);
                    construct(here.clone().add(0,.15,0),Material.CRYING_OBSIDIAN,.5f,100);
                    p.setVelocity(flat(p).multiply(1.4).setY(.25));
                    for(int i=0;i<5;i++) after(p,t,w,20L*i,()->{ if(echoUntil.getOrDefault(id,0L)>System.currentTimeMillis()) ring(here,Particle.PORTAL,1,12);});
                    p.sendMessage(ChatColor.LIGHT_PURPLE+"Press F again within 5 seconds to return.");
                    sound(here,Sound.ENTITY_ENDERMAN_TELEPORT,1);
                } else {
                    Location at=groundPoint(p,8); Vector v=flat(p), cross=v.clone().rotateAroundY(Math.PI/2);
                    ring(at,Particle.PORTAL,3,20);
                    for(int i=0;i<3;i++) after(p,t,w,5L*i,()->{
                        line(at.clone().add(v.clone().multiply(3)).add(0,.85,0),at.clone().subtract(v.clone().multiply(3)).add(0,.85,0),Particle.PORTAL,14);
                        line(at.clone().add(cross.clone().multiply(3)).add(0,.85,0),at.clone().subtract(cross.clone().multiply(3)).add(0,.85,0),Particle.END_ROD,14);
                    });
                    after(p,t,w,15,()->{hitArea(p,at,3,13,new HashSet<>(),20); sound(at,Sound.BLOCK_END_PORTAL_SPAWN,1.2f);});
                }
            }
            case STORMBREAKER -> {
                if(mode==1) { beam(p,Particle.ELECTRIC_SPARK,12,.9,9,false); sound(here,Sound.ITEM_TRIDENT_THUNDER,1.3f); }
                else if(mode==2) {
                    Location node=groundPoint(p,5);
                    construct(node,Material.COPPER_BLOCK,.55f,65);
                    Map<UUID,Integer> times=new HashMap<>();
                    for(int i=1;i<=3;i++) after(p,t,w,i*20L,()->{
                        ring(node,Particle.ELECTRIC_SPARK,3,14);
                        for(Player q:targets(p,node,3)) if(times.getOrDefault(q.getUniqueId(),0)<2) {
                            line(node.clone().add(0,.5,0),q.getLocation().add(0,1,0),Particle.ELECTRIC_SPARK,10);
                            abilityDamage(p,q,5); times.merge(q.getUniqueId(),1,Integer::sum); break;
                        }
                        sound(node,Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.4f);
                    });
                } else {
                    Location mid=groundPoint(p,7); Vector side=flat(p).rotateAroundY(Math.PI/2);
                    Set<UUID> hit=new HashSet<>();
                    for(int i=-1;i<=1;i++) {
                        Location at=mid.clone().add(side.clone().multiply(i*2.6));
                        long delay=14L+(i+1)*6L;
                        ring(at,Particle.ELECTRIC_SPARK,2.1,14);
                        after(p,t,w,delay-6,()->ring(at,Particle.ELECTRIC_SPARK,2.1,14));
                        after(p,t,w,delay,()->{
                            line(at.clone().add(0,7,0),at,Particle.ELECTRIC_SPARK,24);
                            hitArea(p,at,2.2,12,hit,0); sound(at,Sound.ENTITY_LIGHTNING_BOLT_THUNDER,1.2f);
                        });
                    }
                }
            }
            case NATURES_WRATH -> {
                if(mode==1) {
                    arc(p,Particle.VILLAGER_HAPPY,3.4); Vector dir=flat(p);
                    for(Player q:targets(p,here,4)) {
                        Vector d=q.getLocation().toVector().subtract(here.toVector()).setY(0);
                        if(d.lengthSquared()>.01&&dir.dot(d.clone().normalize())>.35&&abilityDamage(p,q,7)) q.setVelocity(d.normalize().multiply(.8).setY(.2));
                    }
                    sound(here,Sound.BLOCK_ROOTED_DIRT_BREAK,.7f);
                } else if(mode==2) {
                    Location at=groundPoint(p,4);
                    construct(at,Material.MOSS_BLOCK,.55f,105);
                    for(int i=0;i<5;i++) after(p,t,w,20L*i,()->{
                        ring(at,Particle.VILLAGER_HAPPY,3,14); dots(at.clone().add(0,.7,0),Particle.COMPOSTER,5);
                        if(p.getLocation().distanceSquared(at)<=10) heal(p,1.6);
                    });
                    sound(at,Sound.BLOCK_GRASS_PLACE,1.3f);
                } else {
                    wildUntil.put(id,System.currentTimeMillis()+8000); wildHealed.put(id,0.0);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,100,1));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,120,0));
                    for(int i=0;i<8;i++) after(p,t,w,20L*i,()->ring(p.getLocation(),Particle.VILLAGER_HAPPY,1.5,12));
                    sound(here,Sound.BLOCK_AMETHYST_BLOCK_CHIME,.8f);
                }
            }
            case CELESTIAL -> {
                if(mode==1) {
                    guardUntil.put(id,System.currentTimeMillis()+5000); guardEnergy.remove(id);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,100,0));
                    for(int i=0;i<5;i++) after(p,t,w,20L*i,()->{if(guardUntil.getOrDefault(id,0L)>System.currentTimeMillis())ring(p.getLocation().add(0,.8,0),Particle.END_ROD,1.3,12);});
                    sound(here,Sound.BLOCK_BEACON_ACTIVATE,1.4f);
                } else if(mode==2) {
                    double energy=guardEnergy.getOrDefault(id,0.0); guardEnergy.remove(id);
                    arc(p,Particle.END_ROD,3.4);
                    Player q=aimed(p,5,1.6);
                    if(q!=null&&abilityDamage(p,q,7+energy)) {
                        Vector push=q.getLocation().toVector().subtract(here.toVector()).setY(0);
                        if(push.lengthSquared()>.01) q.setVelocity(push.normalize().multiply(.8).setY(.2));
                    }
                    sound(here,Sound.BLOCK_BEACON_POWER_SELECT,1.5f);
                } else {
                    Location start=p.getEyeLocation().clone(),end=aimPoint(p,12);
                    line(start,end,Particle.END_ROD,20);
                    Vector direction=end.toVector().subtract(start.toVector());
                    if(direction.lengthSquared()<.01) return;
                    after(p,t,w,7,()->line(start,end,Particle.END_ROD,20));
                    after(p,t,w,14,()->{
                        line(start,end,Particle.END_ROD,30); line(start.clone().add(0,.18,0),end.clone().add(0,.18,0),Particle.END_ROD,24);
                        double len=direction.length(); Vector v=direction.clone().normalize();
                        for(Player q:targets(p,start,12)) {
                            Vector d=q.getLocation().add(0,1,0).toVector().subtract(start.toVector());
                            double x=d.dot(v);
                            if(x>0&&x<=len&&d.clone().subtract(v.clone().multiply(x)).lengthSquared()<2.0) abilityDamage(p,q,14);
                        }
                        sound(end,Sound.BLOCK_BEACON_ACTIVATE,.65f);
                    });
                }
            }
            case PHANTOM_LONGBOW -> {
                Vector v=p.getEyeLocation().getDirection();
                if(mode==1) { phantomArrow(p,v,9,false); sound(here,Sound.ENTITY_ARROW_SHOOT,1.3f); }
                else if(mode==2) { phantomArrow(p,v,6,true); sound(here,Sound.ENTITY_ARROW_SHOOT,.85f); }
                else {
                    Location end=aimPoint(p,15); line(p.getEyeLocation(),end,Particle.PORTAL,16);
                    for(int i=0;i<4;i++) { final int shot=i; after(p,t,w,5L*i,()->{
                        phantomArrow(p,v.clone().rotateAroundY(Math.toRadians(-6+shot*4)),6,false);
                        sound(p.getLocation(),Sound.ENTITY_ARROW_SHOOT,1.1f);
                    });}
                }
            }
        }
    }

    // 1.21.11 equipment components are assigned via vanilla give so the legacy-compatible Paper API
    // can preserve the already-tested class/weapon code. Only operators can issue a set.
    private void giveArmor(Player target,CommandSender sender) {
        int free=0;
        for(ItemStack item:target.getInventory().getStorageContents()) if(item==null||item.getType().isAir()) free++;
        if(free<4) { sender.sendMessage("Target needs four free inventory slots."); return; }
        String[] items={"helmet","chestplate","leggings","boots"};
        String[] slots={"head","chest","legs","feet"};
        for(int i=0;i<items.length;i++) {
            String piece=items[i], name="Soulforged "+Character.toUpperCase(piece.charAt(0))+piece.substring(1);
            String cmd="minecraft:give "+target.getName()+" minecraft:netherite_"+piece+
                "[minecraft:item_model=\"realms:soulforged_"+piece+"\",minecraft:custom_name={text:\""+name+"\",color:\"dark_purple\",italic:false},minecraft:equippable={slot:\""+slots[i]+"\",asset_id:\"realms:soulforged\",equip_sound:\"minecraft:item.armor.equip_netherite\"}] 1";
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),cmd);
        }
        sender.sendMessage("Issued Soulforged armor commands for "+target.getName()+". Verify all four pieces in the inventory.");
    }
}
