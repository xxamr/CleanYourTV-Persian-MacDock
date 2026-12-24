package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Small vector-like weather illustration that does not depend on the device emoji font. */
final class WeatherIconView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int code;
    private final boolean day;

    WeatherIconView(Context context, int code, boolean day) {
        super(context);
        this.code = code;
        this.day = day;
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth(), getHeight()) / 64f;
        canvas.save();
        canvas.translate((getWidth() - 64 * scale) / 2f, (getHeight() - 64 * scale) / 2f);
        canvas.scale(scale, scale);
        boolean clear = code == 0;
        boolean partly = code >= 1 && code <= 2;
        boolean overcast = code == 3;
        boolean fog = code == 45 || code == 48;
        boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
        boolean thunder = code >= 95 && code <= 99;
        boolean rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82);
        if (clear || partly) sunOrMoon(canvas, clear ? 32 : 43, clear ? 30 : 19, day);
        if (partly || overcast || fog || snow || thunder || rain) cloud(canvas);
        if (rain || thunder) {
            paint.setColor(0xFF74C9FF); paint.setStrokeWidth(3.5f); paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(20, 49, 17, 56, paint); canvas.drawLine(33, 49, 30, 56, paint);
            canvas.drawLine(46, 49, 43, 56, paint);
        }
        if (snow) {
            paint.setColor(Color.WHITE); paint.setStrokeWidth(2.5f); paint.setStrokeCap(Paint.Cap.ROUND);
            for (int x : new int[]{20, 32, 44}) { canvas.drawLine(x, 48, x, 57, paint); canvas.drawLine(x - 4, 52, x + 4, 52, paint); }
        }
        if (fog) {
            paint.setColor(0xFFDCEBFF); paint.setStrokeWidth(2.5f); paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(14, 51, 50, 51, paint); canvas.drawLine(19, 57, 45, 57, paint);
        }
        if (thunder) {
            paint.setColor(0xFFFFD450); paint.setStyle(Paint.Style.FILL);
            Path bolt = new Path(); bolt.moveTo(35, 41); bolt.lineTo(28, 53); bolt.lineTo(34, 53);
            bolt.lineTo(30, 62); bolt.lineTo(42, 48); bolt.lineTo(36, 48); bolt.close(); canvas.drawPath(bolt, paint);
        }
        if (!(clear || partly || overcast || fog || snow || thunder || rain)) {
            paint.setColor(0xFFDCEBFF); paint.setTextSize(42); paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("؟", 32, 46, paint);
        }
        canvas.restore();
    }

    private void sunOrMoon(Canvas c, int x, int y, boolean isDay) {
        paint.setStyle(Paint.Style.FILL);
        if (!isDay) {
            paint.setColor(0xFFFFECB1);
            Path moon = new Path();
            moon.moveTo(x + 5, y - 15);
            moon.cubicTo(x - 15, y - 14, x - 19, y + 9, x - 4, y + 15);
            moon.cubicTo(x + 6, y + 19, x + 14, y + 13, x + 16, y + 7);
            moon.cubicTo(x + 3, y + 10, x - 3, y - 3, x + 5, y - 15);
            moon.close(); c.drawPath(moon, paint);
            return;
        }
        paint.setColor(0xFFFFD449); paint.setStrokeWidth(3); paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            c.drawLine(x + (float) Math.cos(a) * 15, y + (float) Math.sin(a) * 15,
                    x + (float) Math.cos(a) * 20, y + (float) Math.sin(a) * 20, paint);
        }
        c.drawCircle(x, y, 13, paint);
    }

    private void cloud(Canvas c) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFE8F3FF);
        c.drawCircle(21, 34, 10, paint); c.drawCircle(32, 27, 14, paint); c.drawCircle(45, 34, 9, paint);
        c.drawRoundRect(11, 32, 54, 45, 7, 7, paint);
        paint.setColor(0xFFBCD7F2); c.drawRoundRect(14, 42, 51, 45, 2, 2, paint);
    }
}
