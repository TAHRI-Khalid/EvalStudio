package tk.tahri.eval.desktop.document.vision;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;

/**
 * Représentation légère et immuable (par convention) d'une image en niveaux de gris 8 bits.
 * Remplace {@code org.opencv.core.Mat} (CV_8UC1) sans allocation native ni besoin de {@code release()}.
 */
public record GrayImage(int width, int height, byte[] pixels) {

    public GrayImage {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Dimensions invalides : " + width + "x" + height);
        }
        Objects.requireNonNull(pixels, "Le tableau de pixels ne doit pas être null");
        if (pixels.length != (long) width * height) {
            throw new IllegalArgumentException(
                    "Taille du buffer (" + pixels.length + ") incompatible avec " + width + "x" + height);
        }
    }

    public static GrayImage fromFile(Path path) throws IOException {
        BufferedImage img = ImageIO.read(path.toFile());
        if (img == null) {
            return null;
        }
        return fromBufferedImage(img);
    }

    public static GrayImage fromBufferedImage(BufferedImage image) {
        Objects.requireNonNull(image, "L'image source ne doit pas être null");
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage gray = image;
        if (image.getType() != BufferedImage.TYPE_BYTE_GRAY
                || !(image.getRaster().getDataBuffer() instanceof DataBufferByte)) {
            gray = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = gray.createGraphics();
            try {
                g.drawImage(image, 0, 0, null);
            } finally {
                g.dispose();
            }
        }
        byte[] raw = ((DataBufferByte) gray.getRaster().getDataBuffer()).getData();
        byte[] copy;
        if (raw.length == w * h) {
            copy = Arrays.copyOf(raw, raw.length);
        } else {
            copy = new byte[w * h];
            byte[] rowBuf = new byte[w];
            var raster = gray.getRaster();
            for (int y = 0; y < h; y++) {
                raster.getDataElements(0, y, w, 1, rowBuf);
                System.arraycopy(rowBuf, 0, copy, y * w, w);
            }
        }
        return new GrayImage(w, h, copy);
    }

    public BufferedImage toBufferedImage() {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(pixels, 0, dst, 0, pixels.length);
        return img;
    }

    public void writeJpeg(Path path) throws IOException {
        ImageIO.write(toBufferedImage(), "jpg", path.toFile());
    }

    public GrayImage subImage(VisionOps.RectI rect) {
        int rx = Math.clamp(rect.x(), 0, width - 1);
        int ry = Math.clamp(rect.y(), 0, height - 1);
        int rw = Math.clamp(rect.width(), 1, width - rx);
        int rh = Math.clamp(rect.height(), 1, height - ry);
        byte[] out = new byte[rw * rh];
        for (int row = 0; row < rh; row++) {
            System.arraycopy(pixels, (ry + row) * width + rx, out, row * rw, rw);
        }
        return new GrayImage(rw, rh, out);
    }

    /**
     * Extrait une vignette 28x28 pixels centrée sur (x, y) avec fond blanc (255) en cas de débordement.
     */
    public GrayImage safeCrop28(int x, int y) {
        final int size = 28;
        byte[] out = new byte[size * size];
        if (x >= 0 && y >= 0 && x + size <= width && y + size <= height) {
            for (int row = 0; row < size; row++) {
                System.arraycopy(pixels, (y + row) * width + x, out, row * size, size);
            }
            return new GrayImage(size, size, out);
        }

        Arrays.fill(out, (byte) 255);
        int srcX = Math.clamp(x, 0, width);
        int srcY = Math.clamp(y, 0, height);
        int srcW = Math.clamp(size - (srcX - x), 0, width - srcX);
        int srcH = Math.clamp(size - (srcY - y), 0, height - srcY);

        if (srcW > 0 && srcH > 0) {
            int dstX = Math.max(0, srcX - x);
            int dstY = Math.max(0, srcY - y);
            for (int row = 0; row < srcH; row++) {
                System.arraycopy(pixels, (srcY + row) * width + srcX, out, (dstY + row) * size + dstX, srcW);
            }
        }
        return new GrayImage(size, size, out);
    }

    /**
     * Calcule la luminosité moyenne (0..255) — boucle plate auto-vectorisable par le JIT C2.
     */
    public double mean() {
        long sum = 0L;
        byte[] data = pixels;
        for (byte b : data) {
            sum += (b & 0xFF);
        }
        return (double) sum / data.length;
    }

    public GrayImage rotate90Clockwise() {
        int dstW = height;
        int dstH = width;
        byte[] dst = new byte[dstW * dstH];
        byte[] src = pixels;
        for (int y = 0; y < height; y++) {
            int srcRow = y * width;
            int dstCol = dstW - 1 - y;
            for (int x = 0; x < width; x++) {
                dst[x * dstW + dstCol] = src[srcRow + x];
            }
        }
        return new GrayImage(dstW, dstH, dst);
    }

    public GrayImage rotate180() {
        int len = pixels.length;
        byte[] dst = new byte[len];
        byte[] src = pixels;
        for (int i = 0; i < len; i++) {
            dst[len - 1 - i] = src[i];
        }
        return new GrayImage(width, height, dst);
    }
}
