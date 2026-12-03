package com.local.sysmonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Small 0–100 % line chart with a gradient fill and 25/50/75 guide lines. */
public class LineGraphView extends View {

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path linePath = new Path();
    private final Path fillPath = new Path();
    private float[] values = new float[0];
    private int capacity = 60;

    public LineGraphView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(2.2f * density);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setColor(0xFF00E5FF);
        fillPaint.setStyle(Paint.Style.FILL);
        gridPaint.setColor(0x1FFFFFFF);
        gridPaint.setStrokeWidth(1 * density);
        labelPaint.setColor(0x66FFFFFF);
        labelPaint.setTextSize(10 * density);
    }

    /** Values in percent (0–100); {@code capacity} = how many points fill the full width. */
    public void setValues(float[] newValues, int newCapacity) {
        values = newValues;
        capacity = Math.max(2, newCapacity);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        fillPaint.setShader(new LinearGradient(0, 0, 0, h, 0x6600E5FF, 0x00B388FF, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        for (int level = 25; level <= 75; level += 25) {
            float y = h - h * level / 100f;
            canvas.drawLine(0, y, w, y, gridPaint);
            canvas.drawText(level + "%", 4, y - 4, labelPaint);
        }
        if (values.length < 2) {
            canvas.drawText("data jama ho raha hai…", w / 2 - 70, h / 2, labelPaint);
            return;
        }
        float step = w / (capacity - 1);
        float startX = w - step * (values.length - 1); // newest point on the right edge
        linePath.reset();
        fillPath.reset();
        for (int i = 0; i < values.length; i++) {
            float x = startX + step * i;
            float y = h - h * Math.max(0, Math.min(100, values[i])) / 100f;
            if (i == 0) {
                linePath.moveTo(x, y);
                fillPath.moveTo(x, h);
            }
            linePath.lineTo(x, y);
            fillPath.lineTo(x, y);
        }
        fillPath.lineTo(startX + step * (values.length - 1), h);
        fillPath.close();
        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(linePath, linePaint);
    }
}
