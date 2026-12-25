package com.manas.lumen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private static final int MAX_DOCK = 6;

    private static class App {
        String label;
        ComponentName name;
        Drawable icon;
    }

    private final List<App> apps = new ArrayList<>();
    private final List<App> shown = new ArrayList<>();
    private LinearLayout home, drawer, dock;
    private EditText search;
    private BaseAdapter adapter;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("lumen", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66000000, 0x11000000, 0x88000000}));
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        buildHome();
        buildDrawer();
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    private void buildHome() {
        home = column();
        home.setPadding(dp(48), dp(56), dp(48), dp(24));

        TextClock time = clock("h:mm", "HH:mm", 112, "sans-serif-thin");
        TextClock date = clock("EEEE, d MMMM", "EEEE, d MMMM", 20, "sans-serif-light");
        date.setAlpha(0.8f);
        home.addView(time);
        home.addView(date);
        home.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));

        dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(16), dp(12), dp(16), dp(12));
        dock.setBackground(pill(0x33FFFFFF, 36));
        home.addView(dock, new LinearLayout.LayoutParams(-2, -2));

        GestureDetector swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (vy < -800 && Math.abs(vy) > Math.abs(vx)) openDrawer();
                return true;
            }
        });
        home.setOnTouchListener((v, e) -> swipe.onTouchEvent(e));
    }

    private void buildDrawer() {
        drawer = column();
        drawer.setBackgroundColor(0xF20E1014);
        drawer.setPadding(dp(48), dp(32), dp(48), 0);
        drawer.setClickable(true);
        drawer.setVisibility(View.GONE);

        search = new EditText(this);
        search.setHint("Search apps");
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0x88FFFFFF);
        search.setPadding(dp(24), dp(14), dp(24), dp(14));
        search.setBackground(pill(0x22FFFFFF, 28));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable s) {}
        });
        drawer.addView(search, new LinearLayout.LayoutParams(dp(420), -2));

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(120));
        grid.setVerticalSpacing(dp(20));
        grid.setPadding(0, dp(28), 0, dp(28));
        grid.setClipToPadding(false);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int p) { return shown.get(p); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View old, ViewGroup parent) {
                return tile(shown.get(p), true);
            }
        };
        grid.setAdapter(adapter);
        drawer.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private View tile(App app, boolean labelled) {
        LinearLayout box = column();
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(app.icon);
        box.addView(icon, new LinearLayout.LayoutParams(dp(60), dp(60)));
        if (labelled) {
            TextView t = text(app.label, 13);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, 0);
            box.addView(t);
        }
        box.setContentDescription(app.label);
        box.setOnClickListener(v -> launch(app));
        box.setOnLongClickListener(v -> { menu(app); return true; });
        return box;
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        apps.clear();
        for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            App a = new App();
            a.label = r.loadLabel(pm).toString();
            a.name = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
            a.icon = r.loadIcon(pm);
            apps.add(a);
        }
        apps.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
        filter();
        refreshDock();
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase();
        shown.clear();
        for (App a : apps) if (a.label.toLowerCase().contains(q)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private List<String> favourites() {
        String s = prefs.getString("dock", "");
        return new ArrayList<>(s.isEmpty() ? Collections.emptyList() : Arrays.asList(s.split("\n")));
    }

    private void refreshDock() {
        dock.removeAllViews();
        for (String f : favourites())
            for (App a : apps)
                if (a.name.flattenToString().equals(f)) dock.addView(tile(a, false));
        TextView all = text("All apps", 15);
        all.setPadding(dp(24), dp(20), dp(24), dp(20));
        all.setOnClickListener(v -> openDrawer());
        dock.addView(all);
    }

    private void menu(App app) {
        String key = app.name.flattenToString();
        List<String> fav = favourites();
        boolean pinned = fav.contains(key);
        String[] items = {pinned ? "Remove from dock" : "Add to dock", "App info", "Uninstall"};
        new AlertDialog.Builder(this).setTitle(app.label).setItems(items, (d, which) -> {
            if (which == 0) {
                // Drop entries for apps that are no longer installed
                fav.removeIf(f -> apps.stream().noneMatch(a -> a.name.flattenToString().equals(f)));
                if (pinned) fav.remove(key);
                else if (fav.size() < MAX_DOCK) fav.add(key);
                else Toast.makeText(this, "The dock is full", Toast.LENGTH_SHORT).show();
                prefs.edit().putString("dock", String.join("\n", fav)).apply();
                refreshDock();
            } else {
                Uri uri = Uri.fromParts("package", app.name.getPackageName(), null);
                startActivity(new Intent(which == 1
                        ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                        : Intent.ACTION_DELETE, uri));
            }
        }).show();
    }

    private void launch(App app) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(app.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open " + app.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void openDrawer() {
        drawer.setVisibility(View.VISIBLE);
        home.setVisibility(View.INVISIBLE);
        drawer.setAlpha(0);
        drawer.animate().alpha(1).setDuration(180).start();
    }

    private void closeDrawer() {
        search.setText("");
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(search.getWindowToken(), 0);
        drawer.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
    }

    @Override protected void onResume() { super.onResume(); loadApps(); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); closeDrawer(); }
    @Override public void onBackPressed() { closeDrawer(); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        return t;
    }

    private TextClock clock(String h12, String h24, int sp, String font) {
        TextClock c = new TextClock(this);
        c.setFormat12Hour(h12);
        c.setFormat24Hour(h24);
        c.setTextSize(sp);
        c.setTextColor(Color.WHITE);
        c.setTypeface(Typeface.create(font, Typeface.NORMAL));
        c.setGravity(Gravity.CENTER);
        return c;
    }

    private GradientDrawable pill(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
