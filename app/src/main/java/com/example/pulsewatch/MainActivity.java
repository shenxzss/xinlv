package com.example.pulsewatch;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final UUID HR_SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb");
    private static final UUID HR_MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private boolean scanning = false;
    private boolean compatMode = false;
    private int age = 0;
    private int restHr = 0;
    private int maxHr = 0;
    private int currentBpm = 0;
    private int sessionPeak = 0;
    private final ArrayList<Integer> points = new ArrayList<>();
    private final Map<String, BluetoothDevice> foundDevices = new HashMap<>();

    private TextView statusText, deviceText, bpmText, zoneText, zoneDescText, intensityText, avgText, peakText, rrText;
    private TextView maxHrText, lastText, trendMetaText;
    private PulseRingView ringView;
    private TrendView trendView;
    private LinearLayout zoneList, logList;
    private Button scanButton, disconnectButton, stopButton, profileButton;
    private Switch compatSwitch;

    private final Zone[] zones = new Zone[] {
            new Zone("恢复", 0, 50, Color.rgb(137,144,154), "低强度或静息状态，适合热身、恢复或日常活动观察。"),
            new Zone("燃脂", 50, 60, Color.rgb(84,122,103), "轻至中等强度，适合基础耐力、恢复跑或长时间低负荷训练。"),
            new Zone("有氧", 60, 70, Color.rgb(62,111,143), "典型有氧训练区间，可用于提升心肺耐力和持续运动能力。"),
            new Zone("节奏", 70, 80, Color.rgb(182,146,91), "中高强度区间，呼吸明显加深，适合节奏训练或中等强度间歇。"),
            new Zone("阈值", 80, 90, Color.rgb(184,107,75), "高强度区间，接近阈值训练，建议控制持续时间。"),
            new Zone("冲刺", 90, 101, Color.rgb(166,60,45), "极高强度区间，通常只适合短时间冲刺或间歇峰值。")
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.setStatusBarColor(Color.rgb(244,240,232));
        w.setNavigationBarColor(Color.rgb(244,240,232));
        if (Build.VERSION.SDK_INT >= 23) w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        bluetoothAdapter = manager == null ? null : manager.getAdapter();
        scanner = bluetoothAdapter == null ? null : bluetoothAdapter.getBluetoothLeScanner();

        loadProfile();
        buildUi();
        renderZones();
        updateProfileTexts();
        updateHeartRateUi(0, "--", null);
        ensurePermissions();

        if (age == 0) handler.postDelayed(this::showProfileDialog, 300);
    }

    private void loadProfile() {
        SharedPreferences sp = getSharedPreferences("profile", MODE_PRIVATE);
        age = sp.getInt("age", 0);
        restHr = sp.getInt("restHr", 0);
        updateMaxHr();
    }

    private void saveProfile() {
        getSharedPreferences("profile", MODE_PRIVATE).edit().putInt("age", age).putInt("restHr", restHr).apply();
        updateMaxHr();
        updateProfileTexts();
        renderZones();
        updateZone(currentBpm);
    }

    private void updateMaxHr() {
        maxHr = age > 0 ? Math.round((float) (208 - 0.7 * age)) : 0;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(244,240,232));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(26));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = row(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, dp(14));
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = text("BLE Heart Monitor", 11, Color.rgb(139,134,124), true);
        kicker.setLetterSpacing(0.08f);
        TextView title = text("Pulse Watch", 25, Color.rgb(21,21,21), true);
        titleBox.addView(kicker);
        titleBox.addView(title);
        top.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1));
        statusText = pill("未连接", Color.rgb(82,80,75));
        top.addView(statusText);
        content.addView(top);

        LinearLayout hero = card();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(18), dp(20), dp(18), dp(20));
        TextView heroLabel = text("实时心率", 13, Color.rgb(139,134,124), true);
        heroLabel.setGravity(Gravity.CENTER);
        hero.addView(heroLabel);
        ringView = new PulseRingView(this);
        bpmText = new TextView(this);
        bpmText.setText("--");
        bpmText.setTextColor(Color.rgb(21,21,21));
        bpmText.setTextSize(68);
        bpmText.setGravity(Gravity.CENTER);
        bpmText.setTypeface(null, 1);
        FrameLayout ringFrame = new FrameLayout(this);
        ringFrame.setPadding(0, dp(10), 0, dp(6));
        ringFrame.addView(ringView, new FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER));
        LinearLayout bpmBox = new LinearLayout(this);
        bpmBox.setOrientation(LinearLayout.VERTICAL);
        bpmBox.setGravity(Gravity.CENTER);
        bpmBox.addView(bpmText);
        TextView unit = text("BPM", 11, Color.rgb(139,134,124), true);
        unit.setLetterSpacing(0.18f);
        unit.setGravity(Gravity.CENTER);
        bpmBox.addView(unit);
        ringFrame.addView(bpmBox, new FrameLayout.LayoutParams(dp(180), dp(180), Gravity.CENTER));
        hero.addView(ringFrame);
        zoneText = text("等待数据", 27, Color.rgb(21,21,21), true);
        zoneText.setGravity(Gravity.CENTER);
        hero.addView(zoneText);
        zoneDescText = text("开启手表心率广播后，点击下方连接设备。", 13, Color.rgb(82,80,75), false);
        zoneDescText.setGravity(Gravity.CENTER);
        zoneDescText.setLineSpacing(dp(2), 1.0f);
        hero.addView(zoneDescText, new LinearLayout.LayoutParams(-1, -2));
        content.addView(hero, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(14), 0, 0);
        intensityText = statCard(stats, "强度", "--%", "HRmax");
        avgText = statCard(stats, "均值", "--", "近60点");
        peakText = statCard(stats, "峰值", "--", "本次");
        content.addView(stats);

        LinearLayout zoneCard = card();
        TextView zt = sectionTitle("心率区间");
        zoneCard.addView(zt);
        maxHrText = text("HRmax --", 12, Color.rgb(139,134,124), false);
        zoneCard.addView(maxHrText);
        zoneList = new LinearLayout(this);
        zoneList.setOrientation(LinearLayout.VERTICAL);
        zoneList.setPadding(0, dp(10), 0, 0);
        zoneCard.addView(zoneList);
        content.addView(zoneCard, marginTop(-1, -2, 14));

        LinearLayout trendCard = card();
        LinearLayout trendHead = row(Gravity.CENTER_VERTICAL);
        trendHead.addView(sectionTitle("趋势"), new LinearLayout.LayoutParams(0, -2, 1));
        trendMetaText = text("最近60个点", 12, Color.rgb(139,134,124), false);
        trendHead.addView(trendMetaText);
        trendCard.addView(trendHead);
        trendView = new TrendView(this);
        trendCard.addView(trendView, new LinearLayout.LayoutParams(-1, dp(160)));
        lastText = text("最近更新 --", 12, Color.rgb(139,134,124), false);
        trendCard.addView(lastText);
        content.addView(trendCard, marginTop(-1, -2, 14));

        LinearLayout control = card();
        control.addView(sectionTitle("连接与设置"));
        deviceText = text("设备：未选择", 13, Color.rgb(82,80,75), false);
        control.addView(deviceText);
        scanButton = button("扫描并连接手表", true);
        stopButton = button("停止通知", false);
        disconnectButton = button("断开连接", false);
        profileButton = button("年龄与参数", false);
        stopButton.setEnabled(false);
        disconnectButton.setEnabled(false);
        control.addView(scanButton, marginTop(-1, dp(48), 12));
        control.addView(stopButton, marginTop(-1, dp(48), 10));
        control.addView(disconnectButton, marginTop(-1, dp(48), 10));
        control.addView(profileButton, marginTop(-1, dp(48), 10));
        compatSwitch = new Switch(this);
        compatSwitch.setText("兼容模式：扫描附近所有 BLE 设备");
        compatSwitch.setTextSize(13);
        compatSwitch.setTextColor(Color.rgb(82,80,75));
        compatSwitch.setPadding(0, dp(12), 0, 0);
        control.addView(compatSwitch);
        rrText = text("RR 间期：--", 12, Color.rgb(139,134,124), false);
        control.addView(rrText, marginTop(-1, -2, 8));
        content.addView(control, marginTop(-1, -2, 14));

        LinearLayout logCard = card();
        logCard.addView(sectionTitle("运行日志"));
        logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        logList.setPadding(0, dp(8), 0, 0);
        logCard.addView(logList);
        content.addView(logCard, marginTop(-1, -2, 14));

        scanButton.setOnClickListener(v -> startScan());
        stopButton.setOnClickListener(v -> stopNotifications());
        disconnectButton.setOnClickListener(v -> disconnectGatt());
        profileButton.setOnClickListener(v -> showProfileDialog());
        compatSwitch.setOnCheckedChangeListener((CompoundButton buttonView, boolean isChecked) -> compatMode = isChecked);

        setContentView(root);
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(18), dp(18), dp(18), dp(18));
        v.setBackground(new RoundBg(Color.argb(174, 255,255,255), dp(26), Color.argb(44, 21,21,21)));
        return v;
    }

    private TextView statCard(LinearLayout parent, String label, String value, String note) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setBackground(new RoundBg(Color.argb(115,255,255,255), dp(18), Color.argb(32,21,21,21)));
        TextView l = text(label, 11, Color.rgb(139,134,124), false);
        TextView v = text(value, 22, Color.rgb(21,21,21), true);
        TextView n = text(note, 10, Color.rgb(139,134,124), false);
        c.addView(l); c.addView(v); c.addView(n);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(92), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        parent.addView(c, lp);
        return v;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, 1);
        return t;
    }

    private TextView sectionTitle(String s) { return text(s, 20, Color.rgb(21,21,21), true); }

    private TextView pill(String s, int color) {
        TextView t = text(s, 12, color, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setMinHeight(dp(38));
        t.setBackground(new RoundBg(Color.argb(138,255,255,255), dp(22), Color.argb(38,21,21,21)));
        return t;
    }

    private LinearLayout row(int gravity) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(gravity);
        return r;
    }

    private Button button(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : Color.rgb(32,40,60));
        b.setTypeface(null, 1);
        b.setBackground(new RoundBg(primary ? Color.rgb(32,40,60) : Color.argb(138,255,255,255), dp(18), Color.argb(36,21,21,21)));
        return b;
    }

    private LinearLayout.LayoutParams marginTop(int w, int h, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(0, dp(top), 0, 0);
        return lp;
    }

    private void renderZones() {
        if (zoneList == null) return;
        zoneList.removeAllViews();
        for (Zone z : zones) {
            ZoneRowView row = new ZoneRowView(this, z);
            row.setMaxHr(maxHr);
            zoneList.addView(row, marginTop(-1, dp(42), 6));
        }
    }

    private void updateProfileTexts() {
        maxHrText.setText(maxHr > 0 ? String.format(Locale.CHINA, "HRmax %d · 年龄 %d · Tanaka公式", maxHr, age) : "未设置年龄，暂无法估算心率区间");
    }

    private void ensurePermissions() {
        ArrayList<String> ps = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) ps.add(Manifest.permission.BLUETOOTH_SCAN);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) ps.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ps.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (!ps.isEmpty()) requestPermissions(ps.toArray(new String[0]), 1001);
    }

    @SuppressLint("MissingPermission")
    private void startScan() {
        ensurePermissions();
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            toast("请先打开手机蓝牙");
            return;
        }
        scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) { toast("无法启动 BLE 扫描"); return; }
        foundDevices.clear();
        setStatus("扫描中");
        log("开始扫描心率设备");
        scanButton.setEnabled(false);
        scanning = true;

        List<ScanFilter> filters = new ArrayList<>();
        if (!compatMode) filters.add(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(HR_SERVICE)).build());
        ScanSettings settings = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(filters, settings, scanCallback);
        handler.postDelayed(this::stopScanAndShowDevices, 8000);
    }

    @SuppressLint("MissingPermission")
    private void stopScanAndShowDevices() {
        if (!scanning) return;
        scanning = false;
        try { scanner.stopScan(scanCallback); } catch (Exception ignored) {}
        scanButton.setEnabled(true);
        setStatus(foundDevices.isEmpty() ? "未发现" : "选择设备");
        if (foundDevices.isEmpty()) {
            log("未发现设备。可开启兼容模式，或确认手表端已开启心率广播。");
            toast("未发现心率广播设备");
            return;
        }
        showDevicePicker();
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @SuppressLint("MissingPermission")
        @Override public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice d = result.getDevice();
            String name = d.getName();
            String key = d.getAddress();
            if (compatMode || name != null) {
                foundDevices.put(key, d);
                log("发现设备：" + (name == null ? "Unknown" : name));
            }
        }
        @Override public void onScanFailed(int errorCode) {
            log("扫描失败：" + errorCode);
            setStatus("扫描失败");
        }
    };

    @SuppressLint("MissingPermission")
    private void showDevicePicker() {
        List<BluetoothDevice> list = new ArrayList<>(foundDevices.values());
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            BluetoothDevice d = list.get(i);
            names[i] = (d.getName() == null ? "Unknown BLE Device" : d.getName()) + "\n" + d.getAddress();
        }
        new AlertDialog.Builder(this)
                .setTitle("选择手表")
                .setItems(names, (dialog, which) -> connectDevice(list.get(which)))
                .setNegativeButton("取消", null)
                .show();
    }

    @SuppressLint("MissingPermission")
    private void connectDevice(BluetoothDevice d) {
        setStatus("连接中");
        deviceText.setText("设备：" + (d.getName() == null ? "Unknown BLE Device" : d.getName()));
        log("连接设备：" + (d.getName() == null ? d.getAddress() : d.getName()));
        gatt = d.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
        disconnectButton.setEnabled(true);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            runOnUiThread(() -> log("连接状态变化：" + newState + " status=" + status));
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                runOnUiThread(() -> setStatus("发现服务"));
                g.discoverServices();
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                runOnUiThread(() -> { setStatus("已断开"); stopButton.setEnabled(false); disconnectButton.setEnabled(false); });
            }
        }

        @SuppressLint("MissingPermission")
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService service = g.getService(HR_SERVICE);
            if (service == null) {
                runOnUiThread(() -> { setStatus("无心率服务"); log("未发现标准 Heart Rate Service 0x180D"); });
                return;
            }
            BluetoothGattCharacteristic c = service.getCharacteristic(HR_MEASUREMENT);
            if (c == null) {
                runOnUiThread(() -> { setStatus("无心率特征"); log("未发现 Heart Rate Measurement 0x2A37"); });
                return;
            }
            g.setCharacteristicNotification(c, true);
            BluetoothGattDescriptor desc = c.getDescriptor(CCCD);
            if (desc != null) {
                if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                else {
                    desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    g.writeDescriptor(desc);
                }
            }
            runOnUiThread(() -> { setStatus("读取中"); stopButton.setEnabled(true); log("已订阅心率通知"); });
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            handleHeartRate(value);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            handleHeartRate(c.getValue());
        }
    };

    private void handleHeartRate(byte[] value) {
        if (value == null || value.length < 2) return;
        int flags = value[0] & 0xff;
        boolean uint16 = (flags & 0x01) != 0;
        int bpm = uint16 && value.length >= 3 ? ((value[1] & 0xff) | ((value[2] & 0xff) << 8)) : (value[1] & 0xff);
        int offset = uint16 ? 3 : 2;
        if ((flags & 0x08) != 0) offset += 2;
        String rr = "--";
        if ((flags & 0x10) != 0 && value.length >= offset + 2) {
            int raw = (value[offset] & 0xff) | ((value[offset + 1] & 0xff) << 8);
            rr = Math.round(raw / 1024f * 1000f) + " ms";
        }
        String rrFinal = rr;
        runOnUiThread(() -> updateHeartRateUi(bpm, rrFinal, uint16 ? "UINT16" : "UINT8"));
    }

    private void updateHeartRateUi(int bpm, String rr, String format) {
        if (bpm > 0) {
            currentBpm = bpm;
            if (sessionPeak == 0 || bpm > sessionPeak) sessionPeak = bpm;
            points.add(bpm);
            if (points.size() > 60) points.remove(0);
        }
        bpmText.setText(bpm > 0 ? String.valueOf(bpm) : "--");
        rrText.setText("RR 间期：" + rr + (format == null ? "" : " · " + format));
        lastText.setText(bpm > 0 ? "最近更新 " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM, Locale.CHINA).format(new java.util.Date()) : "最近更新 --");

        int sum = 0, min = Integer.MAX_VALUE, max = 0;
        for (int p : points) { sum += p; min = Math.min(min, p); max = Math.max(max, p); }
        avgText.setText(points.isEmpty() ? "--" : String.valueOf(Math.round(sum / (float) points.size())));
        peakText.setText(sessionPeak == 0 ? "--" : String.valueOf(sessionPeak));
        trendMetaText.setText(points.isEmpty() ? "最近60个点" : String.format(Locale.CHINA, "Min %d · Max %d", min, max));
        updateZone(bpm);
        trendView.setPoints(points);
    }

    private void updateZone(int bpm) {
        if (maxHr <= 0) {
            zoneText.setText("请先设置年龄");
            zoneDescText.setText("年龄用于估算最大心率，并据此计算当前心率区间。");
            intensityText.setText("--%");
            ringView.setProgress(0, Color.rgb(32,40,60));
            return;
        }
        if (bpm <= 0) {
            zoneText.setText("等待数据");
            zoneDescText.setText("连接手表后自动显示当前心率区间。");
            intensityText.setText("--%");
            ringView.setProgress(0, Color.rgb(32,40,60));
            return;
        }
        int pct = Math.round(bpm * 100f / maxHr);
        Zone active = zones[zones.length - 1];
        for (Zone z : zones) if (pct >= z.min && pct < z.max) { active = z; break; }
        zoneText.setText(active.name + " · " + pct + "% HRmax");
        zoneDescText.setText(active.note);
        intensityText.setText(pct + "%");
        ringView.setProgress(Math.min(1f, bpm / 220f), active.color);
        for (int i = 0; i < zoneList.getChildCount(); i++) {
            View v = zoneList.getChildAt(i);
            if (v instanceof ZoneRowView) ((ZoneRowView) v).setPercent(pct);
        }
    }

    @SuppressLint("MissingPermission")
    private void stopNotifications() {
        log("已停止显示通知。若需完全断开，请点击断开连接。 ");
        stopButton.setEnabled(false);
    }

    @SuppressLint("MissingPermission")
    private void disconnectGatt() {
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
        setStatus("已断开");
        stopButton.setEnabled(false);
        disconnectButton.setEnabled(false);
    }

    private void setStatus(String s) { statusText.setText(s); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void log(String s) {
        if (logList == null) return;
        TextView line = text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM, Locale.CHINA).format(new java.util.Date()) + "  " + s, 11, Color.rgb(82,80,75), false);
        logList.addView(line, 0);
        while (logList.getChildCount() > 12) logList.removeViewAt(logList.getChildCount() - 1);
    }

    private void showProfileDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        EditText ageInput = new EditText(this);
        ageInput.setHint("年龄，例如 25");
        ageInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (age > 0) ageInput.setText(String.valueOf(age));
        EditText restInput = new EditText(this);
        restInput.setHint("静息心率，可选，例如 60");
        restInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (restHr > 0) restInput.setText(String.valueOf(restHr));
        box.addView(ageInput);
        box.addView(restInput);
        new AlertDialog.Builder(this)
                .setTitle("个人参数")
                .setMessage("用于估算 HRmax = 208 - 0.7 × 年龄，并计算当前心率区间。")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    try {
                        int a = Integer.parseInt(ageInput.getText().toString().trim());
                        if (a < 10 || a > 100) throw new NumberFormatException();
                        age = a;
                        String r = restInput.getText().toString().trim();
                        restHr = r.isEmpty() ? 0 : Integer.parseInt(r);
                        saveProfile();
                    } catch (Exception e) { toast("请输入有效年龄"); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static class Zone {
        String name, note; int min, max, color;
        Zone(String name, int min, int max, int color, String note) { this.name = name; this.min = min; this.max = max; this.color = color; this.note = note; }
    }

    private static class RoundBg extends android.graphics.drawable.Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        RoundBg(int color, float radius, int strokeColor) { this.radius = radius; fill.setColor(color); stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(1.2f); stroke.setColor(strokeColor); }
        @Override public void draw(Canvas canvas) { RectF r = new RectF(getBounds()); r.inset(1,1); canvas.drawRoundRect(r, radius, radius, fill); canvas.drawRoundRect(r, radius, radius, stroke); }
        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) { fill.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    public static class PulseRingView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress = 0f;
        private int color = Color.rgb(32,40,60);
        public PulseRingView(Context c) { super(c); }
        public void setProgress(float progress, int color) { this.progress = progress; this.color = color; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(); float s = Math.min(w,h); float stroke = s * .09f;
            RectF r = new RectF(stroke, stroke, w-stroke, h-stroke);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.argb(28, 32,40,60)); c.drawArc(r, -90, 360, false, p);
            p.setColor(color); c.drawArc(r, -90, 360 * progress, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(200,255,255,255)); c.drawCircle(w/2f, h/2f, s*.33f, p);
        }
    }

    public static class TrendView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArrayList<Integer> pts = new ArrayList<>();
        public TrendView(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        public void setPoints(List<Integer> points) { pts.clear(); pts.addAll(points); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(); int pad = 22;
            p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(72,255,255,255)); c.drawRoundRect(new RectF(0,0,w,h), 26,26,p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(Color.argb(26,21,21,21));
            for (int i=1;i<4;i++) { float y=pad+(h-pad*2)*i/4f; c.drawLine(pad,y,w-pad,y,p); }
            if (pts.size()<2) { p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(34); p.setColor(Color.argb(120,21,21,21)); c.drawText("等待数据", w/2f,h/2f,p); return; }
            int min=999,max=0; for(int v:pts){min=Math.min(min,v);max=Math.max(max,v);} min=Math.max(35,min-8); max=Math.min(230,max+8); float span=Math.max(1,max-min);
            Path line=new Path();
            for(int i=0;i<pts.size();i++){ float x=pad+(w-pad*2)*i/(float)(pts.size()-1); float y=h-pad-((pts.get(i)-min)/span)*(h-pad*2); if(i==0)line.moveTo(x,y); else line.lineTo(x,y); }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(Color.rgb(32,40,60)); c.drawPath(line,p);
        }
    }

    private class ZoneRowView extends View {
        private final Zone z; private int pct=-1; private int rowMaxHr=0; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ZoneRowView(Context c, Zone z) { super(c); this.z=z; }
        void setMaxHr(int v){ rowMaxHr=v; invalidate(); }
        void setPercent(int p){ pct=p; invalidate(); }
        @Override protected void onDraw(Canvas c){
            int w=getWidth(), h=getHeight(); boolean active=pct>=z.min && pct<z.max;
            if(active){ p.setStyle(Paint.Style.FILL); p.setColor(Color.argb(120,255,255,255)); c.drawRoundRect(new RectF(0,0,w,h),18,18,p); }
            p.setStyle(Paint.Style.FILL); p.setColor(z.color); c.drawCircle(dpLocal(12), h/2f, dpLocal(4), p);
            p.setColor(Color.rgb(21,21,21)); p.setTextSize(dpLocal(13)); p.setFakeBoldText(true); c.drawText(z.name, dpLocal(24), h/2f+dpLocal(5), p); p.setFakeBoldText(false);
            float bx=dpLocal(80), bw=w-dpLocal(160), by=h/2f-dpLocal(4); p.setColor(Color.argb(24,32,40,60)); c.drawRoundRect(new RectF(bx,by,bx+bw,by+dpLocal(8)),8,8,p);
            float fill=0; if(pct>=z.max) fill=1; else if(pct>z.min) fill=(pct-z.min)/(float)(z.max-z.min); p.setColor(z.color); c.drawRoundRect(new RectF(bx,by,bx+bw*fill,by+dpLocal(8)),8,8,p);
            String range=rowMaxHr>0? Math.round(rowMaxHr*z.min/100f)+"–"+Math.round(rowMaxHr*Math.min(z.max,100)/100f):"--";
            p.setTextAlign(Paint.Align.RIGHT); p.setTextSize(dpLocal(12)); p.setColor(Color.rgb(139,134,124)); c.drawText(range, w-dpLocal(10), h/2f+dpLocal(5), p); p.setTextAlign(Paint.Align.LEFT);
        }
        int dpLocal(int v){return Math.round(v*getResources().getDisplayMetrics().density);} }
}
