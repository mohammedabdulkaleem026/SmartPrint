package com.ssdeveloper.smartprint;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public class PrinterDiscoveryActivity extends AppCompatActivity {

    private static final String SERVICE_TYPE_IPP = "_ipp._tcp.";
    private static final int REQ_BT_CONNECT = 2001;

    public static final String EXTRA_PRINTER_NAME = "printer_name";
    public static final String EXTRA_PRINTER_HOST = "printer_host";
    public static final String EXTRA_PRINTER_PORT = "printer_port";

    private NsdManager nsdManager;
    private NsdManager.DiscoveryListener discoveryListener;
    private WifiManager.MulticastLock multicastLock;

    private TextView tvScanStatus;
    private ProgressBar progressScan;
    private ArrayAdapter<String> adapter;

    private final List<String> displayList = new ArrayList<>();
    private final List<PrinterInfo> printerList = new ArrayList<>();
    private final Set<String> seenKeys = new HashSet<>();
    private final Queue<NsdServiceInfo> resolveQueue = new LinkedList<>();
    private boolean isResolving = false;
    private boolean isDiscovering = false;

    static class PrinterInfo {
        final String name;
        final String host;
        final int port;

        PrinterInfo(String name, String host, int port) {
            this.name = name;
            this.host = host;
            this.port = port;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_printer_discovery);

        tvScanStatus = findViewById(R.id.tvScanStatus);
        progressScan = findViewById(R.id.progressScan);
        ListView lvPrinters = findViewById(R.id.lvPrinters);

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, displayList);
        lvPrinters.setAdapter(adapter);

        lvPrinters.setOnItemClickListener((parent, view, position, id) -> {
            PrinterInfo selected = printerList.get(position);
            returnPrinter(selected.name, selected.host, selected.port);
        });

        findViewById(R.id.btnRescan).setOnClickListener(v -> restartDiscovery());
        findViewById(R.id.btnManualIp).setOnClickListener(v -> showManualIpDialog());
        findViewById(R.id.btnBluetooth).setOnClickListener(v -> scanBluetoothPrinters());
        findViewById(R.id.btnUsb).setOnClickListener(v -> scanUsbPrinters());

        nsdManager = (NsdManager) getSystemService(Context.NSD_SERVICE);
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifiManager != null) {
            multicastLock = wifiManager.createMulticastLock("smartprint_mdns");
            multicastLock.setReferenceCounted(true);
        }

        startDiscovery();
    }

    private void returnPrinter(String name, String host, int port) {
        Intent result = new Intent();
        result.putExtra(EXTRA_PRINTER_NAME, name);
        result.putExtra(EXTRA_PRINTER_HOST, host);
        result.putExtra(EXTRA_PRINTER_PORT, port);
        setResult(RESULT_OK, result);
        finish();
    }

    private void addPrinterItem(String name, String host, int port, String label) {
        String key = host + ":" + port;
        if (!host.isEmpty() && seenKeys.add(key)) {
            printerList.add(new PrinterInfo(name, host, port));
            displayList.add(label);
            adapter.notifyDataSetChanged();
            tvScanStatus.setText("Found " + printerList.size() + " printer(s)");
        }
    }

    private void showManualIpDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 8);

        EditText etName = new EditText(this);
        etName.setHint("Printer name (optional, e.g. Office HP)");
        layout.addView(etName);

        EditText etIp = new EditText(this);
        etIp.setHint("IP Address (e.g. 192.168.1.25)");
        etIp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        layout.addView(etIp);

        EditText etPort = new EditText(this);
        etPort.setHint("Port (default 631)");
        etPort.setInputType(InputType.TYPE_CLASS_NUMBER);
        etPort.setText("631");
        layout.addView(etPort);

        new AlertDialog.Builder(this)
                .setTitle("Add Printer by IP")
                .setView(layout)
                .setPositiveButton("Connect", (d, w) -> {
                    String ip = etIp.getText().toString().trim();
                    if (ip.isEmpty()) {
                        Toast.makeText(this, "Please enter an IP address", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int port = 631;
                    try {
                        port = Integer.parseInt(etPort.getText().toString().trim());
                    } catch (Exception ignored) {}
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) name = "IP Printer (" + ip + ")";
                    returnPrinter(name, ip, port);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void scanBluetoothPrinters() {
        BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported on this device", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!btAdapter.isEnabled()) {
            Toast.makeText(this, "Please turn ON Bluetooth first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT_CONNECT);
            return;
        }

        Set<BluetoothDevice> bonded = btAdapter.getBondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            Toast.makeText(this, "No paired Bluetooth devices found", Toast.LENGTH_SHORT).show();
            return;
        }

        int added = 0;
        for (BluetoothDevice device : bonded) {
            String name = device.getName() != null ? device.getName() : "Bluetooth Device";
            String addr = device.getAddress() != null ? device.getAddress() : "";
            if (!addr.isEmpty()) {
                addPrinterItem("[BT] " + name, "bt://" + addr, 0, "[Bluetooth] " + name + "\n" + addr);
                added++;
            }
        }
        progressScan.setVisibility(View.GONE);
        tvScanStatus.setText("Showing " + added + " paired Bluetooth device(s)");
    }

    private void scanUsbPrinters() {
        UsbManager usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            Toast.makeText(this, "USB OTG not available", Toast.LENGTH_SHORT).show();
            return;
        }
        HashMap<String, UsbDevice> devices = usbManager.getDeviceList();
        if (devices == null || devices.isEmpty()) {
            Toast.makeText(this, "No USB OTG printer connected", Toast.LENGTH_SHORT).show();
            return;
        }

        int added = 0;
        for (UsbDevice device : devices.values()) {
            String name = device.getProductName() != null ? device.getProductName() : device.getDeviceName();
            String id = "usb://" + device.getVendorId() + ":" + device.getProductId();
            addPrinterItem("[USB] " + name, id, 0, "[USB OTG] " + name + "\nVID:" + device.getVendorId() + " PID:" + device.getProductId());
            added++;
        }
        progressScan.setVisibility(View.GONE);
        tvScanStatus.setText("Found " + added + " USB device(s)");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_CONNECT && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            scanBluetoothPrinters();
        } else if (requestCode == REQ_BT_CONNECT) {
            Toast.makeText(this, "Bluetooth permission denied", Toast.LENGTH_SHORT).show();
        }
    }

    private void restartDiscovery() {
        stopDiscovery();
        displayList.clear();
        printerList.clear();
        seenKeys.clear();
        resolveQueue.clear();
        adapter.notifyDataSetChanged();
        startDiscovery();
    }

    private void startDiscovery() {
        if (isDiscovering) return;
        try {
            if (multicastLock != null && !multicastLock.isHeld()) {
                multicastLock.acquire();
            }
        } catch (Exception ignored) {}

        progressScan.setVisibility(View.VISIBLE);
        tvScanStatus.setText("Scanning for Wi-Fi (IPP) printers...");

        discoveryListener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {
                isDiscovering = true;
            }

            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                if (serviceInfo.getServiceType().contains("_ipp")) {
                    synchronized (resolveQueue) {
                        resolveQueue.add(serviceInfo);
                    }
                    processNextResolve();
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo serviceInfo) {}

            @Override
            public void onDiscoveryStopped(String serviceType) {
                isDiscovering = false;
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                isDiscovering = false;
                runOnUiThread(() -> {
                    progressScan.setVisibility(View.GONE);
                    tvScanStatus.setText("Wi-Fi scan failed (error " + errorCode + ")");
                });
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {
                isDiscovering = false;
            }
        };

        try {
            nsdManager.discoverServices(SERVICE_TYPE_IPP, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
        } catch (Exception e) {
            progressScan.setVisibility(View.GONE);
            tvScanStatus.setText("Could not start scan: " + e.getMessage());
        }
    }

    private synchronized void processNextResolve() {
        if (isResolving) return;
        NsdServiceInfo next;
        synchronized (resolveQueue) {
            next = resolveQueue.poll();
        }
        if (next == null) return;
        isResolving = true;

        nsdManager.resolveService(next, new NsdManager.ResolveListener() {
            @Override
            public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                isResolving = false;
                processNextResolve();
            }

            @Override
            public void onServiceResolved(NsdServiceInfo serviceInfo) {
                InetAddress host = serviceInfo.getHost();
                String hostIp = host != null ? host.getHostAddress() : "";
                int port = serviceInfo.getPort();
                String name = serviceInfo.getServiceName();

                runOnUiThread(() ->
                        addPrinterItem(name, hostIp, port, "[Wi-Fi] " + name + "\n" + hostIp + ":" + port)
                );

                isResolving = false;
                processNextResolve();
            }
        });
    }

    private void stopDiscovery() {
        if (isDiscovering && discoveryListener != null) {
            try {
                nsdManager.stopServiceDiscovery(discoveryListener);
            } catch (Exception ignored) {}
            isDiscovering = false;
        }
        try {
            if (multicastLock != null && multicastLock.isHeld()) {
                multicastLock.release();
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        stopDiscovery();
        super.onDestroy();
    }
}
