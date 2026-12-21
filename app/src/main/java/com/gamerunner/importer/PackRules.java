package com.gamerunner.importer;

import java.io.*;
import java.util.*;

public final class PackRules {
    private PackRules() {}
    public static String id(String s) {
        if (!s.matches("[a-z0-9][a-z0-9_-]{0,47}")) throw new IllegalArgumentException("Invalid content ID");
        return s;
    }
    public static File asset(File root, String path) throws IOException {
        String name = SafeZip.cleanPath(path);
        if (!name.equals(path) || !name.matches("(?i).+\\.(json|txt|png|jpg|jpeg|webp|gif|ogg|wav|mp3|glb|bin|mp4|webm)"))
            throw new IOException("Unsupported pack file");
        File f = new File(root,name).getCanonicalFile();
        if (!f.getPath().startsWith(root.getCanonicalPath()+File.separator) || !f.isFile())
            throw new IOException("Missing pack file");
        return f;
    }
    public static void validate(File root) throws IOException {
        File manifest = asset(root,"mod.json");
        if (manifest.length()>16384) throw new IOException("Manifest too large");
        if (check(root,root)<2) throw new IOException("Empty pack");
    }
    private static int check(File root, File dir) throws IOException {
        File[] files=dir.listFiles();
        if(files==null) throw new IOException("Unreadable pack");
        int n=0;
        for(File f:files) {
            if(f.isDirectory()) n+=check(root,f);
            else { asset(root,f.getPath().substring(root.getPath().length()+1)); n++; }
        }
        return n;
    }
}
