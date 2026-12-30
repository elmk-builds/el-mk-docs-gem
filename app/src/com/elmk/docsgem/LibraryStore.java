package com.elmk.docsgem;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LibraryStore {
    private static final String PREFS = "elmk_library";
    private static final String KEY_FOLDERS = "folders_json";
    private static final String KEY_META = "meta_json";

    private LibraryStore() {}

    public static File getRootDir(Context ctx) {
        File root = new File(ctx.getFilesDir(), "DocsGemLibrary");
        if (!root.exists()) root.mkdirs();
        File official = new File(root, "الملفات الرسمية");
        if (!official.exists()) official.mkdirs();
        return root;
    }

    public static List<String> getFolders(Context ctx) {
        List<String> list = new ArrayList<>();
        list.add("الملفات الرسمية");
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray arr = new JSONArray(p.getString(KEY_FOLDERS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String name = arr.optString(i, "").trim();
                if (!name.isEmpty() && !list.contains(name)) list.add(name);
            }
        } catch (Exception ignored) {}
        File root = getRootDir(ctx);
        File[] dirs = root.listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                if (d.isDirectory() && !list.contains(d.getName())) list.add(d.getName());
            }
        }
        return list;
    }

    public static boolean createFolder(Context ctx, String name) {
        String clean = name == null ? "" : name.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (clean.isEmpty()) return false;
        File folder = new File(getRootDir(ctx), clean);
        if (!folder.exists() && !folder.mkdirs()) return false;
        List<String> folders = getFolders(ctx);
        if (!folders.contains(clean)) folders.add(clean);
        saveFolders(ctx, folders);
        return true;
    }

    private static void saveFolders(Context ctx, List<String> folders) {
        JSONArray arr = new JSONArray();
        for (String f : folders) {
            if (!"الملفات الرسمية".equals(f)) arr.put(f);
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_FOLDERS, arr.toString()).apply();
    }

    public static List<File> listAllLibraryFiles(Context ctx, String folderFilterOrNull, boolean sortByDate) {
        List<File> out = new ArrayList<>();
        File root = getRootDir(ctx);
        if (folderFilterOrNull != null) {
            File target = new File(root, folderFilterOrNull);
            collectFiles(target, out);
        } else {
            collectFiles(root, out);
        }
        sortFiles(out, sortByDate);
        return out;
    }

    private static void collectFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collectFiles(f, out);
            else if (f.getName().toLowerCase().endsWith(".pdf")) out.add(f);
        }
    }

    public static List<File> listRecentDevicePdfs(Context ctx, boolean sortByDate) {
        Map<String, File> unique = new HashMap<>();
        ContentResolver cr = ctx.getContentResolver();
        Uri uri = MediaStore.Files.getContentUri("external");
        String[] proj = {MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.DATE_MODIFIED};
        try (Cursor c = cr.query(uri, proj, MediaStore.Files.FileColumns.MIME_TYPE + "=?", new String[]{"application/pdf"}, MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC")) {
            if (c != null) {
                int idx = c.getColumnIndex(MediaStore.Files.FileColumns.DATA);
                while (c.moveToNext() && idx >= 0) {
                    String path = c.getString(idx);
                    if (path != null) {
                        File f = new File(path);
                        if (f.exists() && f.length() > 0) unique.put(f.getAbsolutePath(), f);
                    }
                }
            }
        } catch (Exception ignored) {}

        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        List<File> dlList = new ArrayList<>();
        collectFiles(dl, dlList);
        for (File f : dlList) unique.put(f.getAbsolutePath(), f);

        List<File> libList = listAllLibraryFiles(ctx, null, sortByDate);
        for (File f : libList) unique.put(f.getAbsolutePath(), f);

        List<File> result = new ArrayList<>(unique.values());
        sortFiles(result, sortByDate);
        return result;
    }

    private static void sortFiles(List<File> list, final boolean sortByDate) {
        Collections.sort(list, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (sortByDate) return Long.compare(b.lastModified(), a.lastModified());
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
    }

    public static File importUriToLibrary(Context ctx, Uri uri, String targetFolder, String displayName) {
        String name = (displayName == null || displayName.trim().isEmpty())
                ? ("imported_" + System.currentTimeMillis() + ".pdf")
                : displayName.trim();
        if (!name.toLowerCase().endsWith(".pdf")) name += ".pdf";
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");

        File dir = (targetFolder == null || targetFolder.isEmpty())
                ? getRootDir(ctx)
                : new File(getRootDir(ctx), targetFolder);
        if (!dir.exists()) dir.mkdirs();
        File dest = new File(dir, name);

        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(dest)) {
            if (in == null) return null;
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            out.flush();
            return dest;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean copyFile(File src, File dst) {
        if (src == null || !src.exists() || src.isDirectory()) return false;
        if (dst.getParentFile() != null && !dst.getParentFile().exists()) dst.getParentFile().mkdirs();
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean moveFile(File src, File dst) {
        if (!copyFile(src, dst)) return false;
        return src.delete();
    }

    public static boolean renameFile(File src, String newName) {
        if (src == null || !src.exists()) return false;
        String clean = newName.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!clean.toLowerCase().endsWith(".pdf")) clean += ".pdf";
        File dst = new File(src.getParentFile(), clean);
        return src.renameTo(dst);
    }

    public static void setTag(Context ctx, File file, String tag) {
        JSONObject root = getMeta(ctx);
        try {
            JSONObject entry = root.optJSONObject(file.getAbsolutePath());
            if (entry == null) entry = new JSONObject();
            entry.put("tag", tag == null ? "" : tag.trim());
            root.put(file.getAbsolutePath(), entry);
            saveMeta(ctx, root);
        } catch (Exception ignored) {}
    }

    public static String getTag(Context ctx, File file) {
        JSONObject root = getMeta(ctx);
        JSONObject entry = root.optJSONObject(file.getAbsolutePath());
        return entry == null ? "" : entry.optString("tag", "");
    }

    public static void saveLastPage(Context ctx, String path, int page) {
        JSONObject root = getMeta(ctx);
        try {
            JSONObject entry = root.optJSONObject(path);
            if (entry == null) entry = new JSONObject();
            entry.put("lastPage", page);
            root.put(path, entry);
            saveMeta(ctx, root);
        } catch (Exception ignored) {}
    }

    public static int getLastPage(Context ctx, String path) {
        JSONObject root = getMeta(ctx);
        JSONObject entry = root.optJSONObject(path);
        return entry == null ? 0 : entry.optInt("lastPage", 0);
    }

    private static JSONObject getMeta(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            return new JSONObject(p.getString(KEY_META, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void saveMeta(Context ctx, JSONObject obj) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_META, obj.toString()).apply();
    }
}
