package com.cownow.rsmod;

import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import com.cownow.rsmod.dump.DumpService;
import com.cownow.rsmod.dump.Relocator;
import com.cownow.rsmod.status.HookReporter;
import com.cownow.rsmod.status.StatusStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private MaterialSwitch swIntegrity;
    private MaterialSwitch swSig;
    private MaterialSwitch swPay;
    private MaterialSwitch swCompliance;
    private MaterialSwitch swAdSkip;
    private MaterialSwitch swPushById;
    private MaterialSwitch swNative;
    private MaterialSwitch swAllProcesses;
    private MaterialSwitch swStrict;
    private MaterialSwitch swToastOnStart;

    private TextInputLayout tilMask;
    private TextInputLayout tilRva;
    private TextInputEditText etMask;
    private TextInputEditText etRva;

    private Chip chipStatus;
    private SharedPreferences prefs;
    private int currentTab = 0;
    private static final String KEY_TAB = "tab";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = Config.uiPrefs(this);
        applyThemeMode();   // 必须在 setContentView 之前
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // 首次打开就把默认值落盘并打上 cfg_written：游戏侧 prefs 通道才认这份文件
        Config.ensureWritten(this);

        bindRows();
        bindAdvanced();
        bindStatus();
        bindDump();
        bindTabs(savedInstanceState);
        bindFeedback();
        bindSettings();

        findViewById(R.id.btn_export).setOnClickListener(v -> exportRva());
        findViewById(R.id.btn_dump).setOnClickListener(v -> startDump());
        findViewById(R.id.btn_dump_refresh).setOnClickListener(v -> bindDump());
        findViewById(R.id.btn_apply_rva).setOnClickListener(v -> applyDumpRvas());

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_save) {
                save();
                return true;
            }
            if (id == R.id.action_reset) {
                confirmReset();
                return true;
            }
            return false;
        });

        ((TextView) findViewById(R.id.tv_targets)).setText(targetTable());
        ((TextView) findViewById(R.id.tv_paths)).setText(pathTable());
    }

    // ---------------- 顶部导航 ----------------

    private void bindTabs(Bundle savedInstanceState) {
        final TabLayout tabs = findViewById(R.id.tab_bar);

        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showTab(tab.getPosition(), true);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                showTab(tab.getPosition(), true);
            }
        });

        int index = savedInstanceState == null ? 0 : savedInstanceState.getInt(KEY_TAB, 0);
        rebuildTabs(index);
    }

    /** 按导航栏风格（图标+文字 / 纯文本）重建四个 Tab，并选中指定页。 */
    private void rebuildTabs(int selected) {
        TabLayout tabs = findViewById(R.id.tab_bar);
        boolean withIcon = !Config.NAV_TEXT.equals(prefs.getString(Config.K_NAV_STYLE, Config.NAV_ICONS));

        tabs.clearOnTabSelectedListeners();
        tabs.removeAllTabs();
        addTab(tabs, withIcon, R.string.tab_features, R.drawable.ic_tab_features);
        addTab(tabs, withIcon, R.string.tab_advanced, R.drawable.ic_tab_advanced);
        addTab(tabs, withIcon, R.string.tab_feedback, R.drawable.ic_tab_feedback);
        addTab(tabs, withIcon, R.string.tab_settings, R.drawable.ic_tab_settings);

        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showTab(tab.getPosition(), true);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                showTab(tab.getPosition(), true);
            }
        });

        int index = Math.max(0, Math.min(selected, tabs.getTabCount() - 1));
        TabLayout.Tab tab = tabs.getTabAt(index);
        if (tab != null) {
            tab.select();
        }
        // addTab 时首个 tab 已被自动选中，再 select() 只会触发 reselect，
        // 所以这里显式刷一次，保证首屏只显示当前页
        showTab(index, false);
    }

    private void addTab(TabLayout tabs, boolean withIcon, int titleRes, int iconRes) {
        TabLayout.Tab tab = tabs.newTab().setText(titleRes);
        if (withIcon) {
            tab.setIcon(iconRes);
        }
        tabs.addTab(tab);
    }

    /** 0=功能 1=高级（含 RVA 相关内容）2=反馈 3=设置；切换时只显示当前页的卡片。 */
    private void showTab(int index, boolean scrollTop) {
        currentTab = index;
        setVisible(R.id.card_header, index == 0);
        setVisible(R.id.card_apk, index == 0);
        setVisible(R.id.card_hero, index == 0);
        setVisible(R.id.card_advanced, index == 1);
        setVisible(R.id.card_dump, index == 1);
        setVisible(R.id.card_targets, index == 1);
        setVisible(R.id.card_paths, index == 1);
        setVisible(R.id.card_tips, index == 1);
        setVisible(R.id.card_feedback, index == 2);
        setVisible(R.id.card_settings, index == 3);
        if (scrollTop) {
            scrollToTop();
        }
    }

    private void setVisible(int id, boolean visible) {
        View v = findViewById(id);
        if (v != null) {
            v.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void scrollToTop() {
        NestedScrollView scroll = findViewById(R.id.scroll);
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_TAB, currentTab);
    }

    // ---------------- 开关行 ----------------

    private void bindRows() {
        LinearLayout apk = findViewById(R.id.group_apk);
        swIntegrity = addRow(apk, R.drawable.ic_shield,
                R.string.ui_row_integrity, R.string.ui_row_integrity_sub,
                prefs.getBoolean(Config.K_INTEGRITY, true));

        // 签名校验绕过：FairGuard 的保护，暂时不考虑，开关只占位
        View sigRow = addRowView(apk, R.drawable.ic_lock,
                getString(R.string.ui_row_sig), getString(R.string.ui_row_sig_sub), false);
        sigRow.setOnClickListener(null);
        sigRow.setAlpha(0.6f);
        MaterialSwitch sigSwitch = sigRow.findViewById(R.id.row_switch);
        sigSwitch.setEnabled(false);
        sigSwitch.setChecked(false);

        swPay = addRow(apk, R.drawable.ic_pay,
                R.string.ui_row_pay, R.string.ui_row_pay_sub,
                prefs.getBoolean(Config.K_PAY, true));
        swCompliance = addRow(apk, R.drawable.ic_timer,
                R.string.ui_row_compliance, R.string.ui_row_compliance_sub,
                prefs.getBoolean(Config.K_COMPLIANCE, true));
        swPushById = addRow(apk, R.drawable.ic_gift,
                R.string.ui_row_push, R.string.ui_row_push_sub,
                prefs.getBoolean(Config.K_PUSH_BY_ID, false));
        swAdSkip = addRow(apk, R.drawable.ic_skip,
                R.string.ui_row_adskip, R.string.ui_row_adskip_sub,
                prefs.getBoolean(Config.K_AD_SKIP, true));

        LinearLayout hero = findViewById(R.id.group_hero);
        swNative = addRow(hero, R.drawable.ic_power,
                R.string.ui_row_native, R.string.ui_row_native_sub,
                prefs.getBoolean(Config.K_NATIVE, true));
        swAllProcesses = addRow(hero, R.drawable.ic_layers,
                R.string.ui_row_allproc, R.string.ui_row_allproc_sub,
                prefs.getBoolean(Config.K_ALL_PROCESSES, false));
        swStrict = addRow(hero, R.drawable.ic_lock,
                R.string.ui_row_strict, R.string.ui_row_strict_sub,
                prefs.getBoolean(Config.K_STRICT_VERIFY, false));
    }

    private MaterialSwitch addRow(LinearLayout group, int iconRes, int titleRes, int subtitleRes, boolean checked) {
        View row = addRowView(group, iconRes, getString(titleRes), getString(subtitleRes), checked);
        return row.findViewById(R.id.row_switch);
    }

    private View addRowView(LinearLayout group, int iconRes, String title, String subtitle, boolean checked) {
        View row = getLayoutInflater().inflate(R.layout.item_switch_row, group, false);
        ((ImageView) row.findViewById(R.id.row_icon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        ((TextView) row.findViewById(R.id.row_subtitle)).setText(subtitle);

        final MaterialSwitch sw = row.findViewById(R.id.row_switch);
        sw.setChecked(checked);

        // 整行可点，点一下切换开关（Material 列表常见交互）
        row.setOnClickListener(v -> sw.toggle());
        group.addView(row);
        return row;
    }

    // ---------------- 输入区 ----------------

    private void bindAdvanced() {
        tilMask = findViewById(R.id.til_mask);
        tilRva = findViewById(R.id.til_rva);
        etMask = findViewById(R.id.et_mask);
        etRva = findViewById(R.id.et_rva);

        etMask.setText(prefs.getString(Config.K_NATIVE_MASK, Config.DEFAULT_MASK));
        etRva.setText(prefs.getString(Config.K_NATIVE_RVA, ""));

        etMask.addTextChangedListener(afterEdit(() -> tilMask.setError(null)));
        etRva.addTextChangedListener(afterEdit(() -> tilRva.setError(null)));
    }

    /**
     * 状态判定（LSPosed 是按作用域注入的，模块进程里 Class.forName 拿不到 Xposed 类）：
     *   1) 游戏进程心跳 —— 最直接的“模块真的在游戏里生效”证据
     *   2) 自身注入 / 本进程存在 XposedBridge —— 说明框架把模块注入进了本应用
     *   3) 都没有 —— 未检测到，给出提示
     */
    private void bindStatus() {
        chipStatus = findViewById(R.id.chip_status);
        TextView detail = findViewById(R.id.tv_status_detail);

        long gameTime = StatusStore.gameTime(this);
        String cfg = StatusStore.gameCfg(this);
        boolean cfgFailed = Config.SRC_DEFAULTS.equals(cfg);
        boolean framework = isFrameworkPresent();
        boolean self = HookReporter.selfInjected || StatusStore.selfTime(this) > 0;

        if (gameTime > 0 && !cfgFailed) {
            applyChip(true, R.string.ui_status_active);
            detail.setText(getString(R.string.ui_status_detail_game,
                    formatTime(gameTime), cfgLabel(cfg)));
        } else if (gameTime > 0) {
            // 已注入但读配置失败：开关怎么点都不会生效，必须显式报出来
            applyChip(false, R.string.ui_status_config_failed);
            detail.setText(getString(R.string.ui_status_detail_game_bad, formatTime(gameTime)));
        } else if (self || framework) {
            applyChip(true, R.string.ui_status_active);
            detail.setText(R.string.ui_status_detail_self);
        } else {
            applyChip(false, R.string.ui_status_unknown);
            detail.setText(R.string.ui_status_detail_none);
        }

        // 无敌补丁结果：Toast 一闪就没了，这里留一份，方便区分"模块没注入"和"补丁没定位"
        String nativeStatus = StatusStore.nativeStatus(this);
        if (nativeStatus != null && !nativeStatus.isEmpty()) {
            detail.setText(detail.getText() + "\n无敌补丁：" + nativeStatus);
        }
    }

    private String cfgLabel(String cfg) {
        if (Config.SRC_PROVIDER.equals(cfg)) {
            return getString(R.string.ui_cfg_provider);
        }
        if (Config.SRC_PREFS.equals(cfg)) {
            return getString(R.string.ui_cfg_prefs);
        }
        if (Config.SRC_DEFAULTS.equals(cfg)) {
            return getString(R.string.ui_cfg_defaults);
        }
        return getString(R.string.ui_cfg_unknown);
    }

    private void applyChip(boolean active, int textRes) {
        chipStatus.setText(textRes);

        int bgAttr = active
                ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorError;
        int fgAttr = active
                ? com.google.android.material.R.attr.colorOnPrimary
                : com.google.android.material.R.attr.colorOnError;
        int bg = MaterialColors.getColor(chipStatus, bgAttr, Color.GRAY);
        int fg = MaterialColors.getColor(chipStatus, fgAttr, Color.DKGRAY);

        chipStatus.setChipBackgroundColor(ColorStateList.valueOf(bg));
        chipStatus.setTextColor(fg);
        chipStatus.setChipIconResource(active ? R.drawable.ic_check : R.drawable.ic_close);
        chipStatus.setChipIconTint(ColorStateList.valueOf(fg));
    }

    /** 传统 Xposed / 模块自身也在作用域时，本进程里能直接看到框架类。 */
    private boolean isFrameworkPresent() {
        try {
            Class.forName("de.robv.android.xposed.XposedBridge");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private String formatTime(long millis) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从游戏切回来时刷新：心跳与 dump 进度都由被注入的游戏进程写入
        if (chipStatus != null) {
            bindStatus();
            bindDump();
        }
    }

    // ---------------- 动作 ----------------

    private void save() {
        // 允许填比目标数短的老掩码：Config.normalizeMask 会补齐（新增目标默认开）
        String mask = Config.normalizeMask(text(etMask));
        if (!mask.matches("[01]{" + NativePatcher.DEFAULT_RVAS.length + "}")) {
            tilMask.setError(getString(R.string.ui_mask_error));
            etMask.requestFocus();
            return;
        }
        tilMask.setError(null);

        String rva = text(etRva).trim();
        if (!rva.isEmpty() && Config.parseRvaList(rva) == null) {
            tilRva.setError(getString(R.string.ui_rva_error));
            etRva.requestFocus();
            return;
        }
        tilRva.setError(null);

        prefs.edit()
                .putBoolean(Config.K_CFG_WRITTEN, true)
                .putBoolean(Config.K_INTEGRITY, swIntegrity.isChecked())
                .putBoolean(Config.K_PAY, swPay.isChecked())
                .putBoolean(Config.K_COMPLIANCE, swCompliance.isChecked())
                .putBoolean(Config.K_AD_SKIP, swAdSkip.isChecked())
                .putBoolean(Config.K_PUSH_BY_ID, swPushById.isChecked())
                .putBoolean(Config.K_NATIVE, swNative.isChecked())
                .putBoolean(Config.K_ALL_PROCESSES, swAllProcesses.isChecked())
                .putBoolean(Config.K_STRICT_VERIFY, swStrict.isChecked())
                .putBoolean(Config.K_TOAST_ON_START, swToastOnStart != null && swToastOnStart.isChecked())
                .putString(Config.K_NATIVE_MASK, mask)
                .putString(Config.K_NATIVE_RVA, rva)
                .apply();

        etMask.setText(mask);
        snack(getString(R.string.ui_saved));
    }

    private void confirmReset() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ui_reset_title)
                .setMessage(R.string.ui_reset_message)
                .setNegativeButton(R.string.ui_cancel, null)
                .setPositiveButton(R.string.ui_confirm, (d, w) -> {
                    prefs.edit().clear().apply();
                    Config.ensureWritten(this);
                    recreate();
                })
                .show();
    }

    private void exportRva() {
        File dir = getExternalFilesDir(null);
        if (dir == null) {
            snack(getString(R.string.ui_no_ext_dir));
            return;
        }
        File f = new File(dir, "rva.txt");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NativePatcher.DEFAULT_RVAS.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("0x").append(Integer.toHexString(NativePatcher.DEFAULT_RVAS[i]));
        }
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) {
            w.write(sb.toString());
            w.write('\n');
        } catch (Throwable t) {
            snack(getString(R.string.ui_export_fail, String.valueOf(t)));
            return;
        }
        snack(getString(R.string.ui_export_done, f.getAbsolutePath()));
    }

    // ---------------- RVA Dump 面板 ----------------

    private void startDump() {
        try {
            Intent i = new Intent(DumpService.ACTION_DUMP);
            i.setPackage(Config.GAME_PKG);
            sendBroadcast(i);
            snack(getString(R.string.ui_dump_sent));
        } catch (Throwable t) {
            snack("发送指令失败: " + t);
        }
    }

    private void bindDump() {
        TextView status = findViewById(R.id.tv_dump_status);
        TextView rvas = findViewById(R.id.tv_dump_rvas);
        TextView apply = findViewById(R.id.btn_apply_rva);

        String st = StatusStore.dumpStatus(this);
        long t = StatusStore.dumpTime(this);
        if (st == null || st.isEmpty()) {
            status.setText(R.string.ui_dump_idle);
        } else if (t > 0) {
            status.setText(getString(R.string.ui_dump_last, formatTime(t)) + "\n" + st);
        } else {
            status.setText(st);
        }

        int[] parsed = Config.parseRvaList(StatusStore.dumpRvas(this));
        boolean valid = parsed != null && allPositive(parsed);
        if (valid) {
            rvas.setText(Relocator.toCsv(parsed));
            rvas.setVisibility(View.VISIBLE);
        } else {
            rvas.setVisibility(View.GONE);
        }
        apply.setEnabled(valid);
        apply.setAlpha(valid ? 1f : 0.5f);
    }

    private void applyDumpRvas() {
        int[] parsed = Config.parseRvaList(StatusStore.dumpRvas(this));
        if (parsed == null || !allPositive(parsed)) {
            snack(getString(R.string.ui_dump_bad_rvas));
            return;
        }
        String csv = Relocator.toCsv(parsed);
        prefs.edit().putString(Config.K_NATIVE_RVA, csv).apply();
        etRva.setText(csv);
        snack(getString(R.string.ui_dump_applied));
    }

    private static boolean allPositive(int[] arr) {
        if (arr == null || arr.length == 0) {
            return false;
        }
        for (int v : arr) {
            if (v <= 0) {
                return false;
            }
        }
        return true;
    }

    // ---------------- 文本块 ----------------

    // ---------------- 反馈页 / 设置页 ----------------

    private void bindFeedback() {
        findViewById(R.id.btn_source).setOnClickListener(v -> openUrl(getString(R.string.repo_url)));
        findViewById(R.id.btn_issue).setOnClickListener(v -> openUrl(getString(R.string.repo_issues_url)));
        findViewById(R.id.btn_broken).setOnClickListener(v -> {
            TabLayout tabs = findViewById(R.id.tab_bar);
            TabLayout.Tab advanced = tabs.getTabAt(1);
            if (advanced != null) {
                advanced.select();
            }
            showTab(1, true);
        });
    }

    private void bindSettings() {
        LinearLayout settingsRows = findViewById(R.id.group_settings);
        swToastOnStart = addRow(settingsRows, R.drawable.ic_info,
                R.string.ui_row_toast, R.string.ui_row_toast_sub,
                prefs.getBoolean(Config.K_TOAST_ON_START, true));

        MaterialButtonToggleGroup themeGroup = findViewById(R.id.group_theme);
        MaterialButtonToggleGroup navGroup = findViewById(R.id.group_nav);

        String mode = prefs.getString(Config.K_THEME_MODE, Config.THEME_SYSTEM);
        themeGroup.check(Config.THEME_LIGHT.equals(mode) ? R.id.btn_theme_light
                : Config.THEME_DARK.equals(mode) ? R.id.btn_theme_dark
                : R.id.btn_theme_system);

        boolean navText = Config.NAV_TEXT.equals(prefs.getString(Config.K_NAV_STYLE, Config.NAV_ICONS));
        navGroup.check(navText ? R.id.btn_nav_text : R.id.btn_nav_icons);

        themeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            String m = checkedId == R.id.btn_theme_light ? Config.THEME_LIGHT
                    : checkedId == R.id.btn_theme_dark ? Config.THEME_DARK
                    : Config.THEME_SYSTEM;
            if (m.equals(prefs.getString(Config.K_THEME_MODE, Config.THEME_SYSTEM))) {
                return;
            }
            prefs.edit().putString(Config.K_THEME_MODE, m).apply();
            applyThemeMode();   // AppCompat 会自己重建 Activity
        });

        navGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            String style = checkedId == R.id.btn_nav_text ? Config.NAV_TEXT : Config.NAV_ICONS;
            if (style.equals(prefs.getString(Config.K_NAV_STYLE, Config.NAV_ICONS))) {
                return;
            }
            prefs.edit().putString(Config.K_NAV_STYLE, style).apply();
            rebuildTabs(currentTab);
        });
    }

    /** 亮色 / 暗色 / 跟随系统，必须在 setContentView 之前调用。 */
    private void applyThemeMode() {
        String mode = prefs == null
                ? Config.THEME_SYSTEM
                : prefs.getString(Config.K_THEME_MODE, Config.THEME_SYSTEM);
        int night = Config.THEME_LIGHT.equals(mode) ? AppCompatDelegate.MODE_NIGHT_NO
                : Config.THEME_DARK.equals(mode) ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (AppCompatDelegate.getDefaultNightMode() != night) {
            AppCompatDelegate.setDefaultNightMode(night);
        }
    }

    private void openUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty() || u.contains("TODO")) {
            snack(getString(R.string.ui_link_todo));
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        } catch (Throwable t) {
            snack("打不开链接: " + t);
        }
    }

    private String targetTable() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NativePatcher.TARGET_NAMES.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            String name = NativePatcher.TARGET_NAMES[i];
            String rva = "0x" + Integer.toHexString(NativePatcher.DEFAULT_RVAS[i]);
            // 目标名长短不一，单行对齐在窄屏上必然挤成一坨，统一两行最稳
            sb.append(String.format(Locale.US, "%2d  %s", i, name))
                    .append("\n      ").append(rva);
        }
        return sb.toString();
    }

    private String pathTable() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NativePatcher.RVA_FILES.length; i++) {
            sb.append(NativePatcher.RVA_FILES[i]);
            if (i != NativePatcher.RVA_FILES.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    // ---------------- 小工具 ----------------

    private void snack(String msg) {
        Snackbar.make(findViewById(R.id.root), msg, Snackbar.LENGTH_LONG).show();
    }

    private static String text(TextInputEditText et) {
        Editable e = et.getText();
        return e == null ? "" : e.toString();
    }

    private static TextWatcher afterEdit(Runnable r) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                r.run();
            }
        };
    }
}
