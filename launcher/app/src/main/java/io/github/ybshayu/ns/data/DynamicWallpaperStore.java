package io.github.ybshayu.ns.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Locale;

public final class DynamicWallpaperStore {
    public static File dir(Context context) {
        return new File(context.getFilesDir(), "dynamic-wallpapers");
    }

    public static boolean isManaged(Context context, String path) {
        if (path == null) return false;
        try {
            File file = new File(path).getCanonicalFile();
            return dir(context).getCanonicalFile().equals(file.getParentFile())
                    && file.getName().endsWith(".mp4");
        } catch (IOException error) {
            return false;
        }
    }

    public static String coverPath(String path) {
        return path + ".jpg";
    }

    public static String label(String path) {
        try {
            File file = new File(path + ".json");
            if (file.length() > 8192) return new File(path).getName();
            FileInputStream input = new FileInputStream(file);
            try {
                byte[] bytes = new byte[(int) file.length()];
                int position = 0, count;
                while (position < bytes.length && (count = input.read(bytes, position, bytes.length - position)) > 0) position += count;
                return new JSONObject(new String(bytes, "UTF-8")).getString("name");
            } finally {
                input.close();
            }
        } catch (Exception error) {
            return new File(path).getName();
        }
    }

    public static synchronized String importVideo(Context context, String path) throws Exception {
        File source = new File(path);
        if (!source.isFile() || !source.canRead()) throw new IOException("无法读取源文件，请检查文件访问权限或 U 盘是否还在");
        WallpaperMedia.Range range = WallpaperMedia.sourceRange(source);
        File directory = dir(context);
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法写入车机内部存储");
        if (directory.getUsableSpace() < range.length + 8L * 1024 * 1024) throw new IOException("内部存储空间不足");
        File temporary = File.createTempFile("import-", ".part", directory);
        File destination = null;
        Bitmap cover = null;
        boolean complete = false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            FileInputStream input = new FileInputStream(source);
            try {
                input.getChannel().position(range.offset);
                FileOutputStream output = new FileOutputStream(temporary);
                try {
                    byte[] buffer = new byte[65536];
                    long remaining = range.length;
                    while (remaining > 0) {
                        int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                        if (count < 0) throw new IOException("读取中断，请检查源文件或 U 盘");
                        output.write(buffer, 0, count);
                        digest.update(buffer, 0, count);
                        remaining -= count;
                    }
                    output.getFD().sync();
                } finally {
                    output.close();
                }
            } finally {
                input.close();
            }
            StringBuilder identity = new StringBuilder();
            for (byte value : digest.digest()) identity.append(String.format(Locale.US, "%02x", value & 255));
            destination = new File(directory, identity.toString() + ".mp4");
            if (destination.isFile() && new File(coverPath(destination.getPath())).isFile()
                    && new File(destination.getPath() + ".json").isFile()) {
                complete = true;
                return destination.getPath();
            }
            WallpaperMedia.Info info = WallpaperMedia.inspectAndMute(temporary);
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(temporary.getAbsolutePath());
                cover = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } finally {
                retriever.release();
            }
            if (cover == null) throw new IOException("视频无法解码，请先转换为 H.264 MP4");
            if (!temporary.renameTo(destination)) throw new IOException("保存视频失败，请检查内部存储");
            FileOutputStream poster = new FileOutputStream(coverPath(destination.getPath()));
            try {
                if (!cover.compress(Bitmap.CompressFormat.JPEG, 88, poster)) throw new IOException("保存视频封面失败");
                poster.getFD().sync();
            } finally {
                poster.close();
            }
            JSONObject metadata = new JSONObject();
            metadata.put("name", source.getName());
            metadata.put("width", info.width);
            metadata.put("height", info.height);
            metadata.put("durationMs", info.durationMs);
            metadata.put("frameRate", info.frameRate);
            FileOutputStream description = new FileOutputStream(destination.getPath() + ".json");
            try {
                description.write(metadata.toString().getBytes("UTF-8"));
                description.getFD().sync();
            } finally {
                description.close();
            }
            complete = true;
            return destination.getPath();
        } finally {
            if (cover != null) cover.recycle();
            temporary.delete();
            if (!complete && destination != null) {
                destination.delete();
                new File(coverPath(destination.getPath())).delete();
                new File(destination.getPath() + ".json").delete();
            }
        }
    }

    public static synchronized boolean delete(Context context, String path) {
        if (!isManaged(context, path)) return false;
        boolean removed = !new File(path).exists() || new File(path).delete();
        if (removed) {
            new File(coverPath(path)).delete();
            new File(path + ".json").delete();
        }
        return removed;
    }
}
