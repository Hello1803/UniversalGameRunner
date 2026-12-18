package com.gamerunner.importer;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Extract only regular files, using bounded streaming and validated paths. */
public final class SafeZip {
    public static final long MAX_ARCHIVE = 100L * 1024 * 1024;
    public static final long MAX_TOTAL = 250L * 1024 * 1024;
    public static final long MAX_FILE = 100L * 1024 * 1024;
    public static final int MAX_ENTRIES = 4096;

    private SafeZip() {}

    public static String cleanPath(String path) throws IOException {
        if (path == null || path.isEmpty() || path.length() > 512 ||
            path.indexOf('\\') >= 0 || path.indexOf(':') >= 0 ||
            path.indexOf('\0') >= 0 || path.startsWith("/"))
            throw new IOException("Unsafe package path");
        if (path.endsWith("/")) path = path.substring(0, path.length()-1);
        String[] parts = path.split("/", -1);
        if (parts.length > 32) throw new IOException("Package path too deep");
        for (String p : parts) {
            if (p.isEmpty() || p.equals(".") || p.equals("..") || p.length() > 240 ||
                p.chars().anyMatch(c -> c < 32 || c == 127))
                throw new IOException("Unsafe package path: " + path);
        }
        return path;
    }

    public static void extract(File archive, File root) throws IOException {
        extract(archive, root, MAX_TOTAL, MAX_FILE, MAX_ENTRIES);
    }

    // Limits are injectable for fast, deterministic tests.
    static void extract(File archive, File root, long totalLimit, long fileLimit, int entryLimit)
            throws IOException {
        if (!archive.isFile() || archive.length() > MAX_ARCHIVE) throw new IOException("ZIP too large");
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("Cannot create extraction directory");
        String prefix = root.getCanonicalPath() + File.separator;
        Set<String> seen = new HashSet<>();
        long total = 0;
        int count = 0;
        byte[] buffer = new byte[32 * 1024];
        try (ZipFile zip = new ZipFile(archive)) {
            if (zip.size() > entryLimit) throw new IOException("Too many ZIP entries");
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++count > entryLimit) throw new IOException("Too many ZIP entries");
                String path = cleanPath(entry.getName());
                if (!seen.add(path)) throw new IOException("Duplicate ZIP entry: " + path);
                File dest = new File(root, path).getCanonicalFile();
                if (!dest.getPath().startsWith(prefix)) throw new IOException("Unsafe ZIP entry");
                if (entry.isDirectory()) {
                    if (!dest.isDirectory() && !dest.mkdirs()) throw new IOException("Conflicting ZIP path");
                    continue;
                }
                if (entry.getSize() > fileLimit || entry.getSize() > totalLimit - total)
                    throw new IOException("ZIP expands beyond size limit");
                File parent = dest.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Conflicting ZIP path");
                if (!dest.createNewFile()) throw new IOException("Conflicting ZIP path");
                long fileBytes = 0;
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(dest)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        fileBytes += n; total += n;
                        if (fileBytes > fileLimit || total > totalLimit)
                            throw new IOException("ZIP expands beyond size limit");
                        crc.update(buffer, 0, n);
                        out.write(buffer, 0, n);
                    }
                }
                if (entry.getSize() != fileBytes || entry.getCrc() != crc.getValue())
                    throw new IOException("Invalid or damaged ZIP entry");
            }
        }
        if (count == 0) throw new IOException("Empty ZIP package");
    }
}
