package app.msime.android.core;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Copies bundled dictionary assets from APK assets into app storage once. */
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
        copyAsset(context, "dict/pinyin.dict", new File(dictDir(context), "pinyin.dict"));
        copyAsset(context, "dict/english.dict", new File(dictDir(context), "english.dict"));
        copyAsset(context, "dict/wubi.dict", new File(dictDir(context), "wubi.dict"));
    }

    private static void copyAsset(Context context, String assetPath, File target) {
        try {
            long assetSize = -1;
            try {
                assetSize = context.getAssets().openFd(assetPath).getLength();
            } catch (Exception ignored) {
                // Compressed assets do not expose a file descriptor; fall back to
                // "copy if missing".
            }
            if (target.exists() && (assetSize < 0 || target.length() == assetSize)) return;
            try (InputStream in = context.getAssets().open(assetPath);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
        } catch (Exception ignored) {
            // Dictionary missing: engine still runs with the literal candidate path.
        }
    }
}
