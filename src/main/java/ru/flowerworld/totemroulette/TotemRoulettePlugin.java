package ru.flowerworld.totemroulette;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import java.util.*;
import java.util.regex.*;

public class TotemRoulettePlugin extends JavaPlugin implements Listener {
    private final List<Prize> prizes = new ArrayList<>();
    private final Set<UUID> active = new HashSet<>();
    private static final Pattern HEX = Pattern.compile("&#([A-Fa-f0-9]{6})");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadPrizes();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void loadPrizes() {
        prizes.clear();
        ConfigurationSection sec = getConfig().getConfigurationSection("prizes");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            int ch = sec.getInt(k + ".chance", 10);
            boolean rare = sec.getBoolean(k + ".rare", false);
            Material m = Material.matchMaterial(sec.getString(k + ".material", "STONE"));
            if (m == null) m = Material.STONE;
            ItemStack it = new ItemStack(m);
            ItemMeta meta = it.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(color(sec.getString(k + ".name", k)));
                List<String> lore = new ArrayList<>();
                for (String l : sec.getStringList(k + ".lore")) lore.add(color(l));
                meta.setLore(lore);
                it.setItemMeta(meta);
            }
            prizes.add(new Prize(ch, rare, it, sec.getStringList(k + ".commands")));
        }
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            loadPrizes();
            s.sendMessage(color("&#FBBD08&lFlowerWorld &8» &aПерезагружено!"));
            return true;
        }
        return false;
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        Block top = e.getBlockPlaced();
        Material t = top.getType();
        if (getConfig().getStringList("settings.blacklisted-blocks").contains(t.name())) return;
        Block mid = top.getRelative(0, -1, 0), base = top.getRelative(0, -2, 0);
        if (mid.getType() != t || base.getType() != t) return;

        List<Block> st = new ArrayList<>();
        if (base.getRelative(-1, 0, 0).getType() == t && base.getRelative(1, 0, 0).getType() == t) {
            st.addAll(Arrays.asList(top, mid, base, base.getRelative(-1, 0, 0), base.getRelative(1, 0, 0)));
        } else if (base.getRelative(0, 0, -1).getType() == t && base.getRelative(0, 0, 1).getType() == t) {
            st.addAll(Arrays.asList(top, mid, base, base.getRelative(0, 0, -1), base.getRelative(0, 0, 1)));
        } else return;

        BlockData bd = top.getBlockData();
        Location loc = base.getLocation();
        List<Vector3f> offs = new ArrayList<>();
        for (Block b : st) {
            offs.add(new Vector3f(b.getX() - base.getX(), b.getY() - base.getY(), b.getZ() - base.getZ()));
            b.setType(Material.AIR);
        }
        launch(e.getPlayer(), loc, bd, offs);
    }

    private void launch(Player p, Location loc, BlockData bd, List<Vector3f> offs) {
        World w = loc.getWorld();
        if (w == null) return;
        List<BlockDisplay> ds = new ArrayList<>();
        for (Vector3f o : offs) {
            BlockDisplay d = (BlockDisplay) w.spawnEntity(loc.clone().add(o.x, o.y, o.z), EntityType.BLOCK_DISPLAY);
            d.setBlock(bd);
            d.setTeleportDuration(1);
            ds.add(d);
        }
        double h = getConfig().getDouble("settings.lift-height", 5.0);
        int dur = getConfig().getInt("settings.flight-ticks", 40);

        new BukkitRunnable() {
            int tick = 0;
            @Override
            public void run() {
                if (tick >= dur) {
                    ds.forEach(Entity::remove);
                    Location exp = loc.clone().add(0.5, h + 1.0, 0.5);
                    Firework fw = (Firework) w.spawnEntity(exp, EntityType.FIREWORK_ROCKET);
                    FireworkMeta fm = fw.getFireworkMeta();
                    fm.addEffect(FireworkEffect.builder().withColor(Color.ORANGE, Color.YELLOW).with(FireworkEffect.Type.BALL_LARGE).build());
                    fw.setFireworkMeta(fm);
                    fw.detonate();
                    if (p.isOnline()) openGui(p);
                    cancel();
                    return;
                }
                double pr = (double) tick / dur, y = h * pr;
                float ang = (float) (pr * java.lang.Math.PI * 2);
                for (int i = 0; i < ds.size(); i++) {
                    Vector3f o = offs.get(i);
                    float rx = (float) (o.x * java.lang.Math.cos(ang) - o.z * java.lang.Math.sin(ang));
                    float rz = (float) (o.x * java.lang.Math.sin(ang) + o.z * java.lang.Math.cos(ang));
                    ds.get(i).teleport(loc.clone().add(0.5 + rx, y + o.y, 0.5 + rz));
                    ds.get(i).setTransformation(new Transformation(new Vector3f(-0.5f, 0f, -0.5f), new AxisAngle4f(-ang, 0f, 1f, 0f), new Vector3f(1f, 1f, 1f), new AxisAngle4f(0f, 0f, 1f, 0f)));
                }
                w.spawnParticle(Particle.FLAME, loc.clone().add(0.5, y, 0.5), 5, 0.2, 0.1, 0.2, 0.02);
                tick++;
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void openGui(Player p) {
        if (prizes.isEmpty()) return;
        String title = color(getConfig().getString("settings.gui-title", "&#FBBD08&lРулетка FlowerWorld"));
        Inventory inv = Bukkit.createInventory(null, 27, title);
        ItemStack gl = new ItemStack(Material.BLACK_STAINED_GLASS_PANE), hp = new ItemStack(Material.HOPPER);
        for (int i = 0; i < 27; i++) if (i < 9 || i > 17) inv.setItem(i, gl);
        inv.setItem(4, hp);
        inv.setItem(22, hp);

        List<Prize> tape = new ArrayList<>();
        for (int i = 0; i < 45; i++) tape.add(pick());
        active.add(p.getUniqueId());
        p.openInventory(inv);

        new BukkitRunnable() {
            int step = 0, dc = 0, cd = 1;
            @Override
            public void run() {
                if (!p.isOnline()) { active.remove(p.getUniqueId()); cancel(); return; }
                if (++dc < cd) return;
                dc = 0;
                for (int s = 9; s <= 17; s++) inv.setItem(s, tape.get(step + s - 9).item);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.5f);
                if (++step > 20) cd = 2;
                if (step > 28) cd = 4;
                if (step > 32) cd = 7;
                if (step > 35) {
                    Prize won = tape.get(39);
                    active.remove(p.getUniqueId());
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                    for (String cmd : won.cmds) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
                    String pn = won.item.getItemMeta().getDisplayName();
                    p.sendMessage(color("&#FBBD08&lFlowerWorld &8» &fВы выиграли: " + pn));
                    if (won.rare && getConfig().getBoolean("settings.announce-rare", true))
                        Bukkit.broadcastMessage(color("&#FBBD08&lFlowerWorld &8» &fИгрок &#FBBD08" + p.getName() + " &fвыбил " + pn + " &fв рулетке! &7(mc.flowerworld.fun)"));
                    Bukkit.getScheduler().runTaskLater(TotemRoulettePlugin.this, () -> { if (p.getOpenInventory().getTopInventory().equals(inv)) p.closeInventory(); }, 40L);
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (active.contains(e.getWhoClicked().getUniqueId()) || e.getView().getTitle().equals(color(getConfig().getString("settings.gui-title", "")))) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTitle().equals(color(getConfig().getString("settings.gui-title", "")))) e.setCancelled(true);
    }

    private Prize pick() {
        int tot = prizes.stream().mapToInt(p -> p.chance).sum(), r = new java.util.Random().nextInt(java.lang.Math.max(1, tot)), cur = 0;
        for (Prize p : prizes) if (r < (cur += p.chance)) return p;
        return prizes.get(0);
    }

    private String color(String t) {
        Matcher m = HEX.matcher(t);
        StringBuilder b = new StringBuilder();
        while (m.find()) m.appendReplacement(b, net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString());
        return ChatColor.translateAlternateColorCodes('&', m.appendTail(b).toString());
    }

    private record Prize(int chance, boolean rare, ItemStack item, List<String> cmds) {}
}
