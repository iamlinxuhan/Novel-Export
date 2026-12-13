package com.shuqi.exporter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** 内置阅读器：按章节加载 .sqc 并解密显示 */
public class ReaderActivity extends Activity {

    MainActivity.Book book;
    List<Integer> ids;
    int index = 0;

    TextView titleView, posView, body;
    ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String bid = getIntent().getStringExtra("book");
        book = MainActivity.STORE.get(bid);
        if (book == null || book.chapters.isEmpty()) {
            finish();
            return;
        }
        ids = book.sortedIds();

        int pad = (int) (getResources().getDisplayMetrics().density * 14 + 0.5f);

        LinearLayout rootL = new LinearLayout(this);
        rootL.setOrientation(LinearLayout.VERTICAL);
        rootL.setBackgroundColor(0xFFFBF7EF);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setPadding(pad, pad / 2, pad, pad / 2);

        titleView = new TextView(this);
        titleView.setTextSize(16);
        titleView.setTextColor(0xFF222222);
        head.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));

        posView = new TextView(this);
        posView.setTextSize(12);
        posView.setTextColor(0xFF999999);
        head.addView(posView, new LinearLayout.LayoutParams(-2, -2));
        rootL.addView(head, new LinearLayout.LayoutParams(-1, -2));

        scroll = new ScrollView(this);
        body = new TextView(this);
        body.setTextSize(18);
        body.setTextColor(0xFF1A1A1A);
        body.setLineSpacing(6f, 1.35f);
        body.setPadding(pad, pad / 2, pad, pad * 3);
        scroll.addView(body, new LinearLayout.LayoutParams(-1, -2));
        rootL.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(pad, pad / 2, pad, pad / 2);

        Button prev = new Button(this);
        prev.setText("上一章");
        Button toc = new Button(this);
        toc.setText("目录");
        Button next = new Button(this);
        next.setText("下一章");

        bar.addView(prev, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(toc, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(next, new LinearLayout.LayoutParams(0, -2, 1f));
        rootL.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        setContentView(rootL);

        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                load(index - 1);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                load(index + 1);
            }
        });
        toc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showToc();
            }
        });

        SharedPreferences sp = getSharedPreferences("read", MODE_PRIVATE);
        int saved = sp.getInt("pos_" + book.id, 0);
        if (saved < 0 || saved >= ids.size()) saved = 0;
        load(saved);
    }

    String chapterName(int idx) {
        Integer cid = ids.get(idx);
        String n = book.titles.get(cid);
        if (n == null || n.length() == 0) {
            n = "第" + (idx + 1) + "章";
        }
        return n;
    }

    void load(final int idx) {
        if (idx < 0 || idx >= ids.size()) {
            return;
        }
        index = idx;
        String name = chapterName(idx);
        titleView.setText(name);
        posView.setText((idx + 1) + "/" + ids.size());
        body.setText("加载中…");
        scroll.scrollTo(0, 0);

        getSharedPreferences("read", MODE_PRIVATE).edit().putInt("pos_" + book.id, idx).apply();

        new Thread(new Runnable() {
            public void run() {
                String text;
                try {
                    File f = book.chapters.get(ids.get(idx));
                    List<String> ps = MainActivity.paragraphs(MainActivity.decrypt(f));
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < ps.size(); i++) {
                        sb.append('\u3000').append('\u3000').append(ps.get(i)).append('\n');
                    }
                    text = sb.toString();
                } catch (Throwable t) {
                    text = "读取失败：" + t;
                }
                final String t2 = text;
                runOnUiThread(new Runnable() {
                    public void run() {
                        body.setText(t2);
                        scroll.scrollTo(0, 0);
                    }
                });
            }
        }).start();
    }

    void showToc() {
        final String[] names = new String[ids.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = chapterName(i);
        }
        new AlertDialog.Builder(this)
                .setTitle("目录（" + names.length + " 章）")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        load(which);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
