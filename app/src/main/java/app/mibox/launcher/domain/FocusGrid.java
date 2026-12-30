package app.mibox.launcher.domain;

/**
 * Pure-JVM 2D D-pad grid navigation math for TV card grids (Featured, All Apps, Theme Picker).
 * Handles partial last rows cleanly so D-pad navigation never dead-ends or escapes unexpectedly.
 */
public final class FocusGrid {

    public static final int NONE = -1;

    private FocusGrid() {}

    /** Left neighbor index on the same row, or {@link #NONE} if already in column 0. */
    public static int left(int index, int cols) {
        if (index < 0 || cols <= 0) return NONE;
        return (index % cols) > 0 ? index - 1 : NONE;
    }

    /** Right neighbor index on the same row, or {@link #NONE} if at row end or last item. */
    public static int right(int index, int count, int cols) {
        if (index < 0 || cols <= 0 || index + 1 >= count) return NONE;
        return (index % cols) < cols - 1 ? index + 1 : NONE;
    }

    /** Up neighbor index in the previous row, or {@link #NONE} if on row 0. */
    public static int up(int index, int cols) {
        if (index < 0 || cols <= 0) return NONE;
        return index >= cols ? index - cols : NONE;
    }

    /**
     * Down neighbor index in the next row: jumps to {@code index + cols} when present,
     * falls back to the last item on a partial final row when another row exists below,
     * or returns {@link #NONE} when already on the last row.
     */
    public static int down(int index, int count, int cols) {
        if (index < 0 || count <= 0 || cols <= 0 || index >= count) return NONE;
        int row = index / cols;
        int lastRow = (count - 1) / cols;
        if (row >= lastRow) return NONE;
        int direct = index + cols;
        return direct < count ? direct : count - 1;
    }
}
