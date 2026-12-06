package dev.lowtide;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;

/** Decodes a background file into ARGB frames. No Minecraft code in here. */
public abstract class Media implements AutoCloseable {
    private static final int MAX_GIF_FRAMES = 300;

    public volatile int width, height;
    public volatile String error;
    /** Menu color worked out from a video, or -1 if not known yet. */
    public volatile int accentHint = -1;

    /** Newest frame if it changed since the last call, otherwise null. */
    public abstract int[] poll();

    /** Gives raw RGBA bytes of a new frame to the caller, if there is one. Only videos do this. */
    public boolean withRawFrame(java.util.function.Consumer<byte[]> use) {
        return false;
    }

    @Override
    public void close() {}

    public static boolean supported(Path p) {
        return p.getFileName().toString().toLowerCase(Locale.ROOT)
                .matches(".*\\.(png|jpe?g|bmp|gif|mp4|webm|mov|mkv)");
    }

    public static Media open(Path p) throws IOException {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.matches(".*\\.(mp4|webm|mov|mkv)")) return new Video(p);
        if (n.endsWith(".gif")) return new Frames(readGif(p));
        BufferedImage img = ImageIO.read(p.toFile());
        if (img == null) throw new IOException("Unreadable image");
        return new Frames(List.of(new Frame(fit(img), 0)));
    }

    private static BufferedImage fit(BufferedImage src) {
        double s = Math.min(1.0, Math.min((double) Settings.maxW() / src.getWidth(), (double) Settings.maxH() / src.getHeight()));
        int w = Math.max(1, (int) (src.getWidth() * s)), h = Math.max(1, (int) (src.getHeight() * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private record Frame(BufferedImage image, int millis) {}

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        var list = root.getElementsByTagName(name);
        return list.getLength() == 0 ? null : (IIOMetadataNode) list.item(0);
    }

    private static int num(IIOMetadataNode node, String attr) {
        return node == null || node.getAttribute(attr).isEmpty() ? 0 : Integer.parseInt(node.getAttribute(attr));
    }

    private static List<Frame> readGif(Path p) throws IOException {
        List<Frame> frames = new ArrayList<>();
        try (ImageInputStream in = ImageIO.createImageInputStream(p.toFile())) {
            ImageReader r = ImageIO.getImageReadersByFormatName("gif").next();
            try {
                r.setInput(in);
                var stream = r.getStreamMetadata();
                var screen = child((IIOMetadataNode) stream.getAsTree(stream.getNativeMetadataFormatName()),
                        "LogicalScreenDescriptor");
                int w = num(screen, "logicalScreenWidth"), h = num(screen, "logicalScreenHeight");
                int count = Math.min(r.getNumImages(true), MAX_GIF_FRAMES);
                // Keep all frames under about 120 MB so the game never runs short of memory.
                double sc = Math.min(1.0, Math.min((double) Settings.maxW() / Math.max(1, w), (double) Settings.maxH() / Math.max(1, h)));
                long perFrame = Math.max(1L, (long) (w * sc) * (long) (h * sc));
                count = (int) Math.max(1, Math.min(count, 30_000_000L / perFrame));
                if (w <= 0 || h <= 0) { w = r.getWidth(0); h = r.getHeight(0); }
                if ((long) w * h > 4096L * 4096L) throw new IOException("GIF is too large");
                BufferedImage canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                for (int i = 0; i < count; i++) {
                    BufferedImage part = r.read(i);
                    var meta = r.getImageMetadata(i);
                    var root = (IIOMetadataNode) meta.getAsTree(meta.getNativeMetadataFormatName());
                    var pos = child(root, "ImageDescriptor");
                    var gce = child(root, "GraphicControlExtension");
                    int x = num(pos, "imageLeftPosition"), y = num(pos, "imageTopPosition");
                    String disposal = gce == null ? "none" : gce.getAttribute("disposalMethod");
                    BufferedImage before = disposal.equals("restoreToPrevious") ? copy(canvas) : null;
                    Graphics2D g = canvas.createGraphics();
                    g.drawImage(part, x, y, null);
                    g.dispose();
                    int delay = num(gce, "delayTime") * 10;
                    frames.add(new Frame(fit(canvas), delay < 20 ? 100 : delay));
                    if (disposal.equals("restoreToBackgroundColor")) {
                        g = canvas.createGraphics();
                        g.setComposite(AlphaComposite.Clear);
                        g.fillRect(x, y, part.getWidth(), part.getHeight());
                        g.dispose();
                    } else if (before != null) {
                        canvas = before;
                    }
                }
            } finally {
                r.dispose();
            }
        }
        if (frames.isEmpty()) throw new IOException("GIF has no frames");
        return frames;
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        out.setData(src.getData());
        return out;
    }

    /** Still pictures and GIFs. */
    private static final class Frames extends Media {
        private final int[][] pixels;
        private final int[] ends;
        private final long start = System.nanoTime();
        private int last = -1;

        Frames(List<Frame> frames) {
            width = frames.get(0).image.getWidth();
            height = frames.get(0).image.getHeight();
            pixels = new int[frames.size()][];
            ends = new int[frames.size()];
            int t = 0;
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = frames.get(i).image.getRGB(0, 0, width, height, null, 0, width);
                ends[i] = t += frames.get(i).millis;
            }
        }

        @Override
        public int[] poll() {
            int total = ends[ends.length - 1], i = 0;
            if (total > 0) {
                long now = (System.nanoTime() - start) / 1_000_000 % total;
                while (now >= ends[i]) i++;
            }
            if (i == last) return null;
            last = i;
            return pixels[i];
        }
    }

    /** Video, streamed from an ffmpeg process at up to 60 fps. No audio. */
    private static final class Video extends Media {
        private final Process process;
        private final int w, h;
        private final Object lock = new Object();
        private byte[] ready, back;
        private boolean fresh;
        private volatile boolean closed;

        Video(Path file) throws IOException {
            w = Settings.maxW();
            h = Settings.maxH();
            width = w;
            height = h;
            ready = new byte[w * h * 4];
            back = new byte[w * h * 4];
            String exe = System.getProperty("os.name").startsWith("Windows") ? "ffmpeg.exe" : "ffmpeg";
            Path local = file.resolveSibling(exe);
            String ffmpeg = java.nio.file.Files.exists(local) ? local.toString() : "ffmpeg";
            try {
                process = new ProcessBuilder(ffmpeg, "-loglevel", "quiet", "-nostdin",
                        "-stream_loop", "-1", "-re", "-i", file.toAbsolutePath().toString(), "-an",
                        "-vf", "scale=" + w + ":" + h + ":force_original_aspect_ratio=increase:flags=bicubic,crop="
                                + w + ":" + h + ",fps=60",
                        "-f", "rawvideo", "-pix_fmt", "rgba", "-")
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            } catch (IOException e) {
                throw new IOException("Videos need ffmpeg (see README)", e);
            }
            Thread t = new Thread(this::read, "lowtide-video");
            t.setDaemon(true);
            t.start();
        }

        private void read() {
            try (DataInputStream in = new DataInputStream(process.getInputStream())) {
                int n = 0;
                while (!closed) {
                    in.readFully(back);
                    synchronized (lock) {
                        byte[] t = ready;
                        ready = back;
                        back = t;
                        fresh = true;
                    }
                    if (n++ % 30 == 0) accentHint = sample();
                }
            } catch (IOException e) {
                if (!closed) error = "Video could not be played";
            }
        }

        private int sample() {
            int[] px = new int[4000];
            int stride = Math.max(1, w * h / px.length);
            byte[] b = ready;
            for (int i = 0; i < px.length; i++) {
                int j = Math.min(w * h - 1, i * stride) * 4;
                px[i] = 0xFF000000 | (b[j] & 255) << 16 | (b[j + 1] & 255) << 8 | (b[j + 2] & 255);
            }
            return Palette.accent(px);
        }

        @Override
        public int[] poll() {
            return null;
        }

        @Override
        public boolean withRawFrame(java.util.function.Consumer<byte[]> use) {
            synchronized (lock) {
                if (!fresh) return false;
                use.accept(ready);
                fresh = false;
                return true;
            }
        }

        @Override
        public void close() {
            closed = true;
            process.destroyForcibly();
        }
    }
}
