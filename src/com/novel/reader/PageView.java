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

    // 仿真翻页状态
    private Bitmap simOld, simNew;
    private float simDx = 0f, simDy = 0f;
    private float simP = 0f;
    private boolean simDragging = false;
    private int simDir = 0;
    private ValueAnimator simAnim;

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
        // 仿番茄仿真翻页：页面快照只包含文字层，背景由根视图静态显示，不随翻页卷曲
        if (p >= 0 && p < pages) drawTextPage(c, p, 0);
        return bm;
    }

    private void beginSimDrag(float dx, float dy, int dir) {
        simDir = dir;
        simDx = dx;
        simDy = dy;
        recycleSimBitmaps();
        simOld = renderPageBitmap(page);
        simNew = renderPageBitmap(page + simDir);
        simP = 0f;
        simDragging = true;
    }

    private void updateSimDrag(float dx, float dy) {
        simDx = dx;
        simDy = dy;
        int w = getWidth();
        if (w <= 0) return;
        simP = Math.min(1f, Math.abs(dx) / (0.55f * w));
        invalidate();
    }

    private void recycleSimBitmaps() {
        if (simOld != null) {
            try { simOld.recycle(); } catch (Throwable ignored) {}
            simOld = null;
        }
        if (simNew != null) {
            try { simNew.recycle(); } catch (Throwable ignored) {}
            simNew = null;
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
        if (simOld == null || simP <= 0.0001f) {
            drawTextPage(canvas, page, 0);
            return;
        }
        boolean next = simDir >= 0;
        float p = simP;
        float base = next ? w * (1f - p) : w * p;
        // 仿书页：左边缘是书脊，页翻动时左上/左下角固定；拖动的竖向分量让折线倾斜
        float tilt = Math.max(-1f, Math.min(1f, simDy / Math.max(1f, Math.abs(simDx))));
        float spread = tilt * 0.40f * w * Math.min(1f, 3f * p) * Math.min(1f, 3f * (1f - p));
        spread = Math.max(-base * 0.95f, Math.min(base * 0.95f, spread));
        float xTop = Math.max(0f, Math.min(w, next ? base - spread : base + spread));
        float xBot = Math.max(0f, Math.min(w, next ? base + spread : base - spread));

        // 折线从 (xTop,0) 到 (xBot,h)，法向量指向揭开的区域
        float fdx = xBot - xTop;
        float flen = (float) Math.sqrt(fdx * fdx + (float) h * h);
        float nx = next ? h / flen : -h / flen;
        float ny = next ? -fdx / flen : fdx / flen;
        float c = nx * xTop; // ny*0 = 0
        float flapW = 0.38f * p * w;
        float cEdge = c + flapW;

        // 目标页
        if (simNew != null) {
            int sc = canvas.save();
            canvas.clipPath(halfPlanePath(nx, ny, cEdge, true));
            canvas.drawBitmap(simNew, 0, 0, null);
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
            float shW = Math.min(140f, w * 0.13f);
            sh.setShader(new LinearGradient(cEdge * nx, cEdge * ny,
                    (cEdge - shW) * nx, (cEdge - shW) * ny,
                    0x55000000, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawPaint(sh);
            canvas.restoreToCount(sc);
        }

        // 当前页未翻起部分
        int sc2 = canvas.save();
        canvas.clipPath(halfPlanePath(nx, ny, c, false));
        canvas.drawBitmap(simOld, 0, 0, null);
        canvas.restoreToCount(sc2);

        // 翻起的背面：把当前页最靠外侧的一条镜像折到折线旁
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
        float d = 1f - 2f * ny * ny;
        float tx = 2f * axis * nx;
        float ty = 2f * axis * ny;
        Matrix m = new Matrix();
        m.setValues(new float[]{a, b, tx, b, d, ty, 0f, 0f, 1f});
        canvas.concat(m);
        canvas.drawBitmap(simOld, 0, 0, null);
        canvas.restoreToCount(sc3);

        // 背面阴影
        int sc4 = canvas.save();
        canvas.clipPath(bandPath(nx, ny, c, cEdge));
        Paint grad = new Paint(Paint.ANTI_ALIAS_FLAG);
        grad.setShader(new LinearGradient(c * nx, c * ny,
                cEdge * nx, cEdge * ny,
                0x33000000, 0x88000000, Shader.TileMode.CLAMP));
        canvas.drawPaint(grad);
        canvas.restoreToCount(sc4);
    }

    private void animateSim(final float target, final boolean doTurn) {
        if (simAnim != null) simAnim.cancel();
        simAnim = ValueAnimator.ofFloat(simP, target);
        simAnim.setDuration(220);
        simAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                simP = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        simAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                animating = false;
                simDragging = false;
                if (doTurn) {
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
        simDx = dir > 0 ? -1f : 1f;
        simDy = 0f;
        recycleSimBitmaps();
        simOld = renderPageBitmap(page);
        simNew = renderPageBitmap(page + dir);
        simP = 0f;
        simDragging = true;
        animateSim(1f, true);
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
                        beginSimDrag(dx, dy, dir);
                    }
                    if (dragging && simDragging) {
                        updateSimDrag(dx, dy);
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
                        boolean turn = e.getActionMasked() != MotionEvent.ACTION_CANCEL && simP > 0.15f;
                        animateSim(turn ? 1f : 0f, turn);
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
