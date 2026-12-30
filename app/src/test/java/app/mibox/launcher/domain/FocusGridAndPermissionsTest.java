package app.mibox.launcher.domain;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FocusGridAndPermissionsTest {

    @Test
    public void focusGridHandlesFullAndPartialLastRows() {
        // 10 items in 3 columns:
        // [0, 1, 2]
        // [3, 4, 5]
        // [6, 7, 8]
        // [9]
        assertEquals(FocusGrid.NONE, FocusGrid.left(0, 3));
        assertEquals(0, FocusGrid.left(1, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.left(3, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.left(-1, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.left(1, 0));

        assertEquals(1, FocusGrid.right(0, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.right(2, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.right(9, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.right(-1, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.right(0, 10, 0));

        assertEquals(FocusGrid.NONE, FocusGrid.up(0, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.up(2, 3));
        assertEquals(0, FocusGrid.up(3, 3));
        assertEquals(6, FocusGrid.up(9, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.up(-1, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.up(3, 0));

        assertEquals(3, FocusGrid.down(0, 10, 3));
        assertEquals(9, FocusGrid.down(6, 10, 3));
        // Partial final row: pressing DOWN from col 1 or col 2 falls back to item 9!
        assertEquals(9, FocusGrid.down(7, 10, 3));
        assertEquals(9, FocusGrid.down(8, 10, 3));
        // Last row returns NONE so caller can move to bottom action bar
        assertEquals(FocusGrid.NONE, FocusGrid.down(9, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.down(-1, 10, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.down(0, 0, 3));
        assertEquals(FocusGrid.NONE, FocusGrid.down(0, 10, 0));
        assertEquals(FocusGrid.NONE, FocusGrid.down(10, 10, 3));
    }

    @Test
    public void permissionStatusSummarizesRequiredAndOptionalItems() throws Exception {
        PermissionStatus allOk = new PermissionStatus(Collections.singletonList(
                new PermissionStatus.Item(PermissionStatus.ID_INSTALL_UNKNOWN_APPS,
                        "Install", "Desc", true, true, "Settings")));
        assertTrue(allOk.allGranted);
        assertTrue(allOk.allRequiredGranted);
        assertEquals(1, allOk.grantedCount);
        assertEquals(0, allOk.missingCount);
        assertEquals(0, allOk.missingRequiredCount);

        PermissionStatus mixed = new PermissionStatus(Arrays.asList(
                new PermissionStatus.Item(PermissionStatus.ID_DEFAULT_HOME,
                        "Home", "Desc", true, true, "Home"),
                new PermissionStatus.Item(PermissionStatus.ID_BATTERY_OPTIMIZATION,
                        "Battery", "Desc", false, false, "Battery"),
                new PermissionStatus.Item(null, null, null, false, true, null)));
        assertFalse(mixed.allGranted);
        assertFalse(mixed.allRequiredGranted);
        assertEquals(1, mixed.grantedCount);
        assertEquals(3, mixed.totalCount);
        assertEquals(2, mixed.missingCount);
        assertEquals(1, mixed.missingRequiredCount);

        JSONObject json = mixed.toJson();
        assertEquals(3, json.getJSONArray("permissions").length());
        assertEquals(1, json.getInt("missingRequiredCount"));
        assertFalse(json.getBoolean("allGranted"));

        PermissionStatus empty = new PermissionStatus(null);
        assertTrue(empty.allGranted);
        assertEquals(0, empty.totalCount);
    }
}
