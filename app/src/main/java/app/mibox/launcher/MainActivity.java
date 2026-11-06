package app.mibox.launcher;

import android.animation.ArgbEvaluator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Home screen: left rail, hero (mirrors the focused card), a "Featured" shelf (3 pinned apps + "More")
 * and an "All apps" shelf that the page scrolls up to.
 *
 * Layout numbers come from a 1280x720 design (dp) and are scaled to the real screen by {@link #s}.
 * Only transform and alpha are animated (cheap on a low-end box).
 */
public class MainActivity extends Activity {

    // Palette
    private static final int BG = 0xFF050506;
    private static final int SURFACE = 0xFF0E0F12;
    private static final int RAISED = 0xFF16171B;
    private static final int HAIR = 0x17FFFFFF;
    private static final int INK = 0xFFF5F7FA;
    private static final int INK_DIM = 0xFFC4C9D2;
    private static final int MUTED = 0xFF8B93A1;
    private static final int BLUE = 0xFF2F6BFF;
    private static final int RING = 0xFF4D8DFF;
    private static final int ON_TEXT = 0xFFC9DAFF;
    private static final int ON_FILL = 0x2E2F6BFF;
    private static final int ON_EDGE = 0x804D8DFF;
    private static final int GLASS = 0x1AFFFFFF;
    private static final int BTN_INK = 0xFF0B1220;
    private static final int GRID_LINE = 0x0AFFFFFF;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final PathInterpolator STD = new PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    private static final PathInterpolator INOUT = new PathInterpolator(0.87f, 0f, 0.13f, 1f);
    private static final PathInterpolator POP = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);

    private static final int OTHER = 3;
    private static final int COLS = 6;
    private static final int MAX_APPS = 120;
    private static final float FOCUS_SCALE = 1.06f;

    private float s = 1f;
    private float u = 1f; // s / 1.5: converts the spec's 1080p pixel values

    // views
    private FrameLayout root;
    private FrameLayout page;
    private FrameLayout railHome;
    private FrameLayout railApps;
    private FrameLayout railSettings;
    private Glyph railHomeGlyph;
    private Glyph railAppsGlyph;
    private Glyph railSettingsGlyph;
    private View railBox;
    private LinearLayout headerBox;

    private TextView heroEyebrow;
    private TextView heroTitle;
    private TextView heroSub;
    private LinearLayout btnPrimary;
    private TextView btnPrimaryLabel;
    private LinearLayout btnSecondary;
    private FrameLayout art;
    private ImageView artImg;
    private FrameLayout artIconBox;
    private ImageView artIcon;
    private TextView artMono;
    private Glyph artGlyph;
    private View artWash;
    private View[] heroViews;

    private ShelfLayout shelf1;
    private ShelfLayout shelf2;
    private TextView label2;
    private TextView count2;
    private final RingState ring1 = new RingState();
    private final RingState ring2 = new RingState();
    private final Card[] featured = new Card[4];
    private final List<Card> appCards = new ArrayList<>();

    // data
    private final AppEntry[] pinned = new AppEntry[3];
    private final List<AppEntry> others = new ArrayList<>();
    private String signature = "";

    // state
    private int curOffset = 0;
    private int lastFeatured = 0;
    private int lastApp = 0;
    private int heroIdx = -1;
    private boolean heroVisible = false;
    private int pendingHero = 0;
    private boolean coldStarting = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable heroRunnable = this::applyPendingHero;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reload();
        }
    };

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        s = Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f);
        u = s / 1.5f;

        buildUi();
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(this::onFocusChanged);

        reload();
        coldStart();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
        reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try {
            unregisterReceiver(pkgReceiver);
        } catch (IllegalArgumentException ignored) {
            // not registered
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!coldStarting && getCurrentFocus() == null) focusFeatured(lastFeatured);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // HOME pressed while we are already the launcher.
        focusFeatured(0);
    }

    @Override
    public void onBackPressed() {
        // A launcher must never finish itself.
        if (curOffset != 0) focusFeatured(lastFeatured);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) {
            openSettings();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void openSettings() {
        Intent[] attempts = {
                new Intent(Settings.ACTION_SETTINGS),
                new Intent().setComponent(new ComponentName("com.android.tv.settings",
                        "com.android.tv.settings.MainSettings")),
        };
        for (Intent i : attempts) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
                return;
            } catch (Exception ignored) {
                // try the next one
            }
        }
        Toast.makeText(this, R.string.settings_failed, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- data

    private void reload() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, map);
        collect(pm, Intent.CATEGORY_LAUNCHER, map);

        List<AppEntry> all = new ArrayList<>();
        for (ResolveInfo ri : map.values()) {
            String label = String.valueOf(ri.loadLabel(pm));
            String pkg = ri.activityInfo.packageName;
            all.add(new AppEntry(label, pkg, new ComponentName(pkg, ri.activityInfo.name), ri));
        }
        Collections.sort(all, (a, b) -> a.label.compareToIgnoreCase(b.label));

        for (int i = 0; i < 3; i++) {
            pinned[i] = Pins.match(Pins.ALL[i], all);
        }
        List<AppEntry> rest = new ArrayList<>();
        for (AppEntry e : all) {
            boolean isPinned = false;
            for (AppEntry p : pinned) {
                if (p == e) isPinned = true;
            }
            if (!isPinned && rest.size() < MAX_APPS) rest.add(e);
        }

        StringBuilder sig = new StringBuilder();
        for (AppEntry p : pinned) sig.append(p == null ? "-" : p.component.flattenToString()).append('|');
        for (AppEntry e : rest) sig.append(e.component.flattenToString()).append('|');
        if (sig.toString().equals(signature)) return; // nothing changed: keep views and focus
        signature = sig.toString();

        boolean focusWasInApps = false;
        View cf = getCurrentFocus();
        if (cf != null && cf.getTag() instanceof Card && ((Card) cf.getTag()).shelf == 2) focusWasInApps = true;

        others.clear();
        others.addAll(rest);

        for (int i = 0; i < 3; i++) bindFeatured(i);
        rebuildApps();
        wireFocus();
        count2.setText(getString(R.string.shelf_all_count, others.size()));
        if (heroIdx >= 0) bindHero(heroIdx);

        if (focusWasInApps && !appCards.isEmpty()) {
            final int idx = Math.min(lastApp, appCards.size() - 1);
            root.post(() -> appCards.get(idx).root.requestFocus());
        } else if (focusWasInApps) {
            root.post(() -> focusFeatured(lastFeatured));
        }
    }

    private void collect(PackageManager pm, String category, LinkedHashMap<String, ResolveInfo> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        for (ResolveInfo ri : list) {
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName())) continue;
            if (!out.containsKey(p)) out.put(p, ri);
        }
    }

    private void launch(final AppEntry e) {
        if (e == null) {
            Toast.makeText(this, R.string.not_installed, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(e.component);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (Exception ex) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- UI construction

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setClipChildren(false);
        root.addView(new GridBackdrop(this, s), new FrameLayout.LayoutParams(MATCH, MATCH));

        // Page: absolute layout, scrolled with translationY inside a clipping viewport.
        FrameLayout viewport = new FrameLayout(this);
        root.addView(viewport, new FrameLayout.LayoutParams(MATCH, MATCH));
        page = new FrameLayout(this);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        viewport.addView(page, new FrameLayout.LayoutParams(MATCH, px(662 + 2 * 106 + 40)));

        buildHero();

        // Shelf 1: Featured
        place(label(R.string.shelf_featured, 20, INK, true, -0.02f), 112, 412, WRAP, WRAP);
        shelf1 = new ShelfLayout(this);
        place(shelf1, 112, 448, px(4 * 262), px(138));
        for (int i = 0; i < 4; i++) {
            Card c = new Card(px(246), px(138), 12, 72, 15, 1, i, i == OTHER);
            featured[i] = c;
            c.x = i * px(262);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = i * px(262);
            shelf1.addView(c.root, lp);
            final Card cc = c;
            c.root.setOnClickListener(v -> onCardClick(cc));
        }
        ring1.view = makeRing(px(246), px(138));
        shelf1.addView(ring1.view, new FrameLayout.LayoutParams(ring1.w, ring1.h));

        // Shelf 2: All apps
        label2 = label(R.string.shelf_all, 20, MUTED, true, -0.02f);
        count2 = text("", 16, MUTED, false);
        count2.setIncludeFontPadding(false);
        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setGravity(Gravity.BOTTOM);
        labelRow.addView(label2, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cntLp.leftMargin = px(12);
        count2.setPadding(0, 0, 0, px(2));
        labelRow.addView(count2, cntLp);
        place(labelRow, 112, 626, WRAP, WRAP);
        shelf2 = new ShelfLayout(this);
        place(shelf2, 112, 662, px(COLS * 176), px(2 * 106));

        buildRail();
        buildHeader();
    }

    private void buildHero() {
        heroEyebrow = text("", 14, ON_TEXT, false);
        heroEyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heroEyebrow.setLetterSpacing(0.02f);
        heroEyebrow.setGravity(Gravity.CENTER);
        heroEyebrow.setPadding(px(10), 0, px(10), 0);
        heroEyebrow.setBackground(rect(0x332F6BFF, 7, 0, 0));
        place(heroEyebrow, 112, 120, WRAP, px(28));

        heroTitle = text("", 64, INK, false);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setLetterSpacing(-0.04f);
        heroTitle.setIncludeFontPadding(false);
        heroTitle.setMaxWidth(px(640));
        place(heroTitle, 112, 160, WRAP, WRAP);

        heroSub = text("", 18, INK_DIM, false);
        heroSub.setIncludeFontPadding(false);
        heroSub.setMaxWidth(px(640));
        place(heroSub, 112, 244, WRAP, WRAP);

        // Buttons (labels of OK and DOWN; not focusable)
        btnPrimary = new LinearLayout(this);
        btnPrimary.setGravity(Gravity.CENTER_VERTICAL);
        btnPrimary.setPadding(px(14), 0, px(18), 0);
        btnPrimary.setBackground(rect(INK, 11, 0, 0));
        TextView key = text("OK", 11, BTN_INK, true);
        key.setGravity(Gravity.CENTER);
        key.setPadding(px(5), px(2), px(5), px(2));
        key.setBackground(rect(TRANSPARENT_INK(), 4, 1.5f, BTN_INK));
        btnPrimary.addView(key, new LinearLayout.LayoutParams(WRAP, WRAP));
        btnPrimaryLabel = text("", 16, BTN_INK, false);
        btnPrimaryLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(WRAP, WRAP);
        plp.leftMargin = px(10);
        btnPrimary.addView(btnPrimaryLabel, plp);
        place(btnPrimary, 112, 280, WRAP, px(44));

        btnSecondary = new LinearLayout(this);
        btnSecondary.setGravity(Gravity.CENTER_VERTICAL);
        btnSecondary.setPadding(px(14), 0, px(18), 0);
        btnSecondary.setBackground(rect(GLASS, 11, 1, HAIR));
        btnSecondary.addView(new Glyph(this, Glyph.CHEVRON, INK), new LinearLayout.LayoutParams(px(16), px(16)));
        TextView sl = text(getString(R.string.btn_all_apps), 16, INK, false);
        sl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.leftMargin = px(10);
        btnSecondary.addView(sl, slp);
        place(btnSecondary, 0, 280, WRAP, px(44));
        // x set after primary is measured (see bindHero)

        art = new FrameLayout(this);
        art.setBackground(rect(RAISED, 16, 0, 0));
        art.setForeground(rect(0x00000000, 16, 1, HAIR));
        roundClip(art, px(16));
        artWash = new View(this);
        art.addView(artWash, new FrameLayout.LayoutParams(MATCH, MATCH));
        artImg = new ImageView(this);
        artImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(artImg, new FrameLayout.LayoutParams(MATCH, MATCH));
        artIconBox = new FrameLayout(this);
        roundClip(artIconBox, Math.round(px(120) * 0.22f));
        artIcon = new ImageView(this);
        artIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artIconBox.addView(artIcon, new FrameLayout.LayoutParams(MATCH, MATCH));
        art.addView(artIconBox, new FrameLayout.LayoutParams(px(120), px(120), Gravity.CENTER));
        artMono = text("", 96, INK, true);
        artMono.setGravity(Gravity.CENTER);
        art.addView(artMono, new FrameLayout.LayoutParams(MATCH, MATCH));
        artGlyph = new Glyph(this, Glyph.GRID, ON_TEXT);
        art.addView(artGlyph, new FrameLayout.LayoutParams(px(96), px(96), Gravity.CENTER));
        place(art, 789, 96, px(448), px(252));

        heroViews = new View[]{heroEyebrow, heroTitle, heroSub, btnPrimary, btnSecondary, art};
    }

    private static int TRANSPARENT_INK() {
        return 0x00000000;
    }

    private void buildRail() {
        railBox = new FrameLayout(this);
        root.addView(railBox, new FrameLayout.LayoutParams(px(72), MATCH));
        GradientDrawable rb = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xEB050506, 0x99050506});
        railBox.setBackground(rb);
        View edge = new View(this);
        edge.setBackgroundColor(HAIR);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(1, MATCH);
        elp.leftMargin = px(72) - 1;
        root.addView(edge, elp);

        railHomeGlyph = new Glyph(this, Glyph.HOME, MUTED);
        railAppsGlyph = new Glyph(this, Glyph.GRID, MUTED);
        railSettingsGlyph = new Glyph(this, Glyph.GEAR, MUTED);
        railHome = railTile(railHomeGlyph, 148, R.string.rail_home);
        railApps = railTile(railAppsGlyph, 206, R.string.rail_apps);
        railSettings = railTile(railSettingsGlyph, 648, R.string.settings);

        railHome.setOnClickListener(v -> focusFeatured(lastFeatured));
        railApps.setOnClickListener(v -> focusApp(lastApp));
        railSettings.setOnClickListener(v -> openSettings());

        railHome.setOnKeyListener((v, k, e) -> railRight(k, e, true));
        railApps.setOnKeyListener((v, k, e) -> railRight(k, e, false));
        railSettings.setOnKeyListener((v, k, e) -> railRight(k, e, curOffset == 0));
        updateRailOn();
    }

    private boolean railRight(int keyCode, KeyEvent e, boolean toFeatured) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (toFeatured) focusFeatured(lastFeatured);
            else focusApp(lastApp);
            return true;
        }
        return false;
    }

    private FrameLayout railTile(Glyph glyph, float topDp, int desc) {
        FrameLayout t = new FrameLayout(this);
        t.setFocusable(true);
        t.setClickable(true);
        t.setId(View.generateViewId());
        t.setContentDescription(getString(desc));
        if (Build.VERSION.SDK_INT >= 26) t.setDefaultFocusHighlightEnabled(false);
        t.addView(glyph, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(40), px(40));
        lp.leftMargin = px(16);
        lp.topMargin = px(topDp);
        root.addView(t, lp);
        final View rr = new View(this);
        GradientDrawable r0 = ringLayer(12, 0x262F6BFF, 33);
        GradientDrawable r1 = ringLayer(10, 0x4D2F6BFF, 27);
        GradientDrawable r2 = ringLayer(4, RING, 21);
        GradientDrawable r3 = ringLayer(1, 0x66C9DAFF, 17);
        LayerDrawable rd = new LayerDrawable(new Drawable[]{r0, r1, r2, r3});
        rd.setLayerInset(1, Math.round(6 * u), Math.round(6 * u), Math.round(6 * u), Math.round(6 * u));
        rd.setLayerInset(2, Math.round(12 * u), Math.round(12 * u), Math.round(12 * u), Math.round(12 * u));
        rd.setLayerInset(3, Math.round(16 * u), Math.round(16 * u), Math.round(16 * u), Math.round(16 * u));
        rr.setBackground(rd);
        rr.setAlpha(0f);
        int rs = Math.round(96 * u);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(rs, rs);
        rlp.leftMargin = lp.leftMargin + px(20) - rs / 2;
        rlp.topMargin = lp.topMargin + px(20) - rs / 2;
        root.addView(rr, rlp);
        t.setOnFocusChangeListener((v, has) -> {
            rr.animate().cancel();
            rr.animate().setStartDelay(0).alpha(has ? 1f : 0f).setDuration(has ? 160 : 120).start();
            v.animate().cancel();
            v.animate().setStartDelay(0).scaleX(has ? 1.10f : 1f).scaleY(has ? 1.10f : 1f)
                    .setDuration(160).setInterpolator(OUT).start();
            updateRailOn();
        });
        return t;
    }

    private void updateRailOn() {
        styleRail(railHome, railHomeGlyph, curOffset == 0);
        styleRail(railApps, railAppsGlyph, curOffset != 0);
        styleRail(railSettings, railSettingsGlyph, false);
    }

    private void styleRail(FrameLayout tile, Glyph glyph, boolean on) {
        boolean focused = tile.hasFocus();
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(11));
        if (on) {
            d.setColor(ON_FILL);
            d.setStroke(1, ON_EDGE);
        } else {
            d.setColor(0x00000000);
        }
        tile.setBackground(d);
        glyph.setColor(on || focused ? ON_TEXT : MUTED);
    }

    private void buildHeader() {
        headerBox = new LinearLayout(this);
        headerBox.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout mark = new FrameLayout(this);
        mark.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF8FB2FF, BLUE, 0xFF1D4ED8}) {{ setCornerRadius(px(7)); }});
        mark.addView(new Glyph(this, Glyph.PLAY, 0xFFFFFFFF), new FrameLayout.LayoutParams(px(10), px(10), Gravity.CENTER));
        headerBox.addView(mark, new LinearLayout.LayoutParams(px(24), px(24)));

        TextView brand = text(getString(R.string.header_title), 20, INK, false);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        brand.setLetterSpacing(-0.03f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
        blp.leftMargin = px(8);
        headerBox.addView(brand, blp);

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(INK);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(20));
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(WRAP, WRAP);
        clp.leftMargin = px(24);
        headerBox.addView(clock, clp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.RIGHT);
        lp.rightMargin = px(43);
        lp.topMargin = px(35);
        root.addView(headerBox, lp);
    }

    // ---------------------------------------------------------------- cards

    private final class Card {
        final FrameLayout root;
        final View wash;
        final ImageView banner;
        final FrameLayout iconBox;
        final ImageView icon;
        final TextView mono;
        final Glyph glyph;
        final TextView label;
        final int w;
        final int h;
        final int shelf;
        final int idx;
        int x;
        int y;

        Card(int w, int h, float radiusDp, float iconDp, float labelDp, int shelf, int idx, boolean isOther) {
            this.w = w;
            this.h = h;
            this.shelf = shelf;
            this.idx = idx;
            root = new FrameLayout(MainActivity.this);
            root.setFocusable(true);
            root.setClickable(true);
            root.setId(View.generateViewId());
            root.setTag(this);
            if (Build.VERSION.SDK_INT >= 26) root.setDefaultFocusHighlightEnabled(false);
            root.setClipChildren(true);
            root.setBackground(rect(isOther ? SURFACE : RAISED, radiusDp, 0, 0));
            root.setForeground(rect(0x00000000, radiusDp, 1, isOther ? 0x2EFFFFFF : HAIR));
            roundClip(root, px(radiusDp));

            wash = new View(MainActivity.this);
            root.addView(wash, new FrameLayout.LayoutParams(MATCH, MATCH));
            banner = new ImageView(MainActivity.this);
            banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
            banner.setVisibility(View.GONE);
            root.addView(banner, new FrameLayout.LayoutParams(MATCH, MATCH));

            int iconPx = px(iconDp);
            iconBox = new FrameLayout(MainActivity.this);
            roundClip(iconBox, Math.round(iconPx * 0.22f));
            icon = new ImageView(MainActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBox.addView(icon, new FrameLayout.LayoutParams(MATCH, MATCH));
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
            ilp.topMargin = Math.round(h * 0.42f - iconPx / 2f);
            root.addView(iconBox, ilp);

            mono = text("", iconDp * 0.55f, INK, true);
            mono.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
            mlp.topMargin = ilp.topMargin;
            mono.setVisibility(View.GONE);
            root.addView(mono, mlp);

            glyph = new Glyph(MainActivity.this, Glyph.GRID, ON_TEXT);
            glyph.setVisibility(isOther ? View.VISIBLE : View.GONE);
            int gp = px(iconDp * 0.5f);
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(gp, gp, Gravity.CENTER_HORIZONTAL);
            glp.topMargin = Math.round(h * 0.42f - gp / 2f);
            root.addView(glyph, glp);

            View labelBg = new View(MainActivity.this);
            labelBg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00050506, 0xD9050506}));
            root.addView(labelBg, new FrameLayout.LayoutParams(MATCH, Math.round(h * 0.4f), Gravity.BOTTOM));
            label = text("", labelDp, INK, false);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.LEFT);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
            llp.leftMargin = px(12);
            llp.rightMargin = px(12);
            llp.bottomMargin = px(9);
            root.addView(label, llp);
        }

        /** Fill the card from an app (icon style, or banner when {@code useBanner}). */
        void bind(AppEntry e, Pins.Pin pin, boolean useBanner) {
            PackageManager pm = getPackageManager();
            banner.setVisibility(View.GONE);
            iconBox.setVisibility(View.GONE);
            mono.setVisibility(View.GONE);
            if (e == null) {
                label.setText(pin != null ? pin.label : "");
                label.setTextColor(MUTED);
                root.setBackground(rect(pin != null ? pin.tint : RAISED, 12, 0, 0));
                wash.setBackground(null);
                if (pin != null) {
                    mono.setText(pin.monogram);
                    mono.setVisibility(View.VISIBLE);
                }
                return;
            }
            label.setText(pin != null ? pin.label : e.label);
            label.setTextColor(INK);
            Drawable b = useBanner ? loadBanner(e, pm) : null;
            if (b != null) {
                root.setBackground(rect(RAISED, 12, 0, 0));
                wash.setBackground(null);
                banner.setImageDrawable(b);
                banner.setVisibility(View.VISIBLE);
                return;
            }
            Drawable ic = e.info.loadIcon(pm);
            int dom = dominantColor(ic, BLUE);
            root.setBackground(rect(blend(dom, RAISED, 0.22f), 12, 0, 0));
            wash.setBackground(radial(dom, 0.5f, 0.35f, w * 0.75f));
            icon.setImageDrawable(e.info.loadIcon(pm));
            iconBox.setVisibility(View.VISIBLE);
        }
    }

    private Drawable loadBanner(AppEntry e, PackageManager pm) {
        Drawable b = e.info.activityInfo.loadBanner(pm);
        if (b == null) b = e.info.activityInfo.applicationInfo.loadBanner(pm);
        return b;
    }

    private void bindFeatured(int i) {
        Card c = featured[i];
        if (i == OTHER) {
            c.label.setText(R.string.card_other);
            c.label.setTextColor(INK);
            return;
        }
        c.bind(pinned[i], Pins.ALL[i], true);
    }

    private void rebuildApps() {
        shelf2.removeAllViews();
        appCards.clear();
        int n = others.size();
        int rows = (n + COLS - 1) / COLS;
        for (int i = 0; i < n; i++) {
            Card c = new Card(px(160), px(90), 12, 44, 13, 2, i, false);
            c.x = (i % COLS) * px(176);
            c.y = (i / COLS) * px(106);
            c.bind(others.get(i), null, false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = c.x;
            lp.topMargin = c.y;
            shelf2.addView(c.root, lp);
            appCards.add(c);
            final Card cc = c;
            c.root.setOnClickListener(v -> onCardClick(cc));
        }
        ring2.view = makeRing(px(160), px(90));
        ring2.visible = false;
        shelf2.addView(ring2.view, new FrameLayout.LayoutParams(ring2.w, ring2.h));
        ViewGroup.LayoutParams lp = shelf2.getLayoutParams();
        lp.height = px(Math.max(1, rows) * 106);
        shelf2.setLayoutParams(lp);
        page.getLayoutParams().height = px(662 + Math.max(1, rows) * 106 + 40);
        page.requestLayout();
    }

    private void onCardClick(final Card c) {
        if (c.shelf == 1) {
            if (c.idx == OTHER) {
                focusApp(0);
                return;
            }
            launch(pinned[c.idx]);
        } else {
            launch(others.get(c.idx));
        }
    }

    // ---------------------------------------------------------------- focus wiring

    private void wireFocus() {
        for (int i = 0; i < 4; i++) {
            View v = featured[i].root;
            v.setNextFocusLeftId(i > 0 ? featured[i - 1].root.getId() : railHome.getId());
            v.setNextFocusRightId(i < 3 ? featured[i + 1].root.getId() : v.getId());
            v.setNextFocusUpId(v.getId());
            v.setNextFocusDownId(appCards.isEmpty() ? v.getId()
                    : appCards.get(Math.min(i, Math.min(COLS, appCards.size()) - 1)).root.getId());
        }
        int n = appCards.size();
        for (int i = 0; i < n; i++) {
            View v = appCards.get(i).root;
            int r = i / COLS;
            int c = i % COLS;
            v.setNextFocusLeftId(c > 0 ? appCards.get(i - 1).root.getId() : railApps.getId());
            v.setNextFocusRightId(c < COLS - 1 && i + 1 < n ? appCards.get(i + 1).root.getId() : v.getId());
            v.setNextFocusUpId(r > 0 ? appCards.get(i - COLS).root.getId()
                    : featured[Math.min(c, 3)].root.getId());
            int down = i + COLS < n ? i + COLS : ((n - 1) / COLS > r ? n - 1 : i);
            v.setNextFocusDownId(appCards.get(down).root.getId());
        }
        railHome.setNextFocusLeftId(railHome.getId());
        railHome.setNextFocusUpId(railHome.getId());
        railHome.setNextFocusDownId(railApps.getId());
        railHome.setNextFocusRightId(featured[0].root.getId());
        railApps.setNextFocusLeftId(railApps.getId());
        railApps.setNextFocusUpId(railHome.getId());
        railApps.setNextFocusDownId(railSettings.getId());
        railApps.setNextFocusRightId(n > 0 ? appCards.get(0).root.getId() : featured[0].root.getId());
        railSettings.setNextFocusLeftId(railSettings.getId());
        railSettings.setNextFocusUpId(railApps.getId());
        railSettings.setNextFocusDownId(railSettings.getId());
        railSettings.setNextFocusRightId(featured[0].root.getId());
    }

    private void focusFeatured(final int i) {
        root.post(() -> featured[Math.max(0, Math.min(3, i))].root.requestFocus());
    }

    private void focusApp(final int i) {
        root.post(() -> {
            if (appCards.isEmpty()) {
                featured[lastFeatured].root.requestFocus();
            } else {
                appCards.get(Math.max(0, Math.min(appCards.size() - 1, i))).root.requestFocus();
            }
        });
    }

    private void onFocusChanged(View oldF, View newF) {
        if (oldF != null && oldF.getTag() instanceof Card) {
            oldF.animate().cancel();
            oldF.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(STD).start();
        }
        if (newF == null) return;
        if (newF.getTag() instanceof Card) {
            Card c = (Card) newF.getTag();
            newF.animate().cancel();
            newF.setAlpha(1f);
            newF.setTranslationY(0f);
            newF.animate().setStartDelay(0).scaleX(FOCUS_SCALE).scaleY(FOCUS_SCALE).setDuration(260)
                    .setInterpolator(OUT).start();
            if (c.shelf == 1) {
                lastFeatured = c.idx;
                shelf1.setFocusedChild(shelf1.indexOfChild(newF));
                hideRing(ring2);
                showRing(ring1, c);
                scrollTo(0);
                showHero(c.idx);
            } else {
                lastApp = c.idx;
                shelf2.setFocusedChild(shelf2.indexOfChild(newF));
                hideRing(ring1);
                showRing(ring2, c);
                int row = c.idx / COLS;
                scrollTo(clampOffset(row <= 4 ? px(570) : px(570 + (row - 4) * 106)));
                hideHero();
            }
        } else {
            hideRing(ring1);
            hideRing(ring2);
        }
    }

    // ---------------------------------------------------------------- ring

    private final class RingState {
        View view;
        boolean visible;
        int w;
        int h;
    }

    private View makeRing(int cardW, int cardH) {
        float outset = 8 * u;
        float pad = 12 * u;
        RingState rs = cardW == px(246) ? ring1 : ring2;
        rs.w = Math.round(cardW * FOCUS_SCALE + 2 * outset + 2 * pad);
        rs.h = Math.round(cardH * FOCUS_SCALE + 2 * outset + 2 * pad);
        View v = new View(this);
        GradientDrawable l0 = ringLayer(12, 0x262F6BFF, 36);
        GradientDrawable l1 = ringLayer(10, 0x4D2F6BFF, 30);
        GradientDrawable l2 = ringLayer(4, RING, 24);
        GradientDrawable l3 = ringLayer(1, 0x66C9DAFF, 20);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{l0, l1, l2, l3});
        ld.setLayerInset(1, Math.round(6 * u), Math.round(6 * u), Math.round(6 * u), Math.round(6 * u));
        ld.setLayerInset(2, Math.round(12 * u), Math.round(12 * u), Math.round(12 * u), Math.round(12 * u));
        ld.setLayerInset(3, Math.round(16 * u), Math.round(16 * u), Math.round(16 * u), Math.round(16 * u));
        v.setBackground(ld);
        v.setAlpha(0f);
        return v;
    }

    private GradientDrawable ringLayer(float stroke, int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setCornerRadius(Math.round(radius * u));
        d.setStroke(Math.max(1, Math.round(stroke * u)), color);
        return d;
    }

    private void showRing(RingState rs, Card c) {
        View r = rs.view;
        float tx = c.x + c.w / 2f - rs.w / 2f;
        float ty = c.y + c.h / 2f - rs.h / 2f;
        r.animate().cancel();
        if (!rs.visible) {
            r.setTranslationX(tx);
            r.setTranslationY(ty);
            r.setScaleX(1.08f);
            r.setScaleY(1.08f);
            r.setAlpha(0f);
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(POP).start();
            rs.visible = true;
        } else {
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f).translationX(tx).translationY(ty)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    private void hideRing(RingState rs) {
        if (rs.view == null || !rs.visible) return;
        rs.visible = false;
        rs.view.animate().cancel();
        rs.view.animate().setStartDelay(0).alpha(0f).setDuration(150).setInterpolator(EXIT).start();
    }

    // ---------------------------------------------------------------- page scroll + hero

    /** Never scroll past the end of the page (few apps would leave a bare grid below them). */
    private int clampOffset(int target) {
        int viewportH = root.getHeight() > 0 ? root.getHeight() : px(720);
        int maxOff = Math.max(0, page.getLayoutParams().height - viewportH);
        return Math.min(target, maxOff);
    }

    private void scrollTo(int offsetPx) {
        if (offsetPx == curOffset && (page.getTranslationY() == -offsetPx || offsetPx != 0)) {
            return;
        }
        boolean wasTop = curOffset == 0;
        curOffset = offsetPx;
        page.animate().cancel();
        page.animate().setStartDelay(0).translationY(-offsetPx).setDuration(coldStarting ? 0 : 480)
                .setInterpolator(INOUT).start();
        handler.postDelayed(() -> {
            updateRailOn();
            label2.setTextColor(curOffset == 0 ? MUTED : INK);
        }, 240);
        if (wasTop != (offsetPx == 0)) updateRailOn();
    }

    private void hideHero() {
        handler.removeCallbacks(heroRunnable);
        if (!heroVisible && heroViews[0].getAlpha() == 0f) return;
        heroVisible = false;
        for (View v : heroViews) {
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).setDuration(180).setInterpolator(EXIT).start();
        }
    }

    private void showHero(int idx) {
        pendingHero = idx;
        handler.removeCallbacks(heroRunnable);
        if (heroVisible && heroIdx == idx) return;
        handler.postDelayed(heroRunnable, heroVisible ? 120 : 0);
    }

    private void applyPendingHero() {
        final int idx = pendingHero;
        if (!heroVisible) {
            bindHero(idx);
            heroVisible = true;
            heroIn(200);
            return;
        }
        for (int i = 0; i < heroViews.length; i++) {
            final View v = heroViews[i];
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).translationY(-px(8)).setDuration(120).setInterpolator(EXIT)
                    .withEndAction(i == heroViews.length - 1 ? () -> {
                        bindHero(idx);
                        heroIn(0);
                    } : null).start();
        }
    }

    private void heroIn(int baseDelay) {
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(px(12));
            v.animate().setStartDelay(baseDelay + (i < 4 ? i * 35 : 0)).alpha(1f).translationY(0f)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    private void bindHero(int idx) {
        heroIdx = idx;
        PackageManager pm = getPackageManager();
        artImg.setVisibility(View.GONE);
        artIconBox.setVisibility(View.GONE);
        artMono.setVisibility(View.GONE);
        artGlyph.setVisibility(View.GONE);
        artWash.setBackground(null);
        if (idx == OTHER) {
            heroEyebrow.setText(R.string.eyebrow_apps);
            heroTitle.setText(R.string.card_other);
            heroSub.setText(R.string.hint_all_apps);
            btnPrimaryLabel.setText(R.string.btn_show_all);
            btnPrimary.setAlpha(1f);
            btnSecondary.setVisibility(View.GONE);
            art.setBackground(rect(SURFACE, 16, 0, 0));
            art.setForeground(rect(0x00000000, 16, 1, 0x2EFFFFFF));
            artWash.setBackground(radial(BLUE, 0.5f, 0.5f, px(260)));
            artGlyph.setVisibility(View.VISIBLE);
            return;
        }
        Pins.Pin pin = Pins.ALL[idx];
        AppEntry e = pinned[idx];
        art.setForeground(rect(0x00000000, 16, 1, HAIR));
        heroEyebrow.setText(R.string.eyebrow_featured);
        heroTitle.setText(pin.label);
        btnSecondary.setVisibility(View.VISIBLE);
        if (e == null) {
            heroSub.setText(R.string.hint_missing);
            btnPrimaryLabel.setText(R.string.btn_missing);
            btnPrimary.setAlpha(0.5f);
            art.setBackground(rect(pin.tint, 16, 0, 0));
            artMono.setText(pin.monogram);
            artMono.setVisibility(View.VISIBLE);
            return;
        }
        heroSub.setText(R.string.hint_open);
        btnPrimaryLabel.setText(R.string.btn_open);
        btnPrimary.setAlpha(1f);
        Drawable b = loadBanner(e, pm);
        if (b != null) {
            art.setBackground(rect(RAISED, 16, 0, 0));
            artImg.setImageDrawable(b);
            artImg.setVisibility(View.VISIBLE);
        } else {
            int dom = dominantColor(e.info.loadIcon(pm), BLUE);
            art.setBackground(rect(blend(dom, RAISED, 0.22f), 16, 0, 0));
            artWash.setBackground(radial(dom, 0.5f, 0.4f, px(260)));
            artIcon.setImageDrawable(e.info.loadIcon(pm));
            artIconBox.setVisibility(View.VISIBLE);
        }
        // Secondary button sits right after the primary one.
        btnPrimary.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) btnSecondary.getLayoutParams();
        slp.leftMargin = px(112) + btnPrimary.getMeasuredWidth() + px(11);
        btnSecondary.setLayoutParams(slp);
    }

    private void coldStart() {
        coldStarting = true;
        bindHero(0);
        heroVisible = true;
        railBox.setAlpha(0f);
        railBox.setTranslationX(-px(20));
        railBox.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(OUT).start();
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.setAlpha(0f);
            v.setTranslationY(px(18));
            v.animate().setStartDelay(100 + i * 50).alpha(1f).translationY(0f).setDuration(420)
                    .setInterpolator(OUT).start();
        }
        for (int i = 0; i < 4; i++) {
            View v = featured[i].root;
            v.setAlpha(0f);
            v.setTranslationY(px(60));
            v.animate().setStartDelay(200 + i * 40).alpha(1f).translationY(0f).setDuration(540)
                    .setInterpolator(OUT).start();
        }
        handler.postDelayed(() -> {
            coldStarting = false;
            featured[0].root.requestFocus();
        }, 950);
    }

    // ---------------------------------------------------------------- helpers

    private int px(float v) {
        return Math.round(v * s);
    }

    private void place(View v, float xDp, float yDp, int w, int h) {
        page.addView(v, placeParams(xDp, yDp, w, h));
    }

    private FrameLayout.LayoutParams placeParams(float xDp, float yDp, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = px(xDp);
        lp.topMargin = px(yDp);
        return lp;
    }

    private TextView text(String str, float sizeDp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(str);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeDp * s);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView label(int res, float sizeDp, int color, boolean medium, float spacing) {
        TextView t = text(getString(res), sizeDp, color, false);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(spacing);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable rect(int fill, float radiusDp, float strokePx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radiusDp));
        if (strokePx > 0) d.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return d;
    }

    private GradientDrawable radial(int color, float cx, float cy, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(radiusPx);
        d.setGradientCenter(cx, cy);
        d.setColors(new int[]{withAlpha(color, 0x40), withAlpha(color, 0x00)});
        return d;
    }

    private static void roundClip(View v, final int radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static int blend(int top, int bottom, float amount) {
        return (Integer) new ArgbEvaluator().evaluate(amount, bottom, top);
    }

    /** Average colour of the saturated pixels of an icon, lifted to a usable brightness. */
    private static int dominantColor(Drawable d, int fallback) {
        if (d == null) return fallback;
        try {
            Bitmap bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, 24, 24);
            d.draw(c);
            float r = 0, g = 0, b = 0, w = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int p = bmp.getPixel(x, y);
                    float a = Color.alpha(p) / 255f;
                    Color.colorToHSV(p, hsv);
                    float weight = a * hsv[1] * hsv[2];
                    r += Color.red(p) * weight;
                    g += Color.green(p) * weight;
                    b += Color.blue(p) * weight;
                    w += weight;
                }
            }
            bmp.recycle();
            if (w < 8f) return fallback; // black/white/grey icon: no real colour
            int avg = Color.rgb(Math.round(r / w), Math.round(g / w), Math.round(b / w));
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.max(hsv[1], 0.55f);
            hsv[2] = Math.max(0.65f, Math.min(hsv[2], 0.95f));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    // ---------------------------------------------------------------- custom views

    /** Cards, then the focused card, then the ring: draw order without translationZ shadows. */
    private static final class ShelfLayout extends FrameLayout {
        private int focused = -1;

        ShelfLayout(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
            setChildrenDrawingOrderEnabled(true);
        }

        void setFocusedChild(int viewIndex) {
            focused = viewIndex;
            invalidate();
        }

        @Override
        protected int getChildDrawingOrder(int count, int i) {
            int ringIdx = count - 1;
            int f = focused;
            if (f < 0 || f >= ringIdx || count < 3) return i;
            if (i == ringIdx) return ringIdx;
            if (i == ringIdx - 1) return f;
            return i < f ? i : i + 1;
        }
    }

    /** Full-screen fine grid, faded by an ellipse. Drawn once. */
    private static final class GridBackdrop extends View {
        private final Paint paint = new Paint();
        private final float scale;
        private float[] lines = new float[0];

        GridBackdrop(Context context, float scale) {
            super(context);
            this.scale = scale;
            setWillNotDraw(false);
            paint.setStrokeWidth(1f);
            paint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float step = 32f * scale;
            int cols = (int) (w / step) + 2;
            int rows = (int) (h / step) + 2;
            lines = new float[(cols + rows) * 4];
            int n = 0;
            for (int i = 0; i < cols; i++) {
                float x = i * step - 1f;
                lines[n++] = x;
                lines[n++] = 0;
                lines[n++] = x;
                lines[n++] = h;
            }
            for (int i = 0; i < rows; i++) {
                float y = i * step - 1f;
                lines[n++] = 0;
                lines[n++] = y;
                lines[n++] = w;
                lines[n++] = y;
            }
            float cx = w * 0.5f;
            float cy = h * 0.7f;
            RadialGradient g = new RadialGradient(cx, cy, 600f * scale,
                    new int[]{GRID_LINE, 0x00FFFFFF}, new float[]{0f, 0.78f}, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(1f, 0.6f, cx, cy);
            g.setLocalMatrix(m);
            paint.setShader(g);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawLines(lines, paint);
        }
    }

    /** Small line icons. */
    private static final class Glyph extends View {
        static final int GRID = 0;
        static final int GEAR = 1;
        static final int HOME = 2;
        static final int CHEVRON = 3;
        static final int PLAY = 4;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final Path path = new Path();
        private final int kind;

        Glyph(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float u = getWidth() / 24f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * u);
            switch (kind) {
                case GRID: {
                    float r = 2.2f * u;
                    float[] xs = {3f, 13.5f};
                    for (float y : xs) {
                        for (float x : xs) {
                            box.set(x * u, y * u, (x + 7.5f) * u, (y + 7.5f) * u);
                            canvas.drawRoundRect(box, r, r, paint);
                        }
                    }
                    break;
                }
                case GEAR: {
                    float c = 12f * u;
                    paint.setStrokeWidth(3.2f * u);
                    canvas.drawCircle(c, c, 6f * u, paint);
                    paint.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 8; i++) {
                        canvas.save();
                        canvas.rotate(i * 45f, c, c);
                        box.set(c - 1.8f * u, 0.5f * u, c + 1.8f * u, 5f * u);
                        canvas.drawRoundRect(box, 0.8f * u, 0.8f * u, paint);
                        canvas.restore();
                    }
                    break;
                }
                case HOME: {
                    path.reset();
                    path.moveTo(4f * u, 10f * u);
                    path.lineTo(12f * u, 3.5f * u);
                    path.lineTo(20f * u, 10f * u);
                    path.lineTo(20f * u, 20f * u);
                    path.lineTo(14.5f * u, 20f * u);
                    path.lineTo(14.5f * u, 14f * u);
                    path.lineTo(9.5f * u, 14f * u);
                    path.lineTo(9.5f * u, 20f * u);
                    path.lineTo(4f * u, 20f * u);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                }
                case CHEVRON: {
                    paint.setStrokeWidth(2.6f * u);
                    path.reset();
                    path.moveTo(5f * u, 8.5f * u);
                    path.lineTo(12f * u, 15.5f * u);
                    path.lineTo(19f * u, 8.5f * u);
                    canvas.drawPath(path, paint);
                    break;
                }
                default: {
                    paint.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(7f * u, 4.5f * u);
                    path.lineTo(7f * u, 19.5f * u);
                    path.lineTo(19f * u, 12f * u);
                    path.close();
                    canvas.drawPath(path, paint);
                }
            }
        }
    }
}
