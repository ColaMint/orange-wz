package orange.wz.gui.utils;

import lombok.extern.slf4j.Slf4j;
import orange.wz.gui.MainFrame;
import orange.wz.provider.WzFolder;
import orange.wz.provider.WzDirectory;
import orange.wz.provider.WzImage;
import orange.wz.provider.WzImageProperty;
import orange.wz.provider.WzObject;
import orange.wz.provider.properties.WzCanvasProperty;
import orange.wz.provider.properties.WzPngFormat;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Slf4j
public final class CanvasUtil {
    public record ScanProgress(long visited, int found, String path) {}

    public static void search(List<CanvasUtilData> result, List<? extends WzObject> objects) {
        search(result, objects, progress -> {}, () -> false);
    }

    public static void search(List<CanvasUtilData> result, List<? extends WzObject> objects,
                              Consumer<ScanProgress> progress, BooleanSupplier cancelled) {
        long[] visited = new long[1];
        search(result, objects, progress, cancelled, visited);
        progress.accept(new ScanProgress(visited[0], result.size(), ""));
    }

    private static void search(List<CanvasUtilData> result, List<? extends WzObject> objects,
                               Consumer<ScanProgress> progress, BooleanSupplier cancelled, long[] visited) {
        for (WzObject object : objects) {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new CancellationException();
            progress.accept(new ScanProgress(++visited[0], result.size(), object.getPath()));
            try {
                if (object instanceof WzCanvasProperty canvas) {
                    result.add(new CanvasUtilData(canvas));
                } else if (object instanceof WzImageProperty prop && prop.isListProperty()) {
                    search(result, prop.getChildren(), progress, cancelled, visited);
                } else if (object instanceof WzFolder folder) {
                    search(result, folder.getChildren(), progress, cancelled, visited);
                } else if (object instanceof WzDirectory directory) {
                    if (directory.isWzFile() && !directory.getWzFile().parse()) {
                        throw new IllegalStateException(directory.getWzFile().getStatus().getMessage());
                    }
                    search(result, directory.getChildren(), progress, cancelled, visited);
                } else if (object instanceof WzImage image) {
                    synchronized (image.getReader() == null ? image : image.getReader()) {
                        if (!image.parse()) throw new IllegalStateException(image.getStatus().getMessage());
                        search(result, image.getChildren(), progress, cancelled, visited);
                    }
                }
            } catch (CancellationException e) {
                throw e;
            } catch (RuntimeException e) {
                log.warn("图片嗅探跳过无法读取的节点: {}", object.getPath(), e);
            }
        }
    }

    public static void changeFormat(List<WzImageProperty> properties, WzPngFormat format) {
        for (WzImageProperty prop : properties) {
            if (prop instanceof WzCanvasProperty canvas) {
                if (canvas.getFormat() == format) continue;
                canvas.setPng(canvas.getPngImage(false), format, 0);
                MainFrame.getInstance().setStatusText(MainFrame.i18n.get("status.success", canvas.getPath()));
            } else if (prop.isListProperty()) {
                changeFormat(prop.getChildren(), format);
            }
        }
    }

    public static void scaleImage(List<WzImageProperty> properties, String nodeName, double scale) {
        for (WzImageProperty prop : properties) {
            if (prop instanceof WzCanvasProperty canvas) {
                if (nodeName.isEmpty() || prop.getName().equals(nodeName)) {
                    canvas.scale(scale);
                    MainFrame.getInstance().setStatusText(MainFrame.i18n.get("status.success", canvas.getPath()));
                }
            } else if (prop.isListProperty()) {
                scaleImage(prop.getChildren(), nodeName, scale);
            }
        }
    }
}
