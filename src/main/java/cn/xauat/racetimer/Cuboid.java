package cn.xauat.racetimer;

record Cuboid(String world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    Cuboid {
        if (world.isBlank() || minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("无效的世界或区域边界");
        }
    }

    boolean overlaps(Cuboid other) {
        return world.equals(other.world)
                && minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    // A selected max block extends up to, but excludes, its far face.
    double entryFraction(TrackPoint from, TrackPoint to) {
        if (!world.equals(from.world()) || !world.equals(to.world()) || contains(from)) {
            return Double.NaN;
        }
        double[] interval = {0.0, 1.0};
        if (!clip(from.x(), to.x(), minX, maxX + 1.0, interval)
                || !clip(from.y(), to.y(), minY, maxY + 1.0, interval)
                || !clip(from.z(), to.z(), minZ, maxZ + 1.0, interval)) {
            return Double.NaN;
        }
        // Ignore a segment that only grazes an edge without entering the area.
        return interval[0] < interval[1] || contains(to) ? interval[0] : Double.NaN;
    }

    private boolean contains(TrackPoint point) {
        return point.x() >= minX && point.x() < maxX + 1.0
                && point.y() >= minY && point.y() < maxY + 1.0
                && point.z() >= minZ && point.z() < maxZ + 1.0;
    }

    private static boolean clip(double from, double to, double min, double max, double[] interval) {
        double delta = to - from;
        if (delta == 0.0) {
            return from >= min && from < max;
        }

        double near = (min - from) / delta;
        double far = (max - from) / delta;
        interval[0] = Math.max(interval[0], Math.min(near, far));
        interval[1] = Math.min(interval[1], Math.max(near, far));
        return interval[0] <= interval[1];
    }

    String description() {
        return "%s [%d, %d, %d] → [%d, %d, %d]"
                .formatted(world, minX, minY, minZ, maxX, maxY, maxZ);
    }
}
