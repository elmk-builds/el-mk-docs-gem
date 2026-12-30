package com.elmk.docsgem;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Camera2Activity extends Activity implements SensorEventListener {
    public static final String EXTRA_OUTPUT_PDF = "output_pdf";
    private static final int REQ_CAMERA_PERM = 201;

    private TextureView textureView;
    private BorderOverlayView borderOverlay;
    private TextView sessionCounter;
    private Button torchBtn;

    private CameraManager cameraManager;
    private String activeCameraId;
    private int activeLensFacing = CameraCharacteristics.LENS_FACING_BACK;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private CaptureRequest.Builder previewBuilder;
    private ImageReader imageReader;
    private Size previewSize = new Size(1280, 720);

    private HandlerThread bgThread;
    private Handler bgHandler;

    private boolean torchEnabled = false;
    private final List<File> capturedJpegs = new ArrayList<>();

    private SensorManager sensorManager;
    private Sensor accelSensor;
    private float lastAccelMag = 9.8f;
    private float shakeDelta = 0f;

    private ScannerProcessor.ScanMode scanMode = ScannerProcessor.ScanMode.DOCUMENT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String modeName = getIntent().getStringExtra("scan_mode");
        if (modeName != null) {
            try {
                scanMode = ScannerProcessor.ScanMode.valueOf(modeName);
            } catch (Exception ignored) {}
        }

        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Color.BLACK);

        textureView = new TextureView(this);
        root.addView(textureView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        borderOverlay = new BorderOverlayView(this);
        root.addView(borderOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top controls: Manual Torch + Switch Lens + Counter
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(16, 20, 16, 12);
        topBar.setBackgroundColor(Color.argb(140, 0, 0, 0));

        torchBtn = new Button(this);
        torchBtn.setText("الكشاف: إيقاف");
        torchBtn.setOnClickListener(v -> toggleManualTorch());
        topBar.addView(torchBtn);

        Button switchCamBtn = new Button(this);
        switchCamBtn.setText("تبديل الكاميرا");
        switchCamBtn.setOnClickListener(v -> switchCameraLens());
        topBar.addView(switchCamBtn);

        sessionCounter = new TextView(this);
        sessionCounter.setText("الصور: 0");
        sessionCounter.setTextColor(Color.WHITE);
        sessionCounter.setPadding(24, 0, 24, 0);
        topBar.addView(sessionCounter);

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        root.addView(topBar, topLp);

        // Bottom controls: Capture + Finish Session
        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(20, 18, 20, 28);
        bottomBar.setBackgroundColor(Color.argb(165, 0, 0, 0));

        Button captureBtn = new Button(this);
        captureBtn.setText("التقاط صفحة");
        captureBtn.setOnClickListener(v -> captureStillPhoto());
        bottomBar.addView(captureBtn);

        Button finishBtn = new Button(this);
        finishBtn.setText("حفظ PDF");
        finishBtn.setOnClickListener(v -> finishAndBuildPdf());
        bottomBar.addView(finishBtn);

        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.gravity = Gravity.BOTTOM;
        root.addView(bottomBar, botLp);

        setContentView(root);

        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                checkPermissionAndOpen();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {}

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                closeCamera();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {
                Bitmap frame = textureView.getBitmap(160, 90);
                if (frame != null) {
                    PointF[] corners = detectLiveDocumentCorners(frame, textureView.getWidth(), textureView.getHeight());
                    borderOverlay.setCorners(corners);
                    frame.recycle();
                }
            }
        });
    }

    private void checkPermissionAndOpen() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
            return;
        }
        startBackgroundThread();
        openCamera();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERM && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startBackgroundThread();
            openCamera();
        } else {
            Toast.makeText(this, "يلزم إذن الكاميرا", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void startBackgroundThread() {
        if (bgThread != null) return;
        bgThread = new HandlerThread("Camera2Bg");
        bgThread.start();
        bgHandler = new Handler(bgThread.getLooper());
    }

    private void stopBackgroundThread() {
        if (bgThread == null) return;
        bgThread.quitSafely();
        try {
            bgThread.join();
            bgThread = null;
            bgHandler = null;
        } catch (InterruptedException ignored) {}
    }

    private void openCamera() {
        try {
            activeCameraId = findCameraIdForFacing(activeLensFacing);
            if (activeCameraId == null) return;

            CameraCharacteristics chars = cameraManager.getCameraCharacteristics(activeCameraId);
            StreamConfigurationMap map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] jpegSizes = map != null ? map.getOutputSizes(ImageFormat.JPEG) : null;
            Size captureSize = (jpegSizes != null && jpegSizes.length > 0) ? jpegSizes[0] : new Size(1600, 1200);

            imageReader = ImageReader.newInstance(captureSize.getWidth(), captureSize.getHeight(), ImageFormat.JPEG, 2);
            imageReader.setOnImageAvailableListener(reader -> {
                Image img = reader.acquireLatestImage();
                if (img == null) return;
                try {
                    ByteBuffer buf = img.getPlanes()[0].getBuffer();
                    byte[] bytes = new byte[buf.remaining()];
                    buf.get(bytes);
                    File out = new File(getExternalFilesDir("Scans"), "cap_" + System.currentTimeMillis() + ".jpg");
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(bytes);
                    }
                    capturedJpegs.add(out);
                    runOnUiThread(() -> sessionCounter.setText("الصور: " + capturedJpegs.size()));
                } catch (Exception ignored) {
                } finally {
                    img.close();
                }
            }, bgHandler);

            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
            cameraManager.openCamera(activeCameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice device) {
                    cameraDevice = device;
                    createPreviewSession();
                }

                @Override
                public void onDisconnected(CameraDevice device) {
                    device.close();
                    cameraDevice = null;
                }

                @Override
                public void onError(CameraDevice device, int error) {
                    device.close();
                    cameraDevice = null;
                }
            }, bgHandler);
        } catch (CameraAccessException e) {
            Toast.makeText(this, "تعذر فتح الكاميرا", Toast.LENGTH_SHORT).show();
        }
    }

    private String findCameraIdForFacing(int facing) throws CameraAccessException {
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics c = cameraManager.getCameraCharacteristics(id);
            Integer lens = c.get(CameraCharacteristics.LENS_FACING);
            if (lens != null && lens == facing) return id;
        }
        String[] ids = cameraManager.getCameraIdList();
        return ids.length > 0 ? ids[0] : null;
    }

    private void createPreviewSession() {
        try {
            SurfaceTexture texture = textureView.getSurfaceTexture();
            if (texture == null || cameraDevice == null) return;
            texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            Surface previewSurface = new Surface(texture);

            previewBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            previewBuilder.addTarget(previewSurface);
            // Explicitly disable auto flash; manual torch is controlled by user only
            previewBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            previewBuilder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);

            cameraDevice.createCaptureSession(Arrays.asList(previewSurface, imageReader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            captureSession = session;
                            updateRepeatingRequest();
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {}
                    }, bgHandler);
        } catch (CameraAccessException ignored) {}
    }

    private void updateRepeatingRequest() {
        if (captureSession == null || previewBuilder == null) return;
        try {
            previewBuilder.set(CaptureRequest.FLASH_MODE,
                    torchEnabled ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            captureSession.setRepeatingRequest(previewBuilder.build(), null, bgHandler);
        } catch (CameraAccessException ignored) {}
    }

    private void toggleManualTorch() {
        torchEnabled = !torchEnabled;
        torchBtn.setText(torchEnabled ? "الكشاف: يعمل" : "الكشاف: إيقاف");
        try {
            if (activeCameraId != null) {
                cameraManager.setTorchMode(activeCameraId, torchEnabled);
            }
        } catch (Exception ignored) {}
        updateRepeatingRequest();
    }

    private void switchCameraLens() {
        torchEnabled = false;
        torchBtn.setText("الكشاف: إيقاف");
        activeLensFacing = (activeLensFacing == CameraCharacteristics.LENS_FACING_BACK)
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        closeCamera();
        openCamera();
    }

    private void captureStillPhoto() {
        if (shakeDelta > 3.2f) {
            Toast.makeText(this, getString(R.string.shake_warning), Toast.LENGTH_SHORT).show();
            return;
        }
        if (cameraDevice == null || captureSession == null || imageReader == null) return;
        try {
            CaptureRequest.Builder stillBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            stillBuilder.addTarget(imageReader.getSurface());
            stillBuilder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            stillBuilder.set(CaptureRequest.FLASH_MODE,
                    torchEnabled ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            captureSession.capture(stillBuilder.build(), null, bgHandler);
        } catch (CameraAccessException ignored) {}
    }

    private void finishAndBuildPdf() {
        if (capturedJpegs.isEmpty()) {
            Toast.makeText(this, "لم يتم التقاط أي صفحة", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Bitmap> pages = new ArrayList<>();
        for (File f : capturedJpegs) {
            Bitmap raw = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (raw != null) {
                Bitmap enh = ScannerProcessor.cropAndEnhance(
                        raw, scanMode, ScannerProcessor.FilterMode.WHITE_DOC,
                        true, true, false, false, false);
                pages.add(enh);
            }
        }
        File outPdf = new File(LibraryStore.getRootDir(this), "scan_" + System.currentTimeMillis() + ".pdf");
        if (PdfOps.writeBitmapsToPdf(pages, outPdf, 88, null, false) != null) {
            Intent res = new Intent();
            res.putExtra(EXTRA_OUTPUT_PDF, outPdf.getAbsolutePath());
            setResult(RESULT_OK, res);
            finish();
        }
    }

    private PointF[] detectLiveDocumentCorners(Bitmap frame, int viewW, int viewH) {
        int w = frame.getWidth(), h = frame.getHeight();
        int minX = w, maxX = 0, minY = h, maxY = 0;
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                int p = frame.getPixel(x, y);
                int lum = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3;
                if (lum > 140) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX <= minX || maxY <= minY) {
            float px = viewW * 0.08f, py = viewH * 0.12f;
            return new PointF[]{
                    new PointF(px, py), new PointF(viewW - px, py),
                    new PointF(viewW - px, viewH - py), new PointF(px, viewH - py)
            };
        }
        float sx = (float) viewW / w;
        float sy = (float) viewH / h;
        return new PointF[]{
                new PointF(minX * sx, minY * sy),
                new PointF(maxX * sx, minY * sy),
                new PointF(maxX * sx, maxY * sy),
                new PointF(minX * sx, maxY * sy)
        };
    }

    private void closeCamera() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensorManager != null && accelSensor != null) {
            sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        closeCamera();
        stopBackgroundThread();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1], z = event.values[2];
        float mag = (float) Math.sqrt(x * x + y * y + z * z);
        shakeDelta = Math.abs(mag - lastAccelMag);
        lastAccelMag = mag;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private static class BorderOverlayView extends View {
        private PointF[] corners;
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        BorderOverlayView(Context ctx) {
            super(ctx);
            linePaint.setColor(Color.parseColor("#10B981"));
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(6f);

            cornerPaint.setColor(Color.parseColor("#FACC15"));
            cornerPaint.setStyle(Paint.Style.FILL);
        }

        void setCorners(PointF[] c) {
            this.corners = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (corners == null || corners.length != 4) return;
            Path path = new Path();
            path.moveTo(corners[0].x, corners[0].y);
            path.lineTo(corners[1].x, corners[1].y);
            path.lineTo(corners[2].x, corners[2].y);
            path.lineTo(corners[3].x, corners[3].y);
            path.close();
            canvas.drawPath(path, linePaint);
            for (PointF pt : corners) {
                canvas.drawCircle(pt.x, pt.y, 12f, cornerPaint);
            }
        }
    }
}
