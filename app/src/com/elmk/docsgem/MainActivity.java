package com.elmk.docsgem;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_IMPORT = 101;
    private static final int REQ_CAMERA = 102;

    private boolean darkMode;
    private boolean sortByDate = true;
    private String activeSection = "ALL"; // ALL, RECENT, OFFICIAL, FOLDER
    private String activeFolder = null;

    private LinearLayout rootLayout;
    private LinearLayout filesContainer;
    private File pendingPhotoFile;
    private boolean torchOn = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        darkMode = ThemeHelper.isDark(this);
        buildUi();
        refreshFiles();
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        rootLayout.setBackgroundColor(ThemeHelper.bgColor(darkMode));
        rootLayout.setPadding(24, 28, 24, 24);

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("EL MK Docs Gem");
        title.setTextSize(24f);
        title.setTextColor(ThemeHelper.textColor(darkMode));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(title);

        Button themeBtn = makePillButton(darkMode ? "فاتح" : "غامق");
        themeBtn.setOnClickListener(v -> {
            darkMode = !darkMode;
            ThemeHelper.setDark(this, darkMode);
            buildUi();
            refreshFiles();
        });
        topBar.addView(themeBtn);

        Button sortBtn = makePillButton(sortByDate ? "التاريخ" : "الاسم");
        sortBtn.setOnClickListener(v -> {
            sortByDate = !sortByDate;
            sortBtn.setText(sortByDate ? "التاريخ" : "الاسم");
            refreshFiles();
        });
        topBar.addView(sortBtn);

        rootLayout.addView(topBar);

        // Action Row (Scan, Import, New Folder, Torch)
        HorizontalScrollView actionsScroll = new HorizontalScrollView(this);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, 16, 0, 16);

        Button scanBtn = makeAccentButton("مسح سكانر");
        scanBtn.setOnClickListener(v -> openScannerDialog());
        actions.addView(scanBtn);

        Button importBtn = makePillButton("استيراد PDF");
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("application/pdf");
            startActivityForResult(Intent.createChooser(i, "اختر ملف PDF"), REQ_IMPORT);
        });
        actions.addView(importBtn);

        Button folderBtn = makePillButton("فولدر جديد");
        folderBtn.setOnClickListener(v -> showCreateFolderDialog());
        actions.addView(folderBtn);

        Button torchBtn = makePillButton("كشاف يدوي");
        torchBtn.setOnClickListener(v -> toggleManualTorch(torchBtn));
        actions.addView(torchBtn);

        actionsScroll.addView(actions);
        rootLayout.addView(actionsScroll);

        // Section Cards
        HorizontalScrollView cardsScroll = new HorizontalScrollView(this);
        LinearLayout cardsRow = new LinearLayout(this);
        cardsRow.setOrientation(LinearLayout.HORIZONTAL);

        cardsRow.addView(makeSectionCard("كل الملفات", Color.parseColor("#0D9488"), () -> {
            activeSection = "ALL"; activeFolder = null; refreshFiles();
        }));
        cardsRow.addView(makeSectionCard("الحديث", Color.parseColor("#2563EB"), () -> {
            activeSection = "RECENT"; activeFolder = null; refreshFiles();
        }));
        cardsRow.addView(makeSectionCard("الملفات الرسمية", Color.parseColor("#D97706"), () -> {
            activeSection = "OFFICIAL"; activeFolder = "الملفات الرسمية"; refreshFiles();
        }));

        for (String folder : LibraryStore.getFolders(this)) {
            if (!"الملفات الرسمية".equals(folder)) {
                cardsRow.addView(makeSectionCard("📁 " + folder, Color.parseColor("#7C3AED"), () -> {
                    activeSection = "FOLDER"; activeFolder = folder; refreshFiles();
                }));
            }
        }

        cardsScroll.addView(cardsRow);
        rootLayout.addView(cardsScroll);

        // File List
        ScrollView listScroll = new ScrollView(this);
        listScroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        filesContainer = new LinearLayout(this);
        filesContainer.setOrientation(LinearLayout.VERTICAL);
        filesContainer.setPadding(0, 18, 0, 0);
        listScroll.addView(filesContainer);
        rootLayout.addView(listScroll);

        setContentView(rootLayout);
    }

    private View makeSectionCard(String label, int color, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(28, 26, 28, 26);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(310, 150);
        lp.setMarginEnd(14);
        card.setLayoutParams(lp);
        ThemeHelper.applyCardStyle(card, darkMode, color);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(17f);
        tv.setTextColor(ThemeHelper.textColor(darkMode));
        card.addView(tv);

        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    private void refreshFiles() {
        filesContainer.removeAllViews();
        List<File> files;
        if ("RECENT".equals(activeSection)) {
            files = LibraryStore.listRecentDevicePdfs(this, sortByDate);
        } else if ("OFFICIAL".equals(activeSection)) {
            files = LibraryStore.listAllLibraryFiles(this, "الملفات الرسمية", sortByDate);
        } else if ("FOLDER".equals(activeSection)) {
            files = LibraryStore.listAllLibraryFiles(this, activeFolder, sortByDate);
        } else {
            files = LibraryStore.listAllLibraryFiles(this, null, sortByDate);
        }

        if (files.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("لا توجد ملفات PDF في هذا القسم.");
            empty.setTextColor(ThemeHelper.subTextColor(darkMode));
            empty.setPadding(12, 24, 12, 24);
            filesContainer.addView(empty);
            return;
        }

        for (File f : files) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(20, 18, 20, 18);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 12;
            row.setLayoutParams(lp);
            ThemeHelper.applyCardStyle(row, darkMode, 0);

            TextView name = new TextView(this);
            name.setText(f.getName());
            name.setTextSize(16f);
            name.setTextColor(ThemeHelper.textColor(darkMode));
            row.addView(name);

            String tag = LibraryStore.getTag(this, f);
            TextView meta = new TextView(this);
            meta.setText((tag.isEmpty() ? "" : "[" + tag + "] ") + (f.length() / 1024) + " KB");
            meta.setTextSize(12f);
            meta.setTextColor(ThemeHelper.subTextColor(darkMode));
            row.addView(meta);

            row.setOnClickListener(v -> openReader(f));
            row.setOnLongClickListener(v -> {
                showFileActionsDialog(f);
                return true;
            });
            filesContainer.addView(row);
        }
    }

    private void openReader(File file) {
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_FILE_PATH, file.getAbsolutePath());
        startActivity(i);
    }

    private void showFileActionsDialog(final File f) {
        String[] opts = {"فتح", "إعادة تسمية", "نقل", "نسخ", "وسم (Tag)", "حذف"};
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setItems(opts, (d, which) -> {
                    if (which == 0) openReader(f);
                    else if (which == 1) promptRename(f);
                    else if (which == 2) promptMoveOrCopy(f, true);
                    else if (which == 3) promptMoveOrCopy(f, false);
                    else if (which == 4) promptTag(f);
                    else if (which == 5) {
                        if (f.delete()) refreshFiles();
                    }
                })
                .show();
    }

    private void promptRename(final File f) {
        final EditText input = new EditText(this);
        input.setText(f.getName());
        new AlertDialog.Builder(this)
                .setTitle("إعادة تسمية")
                .setView(input)
                .setPositiveButton("حفظ", (d, w) -> {
                    if (LibraryStore.renameFile(f, input.getText().toString())) refreshFiles();
                })
                .show();
    }

    private void promptMoveOrCopy(final File f, final boolean move) {
        final List<String> folders = LibraryStore.getFolders(this);
        String[] arr = folders.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(move ? "نقل إلى فولدر" : "نسخ إلى فولدر")
                .setItems(arr, (d, which) -> {
                    File dst = new File(new File(LibraryStore.getRootDir(this), arr[which]), f.getName());
                    boolean ok = move ? LibraryStore.moveFile(f, dst) : LibraryStore.copyFile(f, dst);
                    if (ok) refreshFiles();
                })
                .show();
    }

    private void promptTag(final File f) {
        final EditText input = new EditText(this);
        input.setText(LibraryStore.getTag(this, f));
        new AlertDialog.Builder(this)
                .setTitle("تعيين وسم")
                .setView(input)
                .setPositiveButton("حفظ", (d, w) -> {
                    LibraryStore.setTag(this, f, input.getText().toString());
                    refreshFiles();
                })
                .show();
    }

    private void showCreateFolderDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("إنشاء فولدر")
                .setView(input)
                .setPositiveButton("إنشاء", (d, w) -> {
                    if (LibraryStore.createFolder(this, input.getText().toString())) {
                        buildUi();
                        refreshFiles();
                    }
                })
                .show();
    }

    private void openScannerDialog() {
        ScannerProcessor.ScanMode[] modes = ScannerProcessor.ScanMode.values();
        String[] labels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) labels[i] = modes[i].labelAr;
        new AlertDialog.Builder(this)
                .setTitle("اختر وضع المسح")
                .setItems(labels, (d, which) -> launchCameraCapture())
                .show();
    }

    private void launchCameraCapture() {
        File dir = new File(getExternalFilesDir("Scans"), "");
        if (!dir.exists()) dir.mkdirs();
        pendingPhotoFile = new File(dir, "scan_" + System.currentTimeMillis() + ".jpg");
        Uri uri = SimpleFileProvider.uriFor(this, pendingPhotoFile);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent, REQ_CAMERA);
    }

    private void toggleManualTorch(Button btn) {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            String[] ids = cm.getCameraIdList();
            if (ids.length > 0) {
                torchOn = !torchOn;
                cm.setTorchMode(ids[0], torchOn);
                btn.setText(torchOn ? "الكشاف: يعمل" : "كشاف يدوي");
            }
        } catch (Exception e) {
            Toast.makeText(this, "تعذر التحكم في الكشاف", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK) return;

        if (requestCode == REQ_IMPORT && data != null && data.getData() != null) {
            File imported = LibraryStore.importUriToLibrary(this, data.getData(), activeFolder, "imported_" + System.currentTimeMillis() + ".pdf");
            if (imported != null) {
                refreshFiles();
                openReader(imported);
            }
        } else if (requestCode == REQ_CAMERA && pendingPhotoFile != null && pendingPhotoFile.exists()) {
            Bitmap raw = BitmapFactory.decodeFile(pendingPhotoFile.getAbsolutePath());
            if (raw != null) {
                Bitmap enhanced = ScannerProcessor.cropAndEnhance(
                        raw, ScannerProcessor.ScanMode.DOCUMENT, ScannerProcessor.FilterMode.WHITE_DOC,
                        true, true, false, false, false);
                List<Bitmap> pages = new ArrayList<>();
                pages.add(enhanced);
                File outPdf = new File(LibraryStore.getRootDir(this), "scan_" + System.currentTimeMillis() + ".pdf");
                if (PdfOps.writeBitmapsToPdf(pages, outPdf, 88, null, false) != null) {
                    refreshFiles();
                    openReader(outPdf);
                }
            }
        }
    }

    private Button makePillButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(ThemeHelper.textColor(darkMode));
        ThemeHelper.applyCardStyle(b, darkMode, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeAccentButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(ThemeHelper.accentColor());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(10);
        b.setLayoutParams(lp);
        return b;
    }
}
