package com.shuqi.exporter;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 书旗小说离线章节导出器
 *
 * 原理：
 *   /data/data/com.shuqi.controller/files/chapter/<用户ID>/<书籍ID>/<章节ID>.sqc
 *   .sqc = UTF-8 正文逐字节 XOR 0x37，<br/> 为换行
 * 输出：/storage/emulated/0/Download/<书名> - <作者>.txt
 */
public class MainActivity extends Activity {

    static final String PKG = "com.shuqi.controller";
    static final String SEP = "————————————————————————————————";
    static final byte KEY = 0x37;
    static final String OUT_DIR = "/storage/emulated/0/Novel";

    /** 阅读器共享的书籍表（同进程） */
    static final Map<String, Book> STORE = new HashMap<String, Book>();

    final Handler ui = new Handler(Looper.getMainLooper());
    final List<Book> books = new ArrayList<Book>();

    BookAdapter adapter;
    TextView status;
    Button btnScan, btnAll;

    volatile boolean busy = false;
    volatile boolean root = false;

    // ---------------------------------------------------------------- model

    static class Book {
        String id = "";
        String name = "";
        String author = "";
        String state = "";
        String words = "";
        String reads = "";
        String update = "";
        String intro = "";

        final TreeMap<Integer, File> chapters = new TreeMap<Integer, File>();
        final Map<Integer, String> titles = new HashMap<Integer, String>();
        final Map<Integer, Integer> order = new HashMap<Integer, Integer>();

        List<Integer> sortedIds() {
            List<Integer> ids = new ArrayList<Integer>(chapters.keySet());
            Collections.sort(ids, new Comparator<Integer>() {
                public int compare(Integer a, Integer b) {
                    Integer oa = order.get(a);
                    Integer ob = order.get(b);
                    if (oa != null && ob != null && oa.intValue() != ob.intValue()) {
                        return oa.intValue() - ob.intValue();
                    }
                    return a.intValue() - b.intValue();
                }
            });
            return ids;
        }

        String display() {
            return name == null || name.isEmpty() ? ("书籍 " + id) : name;
        }
    }

    // ---------------------------------------------------------------- ui

    int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);


        LinearLayout rootL = new LinearLayout(this);
        rootL.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        rootL.setPadding(pad, pad, pad, pad);

        status = new TextView(this);
        status.setTextSize(12);
        status.setTextColor(0xFF555555);
        status.setText("准备中…");
        rootL.addView(status, lp(-1, -2));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(8), 0, dp(8));

        btnScan = new Button(this);
        btnScan.setText("重新扫描");
        btnAll = new Button(this);
        btnAll.setText("全部导出");

        bar.addView(btnScan, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(btnAll, new LinearLayout.LayoutParams(0, -2, 1f));
        rootL.addView(bar, lp(-1, -2));

        adapter = new BookAdapter();
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Book b = books.get(position);
                if (b == null || b.chapters.isEmpty()) return;
                Intent it = new Intent(MainActivity.this, ReaderActivity.class);
                it.putExtra("book", b.id);
                startActivity(it);
            }
        });
        rootL.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));

        TextView hint = new TextView(this);
        hint.setTextSize(11);
        hint.setTextColor(0xFF888888);
        hint.setText("点击书名阅读；右侧「导出」按钮导出该本。\n输出目录：" + OUT_DIR + "（不存在会自动创建）");
        rootL.addView(hint, lp(-1, -2));

        setContentView(rootL);

        btnScan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startScan();
            }
        });
        btnAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                exportAll();
            }
        });

        startScan();
    }

    class BookAdapter extends ArrayAdapter<Book> {
        BookAdapter() {
            super(MainActivity.this, 0, books);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout v = new LinearLayout(MainActivity.this);
            v.setOrientation(LinearLayout.HORIZONTAL);
            v.setPadding(dp(14), dp(8), dp(10), dp(8));
            v.setGravity(android.view.Gravity.CENTER_VERTICAL);

            Book b = getItem(position);

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);

            TextView t1 = new TextView(MainActivity.this);
            t1.setTextSize(16);
            t1.setTextColor(0xFF111111);
            t1.setText(b.display());

            TextView t2 = new TextView(MainActivity.this);
            t2.setTextSize(12);
            t2.setTextColor(0xFF777777);
            StringBuilder sb = new StringBuilder();
            sb.append("ID ").append(b.id).append(" · ").append(b.chapters.size()).append(" 章");
            if (b.author != null && b.author.length() > 0) {
                sb.append(" · ").append(b.author);
            }
            t2.setText(sb.toString());

            texts.addView(t1);
            texts.addView(t2);

            Button exp = new Button(MainActivity.this);
            exp.setText("导出");
            exp.setFocusable(false);
            exp.setFocusableInTouchMode(false);
            exp.setOnClickListener(new View.OnClickListener() {
                public void onClick(View view2) {
                    Book bb = (Book) view2.getTag();
                    if (busy) {
                        toast("正在处理中，请稍候");
                        return;
                    }
                    exportOne(bb);
                }
            });
            exp.setTag(b);

            v.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
            v.addView(exp, new LinearLayout.LayoutParams(-2, -2));
            return v;
        }
    }

    void postStatus(final String s) {
        ui.post(new Runnable() {
            public void run() {
                status.setText(s);
            }
        });
    }

    void toast(final String s) {
        ui.post(new Runnable() {
            public void run() {
                Toast.makeText(MainActivity.this, s, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------------------------------------------------------------- root

    static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    static String[] runSu(String cmd) {
        String[] bins = new String[]{"su", "/system/bin/su", "/system/xbin/su"};
        for (int i = 0; i < bins.length; i++) {
            try {
                Process p = new ProcessBuilder(bins[i], "-c", cmd).redirectErrorStream(true).start();
                String out = readAll(p.getInputStream());
                int rc = p.waitFor();
                if (rc == 0 || i == bins.length - 1) {
                    return new String[]{String.valueOf(rc), out};
                }
            } catch (Exception e) {
                // try next
            }
        }
        return new String[]{"-1", "no su"};
    }

    boolean canRoot() {
        try {
            String[] r = runSu("id");
            return r[1].indexOf("uid=0") >= 0;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------------------------------------------------------- scan

    void startScan() {
        if (busy) {
            toast("正在处理中，请稍候");
            return;
        }
        busy = true;
        postStatus("正在检测 root 权限…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    doScan();
                } catch (Throwable t) {
                    postStatus("扫描失败：" + t);
                } finally {
                    busy = false;
                    ui.post(new Runnable() {
                        public void run() {
                            adapter.notifyDataSetChanged();
                        }
                    });
                }
            }
        }).start();
    }

    void doScan() throws Exception {
        File cache = getCacheDir();
        File dst = new File(cache, "chapter");
        File dbf = new File(cache, "shuqi.db");

        root = canRoot();
        if (root) {
            postStatus("root 可用，正在复制书旗数据…");
            // 合并成一次 su 调用，减少授权弹窗
            String cmd = "rm -rf " + q(dst.getAbsolutePath())
                    + "; mkdir -p " + q(dst.getAbsolutePath())
                    + "; cp -r /data/data/" + PKG + "/files/chapter/. " + q(dst.getAbsolutePath()) + "/"
                    + "; chmod -R 777 " + q(dst.getAbsolutePath())
                    + "; cp -f /data/data/" + PKG + "/databases/ishuqi_unen.db " + q(dbf.getAbsolutePath())
                    + "; chmod 666 " + q(dbf.getAbsolutePath());
            String[] res = runSu(cmd);
            if (!"0".equals(res[0])) {
                postStatus("复制失败：" + res[1]);
            }
        }

        books.clear();
        Map<String, Book> byId = new HashMap<String, Book>();

        // 先按 账号 -> 书籍 -> 章节文件 收集
        Map<String, Map<String, TreeMap<Integer, File>>> perUser =
                new HashMap<String, Map<String, TreeMap<Integer, File>>>();

        File[] users = dst.listFiles();
        if (users != null) {
            for (int i = 0; i < users.length; i++) {
                File u = users[i];
                if (!u.isDirectory()) continue;
                File[] bdirs = u.listFiles();
                if (bdirs == null) continue;
                for (int j = 0; j < bdirs.length; j++) {
                    File bd = bdirs[j];
                    if (!bd.isDirectory()) continue;
                    File[] fs = bd.listFiles();
                    if (fs == null) continue;
                    TreeMap<Integer, File> map = new TreeMap<Integer, File>();
                    for (int k = 0; k < fs.length; k++) {
                        File f = fs[k];
                        String nm = f.getName();
                        if (!nm.endsWith(".sqc")) continue;
                        int cid = parseInt(nm.substring(0, nm.length() - 4), -1);
                        if (cid < 0) continue;
                        map.put(Integer.valueOf(cid), f);
                    }
                    if (map.isEmpty()) continue;
                    String bid = bd.getName();
                    Map<String, TreeMap<Integer, File>> m = perUser.get(bid);
                    if (m == null) {
                        m = new HashMap<String, TreeMap<Integer, File>>();
                        perUser.put(bid, m);
                    }
                    m.put(u.getName(), map);
                }
            }
        }

        // 每本书选章节最多的账号当主目录，其它账号只补缺失章节
        for (Map.Entry<String, Map<String, TreeMap<Integer, File>>> e : perUser.entrySet()) {
            Book bk = new Book();
            bk.id = e.getKey();
            List<TreeMap<Integer, File>> maps =
                    new ArrayList<TreeMap<Integer, File>>(e.getValue().values());
            Collections.sort(maps, new Comparator<TreeMap<Integer, File>>() {
                public int compare(TreeMap<Integer, File> a, TreeMap<Integer, File> b) {
                    return b.size() - a.size();
                }
            });
            for (int i = 0; i < maps.size(); i++) {
                TreeMap<Integer, File> m = maps.get(i);
                for (Map.Entry<Integer, File> ce : m.entrySet()) {
                    if (!bk.chapters.containsKey(ce.getKey())) {
                        bk.chapters.put(ce.getKey(), ce.getValue());
                    }
                }
            }
            byId.put(bk.id, bk);
        }

        loadMeta(dbf, byId);

        STORE.clear();
        STORE.putAll(byId);

        books.addAll(byId.values());
        Collections.sort(books, new Comparator<Book>() {
            public int compare(Book a, Book b) {
                int d = b.chapters.size() - a.chapters.size();
                if (d != 0) return d;
                return a.display().compareTo(b.display());
            }
        });

        int total = 0;
        for (int i = 0; i < books.size(); i++) {
            total += books.get(i).chapters.size();
        }

        StringBuilder sb = new StringBuilder();
        sb.append("root：").append(root ? "可用" : "不可用");
        sb.append("\n书籍：").append(books.size()).append(" 本 / ").append(total).append(" 章");
        if (books.isEmpty()) {
            if (!root) {
                sb.append("\n未获取 root，无法读取书旗私有目录。请授予 root 后重试。");
            } else {
                sb.append("\n没有找到已下载的章节。");
            }
        }
        postStatus(sb.toString());
    }

    void loadMeta(File dbf, Map<String, Book> byId) {
        if (dbf == null || !dbf.isFile() || dbf.length() == 0) return;
        SQLiteDatabase db = null;
        try {
            db = SQLiteDatabase.openDatabase(dbf.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);

            Cursor c = db.rawQuery(
                    "select book_id, book_name, book_author_name, book_status, book_word_count, N_READ_COUNT, book_update_time, intro from book_info",
                    null);
            while (c.moveToNext()) {
                String bid = c.getString(0);
                Book bk = byId.get(bid);
                if (bk == null) continue;
                if (bk.name.isEmpty()) bk.name = clean(c.getString(1));
                if (bk.author.isEmpty()) bk.author = clean(c.getString(2));
                if (bk.state.isEmpty()) bk.state = clean(c.getString(3));
                if (bk.words.isEmpty()) bk.words = clean(c.getString(4));
                if (bk.reads.isEmpty()) bk.reads = clean(c.getString(5));
                if (bk.update.isEmpty()) bk.update = clean(c.getString(6));
                if (bk.intro.isEmpty()) bk.intro = clean(c.getString(7));
            }
            c.close();

            List<String> tabs = new ArrayList<String>();
            Cursor tc = db.rawQuery("select name from sqlite_master where type='table' and name like 'book_catalog_%'", null);
            while (tc.moveToNext()) {
                tabs.add(tc.getString(0));
            }
            tc.close();

            for (int i = 0; i < tabs.size(); i++) {
                String t = tabs.get(i);
                Cursor cc = db.rawQuery("select book_id, chapter_id, chapter_name, oid from " + t, null);
                while (cc.moveToNext()) {
                    String bid = cc.getString(0);
                    Book bk = byId.get(bid);
                    if (bk == null) continue;
                    int cid = parseInt(cc.getString(1), -1);
                    if (cid < 0) continue;
                    String nm = clean(cc.getString(2));
                    int oid = parseInt(cc.getString(3), 0);
                    if (nm.length() > 0) {
                        bk.titles.put(Integer.valueOf(cid), nm);
                    }
                    bk.order.put(Integer.valueOf(cid), Integer.valueOf(oid));
                }
                cc.close();
            }
        } catch (Throwable t) {
            // 数据库不可读时仍然按目录结构导出
        } finally {
            if (db != null) {
                try {
                    db.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ---------------------------------------------------------------- export

    void exportAll() {
        if (busy) {
            toast("正在处理中，请稍候");
            return;
        }
        if (books.isEmpty()) {
            toast("没有可导出的书籍");
            return;
        }
        busy = true;
        new Thread(new Runnable() {
            public void run() {
                int ok = 0;
                List<Book> snapshot = new ArrayList<Book>(books);
                for (int i = 0; i < snapshot.size(); i++) {
                    postStatus("正在导出 " + (i + 1) + "/" + snapshot.size() + "：" + snapshot.get(i).display());
                    try {
                        if (exportBook(snapshot.get(i)) != null) ok++;
                    } catch (Throwable t) {
                        // 继续下一本
                    }
                }
                busy = false;
                toast("导出完成：" + ok + "/" + snapshot.size() + " 本 → " + OUT_DIR);
                postStatus("已导出 " + ok + " 本到 " + OUT_DIR);
            }
        }).start();
    }

    void exportOne(final Book b) {
        busy = true;
        postStatus("正在导出：" + b.display());
        new Thread(new Runnable() {
            public void run() {
                String name = null;
                try {
                    name = exportBook(b);
                } catch (Throwable t) {
                    name = null;
                }
                busy = false;
                if (name != null) {
                    toast("已导出：" + name);
                    postStatus("已导出：" + OUT_DIR + "/" + name);
                } else {
                    toast("导出失败");
                    postStatus("导出失败：" + b.display());
                }
            }
        }).start();
    }

    /** 生成 txt 并复制到 /sdcard/Download，返回文件名；失败返回 null */
    String exportBook(final Book b) throws IOException {
        List<Integer> ids = b.sortedIds();
        if (ids.isEmpty()) return null;

        String author = b.author == null ? "" : b.author;
        String base = safe(b.display());
        if (author.length() > 0) {
            base = base + " - " + safe(author);
        }
        final String fname = base + ".txt";

        File tmpDir = new File(getCacheDir(), "export");
        if (!tmpDir.exists()) tmpDir.mkdirs();
        File tmp = new File(tmpDir, fname);

        FileOutputStream fos = new FileOutputStream(tmp);
        try {
            fos.write(buildText(b).getBytes("UTF-8"));
            fos.flush();
        } finally {
            fos.close();
        }

        // 复制到 /sdcard/Novel（不存在则自动创建）
        String target = OUT_DIR + "/" + fname;
        try {
            File outDir = new File(OUT_DIR);
            if (!outDir.exists()) outDir.mkdirs();
            copyFile(tmp, new File(target));
            return fname;
        } catch (Throwable ignored) {
            // 直接写失败（权限不足），再走 root
        }
        if (root) {
            runSu("mkdir -p " + q(OUT_DIR));
            String[] r = runSu("cp -f " + q(tmp.getAbsolutePath()) + " " + q(target));
            if ("0".equals(r[0])) {
                runSu("chmod 666 " + q(target));
                return fname;
            }
        }

        // 无 root 时退回到应用外部目录
        File ext = getExternalFilesDir(null);
        if (ext != null) {
            File dst = new File(ext, fname);
            copyFile(tmp, dst);
            return dst.getAbsolutePath();
        }
        return null;
    }

    /** 按参考格式拼出整本书的文本（纯函数，便于单独测试） */
    static String buildText(final Book b) throws IOException {
        List<Integer> ids = b.sortedIds();
        String author = b.author == null ? "" : b.author;
        StringBuilder sb = new StringBuilder(1 << 20);
        sb.append("书籍信息\n\n");
        sb.append("书名：").append(b.display()).append('\n');
        if (author.length() > 0) {
            sb.append("作者：").append(author).append('\n');
        }
        String st = stateText(b.state);
        if (st.length() > 0) {
            sb.append("连载状态：").append(st).append('\n');
        }
        if (b.words.length() > 0) {
            sb.append("字数：").append(b.words).append(" 万字\n");
        }
        sb.append("章节数：").append(ids.size()).append(" 章\n");
        sb.append("书籍 ID：").append(b.id).append('\n');
        if (b.reads.length() > 0 && !"0".equals(b.reads)) {
            sb.append("阅读量：").append(b.reads).append('\n');
        }
        String tm = fmtTime(b.update);
        if (tm.length() > 0) {
            sb.append("最后更新时间：").append(tm).append('\n');
        }
        sb.append('\n');

        if (b.intro.length() > 0) {
            sb.append("【简介】\n");
            List<String> ps = paragraphs(b.intro);
            for (int i = 0; i < ps.size(); i++) {
                sb.append(ps.get(i)).append('\n');
            }
            sb.append('\n');
        }

        sb.append(SEP).append("\n\n");

        for (int i = 0; i < ids.size(); i++) {
            Integer cid = ids.get(i);
            File f = b.chapters.get(cid);
            String cn = b.titles.get(cid);
            if (cn == null || cn.length() == 0) {
                cn = "第" + (i + 1) + "章";
            }
            sb.append(cn).append("\n\n");

            String raw;
            try {
                raw = decrypt(f);
            } catch (IOException e) {
                continue;
            }
            List<String> ps = paragraphs(raw);
            for (int k = 0; k < ps.size(); k++) {
                sb.append(ps.get(k)).append("\n\n");
            }
        }
        sb.append("——全文完——\n");
        return sb.toString();
    }

    static void copyFile(File src, File dst) throws IOException {
        FileInputStream in = new FileInputStream(src);
        try {
            FileOutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.flush();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    // ---------------------------------------------------------------- text

    /** 不同账号目录可能用不同异或密钥，按目录探测并缓存 */
    static final Map<String, Integer> KEY_CACHE = new HashMap<String, Integer>();

    static byte[] readBytes(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.max(256, f.length()));
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        } finally {
            in.close();
        }
    }

    static byte[] xor(byte[] data, int k) {
        byte[] t = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            t[i] = (byte) (data[i] ^ k);
        }
        return t;
    }

    /** 严格 UTF-8 解码，失败返回 null */
    static String decodeStrict(byte[] data) {
        try {
            return java.nio.charset.Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(data)).toString();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 高频汉字，用于给候选密钥打分 */
    static final String COMMON = "的一是了我不人在他有这个上们来到时大地为子中你说生国年着就那和要她出也得里后自以会家可下而过天去能对小多然于心学么之都好看起发当没成只如事把还用第样道想作种开美总从无情己面最女但现前些所同日手又行意动方期它头经长儿回位分爱老因很给名法间斯知世什两次使身者被高已亲其进此话常与活正感";

    /** 用前若干字节试出最像中文的密钥 */
    static int bestKey(byte[] data, int maxLen) {
        int n = Math.min(data.length, maxLen);
        byte[] sample = new byte[n];
        System.arraycopy(data, 0, sample, 0, n);
        int bestK = KEY & 0xFF;
        int bestScore = -1;
        for (int k = 0; k < 256; k++) {
            // 样本可能截断多字节字符，这里用宽松解码，靠 U+FFFD 扣分
            String s = new String(xor(sample, k), java.nio.charset.Charset.forName("UTF-8"));
            int score = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '\uFFFD') {
                    score -= 40;
                } else if (COMMON.indexOf(ch) >= 0) {
                    score += 10;
                } else if (ch >= 0x4E00 && ch <= 0x9FFF) {
                    score += 1;
                } else if (ch == 0x3000 || ch == 0x3002 || ch == 0xFF0C || ch == 0xFF01) {
                    score += 2;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestK = k;
            }
        }
        return bestK;
    }

    static String decrypt(File f) throws IOException {
        byte[] data = readBytes(f);
        String dir = f.getParent();
        Integer cached = KEY_CACHE.get(dir);
        int k = cached != null ? cached.intValue() : bestKey(data, 2048);
        String s = decodeStrict(xor(data, k));
        if (s == null) {
            k = bestKey(data, 2048);
            s = decodeStrict(xor(data, k));
            if (s == null) {
                k = KEY & 0xFF;
                s = new String(xor(data, k), "UTF-8");
            }
        }
        if (dir != null) {
            KEY_CACHE.put(dir, Integer.valueOf(k));
        }
        return s;
    }

    static List<String> paragraphs(String raw) {
        String s = raw.replace("<br/>", "\n").replace("<br />", "\n").replace("<br>", "\n");
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"");
        s = s.replaceAll("<[^<>]{1,60}>", "");
        List<String> out = new ArrayList<String>();
        String[] lines = s.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].replace('\u3000', ' ').trim();
            if (t.length() > 0) out.add(t);
        }
        return out;
    }

    static String stateText(String code) {
        if ("2".equals(code)) return "已完结";
        if ("1".equals(code)) return "连载中";
        return "";
    }

    static String fmtTime(String seconds) {
        try {
            long v = Long.parseLong(seconds.trim());
            if (v <= 0) return "";
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
            return f.format(new Date(v * 1000L));
        } catch (Throwable t) {
            return "";
        }
    }

    static String clean(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.equalsIgnoreCase("none") || t.equalsIgnoreCase("null")) return "";
        return t;
    }

    static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    static String safe(String s) {
        if (s == null) return "unknown";
        StringBuilder sb = new StringBuilder();
        char[] bad = new char[]{'/', '\\', ':', '*', '?', '"', '<', '>', '|', '\n', '\r'};
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = true;
            for (int j = 0; j < bad.length; j++) {
                if (c == bad[j]) {
                    ok = false;
                    break;
                }
            }
            sb.append(ok ? c : '_');
        }
        String t = sb.toString().trim();
        return t.length() == 0 ? "unknown" : t;
    }
}
