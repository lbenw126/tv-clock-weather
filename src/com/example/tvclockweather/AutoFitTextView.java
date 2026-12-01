package com.example.tvclockweather;

import android.content.Context;
import android.graphics.Paint;
import android.util.TypedValue;
import android.widget.TextView;

/**
 * 自适应字体大小的 TextView。
 * 字体大小会根据视图实际分配到的宽度和高度自动缩放，
 * 保证单行文本既不溢出宽度、也不超出高度，避免不同分辨率设备上重叠。
 */
public class AutoFitTextView extends TextView {

    private final float desiredSizeSp;
    private final int maxLines;
    private float minSizePx;

    public AutoFitTextView(Context context, float desiredSizeSp, int maxLines, int color) {
        super(context);
        this.desiredSizeSp = desiredSizeSp;
        this.maxLines = maxLines;
        setTextColor(color);
        setSingleLine(maxLines <= 1);
        setTextSize(TypedValue.COMPLEX_UNIT_SP, desiredSizeSp);
        minSizePx = 14f * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            fit();
        }
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        super.setText(text, type);
        if (getWidth() > 0 && getHeight() > 0) {
            fit();
        }
    }

    /** 按可用高度和宽度重新计算字体大小（公开以便布局完成后统一重算）。 */
    public void fit() {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) {
            return;
        }

        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float size = desiredSizeSp * scaledDensity;

        // 高度约束：单行文本最多占可用高度的 90%
        float maxByHeight = (h * 0.90f) / Math.max(1, maxLines);
        if (size > maxByHeight) {
            size = maxByHeight;
        }

        // 宽度约束：文本绘制宽度不得超过可用宽度（含 ImageSpan 图标宽度）
        Paint paint = getPaint();
        paint.setTextSize(size);
        float textWidth = measureContentWidth(paint);
        if (textWidth > w && w > 0) {
            size = size * w / textWidth;
        }

        // 最小字号不得超过高度上限，保证不溢出
        float floor = Math.min(minSizePx, maxByHeight);
        if (size < floor) {
            size = floor;
        }
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    /**
     * 测量文本实际绘制宽度。若文本含 ImageSpan（如天气图标），
     * 按图标 bounds 宽度计入并剔除占位字符宽度，避免宽度被低估导致溢出。
     */
    private float measureContentWidth(Paint paint) {
        CharSequence content = getText();
        if (content instanceof android.text.Spanned) {
            android.text.Spanned sp = (android.text.Spanned) content;
            android.text.style.ImageSpan[] imgs =
                    sp.getSpans(0, sp.length(), android.text.style.ImageSpan.class);
            if (imgs.length > 0) {
                java.util.Arrays.sort(imgs, new java.util.Comparator<android.text.style.ImageSpan>() {
                    @Override
                    public int compare(android.text.style.ImageSpan a, android.text.style.ImageSpan b) {
                        return sp.getSpanStart(a) - sp.getSpanStart(b);
                    }
                });
                float total = 0f;
                int pos = 0;
                for (android.text.style.ImageSpan img : imgs) {
                    int st = sp.getSpanStart(img);
                    int en = sp.getSpanEnd(img);
                    if (st > pos) {
                        total += paint.measureText(content, pos, st);
                    }
                    android.graphics.drawable.Drawable d = img.getDrawable();
                    total += (d != null) ? d.getBounds().width() : 0;
                    if (en > pos) {
                        pos = en;
                    }
                }
                if (pos < content.length()) {
                    total += paint.measureText(content, pos, content.length());
                }
                return total;
            }
        }
        return paint.measureText(content.toString());
    }
}
