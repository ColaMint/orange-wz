package orange.wz.gui.utils;

import lombok.Getter;
import orange.wz.provider.properties.WzCanvasProperty;
import orange.wz.provider.properties.WzPngFormat;
import orange.wz.provider.properties.WzPngProperty;

import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.util.concurrent.FutureTask;

@Getter
public final class CanvasUtilData {
    private final String path;
    private final int width;
    private final int height;
    private final WzPngFormat format;
    private final WzCanvasProperty source;

    public CanvasUtilData(WzCanvasProperty source) {
        this.source = source;
        path = source.getPath();
        width = source.getWidth();
        height = source.getHeight();
        format = source.getFormat();
    }

    /** Snapshot source bytes on the EDT, then decode without sharing the source reader or image cache. */
    public BufferedImage getImage() {
        WzPngProperty snapshot;
        if (SwingUtilities.isEventDispatchThread()) {
            snapshot = source.snapshotPng();
        } else {
            FutureTask<WzPngProperty> task = new FutureTask<>(source::snapshotPng);
            SwingUtilities.invokeLater(task);
            try {
                snapshot = task.get();
            } catch (InterruptedException e) {
                task.cancel(false);
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException();
            } catch (java.util.concurrent.ExecutionException e) {
                throw new IllegalStateException("无法读取图片: " + path, e.getCause());
            }
        }
        return snapshot.getImage(false);
    }
}
