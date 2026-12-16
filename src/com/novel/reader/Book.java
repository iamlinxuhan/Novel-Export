package com.novel.reader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class Book {
    public String id = "";
    public String source = "";      // shuqi / qimao / fanqie / txt
    public String name = "";
    public String author = "";
    public String state = "";
    public String words = "";
    public String reads = "";
    public String update = "";
    public String intro = "";
    public String coverUrl = "";
    public String coverPath = "";
    public boolean locked = false;
    public String lockMsg = "";
    public boolean lazy = false;
    public int lazyCount = 0;
    public int serialCount = 0;
    public File dir;
    public List<Chapter> chapters = new ArrayList<Chapter>();

    public static class Chapter {
        public String title = "";
        public File file;
        public boolean encrypted = false;
        public int version = 0;
        public int contentType = 2;
        public int compress = 1;
        public String sid = "";
    }

    public int count() {
        return chapters.size() > 0 ? chapters.size() : lazyCount;
    }

    public String sourceLabel() {
        if ("shuqi".equals(source)) return "书旗";
        if ("qimao".equals(source)) return "七猫";
        if ("fanqie".equals(source)) return "番茄";
        if ("txt".equals(source)) return "TXT";
        return source;
    }
}
