package com.ssdeveloper.smartprint;

import android.Manifest;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import java.io.OutputStream;
import java.util.HashMap;
import java.util.UUID;

public class DirectPrintClient {

    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final String ACTION_USB_PERMISSION = "com.ssdeveloper.smartprint.USB_PERMISSION";

    public static IppPrintClient.PrintResult sendViaBluetooth(Context context, String btUri, byte[] data) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) {
            return new IppPrintClient.PrintResult(false, "Bluetooth permission missing. Open Find Printers → Bluetooth first.");
        }

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            return new IppPrintClient.PrintResult(false, "Please turn ON Bluetooth first.");
        }

        String mac = btUri.replace("bt://", "").trim();
        BluetoothSocket socket = null;
        try {
            BluetoothDevice device = adapter.getRemoteDevice(mac);
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
            socket.connect();

            OutputStream out = socket.getOutputStream();
            out.write(data);
            out.flush();
            return new IppPrintClient.PrintResult(true, "Sent to Bluetooth printer!");
        } catch (Exception e) {
            return new IppPrintClient.PrintResult(false, "Bluetooth print failed: " + e.getMessage());
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {}
            }
        }
    }

    public static IppPrintClient.PrintResult sendViaUsb(Context context, String usbUri, byte[] data) {
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            return new IppPrintClient.PrintResult(false, "USB OTG service not available.");
        }

        String ids = usbUri.replace("usb://", "").trim();
        String[] parts = ids.split(":");
        if (parts.length != 2) {
            return new IppPrintClient.PrintResult(false, "Invalid USB printer ID.");
        }

        int targetVid;
        int targetPid;
        try {
            targetVid = Integer.parseInt(parts[0]);
            targetPid = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return new IppPrintClient.PrintResult(false, "Invalid USB printer address.");
        }

        HashMap<String, UsbDevice> devices = usbManager.getDeviceList();
        UsbDevice target = null;
        for (UsbDevice d : devices.values()) {
            if (d.getVendorId() == targetVid && d.getProductId() == targetPid) {
                target = d;
                break;
            }
        }

        if (target == null) {
            return new IppPrintClient.PrintResult(false, "USB printer not connected. Check OTG cable.");
        }

        if (!usbManager.hasPermission(target)) {
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0;
            PendingIntent pi = PendingIntent.getBroadcast(context, 0, new Intent(ACTION_USB_PERMISSION), flags);
            usbManager.requestPermission(target, pi);
            return new IppPrintClient.PrintResult(false, "Grant USB permission popup, then tap Print Now again.");
        }

        UsbInterface usbInterface = null;
        UsbEndpoint outEndpoint = null;
        for (int i = 0; i < target.getInterfaceCount(); i++) {
            UsbInterface intf = target.getInterface(i);
            for (int j = 0; j < intf.getEndpointCount(); j++) {
                UsbEndpoint ep = intf.getEndpoint(j);
                if (ep.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        ep.getDirection() == UsbConstants.USB_DIR_OUT) {
                    usbInterface = intf;
                    outEndpoint = ep;
                    break;
                }
            }
            if (outEndpoint != null) break;
        }

        if (usbInterface == null || outEndpoint == null) {
            return new IppPrintClient.PrintResult(false, "No printable USB bulk endpoint found.");
        }

        UsbDeviceConnection connection = usbManager.openDevice(target);
        if (connection == null) {
            return new IppPrintClient.PrintResult(false, "Could not open USB connection.");
        }

        try {
            connection.claimInterface(usbInterface, true);
            int offset = 0;
            int chunkSize = 16384;
            while (offset < data.length) {
                int len = Math.min(chunkSize, data.length - offset);
                int sent = connection.bulkTransfer(outEndpoint, data, offset, len, 10000);
                if (sent < 0) {
                    return new IppPrintClient.PrintResult(false, "USB transfer failed at byte " + offset);
                }
                offset += sent;
            }
            return new IppPrintClient.PrintResult(true, "Sent to USB OTG printer!");
        } finally {
            connection.releaseInterface(usbInterface);
            connection.close();
        }
    }
}
