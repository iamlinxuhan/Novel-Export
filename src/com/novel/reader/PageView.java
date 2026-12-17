package com.novel.reader;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** 分页文本视图：左右滑动 / 覆盖翻页 */
public class PageView extends View {

    public interface Listener {
        void onNextChapter();

        void onPrevChapter();
    }

    public static final int MODE_HORIZONTAL = 0;
    public static final int MODE_COVER = 1;
    public static final int MODE_SIMULATION = 2;

    private CharSequence text = "";
    private TextPaint paint;
    private StaticLayout layout;
    private int[] pageStart = new int[]{0};
    private int[] pageTop = new int[]{0};
    private int page = 0;
    private int pages = 1;
    private int mode = MODE_HORIZONTAL;
    private float fontSize = 18f;
    private float lineMult = 1.45f;
    private int textColor = 0xFFE6E6E6;
    private int padX, padY;
    private int extraTop = 0, extraBottom = 0;
    private int bgColor = 0xFF121212;
    private Bitmap bgBitmap;
    private int bgScrim = 0;
    private final Paint bgPaint = new Paint();
    private final Rect bgRect = new Rect();

    private float downX, downY, drag = 0f;
    private boolean dragging = false;
    private boolean animating = false;
    private ValueAnimator anim;
    private Listener listener;

    // 仿真翻页状态（移植自经典 SimulationPageAnim / 番茄同款算法）
    private Bitmap simCur, simNext;
    private boolean simDragging = false;
    private boolean simRunning = false;
    private boolean simCancel = false;
    private boolean simMove = false;
    private boolean simNextDir = false;
    private int simDir = 0;
    private int simMoveX = 0, simMoveY = 0;
    private float simStartX, simStartY;
    private float simTouchX = 0.01f, simTouchY = 0.01f;
    private float simCornerX = 1, simCornerY = 1;
    private boolean simRTandLB;
    private float simDegrees;
    private float simTouchCornerDis;
    private float simMaxLength;
    private final Path simPath0 = new Path();
    private final Path simPath1 = new Path();
    private final Path simXor = new Path();
    private final PointF simStart1 = new PointF();
    private final PointF simCtrl1 = new PointF();
    private final PointF simVertex1 = new PointF();
    private final PointF simEnd1 = new PointF();
    private final PointF simStart2 = new PointF();
    private final PointF simCtrl2 = new PointF();
    private final PointF simVertex2 = new PointF();
    private final PointF simEnd2 = new PointF();
    private final Matrix simMatrix = new Matrix();
    private final float[] simMatrixArray = {0, 0, 0, 0, 0, 0, 0, 0, 1f};
    private final Paint simPaint = new Paint();
    private GradientDrawable simBackShadowLR, simBackShadowRL;
    private GradientDrawable simFolderShadowLR, simFolderShadowRL;
    private GradientDrawable simFrontShadowLR, simFrontShadowRL, simFrontShadowTB, simFrontShadowBT;
    private ValueAnimator simAnim;

    public PageView(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        padX = (int) (20 * d);
        padY = (int) (18 * d);
        paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(sp(fontSize));
        paint.setColor(textColor);
        setFocusable(true);
        setClickable(true);
        initSimDrawables();
    }

    private void initSimDrawables() {
        simPaint.setStyle(Paint.Style.FILL);
        int[] folderColors = {0x00333333, 0xb0333333};
        simFolderShadowRL = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, folderColors);
        simFolderShadowRL.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        simFolderShadowLR = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, folderColors);
        simFolderShadowLR.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        int[] backColors = {0xff111111, 0x111111};
        simBackShadowRL = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, backColors);
        simBackShadowRL.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        simBackShadowLR = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, backColors);
        simBackShadowLR.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        int[] frontColors = {0x80111111, 0x111111};
        simFrontShadowLR = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, frontColors);
        simFrontShadowLR.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        simFrontShadowRL = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, frontColors);
        simFrontShadowRL.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        simFrontShadowTB = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, frontColors);
        simFrontShadowTB.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        simFrontShadowBT = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, frontColors);
        simFrontShadowBT.setGradientType(GradientDrawable.LINEAR_GRADIENT);
    }

    private float sp(float v) {
        return getResources().getDisplayMetrics().scaledDensity * v;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setBars(int top, int bottom) {
        extraTop = top;
        extraBottom = bottom;
        if (layout != null) relayout();
    }

    public void setMode(int m) {
        mode = m;
    }

    public int getMode() {
        return mode;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int p) {
        page = Math.max(0, Math.min(p, pages - 1));
        invalidate();
    }

    public int getPages() {
        return pages;
    }

    public void setTypeface(android.graphics.Typeface tf) {
        paint.setTypeface(tf);
        if (layout != null) relayout();
    }

    public void setLineMult(float m) {
        lineMult = m;
        if (layout != null) relayout();
    }

    public void setFontSize(float sp) {
        fontSize = sp;
        paint.setTextSize(sp(sp));
        if (layout != null) relayout();
    }

    public void setTextColor(int c) {
        textColor = c;
        paint.setColor(c);
        invalidate();
    }

    public void setText(CharSequence t) {
        if (t == null) {
            text = "";
        } else if (t instanceof Spanned) {
            SpannableStringBuilder b = new SpannableStringBuilder(t);
            for (int i = b.length() - 1; i >= 0; i--) {
                if (b.charAt(i) == '\u3000') b.replace(i, i + 1, " ");
            }
            text = b;
        } else {
            text = t.toString().replace('\u3000', ' ');
        }
        page = 0;
        relayout();
    }

    public void setPageBackground(int color, Bitmap bm, int scrim) {
        bgColor = color;
        bgBitmap = bm;
        bgScrim = scrim;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (layout != null) relayout();
    }

    private void relayout() {
        int w = getWidth() - padX * 2;
        int h = getHeight() - padY * 2 - extraTop - extraBottom;
        if (w <= 0 || h <= 0) return;
        if (text.length() == 0) {
            layout = null;
            pages = 1;
            pageStart = new int[]{0};
            pageTop = new int[]{0};
            invalidate();
            return;
        }
        layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, w)
                .setLineSpacing(0f, lineMult)
                .setIncludePad(false)
                .build();
        List<Integer> starts = new ArrayList<Integer>();
        List<Integer> tops = new ArrayList<Integer>();
        int lineCount = layout.getLineCount();
        int i = 0;
        while (i < lineCount) {
            int top = layout.getLineTop(i);
            int j = i;
            while (j < lineCount && layout.getLineBottom(j) - top <= h) j++;
            if (j == i) j = i + 1;
            starts.add(layout.getLineStart(i));
            tops.add(top);
            i = j;
        }
        pageStart = new int[starts.size()];
        pageTop = new int[tops.size()];
        for (int k = 0; k < starts.size(); k++) {
            pageStart[k] = starts.get(k);
            pageTop[k] = tops.get(k);
        }
        pages = Math.max(1, pageStart.length);
        if (page >= pages) page = pages - 1;
        invalidate();
    }

    private void drawTextPage(Canvas canvas, int p, float dx) {
        if (layout == null || p < 0 || p >= pages) return;
        canvas.save();
        canvas.clipRect(padX, padY + extraTop, getWidth() - padX, getHeight() - padY - extraBottom);
        canvas.translate(padX + dx, padY + extraTop - pageTop[p]);
        layout.draw(canvas);
        canvas.restore();
    }

    private void drawPageBackground(Canvas canvas, int w, int h, float dx) {
        canvas.save();
        canvas.clipRect(dx, 0, dx + w, h);
        canvas.translate(dx, 0);
        bgPaint.setColor(bgColor);
        canvas.drawRect(0, 0, w, h, bgPaint);
        if (bgBitmap != null && !bgBitmap.isRecycled()) {
            int bw = bgBitmap.getWidth();
            int bh = bgBitmap.getHeight();
            if (bw > 0 && bh > 0) {
                float scale = Math.max((float) w / bw, (float) h / bh);
                int dw = Math.round(bw * scale);
                int dh = Math.round(bh * scale);
                int left = (w - dw) / 2;
                int top = (h - dh) / 2;
                bgRect.set(left, top, left + dw, top + dh);
                canvas.drawBitmap(bgBitmap, null, bgRect, null);
            }
        }
        if (bgScrim != 0) {
            bgPaint.setColor(bgScrim);
            canvas.drawRect(0, 0, w, h, bgPaint);
        }
        canvas.restore();
    }

    private void drawCoverPage(Canvas canvas, int p, float dx) {
        if (layout == null || p < 0 || p >= pages) return;
        int w = getWidth();
        int h = getHeight();
        drawPageBackground(canvas, w, h, dx);
        canvas.save();
        canvas.translate(dx, 0);
        drawTextPage(canvas, p, 0);
        canvas.restore();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (layout == null) return;
        int w = getWidth();
        if (mode == MODE_SIMULATION && (simDragging || simRunning)) {
            simDrawMove(canvas);
            return;
        }
        if (drag == 0) {
            drawTextPage(canvas, page, 0);
            return;
        }
        if (mode == MODE_COVER) {
            drawTextPage(canvas, page, 0);
            if (drag < 0) {
                if (page + 1 < pages) drawCoverPage(canvas, page + 1, w + drag);
            } else {
                if (page > 0) drawCoverPage(canvas, page - 1, -w + drag);
            }
            return;
        }
        if (drag < 0) {
            if (page + 1 < pages) drawTextPage(canvas, page + 1, w + drag);
            drawTextPage(canvas, page, drag);
        } else {
            if (page > 0) drawTextPage(canvas, page - 1, -w + drag);
            drawTextPage(canvas, page, drag);
        }
    }

    private Bitmap renderPageBitmap(int p) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return null;
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bm);
        drawPageBackground(c, w, h, 0);
        if (p >= 0 && p < pages) drawTextPage(c, p, 0);
        return bm;
    }

    private void recycleSimBitmaps() {
        if (simCur != null) {
            try { simCur.recycle(); } catch (Throwable ignored) {}
            simCur = null;
        }
        if (simNext != null) {
            try { simNext.recycle(); } catch (Throwable ignored) {}
            simNext = null;
        }
    }

    private void simInitTouch() {
        simTouchX = 0.01f;
        simTouchY = 0.01f;
        simStartX = 0f;
        simStartY = 0f;
        simCornerX = 1;
        simCornerY = 1;
        simMaxLength = (float) Math.hypot(getWidth(), getHeight());
    }

    private void simCalcCornerXY(float x, float y) {
        int w = getWidth(), h = getHeight();
        simCornerX = x <= w / 2f ? 0 : w;
        simCornerY = y <= h / 2f ? 0 : h;
        simRTandLB = (simCornerX == 0 && simCornerY == h) || (simCornerX == w && simCornerY == 0);
    }

    private void simSetDirection(int dir) {
        simDir = dir;
        simNextDir = dir > 0;
        int w = getWidth(), h = getHeight();
        if (dir < 0) {
            if (simStartX > w / 2f) simCalcCornerXY(simStartX, h);
            else simCalcCornerXY(w - simStartX, h);
        } else {
            if (w / 2f > simStartX) simCalcCornerXY(w - simStartX, simStartY);
        }
    }

    private void simSetTouchPoint(float x, float y) {
        simTouchX = x;
        simTouchY = y;
        int h = getHeight();
        if ((simStartY > h / 3f && simStartY < h * 2f / 3f) || simDir < 0) {
            simTouchY = h;
        }
        if (simStartY > h / 3f && simStartY < h / 2f && simDir > 0) {
            simTouchY = 1f;
        }
    }

    private PointF simCross(PointF p1, PointF p2, PointF p3, PointF p4) {
        PointF out = new PointF();
        float a1 = (p2.y - p1.y) / (p2.x - p1.x);
        float b1 = ((p1.x * p2.y) - (p2.x * p1.y)) / (p1.x - p2.x);
        float a2 = (p4.y - p3.y) / (p4.x - p3.x);
        float b2 = ((p3.x * p4.y) - (p4.x * p3.y)) / (p3.x - p4.x);
        out.x = (b2 - b1) / (a1 - a2);
        out.y = a1 * out.x + b1;
        return out;
    }

    private void simCalcPoints() {
        int w = getWidth(), h = getHeight();
        float midX = (simTouchX + simCornerX) / 2f;
        float midY = (simTouchY + simCornerY) / 2f;
        simCtrl1.x = midX - (simCornerY - midY) * (simCornerY - midY) / (simCornerX - midX);
        simCtrl1.y = simCornerY;
        simCtrl2.x = simCornerX;
        float f4 = simCornerY - midY;
        if (f4 == 0f) {
            simCtrl2.y = midY - (simCornerX - midX) * (simCornerX - midX) / 0.1f;
        } else {
            simCtrl2.y = midY - (simCornerX - midX) * (simCornerX - midX) / f4;
        }
        simStart1.x = simCtrl1.x - (simCornerX - simCtrl1.x) / 2f;
        simStart1.y = simCornerY;
        if (simTouchX > 0 && simTouchX < w) {
            if (simStart1.x < 0 || simStart1.x > w) {
                if (simStart1.x < 0) simStart1.x = w - simStart1.x;
                float f1 = Math.abs(simCornerX - simTouchX);
                if (f1 < 0.0001f) f1 = 0.0001f;
                float f2 = w * f1 / simStart1.x;
                simTouchX = Math.abs(simCornerX - f2);
                float f3 = Math.abs(simCornerX - simTouchX) * Math.abs(simCornerY - simTouchY) / f1;
                simTouchY = Math.abs(simCornerY - f3);
                midX = (simTouchX + simCornerX) / 2f;
                midY = (simTouchY + simCornerY) / 2f;
                simCtrl1.x = midX - (simCornerY - midY) * (simCornerY - midY) / (simCornerX - midX);
                simCtrl1.y = simCornerY;
                simCtrl2.x = simCornerX;
                float f5 = simCornerY - midY;
                if (f5 == 0f) {
                    simCtrl2.y = midY - (simCornerX - midX) * (simCornerX - midX) / 0.1f;
                } else {
                    simCtrl2.y = midY - (simCornerX - midX) * (simCornerX - midX) / f5;
                }
                simStart1.x = simCtrl1.x - (simCornerX - simCtrl1.x) / 2f;
            }
        }
        simStart2.x = simCornerX;
        simStart2.y = simCtrl2.y - (simCornerY - simCtrl2.y) / 2f;
        simTouchCornerDis = (float) Math.hypot(simTouchX - simCornerX, simTouchY - simCornerY);
        try {
            simEnd1.set(simCross(new PointF(simTouchX, simTouchY), simCtrl1, simStart1, simStart2));
            simEnd2.set(simCross(new PointF(simTouchX, simTouchY), simCtrl2, simStart1, simStart2));
        } catch (Throwable ignored) {
        }
        simVertex1.x = (simStart1.x + 2 * simCtrl1.x + simEnd1.x) / 4f;
        simVertex1.y = (2 * simCtrl1.y + simStart1.y + simEnd1.y) / 4f;
        simVertex2.x = (simStart2.x + 2 * simCtrl2.x + simEnd2.x) / 4f;
        simVertex2.y = (2 * simCtrl2.y + simStart2.y + simEnd2.y) / 4f;
    }

    private void simClipOutsidePath0(Canvas canvas) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            simXor.reset();
            simXor.moveTo(0f, 0f);
            simXor.lineTo(canvas.getWidth(), 0f);
            simXor.lineTo(canvas.getWidth(), canvas.getHeight());
            simXor.lineTo(0f, canvas.getHeight());
            simXor.close();
            simXor.op(simPath0, Path.Op.XOR);
            canvas.clipPath(simXor);
        } else {
            canvas.clipPath(simPath0, Region.Op.XOR);
        }
    }

    private void simDrawCurrentPageArea(Canvas canvas, Bitmap bitmap) {
        simPath0.reset();
        simPath0.moveTo(simStart1.x, simStart1.y);
        simPath0.quadTo(simCtrl1.x, simCtrl1.y, simEnd1.x, simEnd1.y);
        simPath0.lineTo(simTouchX, simTouchY);
        simPath0.lineTo(simEnd2.x, simEnd2.y);
        simPath0.quadTo(simCtrl2.x, simCtrl2.y, simStart2.x, simStart2.y);
        simPath0.lineTo(simCornerX, simCornerY);
        simPath0.close();
        canvas.save();
        try {
            simClipOutsidePath0(canvas);
        } catch (Throwable ignored) {
        }
        canvas.drawBitmap(bitmap, 0, 0, null);
        try { canvas.restore(); } catch (Throwable ignored) {}
    }

    private void simDrawNextPageAreaAndShadow(Canvas canvas, Bitmap bitmap) {
        simPath1.reset();
        simPath1.moveTo(simStart1.x, simStart1.y);
        simPath1.lineTo(simVertex1.x, simVertex1.y);
        simPath1.lineTo(simVertex2.x, simVertex2.y);
        simPath1.lineTo(simStart2.x, simStart2.y);
        simPath1.lineTo(simCornerX, simCornerY);
        simPath1.close();
        simDegrees = (float) Math.toDegrees(Math.atan2(simCtrl1.x - simCornerX, simCtrl2.y - simCornerY));
        int leftx, rightx;
        GradientDrawable shadow;
        if (simRTandLB) {
            leftx = (int) simStart1.x;
            rightx = (int) (simStart1.x + simTouchCornerDis / 4);
            shadow = simBackShadowLR;
        } else {
            leftx = (int) (simStart1.x - simTouchCornerDis / 4);
            rightx = (int) simStart1.x;
            shadow = simBackShadowRL;
        }
        canvas.save();
        try {
            canvas.clipPath(simPath0);
            canvas.clipPath(simPath1, Region.Op.INTERSECT);
        } catch (Throwable ignored) {
        }
        canvas.drawBitmap(bitmap, 0, 0, null);
        canvas.rotate(simDegrees, simStart1.x, simStart1.y);
        shadow.setBounds(leftx, (int) simStart1.y, rightx, (int) (simMaxLength + simStart1.y));
        shadow.draw(canvas);
        canvas.restore();
    }

    private void simDrawCurrentPageShadow(Canvas canvas) {
        double degree;
        if (simRTandLB) {
            degree = Math.PI / 4 - Math.atan2(simCtrl1.y - simTouchY, simTouchX - simCtrl1.x);
        } else {
            degree = Math.PI / 4 - Math.atan2(simTouchY - simCtrl1.y, simTouchX - simCtrl1.x);
        }
        double d1 = 25 * 1.414 * Math.cos(degree);
        double d2 = 25 * 1.414 * Math.sin(degree);
        float x = (float) (simTouchX + d1);
        float y = simRTandLB ? (float) (simTouchY + d2) : (float) (simTouchY - d2);
        simPath1.reset();
        simPath1.moveTo(x, y);
        simPath1.lineTo(simTouchX, simTouchY);
        simPath1.lineTo(simCtrl1.x, simCtrl1.y);
        simPath1.lineTo(simStart1.x, simStart1.y);
        simPath1.close();
        int w = getWidth(), h = getHeight();
        float rotateDegrees;
        canvas.save();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                simXor.reset();
                simXor.moveTo(0f, 0f);
                simXor.lineTo(w, 0f);
                simXor.lineTo(w, h);
                simXor.lineTo(0f, h);
                simXor.close();
                simXor.op(simPath0, Path.Op.XOR);
                canvas.clipPath(simXor);
            } else {
                canvas.clipPath(simPath0, Region.Op.XOR);
            }
            canvas.clipPath(simPath1, Region.Op.INTERSECT);
        } catch (Throwable ignored) {
        }
        int leftx, rightx;
        GradientDrawable shadow;
        if (simRTandLB) {
            leftx = (int) simCtrl1.x;
            rightx = (int) simCtrl1.x + 25;
            shadow = simFrontShadowLR;
        } else {
            leftx = (int) (simCtrl1.x - 25);
            rightx = (int) simCtrl1.x + 1;
            shadow = simFrontShadowRL;
        }
        rotateDegrees = (float) Math.toDegrees(Math.atan2(simTouchX - simCtrl1.x, simCtrl1.y - simTouchY));
        canvas.rotate(rotateDegrees, simCtrl1.x, simCtrl1.y);
        shadow.setBounds(leftx, (int) (simCtrl1.y - simMaxLength), rightx, (int) simCtrl1.y);
        shadow.draw(canvas);
        canvas.restore();

        simPath1.reset();
        simPath1.moveTo(x, y);
        simPath1.lineTo(simTouchX, simTouchY);
        simPath1.lineTo(simCtrl2.x, simCtrl2.y);
        simPath1.lineTo(simStart2.x, simStart2.y);
        simPath1.close();
        canvas.save();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                simXor.reset();
                simXor.moveTo(0f, 0f);
                simXor.lineTo(w, 0f);
                simXor.lineTo(w, h);
                simXor.lineTo(0f, h);
                simXor.close();
                simXor.op(simPath0, Path.Op.XOR);
                canvas.clipPath(simXor);
            } else {
                canvas.clipPath(simPath0, Region.Op.XOR);
            }
            canvas.clipPath(simPath1, Region.Op.INTERSECT);
        } catch (Throwable ignored) {
        }
        if (simRTandLB) {
            leftx = (int) simCtrl2.y;
            rightx = (int) (simCtrl2.y + 25);
            shadow = simFrontShadowTB;
        } else {
            leftx = (int) (simCtrl2.y - 25);
            rightx = (int) simCtrl2.y + 1;
            shadow = simFrontShadowBT;
        }
        rotateDegrees = (float) Math.toDegrees(Math.atan2(simCtrl2.y - simTouchY, simCtrl2.x - simTouchX));
        canvas.rotate(rotateDegrees, simCtrl2.x, simCtrl2.y);
        float temp = simCtrl2.y < 0 ? simCtrl2.y - h : simCtrl2.y;
        int hmg = (int) Math.hypot(simCtrl2.x, temp);
        if (hmg > simMaxLength) {
            shadow.setBounds((int) (simCtrl2.x - 25) - hmg, leftx,
                    (int) (simCtrl2.x + simMaxLength) - hmg, rightx);
        } else {
            shadow.setBounds((int) (simCtrl2.x - simMaxLength), leftx,
                    (int) simCtrl2.x, rightx);
        }
        shadow.draw(canvas);
        canvas.restore();
    }

    private void simDrawCurrentBackArea(Canvas canvas, Bitmap bitmap) {
        int i = (int) (simStart1.x + simCtrl1.x) / 2;
        float f1 = Math.abs(i - simCtrl1.x);
        int i1 = (int) (simStart2.y + simCtrl2.y) / 2;
        float f2 = Math.abs(i1 - simCtrl2.y);
        float f3 = Math.min(f1, f2);
        simPath1.reset();
        simPath1.moveTo(simVertex2.x, simVertex2.y);
        simPath1.lineTo(simVertex1.x, simVertex1.y);
        simPath1.lineTo(simEnd1.x, simEnd1.y);
        simPath1.lineTo(simTouchX, simTouchY);
        simPath1.lineTo(simEnd2.x, simEnd2.y);
        simPath1.close();
        GradientDrawable shadow;
        int left, right;
        if (simRTandLB) {
            left = (int) (simStart1.x - 1);
            right = (int) (simStart1.x + f3 + 1);
            shadow = simFolderShadowLR;
        } else {
            left = (int) (simStart1.x - f3 - 1);
            right = (int) (simStart1.x + 1);
            shadow = simFolderShadowRL;
        }
        canvas.save();
        try {
            canvas.clipPath(simPath0);
            canvas.clipPath(simPath1, Region.Op.INTERSECT);
        } catch (Throwable ignored) {
        }
        simPaint.setColorFilter(null);
        int color = bitmap.getPixel(1, 1);
        int red = (color & 0xff0000) >> 16;
        int green = (color & 0x00ff00) >> 8;
        int blue = color & 0x00ff;
        int tempColor = android.graphics.Color.argb(200, red, green, blue);
        float dis = (float) Math.hypot(simCornerX - simCtrl1.x, simCtrl2.y - simCornerY);
        if (dis == 0f) dis = 0.0001f;
        float f8 = (simCornerX - simCtrl1.x) / dis;
        float f9 = (simCtrl2.y - simCornerY) / dis;
        simMatrixArray[0] = 1 - 2 * f9 * f9;
        simMatrixArray[1] = 2 * f8 * f9;
        simMatrixArray[3] = simMatrixArray[1];
        simMatrixArray[4] = 1 - 2 * f8 * f8;
        simMatrix.reset();
        simMatrix.setValues(simMatrixArray);
        simMatrix.preTranslate(-simCtrl1.x, -simCtrl1.y);
        simMatrix.postTranslate(simCtrl1.x, simCtrl1.y);
        canvas.drawBitmap(bitmap, simMatrix, simPaint);
        canvas.drawColor(tempColor);
        simPaint.setColorFilter(null);
        canvas.rotate(simDegrees, simStart1.x, simStart1.y);
        shadow.setBounds(left, (int) simStart1.y, right, (int) (simStart1.y + simMaxLength));
        shadow.draw(canvas);
        canvas.restore();
    }

    private void simDrawMove(Canvas canvas) {
        simCalcPoints();
        Bitmap cur = simNextDir ? simCur : simNext;
        Bitmap nxt = simNextDir ? simNext : simCur;
        if (cur == null || nxt == null) {
            drawTextPage(canvas, page, 0);
            return;
        }
        simDrawCurrentPageArea(canvas, cur);
        simDrawNextPageAreaAndShadow(canvas, nxt);
        simDrawCurrentPageShadow(canvas);
        simDrawCurrentBackArea(canvas, cur);
    }

    private void simStartAnim() {
        if (simRunning) return;
        simRunning = true;
        int w = getWidth(), h = getHeight();
        int dx, dy;
        if (simCancel) {
            if (simCornerX > 0 && simNextDir) {
                dx = (int) (w - simTouchX);
            } else {
                dx = -(int) simTouchX;
            }
            if (!simNextDir) {
                dx = (int) -(w + simTouchX);
            }
            if (simCornerY > 0) dy = (int) (h - simTouchY);
            else dy = -(int) simTouchY;
        } else {
            if (simCornerX > 0 && simNextDir) {
                dx = -(int) (w + simTouchX);
            } else {
                dx = (int) (w - simTouchX + w);
            }
            if (simCornerY > 0) dy = (int) (h - simTouchY);
            else dy = (int) (1 - simTouchY);
        }
        final float fromX = simTouchX, fromY = simTouchY;
        final float toX = simTouchX + dx, toY = simTouchY + dy;
        if (simAnim != null) simAnim.cancel();
        simAnim = ValueAnimator.ofFloat(0f, 1f);
        simAnim.setDuration(400);
        simAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        simAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                simSetTouchPoint(fromX + (toX - fromX) * t, fromY + (toY - fromY) * t);
                invalidate();
            }
        });
        simAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                simRunning = false;
                simDragging = false;
                animating = false;
                if (!simCancel) {
                    if (simNextDir) nextPageInternal();
                    else if (simDir < 0) prevPageInternal();
                }
                recycleSimBitmaps();
                invalidate();
            }
        });
        animating = true;
        simAnim.start();
    }

    private void simBeginTurn(int dir) {
        simSetDirection(dir);
        int w = getWidth(), h = getHeight();
        simMaxLength = (float) Math.hypot(w, h);
        recycleSimBitmaps();
        simCur = renderPageBitmap(page);
        simNext = renderPageBitmap(page + dir);
        simDragging = true;
    }

    private void simTap(int dir) {
        if (animating) return;
        simDir = dir;
        simNextDir = dir > 0;
        int w = getWidth(), h = getHeight();
        simStartX = dir > 0 ? w * 0.9f : w * 0.1f;
        simStartY = h * 0.5f;
        simCalcCornerXY(simStartX, simStartY);
        simSetTouchPoint(simStartX, simStartY);
        simBeginTurn(dir);
        simSetTouchPoint(simStartX, simStartY);
        simCancel = false;
        simMove = true;
        simStartAnim();
    }

    private void animateTo(final float target, final boolean doTurn) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(drag, target);
        anim.setDuration(180);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                drag = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                animating = false;
                if (doTurn) {
                    if (target < 0) nextPageInternal();
                    else if (target > 0) prevPageInternal();
                }
                drag = 0;
                invalidate();
            }
        });
        animating = true;
        anim.start();
    }

    private void nextPageInternal() {
        if (page + 1 < pages) {
            page++;
            invalidate();
        } else if (listener != null) {
            listener.onNextChapter();
        }
    }

    private void prevPageInternal() {
        if (page > 0) {
            page--;
            invalidate();
        } else if (listener != null) {
            listener.onPrevChapter();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (animating) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                drag = 0;
                dragging = false;
                if (mode == MODE_SIMULATION) {
                    simInitTouch();
                    simStartX = downX;
                    simStartY = downY;
                    simCalcCornerXY(downX, downY);
                    simDir = 0;
                    simNextDir = false;
                    simCancel = false;
                    simMove = false;
                    simDragging = false;
                    simRunning = false;
                    simMoveX = 0;
                    simMoveY = 0;
                    simSetTouchPoint(downX, downY);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (mode == MODE_SIMULATION) {
                    float x = e.getX(), y = e.getY();
                    int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (!simMove) {
                        simMove = Math.abs(x - simStartX) > slop || Math.abs(y - simStartY) > slop;
                    }
                    if (simMove) {
                        if (!simDragging) {
                            int dir = (x - simStartX > 0) ? -1 : 1;
                            simBeginTurn(dir);
                        } else {
                            if (simNextDir) simCancel = (x - simMoveX > 0);
                            else simCancel = (x - simMoveX < 0);
                        }
                        simMoveX = (int) x;
                        simMoveY = (int) y;
                        simSetTouchPoint(x, y);
                        simRunning = true;
                        invalidate();
                    }
                    return true;
                }
                if (!dragging && (Math.abs(dx) > 12 || Math.abs(dy) > 12)) {
                    dragging = Math.abs(dx) > Math.abs(dy);
                }
                if (dragging) {
                    drag = dx;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode == MODE_SIMULATION) {
                    if (simMove) {
                        if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) simCancel = true;
                        simStartAnim();
                    } else {
                        float x = e.getX();
                        int w = getWidth();
                        if (x < w / 3f) simTap(-1);
                        else if (x > w * 2f / 3f) simTap(1);
                    }
                    dragging = false;
                    return true;
                }
                if (dragging) {
                    int w = getWidth();
                    if (drag < -w / 5f) animateTo(-w, true);
                    else if (drag > w / 5f) animateTo(w, true);
                    else animateTo(0, false);
                } else {
                    float x = e.getX();
                    int w = getWidth();
                    if (x < w / 3f) animateTo(1f, true);      // 左侧上一页（用微小位移触发翻转）
                    else if (x > w * 2f / 3f) animateTo(-1f, true); // 右侧下一页
                }
                dragging = false;
                return true;
        }
        return super.onTouchEvent(e);
    }
}
