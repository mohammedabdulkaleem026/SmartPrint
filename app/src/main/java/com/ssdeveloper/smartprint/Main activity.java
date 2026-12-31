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

    private TextView tvSelectedFile;
    private ActivityResultLauncher<Intent> filePickerLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvSelectedFile = findViewById(R.id.tvSelectedFile);

        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            String name = getFileName(uri);
                            tvSelectedFile.setText("File: " + name);
                            Toast.makeText(this, "Selected: " + name, Toast.LENGTH_SHORT).show();
                        }
                    }
                }
        );

        findViewById(R.id.cardPhotos).setOnClickListener(v -> openFilePicker("image/*"));
        findViewById(R.id.cardDocuments).setOnClickListener(v -> openFilePicker("application/pdf"));
        findViewById(R.id.cardFindPrinter).setOnClickListener(v ->
                Toast.makeText(this, "Wi-Fi Printer Scanner coming in Step 3!", Toast.LENGTH_SHORT).show()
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
