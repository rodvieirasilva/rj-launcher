package app.mibox.launcher;

import android.content.ComponentName;
import android.content.pm.ResolveInfo;

/** One launchable app found on the device. Icons/banners are loaded on demand (never shared between views). */
public final class AppEntry {
    public final String label;
    public final String pkg;
    public final ComponentName component;
    public final ResolveInfo info;

    public AppEntry(String label, String pkg, ComponentName component, ResolveInfo info) {
        this.label = label;
        this.pkg = pkg;
        this.component = component;
        this.info = info;
    }
}
