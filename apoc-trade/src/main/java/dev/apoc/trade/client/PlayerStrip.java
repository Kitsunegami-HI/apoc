package dev.apoc.trade.client;

/**
 * Where the player's grids go in a trade screen ({@link PlayerGrids}). With neither a rig nor a backpack worn it is the
 * inventory's grid alone, unnamed, as trade screens always had it. With either, where there is room, all three lie in a
 * row along the bottom, each under its name: the inventory's, the rig's (four to a row, or three to leave room for the
 * backpack), the backpack's (nine to a row). Where there is not (the narrowest windows), the inventory's stays alone at
 * the bottom and the rig and the backpack go in a column right of the whole screen, the backpack under the rig, as many
 * to a row as the column has room for; the rest of the screen is laid out in what is left of it.
 *
 * @param width        how wide the bottom part is (the inventory's grid, and in a row the rig's and the backpack's)
 * @param height       how high
 * @param named        whether the inventory's grid is under its name (in a row)
 * @param rigX         where the rig's grid is: from the bottom part's top left in a row, from the column's in a column;
 *                     {@code rigColumns} 0 for none
 * @param packX        where the backpack's is, the same; {@code packColumns} 0 for none
 * @param columnWidth  how wide the column is; 0 for none (all of it in a row, or nothing worn)
 * @param columnHeight how high
 */
record PlayerStrip(int width, int height, boolean named, int rigX, int rigY, int rigColumns, int packX, int packY, int packColumns,
                   int columnWidth, int columnHeight) {
    /** The line a name takes over its grid. */
    static final int NAME = 11;
    private static final int RIG_COLUMNS = 4, PACK_COLUMNS = 9, NARROWEST_RIG = 3;

    /**
     * For a rig of {@code rigCells} and a backpack of {@code packCells} (0 for none), in {@code room} pixels across, slots
     * {@code slot} pixels, the inventory's grid {@code inventoryHeight} high, {@code gap} between grids.
     */
    static PlayerStrip of(int rigCells, int packCells, int room, int slot, int inventoryHeight, int gap) {
        int inventoryWidth = 9 * slot;
        rigCells = Math.max(0, rigCells);
        packCells = Math.max(0, packCells);
        if (rigCells == 0 && packCells == 0) return new PlayerStrip(inventoryWidth, inventoryHeight, false, 0, 0, 0, 0, 0, 0, 0, 0);
        int left = inventoryWidth + gap, free = room - left;
        int rigColumns = Math.min(RIG_COLUMNS, rigCells), packColumns = Math.min(PACK_COLUMNS, packCells);
        if (rigCells > 0 && packCells > 0 && rigColumns * slot + gap + packColumns * slot > free) {
            rigColumns = Math.min(rigColumns, (free - gap - packColumns * slot) / slot);
        }
        int across = (rigCells > 0 ? rigColumns * slot : 0) + (rigCells > 0 && packCells > 0 ? gap : 0) + packColumns * slot;
        if ((rigCells == 0 || rigColumns >= Math.min(NARROWEST_RIG, rigCells)) && across <= free) {
            int packX = rigCells > 0 ? left + rigColumns * slot + gap : left;
            int height = NAME + Math.max(inventoryHeight, Math.max(rows(rigCells, rigColumns), rows(packCells, packColumns)) * slot);
            int width = packCells > 0 ? packX + packColumns * slot : left + rigColumns * slot;
            return new PlayerStrip(width, height, true, left, NAME, rigColumns, packX, NAME, packColumns, 0, 0);
        }
        int columns = Math.max(1, free / slot);
        rigColumns = Math.min(Math.min(RIG_COLUMNS, rigCells), columns);
        packColumns = Math.min(Math.min(PACK_COLUMNS, packCells), columns);
        int packY = rigCells > 0 ? NAME + rows(rigCells, rigColumns) * slot + gap + NAME : NAME;
        int columnHeight = packCells > 0 ? packY + rows(packCells, packColumns) * slot : NAME + rows(rigCells, rigColumns) * slot;
        return new PlayerStrip(inventoryWidth, inventoryHeight, false, 0, NAME, rigColumns, 0, packY, packColumns,
                Math.max(rigColumns, packColumns) * slot, columnHeight);
    }

    /** Whether the rig and the backpack are in a column right of the screen. */
    boolean column() {
        return columnWidth > 0;
    }

    static int rows(int cells, int columns) {
        return cells <= 0 || columns <= 0 ? 0 : (cells + columns - 1) / columns;
    }
}
