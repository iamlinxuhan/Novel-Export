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
import android.graphics.Shader;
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

    // 仿真翻页状态（仿番茄/经典 BookPageView 贝塞尔卷曲）
    private Bitmap simTurn, simReveal;
    private float simTouchX, simTouchY;
    private float simCornerX, simCornerY;
    private boolean simDragging = false;
    private boolean simForward = true;
    private int simDir = 0;
    private ValueAnimator simAnim;
    private final Path simPathC = new Path();
    private final Path simPathD = new Path();
    private final Paint simPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float downX, downY, drag = 0f;
    private boolean dragging = false;
    private boolean animating = false;
    private ValueAnimator anim;
    private Listener listener;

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
        if (mode == MODE_SIMULATION && simDragging) {
            drawSimulation(canvas);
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
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        drawPageBackground(c, w, h, 0);
        if (p >= 0 && p < pages) drawTextPage(c, p, 0);
        return bm;
    }

    private void beginSimDrag(float touchX, float touchY, int dir) {
        simDir = dir;
        simForward = dir > 0;
        int w = getWidth();
        int h = getHeight();
        simCornerX = downX > w / 2f ? w : 0f;
        simCornerY = downY > h / 2f ? h : 0f;
        // 保证前进方向折右角、后退方向折左角
        if (simForward && simCornerX == 0f) simCornerX = w;
        if (!simForward && simCornerX == w) simCornerX = 0f;
        recycleSimBitmaps();
        if (simForward) {
            simTurn = renderPageBitmap(page);
            simReveal = renderPageBitmap(page + 1);
        } else {
            simTurn = renderPageBitmap(page - 1);
            simReveal = renderPageBitmap(page);
        }
        simTouchX = touchX;
        simTouchY = touchY;
        simDragging = true;
    }

    private void updateSimDrag(float touchX, float touchY) {
        simTouchX = touchX;
        simTouchY = touchY;
        invalidate();
    }

    private void recycleSimBitmaps() {
        if (simTurn != null) {
            try { simTurn.recycle(); } catch (Throwable ignored) {}
            simTurn = null;
        }
        if (simReveal != null) {
            try { simReveal.recycle(); } catch (Throwable ignored) {}
            simReveal = null;
        }
    }

    private static PointF2 cross(PointF2 p1, PointF2 p2, PointF2 p3, PointF2 p4) {
        float d = (p2.x - p1.x) * (p4.y - p3.y) - (p2.y - p1.y) * (p4.x - p3.x);
        if (Math.abs(d) < 0.00001f) return new PointF2(p3.x, p3.y);
        float t = ((p3.x - p1.x) * (p4.y - p3.y) - (p3.y - p1.y) * (p4.x - p3.x)) / d;
        return new PointF2(p1.x + t * (p2.x - p1.x), p1.y + t * (p2.y - p1.y));
    }

    private static final class PointF2 {
        float x, y;
        PointF2(float x, float y) { this.x = x; this.y = y; }
    }

    private void drawSimulation(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (simTurn == null || simReveal == null) {
            drawTextPage(canvas, page, 0);
            return;
        }
        float J = simTouchX, K = simTouchY;
        float l = simCornerX, m = simCornerY;
        float midX = (J + l) / 2f;
        float midY = (K + m) / 2f;
        float eX, eY, iX, iY, dX, dY;
        eY = m;
        iX = l;
        dY = m;
        float dx0 = l - midX;
        eX = Math.abs(dx0) > 0.0001f ? midX - ((m - midY) * (m - midY)) / dx0 : midX;
        float dy0 = m - midY;
        iY = Math.abs(dy0) > 0.0001f ? midY - ((l - midX) * (l - midX)) / dy0 : midY;
        dX = eX - (l - eX) / 2f;
        if (J > 0 && J < w && (dX < 0 || dX > w)) {
            if (dX < 0) dX = w - dX;
            float r26 = Math.abs(l - J);
            if (r26 < 0.0001f) r26 = 0.0001f;
            if (Math.abs(dX) > 0.0001f) {
                float r27 = Math.abs(l - ((w * r26) / dX));
                float r28 = Math.abs(m - ((Math.abs(l - r27) * Math.abs(m - K)) / r26));
                J = r27;
                K = r28;
                midX = (J + l) / 2f;
                midY = (K + m) / 2f;
                dx0 = l - midX;
                dy0 = m - midY;
                eX = Math.abs(dx0) > 0.0001f ? midX - (dy0 * dy0) / dx0 : midX;
                eY = m;
                iX = l;
                iY = Math.abs(dy0) > 0.0001f ? midY - (dx0 * dx0) / dy0 : midY;
                dX = eX - (l - eX) / 2f;
                dY = m;
            }
        }
        float hX = l;
        float hY = iY - (m - iY) / 2f;
        PointF2 touch = new PointF2(J, K);
        PointF2 ctrl1 = new PointF2(eX, eY);
        PointF2 ctrl2 = new PointF2(iX, iY);
        PointF2 start1 = new PointF2(dX, dY);
        PointF2 start2 = new PointF2(hX, hY);
        PointF2 end1 = cross(touch, ctrl1, start1, start2);
        PointF2 end2 = cross(touch, ctrl2, start1, start2);
        PointF2 vertex1 = new PointF2((dX + 2f * eX + end1.x) / 4f, (dY + 2f * eY + end1.y) / 4f);
        PointF2 vertex2 = new PointF2((hX + 2f * iX + end2.x) / 4f, (hY + 2f * iY + end2.y) / 4f);

        // c: 整张翻起页轮廓
        simPathC.reset();
        simPathC.moveTo(dX, dY);
        simPathC.quadTo(eX, eY, end1.x, end1.y);
        simPathC.lineTo(J, K);
        simPathC.lineTo(end2.x, end2.y);
        simPathC.quadTo(iX, iY, hX, hY);
        simPathC.lineTo(l, m);
        simPathC.close();

        // 1) 平铺的翻起页（轮廓外）
        int save = canvas.save();
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            canvas.clipOutPath(simPathC);
        } else {
            canvas.clipPath(simPathC, android.graphics.Region.Op.DIFFERENCE);
        }
        canvas.drawBitmap(simTurn, 0, 0, null);
        canvas.restoreToCount(save);

        // 2) 露出的下一页
        simPathD.reset();
        simPathD.moveTo(dX, dY);
        simPathD.lineTo(vertex1.x, vertex1.y);
        simPathD.lineTo(vertex2.x, vertex2.y);
        simPathD.lineTo(hX, hY);
        simPathD.lineTo(l, m);
        simPathD.close();
        save = canvas.save();
        canvas.clipPath(simPathC);
        canvas.clipPath(simPathD, android.graphics.Region.Op.INTERSECT);
        canvas.drawBitmap(simReveal, 0, 0, null);
        canvas.restoreToCount(save);

        // 3) 卷起页背面（反射当前页）
        simPathD.reset();
        simPathD.moveTo(vertex2.x, vertex2.y);
        simPathD.lineTo(vertex1.x, vertex1.y);
        simPathD.lineTo(end1.x, end1.y);
        simPathD.lineTo(J, K);
        simPathD.lineTo(end2.x, end2.y);
        simPathD.close();
        save = canvas.save();
        canvas.clipPath(simPathC);
        canvas.clipPath(simPathD, android.graphics.Region.Op.INTERSECT);
        float len = (float) Math.hypot(l - eX, iY - m);
        float vx = len > 0.0001f ? (l - eX) / len : 1f;
        float vy = len > 0.0001f ? (iY - m) / len : 0f;
        float a = 1f - 2f * vy * vy;
        float b = 2f * vx * vy;
        float dd = 1f - 2f * vx * vx;
        Matrix mat = new Matrix();
        mat.setValues(new float[]{a, b, 0f, b, dd, 0f, 0f, 0f, 1f});
        mat.preTranslate(-eX, -eY);
        mat.postTranslate(eX, eY);
        simPaint.setColorFilter(null);
        simPaint.setAlpha(175);
        canvas.drawBitmap(simTurn, mat, simPaint);
        simPaint.setAlpha(255);
        simPaint.setColor(0x33000000);
        canvas.drawPaint(simPaint);
        canvas.restoreToCount(save);
    }

    private void animateSim(final boolean turn) {
        if (simAnim != null) simAnim.cancel();
        int w = getWidth();
        float targetX;
        float targetY;
        if (turn) {
            targetX = simForward ? -2f * w : 3f * w;
            targetY = simTouchY;
        } else {
            targetX = downX;
            targetY = downY;
        }
        final float sx = simTouchX, sy = simTouchY;
        simAnim = ValueAnimator.ofFloat(0f, 1f);
        simAnim.setDuration(turn ? 320 : 180);
        simAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) {
                float f = (Float) v.getAnimatedValue();
                simTouchX = sx + (targetX - sx) * f;
                simTouchY = sy + (targetY - sy) * f;
                invalidate();
            }
        });
        simAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                animating = false;
                simDragging = false;
                if (turn) {
                    if (simDir > 0) nextPageInternal();
                    else if (simDir < 0) prevPageInternal();
                }
                recycleSimBitmaps();
                invalidate();
            }
        });
        animating = true;
        simAnim.start();
    }

    private void simulateTap(int dir) {
        if (animating) return;
        simDir = dir;
        simForward = dir > 0;
        int w = getWidth();
        int h = getHeight();
        downX = simForward ? w * 0.85f : w * 0.15f;
        downY = h * 0.55f;
        simCornerX = simForward ? w : 0f;
        simCornerY = simForward ? h : 0f;
        recycleSimBitmaps();
        if (simForward) {
            simTurn = renderPageBitmap(page);
            simReveal = renderPageBitmap(page + 1);
        } else {
            simTurn = renderPageBitmap(page - 1);
            simReveal = renderPageBitmap(page);
        }
        simTouchX = downX;
        simTouchY = downY;
        simDragging = true;
        animateSim(true);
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
                simDragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (mode == MODE_SIMULATION) {
                    if (!dragging && (Math.abs(dx) > 12 || Math.abs(dy) > 12)) {
                        if (Math.abs(dx) < 1f) return true;
                        int dir = dx < 0 ? 1 : -1;
                        if (Math.abs(dy) > Math.abs(dx) * 2.6f) return true;
                        dragging = true;
                        beginSimDrag(e.getX(), e.getY(), dir);
                    }
                    if (dragging && simDragging) {
                        updateSimDrag(e.getX(), e.getY());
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
                if (dragging) {
                    if (mode == MODE_SIMULATION && simDragging) {
                        float ddx = e.getX() - downX, ddy = e.getY() - downY;
                        boolean turn = e.getActionMasked() != MotionEvent.ACTION_CANCEL
                                && Math.hypot(ddx, ddy) > Math.min(getWidth(), getHeight()) * 0.16f;
                        animateSim(turn);
                    } else {
                        int w = getWidth();
                        if (drag < -w / 5f) animateTo(-w, true);
                        else if (drag > w / 5f) animateTo(w, true);
                        else animateTo(0, false);
                    }
                } else {
                    float x = e.getX();
                    int w = getWidth();
                    if (mode == MODE_SIMULATION) {
                        if (x < w / 3f) simulateTap(-1);
                        else if (x > w * 2f / 3f) simulateTap(1);
                    } else {
                        if (x < w / 3f) animateTo(1f, true);      // 左侧上一页（用微小位移触发翻转）
                        else if (x > w * 2f / 3f) animateTo(-1f, true); // 右侧下一页
                    }
                }
                dragging = false;
                return true;
        }
        return super.onTouchEvent(e);
    }
}
