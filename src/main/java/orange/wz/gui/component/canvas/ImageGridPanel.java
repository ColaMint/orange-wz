package orange.wz.gui.component.canvas;

import lombok.extern.slf4j.Slf4j;
import orange.wz.gui.component.panel.EditPane;
import orange.wz.gui.utils.CanvasUtilData;
import orange.wz.provider.WzObject;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
public final class ImageGridPanel extends JScrollPane implements AutoCloseable {
    public static final int MIN_CELL_SIZE = 80;
    public static final int MAX_CELL_SIZE = 360;
    private static final int DEFAULT_CELL_SIZE = 180;
    private static final int GAP = 10;
    private static final int CACHE_LIMIT = 256;
    private static final long CACHE_PIXEL_LIMIT = 8L * 1024 * 1024; // 32 MiB of ARGB pixels
    private final JPanel panel = new JPanel(null);
    private final List<CanvasUtilData> data;
    private final DefaultMutableTreeNode node;
    private final EditPane editPane;
    private final Map<WzObject, DefaultMutableTreeNode> sourceNodes;
    private final Map<Integer, ImageCellPanel> cells = new LinkedHashMap<>();
    // Accessed only on the EDT; failures are cached as null to avoid retry loops.
    private final Map<Integer, BufferedImage> thumbnails = new LinkedHashMap<>(CACHE_LIMIT, .75f, true);
    private long cachedPixels;
    private SwingWorker<BufferedImage, Void> loader;
    private boolean closed;
    private Integer selectedIndex;
    private PreviewBackground previewBackground = PreviewBackground.CHECKERBOARD;
    private int cellSize = DEFAULT_CELL_SIZE;

    public ImageGridPanel(List<CanvasUtilData> data, DefaultMutableTreeNode node, EditPane editPane) {
        this(data, node, editPane, Map.of());
    }

    public ImageGridPanel(List<CanvasUtilData> data, DefaultMutableTreeNode node, EditPane editPane,
                          Map<WzObject, DefaultMutableTreeNode> sourceNodes) {
        this.sourceNodes = Map.copyOf(sourceNodes);
        this.data = data;
        this.node = node;
        this.editPane = editPane;
        panel.setBackground(Color.DARK_GRAY);
        setViewportView(panel);
        getVerticalScrollBar().setUnitIncrement(30);
        setVerticalScrollBarPolicy(VERTICAL_SCROLLBAR_ALWAYS);
        setHorizontalScrollBarPolicy(HORIZONTAL_SCROLLBAR_NEVER);
        Insets border = getInsets();
        Insets viewportBorder = getViewportBorder() == null ? new Insets(0, 0, 0, 0)
                : getViewportBorder().getBorderInsets(this);
        int initialWidth = 4 * DEFAULT_CELL_SIZE + 5 * GAP + border.left + border.right
                + viewportBorder.left + viewportBorder.right + getVerticalScrollBar().getPreferredSize().width;
        setPreferredSize(new Dimension(initialWidth, 400));
        getViewport().addChangeListener(e -> updateVisibleCells());
        getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) { updateVisibleCells(); }
        });
        SwingUtilities.invokeLater(this::updateVisibleCells);
    }

    private void updateVisibleCells() {
        if (closed) return;
        int width = Math.max(cellSize + GAP * 2, getViewport().getExtentSize().width);
        int columns = Math.max(1, (width - GAP) / (cellSize + GAP));
        int rows = (data.size() + columns - 1) / columns;
        Dimension size = new Dimension(width, rows * (cellSize + GAP) + GAP);
        if (!size.equals(panel.getPreferredSize())) {
            panel.setPreferredSize(size);
            panel.setSize(size);
            panel.revalidate();
        }
        Rectangle visible = getViewport().getViewRect();
        int firstRow = Math.max(0, visible.y / (cellSize + GAP) - 1);
        int lastRow = Math.min(rows, (visible.y + visible.height) / (cellSize + GAP) + 2);
        int first = Math.min(data.size(), firstRow * columns);
        int end = Math.min(data.size(), lastRow * columns);
        cells.entrySet().removeIf(entry -> {
            if (entry.getKey() >= first && entry.getKey() < end) return false;
            panel.remove(entry.getValue());
            return true;
        });
        for (int i = first; i < end; i++) {
            int index = i;
            ImageCellPanel cell = cells.computeIfAbsent(index, key -> {
                ImageCellPanel created = new ImageCellPanel(data.get(key), sourceNode(data.get(key)), editPane, this);
                created.setPreviewBackground(previewBackground);
                created.setSelectionAction(() -> select(index));
                panel.add(created);
                return created;
            });
            cell.setSelected(Integer.valueOf(i).equals(selectedIndex));
            cell.setBounds(GAP + (i % columns) * (cellSize + GAP),
                    GAP + (i / columns) * (cellSize + GAP), cellSize, cellSize);
            if (thumbnails.containsKey(i)) cell.setThumbnail(thumbnails.get(i));
        }
        panel.repaint();
        loadNextThumbnail();
    }

    private DefaultMutableTreeNode sourceNode(CanvasUtilData image) {
        for (WzObject source = image.getSource(); source != null; source = source.getParent()) {
            DefaultMutableTreeNode selected = sourceNodes.get(source);
            if (selected != null) return selected;
        }
        return node;
    }

    public PreviewBackground getPreviewBackground() { return previewBackground; }

    public void setPreviewBackground(PreviewBackground background) {
        previewBackground = background;
        cells.values().forEach(cell -> cell.setPreviewBackground(background));
    }

    public int getCellSize() { return cellSize; }

    public void setCellSize(int size) {
        int newSize = Math.max(MIN_CELL_SIZE, Math.min(MAX_CELL_SIZE, size));
        if (newSize == cellSize || closed) return;
        Rectangle visible = getViewport().getViewRect();
        int width = Math.max(cellSize + GAP * 2, getViewport().getExtentSize().width);
        int oldColumns = Math.max(1, (width - GAP) / (cellSize + GAP));
        int firstIndex = (visible.y / (cellSize + GAP)) * oldColumns;
        double rowOffset = (visible.y % (cellSize + GAP)) / (double) (cellSize + GAP);
        cellSize = newSize;
        updateVisibleCells();
        int columns = Math.max(1, (width - GAP) / (cellSize + GAP));
        int y = (int) ((firstIndex / columns + rowOffset) * (cellSize + GAP));
        y = Math.max(0, Math.min(y, panel.getHeight() - visible.height));
        getViewport().setViewPosition(new Point(0, y));
        updateVisibleCells();
    }

    private void select(int index) {
        String oldPath = selectedIndex == null ? null : data.get(selectedIndex).getPath();
        selectedIndex = index;
        cells.forEach((key, cell) -> cell.setSelected(key == index));
        firePropertyChange("selectedPath", oldPath, data.get(index).getPath());
    }

    private void loadNextThumbnail() {
        if (closed || loader != null) return;
        // Only one decode in flight; scrolling never queues work for offscreen images.
        Integer index = cells.keySet().stream().filter(key -> !cells.get(key).isThumbnailLoaded()).findFirst().orElse(null);
        if (index == null) return;
        loader = new SwingWorker<>() {
            @Override
            protected BufferedImage doInBackground() {
                BufferedImage image = data.get(index).getImage();
                if (image == null) throw new IllegalStateException("图片没有像素数据");
                double scale = Math.min(1.0, Math.min((MAX_CELL_SIZE - 4.0) / image.getWidth(), (MAX_CELL_SIZE - 4.0) / image.getHeight()));
                BufferedImage thumbnail = new BufferedImage(Math.max(1, (int) (image.getWidth() * scale)),
                        Math.max(1, (int) (image.getHeight() * scale)), BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = thumbnail.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(image, 0, 0, thumbnail.getWidth(), thumbnail.getHeight(), null);
                } finally {
                    graphics.dispose();
                }
                return thumbnail;
            }

            @Override
            protected void done() {
                loader = null;
                if (closed || isCancelled()) return;
                BufferedImage thumbnail = null;
                try { thumbnail = get(); }
                catch (Exception e) { log.warn("缩略图加载失败: {}", data.get(index).getPath(), e); }
                cacheThumbnail(index, thumbnail);
                ImageCellPanel cell = cells.get(index);
                if (cell != null) cell.setThumbnail(thumbnail);
                loadNextThumbnail();
            }
        };
        loader.execute();
    }

    private void cacheThumbnail(int index, BufferedImage image) {
        BufferedImage old = thumbnails.put(index, image);
        cachedPixels += pixels(image) - pixels(old);
        var entries = thumbnails.entrySet().iterator();
        while (entries.hasNext() && (thumbnails.size() > CACHE_LIMIT || cachedPixels > CACHE_PIXEL_LIMIT)) {
            cachedPixels -= pixels(entries.next().getValue());
            entries.remove();
        }
    }

    private static long pixels(BufferedImage image) {
        return image == null ? 0 : (long) image.getWidth() * image.getHeight();
    }

    @Override
    public void close() {
        closed = true;
        if (loader != null) loader.cancel(true);
        thumbnails.clear();
        cachedPixels = 0;
        cells.clear();
        panel.removeAll();
    }
}
