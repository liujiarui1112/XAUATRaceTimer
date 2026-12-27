package cn.xauat.racetimer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

record RaceRoute(Cuboid start, NavigableMap<Integer, Cuboid> checkpoints, Cuboid finish) {
    RaceRoute {
        checkpoints = Collections.unmodifiableNavigableMap(new TreeMap<>(checkpoints));
        if (!checkpoints.isEmpty() && checkpoints.firstKey() < 1) {
            throw new IllegalArgumentException("途经点编号必须为正整数");
        }

        List<Region> regions = regions(start, checkpoints, finish);
        for (int i = 0; i < regions.size(); i++) {
            Region region = regions.get(i);
            for (int j = i + 1; j < regions.size(); j++) {
                Region other = regions.get(j);
                if (region.bounds().overlaps(other.bounds())) {
                    throw new IllegalArgumentException(region.name() + "与" + other.name() + "重叠");
                }
            }
        }
    }

    static RaceRoute empty() {
        return new RaceRoute(null, new TreeMap<>(), null);
    }

    String inactiveReason() {
        if (start == null || finish == null || checkpoints.isEmpty()) {
            return "请设置起点、至少一个途经点和终点";
        }
        if (checkpoints.lastKey() != checkpoints.size()) {
            return "途经点编号必须从 1 开始连续";
        }
        String world = start.world();
        if (!world.equals(finish.world())
                || checkpoints.values().stream().anyMatch(region -> !world.equals(region.world()))) {
            return "起点、途经点和终点必须在同一个世界";
        }
        return null;
    }

    List<Cuboid> course() {
        return inactiveReason() == null
                ? regions(start, checkpoints, finish).stream().map(Region::bounds).toList()
                : List.of();
    }

    private static List<Region> regions(Cuboid start, NavigableMap<Integer, Cuboid> checkpoints, Cuboid finish) {
        List<Region> regions = new ArrayList<>();
        if (start != null) {
            regions.add(new Region("起点", start));
        }
        checkpoints.forEach((number, region) -> regions.add(new Region("途经点 " + number, region)));
        if (finish != null) {
            regions.add(new Region("终点", finish));
        }
        return regions;
    }

    private record Region(String name, Cuboid bounds) {
    }
}
