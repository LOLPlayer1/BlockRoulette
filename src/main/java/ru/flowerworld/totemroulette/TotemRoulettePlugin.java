package ru.flowerworld.totemroulette;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import java.util.*;
import java.util.regex.*;

public class TotemRoulettePlugin extends JavaPlugin implements Listener {
    private final List<Prize> prizes = new ArrayList<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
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
            String group = sec.getString(k + ".donate-group", "");
            String name = color(sec.getString(k + ".name", k));
            prizes.add(new Prize(ch, rare, group, name, sec.getStringList(k + ".commands")));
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

        Player p = e.getPlayer();
        long cdSec = getConfig().getLong("settings.cooldown-seconds", 500);
        if (cdSec > 0 && cooldowns.containsKey(p.getUniqueId())) {
            long left = (cooldowns.get(p.getUniqueId()) + cdSec * 1000L) - System.currentTimeMillis();
            if (left > 0) {
                long sec = (left / 1000L) + 1;
                long min = sec / 60;
                long remSec = sec % 60;
                String timeStr = min > 0 ? min + " мин. " + remSec + " сек." : remSec + " сек.";
                p.sendMessage(color("&#FBBD08&lFlowerWorld &8» &cРулетка на перезарядке! Подождите ещё &e" + timeStr));
                p.sendTitle(color("&c&lПЕРЕЗАРЯДКА"), color("&7Подождите ещё &e" + timeStr), 0, 35, 10);
                return;
            }
        }
        cooldowns.put(p.getUniqueId(), System.currentTimeMillis());

        BlockData bd = top.getBlockData();
        Location loc = base.getLocation();
        List<Vector3f> offs = new ArrayList<>();
        for (Block b : st) {
            offs.add(new Vector3f(b.getX() - base.getX(), b.getY() - base.getY(), b.getZ() - base.getZ()));
            b.setType(Material.AIR);
        }
        launch(p, loc, bd, offs);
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
                    if (p.isOnline()) spinTitle(p);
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

    private List<Prize> getAvailablePrizes(Player p) {
        List<String> order = getConfig().getStringList("settings.donate-order");
        int playerRank = -1;
        for (int i = 0; i < order.size(); i++) {
            if (p.hasPermission("group." + order.get(i).toLowerCase())) {
                playerRank = i;
            }
        }
        List<Prize> available = new ArrayList<>();
        for (Prize pr : prizes) {
            if (pr.group == null || pr.group.isEmpty()) {
                available.add(pr);
            } else {
                int prizeRank = order.indexOf(pr.group.toLowerCase());
                if (prizeRank > playerRank) {
                    available.add(pr);
                }
            }
        }
        return available.isEmpty() ? prizes : available;
    }

    private void spinTitle(Player p) {
        List<Prize> pool = getAvailablePrizes(p);
        if (pool.isEmpty()) return;

        new BukkitRunnable() {
            int step = 0, dc = 0, cd = 1;
            Prize current = pick(pool);

            @Override
            public void run() {
                if (!p.isOnline()) { cancel(); return; }
                if (++dc < cd) return;
                dc = 0;

                current = pick(pool);
                p.sendTitle(current.name, color("&7mc.flowerworld.fun"), 0, 15, 5);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.5f);

                if (++step > 18) cd = 2;
                if (step > 25) cd = 4;
                if (step > 29) cd = 7;

                if (step > 32) {
                    p.sendTitle(current.name, color("&#FBBD08Ваш выигрыш!"), 5, 50, 15);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                    for (String cmd : current.cmds) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
                    }
                    p.sendMessage(color("&#FBBD08&lFlowerWorld &8» &fВы выиграли: " + current.name));
                    if (current.rare && getConfig().getBoolean("settings.announce-rare", true)) {
                        Bukkit.broadcastMessage(color("&#FBBD08&lFlowerWorld &8» &fИгрок &#FBBD08" + p.getName() + " &fвыбил " + current.name + " &fв рулетке! &7(mc.flowerworld.fun)"));
                    }
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private Prize pick(List<Prize> list) {
        int tot = list.stream().mapToInt(pr -> pr.chance).sum();
        int r = new java.util.Random().nextInt(java.lang.Math.max(1, tot));
        int cur = 0;
        for (Prize pr : list) if (r < (cur += pr.chance)) return pr;
        return list.get(0);
    }

    private String color(String t) {
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            t = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(null, t);
        }
        Matcher m = HEX.matcher(t);
        StringBuilder b = new StringBuilder();
        while (m.find()) m.appendReplacement(b, net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString());
        return ChatColor.translateAlternateColorCodes('&', m.appendTail(b).toString());
    }

    private record Prize(int chance, boolean rare, String group, String name, List<String> cmds) {}
}

