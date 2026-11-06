package app.mibox.launcher;

import android.content.ComponentName;
import android.content.pm.ResolveInfo;

/** One launchable app found on the device. Icons/banners are loaded on demand (never shared between views). */
final class AppEntry {
    final String label;
    final String pkg;
    final ComponentName component;
    final ResolveInfo info;

    AppEntry(String label, String pkg, ComponentName component, ResolveInfo info) {
        this.label = label;
        this.pkg = pkg;
        this.component = component;
        this.info = info;
    }
}
