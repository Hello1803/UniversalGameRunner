package com.gamerunner.importer;

import java.io.File;
import java.io.IOException;

/** Replaces a game directory after staging and rolls back if validation fails. */
public final class PackageSwap {
    @FunctionalInterface public interface Validator<T> { T validate() throws Exception; }
    private PackageSwap() {}

    public static <T> T replace(File stage, File target, File backup, Validator<T> validate)
        throws Exception {
        File parent = target.getCanonicalFile().getParentFile();
        if (!stage.getCanonicalFile().getParentFile().equals(parent) ||
            !backup.getCanonicalFile().getParentFile().equals(parent) ||
            stage.equals(target) || backup.equals(target) || stage.equals(backup) ||
            !stage.isDirectory() || !target.isDirectory() || backup.exists())
            throw new IOException("Cannot begin game update");
        if (!target.renameTo(backup)) throw new IOException("Cannot back up existing game");
        boolean installed = false;
        try {
            if (!stage.renameTo(target)) throw new IOException("Cannot replace game package");
            installed = true;
            T updated = validate.validate();
            delete(backup);
            return updated;
        } catch (Exception error) {
            if (installed) delete(target);
            if (!backup.renameTo(target))
                throw new IOException("Update failed; original files retained for recovery.", error);
            throw error;
        }
    }

    private static boolean delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        return file.delete();
    }
}
