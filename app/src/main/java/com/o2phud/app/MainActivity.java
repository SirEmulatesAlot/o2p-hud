package com.o2phud.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;
import com.o2phud.app.overlay.OverlayService;
import com.o2phud.app.shell.PServerClient;
import com.o2phud.app.tile.PerfTileService;
import com.o2phud.app.ui.StatsAdapter;
import com.o2phud.app.util.DiagnosticsReporter;
import com.o2phud.app.util.UsageAccess;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_NOTIFICATIONS = 41;

    private NavigationRailView rail;
    private View sectionOverlay;
    private View sectionStats;
    private View sectionPermissions;
    private View sectionDiagnostics;

    private MaterialSwitch overlaySwitch;
    private MaterialSwitch startOnBootSwitch;
    private TextView serviceStatus;

    private TextView rowsValue;
    private TextView colsValue;
    private TextView capacityText;
    private ChipGroup gridPresets;
    private Chip chip1x4;
    private Chip chip1x6;
    private Chip chip2x3;
    private Chip chip3x2;
    private Chip chip2x5;
    private MaterialButtonToggleGroup layoutToggle;
    private Slider opacitySlider;
    private Slider sizeSlider;
    private TextView sizeValue;
    private StatsAdapter adapter;
    private ItemTouchHelper itemTouchHelper;

    private TextView permOverlayStatus;
    private TextView permUsageStatus;
    private TextView permNotifStatus;
    private TextView permPserverStatus;
    private MaterialButton permOverlayButton;
    private MaterialButton permUsageButton;
    private MaterialButton permNotifButton;
    private MaterialButton permPserverButton;

    private TextView diagnosticsText;
    private MaterialButton refreshDiagnostics;

    private final List<Metric> order = new ArrayList<>();
    private final Set<Metric> selected = new LinkedHashSet<>();
    private boolean binding;
    private boolean pserverCheckRunning;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        rail = findViewById(R.id.rail);
        sectionOverlay = findViewById(R.id.sectionOverlay);
        sectionStats = findViewById(R.id.sectionStats);
        sectionPermissions = findViewById(R.id.sectionPermissions);
        sectionDiagnostics = findViewById(R.id.sectionDiagnostics);

        overlaySwitch = findViewById(R.id.overlaySwitch);
        startOnBootSwitch = findViewById(R.id.startOnBootSwitch);
        serviceStatus = findViewById(R.id.serviceStatus);

        rowsValue = findViewById(R.id.rowsValue);
        colsValue = findViewById(R.id.colsValue);
        capacityText = findViewById(R.id.capacityText);
        gridPresets = findViewById(R.id.gridPresets);
        chip1x4 = findViewById(R.id.chip1x4);
        chip1x6 = findViewById(R.id.chip1x6);
        chip2x3 = findViewById(R.id.chip2x3);
        chip3x2 = findViewById(R.id.chip3x2);
        chip2x5 = findViewById(R.id.chip2x5);
        layoutToggle = findViewById(R.id.layoutToggle);
        opacitySlider = findViewById(R.id.opacitySlider);
        sizeSlider = findViewById(R.id.sizeSlider);
        sizeValue = findViewById(R.id.sizeValue);

        permOverlayStatus = findViewById(R.id.permOverlayStatus);
        permUsageStatus = findViewById(R.id.permUsageStatus);
        permNotifStatus = findViewById(R.id.permNotifStatus);
        permPserverStatus = findViewById(R.id.permPserverStatus);
        permOverlayButton = findViewById(R.id.permOverlayButton);
        permUsageButton = findViewById(R.id.permUsageButton);
        permNotifButton = findViewById(R.id.permNotifButton);
        permPserverButton = findViewById(R.id.permPserverButton);

        diagnosticsText = findViewById(R.id.diagnosticsText);
        refreshDiagnostics = findViewById(R.id.refreshDiagnostics);

        rail.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_overlay) showSection(sectionOverlay);
            else if (id == R.id.nav_stats) showSection(sectionStats);
            else if (id == R.id.nav_permissions) showSection(sectionPermissions);
            else if (id == R.id.nav_diagnostics) showSection(sectionDiagnostics);
            return true;
        });

        setupStats();
        setupOverlay();
        setupPermissions();
        setupDiagnostics();

        rail.setSelectedItemId(R.id.nav_stats);
        bindFromPrefs();
        updatePermissions();
        if (getIntent().getBooleanExtra("setup", false)) {
            rail.setSelectedItemId(R.id.nav_permissions);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("setup", false)) {
            rail.setSelectedItemId(R.id.nav_permissions);
        }
    }

    private void setupStats() {
        RecyclerView list = findViewById(R.id.statsList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StatsAdapter(new StatsAdapter.Listener() {
            @Override
            public void onToggle(Metric metric, boolean checked) {
                selected.clear();
                selected.addAll(adapter.getSelected());
                Prefs.setSelected(MainActivity.this, selected);
                refreshOverlay();
                updateGridUi();
            }

            @Override
            public void onOrderChanged(List<Metric> newOrder) {
                order.clear();
                order.addAll(newOrder);
                Prefs.setOrder(MainActivity.this, order);
                refreshOverlay();
            }

            @Override
            public void onStartDrag(RecyclerView.ViewHolder holder) {
                itemTouchHelper.startDrag(holder);
            }

            @Override
            public void onGridFull() {
                Snackbar.make(findViewById(R.id.content),
                        "Grid full — increase rows or columns", Snackbar.LENGTH_LONG).show();
            }
        });
        list.setAdapter(adapter);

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
        itemTouchHelper.attachToRecyclerView(list);

        findViewById(R.id.rowsMinus).setOnClickListener(v -> changeRows(-1));
        findViewById(R.id.rowsPlus).setOnClickListener(v -> changeRows(1));
        findViewById(R.id.colsMinus).setOnClickListener(v -> changeCols(-1));
        findViewById(R.id.colsPlus).setOnClickListener(v -> changeCols(1));
        findViewById(R.id.fitButton).setOnClickListener(v -> fitGrid());

        chip1x4.setOnClickListener(v -> setGrid(1, 4));
        chip1x6.setOnClickListener(v -> setGrid(1, 6));
        chip2x3.setOnClickListener(v -> setGrid(2, 3));
        chip3x2.setOnClickListener(v -> setGrid(3, 2));
        chip2x5.setOnClickListener(v -> setGrid(2, 5));

        layoutToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (binding || !isChecked) return;
            Prefs.setLayout(this, checkedId == R.id.btnList ? "list" : "grid");
            refreshOverlay();
        });

        opacitySlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setOpacity(this, value);
            refreshOverlay();
        });

        sizeSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (binding || !fromUser) return;
            Prefs.setScale(this, value);
            updateSizeValue(value);
            refreshOverlay();
        });

        findViewById(R.id.resetStats).setOnClickListener(v -> {
            Prefs.setOrder(this, Metric.defaultOrder());
            Prefs.setSelected(this, new LinkedHashSet<>(Metric.defaultSelected()));
            Prefs.setGrid(this, 2, 3);
            Prefs.setLayout(this, "grid");
            Prefs.setOpacity(this, 0.94f);
            Prefs.setScale(this, 1.0f);
            bindFromPrefs();
            refreshOverlay();
        });
    }

    private void setupOverlay() {
        overlaySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            if (checked) {
                if (!Settings.canDrawOverlays(this)) {
                    overlaySwitch.setChecked(false);
                    requestOverlayPermission();
                    return;
                }
                OverlayService.start(this);
                overlaySwitch.postDelayed(() -> OverlayService.hideIfRunning(this), 350L);
            } else {
                OverlayService.stop(this);
            }
            updateServiceStatus();
        });
        startOnBootSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            Prefs.setStartOnBoot(this, checked);
        });
    }

    private void setupPermissions() {
        permOverlayButton.setOnClickListener(v -> {
            if (Settings.canDrawOverlays(this)) {
                requestOverlayPermission();
            } else {
                requestOverlayPermission();
            }
        });
        permUsageButton.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (Throwable t) {
                Toast.makeText(this, "Usage access settings unavailable", Toast.LENGTH_SHORT).show();
            }
        });
        permNotifButton.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            } else {
                try {
                    Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                    startActivity(i);
                } catch (Throwable ignored) {
                    Toast.makeText(this, "Notification settings unavailable", Toast.LENGTH_SHORT).show();
                }
            }
        });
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

    private void bindFromPrefs() {
        binding = true;
        order.clear();
        order.addAll(Prefs.getOrder(this));
        selected.clear();
        selected.addAll(Prefs.getSelected(this));
        int capacity = Prefs.capacity(this);
        adapter.setData(order, selected, capacity);
        rowsValue.setText(String.valueOf(Prefs.getRows(this)));
        colsValue.setText(String.valueOf(Prefs.getCols(this)));
        overlaySwitch.setChecked(Prefs.isRunning(this));
        startOnBootSwitch.setChecked(Prefs.startOnBoot(this));
        layoutToggle.check(Prefs.getLayout(this).equals("list") ? R.id.btnList : R.id.btnGrid);
        opacitySlider.setValue(Math.max(0.6f, Math.min(1.0f, Prefs.getOpacity(this))));
        float scale = Prefs.getScale(this);
        sizeSlider.setValue(scale);
        updateSizeValue(scale);
        updateGridUi();
        updateServiceStatus();
        binding = false;
    }

    private void updateSizeValue(float scale) {
        if (sizeValue != null) {
            sizeValue.setText(Math.round(scale * 100f) + "%");
        }
    }

    private void updateGridUi() {
        int rows = Prefs.getRows(this);
        int cols = Prefs.getCols(this);
        int capacity = rows * cols;
        int count = selected.size();
        rowsValue.setText(String.valueOf(rows));
        colsValue.setText(String.valueOf(cols));
        capacityText.setText(capacity + " slots · " + count + " selected");
        int color = count > capacity
                ? ContextCompat.getColor(this, R.color.overlay_error)
                : MaterialColors.getColor(capacityText,
                        com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
        capacityText.setTextColor(color);
        chip1x4.setChecked(rows == 1 && cols == 4);
        chip1x6.setChecked(rows == 1 && cols == 6);
        chip2x3.setChecked(rows == 2 && cols == 3);
        chip3x2.setChecked(rows == 3 && cols == 2);
        chip2x5.setChecked(rows == 2 && cols == 5);
        if (adapter != null) adapter.setCapacity(capacity);
    }

    private void changeRows(int delta) {
        int rows = Math.max(1, Math.min(5, Prefs.getRows(this) + delta));
        setGrid(rows, Prefs.getCols(this));
    }

    private void changeCols(int delta) {
        int cols = Math.max(1, Math.min(6, Prefs.getCols(this) + delta));
        setGrid(Prefs.getRows(this), cols);
    }

    private void setGrid(int rows, int cols) {
        Prefs.setGrid(this, rows, cols);
        int removed = Prefs.trimToCapacity(this);
        if (removed > 0) {
            Toast.makeText(this, removed + " stat" + (removed == 1 ? "" : "s")
                    + " turned off to fit the grid", Toast.LENGTH_SHORT).show();
        }
        selected.clear();
        selected.addAll(Prefs.getSelected(this));
        order.clear();
        order.addAll(Prefs.getOrder(this));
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
        OverlayService.refreshIfRunning(this);
        PerfTileService.requestUpdate(this);
    }

    private void updateServiceStatus() {
        boolean running = Prefs.isRunning(this);
        serviceStatus.setText(running ? "Running · FPS and telemetry active" : "Stopped");
        if (overlaySwitch.isChecked() != running) {
            binding = true;
            overlaySwitch.setChecked(running);
            binding = false;
        }
        PerfTileService.requestUpdate(this);
    }

    private void updatePermissions() {
        boolean overlay = Settings.canDrawOverlays(this);
        boolean usage = UsageAccess.hasAccess(this);
        boolean notif = NotificationManagerCompat.from(this).areNotificationsEnabled();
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
            runOnUiThread(() -> {
                permPserverStatus.setText(finalText);
                pserverCheckRunning = false;
            });
        }, "pserver-check").start();
    }

    private void requestOverlayPermission() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(this, "Overlay permission settings unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshDiagnostics() {
        refreshDiagnostics.setEnabled(false);
        diagnosticsText.setText("Probing…");
        new Thread(() -> {
            String report = DiagnosticsReporter.report(this);
            runOnUiThread(() -> {
                diagnosticsText.setText(report);
                refreshDiagnostics.setEnabled(true);
            });
        }, "o2p-diagnostics").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        bindFromPrefs();
        updatePermissions();
        if (Prefs.isRunning(this)) OverlayService.hideIfRunning(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (Prefs.isRunning(this)) OverlayService.showIfRunning(this);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) updatePermissions();
    }
}
