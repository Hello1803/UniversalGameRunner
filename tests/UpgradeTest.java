package com.gamerunner.importer;
import com.gamerunner.lan.RoomAttemptLimiter;
import java.io.*;
import java.nio.file.*;
import java.util.Comparator;

public final class UpgradeTest {
    static void check(boolean ok, String explanation) {
        if (!ok) throw new AssertionError(explanation);
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("ugr-update");
        try {
            Path game = Files.createDirectory(root.resolve("game"));
            Files.writeString(game.resolve("version"), "old");
            Path stage = Files.createDirectory(root.resolve("stage"));
            Files.writeString(stage.resolve("version"), "new");
            Path backup = root.resolve("backup");
            try {
                PackageSwap.replace(stage.toFile(), game.toFile(), backup.toFile(), () -> {
                    throw new IOException("Invalid replacement");
                });
                throw new AssertionError("Invalid replacement succeeded");
            } catch (IOException expected) {
                check(Files.readString(game.resolve("version")).equals("old"), "Rollback lost original");
                check(!Files.exists(backup), "Rollback did not clean backup");
            }
            Files.createDirectory(stage);
            Files.writeString(stage.resolve("version"), "new");
            String updated = PackageSwap.replace(stage.toFile(), game.toFile(), backup.toFile(),
                () -> Files.readString(game.resolve("version")));
            check(updated.equals("new") && !Files.exists(backup) && !Files.exists(stage), "Update failed");
            System.out.println("PASS: package swap and validation rollback");
            RoomAttemptLimiter limiter = new RoomAttemptLimiter();
            for (int n = 0; n < 12; n++) check(limiter.allow("192.168.0.5", 100), "Unexpected throttling");
            check(!limiter.allow("192.168.0.5", 100), "Retry limit missing");
            check(limiter.allow("192.168.0.6", 100), "Other peer throttled");
            check(limiter.allow("192.168.0.5", 60100), "Window did not reset");
            System.out.println("PASS: bounded per-address room retry limit");
        } finally {
            try (var paths = Files.walk(root)) {
                paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try { Files.delete(p); } catch (IOException ignored) {}
                });
            }
        }
    }
}
