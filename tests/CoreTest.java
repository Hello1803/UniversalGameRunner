package com.gamerunner.importer;

import com.gamerunner.lan.LanSession;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public final class CoreTest {
    interface Checked { void run() throws Exception; }
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static void rejects(Checked action) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected ZIP rejection");
    }
    static File zip(Path path, String... names) throws Exception {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(path))) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name));
                if (!name.endsWith("/")) out.write(new byte[100]);
                out.closeEntry();
            }
        }
        return path.toFile();
    }
    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("ugr-test");
        try {
            SafeZip.extract(zip(tmp.resolve("good.zip"), "index.html", "assets/a.js", "assets/"),
                tmp.resolve("good").toFile());
            check(Files.size(tmp.resolve("good/assets/a.js")) == 100, "Nested assets failed");
            rejects(() -> SafeZip.extract(zip(tmp.resolve("bad.zip"), "../escape"), tmp.resolve("bad").toFile()));
            check(!Files.exists(tmp.resolve("escape")), "Traversal escaped extraction root");
            rejects(() -> SafeZip.extract(zip(tmp.resolve("absolute.zip"), "/abs"), tmp.resolve("abs").toFile()));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("backslash.zip"), "a\\b"), tmp.resolve("backslash").toFile()));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("drive.zip"), "C:/test"), tmp.resolve("drive").toFile()));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("conflict.zip"), "a", "a/b"), tmp.resolve("conflict").toFile()));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("limited.zip"), "a", "b"), tmp.resolve("limited").toFile(), 150, 110, 5));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("count.zip"), "a", "b"), tmp.resolve("count").toFile(), 300, 110, 1));
            rejects(() -> SafeZip.extract(zip(tmp.resolve("file.zip"), "a"), tmp.resolve("file").toFile(), 300, 50, 5));
            Files.writeString(tmp.resolve("corrupt.zip"), "not a zip");
            rejects(() -> SafeZip.extract(tmp.resolve("corrupt.zip").toFile(), tmp.resolve("corrupt").toFile()));
            for (String name : new String[]{"a//b", "a/../b", "./x", "a/./b", ""})
                rejects(() -> SafeZip.cleanPath(name));
            System.out.println("PASS: ZIP extraction and rejection cases");
        } finally {
            try (var paths = Files.walk(tmp)) {
                paths.sorted(Comparator.reverseOrder()).forEach(p -> {try { Files.delete(p); } catch (IOException e) {}});
            }
        }
    }
}
