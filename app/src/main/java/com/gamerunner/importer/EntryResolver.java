package com.gamerunner.importer;

import java.io.*;
import java.util.*;

/** Finds entry pages deterministically without changing archive contents. */
public final class EntryResolver {
    private EntryResolver() {}
    public static boolean html(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".html") || n.endsWith(".htm");
    }
    private static boolean junk(String name) {
        return name.equals("__MACOSX") || name.equals(".DS_Store") || name.equals("Thumbs.db");
    }
    private static File[] children(File dir) { File[] a=dir.listFiles(); return a==null?new File[0]:a; }
    // Unwrap only one meaningful top-level wrapper. Preserve sibling resources.
    public static File wrapper(File root) {
        File only=null;
        for (File item:children(root)) {
            if (junk(item.getName())) continue;
            if (only!=null) return null;
            only=item;
        }
        if (only==null || !only.isDirectory()) return null;
        for(File item:children(only)) if(item.isFile() && (html(item.getName()) || item.getName().equals("game.json"))) return only;
        return null;
    }
    public static String choose(File root) throws IOException {
        for (String preferred:new String[]{"index.html","index.htm"})
            if(new File(root,preferred).isFile()) return preferred;
        List<String> top=new ArrayList<>(), indexes=new ArrayList<>(), all=new ArrayList<>();
        collect(root,root,"",0,all,indexes,top);
        if (top.size()==1) return top.get(0);
        if (top.isEmpty() && indexes.size()==1) return indexes.get(0);
        if (all.size()==1) return all.get(0);
        if (all.isEmpty()) throw new IOException("No HTML entry page found in ZIP.");
        throw new IOException("Multiple possible game pages. Add game.json with an explicit entry path.");
    }
    private static void collect(File root,File dir,String prefix,int depth,List<String> all,List<String> indexes,List<String> top) throws IOException {
        if(depth>32) return;
        for(File item:children(dir)) {
            if(junk(item.getName())) continue;
            String relative=prefix+item.getName();
            if(!item.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator)) continue;
            if(item.isDirectory()) collect(root,item,relative+"/",depth+1,all,indexes,top);
            else if(item.isFile() && html(item.getName())) {
                relative=SafeZip.cleanPath(relative);
                all.add(relative);
                if(depth==0) top.add(relative);
                String name=item.getName().toLowerCase(Locale.ROOT);
                if(name.equals("index.html")||name.equals("index.htm")) indexes.add(relative);
            }
        }
    }
}
