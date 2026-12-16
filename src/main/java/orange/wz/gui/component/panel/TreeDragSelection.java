package orange.wz.gui.component.panel;

import javax.swing.*;
import javax.swing.event.MouseInputAdapter;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Objects;

/** Select sibling rows by dragging, with scrolling at the viewport edges. */
public final class TreeDragSelection extends MouseInputAdapter {
    private final JTree tree;
    private final Timer scrollTimer;
    private TreePath anchor;
    private Point pressedAt;
    private Point viewportPointer;
    private TreePath[] initialSelection;
    private boolean additive;
    private boolean dragging;

    public TreeDragSelection(JTree tree) {
        this.tree = tree;
        tree.setAutoscrolls(false);
        tree.addMouseListener(this);
        tree.addMouseMotionListener(this);
        scrollTimer = new Timer(75, e -> scrollAtEdge());
        tree.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !tree.isShowing()) stop();
        });
    }

    @Override
    public void mousePressed(MouseEvent e) {
        stop();
        if (!SwingUtilities.isLeftMouseButton(e) || e.isPopupTrigger() || e.getClickCount() != 1) return;
        TreePath path = tree.getClosestPathForLocation(e.getX(), e.getY());
        Rectangle bounds = path == null ? null : tree.getPathBounds(path);
        if (bounds == null || e.getY() < bounds.y || e.getY() >= bounds.y + bounds.height) return;
        anchor = path;
        pressedAt = e.getPoint();
        additive = e.isControlDown() || e.isMetaDown() || e.isShiftDown();
        TreePath[] selected = tree.getSelectionPaths();
        initialSelection = selected == null ? new TreePath[0] : selected;
    }

    @Override
    public void mouseDragged(MouseEvent e) {
        if (anchor == null || (e.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) == 0) return;
        if (!dragging && pressedAt.distance(e.getPoint()) < 5) return;
        dragging = true;
        JViewport viewport = viewport();
        if (viewport != null) viewportPointer = SwingUtilities.convertPoint(tree, e.getPoint(), viewport);
        selectTo(e.getY());
        if (!scrollTimer.isRunning()) scrollTimer.start();
    }

    @Override
    public void mouseReleased(MouseEvent e) { stop(); }

    private void selectTo(int y) {
        int anchorRow = tree.getRowForPath(anchor);
        int targetRow = tree.getClosestRowForLocation(0, y);
        if (anchorRow < 0 || targetRow < 0) return;
        TreePath parent = anchor.getParentPath();
        Set<TreePath> selected = new LinkedHashSet<>();
        if (additive) {
            Arrays.stream(initialSelection).filter(path -> Objects.equals(parent, path.getParentPath()))
                    .forEach(selected::add);
        }
        for (int row = Math.min(anchorRow, targetRow); row <= Math.max(anchorRow, targetRow); row++) {
            TreePath path = tree.getPathForRow(row);
            if (path != null && Objects.equals(parent, path.getParentPath())) selected.add(path);
        }
        TreePath[] paths = selected.toArray(TreePath[]::new);
        if (!Arrays.equals(tree.getSelectionPaths(), paths)) tree.setSelectionPaths(paths);
        tree.setAnchorSelectionPath(anchor);
    }

    private void scrollAtEdge() {
        JViewport viewport = viewport();
        if (!dragging || viewport == null || viewportPointer == null) return;
        Rectangle visible = tree.getVisibleRect();
        if (visible.isEmpty()) return;
        int margin = Math.min(24, visible.height / 3);
        int direction = viewportPointer.y < margin ? -1
                : viewportPointer.y >= visible.height - margin ? 1 : 0;
        if (direction == 0) return;
        Rectangle row = tree.getPathBounds(anchor);
        int step = row == null ? 20 : Math.max(1, row.height);
        int maxY = Math.max(0, tree.getHeight() - visible.height);
        int y = Math.max(0, Math.min(maxY, visible.y + direction * step));
        tree.scrollRectToVisible(new Rectangle(visible.x, y, visible.width, visible.height));
        Rectangle current = tree.getVisibleRect();
        selectTo(current.y + Math.max(0, Math.min(current.height - 1, viewportPointer.y)));
    }

    private JViewport viewport() {
        return (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, tree);
    }

    private void stop() {
        scrollTimer.stop();
        anchor = null;
        pressedAt = null;
        viewportPointer = null;
        initialSelection = null;
        dragging = false;
    }
}
