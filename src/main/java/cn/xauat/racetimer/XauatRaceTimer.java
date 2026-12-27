package cn.xauat.racetimer;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class XauatRaceTimer extends JavaPlugin implements Listener {
    private static final Title.Times TITLE_TIMES = Title.Times.times(
            Duration.ofMillis(100), Duration.ofSeconds(2), Duration.ofMillis(400));
    private static final Title WRONG_ROUTE = Title.title(
            Component.text("路线错误", NamedTextColor.RED), Component.empty(), TITLE_TIMES);

    private final Map<UUID, Run> runs = new HashMap<>();
    private RouteFile routeFile;
    private RaceRoute route;
    private List<Cuboid> course = List.of();

    @Override
    public void onEnable() {
        routeFile = new RouteFile(getDataFolder().toPath().resolve("route.yml"));
        try {
            route = routeFile.load();
            course = route.course();
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException failure) {
            getLogger().log(Level.SEVERE, "无法读取 route.yml", failure);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        RaceSetup setup = new RaceSetup(this);
        PluginCommand command = getCommand("xauatrace");
        command.setExecutor(setup);
        command.setTabCompleter(setup);
        getServer().getPluginManager().registerEvents(setup, this);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        runs.clear();
    }

    RaceRoute route() {
        return route;
    }

    void saveRoute(RaceRoute updated) throws IOException {
        if (route.equals(updated)) {
            return;
        }
        routeFile.save(updated);
        route = updated;
        course = updated.course();
        for (UUID playerId : runs.keySet()) {
            Player player = getServer().getPlayer(playerId);
            if (player != null) {
                player.sendMessage(Component.text("路线已修改，计时已取消。", NamedTextColor.YELLOW));
            }
        }
        runs.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (course.isEmpty() || event instanceof PlayerTeleportEvent) {
            return;
        }
        Player player = event.getPlayer();
        Location fromLocation = event.getFrom();
        Location toLocation = event.getTo();
        if (toLocation == null || !event.hasChangedPosition() || player.isDead()
                || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }

        Cuboid start = course.getFirst();
        String world = fromLocation.getWorld().getName();
        if (!world.equals(start.world()) || !toLocation.getWorld().getName().equals(world)) {
            runs.remove(player.getUniqueId());
            return;
        }
        TrackPoint from = new TrackPoint(world, fromLocation.getX(), fromLocation.getY(), fromLocation.getZ());
        TrackPoint to = new TrackPoint(world, toLocation.getX(), toLocation.getY(), toLocation.getZ());
        double startEntry = start.entryFraction(from, to);
        UUID playerId = player.getUniqueId();
        if (Double.isNaN(startEntry) && !runs.containsKey(playerId)) {
            return;
        }

        // Detect crossings along the movement segment, including fast elytra passes.
        List<Crossing> crossings = new ArrayList<>();
        if (!Double.isNaN(startEntry)) {
            crossings.add(new Crossing(0, startEntry));
        }
        for (int gate = 1; gate < course.size(); gate++) {
            double entry = course.get(gate).entryFraction(from, to);
            if (!Double.isNaN(entry)) {
                crossings.add(new Crossing(gate, entry));
            }
        }
        if (crossings.isEmpty()) {
            return;
        }
        crossings.sort(Comparator.comparingDouble(Crossing::fraction));
        long now = System.nanoTime();
        for (Crossing crossing : crossings) {
            if (!visit(player, playerId, crossing.gate(), now)) {
                break;
            }
        }
    }

    private boolean visit(Player player, UUID playerId, int gate, long now) {
        if (gate == 0) {
            runs.put(playerId, new Run(now, 1));
            player.sendActionBar(Component.text("开始计时", NamedTextColor.GREEN));
            return true;
        }
        Run run = runs.get(playerId);
        if (run == null) {
            return true;
        }
        if (gate != run.nextGate()) {
            runs.remove(playerId);
            player.showTitle(WRONG_ROUTE);
            return false;
        }
        int finish = course.size() - 1;
        if (gate == finish) {
            runs.remove(playerId);
            String elapsed = formatTime(now - run.startedAt());
            player.showTitle(Title.title(Component.text("计时完成", NamedTextColor.GREEN),
                    Component.text(elapsed, NamedTextColor.WHITE), TITLE_TIMES));
            player.sendMessage(Component.text("完赛用时 " + elapsed, NamedTextColor.GREEN));
            return false;
        }
        runs.put(playerId, new Run(run.startedAt(), gate + 1));
        player.sendActionBar(Component.text("途经点 " + gate + "/" + (finish - 1), NamedTextColor.GREEN));
        return true;
    }

    private static String formatTime(long nanos) {
        long millis = TimeUnit.NANOSECONDS.toMillis(nanos);
        return String.format(Locale.ROOT, "%d:%02d.%03d", millis / 60_000, millis / 1_000 % 60, millis % 1_000);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (runs.remove(event.getPlayer().getUniqueId()) != null) {
            event.getPlayer().sendActionBar(Component.text("已传送，计时取消", NamedTextColor.YELLOW));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        runs.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        if (event.getNewGameMode() == GameMode.SPECTATOR) {
            runs.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        runs.remove(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        runs.remove(event.getPlayer().getUniqueId());
    }

    private record Crossing(int gate, double fraction) {
    }

    private record Run(long startedAt, int nextGate) {
    }
}
