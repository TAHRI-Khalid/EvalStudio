package tk.tahri.eval.desktop.document.vision;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Moteur de traitement d'image 2D 100 % Java 27 (sans dépendance native OpenCV).
 * Implémente le redimensionnement bilinéaire, la rotation affine, le flou gaussien séparable,
 * les seuillages Otsu et adaptatif gaussien, l'extraction de composantes connexes,
 * le redressement par homographie et l'annotation des copies.
 */
public final class VisionOps {

    private static final int PARALLEL_PIXEL_THRESHOLD = 100_000;

    private VisionOps() {
    }

    public record Point2d(double x, double y) {
    }

    public record RectI(int x, int y, int width, int height) {
        public RectI {
            if (width < 0 || height < 0) {
                throw new IllegalArgumentException("Dimensions de rectangle négatives : " + width + "x" + height);
            }
        }
    }

    public record ConnectedComponent(int area, RectI bounds, double cx, double cy) {
    }

    public record QuestionAnnotation(double x, double startY, double endY, Color color, String label) {
    }

    public sealed interface ThresholdMode permits ThresholdMode.Otsu, ThresholdMode.AdaptiveGaussian {
        record Otsu() implements ThresholdMode {
        }

        record AdaptiveGaussian(int blockSize, double c) implements ThresholdMode {
            public AdaptiveGaussian {
                if (blockSize < 3 || (blockSize & 1) == 0) {
                    throw new IllegalArgumentException("blockSize doit être impair et >= 3 : " + blockSize);
                }
            }
        }
    }

    /**
     * Redimensionnement par interpolation bilinéaire (alignement centré compatible OpenCV INTER_LINEAR).
     */
    public static GrayImage resizeBilinear(GrayImage src, int dstW, int dstH) {
        if (dstW <= 0 || dstH <= 0) {
            throw new IllegalArgumentException("Dimensions de destination invalides : " + dstW + "x" + dstH);
        }
        int srcW = src.width();
        int srcH = src.height();
        byte[] srcPx = src.pixels();
        byte[] dstPx = new byte[dstW * dstH];

        double scaleX = (double) srcW / dstW;
        double scaleY = (double) srcH / dstH;

        IntStream rows = IntStream.range(0, dstH);
        if ((long) dstW * dstH >= PARALLEL_PIXEL_THRESHOLD) {
            rows = rows.parallel();
        }

        rows.forEach(dy -> {
            double sy = Math.clamp((dy + 0.5) * scaleY - 0.5, 0.0, srcH - 1.0);

            int y0 = (int) sy;
            int y1 = Math.min(y0 + 1, srcH - 1);
            double fy = sy - y0;
            double fy1 = 1.0 - fy;

            int row0 = y0 * srcW;
            int row1 = y1 * srcW;
            int dstRow = dy * dstW;

            for (int dx = 0; dx < dstW; dx++) {
                double sx = Math.clamp((dx + 0.5) * scaleX - 0.5, 0.0, srcW - 1.0);

                int x0 = (int) sx;
                int x1 = Math.min(x0 + 1, srcW - 1);
                double fx = sx - x0;
                double fx1 = 1.0 - fx;

                double v00 = srcPx[row0 + x0] & 0xFF;
                double v01 = srcPx[row0 + x1] & 0xFF;
                double v10 = srcPx[row1 + x0] & 0xFF;
                double v11 = srcPx[row1 + x1] & 0xFF;

                double val = (v00 * fx1 + v01 * fx) * fy1 + (v10 * fx1 + v11 * fx) * fy;
                dstPx[dstRow + dx] = (byte) Math.clamp(Math.round(val), 0, 255);
            }
        });

        return new GrayImage(dstW, dstH, dstPx);
    }

    /**
     * Rotation affine autour du centre avec interpolation bilinéaire (remplace getRotationMatrix2D + warpAffine).
     */
    public static GrayImage rotateAffine(GrayImage src, double angleDegrees) {
        int w = src.width();
        int h = src.height();
        byte[] srcPx = src.pixels();
        byte[] dstPx = new byte[w * h];

        double rad = Math.toRadians(angleDegrees);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double cx = w / 2.0;
        double cy = h / 2.0;

        for (int dy = 0; dy < h; dy++) {
            double yOff = dy - cy;
            int dstRow = dy * w;
            for (int dx = 0; dx < w; dx++) {
                double xOff = dx - cx;
                double sx = cos * xOff - sin * yOff + cx;
                double sy = sin * xOff + cos * yOff + cy;
                dstPx[dstRow + dx] = sampleBilinear(srcPx, w, h, sx, sy, (byte) 255);
            }
        }
        return new GrayImage(w, h, dstPx);
    }

    /**
     * Flou gaussien 5x5 séparable (noyau [1, 4, 6, 4, 1] / 16).
     */
    public static GrayImage gaussianBlur5x5(GrayImage src) {
        int w = src.width();
        int h = src.height();
        byte[] srcPx = src.pixels();
        int[] temp = new int[w * h];
        byte[] dstPx = new byte[w * h];

        // Passe horizontale
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int xm2 = reflect101(x - 2, w);
                int xm1 = reflect101(x - 1, w);
                int xp1 = reflect101(x + 1, w);
                int xp2 = reflect101(x + 2, w);
                temp[row + x] = (srcPx[row + xm2] & 0xFF)
                        + ((srcPx[row + xm1] & 0xFF) << 2)
                        + (srcPx[row + x] & 0xFF) * 6
                        + ((srcPx[row + xp1] & 0xFF) << 2)
                        + (srcPx[row + xp2] & 0xFF);
            }
        }

        // Passe verticale (division par 256 avec arrondi)
        for (int y = 0; y < h; y++) {
            int ym2 = reflect101(y - 2, h) * w;
            int ym1 = reflect101(y - 1, h) * w;
            int y0 = y * w;
            int yp1 = reflect101(y + 1, h) * w;
            int yp2 = reflect101(y + 2, h) * w;
            for (int x = 0; x < w; x++) {
                int sum = temp[ym2 + x]
                        + (temp[ym1 + x] << 2)
                        + temp[y0 + x] * 6
                        + (temp[yp1 + x] << 2)
                        + temp[yp2 + x];
                dstPx[y0 + x] = (byte) ((sum + 128) >>> 8);
            }
        }

        return new GrayImage(w, h, dstPx);
    }

    /**
     * Binarisation inversée (pixels sombres -> true) selon la stratégie choisie.
     */
    public static boolean[] thresholdInverted(GrayImage src, ThresholdMode mode) {
        return switch (mode) {
            case ThresholdMode.Otsu() -> thresholdOtsuInv(src);
            case ThresholdMode.AdaptiveGaussian(int blockSize, double c) ->
                    adaptiveThresholdGaussianInv(src, blockSize, c);
        };
    }

    private static boolean[] thresholdOtsuInv(GrayImage src) {
        byte[] px = src.pixels();
        int total = px.length;
        int[] hist = new int[256];
        for (byte b : px) {
            hist[b & 0xFF]++;
        }

        double sumTotal = 0.0;
        for (int i = 0; i < 256; i++) {
            sumTotal += (double) i * hist[i];
        }

        double sumB = 0.0;
        int wB = 0;
        double maxVariance = -1.0;
        int bestThreshold = 128;

        for (int t = 0; t < 256; t++) {
            wB += hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;

            sumB += (double) t * hist[t];
            double mB = sumB / wB;
            double mF = (sumTotal - sumB) / wF;
            double diff = mB - mF;
            double variance = (double) wB * wF * diff * diff;
            if (variance > maxVariance) {
                maxVariance = variance;
                bestThreshold = t;
            }
        }

        boolean[] binary = new boolean[total];
        for (int i = 0; i < total; i++) {
            binary[i] = (px[i] & 0xFF) <= bestThreshold;
        }
        return binary;
    }

    private static boolean[] adaptiveThresholdGaussianInv(GrayImage src, int blockSize, double c) {
        int w = src.width();
        int h = src.height();
        byte[] px = src.pixels();
        int radius = blockSize / 2;

        // Noyau gaussien 1D compatible OpenCV getGaussianKernel
        double sigma = 0.3 * ((blockSize - 1) * 0.5 - 1.0) + 0.8;
        float[] kernel = new float[blockSize];
        double kSum = 0.0;
        for (int i = -radius; i <= radius; i++) {
            double val = Math.exp(-(i * i) / (2.0 * sigma * sigma));
            kernel[i + radius] = (float) val;
            kSum += val;
        }
        for (int i = 0; i < blockSize; i++) {
            kernel[i] = (float) (kernel[i] / kSum);
        }

        float[] temp = new float[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float acc = 0f;
                for (int k = -radius; k <= radius; k++) {
                    int sx = reflect101(x + k, w);
                    acc += (px[row + sx] & 0xFF) * kernel[k + radius];
                }
                temp[row + x] = acc;
            }
        }

        boolean[] binary = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float acc = 0f;
                for (int k = -radius; k <= radius; k++) {
                    int sy = reflect101(y + k, h);
                    acc += temp[sy * w + x] * kernel[k + radius];
                }
                binary[row + x] = (px[row + x] & 0xFF) <= (acc - c);
            }
        }
        return binary;
    }

    /**
     * Extraction des composantes connexes (8-connexité) par BFS sur file primitive {@code int[]}.
     * Fournit aire, boîte englobante et centroïde exact en une seule passe (zéro allocation par pixel).
     */
    public static List<ConnectedComponent> findConnectedComponents(boolean[] binary, int w, int h) {
        int total = w * h;
        boolean[] visited = new boolean[total];
        int[] queue = new int[total];
        List<ConnectedComponent> components = new ArrayList<>();

        for (int start = 0; start < total; start++) {
            if (!binary[start] || visited[start]) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            visited[start] = true;

            int area = 0;
            long sumX = 0L;
            long sumY = 0L;
            int minX = w;
            int maxX = 0;
            int minY = h;
            int maxY = 0;

            while (head < tail) {
                int idx = queue[head++];
                int cy = idx / w;
                int cx = idx - cy * w;

                area++;
                sumX += cx;
                sumY += cy;
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;

                int yFrom = Math.max(0, cy - 1);
                int yTo = Math.min(h - 1, cy + 1);
                int xFrom = Math.max(0, cx - 1);
                int xTo = Math.min(w - 1, cx + 1);

                for (int ny = yFrom; ny <= yTo; ny++) {
                    int nRow = ny * w;
                    for (int nx = xFrom; nx <= xTo; nx++) {
                        int nIdx = nRow + nx;
                        if (binary[nIdx] && !visited[nIdx]) {
                            visited[nIdx] = true;
                            queue[tail++] = nIdx;
                        }
                    }
                }
            }

            RectI bounds = new RectI(minX, minY, maxX - minX + 1, maxY - minY + 1);
            components.add(new ConnectedComponent(area, bounds, (double) sumX / area, (double) sumY / area));
        }

        return components;
    }

    /**
     * Calcule la matrice d'homographie inverse 3x3 (destination -> source) à partir de 4 paires de points.
     * Résolution du système linéaire 8x8 par élimination de Gauss avec pivot partiel.
     */
    public static double[] computeInverseHomography(Point2d[] src, Point2d[] dst) {
        if (src.length != 4 || dst.length != 4) {
            throw new IllegalArgumentException("Exactement 4 points source et 4 points destination sont requis");
        }

        double[][] a = new double[8][9];
        for (int i = 0; i < 4; i++) {
            double dx = dst[i].x();
            double dy = dst[i].y();
            double sx = src[i].x();
            double sy = src[i].y();

            int r0 = i * 2;
            a[r0][0] = dx;
            a[r0][1] = dy;
            a[r0][2] = 1.0;
            a[r0][3] = 0.0;
            a[r0][4] = 0.0;
            a[r0][5] = 0.0;
            a[r0][6] = -dx * sx;
            a[r0][7] = -dy * sx;
            a[r0][8] = sx;

            int r1 = r0 + 1;
            a[r1][0] = 0.0;
            a[r1][1] = 0.0;
            a[r1][2] = 0.0;
            a[r1][3] = dx;
            a[r1][4] = dy;
            a[r1][5] = 1.0;
            a[r1][6] = -dx * sy;
            a[r1][7] = -dy * sy;
            a[r1][8] = sy;
        }

        // Élimination de Gauss avec pivot partiel
        for (int col = 0; col < 8; col++) {
            int pivot = col;
            double maxAbs = Math.abs(a[col][col]);
            for (int row = col + 1; row < 8; row++) {
                double abs = Math.abs(a[row][col]);
                if (abs > maxAbs) {
                    maxAbs = abs;
                    pivot = row;
                }
            }
            if (maxAbs < 1e-12) {
                throw new IllegalStateException("Système d'homographie singulier (points colinéaires)");
            }
            if (pivot != col) {
                double[] tmp = a[col];
                a[col] = a[pivot];
                a[pivot] = tmp;
            }

            double diag = a[col][col];
            for (int j = col; j <= 8; j++) {
                a[col][j] /= diag;
            }
            for (int row = 0; row < 8; row++) {
                if (row == col) continue;
                double factor = a[row][col];
                if (factor == 0.0) continue;
                for (int j = col; j <= 8; j++) {
                    a[row][j] -= factor * a[col][j];
                }
            }
        }

        return new double[]{
                a[0][8], a[1][8], a[2][8],
                a[3][8], a[4][8], a[5][8],
                a[6][8], a[7][8], 1.0
        };
    }

    /**
     * Applique la transformation perspective (homographie inverse) avec interpolation bilinéaire.
     * Parallélisé par lignes sur les cœurs CPU pour les grandes images.
     */
    public static GrayImage warpPerspective(GrayImage src, double[] invH, int dstW, int dstH) {
        int srcW = src.width();
        int srcH = src.height();
        byte[] srcPx = src.pixels();
        byte[] dstPx = new byte[dstW * dstH];

        double h0 = invH[0], h1 = invH[1], h2 = invH[2];
        double h3 = invH[3], h4 = invH[4], h5 = invH[5];
        double h6 = invH[6], h7 = invH[7], h8 = invH[8];

        IntStream rows = IntStream.range(0, dstH);
        if ((long) dstW * dstH >= PARALLEL_PIXEL_THRESHOLD) {
            rows = rows.parallel();
        }

        rows.forEach(dy -> {
            double baseX = h1 * dy + h2;
            double baseY = h4 * dy + h5;
            double baseW = h7 * dy + h8;
            int dstRow = dy * dstW;

            for (int dx = 0; dx < dstW; dx++) {
                double denom = h6 * dx + baseW;
                if (Math.abs(denom) < 1e-12) {
                    dstPx[dstRow + dx] = 0;
                    continue;
                }
                double invDenom = 1.0 / denom;
                double sx = (h0 * dx + baseX) * invDenom;
                double sy = (h3 * dx + baseY) * invDenom;
                dstPx[dstRow + dx] = sampleBilinear(srcPx, srcW, srcH, sx, sy, (byte) 0);
            }
        });

        return new GrayImage(dstW, dstH, dstPx);
    }

    /**
     * Convertit la page en couleur et dessine les barres de correction et les notes avant sauvegarde JPEG.
     */
    public static void annotateAndSaveJpeg(GrayImage gray, List<QuestionAnnotation> annotations, Path outputPath)
            throws IOException {
        BufferedImage rgb = new BufferedImage(gray.width(), gray.height(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.drawImage(gray.toBufferedImage(), 0, 0, null);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setFont(new Font(Font.SANS_SERIF, Font.ITALIC | Font.BOLD, 16));
            FontMetrics fm = g.getFontMetrics();

            for (QuestionAnnotation ann : annotations) {
                g.setColor(ann.color());
                int x = (int) Math.round(ann.x());
                int y1 = (int) Math.round(ann.startY());
                int y2 = (int) Math.round(ann.endY());
                g.drawLine(x, y1, x, y2);

                String text = ann.label();
                int textW = fm.stringWidth(text);
                int textX = x - textW - 5;
                int textY = (int) Math.round((ann.startY() + ann.endY()) / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0);
                g.drawString(text, textX, textY);
            }
        } finally {
            g.dispose();
        }
        ImageIO.write(rgb, "jpg", outputPath.toFile());
    }

    private static byte sampleBilinear(byte[] srcPx, int srcW, int srcH, double sx, double sy, byte borderValue) {
        if (sx < 0.0 || sy < 0.0 || sx > srcW - 1.0 || sy > srcH - 1.0) {
            return borderValue;
        }
        int x0 = (int) sx;
        int y0 = (int) sy;
        int x1 = Math.min(x0 + 1, srcW - 1);
        int y1 = Math.min(y0 + 1, srcH - 1);
        double fx = sx - x0;
        double fy = sy - y0;
        double fx1 = 1.0 - fx;
        double fy1 = 1.0 - fy;

        int row0 = y0 * srcW;
        int row1 = y1 * srcW;
        double v00 = srcPx[row0 + x0] & 0xFF;
        double v01 = srcPx[row0 + x1] & 0xFF;
        double v10 = srcPx[row1 + x0] & 0xFF;
        double v11 = srcPx[row1 + x1] & 0xFF;

        double val = (v00 * fx1 + v01 * fx) * fy1 + (v10 * fx1 + v11 * fx) * fy;
        return (byte) Math.clamp(Math.round(val), 0, 255);
    }

    private static int reflect101(int i, int limit) {
        if (limit <= 1) return 0;
        while (i < 0 || i >= limit) {
            if (i < 0) {
                i = -i;
            }
            if (i >= limit) {
                i = 2 * limit - 2 - i;
            }
        }
        return i;
    }
}
