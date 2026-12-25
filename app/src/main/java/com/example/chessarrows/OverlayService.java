package com.example.chessarrows;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

public class OverlayService extends Service {

    private static final String PREFS = "chess_arrows_prefs";
    private static final String KEY_CAL_L = "cal_l";
    private static final String KEY_CAL_T = "cal_t";
    private static final String KEY_CAL_R = "cal_r";
    private static final String KEY_CAL_B = "cal_b";
    private static final String KEY_SNAP = "snap_enabled";

    private WindowManager wm;
    private DrawingView drawingView;
    private View canvasContainer;
    private ImageView floatingButton;
    private WindowManager.LayoutParams canvasParams;
    private WindowManager.LayoutParams buttonParams;
    private boolean isDrawingMode = false;

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(1, createNotification());
        createCanvas();
        createFloatingButton();
        loadCalibration();
    }

    private Notification createNotification() {
        String channelId = "chess_arrows_channel";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    channelId, "Chess Arrows", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        Intent stopIntent = new Intent(this, OverlayService.class);
        stopIntent.setAction("STOP");
        PendingIntent stopPi = PendingIntent.getService(this, 0, stopIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);
        return b
                .setContentTitle("Chess Arrows")
                .setContentText("Нажмите на карандаш, чтобы рисовать")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopPi)
                .setOngoing(true)
                .build();
    }

    private int overlayType() {
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void createCanvas() {
        canvasContainer = LayoutInflater.from(this).inflate(R.layout.overlay_canvas, null);
        drawingView = canvasContainer.findViewById(R.id.drawing_view);

        canvasContainer.findViewById(R.id.tool_arrow)
                .setOnClickListener(v -> drawingView.setMode(DrawingView.MODE_ARROW));
        canvasContainer.findViewById(R.id.tool_highlight)
                .setOnClickListener(v -> drawingView.setMode(DrawingView.MODE_HIGHLIGHT));
        canvasContainer.findViewById(R.id.tool_freehand)
                .setOnClickListener(v -> drawingView.setMode(DrawingView.MODE_FREEHAND));
        canvasContainer.findViewById(R.id.tool_erase)
                .setOnClickListener(v -> drawingView.setMode(DrawingView.MODE_ERASE));
        canvasContainer.findViewById(R.id.tool_undo)
                .setOnClickListener(v -> drawingView.undo());
        canvasContainer.findViewById(R.id.tool_clear)
                .setOnClickListener(v -> drawingView.clear());

        canvasContainer.findViewById(R.id.color_red)
                .setOnClickListener(v -> drawingView.setColor(Color.parseColor("#FF0000")));
        canvasContainer.findViewById(R.id.color_green)
                .setOnClickListener(v -> drawingView.setColor(Color.parseColor("#00AA00")));
        canvasContainer.findViewById(R.id.color_blue)
                .setOnClickListener(v -> drawingView.setColor(Color.parseColor("#0066FF")));
        canvasContainer.findViewById(R.id.color_yellow)
                .setOnClickListener(v -> drawingView.setColor(Color.parseColor("#FFCC00")));

        canvasContainer.findViewById(R.id.tool_snap).setOnClickListener(v -> {
            if (!drawingView.isCalibrated()) {
                Toast.makeText(this, "Сначала откалибруйте сетку", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean newState = !drawingView.isSnapEnabled();
            drawingView.setSnapEnabled(newState);
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_SNAP, newState).apply();
            updateSnapButton();
        });

        canvasContainer.findViewById(R.id.tool_calibrate).setOnClickListener(v -> {
            drawingView.startCalibration();
        });

        drawingView.setCalibrationListener(new DrawingView.CalibrationListener() {
            @Override public void onCalibrationStarted() {
                updateStatus("Тапните верхний левый угол доски");
            }
            @Override public void onCalibrationStep(int step) {
                if (step == 1) updateStatus("Тапните нижний правый угол доски");
            }
            @Override public void onCalibrationComplete(float l, float t, float r, float b) {
                saveCalibration(l, t, r, b);
                drawingView.setSnapEnabled(true);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putBoolean(KEY_SNAP, true).apply();
                updateSnapButton();
                updateStatus("Сетка откалибрована — стрелки привязаны к клеткам");
            }
        });

        canvasParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        canvasParams.gravity = Gravity.TOP | Gravity.START;
        wm.addView(canvasContainer, canvasParams);
    }

    private void createFloatingButton() {
        floatingButton = new ImageView(this);
        floatingButton.setImageResource(android.R.drawable.ic_menu_edit);
        floatingButton.setBackgroundColor(Color.parseColor("#2196F3"));
        floatingButton.setColorFilter(Color.WHITE);
        floatingButton.setPadding(20, 20, 20, 20);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int btnSize = (int) (64 * dm.density);

        buttonParams = new WindowManager.LayoutParams(
                btnSize, btnSize, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        buttonParams.gravity = Gravity.TOP | Gravity.START;
        buttonParams.x = 20;
        buttonParams.y = (int) (240 * dm.density);

        floatingButton.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            int startParamX, startParamY;
            boolean moved;
            final float threshold = 8 * dm.density;

            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getRawX(); startY = event.getRawY();
                        startParamX = buttonParams.x; startParamY = buttonParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - startX;
                        float dy = event.getRawY() - startY;
                        if (Math.abs(dx) > threshold || Math.abs(dy) > threshold) moved = true;
                        buttonParams.x = startParamX + (int) dx;
                        buttonParams.y = startParamY + (int) dy;
                        wm.updateViewLayout(floatingButton, buttonParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) toggleDrawingMode();
                        return true;
                }
                return false;
            }
        });
        wm.addView(floatingButton, buttonParams);
    }

    private void toggleDrawingMode() {
        isDrawingMode = !isDrawingMode;
        if (isDrawingMode) {
            canvasParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            floatingButton.setBackgroundColor(Color.parseColor("#F44336"));
            floatingButton.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        } else {
            canvasParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            floatingButton.setBackgroundColor(Color.parseColor("#2196F3"));
            floatingButton.setImageResource(android.R.drawable.ic_menu_edit);
            drawingView.cancelCalibration();
        }
        wm.updateViewLayout(canvasContainer, canvasParams);
    }

    private void loadCalibration() {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        float l = sp.getFloat(KEY_CAL_L, -1f);
        if (l >= 0) {
            float t = sp.getFloat(KEY_CAL_T, 0f);
            float r = sp.getFloat(KEY_CAL_R, 0f);
            float b = sp.getFloat(KEY_CAL_B, 0f);
            drawingView.setCalibrationFromFractions(l, t, r, b);
            boolean snap = sp.getBoolean(KEY_SNAP, false);
            if (snap) drawingView.setSnapEnabled(true);
            updateStatus(snap ? "Сетка готова (Snap ON)" : "Сетка готова (Snap OFF)");
        } else {
            updateStatus("Сетка не откалибрована");
        }
        updateSnapButton();
    }

    private void saveCalibration(float l, float t, float r, float b) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putFloat(KEY_CAL_L, l)
                .putFloat(KEY_CAL_T, t)
                .putFloat(KEY_CAL_R, r)
                .putFloat(KEY_CAL_B, b)
                .apply();
    }

    private void updateSnapButton() {
        Button b = canvasContainer.findViewById(R.id.tool_snap);
        boolean cal = drawingView.isCalibrated();
        boolean on = drawingView.isSnapEnabled();
        if (!cal) {
            b.setText("Сетка: —");
            b.setBackgroundColor(Color.parseColor("#333333"));
            b.setTextColor(Color.parseColor("#AAAAAA"));
        } else if (on) {
            b.setText("Сетка: ON");
            b.setBackgroundColor(Color.parseColor("#00AA00"));
            b.setTextColor(Color.WHITE);
        } else {
            b.setText("Сетка: OFF");
            b.setBackgroundColor(Color.parseColor("#444444"));
            b.setTextColor(Color.WHITE);
        }
    }

    private void updateStatus(String text) {
        TextView tv = canvasContainer.findViewById(R.id.status_text);
        if (tv != null) tv.setText(text);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            if (canvasContainer != null) wm.removeView(canvasContainer);
            if (floatingButton != null) wm.removeView(floatingButton);
        } catch (Exception ignored) {}
    }
}
