package com.ssdeveloper.smartprint;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private TextView tvPrinterStatus;
    private TextView tvSelectedFile;

    private String selectedPrinterName = "";
    private String selectedPrinterHost = "";
    private int selectedPrinterPort = 631;

    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<Intent> printerLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvPrinterStatus = findViewById(R.id.tvPrinterStatus);
        tvSelectedFile = findViewById(R.id.tvSelectedFile);

        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            String name = getFileName(uri);
                            String mime = getContentResolver().getType(uri);
                            tvSelectedFile.setText("File: " + name);

                            Intent preview = new Intent(this, PrintPreviewActivity.class);
                            preview.putExtra(PrintPreviewActivity.EXTRA_FILE_URI, uri.toString());
                            preview.putExtra(PrintPreviewActivity.EXTRA_FILE_NAME, name);
                            preview.putExtra(PrintPreviewActivity.EXTRA_MIME_TYPE, mime);
                            preview.putExtra(PrintPreviewActivity.EXTRA_PRINTER_NAME, selectedPrinterName);
                            preview.putExtra(PrintPreviewActivity.EXTRA_PRINTER_HOST, selectedPrinterHost);
                            preview.putExtra(PrintPreviewActivity.EXTRA_PRINTER_PORT, selectedPrinterPort);
                            startActivity(preview);
                        }
                    }
                }
        );

        printerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        selectedPrinterName = result.getData().getStringExtra(PrinterDiscoveryActivity.EXTRA_PRINTER_NAME);
                        selectedPrinterHost = result.getData().getStringExtra(PrinterDiscoveryActivity.EXTRA_PRINTER_HOST);
                        selectedPrinterPort = result.getData().getIntExtra(PrinterDiscoveryActivity.EXTRA_PRINTER_PORT, 631);
                        tvPrinterStatus.setText(selectedPrinterName + " (" + selectedPrinterHost + ":" + selectedPrinterPort + ")");
                        Toast.makeText(this, "Connected to " + selectedPrinterName, Toast.LENGTH_SHORT).show();
                    }
                }
        );

        findViewById(R.id.cardPhotos).setOnClickListener(v -> openFilePicker("image/*"));
        findViewById(R.id.cardDocuments).setOnClickListener(v -> openFilePicker("application/pdf"));
        findViewById(R.id.cardFindPrinter).setOnClickListener(v ->
                printerLauncher.launch(new Intent(this, PrinterDiscoveryActivity.class))
        );
    }

    private void openFilePicker(String mimeType) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeType);
        filePickerLauncher.launch(intent);
    }

    private String getFileName(Uri uri) {
        String name = "Unknown file";
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    name = cursor.getString(index);
                }
            }
        }
        return name;
    }
}
