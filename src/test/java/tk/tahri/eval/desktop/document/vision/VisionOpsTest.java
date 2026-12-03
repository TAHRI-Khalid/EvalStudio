package tk.tahri.eval.desktop.document.vision;

import org.junit.jupiter.api.Test;
import tk.tahri.eval.desktop.document.vision.VisionOps.ConnectedComponent;
import tk.tahri.eval.desktop.document.vision.VisionOps.Point2d;
import tk.tahri.eval.desktop.document.vision.VisionOps.ThresholdMode;

import javax.imageio.ImageIO;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VisionOpsTest {

    @Test
    void testGrayImageRotationsMeanAndSafeCrop28() {
        byte[] px = {
                10, 20, 30,
                40, 50, 60
        };
        GrayImage img = new GrayImage(3, 2, px);
        assertEquals(35.0, img.mean(), 1e-6);

        GrayImage rot90 = img.rotate90Clockwise();
        assertEquals(2, rot90.width());
        assertEquals(3, rot90.height());
        assertArrayEquals(new byte[]{40, 10, 50, 20, 60, 30}, rot90.pixels());

        GrayImage rot180 = img.rotate180();
        assertEquals(3, rot180.width());
        assertEquals(2, rot180.height());
        assertArrayEquals(new byte[]{60, 50, 40, 30, 20, 10}, rot180.pixels());

        // safeCrop28 en débordement (doit compléter par du blanc 255)
        GrayImage crop = img.safeCrop28(-2, -1);
        assertEquals(28, crop.width());
        assertEquals(28, crop.height());
        assertEquals(255, crop.pixels()[0] & 0xFF);
        assertEquals(10, crop.pixels()[1 * 28 + 2] & 0xFF);
        assertEquals(60, crop.pixels()[2 * 28 + 4] & 0xFF);
    }

    @Test
    void testOtsuAndConnectedComponentMarkerDetection() {
        int size = 200;
        byte[] pixels = new byte[size * size];
        Arrays.fill(pixels, (byte) 245);

        // Dessiner un repère carré noir 24x24 centré à (60, 70) -> [48..71] x [58..81]
        for (int y = 58; y < 82; y++) {
            for (int x = 48; x < 72; x++) {
                pixels[y * size + x] = 15;
            }
        }

        GrayImage roi = new GrayImage(size, size, pixels);
        GrayImage blurred = VisionOps.gaussianBlur5x5(roi);
        boolean[] binary = VisionOps.thresholdInverted(blurred, new ThresholdMode.Otsu());
        List<ConnectedComponent> components = VisionOps.findConnectedComponents(binary, size, size);

        assertEquals(1, components.size(), "Un seul repère doit être détecté");
        ConnectedComponent comp = components.getFirst();
        assertTrue(comp.area() >= 500 && comp.area() <= 650, "Aire attendue ~576, obtenu : " + comp.area());
        assertEquals(59.5, comp.cx(), 0.5);
        assertEquals(69.5, comp.cy(), 0.5);
    }

    @Test
    void testAdaptiveGaussianThresholdUnderUnevenLighting() {
        int size = 200;
        byte[] pixels = new byte[size * size];
        // Gradient d'éclairage marqué de gauche (100) à droite (245)
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                pixels[y * size + x] = (byte) (100 + (145 * x) / size);
            }
        }
        // Repère sombre 24x24 dans la zone sombre à gauche
        for (int y = 80; y < 104; y++) {
            for (int x = 30; x < 54; x++) {
                pixels[y * size + x] = 20;
            }
        }

        GrayImage roi = new GrayImage(size, size, pixels);
        GrayImage blurred = VisionOps.gaussianBlur5x5(roi);
        boolean[] binary = VisionOps.thresholdInverted(blurred, new ThresholdMode.AdaptiveGaussian(25, 10.0));
        List<ConnectedComponent> components = VisionOps.findConnectedComponents(binary, size, size);

        boolean foundMarker = components.stream().anyMatch(c ->
                c.area() >= 250 && c.area() <= 3500
                        && Math.abs(c.cx() - 41.5) < 2.0
                        && Math.abs(c.cy() - 91.5) < 2.0);
        assertTrue(foundMarker, "Le repère doit être détecté même sous un éclairage non uniforme");
    }

    @Test
    void testHomographyAndWarpPerspective() {
        int srcW = 200, srcH = 200;
        byte[] srcPx = new byte[srcW * srcH];
        Arrays.fill(srcPx, (byte) 255);

        // Placer un carré noir 10x10 au centre d'un quadrilatère décalé [20..180] x [30..170]
        // Centre géométrique du quadrilatère = (100, 100)
        for (int y = 95; y <= 105; y++) {
            for (int x = 95; x <= 105; x++) {
                srcPx[y * srcW + x] = 0;
            }
        }

        GrayImage srcImg = new GrayImage(srcW, srcH, srcPx);
        Point2d[] srcPts = {
                new Point2d(20, 30),
                new Point2d(180, 30),
                new Point2d(20, 170),
                new Point2d(180, 170)
        };
        Point2d[] dstPts = {
                new Point2d(0, 0),
                new Point2d(100, 0),
                new Point2d(0, 100),
                new Point2d(100, 100)
        };

        double[] invH = VisionOps.computeInverseHomography(srcPts, dstPts);
        GrayImage warped = VisionOps.warpPerspective(srcImg, invH, 100, 100);

        // Le centre (50, 50) de l'image redressée doit correspondre au carré noir (pixel ~0)
        int centerVal = warped.pixels()[50 * 100 + 50] & 0xFF;
        int cornerVal = warped.pixels()[5 * 100 + 5] & 0xFF;
        assertTrue(centerVal < 20, "Le centre redressé doit être noir, obtenu : " + centerVal);
        assertTrue(cornerVal > 240, "Le coin redressé doit rester blanc, obtenu : " + cornerVal);
    }

    @Test
    void testWebPImageIOReaderRegistered() {
        var readers = ImageIO.getImageReadersByMIMEType("image/webp");
        assertTrue(readers.hasNext(), "Le plugin Java pur TwelveMonkeys WebP doit être enregistré auprès d'ImageIO");
    }
}
