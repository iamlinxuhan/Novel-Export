package com.novel.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class ReaderActivity extends Activity {

    static final String PREFS = "read";

    Book book;
    int index = 0;
    int mode = 0;      // 0 scroll(上下), 1 horizontal(左右), 2 cover(覆盖), 3 simulation(仿真)
    float fontSize = 18f;
    int fontFamily = 0;
    float lineMult = 1.45f;
    boolean eye = false;
    int topTrans = 35;
    int bottomTrans = 35;
    int theme = 0;
    int themeBg = 0xFF121212;
    int themeText = 0xFFE6E6E6;
    int themeBar = 0xFF0E0E0E;

    FrameLayout root;
    ImageView bgView;
    ScrollView scrollView;
    LinearLayout scrollContent;
    PageView pageView;
    LinearLayout topBar, bottomBar;
    TextView topTitle;
    int firstAppended = -1;
    int lastAppended = -1;
    final List<Integer> shownChapters = new ArrayList<Integer>();
    boolean prepending = false;
    boolean restoringScroll = false;
    int scrollGen = 0;
    android.view.ViewTreeObserver.OnPreDrawListener initPreDraw;
    android.view.ViewTreeObserver.OnPreDrawListener prependPreDraw;
    View tint;
    Bitmap bgBitmap;

    final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra("book");
        book = Store.BY_ID.get(id);
        if (book == null) {
            try {
                Store.scanFast(this);
            } catch (Throwable ignored) {
            }
            book = Store.BY_ID.get(id);
        }
        if (book == null || book.count() == 0) {
            finish();
            return;
        }
        if (book.locked) {
            Toast.makeText(this, book.lockMsg, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        mode = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("mode", 1);
        fontSize = getSharedPreferences(PREFS, MODE_PRIVATE).getFloat("font", 18f);
        fontFamily = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("fontFamily", 0);
        lineMult = getSharedPreferences(PREFS, MODE_PRIVATE).getFloat("lineMult", 1.45f);
        eye = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("eye", false);
        topTrans = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("topTrans", 35);
        bottomTrans = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("bottomTrans", 35);
        theme = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("theme", 0);
        if (theme == 1) {
            themeBg = 0xFFF5EFE0;
            themeText = 0xFF2B2B2B;
            themeBar = 0xFFE9DFC7;
        } else if (theme == 2) {
            themeBg = 0xFFCFE8CF;
            themeText = 0xFF1F2E1F;
            themeBar = 0xFFC2DCC2;
        } else if (theme == 3) {
            themeBg = 0xFF121212;
            themeText = 0xFFE6E6E6;
            themeBar = 0xCC000000;
        }

        buildUi();

        if (book.lazy) {
            topTitle.setText("正在加载目录…");
            new Thread(new Runnable() {
                public void run() {
                    Store.ensureFanqieChapters(book);
                    ui.post(new Runnable() {
                        public void run() {
                            if (book.count() == 0) {
                                toast("没有可读章节");
                                finish();
                                return;
                            }
                            openInitial();
                        }
                    });
                }
            }).start();
            return;
        }

        openInitial();
    }

    boolean isDownloaded(int i) {
        if (i < 0 || i >= book.chapters.size()) return false;
        Book.Chapter c = book.chapters.get(i);
        return c.file != null && c.file.isFile();
    }

    int nearestDownloaded(int idx) {
        int n = book.chapters.size();
        if (n == 0) return -1;
        idx = Math.max(0, Math.min(idx, n - 1));
        if (isDownloaded(idx)) return idx;
        for (int d = 1; d < n; d++) {
            if (idx - d >= 0 && isDownloaded(idx - d)) return idx - d;
            if (idx + d < n && isDownloaded(idx + d)) return idx + d;
        }
        return -1;
    }

    void openInitial() {
        int[] pos = Store.loadProgress(this, book.id);
        int idx = Math.max(0, Math.min(pos[0], book.chapters.size() - 1));
        int savedPage = pos.length > 1 ? pos[1] : 0;
        int savedScroll = pos.length > 2 ? pos[2] : 0;
        int nd = nearestDownloaded(idx);
        if (nd < 0) {
            toast("没有已下载章节");
            finish();
            return;
        }
        if (nd != idx) {
            savedPage = 0;
            savedScroll = 0;
        }
        index = nd;
        showChapter(nd, savedPage, savedScroll);
    }

    int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(themeBg);

        bgView = new ImageView(this);
        bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgView.setVisibility(theme == 3 ? View.VISIBLE : View.GONE);
        root.addView(bgView, new FrameLayout.LayoutParams(-1, -1));

        // 半透明遮罩：在背景图之上、正文之下
        View scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setVisibility(theme == 3 ? View.VISIBLE : View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        tint = new View(this);
        tint.setBackgroundColor(0x33FF9800);
        tint.setVisibility(eye ? View.VISIBLE : View.GONE);
        root.addView(tint, new FrameLayout.LayoutParams(-1, -1));

        scrollView = new VScroll(this);
        scrollView.setFillViewport(true);
        scrollContent = new LinearLayout(this);
        scrollContent.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(scrollContent, new ViewGroup.LayoutParams(-1, -2));
        scrollView.setPadding(0, dp(54), 0, dp(54));
        root.addView(scrollView, new FrameLayout.LayoutParams(-1, -1));

        pageView = new PageView(this);
        pageView.setListener(new PageView.Listener() {
            public void onNextChapter() {
                if (index + 1 < book.count()) showChapter(index + 1);
                else toast("已是最后一章");
            }

            public void onPrevChapter() {
                if (index > 0) showChapter(index - 1);
                else toast("已是第一章");
            }
        });
        root.addView(pageView, new FrameLayout.LayoutParams(-1, -1));
        pageView.setBars(dp(54), dp(54));
        pageView.setTextColor(themeText);

        // 顶栏
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor((themeBar & 0x00FFFFFF) | 0xA6000000);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(6), dp(6), dp(6));

        Button back = new Button(this);
        back.setText("‹");
        back.setTextSize(20);
        back.setTextColor(themeText);
        back.setBackgroundColor(0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        topTitle = new TextView(this);
        topTitle.setTextSize(13);
        topTitle.setTextColor(themeText);
        topTitle.setSingleLine(true);
        topTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topBar.addView(topTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        Button exp = new Button(this);
        exp.setText("导出");
        exp.setTextSize(12);
        exp.setTextColor(0xFFFF6B35);
        exp.setBackgroundColor(0);
        exp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doExport();
            }
        });
        topBar.addView(exp, new LinearLayout.LayoutParams(dp(48), dp(40)));

        Button minus = new Button(this);
        minus.setText("A-");
        minus.setTextSize(12);
        minus.setTextColor(themeText);
        minus.setBackgroundColor(0);
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                changeFont(-1);
            }
        });
        Button plus = new Button(this);
        plus.setText("A+");
        plus.setTextSize(12);
        plus.setTextColor(themeText);
        plus.setBackgroundColor(0);
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                changeFont(1);
            }
        });
        topBar.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        topBar.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(40)));
        root.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // 底栏
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(themeBar);
        bottomBar.setPadding(dp(4), dp(6), dp(4), dp(6));

        bottomBar.addView(barButton("上一章", new View.OnClickListener() {
            public void onClick(View v) {
                if (index > 0) showChapter(index - 1);
                else toast("已是第一章");
            }
        }));
        bottomBar.addView(barButton("目录", new View.OnClickListener() {
            public void onClick(View v) {
                showToc();
            }
        }));
        bottomBar.addView(barButton("下一章", new View.OnClickListener() {
            public void onClick(View v) {
                if (index + 1 < book.count()) showChapter(index + 1);
                else toast("已是最后一章");
            }
        }));
        bottomBar.addView(barButton("设置", new View.OnClickListener() {
            public void onClick(View v) {
                showSettingsPanel();
            }
        }));
        root.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        applyBarAlpha();

        // 背景图
        String bg = getSharedPreferences(PREFS, MODE_PRIVATE).getString("bg", "");
        if (bg != null && bg.length() > 0) {
            File f = new File(bg);
            if (f.isFile()) {
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) {
                    bgBitmap = bm;
                    bgView.setImageBitmap(bm);
                }
            }
        }
        pageView.setPageBackground(themeBg, bgBitmap, theme == 3 ? 0x99000000 : 0);
        // 确保工具栏在最上层
        root.bringChildToFront(topBar);
        root.bringChildToFront(bottomBar);

        setContentView(root);
        applyFullscreen();
        applyMode();
    }

    Button barButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(themeText);
        b.setBackgroundColor(0);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        return b;
    }

    String modeLabel() {
        if (mode == 0) return "上下";
        if (mode == 1) return "左右";
        if (mode == 2) return "覆盖";
        return "仿真";
    }

    void applyBarAlpha() {
        int base = themeBar & 0x00FFFFFF;
        topBar.setBackgroundColor((alpha(topTrans) << 24) | base);
        bottomBar.setBackgroundColor((alpha(bottomTrans) << 24) | base);
    }

    int alpha(int trans) {
        return (int) (255 * (100 - trans) / 100f);
    }

    android.graphics.Typeface typeface() {
        if (fontFamily == 1) return android.graphics.Typeface.SERIF;
        if (fontFamily == 2) return android.graphics.Typeface.MONOSPACE;
        return android.graphics.Typeface.DEFAULT;
    }

    void applySettings() {
        pageView.setTypeface(typeface());
        pageView.setLineMult(lineMult);
        pageView.setFontSize(fontSize);
        if (tint != null) tint.setVisibility(eye ? View.VISIBLE : View.GONE);
        if (mode == 0) buildScroll(index);
    }

    void applyMode() {
        if (mode == 0) {
            pageView.setVisibility(View.GONE);
            scrollView.setVisibility(View.VISIBLE);
            buildScroll(index);
        } else {
            scrollView.setVisibility(View.GONE);
            pageView.setVisibility(View.VISIBLE);
            pageView.setMode(mode == 2 ? PageView.MODE_COVER
                    : (mode == 3 ? PageView.MODE_SIMULATION : PageView.MODE_HORIZONTAL));
            pageView.setTypeface(typeface());
            pageView.setLineMult(lineMult);
            pageView.setFontSize(fontSize);
            loadPaged(index);
        }
    }

    void loadPaged(final int idx) {
        loadPaged(idx, 0);
    }

    void loadPaged(final int idx, final int initialPage) {
        new Thread(new Runnable() {
            public void run() {
                final String text;
                try {
                    text = Store.chapterText(book, idx);
                } catch (Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            toast("读取失败：" + t);
                        }
                    });
                    return;
                }
                final String title = (idx >= 0 && idx < book.chapters.size())
                        ? book.chapters.get(idx).title : "";
                ui.post(new Runnable() {
                    public void run() {
                        if (index != idx) return;
                        pageView.setText(prepare(title, text));
                        if (initialPage > 0) pageView.setPage(initialPage);
                        updateTop();
                    }
                });
            }
        }).start();
    }

    SpannableStringBuilder prepare(String title, String text) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (title != null && title.length() > 0) {
            sb.append(title).append("\n\n");
            sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (String line : text.split("\n")) {
            String t = line.replace('\u3000', ' ').trim();
            if (t.length() > 0) sb.append("\u3000\u3000").append(t).append("\n");
        }
        return sb;
    }

    void buildScroll(int idx) {
        buildScroll(idx, 0);
    }

    void clearScrollListeners() {
        android.view.ViewTreeObserver vto = scrollContent.getViewTreeObserver();
        if (initPreDraw != null && vto.isAlive()) vto.removeOnPreDrawListener(initPreDraw);
        if (prependPreDraw != null && vto.isAlive()) vto.removeOnPreDrawListener(prependPreDraw);
        initPreDraw = null;
        prependPreDraw = null;
    }

    void buildScroll(int idx, int initialScroll) {
        scrollGen++;
        final int gen = scrollGen;
        clearScrollListeners();
        restoringScroll = true;
        prepending = false;
        scrollContent.removeAllViews();
        shownChapters.clear();
        firstAppended = -1;
        lastAppended = -1;
        // 预先在顶部放上一章，向下滑动即可无缝进入上一章
        int prev = idx - 1;
        while (prev >= 0 && !isDownloaded(prev)) prev--;
        if (prev >= 0) {
            shownChapters.add(prev);
            firstAppended = prev;
            scrollContent.addView(buildChapterView(prev));
        }
        final TextView first = buildChapterView(idx);
        shownChapters.add(idx);
        if (firstAppended < 0) firstAppended = idx;
        lastAppended = idx;
        scrollContent.addView(first);
        scrollView.scrollTo(0, 0);
        final int restore = initialScroll;
        initPreDraw = new android.view.ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                scrollContent.getViewTreeObserver().removeOnPreDrawListener(this);
                if (initPreDraw == this) initPreDraw = null;
                if (gen != scrollGen) return true;
                scrollView.scrollTo(0, Math.max(0, first.getTop() + restore));
                restoringScroll = false;
                syncScrollIndex();
                return true;
            }
        };
        scrollContent.getViewTreeObserver().addOnPreDrawListener(initPreDraw);
        updateTop();
    }

    TextView buildChapterView(final int idx) {
        final TextView t = new TextView(this);
        t.setTextSize(fontSize);
        t.setTypeface(typeface());
        t.setTextColor(themeText);
        t.setLineSpacing(dp(6), lineMult);
        t.setPadding(dp(22), dp(18), dp(22), dp(18));
        try {
            Book.Chapter ch2 = book.chapters.get(idx);
            String text = ch2.file == null ? "" : Store.chapterText(book, idx);
            String title = ch2.title;
            t.setText(prepare(title, ch2.file == null ? "（该章未下载）" : text));
        } catch (Throwable e) {
            t.setText("读取失败：" + e);
        }
        return t;
    }

    void addChapterView(final int idx) {
        if (idx < 0 || idx >= book.chapters.size()) return;
        if (firstAppended < 0) firstAppended = idx;
        lastAppended = idx;
        shownChapters.add(idx);
        scrollContent.addView(buildChapterView(idx));
    }

    void prependChapterView(final int idx) {
        if (idx < 0 || idx >= book.chapters.size()) return;
        final int gen = scrollGen;
        final int oldScroll = scrollView.getScrollY();
        final int oldHeight = scrollContent.getHeight();
        shownChapters.add(0, idx);
        firstAppended = idx;
        scrollContent.addView(buildChapterView(idx), 0);
        if (prependPreDraw != null) {
            android.view.ViewTreeObserver vto = scrollContent.getViewTreeObserver();
            if (vto.isAlive()) vto.removeOnPreDrawListener(prependPreDraw);
            prependPreDraw = null;
        }
        prependPreDraw = new android.view.ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                scrollContent.getViewTreeObserver().removeOnPreDrawListener(this);
                if (prependPreDraw == this) prependPreDraw = null;
                prepending = false;
                if (gen != scrollGen) return true;
                int delta = scrollContent.getHeight() - oldHeight;
                if (delta != 0) scrollView.scrollTo(0, Math.max(0, oldScroll + delta));
                syncScrollIndex();
                return true;
            }
        };
        scrollContent.getViewTreeObserver().addOnPreDrawListener(prependPreDraw);
    }

    int[] currentScrollPosition() {
        int n = scrollContent.getChildCount();
        if (n == 0 || shownChapters.size() != n) return null;
        int y = scrollView.getScrollY();
        int ci = n - 1;
        for (int i = 0; i < n; i++) {
            View v = scrollContent.getChildAt(i);
            if (y < v.getBottom()) {
                ci = i;
                break;
            }
        }
        View v = scrollContent.getChildAt(ci);
        int offset = y - v.getTop();
        return new int[]{shownChapters.get(ci), offset};
    }

    void syncScrollIndex() {
        if (mode != 0) return;
        int[] p = currentScrollPosition();
        if (p == null) return;
        if (p[0] != index) {
            index = p[0];
            updateTop();
        }
    }

    void saveCurrentProgress() {
        if (book == null) return;
        if (mode == 0) {
            int[] p = currentScrollPosition();
            if (p != null) Store.saveProgress(this, book.id, p[0], 0, p[1]);
            else Store.saveProgress(this, book.id, index, 0, 0);
        } else {
            Store.saveProgress(this, book.id, index,
                    pageView != null ? pageView.getPage() : 0, 0);
        }
    }

    class VScroll extends ScrollView {
        VScroll(Context c) {
            super(c);
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldt, int oldb) {
            super.onScrollChanged(l, t, oldt, oldb);
            if (restoringScroll) return;
            int h = getHeight();
            if (t < dp(320)) onScrollNearTop();
            View child = getChildAt(0);
            if (child != null && child.getHeight() - (t + h) < dp(320)) {
                onScrollNearBottom();
            }
            syncScrollIndex();
        }
    }

    void onScrollNearTop() {
        if (mode != 0 || prepending || restoringScroll) return;
        int p = firstAppended - 1;
        while (p >= 0 && !isDownloaded(p)) p--;
        if (p < 0) return;
        prepending = true;
        prependChapterView(p);
    }

    void onScrollNearBottom() {
        if (mode != 0 || restoringScroll) return;
        if (lastAppended + 1 < book.count()) {
            addChapterView(lastAppended + 1);
        }
    }

    void changeFont(int delta) {
        fontSize = Math.max(12f, Math.min(30f, fontSize + delta));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat("font", fontSize).apply();
        if (mode == 0) {
            buildScroll(index);
        } else {
            pageView.setFontSize(fontSize);
        }
    }

    void showChapter(final int idx) {
        showChapter(idx, 0, 0);
    }

    void showChapter(final int idx, final int initialPage, final int initialScroll) {
        if (book.chapters.isEmpty()) {
            if (book.lazy) {
                toast("正在加载目录…");
                new Thread(new Runnable() {
                    public void run() {
                        Store.ensureFanqieChapters(book);
                        ui.post(new Runnable() {
                            public void run() {
                                showChapter(idx);
                            }
                        });
                    }
                }).start();
            } else {
                toast("章节加载失败");
            }
            return;
        }
        if (idx < 0 || idx >= book.chapters.size()) return;
        Book.Chapter cc = book.chapters.get(idx);
        if (cc.file == null || !cc.file.isFile()) {
            toast("该章未下载，请先在原 App 里下载后再试");
            return;
        }
        index = idx;
        if (mode == 0) {
            buildScroll(idx, initialScroll);
        } else {
            loadPaged(idx, initialPage);
        }
        Store.saveProgress(this, book.id, idx,
                mode == 0 ? 0 : initialPage, mode == 0 ? initialScroll : 0);
    }

    void updateTop() {
        if (book.chapters.isEmpty() || index < 0 || index >= book.chapters.size()) {
            topTitle.setText(book.name);
            return;
        }
        String ch = book.chapters.get(index).title;
        topTitle.setText(book.name + "  ·  " + ch + "  (" + (index + 1) + "/" + book.chapters.size() + ")");
    }

    void doExport() {
        int f = getSharedPreferences("app", MODE_PRIVATE).getInt("exportFmt", 0);
        if (f != 0) {
            exportAs(f == 2);
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("导出格式")
                .setItems(new String[]{"TXT 文本 (.txt)", "EPUB 电子书 (.epub)"}, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        exportAs(which == 1);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    void exportAs(final boolean epub) {
        toast("正在导出…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final String path = epub
                            ? Store.exportEpub(ReaderActivity.this, book)
                            : Store.exportBook(ReaderActivity.this, book);
                    ui.post(new Runnable() {
                        public void run() {
                            toast(path != null ? "已导出：" + path : "导出失败");
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            toast("导出失败：" + t);
                        }
                    });
                }
            }
        }).start();
    }

    interface Pick {
        void onPick(int value);
    }

    interface Fmt {
        String fmt(int value);
    }

    interface RangePick {
        void onValue(int value);
    }

    // ---- 设置面板：底部浮层（半透明磨砂 + 滑入滑出）----
    FrameLayout settingsHost;
    int panelText = 0xFFEEEEEE, panelSub = 0xFFAAAAAA, panelChip = 0xFF2A2A2A;

    void showSettingsPanel() {
        if (settingsHost != null) return;
        showOverlay(buildSettingsPanel());
    }

    void showOverlay(final View panel) {
        settingsHost = new FrameLayout(this);
        View dim = new View(this);
        dim.setBackgroundColor(0x66000000);
        dim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeSettings();
            }
        });
        settingsHost.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        settingsHost.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.addView(settingsHost, new FrameLayout.LayoutParams(-1, -1));
        topBar.setVisibility(View.GONE);
        bottomBar.setVisibility(View.GONE);
        applyBlur();
        panel.post(new Runnable() {
            public void run() {
                int h = panel.getHeight();
                if (h <= 0) h = dp(480);
                panel.setTranslationY(h);
                panel.animate().translationY(0).setDuration(220)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
        });
    }

    void rebuildSettings() {
        if (settingsHost == null) return;
        View old = settingsHost.getChildAt(1);
        settingsHost.removeView(old);
        View panel = buildSettingsPanel();
        settingsHost.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    void closeSettings() {
        if (settingsHost == null) return;
        final FrameLayout host = settingsHost;
        settingsHost = null;
        View panel = host.getChildAt(1);
        if (panel == null) {
            root.removeView(host);
            clearBlur();
            return;
        }
        panel.animate().translationY(Math.max(panel.getHeight(), dp(200))).setDuration(180)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(new Runnable() {
                    public void run() {
                        root.removeView(host);
                        clearBlur();
                        topBar.setVisibility(View.VISIBLE);
                        bottomBar.setVisibility(View.VISIBLE);
                    }
                }).start();
    }

    void applyBlur() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                Class<?> tileMode = Class.forName("android.graphics.Shader$TileMode");
                Object clamp = null;
                Object[] consts = tileMode.getEnumConstants();
                if (consts != null) {
                    for (Object o : consts) if ("CLAMP".equals(String.valueOf(o))) clamp = o;
                }
                Class<?> re = Class.forName("android.graphics.RenderEffect");
                Object eff = re.getMethod("createBlurEffect", float.class, float.class, tileMode)
                        .invoke(null, 18f, 18f, clamp);
                java.lang.reflect.Method set = android.view.View.class.getMethod("setRenderEffect", re);
                set.invoke(scrollView, eff);
                set.invoke(pageView, eff);
            }
        } catch (Throwable ignored) {
        }
    }

    void clearBlur() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                Class<?> re = Class.forName("android.graphics.RenderEffect");
                java.lang.reflect.Method set = android.view.View.class.getMethod("setRenderEffect", re);
                set.invoke(scrollView, new Object[]{null});
                set.invoke(pageView, new Object[]{null});
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        if (settingsHost != null) {
            closeSettings();
            return;
        }
        super.onBackPressed();
    }

    View buildSettingsPanel() {
        boolean light = theme == 1 || theme == 2;
        panelText = light ? 0xFF2B2B2B : 0xFFEEEEEE;
        panelSub = light ? 0xFF7A6F58 : 0xFFAAAAAA;
        panelChip = light ? 0xFFDDD3BC : 0xFF2A2A2A;
        int panelBg = light ? 0xCCF5EFE0 : 0xCC1E1E1E;

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(panelBg);
        v.setPadding(dp(16), dp(8), dp(16), dp(14));

        // 字号
        v.addView(sliderRow("字号", 24, (int) fontSize - 12, new Fmt() {
            public String fmt(int value) {
                return String.valueOf(value + 12);
            }
        }, new RangePick() {
            public void onValue(int value) {
                fontSize = value + 12;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat("font", fontSize).apply();
                applySettings();
            }
        }));

        // 行距
        v.addView(sliderRow("行距", 160, Math.round((lineMult - 1f) * 100), new Fmt() {
            public String fmt(int value) {
                return String.format(java.util.Locale.US, "%.2f", (value + 100) / 100f);
            }
        }, new RangePick() {
            public void onValue(int value) {
                lineMult = (value + 100) / 100f;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat("lineMult", lineMult).apply();
                applySettings();
            }
        }));

        // 顶部透明度
        v.addView(sliderRow("顶部透明度", 100, topTrans, new Fmt() {
            public String fmt(int value) {
                return value + "%";
            }
        }, new RangePick() {
            public void onValue(int value) {
                topTrans = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("topTrans", value).apply();
                applyBarAlpha();
            }
        }));

        // 底部透明度
        v.addView(sliderRow("底部透明度", 100, bottomTrans, new Fmt() {
            public String fmt(int value) {
                return value + "%";
            }
        }, new RangePick() {
            public void onValue(int value) {
                bottomTrans = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("bottomTrans", value).apply();
                applyBarAlpha();
            }
        }));

        // 字体
        v.addView(choiceRow("字体", new String[]{"默认", "衬线", "等宽"}, new int[]{0, 1, 2}, fontFamily, new Pick() {
            public void onPick(int value) {
                fontFamily = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("fontFamily", value).apply();
                applySettings();
                rebuildSettings();
            }
        }));

        // 主题
        v.addView(choiceRow("主题", new String[]{"深色", "纸色", "护眼", "图片"}, new int[]{0, 1, 2, 3}, theme, new Pick() {
            public void onPick(int value) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("theme", value).apply();
                recreate();
            }
        }));

        // 背景
        LinearLayout rowBg = new LinearLayout(this);
        rowBg.setOrientation(LinearLayout.HORIZONTAL);
        rowBg.setGravity(Gravity.CENTER_VERTICAL);
        rowBg.setPadding(0, dp(8), 0, dp(8));
        rowBg.addView(label("背景"));
        Button bgSet = new Button(this);
        bgSet.setText("选择图片");
        bgSet.setTextColor(panelText);
        bgSet.setBackgroundColor(panelChip);
        bgSet.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                closeSettings();
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, 1002);
            }
        });
        rowBg.addView(bgSet, new LinearLayout.LayoutParams(0, dp(40), 1f));
        Button bgClear = new Button(this);
        bgClear.setText("默认");
        bgClear.setTextColor(panelText);
        bgClear.setBackgroundColor(panelChip);
        bgClear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("bg").putInt("theme", 0).apply();
                recreate();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        clp.leftMargin = dp(6);
        rowBg.addView(bgClear, clp);
        v.addView(rowBg);

        // 护眼
        v.addView(choiceRow("护眼", new String[]{"关闭", "开启"}, new int[]{0, 1}, eye ? 1 : 0, new Pick() {
            public void onPick(int value) {
                eye = value == 1;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("eye", eye).apply();
                applySettings();
                rebuildSettings();
            }
        }));

        // 翻页
        v.addView(choiceRow("翻页", new String[]{"上下", "左右", "覆盖", "仿真"}, new int[]{0, 1, 2, 3}, mode, new Pick() {
            public void onPick(int value) {
                mode = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("mode", mode).apply();
                applyMode();
                closeSettings();
            }
        }));

        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        return sv;
    }

    LinearLayout choiceRow(String title, String[] names, int[] values, int current, final Pick p) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(label(title));
        for (int i = 0; i < names.length; i++) {
            final int v = values[i];
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(13);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setTextColor(v == current ? 0xFFFFFFFF : panelText);
            t.setBackgroundColor(v == current ? 0xFFFF6B35 : panelChip);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    p.onPick(v);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = i == 0 ? 0 : dp(6);
            row.addView(t, lp);
        }
        return row;
    }

    LinearLayout sliderRow(String title, int max, int progress, final Fmt fmt, final RangePick p) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        row.addView(label(title));
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setProgressTintList(ColorStateList.valueOf(0xFFFF6B35));
        sb.setThumbTintList(ColorStateList.valueOf(0xFFFF6B35));
        final TextView val = new TextView(this);
        val.setText(fmt.fmt(progress));
        val.setTextSize(13);
        val.setTextColor(panelText);
        val.setGravity(Gravity.CENTER);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                val.setText(fmt.fmt(v));
                if (fromUser) p.onValue(v);
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(val, new LinearLayout.LayoutParams(dp(46), -2));
        return row;
    }

    TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(panelSub);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(84), -2));
        return t;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1002 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                java.io.File f = new java.io.File(getFilesDir(), "reader_bg.img");
                Store.copy(in, f);
                in.close();
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("bg", f.getAbsolutePath())
                        .putInt("theme", 3).apply();
                toast("背景已设置");
                recreate();
            } catch (Throwable t) {
                toast("设置失败：" + t);
            }
        }
    }

    void showToc() {
        if (settingsHost != null) return;
        if (book.chapters.isEmpty()) {
            if (book.lazy) {
                toast("目录加载中…");
                new Thread(new Runnable() {
                    public void run() {
                        Store.ensureFanqieChapters(book);
                        ui.post(new Runnable() {
                            public void run() {
                                showToc();
                            }
                        });
                    }
                }).start();
            } else {
                toast("目录加载失败");
            }
            return;
        }
        boolean light = theme == 1 || theme == 2;
        int pbg = light ? 0xA6F5EFE0 : 0xA61E1E1E;
        int ptext = light ? 0xFF2B2B2B : 0xFFEEEEEE;
        int curColor = 0xFFFF6B35;
        int normal = light ? 0xFF2B2B2B : 0xFFDDDDDD;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(pbg);
        panel.setPadding(dp(16), dp(10), dp(16), dp(12));
        TextView ttl = new TextView(this);
        ttl.setText("目录 · " + book.count() + " 章");
        ttl.setTextSize(15);
        ttl.setTextColor(ptext);
        ttl.setPadding(0, dp(4), 0, dp(8));
        panel.addView(ttl);
        final android.widget.ListView lv = new android.widget.ListView(this);
        lv.setBackgroundColor(0);
        lv.setDividerHeight(0);
        lv.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return book.chapters.size(); }
            public Object getItem(int p) { return book.chapters.get(p); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View convert, ViewGroup parent) {
                boolean light2 = theme == 1 || theme == 2;
                Book.Chapter tc = book.chapters.get(p);
                TextView t = new TextView(ReaderActivity.this);
                t.setText(tc.title + (tc.file == null ? "  （未下载）" : ""));
                t.setTextSize(14);
                if (p == index) t.setTextColor(0xFFFF6B35);
                else if (tc.file == null) t.setTextColor(light2 ? 0xFF999999 : 0xFF777777);
                else t.setTextColor(light2 ? 0xFF2B2B2B : 0xFFDDDDDD);
                t.setPadding(dp(4), dp(12), dp(4), dp(12));
                return t;
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                showChapter(pos);
                closeSettings();
            }
        });
        panel.addView(lv, new LinearLayout.LayoutParams(-1, dp(440)));
        // 打开目录时自动定位到当前阅读章节，并把它显示在列表顶部
        final int cur = Math.max(0, Math.min(index, Math.max(0, book.chapters.size() - 1)));
        lv.post(new Runnable() {
            public void run() {
                lv.setSelectionFromTop(cur, 0);
            }
        });
        showOverlay(panel);
    }

    void applyFullscreen() {
        try {
            Window w = getWindow();
            View decor = w.getDecorView();
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                try {
                    Object controller = View.class.getMethod("getWindowInsetsController").invoke(decor);
                    if (controller != null) {
                        Class<?> wic = Class.forName("android.view.WindowInsetsController");
                        Class<?> type = Class.forName("android.view.WindowInsets$Type");
                        int nav = (Integer) type.getMethod("navigationBars").invoke(null);
                        wic.getMethod("hide", int.class).invoke(controller, nav);
                        wic.getMethod("setSystemBarsBehavior", int.class).invoke(controller, 2);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyFullscreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFullscreen();
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveCurrentProgress();
    }
}
