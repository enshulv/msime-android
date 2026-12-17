package app.msime.android.core;

import android.content.Context;
import android.content.pm.PackageInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Copies bundled dictionary / local-table assets from APK assets into app storage. */
public final class AssetInstaller {

    private AssetInstaller() {}

    public static File dictDir(Context context) {
        File dir = new File(context.getFilesDir(), "dict");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File userDictFile(Context context) {
        return new File(context.getFilesDir(), "user_dict.tsv");
    }

    public static void installIfNeeded(Context context) {
        File targetDir = dictDir(context);
        File marker = new File(targetDir, ".version");
        String version = appVersion(context);
        if (marker.exists() && version.equals(readText(marker))) return;
        try {
            String[] names = context.getAssets().list("dict");
            if (names != null) {
                for (String name : names) {
                    copyAsset(context, "dict/" + name, new File(targetDir, name));
                }
            }
            File helpcodeDir = new File(context.getFilesDir(), "helpcode");
            if (!helpcodeDir.exists()) helpcodeDir.mkdirs();
            String[] helpcodes = context.getAssets().list("helpcode");
            if (helpcodes != null) {
                for (String name : helpcodes) {
                    copyAsset(context, "helpcode/" + name, new File(helpcodeDir, name));
                }
            }
            writeText(marker, version);
        } catch (Exception ignored) {
        }
    }

    private static String appVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName + "/" + info.versionCode;
        } catch (Exception e) {
            return "0";
        }
    }

    private static String readText(File file) {
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line = reader.readLine();
            return line == null ? "" : line.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private static void writeText(File file, String text) {
        try (FileWriter writer = new FileWriter(file)) {
            writer.write(text);
        } catch (Exception ignored) {
        }
    }

    private static void copyAsset(Context context, String assetPath, File target) {
        // Always copy: installIfNeeded() is gated by the version marker, and a
        // previous copy may have been interrupted (truncated file). The copy is
        // written to a temp file and renamed so a partial file never survives.
        File temp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (InputStream in = context.getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            out.flush();
        } catch (Exception ignored) {
            temp.delete();
            return;
        }
        if (target.exists()) target.delete();
        if (!temp.renameTo(target)) {
            // Fallback: copy over the target directly.
            try (InputStream in = context.getAssets().open(assetPath);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            } catch (Exception ignored) {
            }
            temp.delete();
        }
    }
}
