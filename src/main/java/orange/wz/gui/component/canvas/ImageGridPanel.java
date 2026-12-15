package orange.wz.gui.component.canvas;

import lombok.extern.slf4j.Slf4j;
import orange.wz.gui.component.panel.EditPane;
import orange.wz.gui.utils.CanvasUtilData;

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
    private static final int CELL_SIZE = 180;
    private static final int GAP = 10;
    private static final int CACHE_LIMIT = 256;
    private final JPanel panel = new JPanel(null);
    private final List<CanvasUtilData> data;
    private final DefaultMutableTreeNode node;
    private final EditPane editPane;
    private final Map<Integer, ImageCellPanel> cells = new LinkedHashMap<>();
    // Accessed only on the EDT; failures are cached as null to avoid retry loops.
    private final Map<Integer, BufferedImage> thumbnails = new LinkedHashMap<>(CACHE_LIMIT, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, BufferedImage> entry) {
            return size() > CACHE_LIMIT;
        }
    };
    private SwingWorker<BufferedImage, Void> loader;
    private boolean closed;
    private Integer selectedIndex;
    private PreviewBackground previewBackground = PreviewBackground.BLACK;
    private boolean enlargeImages = true;

    public ImageGridPanel(List<CanvasUtilData> data, DefaultMutableTreeNode node, EditPane editPane) {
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
        int initialWidth = 4 * CELL_SIZE + 5 * GAP + border.left + border.right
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
        int width = Math.max(CELL_SIZE + GAP * 2, getViewport().getExtentSize().width);
        int columns = Math.max(1, (width - GAP) / (CELL_SIZE + GAP));
        int rows = (data.size() + columns - 1) / columns;
        Dimension size = new Dimension(width, rows * (CELL_SIZE + GAP) + GAP);
        if (!size.equals(panel.getPreferredSize())) {
            panel.setPreferredSize(size);
            panel.setSize(size);
            panel.revalidate();
        }
        Rectangle visible = getViewport().getViewRect();
        int firstRow = Math.max(0, visible.y / (CELL_SIZE + GAP) - 1);
        int lastRow = Math.min(rows, (visible.y + visible.height) / (CELL_SIZE + GAP) + 2);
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
                ImageCellPanel created = new ImageCellPanel(data.get(key), node, editPane, this);
                created.setPreviewBackground(previewBackground);
                created.setEnlargeImages(enlargeImages);
                created.setSelectionAction(() -> select(index));
                panel.add(created);
                return created;
            });
            cell.setSelected(Integer.valueOf(i).equals(selectedIndex));
            cell.setBounds(GAP + (i % columns) * (CELL_SIZE + GAP),
                    GAP + (i / columns) * (CELL_SIZE + GAP), CELL_SIZE, CELL_SIZE);
            if (thumbnails.containsKey(i)) cell.setThumbnail(thumbnails.get(i));
        }
        panel.repaint();
        loadNextThumbnail();
    }

    public PreviewBackground getPreviewBackground() { return previewBackground; }

    public void setPreviewBackground(PreviewBackground background) {
        previewBackground = background;
        cells.values().forEach(cell -> cell.setPreviewBackground(background));
    }

    public void setEnlargeImages(boolean enlarge) {
        enlargeImages = enlarge;
        cells.values().forEach(cell -> cell.setEnlargeImages(enlarge));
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
                double scale = Math.min(1.0, Math.min(176.0 / image.getWidth(), 176.0 / image.getHeight()));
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
                thumbnails.put(index, thumbnail);
                ImageCellPanel cell = cells.get(index);
                if (cell != null) cell.setThumbnail(thumbnail);
                loadNextThumbnail();
            }
        };
        loader.execute();
    }

    @Override
    public void close() {
        closed = true;
        if (loader != null) loader.cancel(true);
        thumbnails.clear();
        cells.clear();
        panel.removeAll();
    }
}
