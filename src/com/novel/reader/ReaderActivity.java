package com.novel.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

public class ReaderActivity extends Activity {

    static final String PREFS = "read";

    Book book;
    int index = 0;
    int mode = 0;      // 0 scroll, 1 horizontal, 2 simulation
    float fontSize = 18f;

    FrameLayout root;
    ImageView bgView;
    ScrollView scrollView;
    LinearLayout scrollContent;
    PageView pageView;
    LinearLayout topBar, bottomBar;
    TextView topTitle;
    boolean barsVisible = true;
    int lastAppended = -1;

    final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra("book");
        book = Store.BY_ID.get(id);
        if (book == null) {
            try {
                Store.scan(this);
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
                            int[] pos = Store.loadProgress(ReaderActivity.this, book.id);
                            index = Math.max(0, Math.min(pos[0], book.count() - 1));
                            showChapter(index);
                        }
                    });
                }
            }).start();
            return;
        }

        int[] pos = Store.loadProgress(this, book.id);
        index = Math.max(0, Math.min(pos[0], book.count() - 1));
        showChapter(index);
    }

    int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF121212);

        bgView = new ImageView(this);
        bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgView, new FrameLayout.LayoutParams(-1, -1));

        // 半透明遮罩：在背景图之上、正文之下
        View scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        scrollView = new VScroll(this);
        scrollView.setFillViewport(true);
        scrollContent = new LinearLayout(this);
        scrollContent.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(scrollContent, new ViewGroup.LayoutParams(-1, -2));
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

            public void onTapCenter() {
                toggleBars();
            }
        });
        root.addView(pageView, new FrameLayout.LayoutParams(-1, -1));

        // 顶栏
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0xCC000000);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(6), dp(6), dp(6));

        Button back = new Button(this);
        back.setText("‹");
        back.setTextSize(20);
        back.setTextColor(0xFFFFFFFF);
        back.setBackgroundColor(0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        topTitle = new TextView(this);
        topTitle.setTextSize(13);
        topTitle.setTextColor(0xFFBBBBBB);
        topTitle.setSingleLine(true);
        topTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topBar.addView(topTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        Button minus = new Button(this);
        minus.setText("A-");
        minus.setTextSize(12);
        minus.setTextColor(0xFFFFFFFF);
        minus.setBackgroundColor(0);
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                changeFont(-1);
            }
        });
        Button plus = new Button(this);
        plus.setText("A+");
        plus.setTextSize(12);
        plus.setTextColor(0xFFFFFFFF);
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
        bottomBar.setBackgroundColor(0xCC000000);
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
        bottomBar.addView(barButton(modeLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                mode = (mode + 1) % 3;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("mode", mode).apply();
                applyMode();
            }
        }));
        root.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // 背景图
        String bg = getSharedPreferences(PREFS, MODE_PRIVATE).getString("bg", "");
        if (bg != null && bg.length() > 0) {
            File f = new File(bg);
            if (f.isFile()) {
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) bgView.setImageBitmap(bm);
            }
        }
        // 确保工具栏在最上层
        root.bringChildToFront(topBar);
        root.bringChildToFront(bottomBar);

        setContentView(root);
        applyMode();
    }

    Button barButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(0xFFEEEEEE);
        b.setBackgroundColor(0);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        return b;
    }

    String modeLabel() {
        if (mode == 0) return "滚动";
        if (mode == 1) return "左右";
        return "仿真";
    }

    void applyMode() {
        if (mode == 0) {
            pageView.setVisibility(View.GONE);
            scrollView.setVisibility(View.VISIBLE);
            buildScroll(index);
        } else {
            scrollView.setVisibility(View.GONE);
            pageView.setVisibility(View.VISIBLE);
            pageView.setMode(mode == 2 ? PageView.MODE_SIMULATION : PageView.MODE_HORIZONTAL);
            pageView.setFontSize(fontSize);
            loadPaged(index);
        }
        // 更新底栏第四个按钮文字
        try {
            Button b = (Button) bottomBar.getChildAt(3);
            b.setText(modeLabel());
        } catch (Throwable ignored) {
        }
    }

    void loadPaged(final int idx) {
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
                ui.post(new Runnable() {
                    public void run() {
                        pageView.setText(prepare(text));
                        updateTop();
                    }
                });
            }
        }).start();
    }

    String prepare(String text) {
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n")) {
            String t = line.replace('\u3000', ' ').trim();
            if (t.length() > 0) sb.append(t).append("\n\n");
        }
        return sb.toString();
    }

    void buildScroll(int idx) {
        scrollContent.removeAllViews();
        lastAppended = -1;
        addChapterView(idx);
        scrollView.scrollTo(0, 0);
        updateTop();
    }

    void addChapterView(final int idx) {
        if (idx < 0 || idx >= book.chapters.size()) return;
        lastAppended = idx;
        final TextView t = new TextView(this);
        t.setTextSize(fontSize);
        t.setTextColor(0xFFE6E6E6);
        t.setLineSpacing(dp(6), 1.4f);
        t.setPadding(dp(22), dp(18), dp(22), dp(18));
        t.setTextColor(Color.parseColor("#E6E6E6"));
        try {
            String text = Store.chapterText(book, idx);
            String title = book.chapters.get(idx).title;
            t.setText("\n" + title + "\n\n" + prepare(text));
        } catch (Throwable e) {
            t.setText("读取失败：" + e);
        }
        scrollContent.addView(t);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleBars();
            }
        });
    }

    class VScroll extends ScrollView {
        VScroll(Context c) {
            super(c);
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldt, int oldb) {
            super.onScrollChanged(l, t, oldt, oldb);
            View child = getChildAt(0);
            if (child != null && child.getHeight() - (t + getHeight()) < dp(320)) {
                onScrollNearBottom();
            }
        }
    }

    void onScrollNearBottom() {
        if (mode != 0) return;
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

    void showChapter(int idx) {
        if (book.chapters.isEmpty()) {
            if (book.lazy) Store.ensureFanqieChapters(book);
            if (book.chapters.isEmpty()) {
                toast("章节加载失败");
                return;
            }
        }
        if (idx < 0 || idx >= book.chapters.size()) return;
        index = idx;
        if (mode == 0) {
            buildScroll(idx);
        } else {
            loadPaged(idx);
        }
        Store.saveProgress(this, book.id, idx, 0);
    }

    void updateTop() {
        if (book.chapters.isEmpty() || index < 0 || index >= book.chapters.size()) {
            topTitle.setText(book.name);
            return;
        }
        String ch = book.chapters.get(index).title;
        topTitle.setText(book.name + "  ·  " + ch + "  (" + (index + 1) + "/" + book.chapters.size() + ")");
    }

    void toggleBars() {
        barsVisible = !barsVisible;
        topBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
    }

    void showToc() {
        final String[] names = new String[book.count()];
        for (int i = 0; i < names.length; i++) names[i] = book.chapters.get(i).title;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("目录")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        showChapter(which);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (book != null) {
            Store.saveProgress(this, book.id, index,
                    mode == 0 ? 0 : (pageView != null ? pageView.getPage() : 0));
        }
    }
}
