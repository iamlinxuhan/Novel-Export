package com.shuqi.exporter;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** 桌面 JVM 测试：直接调用 MainActivity.buildText()，验证解密与输出格式 */
public class TextTest {

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        String titlesFile = args.length > 1 ? args[1] : null;
        String out = args.length > 2 ? args[2] : "/tmp/out.txt";

        MainActivity.Book b = new MainActivity.Book();
        b.id = "9080207";
        b.name = "重生后，白月光为我疯魔";
        b.author = "夜影恋姬";
        b.state = "2";
        b.words = "166.91";
        b.reads = "0";
        b.update = "1740559875";

        Map<Integer, String> titles = new HashMap<Integer, String>();
        if (titlesFile != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(titlesFile), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                try {
                    titles.put(Integer.valueOf(line.substring(0, tab).trim()), line.substring(tab + 1));
                } catch (NumberFormatException ignored) {
                }
            }
            r.close();
        }

        File d = new File(dir);
        File[] fs = d.listFiles();
        if (fs == null) {
            System.out.println("no files in " + dir);
            return;
        }
        for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".sqc")) continue;
            int cid = Integer.parseInt(n.substring(0, n.length() - 4));
            b.chapters.put(Integer.valueOf(cid), f);
            String t = titles.get(Integer.valueOf(cid));
            if (t != null) b.titles.put(Integer.valueOf(cid), t);
        }

        String text = MainActivity.buildText(b);
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(text.getBytes("UTF-8"));
        fos.close();

        System.out.println("chapters=" + b.chapters.size() + " bytes=" + text.length());

        String[] lines = text.split("\n", 45);
        for (int i = 0; i < Math.min(lines.length, 40); i++) {
            String s = lines[i];
            if (s.length() > 60) s = s.substring(0, 60) + "…";
            System.out.println(i + ": " + s);
        }
    }
}
