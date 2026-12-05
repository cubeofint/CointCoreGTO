package Crazer.cubeofinterest.cointcoregto.building;

/** Pure inclusive cuboid arithmetic. No world access and no overflowing volume multiplication. */
record BuildingRegion(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int volume) {
    static BuildingRegion between(int x1, int y1, int z1, int x2, int y2, int z2, int limit) {
        if (limit < 1 || limit > 32768) throw new IllegalArgumentException("Некорректный лимит выделения");
        int[] min = {Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2)};
        int[] max = {Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)};
        long volume = 1;
        for (int axis = 0; axis < 3; axis++) {
            long length = (long) max[axis] - min[axis] + 1;
            if (volume > limit / length) {
                throw new IllegalArgumentException("Выделение превышает лимит " + limit + " блоков");
            }
            volume *= length;
        }
        return new BuildingRegion(min[0], min[1], min[2], max[0], max[1], max[2], (int) volume);
    }

    int x(int index) {
        checkIndex(index);
        return minX + index % width();
    }

    int y(int index) {
        checkIndex(index);
        return minY + index / (width() * depth());
    }

    int z(int index) {
        checkIndex(index);
        return minZ + index / width() % depth();
    }

    private int width() { return (int) ((long) maxX - minX + 1); }
    private int depth() { return (int) ((long) maxZ - minZ + 1); }

    private void checkIndex(int index) {
        if (index < 0 || index >= volume) throw new IndexOutOfBoundsException(index);
    }
}
