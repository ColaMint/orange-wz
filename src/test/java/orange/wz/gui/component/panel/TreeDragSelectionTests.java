package orange.wz.gui.component.panel;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TreeDragSelectionTests {
    @Test
    void draggingSelectsRangeAndReversingShrinksIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JTree tree = tree();
            TreeDragSelection drag = new TreeDragSelection(tree);
            press(drag, tree, 1, 0);
            move(drag, tree, 4);
            assertEquals(4, tree.getSelectionCount());
            assertEquals(1, Arrays.stream(tree.getSelectionRows()).min().orElseThrow());
            move(drag, tree, 2);
            assertEquals(2, tree.getSelectionCount());
            drag.mouseReleased(event(tree, MouseEvent.MOUSE_RELEASED, 2, 0));
            move(drag, tree, 4);
            assertEquals(2, tree.getSelectionCount());
        });
    }

    @Test
    void expandedChildrenAreSkippedWithoutCrossRegionWarnings() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JTree tree = tree();
            DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
            DefaultMutableTreeNode folder = (DefaultMutableTreeNode) root.getChildAt(2);
            folder.add(new DefaultMutableTreeNode("child.img"));
            ((javax.swing.tree.DefaultTreeModel) tree.getModel()).reload(folder);
            tree.expandPath(new TreePath(folder.getPath()));
            AtomicInteger rejected = new AtomicInteger();
            ((SameLevelTreeSelectionModel) tree.getSelectionModel()).onReject(rejected::incrementAndGet);
            TreeDragSelection drag = new TreeDragSelection(tree);
            press(drag, tree, 1, 0);
            move(drag, tree, 5);
            assertEquals(4, tree.getSelectionCount());
            for (TreePath path : tree.getSelectionPaths()) assertEquals(new TreePath(root), path.getParentPath());
            assertEquals(0, rejected.get());
            drag.mouseReleased(event(tree, MouseEvent.MOUSE_RELEASED, 5, 0));
        });
    }

    @Test
    void modifiedDragPreservesExistingSiblingSelectionAndClickAloneDoesNotChangeIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JTree tree = tree();
            tree.setSelectionRow(0);
            TreeDragSelection drag = new TreeDragSelection(tree);
            press(drag, tree, 2, InputEvent.CTRL_DOWN_MASK);
            assertEquals(1, tree.getSelectionCount());
            move(drag, tree, 4);
            assertEquals(4, tree.getSelectionCount());
            assertTrue(tree.isRowSelected(0));
            assertFalse(tree.isRowSelected(1));
            drag.mouseReleased(event(tree, MouseEvent.MOUSE_RELEASED, 4, 0));
        });
    }

    @Test
    void holdingPointerAtViewportEdgeScrollsAndExtendsSelection() throws Exception {
        AtomicReference<JTree> treeRef = new AtomicReference<>();
        AtomicReference<TreeDragSelection> dragRef = new AtomicReference<>();
        CountDownLatch extended = new CountDownLatch(1);
        try {
            SwingUtilities.invokeAndWait(() -> {
                JTree tree = tree();
                DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
                for (int i = 10; i < 100; i++) root.add(new DefaultMutableTreeNode(i + ".img"));
                ((javax.swing.tree.DefaultTreeModel) tree.getModel()).reload();
                tree.expandPath(new TreePath(root));
                JScrollPane scroll = new JScrollPane(tree);
                scroll.setSize(300, 140);
                scroll.doLayout();
                scroll.getViewport().doLayout();
                TreeDragSelection drag = new TreeDragSelection(tree);
                treeRef.set(tree);
                dragRef.set(drag);
                tree.addTreeSelectionListener(e -> {
                    if (tree.isRowSelected(12)) extended.countDown();
                });
                press(drag, tree, 0, 0);
                int bottom = tree.getVisibleRect().height - 2;
                drag.mouseDragged(new MouseEvent(tree, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(),
                        InputEvent.BUTTON1_DOWN_MASK, 50, bottom, 1, false, MouseEvent.NOBUTTON));
            });
            assertTrue(extended.await(5, TimeUnit.SECONDS), "Selection must extend while the pointer stays still");
            SwingUtilities.invokeAndWait(() -> {
                assertTrue(treeRef.get().getVisibleRect().y > 0);
                assertTrue(treeRef.get().isRowSelected(0));
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (dragRef.get() != null) dragRef.get().mouseReleased(event(treeRef.get(), MouseEvent.MOUSE_RELEASED, 0, 0));
            });
        }
    }

    private JTree tree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
        for (int i = 0; i < 10; i++) root.add(new DefaultMutableTreeNode(i + ".img"));
        JTree tree = new JTree(root);
        tree.setRootVisible(false);
        tree.setRowHeight(20);
        SameLevelTreeSelectionModel selection = new SameLevelTreeSelectionModel();
        selection.setSelectionMode(TreeSelectionModel.DISCONTIGUOUS_TREE_SELECTION);
        tree.setSelectionModel(selection);
        tree.setSize(300, 300);
        return tree;
    }

    private void press(TreeDragSelection drag, JTree tree, int row, int modifiers) {
        drag.mousePressed(event(tree, MouseEvent.MOUSE_PRESSED, row, modifiers));
    }

    private void move(TreeDragSelection drag, JTree tree, int row) {
        drag.mouseDragged(event(tree, MouseEvent.MOUSE_DRAGGED, row, InputEvent.BUTTON1_DOWN_MASK));
    }

    private MouseEvent event(JTree tree, int id, int row, int modifiers) {
        Rectangle bounds = tree.getRowBounds(row);
        return new MouseEvent(tree, id, System.currentTimeMillis(), modifiers, bounds.x + 5, bounds.y + 10,
                1, false, id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1);
    }
}
