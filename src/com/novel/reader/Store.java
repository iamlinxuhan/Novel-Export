package com.novel.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 多来源扫描 / 导入 / 封面 / 进度 */
public class Store {

    public static final List<Book> BOOKS = new ArrayList<Book>();
    public static final Map<String, Book> BY_ID = new HashMap<String, Book>();
    public static volatile boolean scanned = false;
    public static volatile boolean rootOk = false;
    static List<Book> OUT = BOOKS;
    static File FANQIE_CATALOG_DIR;

    static final byte SHUQI_KEY = 0x37;
    static final String COMMON =
            "的一是了我不人在他有这个上们来到时大地为子中你说生国年着就那和要她出也得里后自以会家可下而过天去能对小多然于心学么之都好看起发当没成只如事把还用第样道想作种开美总从无情己面最女但现前些所同日手又行意动方期它头经长儿回位分爱老因很给名法间斯知世什两次使身者被高已亲其进此话常与活正感";
    static final Pattern CHAP = Pattern.compile(
            "^(?:第\\s*[0-9０-９零一二三四五六七八九十百千万两〇]+\\s*[章节回卷部集篇]|Chapter\\s+\\d+|序章|楔子|前言|引子|尾声|后记).{0,30}$");

    // ------------------------------------------------------------ 基础工具

    public static String su(String cmd) {
        String[] bins = new String[]{"su", "/system/bin/su", "/system/xbin/su"};
        for (String bin : bins) {
            try {
                final Process p = new ProcessBuilder(bin, "-c", cmd).redirectErrorStream(true).start();
                final String[] out = new String[]{""};
                Thread reader = new Thread(new Runnable() {
                    public void run() {
                        try {
                            out[0] = readAll(p.getInputStream());
                        } catch (Throwable ignored) {
                        }
                    }
                });
                reader.start();
                boolean done = p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS);
                if (!done) {
                    p.destroy();
                    return "";
                }
                reader.join(1500);
                return out[0];
            } catch (Exception ignored) {
            }
        }
        return "";
    }

    public static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static byte[] readBytes(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.max(256, f.length()));
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally {
            in.close();
        }
    }

    public static void copy(InputStream in, File out) throws IOException {
        FileOutputStream fos = new FileOutputStream(out);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        } finally {
            fos.close();
        }
    }

    public static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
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

    // ------------------------------------------------------------ 远程配置

    static final String CONFIG_URL = "https://raw.githubusercontent.com/iamlinxuhan/Novel-Export/main/config.json";
    static final Map<Integer, String> FANQIE_REMOTE_KEYS = new HashMap<Integer, String>();

    static void loadRemoteConfig(Context ctx, boolean sync) {
        File dir = new File(ctx.getCacheDir(), "config");
        dir.mkdirs();
        File cf = new File(dir, "config.json");
        if (cf.isFile() && cf.length() > 0) {
            try {
                applyConfig(readAll(new FileInputStream(cf)));
            } catch (Throwable ignored) {
            }
        }
        if (!sync) return;
        android.content.SharedPreferences sp = ctx.getSharedPreferences("app", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = sp.getLong("cfgTry", 0);
        if (now - last < 6L * 3600L * 1000L) return;
        String body = httpGet(CONFIG_URL, 8000, 8000);
        boolean ok = false;
        if (body != null && body.length() > 0) {
            try {
                applyConfig(body);
                FileOutputStream fo = new FileOutputStream(cf);
                fo.write(body.getBytes("UTF-8"));
                fo.close();
                ok = true;
            } catch (Throwable ignored) {
            }
        }
        sp.edit().putLong("cfgTry", ok ? now : now - 5L * 3600L * 1000L).apply();
    }

    static void applyConfig(String body) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(body);
            String qk = clean(j.optString("qimao_key", ""));
            if (qk.length() == 16) QIMAO_KEY = qk;
            synchronized (FANQIE_REMOTE_KEYS) {
                FANQIE_REMOTE_KEYS.clear();
                org.json.JSONObject fk = j.optJSONObject("fanqie_keys");
                if (fk != null) {
                    java.util.Iterator<String> it = fk.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        String v = clean(fk.optString(k, ""));
                        if (k.matches("[0-9]+") && v.matches("[0-9A-Fa-f]{32}")) {
                            try {
                                FANQIE_REMOTE_KEYS.put(Integer.valueOf(Integer.parseInt(k)), v);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ 扫描入口

    static volatile boolean SYNC = true;

    public static synchronized void scan(Context ctx) {
        rootOk = su("id").contains("uid=0");
        doScan(ctx, true);
    }

    public static synchronized void scanFast(Context ctx) {
        doScan(ctx, false);
    }

    static void doScan(Context ctx, boolean sync) {
        SYNC = sync;
        List<Book> tmp = new ArrayList<Book>();
        OUT = tmp;
        try {
            loadRemoteConfig(ctx, sync);
        } catch (Throwable ignored) {
        }
        try {
            scanShuqi(ctx);
        } catch (Throwable ignored) {
        }
        try {
            scanTxt(ctx);
        } catch (Throwable ignored) {
        }
        try {
            scanQimao(ctx);
        } catch (Throwable ignored) {
        }
        try {
            scanFanqie(ctx);
        } catch (Throwable ignored) {
        }
        Collections.sort(tmp, new Comparator<Book>() {
            public int compare(Book a, Book b) {
                int d = b.count() - a.count();
                if (d != 0) return d;
                return a.name.compareTo(b.name);
            }
        });
        BOOKS.clear();
        BOOKS.addAll(tmp);
        BY_ID.clear();
        for (Book b : BOOKS) BY_ID.put(b.id, b);
        OUT = BOOKS;
        scanned = true;
    }

    public static List<Book> bySource(String source) {
        List<Book> out = new ArrayList<Book>();
        for (Book b : BOOKS) {
            if ("all".equals(source) || source.equals(b.source)) out.add(b);
        }
        return out;
    }

    // ------------------------------------------------------------ 书旗

    static void scanShuqi(Context ctx) throws Exception {
        File base = new File(ctx.getCacheDir(), "shuqi");
        File dst = new File(base, "chapter");
        File dbf = new File(base, "shuqi.db");
        String dstQ = q(dst.getAbsolutePath());
        String cmd = "mkdir -p " + q(base.getAbsolutePath()) + "; mkdir -p " + dstQ + "; "
                + "for u in /data/data/com.shuqi.controller/files/chapter/*/; do "
                + "un=$(basename \"$u\"); "
                + "for b in \"$u\"*/; do bn=$(basename \"$b\"); "
                + "mkdir -p " + dstQ + "/\"$un\"/\"$bn\"; "
                + "cp -rn \"$b\"/. " + dstQ + "/\"$un\"/\"$bn\"/ 2>/dev/null; done; done; "
                + "chmod -R 777 " + dstQ + "; "
                + "cp -f /data/data/com.shuqi.controller/databases/ishuqi_unen.db " + q(dbf.getAbsolutePath()) + " 2>/dev/null; chmod 666 " + q(dbf.getAbsolutePath());
        if (SYNC) su(cmd);
        if (!dst.exists()) return;

        Map<String, String[]> meta = new HashMap<String, String[]>();
        Map<String, Map<Integer, String>> titles = new HashMap<String, Map<Integer, String>>();
        if (dbf.isFile() && dbf.length() > 0) {
            try {
                SQLiteDatabase db = SQLiteDatabase.openDatabase(dbf.getAbsolutePath(), null,
                        SQLiteDatabase.OPEN_READONLY);
                Cursor c = db.rawQuery(
                        "select book_id,book_name,book_author_name,book_status,book_word_count,N_READ_COUNT,book_update_time,intro,book_cover_img_url from book_info",
                        null);
                while (c.moveToNext()) {
                    meta.put(c.getString(0), new String[]{clean(c.getString(1)), clean(c.getString(2)),
                            clean(c.getString(3)), clean(c.getString(4)), clean(c.getString(5)),
                            clean(c.getString(6)), clean(c.getString(7)), clean(c.getString(8))});
                }
                c.close();
                Cursor tc = db.rawQuery("select name from sqlite_master where type='table' and name like 'book_catalog_%'", null);
                List<String> tabs = new ArrayList<String>();
                while (tc.moveToNext()) tabs.add(tc.getString(0));
                tc.close();
                for (String t : tabs) {
                    Cursor cc = db.rawQuery("select book_id,chapter_id,chapter_name,oid from " + t, null);
                    while (cc.moveToNext()) {
                        String bid = cc.getString(0);
                        int cid = parseInt(cc.getString(1), -1);
                        if (cid < 0) continue;
                        Map<Integer, String> m = titles.get(bid);
                        if (m == null) {
                            m = new HashMap<Integer, String>();
                            titles.put(bid, m);
                        }
                        String nm = clean(cc.getString(2));
                        if (nm.length() > 0) m.put(Integer.valueOf(cid), nm);
                    }
                    cc.close();
                }
                db.close();
            } catch (Throwable ignored) {
            }
        }

        // 账号 -> 书籍 -> 章节文件
        Map<String, Map<String, TreeMap<Integer, File>>> perUser =
                new HashMap<String, Map<String, TreeMap<Integer, File>>>();
        File[] users = dst.listFiles();
        if (users == null) return;
        for (File u : users) {
            if (!u.isDirectory()) continue;
            File[] bdirs = u.listFiles();
            if (bdirs == null) continue;
            for (File bd : bdirs) {
                if (!bd.isDirectory()) continue;
                File[] fs = bd.listFiles();
                if (fs == null) continue;
                TreeMap<Integer, File> map = new TreeMap<Integer, File>();
                for (File f : fs) {
                    String nm = f.getName();
                    if (!nm.endsWith(".sqc")) continue;
                    int cid = parseInt(nm.substring(0, nm.length() - 4), -1);
                    if (cid < 0) continue;
                    map.put(Integer.valueOf(cid), f);
                }
                if (map.isEmpty()) continue;
                Map<String, TreeMap<Integer, File>> m = perUser.get(bd.getName());
                if (m == null) {
                    m = new HashMap<String, TreeMap<Integer, File>>();
                    perUser.put(bd.getName(), m);
                }
                m.put(u.getName(), map);
            }
        }

        for (Map.Entry<String, Map<String, TreeMap<Integer, File>>> e : perUser.entrySet()) {
            Book b = new Book();
            b.id = "shuqi_" + e.getKey();
            b.source = "shuqi";
            b.name = e.getKey();
            String[] m = meta.get(e.getKey());
            if (m != null) {
                if (m[0].length() > 0) b.name = m[0];
                b.author = m[1];
                b.state = m[2];
                b.words = m[3];
                b.reads = m[4];
                b.update = m[5];
                b.intro = m[6];
                b.coverUrl = m[7];
            }
            List<TreeMap<Integer, File>> maps = new ArrayList<TreeMap<Integer, File>>(e.getValue().values());
            Collections.sort(maps, new Comparator<TreeMap<Integer, File>>() {
                public int compare(TreeMap<Integer, File> a, TreeMap<Integer, File> b2) {
                    return b2.size() - a.size();
                }
            });
            TreeMap<Integer, File> merged = new TreeMap<Integer, File>();
            for (TreeMap<Integer, File> mm : maps) {
                for (Map.Entry<Integer, File> ce : mm.entrySet()) {
                    if (!merged.containsKey(ce.getKey())) merged.put(ce.getKey(), ce.getValue());
                }
            }
            Map<Integer, String> tmap = titles.get(e.getKey());
            for (Map.Entry<Integer, File> ce : merged.entrySet()) {
                Book.Chapter ch = new Book.Chapter();
                ch.file = ce.getValue();
                ch.encrypted = true;
                String t = tmap != null ? tmap.get(ce.getKey()) : null;
                ch.title = (t != null && t.length() > 0) ? t : ("第" + (b.chapters.size() + 1) + "章");
                b.chapters.add(ch);
            }
            OUT.add(b);
        }
    }

    // ------------------------------------------------------------ 七猫

    static volatile String QIMAO_KEY = "242ccb8230d709e1";

    static void scanQimao(Context ctx) throws Exception {
        File base = new File(ctx.getCacheDir(), "qimao");
        base.mkdirs();
        File db = new File(base, "km-book-db");
        File books = new File(base, "books");
        books.mkdirs();
        if (SYNC) {
            su("cp -f /data/data/com.kmxs.reader/databases/km-book-db " + q(db.getAbsolutePath())
                    + "; cp -f /data/data/com.kmxs.reader/databases/km-book-db-wal " + q(db.getAbsolutePath() + "-wal")
                    + " 2>/dev/null; chmod 666 " + q(db.getAbsolutePath()));
            String bq = q(books.getAbsolutePath());
            su("mkdir -p " + bq + "; "
                    + "for d in /sdcard/Android/data/com.kmxs.reader/files/KmxsReader/books/*/; do "
                    + "[ -d \"$d\" ] || continue; n=$(basename \"$d\"); "
                    + "mkdir -p " + bq + "/\"$n\"; cp -rn \"$d\"/. " + bq + "/\"$n\"/ 2>/dev/null; "
                    + "done; chmod -R 777 " + bq);
        }
        if (!db.isFile() || db.length() == 0) return;
        SQLiteDatabase s = null;
        try {
            s = SQLiteDatabase.openDatabase(db.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            Cursor c = s.rawQuery(
                    "select book_id,book_name,book_author,book_image_link,book_download_state,whole_downloaded_chapter_num,is_finished,cloud_total_chapter_num,latest_chapter_title,book_corner from books",
                    null);
            while (c.moveToNext()) {
                String bid = clean(c.getString(0));
                Book b = new Book();
                b.id = "qimao_" + bid;
                b.source = "qimao";
                b.name = clean(c.getString(1));
                b.author = clean(c.getString(2));
                b.coverUrl = clean(c.getString(3));
                int total = parseInt(c.getString(5), 0);
                if (total <= 0) total = parseInt(c.getString(7), 0);
                b.words = parseInt(c.getString(6), 0) == 1 ? "已完结" : "连载中";
                b.state = b.words;
                b.words = "";
                File bd = new File(books, bid);
                try {
                    Cursor cc = s.rawQuery(
                            "select chapter_id,chapter_name from chapters where book_id=? and chapter_id<>'COVER' order by chapter_sort",
                            new String[]{bid});
                    while (cc.moveToNext()) {
                        String cid = clean(cc.getString(0));
                        if (cid.length() == 0) continue;
                        String title = clean(cc.getString(1));
                        Book.Chapter ch = new Book.Chapter();
                        ch.title = title.length() > 0 ? title : cid;
                        File f = new File(bd, cid + ".txt");
                        if (f.isFile() && f.length() > 0) ch.file = f;
                        b.chapters.add(ch);
                    }
                    cc.close();
                } catch (Throwable ignored) {
                }
                if (b.chapters.isEmpty() && total > 0) b.lazyCount = total;
                OUT.add(b);
            }
            c.close();
        } finally {
            if (s != null) s.close();
        }
    }

    // ------------------------------------------------------------ 番茄（仅元数据，正文加密）

    static final Map<Integer, String> FANQIE_KEYS = new HashMap<Integer, String>();

    static void scanFanqie(Context ctx) throws Exception {
        File base = new File(ctx.getCacheDir(), "fanqie");
        base.mkdirs();

        // 1) 密钥（MMKV：key_<版本>=32位hex）
        File keysDir = new File(base, "keys");
        keysDir.mkdirs();
if (SYNC) {
                    su("rm -f " + q(keysDir.getAbsolutePath()) + "/* 2>/dev/null"
                + "; cp /data/data/com.dragon.read/files/mmkv/prefix_public_crypt_key_kv_* " + q(keysDir.getAbsolutePath()) + "/ 2>/dev/null"
                + "; chmod 666 " + q(keysDir.getAbsolutePath()) + "/* 2>/dev/null");
        }
        FANQIE_KEYS.clear();
        File[] kfs = keysDir.listFiles();
        if (kfs != null) {
            for (File kf : kfs) parseFanqieKeys(kf);
        }

        // 2) 元数据（item_cache 里有书名/作者/封面）
        File cache = new File(base, "item_cache");
        cache.mkdirs();
        FANQIE_CATALOG_DIR = cache;
        if (SYNC) {
            String icQ = q(cache.getAbsolutePath());
            su("mkdir -p " + icQ + "; "
                    + "for d in /data/data/com.dragon.read/files/*/prefix_public_item_cache; do "
                    + "[ -d \"$d\" ] || continue; cp -rn \"$d\"/. " + icQ + "/ 2>/dev/null; done; "
                    + "chmod -R 777 " + icQ);
        }
        Map<String, String[]> meta = new HashMap<String, String[]>();
        File[] mfs = cache.listFiles();
        if (mfs != null) {
            for (File f : mfs) {
                if (!f.getName().endsWith(".0")) continue;
                try {
                    JSONObject j = new JSONObject(readAll(new FileInputStream(f)));
                    String bid = clean(j.optString("book_id"));
                    if (bid.length() == 0) continue;
                    meta.put(bid, new String[]{clean(j.optString("book_name")),
                            clean(j.optString("author")), clean(j.optString("thumb_url")),
                            clean(j.optString("abstract")),
                            String.valueOf(j.optInt("serial_count", 0))});
                } catch (Throwable ignored) {
                }
            }
        }

        // 3) 增量同步已下载书籍目录：只补缺失文件，避免一次 cp 命令过长被截断
        File userRoot = new File(base, "user");
        userRoot.mkdirs();
        String rootQ = q(userRoot.getAbsolutePath());
        String sync = "mkdir -p " + rootQ + "; "
                + "for d in /data/data/com.dragon.read/files/*/prefix_public_[0-9]*; do "
                + "[ -d \"$d\" ] || continue; n=$(basename \"$d\"); mkdir -p " + rootQ + "/\"$n\"; "
                + "cp -rn \"$d\"/. " + rootQ + "/\"$n\"/ 2>/dev/null; "
                + "done; chmod -R 777 " + rootQ;
        if (SYNC) su(sync);

        File[] bds = userRoot.listFiles();
        if (bds == null) return;
        for (File bd : bds) {
            if (!bd.isDirectory()) continue;
            String nm = bd.getName();
            if (!nm.startsWith("prefix_public_")) continue;
            String bid = nm.substring("prefix_public_".length());
            if (!bid.matches("[0-9]+")) continue;
            File[] fs = bd.listFiles();
            if (fs == null) continue;
            int cnt = 0;
            String firstFile = null;
            for (File f : fs) {
                if (f.isFile() && f.length() > 100) {
                    cnt++;
                    if (firstFile == null) firstFile = f.getAbsolutePath();
                }
            }
            if (cnt == 0) continue;

            Book b = new Book();
            b.id = "fanqie_" + bid;
            b.source = "fanqie";
            b.dir = bd;
            b.lazy = true;
            b.lazyCount = cnt;
            b.name = "";
            String[] mm = meta.get(bid);
            if (mm != null) {
                if (mm[0].length() > 0) b.name = mm[0];
                b.author = mm[1];
                b.coverUrl = mm[2];
                b.intro = mm[3];
                if (mm.length > 4) b.serialCount = parseInt(mm[4], 0);
                if (b.serialCount > 0) b.lazyCount = b.serialCount;
            }
            if (b.name.isEmpty()) {
                int tried = 0;
                for (File f : fs) {
                    if (!f.isFile() || f.length() < 100) continue;
                    if (++tried > 12) break;
                    try {
                        byte[] d = readBytes(f);
                        int idx = indexOf(d, "{\"book_id\"".getBytes("UTF-8"));
                        if (idx < 0) continue;
                        JSONObject j = new JSONObject(new String(d, idx, d.length - idx, "UTF-8"));
                        String bn = clean(j.optString("book_name"));
                        if (bn.length() > 0) {
                            b.name = bn;
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (b.name.isEmpty()) continue;
            OUT.add(b);
        }
    }

    static void parseFanqieKeys(File f) {
        try {
            byte[] d = readBytes(f);
            String s = new String(d, "ISO-8859-1");
            Pattern p = Pattern.compile("key_([0-9]{3,})");
            Matcher m = p.matcher(s);
            while (m.find()) {
                int pos = m.end();
                long len = 0;
                int shift = 0;
                int q2 = pos;
                while (q2 < d.length) {
                    int bb = d[q2++] & 0xFF;
                    len |= (long) (bb & 0x7F) << shift;
                    if ((bb & 0x80) == 0) break;
                    shift += 7;
                }
                if (len <= 0 || len > 200 || q2 + len > d.length) continue;
                String val = s.substring(q2, (int) (q2 + len)).trim();
                if (val.matches("[0-9A-Fa-f]{32}")) {
                    FANQIE_KEYS.put(Integer.valueOf(Integer.parseInt(m.group(1))), val);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** 打开番茄书时补全章节目录 */
    public static void ensureFanqieChapters(Book b) {
        synchronized (b) {
            if (!b.lazy || b.dir == null) return;
            doEnsureFanqieChapters(b);
        }
    }

    static void doEnsureFanqieChapters(Book b) {
        if (!b.lazy || b.dir == null) return;
        File[] fs = b.dir.listFiles();
        int fileCount = 0;
        if (fs != null) {
            for (File f : fs) if (f.isFile() && f.length() > 100) fileCount++;
        }
        File cc = new File(b.dir.getParentFile(), ".ch2_" + b.dir.getName() + "_" + fileCount + "_" + b.serialCount + ".tsv");
        if (cc.isFile() && cc.length() > 0) {
            try {
                List<Book.Chapter> cached = new ArrayList<Book.Chapter>();
                for (String line : readAll(new FileInputStream(cc)).split("\n")) {
                    String[] p = line.split("\t");
                    if (p.length < 5) continue;
                    Book.Chapter ch = new Book.Chapter();
                    ch.title = p[0];
                    ch.encrypted = true;
                    ch.version = parseInt(p[2], 0);
                    ch.contentType = parseInt(p[3], 2);
                    ch.compress = parseInt(p[4], 1);
                    if (p[1].length() > 0) {
                        ch.file = new File(p[1]);
                        if (!ch.file.isFile()) continue;
                    }
                    cached.add(ch);
                }
                if (cached.size() > 0 && (b.serialCount <= 0 || cached.size() == b.serialCount)) {
                    b.chapters = cached;
                    b.lazy = false;
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Map<String, Book.Chapter> bySid = new HashMap<String, Book.Chapter>();
        List<Book.Chapter> list = new ArrayList<Book.Chapter>();
        if (fs != null) {
            for (File f : fs) {
                if (!f.isFile() || f.length() < 50) continue;
                try {
                    byte[] d = readBytes(f);
                    int idx = -1;
                    for (int i = 0; i < d.length; i++) if (d[i] == '{') { idx = i; break; }
                    if (idx < 0) continue;
                    JSONObject j = new JSONObject(new String(d, idx, d.length - idx, "UTF-8"));
                    if (!j.has("content") || !j.has("chapter_id")) continue;
                    if (j.optString("content", "").length() == 0) continue;
                    Book.Chapter ch = new Book.Chapter();
                    ch.file = f;
                    ch.encrypted = true;
                    ch.title = clean(j.optString("name"));
                    ch.sid = clean(j.optString("chapter_id"));
                    ch.version = j.optInt("key_version", 0);
                    ch.contentType = j.optInt("content_type", 2);
                    ch.compress = j.optInt("compress_status", 1);
                    if (ch.title.length() == 0) ch.title = ch.sid;
                    list.add(ch);
                    bySid.put(ch.sid, ch);
                } catch (Throwable ignored) {
                }
            }
        }
        // 尝试用番茄的完整目录缓存补全未下载章节
        org.json.JSONArray catalog = findCatalog(bySid);
        List<Book.Chapter> full = new ArrayList<Book.Chapter>();
        if (catalog != null) {
            for (int i = 0; i < catalog.length(); i++) {
                org.json.JSONObject o = catalog.optJSONObject(i);
                if (o == null) continue;
                String id = clean(o.optString("item_id"));
                String title = clean(o.optString("title"));
                if (title.length() == 0) title = clean(o.optString("catalog_title"));
                Book.Chapter local = bySid.get(id);
                Book.Chapter ch = new Book.Chapter();
                ch.sid = id;
                ch.title = title.length() > 0 ? title : (local != null ? local.title : id);
                ch.encrypted = true;
                if (local != null) {
                    ch.file = local.file;
                    ch.version = local.version;
                    ch.contentType = local.contentType;
                    ch.compress = local.compress;
                }
                full.add(ch);
            }
        } else {
            full = list;
            Collections.sort(full, new Comparator<Book.Chapter>() {
                public int compare(Book.Chapter a, Book.Chapter b2) {
                    return chapterNo(a.title) - chapterNo(b2.title);
                }
            });
        }
        try {
            StringBuilder sb = new StringBuilder();
            for (Book.Chapter ch : full) {
                sb.append(ch.title).append('\t').append(ch.file != null ? ch.file.getAbsolutePath() : "").append('\t')
                        .append(ch.version).append('\t').append(ch.contentType).append('\t')
                        .append(ch.compress).append('\n');
            }
            FileOutputStream fo = new FileOutputStream(cc);
            fo.write(sb.toString().getBytes("UTF-8"));
            fo.close();
        } catch (Throwable ignored) {
        }
        b.chapters = full;
        b.lazy = false;
    }

    /** 在 item_cache 里找到包含本书章节 id 的目录数组 */
    static org.json.JSONArray findCatalog(Map<String, Book.Chapter> bySid) {
        if (FANQIE_CATALOG_DIR == null || bySid.isEmpty()) return null;
        String probe = null;
        for (String k : bySid.keySet()) { if (k.length() > 6) { probe = k; break; } }
        if (probe == null) return null;
        File[] fs = FANQIE_CATALOG_DIR.listFiles();
        if (fs == null) return null;
        byte[] probeBytes = probe.getBytes();
        org.json.JSONArray fallback = null;
        for (File f : fs) {
            try {
                if (!f.isFile() || f.length() < 200 || f.length() > 3000000) continue;
                byte[] d = readBytes(f);
                if (d.length == 0 || d[0] != '[') continue;
                if (indexOf(d, probeBytes) < 0) continue;
                org.json.JSONArray arr = new org.json.JSONArray(new String(d, "UTF-8"));
                org.json.JSONObject first = arr.optJSONObject(0);
                if (arr.length() == 0 || first == null || !first.has("item_id")) continue;
                if (first.has("title")) return arr;
                if (fallback == null) fallback = arr;
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }

    static int indexOf(byte[] data, byte[] pat) {
        outer:
        for (int i = 0; i + pat.length <= data.length; i++) {
            for (int j = 0; j < pat.length; j++) {
                if (data[i + j] != pat[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    static int chapterNo(String title) {
        if (title == null) return Integer.MAX_VALUE;
        Matcher m = Pattern.compile("第\\s*([0-9]+)\\s*章").matcher(title);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Throwable ignored) {
            }
        }
        return Integer.MAX_VALUE - 1;
    }

    static String fanqieText(Book.Chapter ch) throws IOException {
        byte[] d = readBytes(ch.file);
        int idx = -1;
        for (int i = 0; i < d.length; i++) if (d[i] == '{') { idx = i; break; }
        if (idx < 0) return "";
        String js = new String(d, idx, d.length - idx, "UTF-8");
        String content;
        int version = ch.version;
        int ctype = ch.contentType;
        int compress = ch.compress;
        try {
            JSONObject j = new JSONObject(js);
            content = j.optString("content", "");
            if (version <= 0) version = j.optInt("key_version", 0);
            if (ctype == 2 && j.has("content_type")) ctype = j.optInt("content_type", 2);
            if (compress == 1 && j.has("compress_status")) compress = j.optInt("compress_status", 1);
        } catch (Exception e) {
            throw new IOException(e);
        }
        byte[] raw;
        if (ctype == 2) {
            raw = android.util.Base64.decode(content, android.util.Base64.DEFAULT);
            String keyHex = FANQIE_KEYS.get(Integer.valueOf(version));
            if (keyHex == null) keyHex = FANQIE_REMOTE_KEYS.get(Integer.valueOf(version));
            if (keyHex == null) {
                throw new IOException("缺少番茄密钥 key_" + version);
            }
            byte[] key = hexToBytes(keyHex);
            byte[] iv = java.util.Arrays.copyOfRange(raw, 0, 16);
            try {
                javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
                c.init(javax.crypto.Cipher.DECRYPT_MODE,
                        new javax.crypto.spec.SecretKeySpec(key, "AES"),
                        new javax.crypto.spec.IvParameterSpec(iv));
                raw = c.doFinal(raw, 16, raw.length - 16);
            } catch (Exception e) {
                throw new IOException(e);
            }
        } else {
            raw = content.getBytes("UTF-8");
        }
        if (compress == 1) raw = gunzip(raw);
        return fanqieHtml(new String(raw, "UTF-8"));
    }

    static String qimaoText(Book.Chapter ch) throws IOException {
        byte[] data = readBytes(ch.file);
        try {
            byte[] raw = android.util.Base64.decode(data, android.util.Base64.DEFAULT);
            if (raw.length < 32) throw new IOException("文件过短");
            byte[] iv = java.util.Arrays.copyOfRange(raw, 0, 16);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE,
                    new javax.crypto.spec.SecretKeySpec(QIMAO_KEY.getBytes("UTF-8"), "AES"),
                    new javax.crypto.spec.IvParameterSpec(iv));
            byte[] pt = c.doFinal(raw, 16, raw.length - 16);
            return new String(pt, "UTF-8");
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("七猫解密失败：" + t);
        }
    }

    static byte[] hexToBytes(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i + 1 < s.length(); i += 2) {
            out[i / 2] = (byte) Integer.parseInt(s.substring(i, i + 2), 16);
        }
        return out;
    }

    static byte[] gunzip(byte[] d) {
        try {
            if (d.length > 12 && (d[0] & 0xFF) == 0x1f && (d[1] & 0xFF) == 0x8b) {
                int flags = d[3] & 0xFF;
                int off = 10;
                if ((flags & 4) != 0) {
                    int xlen = (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8);
                    off += 2 + xlen;
                }
                if ((flags & 8) != 0) {
                    while (off < d.length && d[off] != 0) off++;
                    off++;
                }
                if ((flags & 16) != 0) {
                    while (off < d.length && d[off] != 0) off++;
                    off++;
                }
                if ((flags & 2) != 0) off += 2;
                java.util.zip.Inflater inf = new java.util.zip.Inflater(true);
                inf.setInput(d, off, d.length - off);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                while (!inf.finished()) {
                    int n = inf.inflate(buf);
                    if (n > 0) bos.write(buf, 0, n);
                    else if (inf.needsInput() || inf.needsDictionary()) break;
                }
                inf.end();
                return bos.toByteArray();
            }
        } catch (Throwable ignored) {
        }
        return d;
    }

    static String fanqieHtml(String html) {
        String s = html.replaceAll("(?s)<h1.*?</h1>", "");
        StringBuilder sb = new StringBuilder();
        Matcher m = Pattern.compile("(?s)<blk[^>]*>(.*?)</blk>").matcher(s);
        while (m.find()) {
            String t = decodeEntities(m.group(1).replaceAll("<[^>]+>", "")).trim();
            if (t.length() > 0) sb.append(t).append("\n");
        }
        if (sb.length() == 0) {
            String t = decodeEntities(html.replaceAll("<[^>]+>", " ")).trim();
            return t;
        }
        return sb.toString();
    }

    static String decodeEntities(String s) {
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'");
        try {
            java.util.regex.Matcher m = Pattern.compile("&#(x?[0-9a-fA-F]+);").matcher(s);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String g = m.group(1);
                int cp;
                try {
                    cp = (g.startsWith("x") || g.startsWith("X"))
                            ? Integer.parseInt(g.substring(1), 16) : Integer.parseInt(g);
                } catch (Throwable t) {
                    cp = -1;
                }
                String rep = (cp > 0 && cp <= 0x10FFFF) ? new String(Character.toChars(cp)) : m.group(0);
                m.appendReplacement(sb, Matcher.quoteReplacement(rep));
            }
            m.appendTail(sb);
            s = sb.toString();
        } catch (Throwable ignored) {
        }
        return s;
    }

    // ------------------------------------------------------------ TXT 导入

    static void scanTxt(Context ctx) {
        File root = new File(ctx.getFilesDir(), "txt");
        File[] dirs = root.listFiles();
        if (dirs == null) return;
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            try {
                File metaF = new File(d, "meta.txt");
                String meta = metaF.exists() ? readAll(new FileInputStream(metaF)) : "";
                String[] lines = meta.split("\n");
                Book b = new Book();
                b.id = "txt_" + d.getName();
                b.source = "txt";
                b.name = lines.length > 0 && lines[0].trim().length() > 0 ? lines[0].trim() : d.getName();
                b.author = lines.length > 1 ? lines[1].trim() : "";
                b.dir = d;
                File tf = new File(d, "titles.txt");
                String[] ts = tf.exists() ? readAll(new FileInputStream(tf)).split("\n") : new String[0];
                File[] cs = d.listFiles();
                if (cs == null) continue;
                List<File> files = new ArrayList<File>();
                for (File f : cs) {
                    String n = f.getName();
                    if (n.startsWith("c") && n.endsWith(".txt")) files.add(f);
                }
                Collections.sort(files, new Comparator<File>() {
                    public int compare(File a, File b2) {
                        return parseInt(a.getName().substring(1, a.getName().length() - 4), 0)
                                - parseInt(b2.getName().substring(1, b2.getName().length() - 4), 0);
                    }
                });
                int i = 0;
                for (File f : files) {
                    Book.Chapter ch = new Book.Chapter();
                    ch.file = f;
                    ch.title = i < ts.length ? ts[i] : ("第" + (i + 1) + "章");
                    b.chapters.add(ch);
                    i++;
                }
                if (b.count() > 0) OUT.add(b);
            } catch (Throwable ignored) {
            }
        }
    }

    public static Book importTxt(Context ctx, Uri uri, String name) throws Exception {
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        copy(in, new File(ctx.getCacheDir(), "tmp_import.txt"));
        in.close();
        byte[] data = readBytes(new File(ctx.getCacheDir(), "tmp_import.txt"));
        String text = decodeText(data);
        String base = name == null ? "import" : name;
        if (base.toLowerCase().endsWith(".txt")) base = base.substring(0, base.length() - 4);
        Book b = new Book();
        b.id = "txt_" + System.currentTimeMillis();
        b.source = "txt";
        b.name = base;
        File dir = new File(new File(ctx.getFilesDir(), "txt"), b.id.substring(4));
        dir.mkdirs();
        b.dir = dir;

        // 作者
        String author = "";
        String[] head = text.split("\n", 40);
        for (String h : head) {
            String t = h.trim();
            if (t.startsWith("作者") && t.length() < 40) {
                author = t.replace("：", ":").substring(t.indexOf(':') + 1).trim();
                break;
            }
        }
        b.author = author;

        // 分章
        List<String> titles = new ArrayList<String>();
        List<StringBuilder> bodies = new ArrayList<StringBuilder>();
        StringBuilder cur = new StringBuilder();
        String[] lines = text.split("\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.length() > 0 && t.length() < 40 && CHAP.matcher(t).matches()) {
                if (cur.length() > 0 || titles.size() > 0) {
                    bodies.add(cur);
                    cur = new StringBuilder();
                }
                titles.add(t);
                continue;
            }
            if (cur.length() > 0) cur.append("\n");
            cur.append(line);
        }
        bodies.add(cur);
        if (titles.isEmpty()) {
            titles.add(base);
        } else if (bodies.size() > titles.size()) {
            bodies.remove(0);
        }
        StringBuilder tsb = new StringBuilder();
        for (int i = 0; i < titles.size(); i++) {
            String body = i < bodies.size() ? bodies.get(i).toString() : "";
            File f = new File(dir, "c" + i + ".txt");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(body.getBytes("UTF-8"));
            fos.close();
            Book.Chapter ch = new Book.Chapter();
            ch.file = f;
            ch.title = titles.get(i);
            b.chapters.add(ch);
            if (i > 0) tsb.append('\n');
            tsb.append(titles.get(i));
        }
        FileOutputStream mf = new FileOutputStream(new File(dir, "meta.txt"));
        mf.write((b.name + "\n" + b.author).getBytes("UTF-8"));
        mf.close();
        FileOutputStream tf = new FileOutputStream(new File(dir, "titles.txt"));
        tf.write(tsb.toString().getBytes("UTF-8"));
        tf.close();
        return b;
    }

    static String decodeText(byte[] data) {
        try {
            return new String(data, "UTF-8");
        } catch (Throwable ignored) {
        }
        try {
            return new String(data, "GB18030");
        } catch (Throwable ignored) {
        }
        return new String(data, Charset.forName("UTF-8"));
    }

    // ------------------------------------------------------------ 正文读取

    static final Map<String, Integer> KEY_CACHE = new HashMap<String, Integer>();

    public static String chapterText(Book b, int index) throws IOException {
        if (index < 0 || index >= b.count()) return "";
        if (index < 0 || index >= b.chapters.size()) return "";
        Book.Chapter ch = b.chapters.get(index);
        if (ch.file == null) return "";
        if ("fanqie".equals(b.source)) {
            return fanqieText(ch);
        }
        if ("qimao".equals(b.source)) {
            return qimaoText(ch);
        }
        if (!ch.encrypted) {
            byte[] data = readBytes(ch.file);
            return decodeText(data);
        }
        byte[] data = readBytes(ch.file);
        String dir = ch.file.getParent();
        Integer cached = KEY_CACHE.get(dir);
        int k = cached != null ? cached : bestKey(data);
        String s = decodeStrict(xor(data, k));
        if (s == null) {
            k = bestKey(data);
            s = decodeStrict(xor(data, k));
            if (s == null) s = new String(xor(data, SHUQI_KEY), "UTF-8");
        }
        if (dir != null) KEY_CACHE.put(dir, Integer.valueOf(k));
        return s.replace("<br/>", "\n").replace("<br />", "\n").replace("<br>", "\n");
    }

    static byte[] xor(byte[] data, int k) {
        byte[] t = new byte[data.length];
        for (int i = 0; i < data.length; i++) t[i] = (byte) (data[i] ^ k);
        return t;
    }

    static String decodeStrict(byte[] data) {
        try {
            return Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(data)).toString();
        } catch (Throwable t) {
            return null;
        }
    }

    static int bestKey(byte[] data) {
        int n = Math.min(data.length, 2048);
        byte[] sample = new byte[n];
        System.arraycopy(data, 0, sample, 0, n);
        int bestK = SHUQI_KEY & 0xFF;
        int bestScore = -1;
        for (int k = 0; k < 256; k++) {
            String s = new String(xor(sample, k), Charset.forName("UTF-8"));
            int score = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '\uFFFD') score -= 40;
                else if (COMMON.indexOf(ch) >= 0) score += 10;
                else if (ch >= 0x4E00 && ch <= 0x9FFF) score += 1;
                else if (ch == 0x3000 || ch == 0x3002 || ch == 0xFF0C || ch == 0xFF01) score += 2;
            }
            if (score > bestScore) {
                bestScore = score;
                bestK = k;
            }
        }
        return bestK;
    }

    // ------------------------------------------------------------ 封面

    public static File coverFile(Context ctx, Book b) {
        File dir = new File(ctx.getCacheDir(), "covers");
        dir.mkdirs();
        File f = new File(dir, b.id.replaceAll("[^A-Za-z0-9]", "_") + ".jpg");
        if (f.isFile() && f.length() > 0) return f;
        if (b.coverUrl != null && b.coverUrl.startsWith("http")) {
            if (download(b.coverUrl, f)) return f;
        }
        if ("fanqie".equals(b.source) && b.id.startsWith("fanqie_")) {
            String bid = b.id.substring(7);
            if (bid.matches("[0-9]+")) {
                String u = fanqieWebCover(bid);
                if (u != null) {
                    b.coverUrl = u;
                    if (download(u, f)) return f;
                }
            }
        }
        return null;
    }

    /** 番茄 item_cache 缺失时，从番茄官网书籍页拿封面图 URL */
    static String fanqieWebCover(String bid) {
        String html = httpGet("https://fanqienovel.com/page/" + bid);
        if (html == null) return null;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(https://p[0-9]+-novel-sign\\.byteimg\\.com/novel-pic/[^\"'<>\\\\ ]+)").matcher(html);
            if (m.find()) {
                String u = m.group(1).replace("&amp;", "&").replace("\\u002F", "/").replace("\\/", "/");
                return u;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static String httpGet(String url) {
        return httpGet(url, 8000, 8000);
    }

    static String httpGet(String url, int connectMs, int readMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
            if (c.getResponseCode() != 200) return null;
            return readAll(c.getInputStream());
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static boolean download(String url, File out) {
        HttpURLConnection c = null;
        try {
            if (url.startsWith("http://")) url = "https://" + url.substring(7);
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
            if (c.getResponseCode() != 200) return false;
            copy(c.getInputStream(), out);
            return out.length() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ------------------------------------------------------------ 导出

    public static String exportBook(Context ctx, Book b) throws Exception {
        if (b.locked) throw new IOException(b.lockMsg);
        if (b.lazy) ensureFanqieChapters(b);
        StringBuilder sb = new StringBuilder(1 << 20);
        sb.append("书籍信息\n\n");
        sb.append("书名：").append(b.name).append('\n');
        if (b.author.length() > 0) sb.append("作者：").append(b.author).append('\n');
        sb.append("来源：").append(b.sourceLabel()).append('\n');
        if (b.state.length() > 0) sb.append("状态：").append(b.state).append('\n');
        sb.append("章节数：").append(b.chapters.size()).append(" 章\n\n");
        sb.append("————————————————————————————————\n\n");
        for (int i = 0; i < b.chapters.size(); i++) {
            sb.append(b.chapters.get(i).title).append("\n\n");
            try {
                String text = chapterText(b, i);
                for (String line : text.split("\n")) {
                    String t2 = line.replace('\u3000', ' ').trim();
                    if (t2.length() > 0) sb.append(t2).append("\n\n");
                }
            } catch (Throwable ignored) {
            }
        }
        sb.append("——全文完——\n");
        String safeName = b.name.replaceAll("[\\\\/:*?\"<>|]", "_");
        String safeAuthor = b.author.replaceAll("[\\\\/:*?\"<>|]", "_");
        String fname = safeName + (safeAuthor.length() > 0 ? " - " + safeAuthor : "") + ".txt";
        File tmp = new File(ctx.getCacheDir(), fname);
        FileOutputStream fos = new FileOutputStream(tmp);
        try {
            fos.write(sb.toString().getBytes("UTF-8"));
        } finally {
            fos.close();
        }
        String dir = "/storage/emulated/0/Novel";
        String out = dir + "/" + fname;
        su("mkdir -p " + q(dir) + "; cp -f " + q(tmp.getAbsolutePath()) + " " + q(out) + "; chmod 666 " + q(out));
        File check = new File(out);
        if (check.length() > 0) return out;
        // 无 root 时退回应用外部目录
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            File f2 = new File(ext, fname);
            copy(new FileInputStream(tmp), f2);
            return f2.getAbsolutePath();
        }
        return null;
    }

    // ------------------------------------------------------------ EPUB 导出

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    static void zipPut(java.util.zip.ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new java.util.zip.ZipEntry(name));
        zos.write(content.getBytes("UTF-8"));
        zos.closeEntry();
    }

    public static String exportEpub(Context ctx, Book b) throws Exception {
        if (b.locked) throw new IOException(b.lockMsg);
        if (b.lazy) ensureFanqieChapters(b);
        String safeName = b.name.replaceAll("[\\\\/:*?\"<>|]", "_");
        String safeAuthor = b.author.replaceAll("[\\\\/:*?\"<>|]", "_");
        String fname = safeName + (safeAuthor.length() > 0 ? " - " + safeAuthor : "") + ".epub";
        File tmp = new File(ctx.getCacheDir(), fname);
        String uid = "urn:uuid:" + java.util.UUID.nameUUIDFromBytes((b.id + "|" + b.name).getBytes("UTF-8"));
        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(new FileOutputStream(tmp));
        try {
            byte[] mime = "application/epub+zip".getBytes("UTF-8");
            java.util.zip.ZipEntry me = new java.util.zip.ZipEntry("mimetype");
            me.setMethod(java.util.zip.ZipEntry.STORED);
            me.setSize(mime.length);
            me.setCompressedSize(mime.length);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(mime);
            me.setCrc(crc.getValue());
            zos.putNextEntry(me);
            zos.write(mime);
            zos.closeEntry();

            zipPut(zos, "META-INF/container.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                            + "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">"
                            + "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");

            StringBuilder manifest = new StringBuilder();
            StringBuilder spine = new StringBuilder();
            StringBuilder nav = new StringBuilder();
            int n = 0;
            for (int i = 0; i < b.chapters.size(); i++) {
                String title = b.chapters.get(i).title;
                StringBuilder body = new StringBuilder();
                try {
                    for (String line : chapterText(b, i).split("\n")) {
                        String t = line.replace('\u3000', ' ').trim();
                        if (t.length() > 0) body.append("<p>").append(esc(t)).append("</p>\n");
                    }
                } catch (Throwable ignored) {
                }
                String id = "ch" + i;
                zipPut(zos, "OEBPS/text/" + id + ".xhtml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                                + "<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>"
                                + esc(title) + "</title><meta charset=\"utf-8\"/></head><body>\n<h2>"
                                + esc(title) + "</h2>\n" + body + "</body></html>\n");
                manifest.append("<item id=\"").append(id).append("\" href=\"text/").append(id)
                        .append(".xhtml\" media-type=\"application/xhtml+xml\"/>\n");
                spine.append("<itemref idref=\"").append(id).append("\"/>\n");
                nav.append("<navPoint id=\"nav").append(i).append("\" playOrder=\"").append(i + 1)
                        .append("\"><navLabel><text>").append(esc(title)).append("</text></navLabel><content src=\"text/")
                        .append(id).append(".xhtml\"/></navPoint>\n");
                n++;
            }

            zipPut(zos, "OEBPS/toc.ncx",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                            + "<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\"><head>"
                            + "<meta name=\"dtb:uid\" content=\"" + uid + "\"/></head><docTitle><text>"
                            + esc(b.name) + "</text></docTitle><navMap>\n" + nav + "</navMap></ncx>");

            zipPut(zos, "OEBPS/content.opf",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                            + "<package xmlns=\"http://www.idpf.org/2007/opf\" unique-identifier=\"BookId\" version=\"2.0\">\n"
                            + "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:opf=\"http://www.idpf.org/2007/opf\">\n"
                            + "<dc:title>" + esc(b.name) + "</dc:title>\n"
                            + "<dc:creator opf:role=\"aut\">" + esc(b.author) + "</dc:creator>\n"
                            + "<dc:language>zh-CN</dc:language>\n"
                            + "<dc:identifier id=\"BookId\">" + uid + "</dc:identifier>\n"
                            + "</metadata>\n<manifest>\n<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n"
                            + manifest + "</manifest>\n<spine toc=\"ncx\">\n" + spine + "</spine>\n</package>\n");
        } finally {
            zos.close();
        }
        String dir = "/storage/emulated/0/Novel";
        String out = dir + "/" + fname;
        su("mkdir -p " + q(dir) + "; cp -f " + q(tmp.getAbsolutePath()) + " " + q(out) + "; chmod 666 " + q(out));
        File check = new File(out);
        if (check.length() > 0) return out;
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            File f2 = new File(ext, fname);
            copy(new FileInputStream(tmp), f2);
            return f2.getAbsolutePath();
        }
        return null;
    }

    // ------------------------------------------------------------ 进度

    public static void saveProgress(Context ctx, String bookId, int chapter, int page) {
        saveProgress(ctx, bookId, chapter, page, 0);
    }

    /** 进度格式：chapter:page:scroll:time（兼容旧的三段 chapter:page:time） */
    public static void saveProgress(Context ctx, String bookId, int chapter, int page, int scroll) {
        SharedPreferences sp = ctx.getSharedPreferences("history", Context.MODE_PRIVATE);
        sp.edit().putString(bookId, chapter + ":" + page + ":" + scroll + ":" + System.currentTimeMillis()).apply();
    }

    /** 返回 {chapter, page, scroll} */
    public static int[] loadProgress(Context ctx, String bookId) {
        SharedPreferences sp = ctx.getSharedPreferences("history", Context.MODE_PRIVATE);
        String v = sp.getString(bookId, "");
        if (v == null || v.length() == 0) return new int[]{0, 0, 0};
        String[] p = v.split(":");
        if (p.length >= 4) {
            return new int[]{parseInt(p[0], 0), parseInt(p[1], 0), parseInt(p[2], 0)};
        }
        return new int[]{parseInt(p[0], 0), p.length > 1 ? parseInt(p[1], 0) : 0, 0};
    }

    public static long lastRead(Context ctx, String bookId) {
        SharedPreferences sp = ctx.getSharedPreferences("history", Context.MODE_PRIVATE);
        String v = sp.getString(bookId, "");
        if (v == null || v.length() == 0) return 0;
        String[] p = v.split(":");
        try {
            if (p.length >= 4) return Long.parseLong(p[3]);
            return p.length > 2 ? Long.parseLong(p[2]) : 0;
        } catch (Throwable t) {
            return 0;
        }
    }
}
