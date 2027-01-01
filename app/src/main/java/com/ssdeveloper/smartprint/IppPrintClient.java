package com.ssdeveloper.smartprint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class IppPrintClient {

    private static final MediaType MEDIA_IPP = MediaType.parse("application/ipp");

    public static class PrintResult {
        public final boolean success;
        public final String message;

        public PrintResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    public static PrintResult sendPrintJob(
            String host,
            int port,
            String jobName,
            String mimeType,
            byte[] fileBytes,
            int copies,
            String doubleSided,
            String paperSize,
            String printQuality,
            String colorMode
    ) {
        String printerUri = "ipp://" + host + ":" + port + "/ipp/print";
        String httpUrl = "http://" + host + ":" + port + "/ipp/print";

        try {
            byte[] ippHeader = buildIppHeader(
                    printerUri, jobName, mimeType,
                    copies, doubleSided, paperSize, printQuality, colorMode
            );
            ByteArrayOutputStream payload = new ByteArrayOutputStream(ippHeader.length + fileBytes.length);
            payload.write(ippHeader);
            payload.write(fileBytes);

            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build();

            Request request = new Request.Builder()
                    .url(httpUrl)
                    .post(RequestBody.create(payload.toByteArray(), MEDIA_IPP))
                    .build();

            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    return new PrintResult(false, "HTTP error: " + response.code());
                }
                byte[] respBytes = response.body() != null ? response.body().bytes() : new byte[0];
                if (respBytes.length >= 4) {
                    int statusCode = ((respBytes[2] & 0xFF) << 8) | (respBytes[3] & 0xFF);
                    if (statusCode <= 0x00FF) {
                        return new PrintResult(true, "Print job sent (" + copies + " copy/ies)!");
                    }
                    return new PrintResult(false, "Printer returned IPP status: 0x" + Integer.toHexString(statusCode));
                }
                return new PrintResult(true, "Print job sent to " + host);
            }
        } catch (IOException e) {
            return new PrintResult(false, "Connection failed: " + e.getMessage());
        }
    }

    private static byte[] buildIppHeader(
            String printerUri,
            String jobName,
            String mimeType,
            int copies,
            String doubleSided,
            String paperSize,
            String printQuality,
            String colorMode
    ) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // IPP 1.1 version
        out.write(0x01);
        out.write(0x01);
        // Operation ID: Print-Job (0x0002)
        out.write(0x00);
        out.write(0x02);
        // Request ID: 1
        out.write(0x00);
        out.write(0x00);
        out.write(0x00);
        out.write(0x01);

        // operation-attributes-tag
        out.write(0x01);
        writeStringAttr(out, 0x47, "attributes-charset", "utf-8");
        writeStringAttr(out, 0x48, "attributes-natural-language", "en");
        writeStringAttr(out, 0x45, "printer-uri", printerUri);
        writeStringAttr(out, 0x42, "requesting-user-name", "SmartPrint");
        writeStringAttr(out, 0x42, "job-name", jobName != null ? jobName : "SmartPrint Job");
        writeStringAttr(out, 0x49, "document-format", mimeType != null ? mimeType : "application/pdf");

        // job-attributes-tag
        out.write(0x02);
        int safeCopies = Math.max(1, Math.min(copies, 99));
        writeIntAttr(out, 0x21, "copies", safeCopies);
        writeStringAttr(out, 0x44, "sides", mapSides(doubleSided));
        writeStringAttr(out, 0x44, "media", mapMedia(paperSize));
        writeIntAttr(out, 0x23, "print-quality", mapQuality(printQuality));
        writeStringAttr(out, 0x44, "print-color-mode", mapColorMode(colorMode));

        // end-of-attributes-tag
        out.write(0x03);
        return out.toByteArray();
    }

    private static String mapSides(String doubleSided) {
        if (doubleSided == null) return "one-sided";
        if (doubleSided.contains("Long edge")) return "two-sided-long-edge";
        if (doubleSided.contains("Short edge")) return "two-sided-short-edge";
        return "one-sided";
    }

    private static String mapMedia(String paperSize) {
        if (paperSize == null) return "iso_a4_210x297mm";
        if (paperSize.contains("Letter")) return "na_letter_8.5x11in";
        if (paperSize.contains("Legal")) return "na_legal_8.5x14in";
        if (paperSize.contains("A5")) return "iso_a5_148x210mm";
        if (paperSize.contains("4x6")) return "na_index-4x6_4x6in";
        return "iso_a4_210x297mm";
    }

    private static int mapQuality(String quality) {
        if (quality == null) return 4;
        if (quality.contains("Draft")) return 3;
        if (quality.contains("High")) return 5;
        return 4;
    }

    private static String mapColorMode(String colorMode) {
        if (colorMode != null && colorMode.contains("Black")) return "monochrome";
        return "color";
    }

    private static void writeStringAttr(ByteArrayOutputStream out, int tag, String name, String value) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        byte[] valBytes = value.getBytes(StandardCharsets.UTF_8);
        out.write(tag);
        out.write((nameBytes.length >> 8) & 0xFF);
        out.write(nameBytes.length & 0xFF);
        out.write(nameBytes);
        out.write((valBytes.length >> 8) & 0xFF);
        out.write(valBytes.length & 0xFF);
        out.write(valBytes);
    }

    private static void writeIntAttr(ByteArrayOutputStream out, int tag, String name, int value) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        out.write(tag);
        out.write((nameBytes.length >> 8) & 0xFF);
        out.write(nameBytes.length & 0xFF);
        out.write(nameBytes);
        out.write(0x00);
        out.write(0x04);
        out.write((value >> 24) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
