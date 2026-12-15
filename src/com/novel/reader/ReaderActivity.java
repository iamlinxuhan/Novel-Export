package com.novel.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
    int fontFamily = 0;
    float lineMult = 1.45f;
    boolean eye = false;

    FrameLayout root;
    ImageView bgView;
    ScrollView scrollView;
    LinearLayout scrollContent;
    PageView pageView;
    LinearLayout topBar, bottomBar;
    TextView topTitle;
    boolean barsVisible = true;
    int lastAppended = -1;
    View tint;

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
        fontFamily = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("fontFamily", 0);
        lineMult = getSharedPreferences(PREFS, MODE_PRIVATE).getFloat("lineMult", 1.45f);
        eye = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("eye", false);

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

            public void onTapCenter() {
                toggleBars();
            }
        });
        root.addView(pageView, new FrameLayout.LayoutParams(-1, -1));
        pageView.setBars(dp(54), dp(54));

        // 顶栏
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0xFF0E0E0E);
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
        bottomBar.setBackgroundColor(0xFF0E0E0E);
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
            pageView.setMode(mode == 2 ? PageView.MODE_SIMULATION : PageView.MODE_HORIZONTAL);
            pageView.setTypeface(typeface());
            pageView.setLineMult(lineMult);
            pageView.setFontSize(fontSize);
            loadPaged(index);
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
        t.setTypeface(typeface());
        t.setTextColor(0xFFE6E6E6);
        t.setLineSpacing(dp(6), lineMult);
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

    void doExport() {
        toast("正在导出…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final String path = Store.exportBook(ReaderActivity.this, book);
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

    LinearLayout choiceRow(String title, String[] names, int[] values, int current, final Pick p) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.addView(label(title));
        for (int i = 0; i < names.length; i++) {
            final int v = values[i];
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(13);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setTextColor(v == current ? 0xFFFFFFFF : 0xFFCCCCCC);
            t.setBackgroundColor(v == current ? 0xFFFF6B35 : 0xFF2A2A2A);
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

    void showSettingsPanel() {
        final Dialog d = new Dialog(this);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(0xFF1E1E1E);
        v.setPadding(dp(16), dp(10), dp(16), dp(16));

        // 字号
        LinearLayout rowFont = new LinearLayout(this);
        rowFont.setOrientation(LinearLayout.HORIZONTAL);
        rowFont.setGravity(Gravity.CENTER_VERTICAL);
        rowFont.setPadding(0, dp(8), 0, dp(8));
        rowFont.addView(label("字号"));
        Button minus = new Button(this);
        minus.setText("A-");
        minus.setTextColor(0xFFEEEEEE);
        minus.setBackgroundColor(0xFF2A2A2A);
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                changeFont(-1);
                d.dismiss();
                showSettingsPanel();
            }
        });
        rowFont.addView(minus, new LinearLayout.LayoutParams(0, dp(40), 1f));
        TextView sizeView = new TextView(this);
        sizeView.setText(String.valueOf((int) fontSize));
        sizeView.setTextColor(0xFFEEEEEE);
        sizeView.setGravity(Gravity.CENTER);
        rowFont.addView(sizeView, new LinearLayout.LayoutParams(0, -2, 1f));
        Button plus = new Button(this);
        plus.setText("A+");
        plus.setTextColor(0xFFEEEEEE);
        plus.setBackgroundColor(0xFF2A2A2A);
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                changeFont(1);
                d.dismiss();
                showSettingsPanel();
            }
        });
        rowFont.addView(plus, new LinearLayout.LayoutParams(0, dp(40), 1f));
        v.addView(rowFont);

        // 字体
        v.addView(choiceRow("字体", new String[]{"默认", "衬线", "等宽"}, new int[]{0, 1, 2}, fontFamily, new Pick() {
            public void onPick(int value) {
                fontFamily = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("fontFamily", value).apply();
                applySettings();
                d.dismiss();
                showSettingsPanel();
            }
        }));

        // 行距
        v.addView(choiceRow("行距", new String[]{"紧凑", "标准", "宽松", "加宽"}, new int[]{120, 145, 170, 200}, Math.round(lineMult * 100), new Pick() {
            public void onPick(int value) {
                lineMult = value / 100f;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat("lineMult", lineMult).apply();
                applySettings();
                d.dismiss();
                showSettingsPanel();
            }
        }));

        // 背景
        LinearLayout rowBg = new LinearLayout(this);
        rowBg.setOrientation(LinearLayout.HORIZONTAL);
        rowBg.setGravity(Gravity.CENTER_VERTICAL);
        rowBg.setPadding(0, dp(10), 0, dp(10));
        rowBg.addView(label("背景"));
        Button bgSet = new Button(this);
        bgSet.setText("选择图片");
        bgSet.setTextColor(0xFFEEEEEE);
        bgSet.setBackgroundColor(0xFF2A2A2A);
        bgSet.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                d.dismiss();
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, 1002);
            }
        });
        rowBg.addView(bgSet, new LinearLayout.LayoutParams(0, dp(40), 1f));
        Button bgClear = new Button(this);
        bgClear.setText("默认");
        bgClear.setTextColor(0xFFEEEEEE);
        bgClear.setBackgroundColor(0xFF2A2A2A);
        bgClear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("bg").apply();
                bgView.setImageDrawable(null);
                d.dismiss();
                toast("已恢复默认背景");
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
                d.dismiss();
                showSettingsPanel();
            }
        }));

        // 翻页
        v.addView(choiceRow("翻页", new String[]{"仿真", "左右", "上下"}, new int[]{2, 1, 0}, mode, new Pick() {
            public void onPick(int value) {
                mode = value;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("mode", mode).apply();
                applyMode();
                d.dismiss();
            }
        }));

        d.setContentView(v);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(0xFFAAAAAA);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(54), -2));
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
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("bg", f.getAbsolutePath()).apply();
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) bgView.setImageBitmap(bm);
                toast("背景已设置");
            } catch (Throwable t) {
                toast("设置失败：" + t);
            }
        }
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
