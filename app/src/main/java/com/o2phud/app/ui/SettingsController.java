package com.o2phud.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.slider.Slider;
import com.google.android.material.tabs.TabLayout;
import com.o2phud.app.Metric;
import com.o2phud.app.Prefs;
import com.o2phud.app.R;
import com.o2phud.app.overlay.OverlayService;
import com.o2phud.app.shell.PServerClient;
import com.o2phud.app.tile.PerfTileService;
import com.o2phud.app.util.DiagnosticsReporter;
import com.o2phud.app.util.UsageAccess;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared wiring for the settings UI. Used by the full-screen MainActivity and by the
 * floating overlay settings panel so both surfaces behave identically.
 */
public final class SettingsController {
    public interface Host {
        void showMessage(String message);
        void openOverlayPermission();
        void openUsageAccessSettings();
        void requestNotificationFlow();
        void onOverlayToggled(boolean running);
    }

    private final Context context;
    private final View root;
    private final Host host;

    private final NavigationRailView rail;
    private final TabLayout panelTabs;
    private final View sectionOverlay;
    private final View sectionStats;
    private final View sectionPermissions;
    private final View sectionDiagnostics;

    private final MaterialSwitch overlaySwitch;
    private final MaterialSwitch startOnBootSwitch;
    private final MaterialSwitch burnInSwitch;
    private final TextView serviceStatus;

    private final TextView rowsValue;
    private final TextView colsValue;
    private final TextView capacityText;
    private final MaterialButtonToggleGroup layoutToggle;
    private final MaterialButtonToggleGroup appearanceModeToggle;
    private final View basicAppearanceGroup;
    private final View advancedAppearanceGroup;
    private final View basicPanelOpacityGroup;
    private final View advancedPanelOpacityGroup;
    private final Slider basicHudOpacitySlider;
    private final Slider basicPanelOpacitySlider;
    private final Slider hudContainerOpacitySlider;
    private final Slider hudTextOpacitySlider;
    private final Slider panelContainerOpacitySlider;
    private final Slider panelTextOpacitySlider;
    private final TextView basicHudOpacityValue;
    private final TextView basicPanelOpacityValue;
    private final TextView hudContainerOpacityValue;
    private final TextView hudTextOpacityValue;
    private final TextView panelContainerOpacityValue;
    private final TextView panelTextOpacityValue;
    private final Slider sizeSlider;
    private final TextView sizeValue;
    private final View hudGapHGroup;
    private final Slider hudGapHSlider;
    private final Slider hudGapVSlider;
    private final TextView hudGapHValue;
    private final TextView hudGapVValue;
    private final TextView positionValue;
    private final MaterialButton snapButton;
    private StatsAdapter adapter;
    private ItemTouchHelper itemTouchHelper;

    private final TextView permOverlayStatus;
    private final TextView permUsageStatus;
    private final TextView permNotifStatus;
    private final TextView permPserverStatus;
    private final MaterialButton permOverlayButton;
    private final MaterialButton permUsageButton;
    private final MaterialButton permNotifButton;
    private final MaterialButton permPserverButton;

    private final TextView diagnosticsText;
    private final MaterialButton refreshDiagnostics;

    private final List<Metric> order = new ArrayList<>();
    private final Set<Metric> selected = new LinkedHashSet<>();
    private boolean binding;
    private boolean pserverCheckRunning;

    public SettingsController(Context context, View root, Host host) {
        this.context = context;
        this.root = root;
        this.host = host;

        rail = root.findViewById(R.id.rail);
        panelTabs = root.findViewById(R.id.panelTabs);
        sectionOverlay = root.findViewById(R.id.sectionOverlay);
        sectionStats = root.findViewById(R.id.sectionStats);
        sectionPermissions = root.findViewById(R.id.sectionPermissions);
        sectionDiagnostics = root.findViewById(R.id.sectionDiagnostics);

        overlaySwitch = root.findViewById(R.id.overlaySwitch);
        startOnBootSwitch = root.findViewById(R.id.startOnBootSwitch);
        burnInSwitch = root.findViewById(R.id.burnInSwitch);
        serviceStatus = root.findViewById(R.id.serviceStatus);

        rowsValue = root.findViewById(R.id.rowsValue);
        colsValue = root.findViewById(R.id.colsValue);
        capacityText = root.findViewById(R.id.capacityText);
        layoutToggle = root.findViewById(R.id.layoutToggle);
        appearanceModeToggle = root.findViewById(R.id.appearanceModeToggle);
        basicAppearanceGroup = root.findViewById(R.id.basicAppearanceGroup);
        advancedAppearanceGroup = root.findViewById(R.id.advancedAppearanceGroup);
        basicPanelOpacityGroup = root.findViewById(R.id.basicPanelOpacityGroup);
        advancedPanelOpacityGroup = root.findViewById(R.id.advancedPanelOpacityGroup);
        basicHudOpacitySlider = root.findViewById(R.id.basicHudOpacitySlider);
        basicPanelOpacitySlider = root.findViewById(R.id.basicPanelOpacitySlider);
        hudContainerOpacitySlider = root.findViewById(R.id.hudContainerOpacitySlider);
        hudTextOpacitySlider = root.findViewById(R.id.hudTextOpacitySlider);
        panelContainerOpacitySlider = root.findViewById(R.id.panelContainerOpacitySlider);
        panelTextOpacitySlider = root.findViewById(R.id.panelTextOpacitySlider);
        basicHudOpacityValue = root.findViewById(R.id.basicHudOpacityValue);
        basicPanelOpacityValue = root.findViewById(R.id.basicPanelOpacityValue);
        hudContainerOpacityValue = root.findViewById(R.id.hudContainerOpacityValue);
        hudTextOpacityValue = root.findViewById(R.id.hudTextOpacityValue);
        panelContainerOpacityValue = root.findViewById(R.id.panelContainerOpacityValue);
        panelTextOpacityValue = root.findViewById(R.id.panelTextOpacityValue);
        sizeSlider = root.findViewById(R.id.sizeSlider);
        sizeValue = root.findViewById(R.id.sizeValue);
        hudGapHGroup = root.findViewById(R.id.hudGapHGroup);
        hudGapHSlider = root.findViewById(R.id.hudGapHSlider);
        hudGapVSlider = root.findViewById(R.id.hudGapVSlider);
        hudGapHValue = root.findViewById(R.id.hudGapHValue);
        hudGapVValue = root.findViewById(R.id.hudGapVValue);
        positionValue = root.findViewById(R.id.positionValue);
        snapButton = root.findViewById(R.id.snapButton);

        permOverlayStatus = root.findViewById(R.id.permOverlayStatus);
        permUsageStatus = root.findViewById(R.id.permUsageStatus);
        permNotifStatus = root.findViewById(R.id.permNotifStatus);
        permPserverStatus = root.findViewById(R.id.permPserverStatus);
        permOverlayButton = root.findViewById(R.id.permOverlayButton);
        permUsageButton = root.findViewById(R.id.permUsageButton);
        permNotifButton = root.findViewById(R.id.permNotifButton);
        permPserverButton = root.findViewById(R.id.permPserverButton);

        diagnosticsText = root.findViewById(R.id.diagnosticsText);
        refreshDiagnostics = root.findViewById(R.id.refreshDiagnostics);

        if (rail != null) {
            rail.setOnItemSelectedListener(item -> {
                showSectionById(item.getItemId());
                return true;
            });
        }
        if (panelTabs != null) {
            setupPanelTabs(panelTabs);
        }

        RecyclerView list = root.findViewById(R.id.statsList);
        adapter = new StatsAdapter(new StatsAdapter.Listener() {
            @Override
            public void onToggle(Metric metric, boolean checked) {
                selected.clear();
                selected.addAll(adapter.getSelected());
                Prefs.setSelected(context, selected);
                refreshOverlay();
                updateGridUi();
            }

            @Override
            public void onOrderChanged(List<Metric> newOrder) {
                order.clear();
                order.addAll(newOrder);
                Prefs.setOrder(context, order);
                refreshOverlay();
            }

            @Override
            public void onStartDrag(RecyclerView.ViewHolder holder) {
                itemTouchHelper.startDrag(holder);
            }

            @Override
            public void onGridFull() {
                host.showMessage("Grid full — increase rows or columns");
            }
        });
        itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                adapter.move(viewHolder.getBindingAdapterPosition(), target.getBindingAdapterPosition());
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                // no-op
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }
        });

        setupStats();
        setupOverlay();
        setupPermissions();
        setupDiagnostics();

        selectSection(R.id.nav_stats);
        bindFromPrefs();
        updatePermissions();
    }

    public void selectSetupSection() {
        selectSection(R.id.nav_permissions);
    }

    private void setupPanelTabs(TabLayout tabs) {
        int[] ids = {R.id.nav_overlay, R.id.nav_stats, R.id.nav_permissions, R.id.nav_diagnostics};
        int[] labels = {R.string.nav_overlay, R.string.nav_stats, R.string.nav_permissions, R.string.nav_diagnostics};
        for (int i = 0; i < ids.length; i++) {
            tabs.addTab(tabs.newTab().setText(labels[i]).setTag(ids[i]));
        }
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                Object tag = tab.getTag();
                if (tag instanceof Integer) showSectionById((Integer) tag);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
                // no-op
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                Object tag = tab.getTag();
                if (tag instanceof Integer) showSectionById((Integer) tag);
            }
        });
    }

    private void selectSection(int id) {
        if (rail != null) {
            rail.setSelectedItemId(id);
            return;
        }
        if (panelTabs != null) {
            for (int i = 0; i < panelTabs.getTabCount(); i++) {
                TabLayout.Tab tab = panelTabs.getTabAt(i);
                if (tab != null && Integer.valueOf(id).equals(tab.getTag())) {
                    if (panelTabs.getSelectedTabPosition() == i) {
                        showSectionById(id);
                    } else {
                        panelTabs.selectTab(tab);
                    }
                    return;
                }
            }
        }
        showSectionById(id);
    }

    private void showSectionById(int id) {
        if (id == R.id.nav_overlay) showSection(sectionOverlay);
        else if (id == R.id.nav_stats) showSection(sectionStats);
        else if (id == R.id.nav_permissions) showSection(sectionPermissions);
        else if (id == R.id.nav_diagnostics) showSection(sectionDiagnostics);
    }

    public void onResume() {
        bindFromPrefs();
        updatePermissions();
    }

    private void setupStats() {
        RecyclerView list = root.findViewById(R.id.statsList);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        itemTouchHelper.attachToRecyclerView(list);

        root.findViewById(R.id.rowsMinus).setOnClickListener(v -> changeRows(-1));
        root.findViewById(R.id.rowsPlus).setOnClickListener(v -> changeRows(1));
        root.findViewById(R.id.colsMinus).setOnClickListener(v -> changeCols(-1));
        root.findViewById(R.id.colsPlus).setOnClickListener(v -> changeCols(1));
        root.findViewById(R.id.fitButton).setOnClickListener(v -> fitGrid());

        layoutToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (binding || !isChecked) return;
            Prefs.setLayout(context, checkedId == R.id.btnList ? "list" : "grid");
            updateGapControls();
            refreshOverlay();
        });

        appearanceModeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (binding || !isChecked) return;
            Prefs.setAdvancedMode(context, checkedId == R.id.btnAdvanced);
            updateAppearanceVisibility();
            if (checkedId == R.id.btnBasic) {
                binding = true;
                basicHudOpacitySlider.setValue(Prefs.clampTextOpacity(Prefs.getOpacity(context)));
                basicPanelOpacitySlider.setValue(Prefs.clampTextOpacity(Prefs.getPanelOpacity(context)));
                updatePercentLabels();
                binding = false;
            }
        });

        basicHudOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setOpacity(context, value);
            Prefs.setTextOpacity(context, value);
            basicHudOpacityValue.setText(percent(value));
            hudContainerOpacityValue.setText(percent(value));
            hudTextOpacityValue.setText(percent(value));
            refreshHudAppearance();
        });

        basicPanelOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setPanelOpacity(context, value);
            Prefs.setPanelTextOpacity(context, value);
            basicPanelOpacityValue.setText(percent(value));
            panelContainerOpacityValue.setText(percent(value));
            panelTextOpacityValue.setText(percent(value));
            refreshPanelAppearance();
        });

        hudContainerOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setOpacity(context, value);
            hudContainerOpacityValue.setText(percent(value));
            float basic = Prefs.clampTextOpacity(value);
            basicHudOpacityValue.setText(percent(basic));
            binding = true;
            basicHudOpacitySlider.setValue(basic);
            binding = false;
            refreshHudAppearance();
        });

        hudTextOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setTextOpacity(context, value);
            hudTextOpacityValue.setText(percent(value));
            refreshHudAppearance();
        });

        panelContainerOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setPanelOpacity(context, value);
            panelContainerOpacityValue.setText(percent(value));
            float basic = Prefs.clampTextOpacity(value);
            basicPanelOpacityValue.setText(percent(basic));
            binding = true;
            basicPanelOpacitySlider.setValue(basic);
            binding = false;
            refreshPanelAppearance();
        });

        panelTextOpacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setPanelTextOpacity(context, value);
            panelTextOpacityValue.setText(percent(value));
            refreshPanelAppearance();
        });

        sizeSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setScale(context, value);
            sizeValue.setText(percent(value));
            refreshOverlay();
        });

        hudGapHSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setGapH(context, value);
            hudGapHValue.setText(dpLabel(value));
            refreshOverlay();
        });

        hudGapVSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setGapV(context, value);
            hudGapVValue.setText(dpLabel(value));
            refreshOverlay();
        });

        snapButton.setOnClickListener(v -> {
            OverlayService.snapIfRunning(context);
            updatePositionLabel();
            root.postDelayed(this::updatePositionLabel, 320L);
        });

        root.findViewById(R.id.resetStats).setOnClickListener(v -> {
            Prefs.setOrder(context, Metric.defaultOrder());
            Prefs.setSelected(context, new LinkedHashSet<>(Metric.defaultSelected()));
            Prefs.setGrid(context, 2, 3);
            Prefs.setLayout(context, "grid");
            Prefs.setOpacity(context, Prefs.DEFAULT_CONTAINER_OPACITY);
            Prefs.setTextOpacity(context, Prefs.DEFAULT_TEXT_OPACITY);
            Prefs.setPanelOpacity(context, Prefs.DEFAULT_CONTAINER_OPACITY);
            Prefs.setPanelTextOpacity(context, Prefs.DEFAULT_TEXT_OPACITY);
            Prefs.setAdvancedMode(context, false);
            Prefs.setScale(context, 1.0f);
            Prefs.setBurnInProtection(context, true);
            Prefs.setGapH(context, Prefs.DEFAULT_GAP_H_DP);
            Prefs.setGapV(context, Prefs.DEFAULT_GAP_V_DP);
            bindFromPrefs();
            refreshOverlay();
            refreshPanelAppearance();
        });
    }

    private void setupOverlay() {
        overlaySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            if (checked) {
                if (!Settings.canDrawOverlays(context)) {
                    binding = true;
                    overlaySwitch.setChecked(false);
                    binding = false;
                    host.openOverlayPermission();
                    return;
                }
                OverlayService.start(context);
                host.onOverlayToggled(true);
            } else {
                OverlayService.stop(context);
                host.onOverlayToggled(false);
            }
            updateServiceStatus();
        });
        startOnBootSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            Prefs.setStartOnBoot(context, checked);
        });
        burnInSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            Prefs.setBurnInProtection(context, checked);
            OverlayService.refreshBurnInIfRunning(context);
        });
    }

    private void setupPermissions() {
        permOverlayButton.setOnClickListener(v -> host.openOverlayPermission());
        permUsageButton.setOnClickListener(v -> host.openUsageAccessSettings());
        permNotifButton.setOnClickListener(v -> host.requestNotificationFlow());
        permPserverButton.setOnClickListener(v -> checkPServer());
    }

    private void setupDiagnostics() {
        refreshDiagnostics.setOnClickListener(v -> refreshDiagnostics());
    }

    private void showSection(View target) {
        sectionOverlay.setVisibility(target == sectionOverlay ? View.VISIBLE : View.GONE);
        sectionStats.setVisibility(target == sectionStats ? View.VISIBLE : View.GONE);
        sectionPermissions.setVisibility(target == sectionPermissions ? View.VISIBLE : View.GONE);
        sectionDiagnostics.setVisibility(target == sectionDiagnostics ? View.VISIBLE : View.GONE);
    }

    private static String percent(float value) {
        return Math.round(value * 100f) + "%";
    }

    private void bindFromPrefs() {
        binding = true;
        order.clear();
        order.addAll(Prefs.getOrder(context));
        selected.clear();
        selected.addAll(Prefs.getSelected(context));
        int capacity = Prefs.capacity(context);
        adapter.setData(order, selected, capacity);
        rowsValue.setText(String.valueOf(Prefs.getRows(context)));
        colsValue.setText(String.valueOf(Prefs.getCols(context)));
        overlaySwitch.setChecked(Prefs.isRunning(context));
        startOnBootSwitch.setChecked(Prefs.startOnBoot(context));
        burnInSwitch.setChecked(Prefs.isBurnInProtection(context));
        layoutToggle.check(Prefs.getLayout(context).equals("list") ? R.id.btnList : R.id.btnGrid);

        boolean advanced = Prefs.isAdvancedMode(context);
        appearanceModeToggle.check(advanced ? R.id.btnAdvanced : R.id.btnBasic);
        basicHudOpacitySlider.setValue(Prefs.clampTextOpacity(Prefs.getOpacity(context)));
        basicPanelOpacitySlider.setValue(Prefs.clampTextOpacity(Prefs.getPanelOpacity(context)));
        hudContainerOpacitySlider.setValue(Prefs.getOpacity(context));
        hudTextOpacitySlider.setValue(Prefs.getTextOpacity(context));
        panelContainerOpacitySlider.setValue(Prefs.getPanelOpacity(context));
        panelTextOpacitySlider.setValue(Prefs.getPanelTextOpacity(context));
        float scale = Prefs.getScale(context);
        sizeSlider.setValue(scale);
        hudGapHSlider.setValue(Prefs.getGapH(context));
        hudGapVSlider.setValue(Prefs.getGapV(context));
        updatePercentLabels();
        updateAppearanceVisibility();
        updateGapControls();

        updateGridUi();
        updateServiceStatus();
        binding = false;
    }

    private static String dpLabel(float value) {
        return Math.round(value) + " dp";
    }

    private void updatePercentLabels() {
        basicHudOpacityValue.setText(percent(basicHudOpacitySlider.getValue()));
        basicPanelOpacityValue.setText(percent(basicPanelOpacitySlider.getValue()));
        hudContainerOpacityValue.setText(percent(hudContainerOpacitySlider.getValue()));
        hudTextOpacityValue.setText(percent(hudTextOpacitySlider.getValue()));
        panelContainerOpacityValue.setText(percent(panelContainerOpacitySlider.getValue()));
        panelTextOpacityValue.setText(percent(panelTextOpacitySlider.getValue()));
        sizeValue.setText(percent(sizeSlider.getValue()));
        hudGapHValue.setText(dpLabel(hudGapHSlider.getValue()));
        hudGapVValue.setText(dpLabel(hudGapVSlider.getValue()));
    }

    private void updateGapControls() {
        boolean list = "list".equals(Prefs.getLayout(context));
        hudGapHSlider.setEnabled(!list);
        hudGapHGroup.setAlpha(list ? 0.45f : 1f);
    }

    private void updatePositionLabel() {
        positionValue.setText(OverlayService.snapSlotLabel(Prefs.getSnapSlot(context)));
    }

    private void updateAppearanceVisibility() {
        boolean advanced = Prefs.isAdvancedMode(context);
        basicAppearanceGroup.setVisibility(advanced ? View.GONE : View.VISIBLE);
        advancedAppearanceGroup.setVisibility(advanced ? View.VISIBLE : View.GONE);
        basicHudOpacityValue.setVisibility(advanced ? View.GONE : View.VISIBLE);
        basicPanelOpacityGroup.setVisibility(advanced ? View.GONE : View.VISIBLE);
        advancedPanelOpacityGroup.setVisibility(advanced ? View.VISIBLE : View.GONE);
    }

    private void updateGridUi() {
        int rows = Prefs.getRows(context);
        int cols = Prefs.getCols(context);
        int capacity = rows * cols;
        int count = selected.size();
        rowsValue.setText(String.valueOf(rows));
        colsValue.setText(String.valueOf(cols));
        capacityText.setText(capacity + " slots · " + count + " selected");
        int color = count > capacity
                ? ContextCompat.getColor(context, R.color.overlay_error)
                : MaterialColors.getColor(capacityText,
                        com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
        capacityText.setTextColor(color);
        adapter.setCapacity(capacity);
    }

    private void changeRows(int delta) {
        int rows = Math.max(1, Math.min(5, Prefs.getRows(context) + delta));
        setGrid(rows, Prefs.getCols(context));
    }

    private void changeCols(int delta) {
        int cols = Math.max(1, Math.min(6, Prefs.getCols(context) + delta));
        setGrid(Prefs.getRows(context), cols);
    }

    private void setGrid(int rows, int cols) {
        Prefs.setGrid(context, rows, cols);
        int removed = Prefs.trimToCapacity(context);
        if (removed > 0) {
            host.showMessage(removed + " stat" + (removed == 1 ? "" : "s")
                    + " turned off to fit the grid");
        }
        selected.clear();
        selected.addAll(Prefs.getSelected(context));
        order.clear();
        order.addAll(Prefs.getOrder(context));
        adapter.setData(order, selected, rows * cols);
        updateGridUi();
        refreshOverlay();
    }

    private void fitGrid() {
        int n = Math.max(1, selected.size());
        int cols = Math.min(3, Math.max(1, (int) Math.ceil(Math.sqrt(n))));
        int rows = Math.max(1, (int) Math.ceil(n / (double) cols));
        setGrid(rows, cols);
    }

    private void refreshOverlay() {
        OverlayService.refreshIfRunning(context);
        PerfTileService.requestUpdate(context);
        updatePositionLabel();
        root.postDelayed(this::updatePositionLabel, 320L);
    }

    private void refreshHudAppearance() {
        OverlayService.refreshHudAppearanceIfRunning(context);
    }

    private void refreshPanelAppearance() {
        OverlayService.refreshPanelAppearanceIfRunning(context);
    }

    private void updateServiceStatus() {
        boolean running = Prefs.isRunning(context);
        serviceStatus.setText(running ? "Running · FPS and telemetry active" : "Stopped");
        if (overlaySwitch.isChecked() != running) {
            binding = true;
            overlaySwitch.setChecked(running);
            binding = false;
        }
        snapButton.setEnabled(running);
        updatePositionLabel();
        PerfTileService.requestUpdate(context);
    }

    private void updatePermissions() {
        boolean overlay = Settings.canDrawOverlays(context);
        boolean usage = UsageAccess.hasAccess(context);
        boolean notif = NotificationManagerCompat.from(context).areNotificationsEnabled();
        permOverlayStatus.setText(overlay ? "Granted" : "Not granted");
        permUsageStatus.setText(usage ? "Granted" : "Not granted");
        permNotifStatus.setText(notif ? "Enabled" : "Disabled");
        permOverlayButton.setText(overlay ? "Open" : "Grant");
        permUsageButton.setText(usage ? "Open" : "Grant");
        permNotifButton.setText(notif ? "Open" : "Grant");
        checkPServer();
    }

    private void checkPServer() {
        if (pserverCheckRunning) return;
        pserverCheckRunning = true;
        permPserverStatus.setText("Checking…");
        new Thread(() -> {
            PServerClient shell = new PServerClient();
            boolean available = shell.isAvailable();
            boolean works = available && shell.test();
            String text;
            if (!available) {
                text = "Not found on this firmware";
            } else if (!works) {
                text = "Present, but command output is unavailable";
            } else {
                text = "Available · " + shell.exec("id");
            }
            String finalText = text;
            root.post(() -> {
                permPserverStatus.setText(finalText);
                pserverCheckRunning = false;
            });
        }, "pserver-check").start();
    }

    private void refreshDiagnostics() {
        refreshDiagnostics.setEnabled(false);
        diagnosticsText.setText("Probing…");
        new Thread(() -> {
            String report = DiagnosticsReporter.report(context);
            root.post(() -> {
                diagnosticsText.setText(report);
                refreshDiagnostics.setEnabled(true);
            });
        }, "o2p-diagnostics").start();
    }
}
