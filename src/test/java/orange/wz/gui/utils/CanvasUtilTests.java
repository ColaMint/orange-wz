package orange.wz.gui.utils;

import orange.wz.provider.WzImage;
import orange.wz.provider.properties.WzCanvasProperty;
import orange.wz.provider.properties.WzPngFormat;
import orange.wz.provider.properties.WzPngProperty;
import orange.wz.provider.tools.BinaryReader;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CanvasUtilTests {
    @Test
    void scanDoesNotDecodePixelsAndLazyReadsUseIndependentSnapshots() {
        WzImage image = image();
        AtomicInteger decoded = new AtomicInteger();
        AtomicInteger snapshots = new AtomicInteger();
        WzCanvasProperty canvas = new WzCanvasProperty("frame", image, image) {
            @Override
            public WzPngProperty snapshotPng() {
                assertTrue(javax.swing.SwingUtilities.isEventDispatchThread());
                snapshots.incrementAndGet();
                return new WzPngProperty("snapshot", image, image) {
                    @Override
                    public BufferedImage getImage(boolean saveInMem) {
                        assertFalse(javax.swing.SwingUtilities.isEventDispatchThread());
                        decoded.incrementAndGet();
                        return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                    }
                };
            }
        };
        canvas.initPngProperty("frame", canvas, image);
        image.addChild(canvas);
        List<CanvasUtilData> results = new ArrayList<>();
        CanvasUtil.search(results, List.of(image));
        assertEquals(1, results.size());
        assertEquals(0, decoded.get());
        assertNotNull(results.getFirst().getImage());
        assertEquals(1, decoded.get());
        assertEquals(1, snapshots.get());
    }

    @Test
    void cancellationStopsTraversalAndProgressReportsScannedNodes() {
        WzImage image = image();
        for (int i = 0; i < 20; i++) {
            WzCanvasProperty canvas = new WzCanvasProperty("frame" + i, image, image);
            canvas.initPngProperty("frame" + i, canvas, image);
            canvas.setPng(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), WzPngFormat.ARGB8888, 0);
            image.addChild(canvas);
        }
        List<CanvasUtilData> results = new ArrayList<>();
        List<CanvasUtil.ScanProgress> updates = new ArrayList<>();
        assertThrows(CancellationException.class, () -> CanvasUtil.search(results, List.of(image),
                updates::add, () -> results.size() >= 3));
        assertEquals(3, results.size());
        assertEquals(4, updates.size());
        assertTrue(updates.getLast().path().contains("frame2"));
    }

    @Test
    void unparsedStandaloneImageCanInitializeItsReaderDuringScan() {
        WzImage image = new WzImage("standalone.img", (orange.wz.provider.WzObject) null, (BinaryReader) null) {
            @Override
            public boolean parse() {
                setReader(new BinaryReader(new byte[0]));
                return true;
            }
        };
        WzCanvasProperty canvas = new WzCanvasProperty("frame", image, image);
        canvas.initPngProperty("frame", canvas, image);
        image.addChild(canvas);
        List<CanvasUtilData> results = new ArrayList<>();
        List<CanvasUtil.ScanProgress> updates = new ArrayList<>();
        CanvasUtil.search(results, List.of(image), updates::add, () -> false);
        assertEquals(1, results.size());
        assertEquals(1, updates.getLast().found());
    }

    private WzImage image() {
        return new WzImage("test.img", null, new BinaryReader(new byte[0]));
    }
}
