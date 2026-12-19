package io.github.ybshayu.ns.data;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WallpaperMedia {
    public static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final long MAX_DURATION_US = 120000000L;

    public static final class Range {
        public final long offset, length;

        Range(long offset, long length) {
            this.offset = offset;
            this.length = length;
        }
    }

    public static final class Info {
        public final int width, height;
        public final long durationMs;
        public final double frameRate;

        Info(int width, int height, long durationMs, double frameRate) {
            this.width = width;
            this.height = height;
            this.durationMs = durationMs;
            this.frameRate = frameRate;
        }
    }

    private static final class Box {
        final long start, payload, end;
        final String type;

        Box(long start, long payload, long end, String type) {
            this.start = start;
            this.payload = payload;
            this.end = end;
            this.type = type;
        }
    }

    public static Range sourceRange(File file) throws IOException {
        long length = file.length();
        if (length < 16 || length > MAX_BYTES) {
            throw new IOException("文件需小于 100MB，且包含完整视频");
        }
        RandomAccessFile input = new RandomAccessFile(file, "r");
        try {
            int signature = input.readUnsignedShort();
            if (signature != 0xFFD8) {
                if (!"ftyp".equals(readType(input, 4))) {
                    throw new IOException("请选择 H.264 MP4 或带视频的实况 JPG");
                }
                return new Range(0, length);
            }
            byte[] header = new byte[(int) Math.min(length, 512 * 1024)];
            input.seek(0);
            input.readFully(header);
            String xmp = new String(header, "UTF-8");
            Pattern offsetPattern = Pattern.compile("(?:[A-Za-z_][\\w.-]*:)?MicroVideoOffset\\s*=\\s*[\"'](\\d+)[\"']");
            Matcher offset = offsetPattern.matcher(xmp);
            long videoLength = -1;
            long padding = 0;
            if (offset.find()) {
                videoLength = parseLength(offset.group(1));
            } else {
                Matcher item = Pattern.compile("<[^>]+(?:[A-Za-z_][\\w.-]*:)?Mime\\s*=\\s*[\"']video/mp4[\"'][^>]*>").matcher(xmp);
                if (item.find()) {
                    String attributes = item.group();
                    Matcher size = Pattern.compile("(?:[A-Za-z_][\\w.-]*:)?Length\\s*=\\s*[\"'](\\d+)[\"']").matcher(attributes);
                    if (size.find()) videoLength = parseLength(size.group(1));
                    Matcher pad = Pattern.compile("(?:[A-Za-z_][\\w.-]*:)?Padding\\s*=\\s*[\"'](\\d+)[\"']").matcher(attributes);
                    if (pad.find()) padding = parseLength(pad.group(1));
                }
            }
            if (videoLength < 16 || padding < 0 || videoLength + padding > length - 2) {
                throw new IOException("这张 JPG 没有可识别的视频，请改从静态壁纸入口添加");
            }
            long start = length - padding - videoLength;
            if (!"ftyp".equals(readType(input, start + 4))) {
                throw new IOException("实况照片的视频数据不完整或暂不支持");
            }
            return new Range(start, videoLength);
        } finally {
            input.close();
        }
    }

    private static long parseLength(String text) throws IOException {
        try {
            long value = Long.parseLong(text);
            if (value < 0 || value > MAX_BYTES) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException error) {
            throw new IOException("实况照片的视频长度无效");
        }
    }

    public static Info inspectAndMute(File file) throws IOException {
        RandomAccessFile input = new RandomAccessFile(file, "rw");
        try {
            Box movie = find(boxes(input, 0, input.length()), "moov");
            List<Box> tracks = boxes(input, movie.payload, movie.end);
            Info result = null;
            List<Box> discarded = new ArrayList<Box>();
            for (Box track : tracks) {
                if (!"trak".equals(track.type)) continue;
                Box media = find(boxes(input, track.payload, track.end), "mdia");
                List<Box> mediaBoxes = boxes(input, media.payload, media.end);
                Box handler = find(mediaBoxes, "hdlr");
                if (!"vide".equals(readType(input, handler.payload + 8))) {
                    discarded.add(track);
                    continue;
                }
                if (result != null) throw new IOException("暂不支持包含多路画面的视频");
                Box header = find(mediaBoxes, "mdhd");
                input.seek(header.payload);
                int version = input.readUnsignedByte();
                if (version != 0 && version != 1) throw new IOException("视频时间信息无效");
                input.seek(header.payload + (version == 1 ? 20 : 12));
                long timescale = unsignedInt(input);
                if (timescale <= 0) throw new IOException("视频时间信息无效");
                Box info = find(mediaBoxes, "minf");
                Box table = find(boxes(input, info.payload, info.end), "stbl");
                List<Box> sampleBoxes = boxes(input, table.payload, table.end);
                Box description = find(sampleBoxes, "stsd");
                input.seek(description.payload + 4);
                if (unsignedInt(input) != 1) throw new IOException("暂不支持切换编码的视频");
                Box sample = find(boxes(input, description.payload + 8, description.end), "avc1");
                if (sample.end - sample.start < 86) throw new IOException("视频编码信息不完整");
                input.seek(sample.start + 32);
                int width = input.readUnsignedShort();
                int height = input.readUnsignedShort();
                if (width < height || width <= 0 || height <= 0 || width > 1280 || height > 720) {
                    throw new IOException("请先转为横屏、分辨率不超过 1280×720 的视频");
                }
                Box config = find(boxes(input, sample.start + 86, sample.end), "avcC");
                input.seek(config.payload);
                if (config.end - config.payload < 7 || input.readUnsignedByte() != 1) {
                    throw new IOException("H.264 编码信息无效");
                }
                int profile = input.readUnsignedByte();
                if (profile != 66 && profile != 77 && profile != 88 && profile != 100) {
                    throw new IOException("请先转为普通 8 位 H.264 视频，不支持 10 位或 HDR");
                }
                Box timing = find(sampleBoxes, "stts");
                input.seek(timing.payload + 4);
                long entries = unsignedInt(input);
                if (entries > (timing.end - timing.payload - 8) / 8) throw new IOException("视频帧信息不完整");
                long samples = 0, ticks = 0;
                for (long index = 0; index < entries; index++) {
                    long count = unsignedInt(input);
                    long delta = unsignedInt(input);
                    if (count > 100000 || delta > 1000000000L || delta == 0) {
                        throw new IOException("视频帧信息无效");
                    }
                    samples += count;
                    ticks += count * delta;
                    if (samples > 4000 || ticks > timescale * 121L) {
                        throw new IOException("请选择 2 分钟以内、每秒不超过 30 帧的短视频");
                    }
                }
                if (samples == 0 || ticks == 0) throw new IOException("视频没有可播放的画面");
                double frameRate = samples * (double) timescale / ticks;
                long durationUs = (long) (ticks * 1000000.0 / timescale);
                if (frameRate > 30.05 || durationUs > MAX_DURATION_US) {
                    throw new IOException("请选择 2 分钟以内、每秒不超过 30 帧的短视频");
                }
                result = new Info(width, height, durationUs / 1000, frameRate);
            }
            if (result == null) throw new IOException("没有找到 H.264 视频，请先转换格式");
            for (Box track : discarded) {
                input.seek(track.start + 4);
                input.writeBytes("free");
            }
            input.getFD().sync();
            return result;
        } finally {
            input.close();
        }
    }

    private static List<Box> boxes(RandomAccessFile input, long start, long end) throws IOException {
        List<Box> result = new ArrayList<Box>();
        while (start < end) {
            if (end - start < 8 || result.size() >= 10000) throw new IOException("MP4 文件结构不完整");
            input.seek(start);
            long length = unsignedInt(input);
            String type = readType(input, start + 4);
            long header = 8;
            if (length == 1) {
                if (end - start < 16) throw new IOException("MP4 文件结构不完整");
                length = input.readLong();
                header = 16;
            } else if (length == 0) {
                length = end - start;
            }
            if (length < header || length > end - start) throw new IOException("MP4 文件结构不完整");
            result.add(new Box(start, start + header, start + length, type));
            start += length;
        }
        return result;
    }

    private static Box find(List<Box> boxes, String type) throws IOException {
        for (Box box : boxes) if (type.equals(box.type)) return box;
        throw new IOException("视频格式暂不支持，请先转为 H.264 MP4");
    }

    private static String readType(RandomAccessFile input, long position) throws IOException {
        input.seek(position);
        byte[] type = new byte[4];
        input.readFully(type);
        return new String(type, "US-ASCII");
    }

    private static long unsignedInt(RandomAccessFile input) throws IOException {
        return input.readInt() & 0xFFFFFFFFL;
    }
}
