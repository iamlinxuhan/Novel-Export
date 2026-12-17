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

    // 仿真翻页状态（书页沿折线卷起：左边缘书脊固定，背景随页面卷曲）
    private Bitmap simTurn, simReveal;
    private float simDx = 0f, simDy = 0f;
    private float simP = 0f;
    private boolean simDragging = false;
    private boolean simForward = true;
    private int simDir = 0;
    private ValueAnimator simAnim;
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
        if (mode == MODE_SIMULATION && (simDragging || simP > 0f)) {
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
        // 页面快照包含背景图，和文字一起卷曲/镜像（番茄抽帧已确认）
        drawPageBackground(c, w, h, 0);
        if (p >= 0 && p < pages) drawTextPage(c, p, 0);
        return bm;
    }

    private void beginSimDrag(float touchX, float touchY, int dir) {
        simDir = dir;
        simForward = dir > 0;
        simDx = 0f;
        simDy = 0f;
        simP = 0f;
        recycleSimBitmaps();
        simTurn = renderPageBitmap(page);
        simReveal = renderPageBitmap(page + dir);
        simDragging = true;
    }

    private void updateSimDrag(float touchX, float touchY) {
        int w = getWidth();
        if (w <= 0) return;
        simDx = touchX - downX;
        simDy = touchY - downY;
        simP = Math.min(1f, Math.abs(simDx) / (0.55f * w));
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

    private Path halfPlanePath(float nx, float ny, float c, boolean greater) {
        float lx = -ny, ly = nx;
        float L = getWidth() + getHeight() + 10f;
        float M = 2f * L;
        float sign = greater ? 1f : -1f;
        Path p = new Path();
        float bx = c * nx, by = c * ny;
        p.moveTo(bx - L * lx, by - L * ly);
        p.lineTo(bx + L * lx, by + L * ly);
        p.lineTo(bx + M * sign * nx + L * lx, by + M * sign * ny + L * ly);
        p.lineTo(bx + M * sign * nx - L * lx, by + M * sign * ny - L * ly);
        p.close();
        return p;
    }

    private Path bandPath(float nx, float ny, float c1, float c2) {
        float lx = -ny, ly = nx;
        float L = getWidth() + getHeight() + 10f;
        Path p = new Path();
        p.moveTo(c1 * nx - L * lx, c1 * ny - L * ly);
        p.lineTo(c1 * nx + L * lx, c1 * ny + L * ly);
        p.lineTo(c2 * nx + L * lx, c2 * ny + L * ly);
        p.lineTo(c2 * nx - L * lx, c2 * ny - L * ly);
        p.close();
        return p;
    }

    private void drawSimulation(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (simTurn == null || simReveal == null || simP <= 0.0001f) {
            drawTextPage(canvas, page, 0);
            return;
        }
        float p = simP;
        float base = simForward ? w * (1f - p) : w * p;
        float tilt = Math.max(-1f, Math.min(1f, simDy / Math.max(1f, Math.abs(simDx))));
        // 斜向拖动时折线倾斜，但两端始终落在上下边内，保证左上/左下角固定；
        // 松手动画 p 可超过 1，让折线扫出屏幕、背面带自然收窄消失而不是突然跳页
        float spread = 0f;
        if (p > 0f && p < 1f) {
            float maxSpread = Math.min(base, w - base) * 0.9f;
            spread = tilt * maxSpread * Math.min(1f, 2.5f * Math.min(p, 1f - p) * 1.6f);
        }
        float xTop = base - spread;
        float xBot = base + spread;
        float fdx = xBot - xTop;
        float flen = (float) Math.sqrt(fdx * fdx + (float) h * h);
        // n 指向揭开/卷起的一侧（当前页平铺区为 n·P <= c）
        float nx = (simForward ? h : -h) / flen;
        float ny = (simForward ? -fdx : fdx) / flen;
        float c = nx * xTop;
        float flapW = 0.38f * p * w;
        if (flapW < 0f) flapW = 0f;
        float cEdge = c + flapW;

        // 目标页（露出的下一页）
        int sc = canvas.save();
        canvas.clipPath(halfPlanePath(nx, ny, cEdge, true));
        canvas.drawBitmap(simReveal, 0, 0, null);
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        float shW = Math.min(140f, w * 0.13f);
        sh.setShader(new LinearGradient(cEdge * nx, cEdge * ny,
                (cEdge - shW) * nx, (cEdge - shW) * ny,
                0x55000000, 0x00000000, Shader.TileMode.CLAMP));
        canvas.drawPaint(sh);
        canvas.restoreToCount(sc);

        // 当前页未卷起部分
        int sc2 = canvas.save();
        canvas.clipPath(halfPlanePath(nx, ny, c, false));
        canvas.drawBitmap(simTurn, 0, 0, null);
        canvas.restoreToCount(sc2);

        // 翻起的背面：镜像当前页靠外侧的一条，带半透明和阴影
        float maxN = -Float.MAX_VALUE;
        float[] xs = {0, w, w, 0};
        float[] ys = {0, 0, h, h};
        for (int i = 0; i < 4; i++) {
            float v = xs[i] * nx + ys[i] * ny;
            if (v > maxN) maxN = v;
        }
        float axis = (c + maxN) * 0.5f;
        int sc3 = canvas.save();
        canvas.clipPath(bandPath(nx, ny, c, cEdge));
        float a = 1f - 2f * nx * nx;
        float b = -2f * nx * ny;
        float dd = 1f - 2f * ny * ny;
        float tx = 2f * axis * nx;
        float ty = 2f * axis * ny;
        Matrix mat = new Matrix();
        mat.setValues(new float[]{a, b, tx, b, dd, ty, 0f, 0f, 1f});
        simPaint.setColorFilter(null);
        simPaint.setAlpha(190);
        canvas.drawBitmap(simTurn, mat, simPaint);
        simPaint.setAlpha(255);
        simPaint.setColor(0x30000000);
        canvas.drawPaint(simPaint);
        canvas.restoreToCount(sc3);
    }

    private void animateSim(final boolean turn) {
        if (simAnim != null) simAnim.cancel();
        final float from = simP;
        final float to = turn ? 1.65f : 0f;
        simAnim = ValueAnimator.ofFloat(from, to);
        simAnim.setDuration(turn ? Math.max(200, (int) (Math.abs(to - from) * 360f)) : 180);
        simAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) {
                simP = (Float) v.getAnimatedValue();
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
                simP = 0f;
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
        simDx = simForward ? -1f : 1f;
        simDy = 0f;
        simP = 0f;
        recycleSimBitmaps();
        simTurn = renderPageBitmap(page);
        simReveal = renderPageBitmap(page + dir);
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
                    if (mode == MODE_SIMULATION && (simDragging || simP > 0f)) {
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
