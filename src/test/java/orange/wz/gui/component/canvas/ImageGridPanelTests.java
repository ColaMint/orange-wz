package orange.wz.gui.component.canvas;

import orange.wz.I18nUtil;
import orange.wz.manager.ServerManager;
import orange.wz.gui.utils.CanvasUtilData;
import orange.wz.provider.WzImage;
import orange.wz.provider.properties.WzCanvasProperty;
import orange.wz.provider.properties.WzPngProperty;
import orange.wz.provider.tools.BinaryReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ImageGridPanelTests {
    @BeforeAll
    static void initializeMessagesWithoutLaunchingMainWindow() {
        I18nUtil messages = new I18nUtil();
        messages.init();
        GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean(I18nUtil.class, () -> messages);
        context.refresh();
        new ServerManager().setApplicationContext(context);
    }

    @Test
    void multipleThumbnailsDecodeConcurrentlyWithoutBlockingTheEdt() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        WzImage image = new WzImage("test.img", null, new BinaryReader(new byte[0]));
        WzCanvasProperty canvas = new WzCanvasProperty("frame", image, image) {
            @Override
            public WzPngProperty snapshotPng() {
                assertTrue(SwingUtilities.isEventDispatchThread());
                return new WzPngProperty("snapshot", image, image) {
                    @Override
                    public BufferedImage getImage(boolean saveInMem) {
                        assertFalse(SwingUtilities.isEventDispatchThread());
                        started.countDown();
                        try { release.await(); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                    }
                };
            }
        };
        canvas.initPngProperty("frame", canvas, image);
        AtomicReference<ImageGridPanel> grid = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                ImageGridPanel panel = new ImageGridPanel(Collections.nCopies(100, new CanvasUtilData(canvas)), null, null);
                panel.setCellSize(80);
                panel.setSize(810, 600);
                panel.doLayout();
                panel.getViewport().doLayout();
                grid.set(panel);
            });
            assertTrue(started.await(5, TimeUnit.SECONDS), "A blocked image must not stall every other thumbnail");
            SwingUtilities.invokeAndWait(() -> assertTrue(grid.get().getViewport().getView().isVisible()));
        } finally {
            release.countDown();
            SwingUtilities.invokeAndWait(() -> { if (grid.get() != null) grid.get().close(); });
        }
    }

    @Test
    void hundredThousandResultsOnlyCreateViewportCellsAndDecodeOffEdt() throws Exception {
        CountDownLatch decoding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        WzImage image = new WzImage("test.img", null, new BinaryReader(new byte[0]));
        WzCanvasProperty canvas = new WzCanvasProperty("frame", image, image) {
            @Override
            public WzPngProperty snapshotPng() {
                return new WzPngProperty("snapshot", image, image) {
                    @Override
                    public BufferedImage getImage(boolean saveInMem) {
                        assertFalse(SwingUtilities.isEventDispatchThread());
                        decoding.countDown();
                        try { release.await(); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                    }
                };
            }
        };
        canvas.initPngProperty("frame", canvas, image);
        AtomicReference<ImageGridPanel> grid = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                ImageGridPanel panel = new ImageGridPanel(Collections.nCopies(100_000, new CanvasUtilData(canvas)), null, null);
                panel.setSize(810, 600);
                panel.doLayout();
                panel.getViewport().doLayout();
                grid.set(panel);
            });
            assertTrue(decoding.await(5, TimeUnit.SECONDS));
            // This EDT round trip completes while decoding is blocked in the background.
            SwingUtilities.invokeAndWait(() -> {
                JPanel view = (JPanel) grid.get().getViewport().getView();
                assertTrue(view.getComponentCount() > 0);
                assertTrue(view.getComponentCount() < 50, "Must not allocate one component per result");
                grid.get().getViewport().setViewPosition(new Point(0, view.getHeight() - 600));
                assertTrue(view.getComponentCount() < 50);
                assertTrue(view.getComponent(0).getY() > 1_000_000, "Must render the distant rows after scrolling");
                grid.get().setCellSize(360);
                assertTrue(view.getComponentCount() > 0 && view.getComponentCount() < 20);
                for (Component cell : view.getComponents()) assertEquals(new Dimension(360, 360), cell.getSize());
                grid.get().setCellSize(80);
                assertTrue(view.getComponentCount() > 0 && view.getComponentCount() < 150);
                for (Component cell : view.getComponents()) assertEquals(new Dimension(80, 80), cell.getSize());
                assertTrue(grid.get().getViewport().getViewPosition().y > 0, "Changing size must preserve the browsing position");
            });
        } finally {
            release.countDown();
            SwingUtilities.invokeAndWait(() -> { if (grid.get() != null) grid.get().close(); });
        }
    }
}
