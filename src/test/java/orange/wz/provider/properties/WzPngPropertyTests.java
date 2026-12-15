package orange.wz.provider.properties;

import orange.wz.provider.WzImage;
import orange.wz.provider.tools.BinaryReader;
import orange.wz.provider.tools.BinaryWriter;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class WzPngPropertyTests {
    @Test
    void oddDimensionsFallBackToFullSizeWithoutChangingScale() throws Exception {
        WzPngProperty png = png(10, 11, 1, redPixels(110), false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(9, 10));
        assertEquals(1, png.getScale());
        png.clearImage();
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(0, 0));
    }

    @Test
    void divisibleDimensionsAlsoFallBackWhenPayloadIsFullSize() throws Exception {
        WzPngProperty png = png(4, 4, 1, redPixels(16), false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(3, 3));
    }

    @Test
    void validScaledPayloadStillUpscales() throws Exception {
        byte[] pixels = {(byte) 0x00, (byte) 0xFF, (byte) 0xF0, (byte) 0xF0};
        WzPngProperty png = png(4, 2, 1, pixels, false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(1, 1));
        assertEquals(0xFF00FF00, png.getImage(false).getRGB(3, 1));
    }

    @Test
    void missingZlibTrailerIsAcceptedWhenPixelsAreComplete() throws Exception {
        WzPngProperty png = png(10, 11, 1, redPixels(110), true);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(9, 10));
    }

    @Test
    void incompleteAndExcessPixelsAreRejected() throws Exception {
        WzPngProperty shortPng = png(10, 11, 1, redPixels(109), false);
        WzPngProperty longPng = png(10, 11, 1, redPixels(111), false);
        assertThrows(IllegalArgumentException.class, () -> shortPng.getImage(false));
        assertThrows(IllegalArgumentException.class, () -> longPng.getImage(false));
    }

    @Test
    void normalScaleZeroStillDecodes() throws Exception {
        WzPngProperty png = png(2, 2, 0, redPixels(4), false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(1, 1));
    }

    @Test
    void normalScaleZeroPreservesCompatibilityWithTrailingData() throws Exception {
        WzPngProperty png = png(2, 2, 0, redPixels(5), false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(1, 1));
    }

    @Test
    void invalidScaleExponentCanFallBackToFullSize() throws Exception {
        WzPngProperty png = png(2, 2, 31, redPixels(4), false);
        assertEquals(0xFFFF0000, png.getImage(false).getRGB(1, 1));
        assertEquals(31, png.getScale());
    }

    @Test
    void decodingSnapshotKeepsSourceCacheAndScaleIndependent() throws Exception {
        WzPngProperty original = png(10, 11, 1, redPixels(110), false);
        WzPngProperty snapshot = original.snapshotForDecoding();
        int position = original.getWzImage().getReader().getPosition();
        assertEquals(0xFFFF0000, snapshot.getImage(false).getRGB(9, 10));
        assertEquals(position, original.getWzImage().getReader().getPosition());
        assertNotSame(original.getWzImage().getReader(), snapshot.getWzImage().getReader());
        assertEquals(1, original.getScale());
        assertNotSame(snapshot.getImage(false), original.getImage(false));
    }

    private byte[] redPixels(int count) {
        byte[] pixels = new byte[count * 2];
        for (int i = 1; i < pixels.length; i += 2) pixels[i] = (byte) 0xFF;
        return pixels;
    }

    private WzPngProperty png(int width, int height, int scale, byte[] pixels, boolean truncateTrailer) throws Exception {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (DeflaterOutputStream zip = new DeflaterOutputStream(compressed)) {
            zip.write(pixels);
        }
        byte[] bytes = compressed.toByteArray();
        if (truncateTrailer) bytes = Arrays.copyOf(bytes, bytes.length - 4);
        BinaryWriter writer = new BinaryWriter();
        writer.writeCompressedInt(width);
        writer.writeCompressedInt(height);
        writer.writeCompressedInt(WzPngFormat.ARGB4444.getValue());
        writer.putByte((byte) scale);
        writer.putInt(0);
        writer.putInt(bytes.length + 1);
        writer.putByte((byte) 0);
        writer.putBytes(bytes);
        BinaryReader reader = new BinaryReader(writer.output(), new byte[4], new byte[128]);
        WzImage image = new WzImage("test.img", null, reader);
        WzPngProperty png = new WzPngProperty("png", image, image);
        png.setData(reader);
        return png;
    }
}
