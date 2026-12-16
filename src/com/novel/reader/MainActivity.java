package com.novel.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    static final int REQ_TXT = 1001;
    static final int REQ_BG = 1002;

    static final int BG = 0xFF121212;
    static final int CARD = 0xFF1E1E1E;
    static final int TEXT = 0xFFEEEEEE;
    static final int SUB = 0xFF888888;
    static final int ACCENT = 0xFFFF6B35;

    final Handler ui = new Handler(Looper.getMainLooper());
    LinearLayout root;
    FrameLayout content;
    LinearLayout shelfView, historyView, mineView;
    GridView grid;
    ListView historyList;
    TextView headerTitle, statusText;
    LinearLayout chips;
    HorizontalScrollView chipsScroll;
    TextView infoText;
    Button fmtBtn;
    TextView[] tabs = new TextView[3];
    int tab = 0;
    String filter = "all";
    BookAdapter adapter;
    final Set<String> loading = new HashSet<String>();
    boolean scanning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        updateFmtButton();
        scan();
    }

    int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setPadding(dp(16), dp(14), dp(16), dp(6));
        head.setGravity(Gravity.CENTER_VERTICAL);
        headerTitle = new TextView(this);
        headerTitle.setText("书架");
        headerTitle.setTextSize(22);
        headerTitle.setTextColor(TEXT);
        headerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        statusText = new TextView(this);
        statusText.setTextSize(11);
        statusText.setTextColor(SUB);
        head.addView(statusText, new LinearLayout.LayoutParams(-2, -2));

        TextView imp = new TextView(this);
        imp.setText(" ＋ ");
        imp.setTextSize(20);
        imp.setTextColor(ACCENT);
        imp.setPadding(dp(8), 0, dp(4), 0);
        imp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickTxt();
            }
        });
        head.addView(imp, new LinearLayout.LayoutParams(-2, -2));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // 筛选
        chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(10), 0, dp(10), dp(6));
        String[] names = {"全部", "书旗", "番茄", "七猫", "TXT"};
        String[] keys = {"all", "shuqi", "fanqie", "qimao", "txt"};
        for (int i = 0; i < names.length; i++) {
            final String key = keys[i];
            TextView chip = new TextView(this);
            chip.setText(names[i]);
            chip.setTextSize(13);
            chip.setPadding(dp(14), dp(6), dp(14), dp(6));
            chip.setTag(key);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    filter = key;
                    styleChips();
                    refreshShelf();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            chips.addView(chip, lp);
        }
        chipsScroll.addView(chips);
        root.addView(chipsScroll, new LinearLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 书架
        shelfView = new LinearLayout(this);
        shelfView.setOrientation(LinearLayout.VERTICAL);
        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(8));
        grid.setVerticalSpacing(dp(14));
        grid.setPadding(dp(10), dp(4), dp(10), dp(10));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setClipToPadding(false);
        grid.setBackgroundColor(BG);
        grid.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Book b = adapter.books.get(pos);
                openBook(b);
            }
        });
        grid.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Book b = adapter.books.get(pos);
                showBookMenu(b);
                return true;
            }
        });
        shelfView.addView(grid, new LinearLayout.LayoutParams(-1, -1));
        content.addView(shelfView, new FrameLayout.LayoutParams(-1, -1));

        // 历史
        historyView = new LinearLayout(this);
        historyView.setOrientation(LinearLayout.VERTICAL);
        historyList = new ListView(this);
        historyList.setBackgroundColor(BG);
        historyList.setDividerHeight(0);
        historyList.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                openBook(historyBooks.get(pos));
            }
        });
        historyView.addView(historyList, new LinearLayout.LayoutParams(-1, -1));
        content.addView(historyView, new FrameLayout.LayoutParams(-1, -1));

        // 设置
        mineView = new LinearLayout(this);
        mineView.setOrientation(LinearLayout.VERTICAL);
        mineView.setPadding(dp(16), dp(10), dp(16), dp(10));

        addMineButton("导入 TXT 小说", new View.OnClickListener() {
            public void onClick(View v) {
                pickTxt();
            }
        });
        fmtBtn = addMineButton("默认导出格式：每次询问", new View.OnClickListener() {
            public void onClick(View v) {
                chooseDefaultFormat();
            }
        });
        addMineButton("设置阅读背景图", new View.OnClickListener() {
            public void onClick(View v) {
                pickBg();
            }
        });
        addMineButton("恢复默认背景", new View.OnClickListener() {
            public void onClick(View v) {
                getSharedPreferences("read", MODE_PRIVATE).edit().remove("bg").putInt("theme", 0).apply();
                toast("已恢复默认背景");
            }
        });
        addMineButton("重新扫描", new View.OnClickListener() {
            public void onClick(View v) {
                scan();
            }
        });

        infoText = new TextView(this);
        infoText.setTextSize(13);
        infoText.setTextColor(SUB);
        infoText.setLineSpacing(dp(4), 1.2f);
        infoText.setPadding(0, dp(14), 0, 0);
        mineView.addView(infoText);
        content.addView(mineView, new FrameLayout.LayoutParams(-1, -1));

        // 底部导航
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(0xFF1A1A1A);
        String[] tabNames = {"书架", "历史", "我的"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(tabNames[i]);
            t.setTextSize(13);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(12), 0, dp(12));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    switchTab(idx);
                }
            });
            tabs[i] = t;
            nav.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        styleChips();
        switchTab(0);
    }

    Button addMineButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(TEXT);
        b.setBackgroundColor(CARD);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.bottomMargin = dp(10);
        mineView.addView(b, lp);
        return b;
    }

    void chooseDefaultFormat() {
        final String[] names = {"每次询问", "TXT 文本 (.txt)", "EPUB 电子书 (.epub)"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("默认导出格式")
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        getSharedPreferences("app", MODE_PRIVATE).edit().putInt("exportFmt", which).apply();
                        updateFmtButton();
                    }
                })
                .show();
    }

    void updateFmtButton() {
        if (fmtBtn == null) return;
        int f = getSharedPreferences("app", MODE_PRIVATE).getInt("exportFmt", 0);
        fmtBtn.setText("默认导出格式：" + (f == 0 ? "每次询问" : (f == 1 ? "TXT" : "EPUB")));
    }

    void refreshInfo() {
        if (infoText == null) return;
        int shuqi = 0, fanqie = 0, qimao = 0, txt = 0, total = 0;
        for (Book b : Store.BOOKS) {
            total++;
            if ("shuqi".equals(b.source)) shuqi++;
            else if ("fanqie".equals(b.source)) fanqie++;
            else if ("qimao".equals(b.source)) qimao++;
            else if ("txt".equals(b.source)) txt++;
        }
        infoText.setText("版本：2.0.4\n"
                + "root 状态：" + (Store.rootOk ? "可用" : "未授权（书旗/番茄无法读取）") + "\n"
                + "书旗：" + shuqi + " 本\n"
                + "番茄：" + fanqie + " 本\n"
                + "七猫：" + qimao + " 本\n"
                + "TXT 导入：" + txt + " 本\n"
                + "合计：" + total + " 本\n"
                + "导出目录：/sdcard/Novel/");
    }

    void styleChips() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            TextView c = (TextView) chips.getChildAt(i);
            boolean sel = filter.equals(c.getTag());
            c.setTextColor(sel ? 0xFFFFFFFF : 0xFFBBBBBB);
            c.setBackgroundColor(sel ? ACCENT : CARD);
        }
    }

    void switchTab(int i) {
        tab = i;
        shelfView.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        historyView.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        mineView.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        headerTitle.setText(i == 0 ? "书架" : (i == 1 ? "历史" : "设置"));
        chipsScroll.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        for (int k = 0; k < 3; k++) {
            tabs[k].setTextColor(k == i ? ACCENT : SUB);
        }
        if (i == 1) refreshHistory();
        if (i == 0) refreshShelf();
        if (i == 2) refreshInfo();
    }

    // ---------------------------------------------------------- 扫描

    void scan() {
        if (scanning) return;
        scanning = true;
        statusText.setText("加载中…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    Store.scanFast(MainActivity.this);
                } catch (Throwable ignored) {
                }
                ui.post(new Runnable() {
                    public void run() {
                        refreshShelf();
                        refreshHistory();
                        refreshInfo();
                    }
                });
                try {
                    Store.scan(MainActivity.this);
                } catch (Throwable ignored) {
                }
                ui.post(new Runnable() {
                    public void run() {
                        scanning = false;
                        refreshShelf();
                        refreshHistory();
                        refreshInfo();
                        updateFmtButton();
                    }
                });
            }
        }).start();
    }

    void refreshLocal() {
        new Thread(new Runnable() {
            public void run() {
                Store.scan(MainActivity.this);
                ui.post(new Runnable() {
                    public void run() {
                        refreshShelf();
                        refreshHistory();
                        refreshInfo();
                    }
                });
            }
        }).start();
    }

    void refreshShelf() {
        List<Book> list = new ArrayList<Book>();
        for (Book b : Store.BOOKS) {
            if ("all".equals(filter) || filter.equals(b.source)) list.add(b);
        }
        adapter = new BookAdapter(list);
        grid.setAdapter(adapter);
        String cnt = list.size() + " 本" + ("txt".equals(filter) ? "（右上角 ＋ 导入）" : "");
        if (scanning) {
            statusText.setText(cnt + " · 同步中…");
        } else {
            statusText.setText((Store.rootOk ? "root ✓  " : "root ✗  ") + cnt);
        }
    }

    final List<Book> historyBooks = new ArrayList<Book>();

    void refreshHistory() {
        historyBooks.clear();
        for (Book b : Store.BOOKS) {
            if (Store.lastRead(this, b.id) > 0) historyBooks.add(b);
        }
        java.util.Collections.sort(historyBooks, new java.util.Comparator<Book>() {
            public int compare(Book a, Book b) {
                return Long.compare(Store.lastRead(MainActivity.this, b.id), Store.lastRead(MainActivity.this, a.id));
            }
        });
        historyList.setAdapter(new BaseAdapter() {
            public int getCount() {
                return historyBooks.size();
            }

            public Object getItem(int p) {
                return historyBooks.get(p);
            }

            public long getItemId(int p) {
                return p;
            }

            public View getView(int p, View convert, ViewGroup parent) {
                Book b = historyBooks.get(p);
                LinearLayout v = new LinearLayout(MainActivity.this);
                v.setOrientation(LinearLayout.VERTICAL);
                v.setPadding(dp(16), dp(12), dp(16), dp(12));
                TextView t1 = new TextView(MainActivity.this);
                t1.setText(b.name);
                t1.setTextSize(15);
                t1.setTextColor(TEXT);
                t1.setSingleLine(true);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView t2 = new TextView(MainActivity.this);
                int[] pos = Store.loadProgress(MainActivity.this, b.id);
                long ts = Store.lastRead(MainActivity.this, b.id);
                String time = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
                String chapTitle = "未开始";
                if (!b.chapters.isEmpty()) {
                    chapTitle = b.chapters.get(Math.min(pos[0], b.chapters.size() - 1)).title;
                } else if (b.lazy) {
                    chapTitle = "第" + (pos[0] + 1) + "章";
                }
                t2.setText("读到 " + chapTitle + "  ·  " + time);
                t2.setTextSize(12);
                t2.setTextColor(SUB);
                t2.setSingleLine(true);
                v.addView(t1);
                v.addView(t2);
                return v;
            }
        });
    }

    void showBookMenu(final Book b) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(b.name)
                .setItems(new String[]{"导出 TXT 到 /sdcard/Novel"}, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        exportBook(b);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    void exportBook(final Book b) {
        if (b.locked) {
            toast(b.lockMsg);
            return;
        }
        int f = getSharedPreferences("app", MODE_PRIVATE).getInt("exportFmt", 0);
        if (f != 0) {
            exportAs(b, f == 2);
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("导出格式")
                .setItems(new String[]{"TXT 文本 (.txt)", "EPUB 电子书 (.epub)"}, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        exportAs(b, which == 1);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    void exportAs(final Book b, final boolean epub) {
        toast("正在导出…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final String path = epub
                            ? Store.exportEpub(MainActivity.this, b)
                            : Store.exportBook(MainActivity.this, b);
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

    void openBook(Book b) {
        if (b.locked) {
            toast(b.lockMsg);
            return;
        }
        Intent it = new Intent(this, ReaderActivity.class);
        it.putExtra("book", b.id);
        startActivity(it);
    }

    // ---------------------------------------------------------- 封面

    final android.util.LruCache<String, Bitmap> coverCache = new android.util.LruCache<String, Bitmap>(64);

    Bitmap decodeCover(String path) {
        Bitmap bm = coverCache.get(path);
        if (bm != null) return bm;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int reqSize = dp(160);
            int sample = 1;
            int max = Math.max(o.outWidth, o.outHeight);
            while (max / sample > reqSize * 2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.RGB_565;
            bm = BitmapFactory.decodeFile(path, o2);
            if (bm == null) {
                // HEIC/HEIF 等格式 BitmapFactory 解不了，用 ImageDecoder
                try {
                    Class<?> idc = Class.forName("android.graphics.ImageDecoder");
                    Object src = idc.getMethod("createSource", File.class).invoke(null, new File(path));
                    Object res = idc.getMethod("decodeBitmap", Class.forName("android.graphics.ImageDecoder$Source")).invoke(null, src);
                    if (res instanceof Bitmap) {
                        bm = (Bitmap) res;
                        int mx = Math.max(bm.getWidth(), bm.getHeight());
                        int want = dp(320);
                        if (mx > want) {
                            float sc = want / (float) mx;
                            bm = Bitmap.createScaledBitmap(bm, Math.max(1, (int) (bm.getWidth() * sc)),
                                    Math.max(1, (int) (bm.getHeight() * sc)), true);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (bm != null) coverCache.put(path, bm);
        } catch (Throwable ignored) {
        }
        return bm;
    }

    static class Holder {
        ImageView iv;
        TextView t1, t2;
    }

    class BookAdapter extends BaseAdapter {
        final List<Book> books;

        BookAdapter(List<Book> list) {
            books = list;
        }

        public int getCount() {
            return books.size();
        }

        public Object getItem(int p) {
            return books.get(p);
        }

        public long getItemId(int p) {
            return p;
        }

        public View getView(int p, View convert, ViewGroup parent) {
            Book b = books.get(p);
            Holder h;
            if (convert == null) {
                LinearLayout v = new LinearLayout(MainActivity.this);
                v.setOrientation(LinearLayout.VERTICAL);

                ImageView iv = new ImageView(MainActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(0xFF222222);
                v.addView(iv, new LinearLayout.LayoutParams(-1, dp(150)));

                TextView t1 = new TextView(MainActivity.this);
                t1.setTextSize(13);
                t1.setTextColor(TEXT);
                t1.setLines(2);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t1.setPadding(0, dp(6), 0, 0);
                v.addView(t1);

                TextView t2 = new TextView(MainActivity.this);
                t2.setTextSize(11);
                t2.setTextColor(SUB);
                t2.setSingleLine(true);
                t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                v.addView(t2);

                h = new Holder();
                h.iv = iv;
                h.t1 = t1;
                h.t2 = t2;
                v.setTag(h);
                convert = v;
            } else {
                h = (Holder) convert.getTag();
            }

            h.t1.setText(b.name);
            h.t2.setText(b.sourceLabel() + " · " + b.count() + " 章" + (b.locked ? " · 🔒" : ""));
            h.iv.setTag(b.id);

            String cover = b.coverPath;
            Bitmap bm = null;
            if (cover != null && cover.length() > 0 && !cover.endsWith("_p.png")) bm = decodeCover(cover);
            if (bm != null) {
                h.iv.setImageBitmap(bm);
            } else {
                h.iv.setImageBitmap(null);
                h.iv.setBackgroundColor(0xFF222222);
                if (!loading.contains(b.id)) {
                    loading.add(b.id);
                    final Book fb = b;
                    final ImageView fiv = h.iv;
                    new Thread(new Runnable() {
                        public void run() {
                            File f = Store.coverFile(MainActivity.this, fb);
                            if (f == null) f = makePlaceholder(fb);
                            fb.coverPath = f != null ? f.getAbsolutePath() : "";
                            loading.remove(fb.id);
                            final Bitmap bm2 = fb.coverPath.length() > 0 ? decodeCover(fb.coverPath) : null;
                            if (bm2 != null) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        if (fb.id.equals(fiv.getTag())) {
                                            fiv.setImageBitmap(bm2);
                                        }
                                    }
                                });
                            }
                        }
                    }).start();
                }
            }
            return convert;
        }
    }

    File makePlaceholder(Book b) {
        try {
            int w = 300, h = 400;
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            float hue = Math.abs((b.id + b.name).hashCode() % 360);
            c.drawColor(Color.HSVToColor(new float[]{hue, 0.35f, 0.5f}));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(90);
            String ch = b.name.length() > 0 ? b.name.substring(0, 1) : "?";
            c.drawText(ch, (w - p.measureText(ch)) / 2, h / 2f, p);
            p.setTextSize(26);
            p.setTypeface(Typeface.DEFAULT);
            String title = b.name.length() > 8 ? b.name.substring(0, 8) + "…" : b.name;
            c.drawText(title, 20, h - 30, p);
            File dir = new File(getCacheDir(), "covers");
            dir.mkdirs();
            File f = new File(dir, b.id.replaceAll("[^A-Za-z0-9]", "_") + "_p.png");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
            bm.compress(Bitmap.CompressFormat.PNG, 90, fos);
            fos.close();
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------- 选择文件

    void pickTxt() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/octet-stream"});
        startActivityForResult(i, REQ_TXT);
    }

    void pickBg() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_BG);
    }

    String displayName(Uri uri) {
        try {
            android.database.Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                String n = idx >= 0 ? c.getString(idx) : null;
                c.close();
                return n;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (req == REQ_TXT) {
            final String name = displayName(uri);
            toast("正在导入…");
            new Thread(new Runnable() {
                public void run() {
                    try {
                        final Book b = Store.importTxt(MainActivity.this, uri, name);
                        Store.BOOKS.add(b);
                        Store.BY_ID.put(b.id, b);
                        ui.post(new Runnable() {
                            public void run() {
                                toast("已导入：" + b.name + "（" + b.count() + " 章）");
                                filter = "txt";
                                switchTab(0);
                            }
                        });
                    } catch (final Throwable t) {
                        ui.post(new Runnable() {
                            public void run() {
                                toast("导入失败：" + t);
                            }
                        });
                    }
                }
            }).start();
        } else if (req == REQ_BG) {
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                File f = new File(getFilesDir(), "reader_bg.img");
                Store.copy(in, f);
                in.close();
                getSharedPreferences("read", MODE_PRIVATE).edit().putString("bg", f.getAbsolutePath()).apply();
                toast("背景已设置");
            } catch (Throwable t) {
                toast("设置失败：" + t);
            }
        }
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
