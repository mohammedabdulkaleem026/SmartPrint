package com.ssdeveloper.smartprint;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class PrintPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_URI = "file_uri";
    public static final String EXTRA_FILE_NAME = "file_name";
    public static final String EXTRA_MIME_TYPE = "mime_type";
    public static final String EXTRA_PRINTER_NAME = "printer_name";
    public static final String EXTRA_PRINTER_HOST = "printer_host";
    public static final String EXTRA_PRINTER_PORT = "printer_port";

    private ImageView ivPreview;
    private TextView tvPageInfo;
    private TextView tvSummaryLine1, tvSummaryLine2, tvSummaryLine3;
    private LinearLayout layoutPageControls;
    private Button btnPrevPage, btnNextPage, btnPrintNow;

    private Uri fileUri;
    private String fileName;
    private String mimeType;
    private String printerHost;
    private int printerPort;

    private ParcelFileDescriptor pdfDescriptor;
    private PdfRenderer pdfRenderer;
    private int currentPageIndex = 0;

    // Print Settings state (mirrors NokoPrint Print Settings)
    private int copies = 1;
    private String pagesSelection = "All";
    private String multiPage = "Singly";
    private String doubleSided = "One side only";
    private String layoutMode = "Single";
    private String pageFill = "Full page";
    private String scaleMode = "Scale to fit";
    private String alignment = "Top middle";
    private String paperSize = "A4 210x297mm";
    private String printQuality = "Normal";
    private String colorMode = "Color";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_print_preview);

        ivPreview = findViewById(R.id.ivPreview);
        tvPageInfo = findViewById(R.id.tvPageInfo);
        tvSummaryLine1 = findViewById(R.id.tvSummaryLine1);
        tvSummaryLine2 = findViewById(R.id.tvSummaryLine2);
        tvSummaryLine3 = findViewById(R.id.tvSummaryLine3);
        layoutPageControls = findViewById(R.id.layoutPageControls);
        btnPrevPage = findViewById(R.id.btnPrevPage);
        btnNextPage = findViewById(R.id.btnNextPage);
        btnPrintNow = findViewById(R.id.btnPrintNow);

        TextView tvTitle = findViewById(R.id.tvPreviewTitle);
        TextView tvPrinter = findViewById(R.id.tvPreviewPrinter);

        String uriString = getIntent().getStringExtra(EXTRA_FILE_URI);
        fileName = getIntent().getStringExtra(EXTRA_FILE_NAME);
        mimeType = getIntent().getStringExtra(EXTRA_MIME_TYPE);
        String printerName = getIntent().getStringExtra(EXTRA_PRINTER_NAME);
        printerHost = getIntent().getStringExtra(EXTRA_PRINTER_HOST);
        printerPort = getIntent().getIntExtra(EXTRA_PRINTER_PORT, 631);

        if (fileName != null) tvTitle.setText(fileName);
        if (printerHost != null && !printerHost.isEmpty()) {
            tvPrinter.setText("Printer: " + printerName + " (" + printerHost + ":" + printerPort + ")");
        } else {
            tvPrinter.setText("No Wi-Fi printer selected (select one on Home screen)");
        }

        if (uriString != null) {
            fileUri = Uri.parse(uriString);
            if (mimeType != null && mimeType.startsWith("image/")) {
                layoutPageControls.setVisibility(View.GONE);
                ivPreview.setImageURI(fileUri);
            } else {
                openPdfPreview();
            }
        }

        updateSettingsSummary();

        findViewById(R.id.btnPrintSettings).setOnClickListener(v -> showPrintSettingsDialog());
        findViewById(R.id.layoutSettingsSummary).setOnClickListener(v -> showPrintSettingsDialog());

        btnPrevPage.setOnClickListener(v -> showPdfPage(currentPageIndex - 1));
        btnNextPage.setOnClickListener(v -> showPdfPage(currentPageIndex + 1));
        btnPrintNow.setOnClickListener(v -> startPrintJob());
    }

    private void updateSettingsSummary() {
        tvSummaryLine1.setText(paperSize + " | " + printQuality + " | " + colorMode);
        tvSummaryLine2.setText(layoutMode + " | " + pageFill + " | " + scaleMode + " | " + alignment);
        tvSummaryLine3.setText("Copies: " + copies + " | Pages: " + pagesSelection + " | " + multiPage + " | " + doubleSided);
    }

    private void showPrintSettingsDialog() {
        String[] items = new String[]{
                "Copies\n" + copies,
                "Pages\n" + pagesSelection,
                "Multi-Page Printing\n" + multiPage,
                "Double-Sided Printing\n" + doubleSided,
                "Size and Layout Options\n" + layoutMode + " | " + pageFill + " | " + scaleMode + " | " + alignment,
                "Paper and Printing Options\n" + paperSize + " | " + printQuality + " | " + colorMode
        };

        new AlertDialog.Builder(this)
                .setTitle("Print Settings")
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            showCopiesDialog();
                            break;
                        case 1:
                            showPagesDialog();
                            break;
                        case 2:
                            showMultiPageDialog();
                            break;
                        case 3:
                            showDoubleSidedDialog();
                            break;
                        case 4:
                            showSizeLayoutMenu();
                            break;
                        case 5:
                            showPaperOptionsMenu();
                            break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showCopiesDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(copies));
        input.setPadding(48, 32, 48, 16);

        new AlertDialog.Builder(this)
                .setTitle("Copies (1 - 99)")
                .setView(input)
                .setPositiveButton("OK", (d, w) -> {
                    try {
                        int val = Integer.parseInt(input.getText().toString().trim());
                        if (val >= 1 && val <= 99) {
                            copies = val;
                            updateSettingsSummary();
                        } else {
                            Toast.makeText(this, "Enter a number between 1 and 99", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception e) {
                        Toast.makeText(this, "Invalid number", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPagesDialog() {
        String[] options = {"All", "Current page", "Custom range (e.g. 1-3, 5)"};
        new AlertDialog.Builder(this)
                .setTitle("Pages")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        pagesSelection = "All";
                        updateSettingsSummary();
                    } else if (which == 1) {
                        pagesSelection = "Page " + (currentPageIndex + 1);
                        updateSettingsSummary();
                    } else {
                        EditText input = new EditText(this);
                        input.setHint("e.g. 1-2, 4");
                        input.setPadding(48, 32, 48, 16);
                        new AlertDialog.Builder(this)
                                .setTitle("Custom Page Range")
                                .setView(input)
                                .setPositiveButton("OK", (d2, w2) -> {
                                    String txt = input.getText().toString().trim();
                                    if (!txt.isEmpty()) {
                                        pagesSelection = txt;
                                        updateSettingsSummary();
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .show();
    }

    private void showMultiPageDialog() {
        String[] options = {"Singly", "2 pages per sheet", "4 pages per sheet", "6 pages per sheet", "9 pages per sheet"};
        new AlertDialog.Builder(this)
                .setTitle("Multi-Page Printing")
                .setItems(options, (d, which) -> {
                    multiPage = options[which];
                    updateSettingsSummary();
                })
                .show();
    }

    private void showDoubleSidedDialog() {
        String[] options = {"One side only", "Two-sided (Long edge)", "Two-sided (Short edge)"};
        new AlertDialog.Builder(this)
                .setTitle("Double-Sided Printing")
                .setItems(options, (d, which) -> {
                    doubleSided = options[which];
                    updateSettingsSummary();
                })
                .show();
    }

    private void showSizeLayoutMenu() {
        String[] options = {
                "Page Mode: " + layoutMode,
                "Fill Mode: " + pageFill,
                "Scaling: " + scaleMode,
                "Alignment: " + alignment
        };
        new AlertDialog.Builder(this)
                .setTitle("Size and Layout Options")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        String[] vals = {"Single", "Fit", "Poster"};
                        pickOption("Page Mode", vals, val -> layoutMode = val);
                    } else if (which == 1) {
                        String[] vals = {"Full page", "With margins", "Borderless"};
                        pickOption("Fill Mode", vals, val -> pageFill = val);
                    } else if (which == 2) {
                        String[] vals = {"Scale to fit", "Actual size", "Fill page"};
                        pickOption("Scaling", vals, val -> scaleMode = val);
                    } else {
                        String[] vals = {"Top middle", "Center", "Top left", "Bottom middle"};
                        pickOption("Alignment", vals, val -> alignment = val);
                    }
                })
                .setNegativeButton("Back", (d, w) -> showPrintSettingsDialog())
                .show();
    }

    private void showPaperOptionsMenu() {
        String[] options = {
                "Paper Size: " + paperSize,
                "Print Quality: " + printQuality,
                "Color Mode: " + colorMode
        };
        new AlertDialog.Builder(this)
                .setTitle("Paper and Printing Options")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        String[] vals = {"A4 210x297mm", "Letter 8.5x11in", "Legal 8.5x14in", "A5 148x210mm", "4x6 Photo"};
                        pickOption("Paper Size", vals, val -> paperSize = val);
                    } else if (which == 1) {
                        String[] vals = {"Draft", "Normal", "High"};
                        pickOption("Print Quality", vals, val -> printQuality = val);
                    } else {
                        String[] vals = {"Color", "Black & White"};
                        pickOption("Color Mode", vals, val -> colorMode = val);
                    }
                })
                .setNegativeButton("Back", (d, w) -> showPrintSettingsDialog())
                .show();
    }

    private interface OnPicked {
        void onPick(String value);
    }

    private void pickOption(String title, String[] values, OnPicked callback) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(values, (d, which) -> {
                    callback.onPick(values[which]);
                    updateSettingsSummary();
                })
                .show();
    }

    private void openPdfPreview() {
        try {
            pdfDescriptor = getContentResolver().openFileDescriptor(fileUri, "r");
            if (pdfDescriptor != null) {
                pdfRenderer = new PdfRenderer(pdfDescriptor);
                if (pdfRenderer.getPageCount() > 0) {
                    showPdfPage(0);
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Preview error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showPdfPage(int index) {
        if (pdfRenderer == null || index < 0 || index >= pdfRenderer.getPageCount()) return;
        currentPageIndex = index;

        PdfRenderer.Page page = pdfRenderer.openPage(index);
        Bitmap bitmap = Bitmap.createBitmap(page.getWidth() * 2, page.getHeight() * 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        page.close();

        ivPreview.setImageBitmap(bitmap);
        tvPageInfo.setText("Page " + (index + 1) + " / " + pdfRenderer.getPageCount());
        btnPrevPage.setEnabled(index > 0);
        btnNextPage.setEnabled(index < pdfRenderer.getPageCount() - 1);
    }

    private void startPrintJob() {
        if (printerHost == null || printerHost.isEmpty()) {
            Toast.makeText(this, "Please select a Wi-Fi printer first!", Toast.LENGTH_SHORT).show();
            return;
        }
        if (fileUri == null) {
            Toast.makeText(this, "No file selected", Toast.LENGTH_SHORT).show();
            return;
        }

        btnPrintNow.setEnabled(false);
        btnPrintNow.setText("Sending to printer...");

        new Thread(() -> {
            try {
                byte[] fileBytes = readBytesFromUri(fileUri);
                String sendMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/pdf";
                IppPrintClient.PrintResult result;
                if (printerHost.startsWith("bt://")) {
                    result = DirectPrintClient.sendViaBluetooth(this, printerHost, fileBytes);
                } else if (printerHost.startsWith("usb://")) {
                    result = DirectPrintClient.sendViaUsb(this, printerHost, fileBytes);
                } else {
                    result = IppPrintClient.sendPrintJob(
                            printerHost, printerPort, fileName, sendMime, fileBytes,
                            copies, doubleSided, paperSize, printQuality, colorMode
                    );
                }
                runOnUiThread(() -> {
                    btnPrintNow.setEnabled(true);
                    btnPrintNow.setText("Print Now");
                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btnPrintNow.setEnabled(true);
                    btnPrintNow.setText("Print Now");
                    Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private byte[] readBytesFromUri(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (in == null) throw new Exception("Unable to open file");
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            return out.toByteArray();
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (pdfRenderer != null) pdfRenderer.close();
            if (pdfDescriptor != null) pdfDescriptor.close();
        } catch (Exception ignored) {}
        super.onDestroy();
    }
}
