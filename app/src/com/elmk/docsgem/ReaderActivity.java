package com.elmk.docsgem;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

public class ReaderActivity extends Activity {
    public static final String EXTRA_FILE_PATH = "file_path";

    private File currentFile;
    private DocumentCanvasView canvasView;
    private boolean darkMode;
    private boolean scientificCalc = false;
    private LinearLayout calcBox;
    private TextView calcDisplay;
    private StringBuilder calcExpr = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        darkMode = ThemeHelper.isDark(this);

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null) {
            finish();
            return;
        }
        currentFile = new File(path);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(ThemeHelper.bgColor(darkMode));

        canvasView = new DocumentCanvasView(this);
        root.addView(canvasView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(Color.argb(225, 24, 24, 27));
        topBar.setPadding(16, 12, 16, 12);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(currentFile.getName());
        title.setTextColor(Color.WHITE);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(title);

        Button twoPageBtn = miniBtn("صفحتين");
        twoPageBtn.setOnClickListener(v -> canvasView.setTwoPageLandscape(true));
        topBar.addView(twoPageBtn);

        Button fitBtn = miniBtn("ملء العرض");
        fitBtn.setOnClickListener(v -> canvasView.fitWidth());
        topBar.addView(fitBtn);

        Button exportBtn = miniBtn("تصدير");
        exportBtn.setOnClickListener(v -> showExportDialog());
        topBar.addView(exportBtn);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        root.addView(topBar, topLp);

        // Floating Calculator
        calcBox = buildCalculator();
        calcBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams calcLp = new FrameLayout.LayoutParams(520, ViewGroup.LayoutParams.WRAP_CONTENT);
        calcLp.gravity = Gravity.TOP | Gravity.START;
        calcLp.topMargin = 140;
        calcLp.leftMargin = 24;
        root.addView(calcBox, calcLp);

        // 3-Row Bottom Toolbar
        LinearLayout bottomBar = buildBottomToolbar();
        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.gravity = Gravity.BOTTOM;
        root.addView(bottomBar, botLp);

        setContentView(root);

        List<Bitmap> pages = PdfOps.renderAllPages(currentFile, 1600);
        canvasView.setPages(pages);
        canvasView.setCurrentPage(LibraryStore.getLastPage(this, currentFile.getAbsolutePath()));
    }

    private LinearLayout buildBottomToolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(ThemeHelper.surfaceColor(darkMode));
        bar.setPadding(10, 8, 10, 10);

        // Row 1: Tools
        HorizontalScrollView r1Scroll = new HorizontalScrollView(this);
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(toolBtn("تصفح", () -> canvasView.setTool(DocumentCanvasView.Tool.PAN)));
        r1.addView(toolBtn("قلم", () -> canvasView.setTool(DocumentCanvasView.Tool.PEN)));
        r1.addView(toolBtn("تمييز", () -> canvasView.setTool(DocumentCanvasView.Tool.HIGHLIGHTER)));
        r1.addView(toolBtn("خط عربي", () -> canvasView.setTool(DocumentCanvasView.Tool.CALLIGRAPHY)));
        r1.addView(toolBtn("ممحاة", () -> canvasView.setTool(DocumentCanvasView.Tool.ERASER)));
        r1.addView(toolBtn("ليزر", () -> canvasView.setTool(DocumentCanvasView.Tool.LASER)));
        r1.addView(toolBtn("تراجع", () -> canvasView.undoAnnotation()));
        r1.addView(toolBtn("السبورة", () -> canvasView.setWhiteboardOpen(!canvasView.isWhiteboardOpen())));
        r1.addView(toolBtn("المزيد", this::showMoreToolsDialog));
        r1Scroll.addView(r1);
        bar.addView(r1Scroll);

        // Row 2: Sizes
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setGravity(Gravity.CENTER);
        r2.addView(toolBtn("رفيع", () -> canvasView.setStrokeWidth(3f)));
        r2.addView(toolBtn("متوسط", () -> canvasView.setStrokeWidth(7f)));
        r2.addView(toolBtn("سميك", () -> canvasView.setStrokeWidth(14f)));
        bar.addView(r2);

        // Row 3: Colors
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.setGravity(Gravity.CENTER);
        int[] palette = {Color.BLACK, Color.RED, Color.BLUE, Color.parseColor("#0D9488"), Color.parseColor("#D97706")};
        String[] labels = {"أسود", "أحمر", "أزرق", "أخضر", "برتقالي"};
        for (int i = 0; i < palette.length; i++) {
            final int c = palette[i];
            r3.addView(toolBtn(labels[i], () -> canvasView.setColor(c)));
        }
        bar.addView(r3);

        return bar;
    }

    private LinearLayout buildCalculator() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.parseColor("#1E293B"));
        box.setPadding(16, 16, 16, 16);

        calcDisplay = new TextView(this);
        calcDisplay.setText("0");
        calcDisplay.setTextColor(Color.WHITE);
        calcDisplay.setTextSize(20f);
        calcDisplay.setGravity(Gravity.END);
        box.addView(calcDisplay);

        String[] keys = {"7", "8", "9", "+", "4", "5", "6", "-", "1", "2", "3", "*", "C", "0", "=", "/"};
        LinearLayout row = null;
        for (int i = 0; i < keys.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                box.addView(row);
            }
            final String k = keys[i];
            Button b = miniBtn(k);
            b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            b.setOnClickListener(v -> onCalcKey(k));
            b.setOnLongClickListener(v -> {
                scientificCalc = !scientificCalc;
                Toast.makeText(this, scientificCalc ? "الوضع العلمي" : "الوضع العادي", Toast.LENGTH_SHORT).show();
                return true;
            });
            row.addView(b);
        }
        return box;
    }

    private void onCalcKey(String k) {
        if ("C".equals(k)) {
            calcExpr.setLength(0);
            calcDisplay.setText("0");
        } else if ("=".equals(k)) {
            try {
                double val = evalSimple(calcExpr.toString());
                if (scientificCalc) val = Math.sqrt(Math.abs(val));
                calcDisplay.setText(String.valueOf(val));
            } catch (Exception e) {
                calcDisplay.setText("خطأ");
            }
        } else {
            calcExpr.append(k);
            calcDisplay.setText(calcExpr.toString());
        }
    }

    private double evalSimple(String expr) {
        String[] tokens = expr.split("(?=[+\\-*/])|(?<=[+\\-*/])");
        if (tokens.length == 0) return 0;
        double acc = Double.parseDouble(tokens[0]);
        for (int i = 1; i + 1 < tokens.length; i += 2) {
            String op = tokens[i];
            double v = Double.parseDouble(tokens[i + 1]);
            if ("+".equals(op)) acc += v;
            else if ("-".equals(op)) acc -= v;
            else if ("*".equals(op)) acc *= v;
            else if ("/".equals(op) && v != 0) acc /= v;
        }
        return acc;
    }

    private void showMoreToolsDialog() {
        String[] opts = {
                "إضافة صفحة", "حذف الصفحة", "تدوير الصفحة",
                "مسح السبورة فقط", "شبكة الإحداثيات", "الحاسبة المتحركة",
                "توقيع", "OCR / تحويل Office (غير متاح)"
        };
        new AlertDialog.Builder(this)
                .setTitle("المزيد")
                .setItems(opts, (d, which) -> {
                    switch (which) {
                        case 0: canvasView.addBlankPage(); break;
                        case 1: canvasView.deleteCurrentPage(); break;
                        case 2: canvasView.rotateCurrentPage(); break;
                        case 3: canvasView.clearWhiteboard(); break;
                        case 4: canvasView.setCoordinateGrid(true); break;
                        case 5: calcBox.setVisibility(calcBox.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); break;
                        case 6: canvasView.setTool(DocumentCanvasView.Tool.SIGNATURE); break;
                        case 7: Toast.makeText(this, getString(R.string.ocr_unsupported), Toast.LENGTH_LONG).show(); break;
                    }
                })
                .show();
    }

    private void showExportDialog() {
        String[] opts = {
                "تصدير PDF بالتعليقات",
                "تصدير صفحتين على ورقة أفقية",
                "تصدير الصفحة PNG",
                "تقسيم الملف إلى صفحات",
                "مشاركة الملف"
        };
        new AlertDialog.Builder(this)
                .setTitle("تصدير وإدارة")
                .setItems(opts, (d, which) -> {
                    if (which == 0 || which == 1) {
                        List<Bitmap> rendered = canvasView.renderAllPagesWithAnnotations();
                        File out = new File(LibraryStore.getRootDir(this), "export_" + System.currentTimeMillis() + ".pdf");
                        if (PdfOps.writeBitmapsToPdf(rendered, out, 85, null, which == 1) != null) {
                            Toast.makeText(this, "تم التصدير: " + out.getName(), Toast.LENGTH_SHORT).show();
                        }
                    } else if (which == 2) {
                        Bitmap b = canvasView.renderCurrentPageWithAnnotations();
                        File out = PdfOps.exportPagePng(this, b, "page_" + (canvasView.getCurrentPage() + 1));
                        if (out != null) Toast.makeText(this, "تم حفظ PNG", Toast.LENGTH_SHORT).show();
                    } else if (which == 3) {
                        PdfOps.splitPdf(this, currentFile, "split");
                        Toast.makeText(this, "تم تقسيم الملف", Toast.LENGTH_SHORT).show();
                    } else if (which == 4) {
                        Uri uri = SimpleFileProvider.uriFor(this, currentFile);
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("application/pdf");
                        share.putExtra(Intent.EXTRA_STREAM, uri);
                        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(share, "مشاركة"));
                    }
                })
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (currentFile != null && canvasView != null) {
            LibraryStore.saveLastPage(this, currentFile.getAbsolutePath(), canvasView.getCurrentPage());
        }
    }

    private Button toolBtn(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12f);
        b.setTextColor(ThemeHelper.textColor(darkMode));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private Button miniBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12f);
        return b;
    }
}
