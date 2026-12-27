package cn.xauat.racetimer;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

final class RaceSetup implements Listener, CommandExecutor, TabCompleter {
    private static final String ADMIN = "xauatracetimer.admin";
    private static final List<String> COMMANDS = List.of("wand", "pos1", "pos2", "set", "remove", "list");
    private static final List<String> REGIONS = List.of("start", "checkpoint", "finish");
    private final XauatRaceTimer plugin;
    private final NamespacedKey wandKey;
    private final Map<UUID, Selection> selections = new HashMap<>();

    RaceSetup(XauatRaceTimer plugin) {
        this.plugin = plugin;
        wandKey = new NamespacedKey(plugin, "region_wand");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("/xauatrace wand | pos1 [x y z] | pos2 [x y z] | list"));
            sender.sendMessage(Component.text("/xauatrace set/remove start | checkpoint <编号> | finish"));
            return true;
        }
        try {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "wand" -> giveWand(player(sender));
                case "pos1", "pos2" -> selectPosition(player(sender), args);
                case "set", "remove" -> editRegion(sender, args, args[0].equalsIgnoreCase("set"));
                case "list" -> listRegions(sender);
                default -> throw new IllegalArgumentException("输入 /xauatrace 查看用法");
            }
        } catch (IllegalArgumentException failure) {
            sender.sendMessage(Component.text(failure.getMessage(), NamedTextColor.RED));
        } catch (IOException failure) {
            sender.sendMessage(Component.text("路线保存失败，请查看服务端日志。", NamedTextColor.RED));
            plugin.getLogger().log(Level.SEVERE, "无法保存 route.yml", failure);
        }
        return true;
    }

    private static Player player(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        throw new IllegalArgumentException("请在游戏中执行此命令");
    }

    private void giveWand(Player player) {
        if (player.getInventory().firstEmpty() < 0) {
            throw new IllegalArgumentException("请先在背包中腾出一个空位");
        }
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        wand.editMeta(meta -> {
            meta.displayName(Component.text("计时区域框选工具", NamedTextColor.GOLD));
            meta.lore(List.of(Component.text("左键方块选角点 1，右键方块选角点 2")));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        });
        player.getInventory().addItem(wand);
        player.sendMessage(Component.text("已领取框选工具。左键选角点 1，右键选角点 2。", NamedTextColor.GREEN));
    }

    private void selectPosition(Player player, String[] args) {
        Location location = player.getLocation();
        Corner corner;
        if (args.length == 1) {
            corner = new Corner(player.getWorld().getName(), location.getBlockX(), location.getBlockY(),
                    location.getBlockZ());
        } else if (args.length == 4) {
            try {
                corner = new Corner(player.getWorld().getName(), Integer.parseInt(args[1]),
                        Integer.parseInt(args[2]), Integer.parseInt(args[3]));
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("请输入三个整数方块坐标");
            }
        } else {
            throw new IllegalArgumentException("用法 /xauatrace " + args[0] + " [x y z]");
        }
        select(player, args[0].equalsIgnoreCase("pos1"), corner);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        ItemStack item = event.getItem();
        if (block == null || item == null || event.getHand() != EquipmentSlot.HAND
                || !event.getPlayer().hasPermission(ADMIN)
                || !item.getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE)) {
            return;
        }
        Action action = event.getAction();
        if (action == Action.LEFT_CLICK_BLOCK || action == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            select(event.getPlayer(), action == Action.LEFT_CLICK_BLOCK,
                    new Corner(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        selections.remove(event.getPlayer().getUniqueId());
    }

    private void select(Player player, boolean first, Corner corner) {
        Selection previous = selections.getOrDefault(player.getUniqueId(), new Selection(null, null));
        Selection updated = first ? new Selection(corner, previous.second()) : new Selection(previous.first(), corner);
        selections.put(player.getUniqueId(), updated);
        player.sendMessage(Component.text("已选角点 %d：%s [%d, %d, %d]"
                .formatted(first ? 1 : 2, corner.world(), corner.x(), corner.y(), corner.z()), NamedTextColor.GREEN));
    }

    private void editRegion(CommandSender sender, String[] args, boolean set) throws IOException {
        String region = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        boolean checkpoint = region.equals("checkpoint");
        if (!REGIONS.contains(region) || args.length != (checkpoint ? 3 : 2)) {
            throw new IllegalArgumentException("用法 /xauatrace " + args[0] + " start | checkpoint <编号> | finish");
        }
        int number = checkpoint ? checkpointNumber(args[2]) : 0;
        Cuboid bounds = null;
        if (set) {
            Selection selection = selections.get(player(sender).getUniqueId());
            if (selection == null || selection.first() == null || selection.second() == null) {
                throw new IllegalArgumentException("请先框选两个角点");
            }
            bounds = selection.bounds();
        }

        RaceRoute current = plugin.route();
        Cuboid start = current.start();
        Cuboid finish = current.finish();
        TreeMap<Integer, Cuboid> checkpoints = new TreeMap<>(current.checkpoints());
        String name;
        switch (region) {
            case "start" -> {
                start = bounds;
                name = "起点";
            }
            case "finish" -> {
                finish = bounds;
                name = "终点";
            }
            default -> {
                name = "途经点 " + number;
                if (set) {
                    checkpoints.put(number, bounds);
                } else {
                    checkpoints.remove(number);
                }
            }
        }
        RaceRoute updated = new RaceRoute(start, checkpoints, finish);
        plugin.saveRoute(updated);
        String message = set ? "已设置" + name + " " + bounds.description() : "已移除" + name;
        sender.sendMessage(Component.text(message, NamedTextColor.GREEN));
        showStatus(sender, updated);
    }

    private static int checkpointNumber(String argument) {
        try {
            int number = Integer.parseInt(argument);
            if (number > 0) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // The same range error applies to unparseable and nonpositive values.
        }
        throw new IllegalArgumentException("途经点编号必须为正整数");
    }

    private void listRegions(CommandSender sender) {
        RaceRoute route = plugin.route();
        showRegion(sender, "起点", route.start());
        route.checkpoints().forEach((number, region) -> showRegion(sender, "途经点 " + number, region));
        showRegion(sender, "终点", route.finish());
        showStatus(sender, route);
    }

    private static void showRegion(CommandSender sender, String name, Cuboid bounds) {
        sender.sendMessage(Component.text(name + "  " + (bounds == null ? "未设置" : bounds.description())));
    }

    private static void showStatus(CommandSender sender, RaceRoute route) {
        String reason = route.inactiveReason();
        sender.sendMessage(reason == null
                ? Component.text("路线已启用。", NamedTextColor.GREEN)
                : Component.text("路线待配置。" + reason + "。", NamedTextColor.YELLOW));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            return List.of();
        }
        List<String> options = List.of();
        if (args.length == 1) {
            options = COMMANDS;
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("remove"))) {
            options = REGIONS;
        } else if (args.length == 3 && args[1].equalsIgnoreCase("checkpoint")) {
            if (args[0].equalsIgnoreCase("remove")) {
                options = plugin.route().checkpoints().keySet().stream().map(String::valueOf).toList();
            } else if (args[0].equalsIgnoreCase("set")) {
                var checkpoints = plugin.route().checkpoints();
                int next = 1;
                while (checkpoints.containsKey(next)) {
                    next++;
                }
                options = List.of(String.valueOf(next));
            }
        }
        if (options.isEmpty()) {
            return options;
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.startsWith(prefix)).toList();
    }

    private record Corner(String world, int x, int y, int z) {
    }

    private record Selection(Corner first, Corner second) {
        Cuboid bounds() {
            if (!first.world().equals(second.world())) {
                throw new IllegalArgumentException("两个角点必须在同一个世界");
            }
            return new Cuboid(first.world(),
                    Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), Math.min(first.z(), second.z()),
                    Math.max(first.x(), second.x()), Math.max(first.y(), second.y()), Math.max(first.z(), second.z()));
        }
    }
}
