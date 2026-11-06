package app.mibox.launcher;

import android.animation.AnimatorSet;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.animation.ObjectAnimator;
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
import android.provider.Settings;
import android.view.KeyEvent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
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
 * Home screen: hero on top, a dock with 4 fixed tiles (3 pinned apps + "Other"),
 * and a bottom sheet listing every other installed app.
 *
 * Layout numbers come from a 1280x720 design and are scaled to the real screen by {@link #s}.
 * Only transform and alpha are animated (cheap on a low-end box).
 */
public class MainActivity extends Activity {

    // Palette
    private static final int BG = 0xFF0A0F1F;
    private static final int BG_MID = 0xFF111A36;
    private static final int BG_END = 0xFF1B1238;
    private static final int GLOW_DEFAULT = 0xFF4C6FFF;
    private static final int SURFACE = 0xFF182036;
    private static final int SURFACE2 = 0xFF222B47;
    private static final int LINE = 0xFF36425F;
    private static final int MUTED = 0xFFA3ACB9;
    private static final int TEXT = 0xFFF2F4F7;
    private static final int MUTED_LIGHT = 0xFFD5DBE6;
    private static final int ACCENT = 0xFFF5B93E;
    private static final int DOCK_BG = 0xB3101626;
    private static final int GLASS_EDGE = 0x1FFFFFFF;
    private static final int TRANSPARENT = 0x00000000;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // Easing curves taken from the design mockup
    private static final PathInterpolator SPRING = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    private static final PathInterpolator SMOOTH = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final PathInterpolator SHEET = new PathInterpolator(0.22f, 1.12f, 0.36f, 1f);
    private static final PathInterpolator ITEM = new PathInterpolator(0.34f, 1.4f, 0.64f, 1f);
    private static final PathInterpolator HERO = new PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    private static final PathInterpolator PILL = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private static final float TILE_W = 200f;
    private static final float TILE_H = 170f;
    private static final float PITCH = 224f; // tile width + gap
    private static final float SHEET_H = 400f;
    private static final int OTHER = 3;


    private float s = 1f;

    private FrameLayout root;
    private View glow;
    private GradientDrawable glowDrawable;
    private ValueAnimator glowAnim;
    private int glowColor = GLOW_DEFAULT;
    private LinearLayout hero;
    private LinearLayout heroText;
    private TextView heroTitle;
    private TextView heroHint;
    private FrameLayout bannerBox;
    private ImageView bannerImg;
    private TextView bannerMono;
    private GridGlyph bannerGlyph;
    private LinearLayout nav;
    private View pill;
    private FrameLayout gearBtn;
    private View scrim;
    private LinearLayout sheet;
    private GridView grid;

    private final Tile[] tiles = new Tile[4];
    private final AppEntry[] pinned = new AppEntry[3];
    private final List<AppEntry> others = new ArrayList<>();
    private OthersAdapter adapter;

    private int curIdx = -1;
    private boolean sheetOpen = false;
    private AnimatorSet pillAnim;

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

        buildUi();
        setContentView(root);

        reload();
        applyFocus(0, false);
        tiles[0].root.requestFocus();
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
        if (!sheetOpen && getCurrentFocus() == null && curIdx >= 0) {
            tiles[curIdx].root.requestFocus();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // HOME pressed while we are already the launcher.
        if (sheetOpen) {
            closeSheet();
        } else {
            tiles[0].root.requestFocus();
        }
    }

    @Override
    public void onBackPressed() {
        // A launcher must never finish itself.
        if (sheetOpen) {
            closeSheet();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!sheetOpen && (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS)) {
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
        others.clear();
        for (AppEntry e : all) {
            boolean isPinned = false;
            for (AppEntry p : pinned) {
                if (p == e) isPinned = true;
            }
            if (!isPinned) others.add(e);
        }

        for (int i = 0; i <= OTHER; i++) {
            bindTile(i);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (curIdx >= 0) bindHero(curIdx);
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

    private void launch(AppEntry e) {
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
        GradientDrawable bgGradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{BG, BG_MID, BG_END});
        root.setBackground(bgGradient);
        root.setClipChildren(false);

        // Soft colour glow behind the hero; its colour follows the focused app.
        glow = new View(this);
        glowDrawable = new GradientDrawable();
        glowDrawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowDrawable.setGradientRadius(px(620));
        glowDrawable.setGradientCenter(0.72f, 0.22f);
        glowDrawable.setColors(new int[]{withAlpha(GLOW_DEFAULT, 0x70), withAlpha(GLOW_DEFAULT, 0x00)});
        glow.setBackground(glowDrawable);
        root.addView(glow, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        column.setPadding(px(48), px(32), px(48), px(28));
        root.addView(column, new FrameLayout.LayoutParams(MATCH, MATCH));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.addView(text(getString(R.string.header_title), 18, MUTED, true),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(MUTED);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(18));
        header.addView(clock, new LinearLayout.LayoutParams(WRAP, WRAP));

        gearBtn = new FrameLayout(this);
        gearBtn.setFocusable(true);
        gearBtn.setClickable(true);
        gearBtn.setContentDescription(getString(R.string.settings));
        if (Build.VERSION.SDK_INT >= 26) gearBtn.setDefaultFocusHighlightEnabled(false);
        gearBtn.setBackground(gearBackground(false));
        gearBtn.addView(new GearGlyph(this), new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER));
        gearBtn.setOnClickListener(v -> openSettings());
        gearBtn.setOnFocusChangeListener((v, hasFocus) -> {
            gearBtn.setBackground(gearBackground(hasFocus));
            v.animate().cancel();
            v.animate().scaleX(hasFocus ? 1.15f : 1f).scaleY(hasFocus ? 1.15f : 1f)
                    .setDuration(250).setInterpolator(SPRING).start();
        });
        gearBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                tiles[Math.max(curIdx, 0)].root.requestFocus();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(px(40), px(40));
        gearLp.leftMargin = px(16);
        header.addView(gearBtn, gearLp);
        column.addView(header, new LinearLayout.LayoutParams(MATCH, px(40)));

        // Hero
        hero = new LinearLayout(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setBackground(rect(0xB3182036, 28, 1, GLASS_EDGE, false));
        hero.setPadding(px(48), px(24), px(48), px(24));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        left.addView(text(getString(R.string.selected_label), 20, MUTED, false),
                new LinearLayout.LayoutParams(WRAP, WRAP));

        heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroTitle = text("", 72, TEXT, true);
        heroHint = text("", 24, MUTED, false);
        heroText.addView(heroTitle, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hintLp.topMargin = px(10);
        heroText.addView(heroHint, hintLp);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        htLp.topMargin = px(14);
        left.addView(heroText, htLp);
        hero.addView(left, new LinearLayout.LayoutParams(0, WRAP, 1f));

        bannerBox = new FrameLayout(this);
        bannerBox.setBackground(rect(SURFACE2, 20, 0, 0, false));
        final float bannerRadius = px(20);
        bannerBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), bannerRadius);
            }
        });
        bannerBox.setClipToOutline(true);
        bannerImg = new ImageView(this);
        bannerImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bannerBox.addView(bannerImg, new FrameLayout.LayoutParams(MATCH, MATCH));
        bannerMono = text("", 120, TEXT, true);
        bannerMono.setGravity(Gravity.CENTER);
        bannerBox.addView(bannerMono, new FrameLayout.LayoutParams(MATCH, MATCH));
        bannerGlyph = new GridGlyph(this);
        bannerBox.addView(bannerGlyph, new FrameLayout.LayoutParams(px(120), px(120), Gravity.CENTER));
        hero.addView(bannerBox, new LinearLayout.LayoutParams(px(440), px(248)));

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(MATCH, px(310));
        heroLp.topMargin = px(16);
        column.addView(hero, heroLp);

        // Flexible space between hero and dock
        column.addView(new View(this), new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // Dock
        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.VERTICAL);
        nav.setGravity(Gravity.END);
        nav.setClipChildren(false);
        TextView dockHint = text(getString(R.string.dock_hint), 18, MUTED, false);
        dockHint.setPadding(0, 0, px(40), 0);
        nav.addView(dockHint, new LinearLayout.LayoutParams(WRAP, WRAP));

        FrameLayout dock = new FrameLayout(this);
        dock.setClipChildren(false);
        dock.setClipToPadding(false); // let the scaled focused tile and ring draw past the padding box
        dock.setBackground(rect(DOCK_BG, 28, 1, GLASS_EDGE, false));
        dock.setPadding(px(28), px(24), px(28), px(24));

        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            tiles[i] = new Tile(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(TILE_W), px(TILE_H));
            if (i < 3) lp.rightMargin = px(24);
            row.addView(tiles[i].root, lp);
            tiles[i].root.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && !sheetOpen) applyFocus(idx, true);
            });
            tiles[i].root.setOnClickListener(v -> onTileClick(idx));
            tiles[i].root.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    gearBtn.requestFocus();
                    return true;
                }
                return false;
            });
        }
        dock.addView(row, new FrameLayout.LayoutParams(WRAP, WRAP));

        pill = new View(this);
        pill.setBackground(rect(ACCENT, 3, 0, 0, false));
        FrameLayout.LayoutParams pillLp =
                new FrameLayout.LayoutParams(px(72), px(6), Gravity.BOTTOM | Gravity.START);
        pillLp.leftMargin = px(64);
        pillLp.bottomMargin = -px(15);
        dock.addView(pill, pillLp);

        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        dockLp.topMargin = px(10);
        nav.addView(dock, dockLp);
        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        navLp.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(nav, navLp);

        // Scrim
        scrim = new View(this);
        scrim.setBackgroundColor(0xE60A0F1F);
        scrim.setAlpha(0f);
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        // Bottom sheet
        sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(SURFACE);
        float r = px(28);
        sheetBg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setPadding(px(36), px(32), px(36), px(32));

        LinearLayout sheetHeader = new LinearLayout(this);
        sheetHeader.setGravity(Gravity.CENTER_VERTICAL);
        sheetHeader.addView(text(getString(R.string.sheet_title), 28, TEXT, true),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        sheetHeader.addView(text(getString(R.string.sheet_hint), 18, MUTED, false),
                new LinearLayout.LayoutParams(WRAP, WRAP));
        sheet.addView(sheetHeader, new LinearLayout.LayoutParams(MATCH, px(36)));

        adapter = new OthersAdapter();
        grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(px(20));
        grid.setVerticalSpacing(px(20));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(ringDrawable(18, 4));
        grid.setDrawSelectorOnTop(true);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> launch(others.get(position)));
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        gridLp.topMargin = px(24);
        sheet.addView(grid, gridLp);

        sheet.setVisibility(View.GONE);
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(MATCH, px(SHEET_H), Gravity.BOTTOM);
        sheetLp.leftMargin = px(48);
        sheetLp.rightMargin = px(48);
        root.addView(sheet, sheetLp);
    }

    // ---------------------------------------------------------------- dock tile

    private final class Tile {
        final FrameLayout root;
        final FrameLayout iconBox;
        final ImageView icon;
        final TextView mono;
        final TextView name;
        final View ring;

        Tile(int index) {
            root = new FrameLayout(MainActivity.this);
            root.setFocusable(true);
            root.setClickable(true);
            if (Build.VERSION.SDK_INT >= 26) root.setDefaultFocusHighlightEnabled(false);
            root.setBackground(index == OTHER
                    ? rect(SURFACE, 18, 2, MUTED, true)
                    : rect(SURFACE, 18, 2, LINE, false));
            root.setClipChildren(false);
            root.setPivotX(px(TILE_W / 2f));
            root.setPivotY(px(TILE_H * 0.85f));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            root.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));

            iconBox = new FrameLayout(MainActivity.this);
            iconBox.setBackground(rect(SURFACE2, 20, 0, 0, false));
            col.addView(iconBox, new LinearLayout.LayoutParams(px(84), px(84)));

            icon = new ImageView(MainActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setPadding(px(10), px(10), px(10), px(10));
            iconBox.addView(icon, new FrameLayout.LayoutParams(MATCH, MATCH));

            mono = text("", 32, TEXT, true);
            mono.setGravity(Gravity.CENTER);
            iconBox.addView(mono, new FrameLayout.LayoutParams(MATCH, MATCH));

            if (index == OTHER) {
                GridGlyph glyph = new GridGlyph(MainActivity.this);
                iconBox.addView(glyph, new FrameLayout.LayoutParams(px(44), px(44), Gravity.CENTER));
            }

            name = text("", 22, TEXT, true);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(MATCH, WRAP);
            nameLp.topMargin = px(14);
            nameLp.leftMargin = px(8);
            nameLp.rightMargin = px(8);
            col.addView(name, nameLp);

            ring = new View(MainActivity.this);
            ring.setBackground(ringDrawable(20, 4));
            ring.setAlpha(0f);
            FrameLayout.LayoutParams ringLp = new FrameLayout.LayoutParams(MATCH, MATCH);
            ringLp.setMargins(-px(2), -px(2), -px(2), -px(2));
            root.addView(ring, ringLp);
        }
    }

    private void bindTile(int i) {
        Tile t = tiles[i];
        if (i == OTHER) {
            t.name.setText("Other");
            return;
        }
        Pins.Pin pin = Pins.ALL[i];
        t.name.setText(pin.label);
        AppEntry e = pinned[i];
        if (e != null) {
            t.icon.setImageDrawable(e.info.loadIcon(getPackageManager()));
            t.mono.setVisibility(View.GONE);
            t.name.setTextColor(TEXT);
        } else {
            t.icon.setImageDrawable(null);
            t.mono.setText(pin.monogram);
            t.mono.setVisibility(View.VISIBLE);
            t.name.setTextColor(MUTED);
        }
    }

    private void onTileClick(int idx) {
        if (idx < OTHER) {
            launch(pinned[idx]);
            return;
        }
        final View v = tiles[OTHER].root;
        v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70).withEndAction(() -> {
            v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(350).setInterpolator(SPRING).start();
            openSheet();
        }).start();
    }

    // ---------------------------------------------------------------- focus + hero

    private void applyFocus(int idx, boolean animate) {
        if (idx == curIdx) return;
        curIdx = idx;

        for (int i = 0; i < 4; i++) {
            float scale = (i == idx) ? 1.12f : (Math.abs(i - idx) == 1 ? 1.04f : 1f);
            float ringAlpha = (i == idx) ? 1f : 0f;
            Tile t = tiles[i];
            t.root.setTranslationZ(i == idx ? 1f : 0f); // draw the focused tile above its neighbours
            if (animate) {
                t.root.animate().cancel();
                t.root.animate().scaleX(scale).scaleY(scale).setDuration(400).setInterpolator(SPRING).start();
                t.ring.animate().cancel();
                t.ring.animate().alpha(ringAlpha).setDuration(220).start();
            } else {
                t.root.setScaleX(scale);
                t.root.setScaleY(scale);
                t.ring.setAlpha(ringAlpha);
            }
        }

        float target = px(PITCH) * idx;
        if (pillAnim != null) pillAnim.cancel();
        if (animate) {
            ObjectAnimator tx = ObjectAnimator.ofFloat(pill, View.TRANSLATION_X, pill.getTranslationX(), target);
            ObjectAnimator sx = ObjectAnimator.ofFloat(pill, View.SCALE_X, pill.getScaleX(), 1.7f, 1f);
            pillAnim = new AnimatorSet();
            pillAnim.playTogether(tx, sx);
            pillAnim.setDuration(400);
            pillAnim.setInterpolator(PILL);
            pillAnim.start();
        } else {
            pill.setTranslationX(target);
        }

        if (animate) {
            swapHero();
        } else {
            bindHero(idx);
        }
    }

    private void swapHero() {
        final float dy = px(14);
        heroText.animate().cancel();
        bannerBox.animate().cancel();
        bannerBox.animate().alpha(0f).translationY(-dy).setDuration(140).setInterpolator(HERO).start();
        heroText.animate().alpha(0f).translationY(-dy).setDuration(140).setInterpolator(HERO)
                .withEndAction(() -> {
                    bindHero(curIdx);
                    heroText.setTranslationY(dy);
                    bannerBox.setTranslationY(dy);
                    heroText.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(HERO).start();
                    bannerBox.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(HERO).start();
                }).start();
    }

    private void bindHero(int idx) {
        int accent = GLOW_DEFAULT;
        AppEntry app = idx < OTHER ? pinned[idx] : null;
        if (app != null) {
            accent = dominantColor(app.info.loadIcon(getPackageManager()), GLOW_DEFAULT);
        }
        bannerBox.setBackground(rect(blend(accent, 0xFF0E1322, 0.30f), 20, 0, 0, false));
        setGlow(accent);
        if (idx == OTHER) {
            heroTitle.setText("Other");
            heroHint.setText(R.string.hint_other);
            bannerImg.setVisibility(View.GONE);
            bannerMono.setVisibility(View.GONE);
            bannerGlyph.setVisibility(View.VISIBLE);
            return;
        }
        Pins.Pin pin = Pins.ALL[idx];
        AppEntry e = pinned[idx];
        bannerGlyph.setVisibility(View.GONE);
        heroTitle.setText(pin.label);
        if (e == null) {
            heroHint.setText(R.string.hint_missing);
            bannerImg.setVisibility(View.GONE);
            bannerMono.setText(pin.monogram);
            bannerMono.setVisibility(View.VISIBLE);
            return;
        }
        heroHint.setText(R.string.hint_open);
        PackageManager pm = getPackageManager();
        Drawable d = e.info.activityInfo.loadBanner(pm);
        int pad = 0;
        if (d == null) {
            d = e.info.loadIcon(pm);
            pad = px(40);
        }
        bannerImg.setPadding(pad, pad, pad, pad);
        bannerImg.setImageDrawable(d);
        bannerImg.setVisibility(View.VISIBLE);
        bannerMono.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- bottom sheet

    private void openSheet() {
        if (sheetOpen) return;
        sheetOpen = true;
        nav.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        gearBtn.setFocusable(false);

        scrim.setVisibility(View.VISIBLE);
        scrim.animate().cancel();
        scrim.animate().alpha(0.6f).setDuration(480).setInterpolator(SMOOTH).start();

        hero.setPivotX(hero.getWidth() / 2f);
        hero.setPivotY(0f);
        hero.animate().scaleX(0.955f).scaleY(0.955f).setDuration(480).setInterpolator(SMOOTH).start();
        nav.animate().translationY(px(18)).setDuration(480).setInterpolator(SMOOTH).start();

        sheet.animate().cancel();
        sheet.setVisibility(View.VISIBLE);
        sheet.setTranslationY(px(SHEET_H) * 1.05f);
        sheet.animate().translationY(0f).setDuration(480).setInterpolator(SHEET).start();

        grid.setSelection(0);
        grid.requestFocus();
        staggerItems();
    }

    private void closeSheet() {
        if (!sheetOpen) return;
        sheetOpen = false;
        gearBtn.setFocusable(true);

        sheet.animate().cancel();
        sheet.animate().translationY(px(SHEET_H) * 1.05f).setDuration(400).setInterpolator(SMOOTH)
                .withEndAction(() -> {
                    if (!sheetOpen) sheet.setVisibility(View.GONE);
                }).start();
        scrim.animate().cancel();
        scrim.animate().alpha(0f).setDuration(400).setInterpolator(SMOOTH)
                .withEndAction(() -> {
                    if (!sheetOpen) scrim.setVisibility(View.GONE);
                }).start();
        hero.animate().scaleX(1f).scaleY(1f).setDuration(400).setInterpolator(SMOOTH).start();
        nav.animate().translationY(0f).setDuration(400).setInterpolator(SMOOTH).start();

        nav.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        tiles[OTHER].root.requestFocus();
    }

    /** Items pop in from below, 56 ms apart. Runs right after the first layout, before the first draw. */
    private void staggerItems() {
        grid.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = grid.getViewTreeObserver();
                if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                int n = grid.getChildCount();
                for (int i = 0; i < n; i++) {
                    View c = grid.getChildAt(i);
                    c.animate().cancel();
                    c.setAlpha(0f);
                    c.setTranslationY(px(40));
                    c.animate().alpha(1f).translationY(0f)
                            .setStartDelay(i * 56L).setDuration(350).setInterpolator(ITEM).start();
                }
                return true;
            }
        });
    }

    private final class OthersAdapter extends BaseAdapter {

        private final class Holder {
            ImageView icon;
            TextView name;
        }

        @Override
        public int getCount() {
            return others.size();
        }

        @Override
        public Object getItem(int position) {
            return others.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            View v = convertView;
            if (v == null) {
                LinearLayout item = new LinearLayout(MainActivity.this);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(px(22), 0, px(22), 0);
                item.setBackground(rect(SURFACE2, 18, 2, LINE, false));
                item.setLayoutParams(new AbsListView.LayoutParams(MATCH, px(120)));

                h = new Holder();
                h.icon = new ImageView(MainActivity.this);
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                h.icon.setPadding(px(4), px(4), px(4), px(4));
                h.icon.setBackground(rect(LINE, 14, 0, 0, false));
                item.addView(h.icon, new LinearLayout.LayoutParams(px(56), px(56)));

                h.name = text("", 22, TEXT, true);
                LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                nameLp.leftMargin = px(18);
                item.addView(h.name, nameLp);

                item.setTag(h);
                v = item;
            } else {
                h = (Holder) v.getTag();
                v.animate().cancel();
                v.setAlpha(1f);
                v.setTranslationY(0f);
            }
            AppEntry e = others.get(position);
            h.icon.setImageDrawable(e.info.loadIcon(getPackageManager()));
            h.name.setText(e.label);
            return v;
        }
    }

    // ---------------------------------------------------------------- helpers

    private int px(float v) {
        return Math.round(v * s);
    }

    private TextView text(String str, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(str);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static int blend(int top, int bottom, float amount) {
        return (Integer) new ArgbEvaluator().evaluate(amount, bottom, top);
    }

    private void setGlow(int color) {
        if (glowAnim != null) glowAnim.end(); // jump to its final colour, never freeze mid-way
        if (color == glowColor) return;
        final int from = glowColor;
        final int to = color;
        glowColor = color;
        glowAnim = ValueAnimator.ofFloat(0f, 1f);
        glowAnim.setDuration(500);
        glowAnim.addUpdateListener(a -> {
            int c = blend(to, from, (float) a.getAnimatedValue());
            glowDrawable.setColors(new int[]{withAlpha(c, 0x70), withAlpha(c, 0x00)});
        });
        glowAnim.start();
    }

    /** Average colour of the saturated pixels of an icon, lifted to a usable glow brightness. */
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

    private GradientDrawable rect(int fill, float radius, int strokeWidth, int strokeColor, boolean dashed) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radius));
        if (strokeWidth > 0) {
            if (dashed) {
                d.setStroke(px(strokeWidth), strokeColor, px(8), px(6));
            } else {
                d.setStroke(px(strokeWidth), strokeColor);
            }
        }
        return d;
    }

    private GradientDrawable gearBackground(boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(focused ? 0x33FFFFFF : 0x14FFFFFF);
        d.setStroke(px(focused ? 3 : 1), focused ? ACCENT : GLASS_EDGE);
        return d;
    }

    private GradientDrawable ringDrawable(float radius, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(TRANSPARENT);
        d.setCornerRadius(px(radius));
        d.setStroke(px(strokeWidth), ACCENT);
        return d;
    }

    /** Settings gear: ring with eight teeth. */
    private static final class GearGlyph extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tooth = new RectF();

        GearGlyph(Context context) {
            super(context);
            paint.setColor(MUTED_LIGHT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float u = getWidth() / 24f;
            float c = 12f * u;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f * u);
            canvas.drawCircle(c, c, 6f * u, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 8; i++) {
                canvas.save();
                canvas.rotate(i * 45f, c, c);
                tooth.set(c - 1.8f * u, 0.5f * u, c + 1.8f * u, 5f * u);
                canvas.drawRoundRect(tooth, 0.8f * u, 0.8f * u, paint);
                canvas.restore();
            }
        }
    }

    /** Four rounded squares: the "all apps" glyph. */
    private static final class GridGlyph extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        GridGlyph(Context context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(TEXT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float u = getWidth() / 56f;
            paint.setStrokeWidth(3f * u);
            float r = 3f * u;
            float[] xs = {8f, 32f};
            float[] ys = {8f, 32f};
            for (float y : ys) {
                for (float x : xs) {
                    box.set(x * u, y * u, (x + 16f) * u, (y + 16f) * u);
                    canvas.drawRoundRect(box, r, r, paint);
                }
            }
        }
    }
}
