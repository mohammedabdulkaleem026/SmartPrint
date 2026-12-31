package com.ssdeveloper.smartprint;

import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public class PrinterDiscoveryActivity extends AppCompatActivity {

    private static final String SERVICE_TYPE_IPP = "_ipp._tcp.";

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
            Intent result = new Intent();
            result.putExtra(EXTRA_PRINTER_NAME, selected.name);
            result.putExtra(EXTRA_PRINTER_HOST, selected.host);
            result.putExtra(EXTRA_PRINTER_PORT, selected.port);
            setResult(RESULT_OK, result);
            finish();
        });

        findViewById(R.id.btnRescan).setOnClickListener(v -> restartDiscovery());

        nsdManager = (NsdManager) getSystemService(Context.NSD_SERVICE);
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifiManager != null) {
            multicastLock = wifiManager.createMulticastLock("smartprint_mdns");
            multicastLock.setReferenceCounted(true);
        }

        startDiscovery();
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
                    tvScanStatus.setText("Scan failed (error " + errorCode + ")");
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
                String key = hostIp + ":" + port;

                runOnUiThread(() -> {
                    if (!hostIp.isEmpty() && seenKeys.add(key)) {
                        printerList.add(new PrinterInfo(name, hostIp, port));
                        displayList.add(name + "\n" + hostIp + ":" + port);
                        adapter.notifyDataSetChanged();
                        tvScanStatus.setText("Found " + printerList.size() + " printer(s)");
                    }
                });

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
