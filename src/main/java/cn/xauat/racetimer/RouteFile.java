package cn.xauat.racetimer;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.TreeMap;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class RouteFile {
    private final Path path;

    RouteFile(Path path) {
        this.path = path;
    }

    RaceRoute load() throws IOException, InvalidConfigurationException {
        if (Files.notExists(path)) {
            return RaceRoute.empty();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(path.toFile());
        TreeMap<Integer, Cuboid> checkpoints = new TreeMap<>();
        ConfigurationSection section = getSection(yaml, "checkpoints");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                int number = Integer.parseInt(key);
                if (checkpoints.putIfAbsent(number, readRegion(section, key)) != null) {
                    throw new IllegalArgumentException("重复的途经点编号 " + number);
                }
            }
        }
        return new RaceRoute(readRegion(yaml, "start"), checkpoints, readRegion(yaml, "finish"));
    }

    void save(RaceRoute route) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        writeRegion(yaml, "start", route.start());
        route.checkpoints().forEach((number, region) -> writeRegion(yaml, "checkpoints." + number, region));
        writeRegion(yaml, "finish", route.finish());
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "route-", ".yml");
        try {
            yaml.save(temporary.toFile());
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static ConfigurationSection getSection(ConfigurationSection parent, String key) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null && parent.contains(key)) {
            throw new IllegalArgumentException("区域配置格式错误：" + key);
        }
        return section;
    }

    private static Cuboid readRegion(ConfigurationSection parent, String key) {
        ConfigurationSection region = getSection(parent, key);
        if (region == null) {
            return null;
        }
        String world = region.getString("world");
        List<Integer> min = readCorner(region, "min");
        List<Integer> max = readCorner(region, "max");
        if (world == null) {
            throw new IllegalArgumentException("区域缺少世界：" + region.getCurrentPath());
        }
        return new Cuboid(world, min.get(0), min.get(1), min.get(2), max.get(0), max.get(1), max.get(2));
    }

    private static List<Integer> readCorner(ConfigurationSection region, String key) {
        List<?> values = region.getList(key);
        if (values == null || values.size() != 3 || values.stream().anyMatch(value -> !(value instanceof Integer))) {
            throw new IllegalArgumentException("区域坐标格式错误：" + region.getCurrentPath() + "." + key);
        }
        return region.getIntegerList(key);
    }

    private static void writeRegion(YamlConfiguration yaml, String path, Cuboid region) {
        if (region != null) {
            yaml.set(path + ".world", region.world());
            yaml.set(path + ".min", List.of(region.minX(), region.minY(), region.minZ()));
            yaml.set(path + ".max", List.of(region.maxX(), region.maxY(), region.maxZ()));
        }
    }
}
