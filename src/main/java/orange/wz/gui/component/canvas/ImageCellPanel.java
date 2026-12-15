package orange.wz.gui.component.canvas;

import lombok.extern.slf4j.Slf4j;
import orange.wz.gui.MainFrame;
import orange.wz.gui.component.FileDialog;
import orange.wz.gui.component.panel.EditPane;
import orange.wz.gui.utils.CanvasUtilData;
import orange.wz.gui.utils.JMessageUtil;
import orange.wz.gui.utils.TreeNodeUtil;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

@Slf4j
public final class ImageCellPanel extends JPanel {


    private final ImageGridPanel imageGridPanel;
    private final CanvasUtilData data;
    private boolean isSelected;
    private BufferedImage thumbnail;
    private boolean loaded;
    private boolean enlargeImages = true;
    private PreviewBackground previewBackground = PreviewBackground.BLACK;
    private Runnable selectionAction = () -> {};


    public ImageCellPanel(CanvasUtilData data, DefaultMutableTreeNode node, EditPane editPane, ImageGridPanel imageGridPanel) {
        this.data = data;
        this.imageGridPanel = imageGridPanel;
        setPreferredSize(new Dimension(180, 180));
        setBackground(Color.BLACK);
        setBorder(BorderFactory.createLineBorder(Color.GRAY, 1));

        // Tooltip
        setToolTipText(buildTooltip());

        // --- 添加右键菜单 ---
        JPopupMenu cellMenu = new JPopupMenu();
        JMenuItem jumpBtn = new JMenuItem(MainFrame.i18n.get("test.temp0058"));
        JMenuItem saveBtn = new JMenuItem(MainFrame.i18n.get("test.temp0059"));

        cellMenu.add(jumpBtn);
        cellMenu.add(saveBtn);

        // 事件逻辑
        jumpBtn.addActionListener(e -> {
            String[] wzPaths = data.getPath().split("/");
            // 1. 把 nodePaths 去掉 root 并放入 paths
            List<String> paths = TreeNodeUtil.getNodePathWithoutRoot(node);

            // 2. 找到 nodePaths 和 wzPaths 的公共起始点
            int commonStart;
            boolean found = false;
            for (commonStart = 0; commonStart < paths.size(); commonStart++) {
                if (paths.get(commonStart).equals(wzPaths[0])) {
                    found = true;
                    break;
                }
            }

            if (!found) {
                JMessageUtil.error(MainFrame.i18n.get("test.temp0060"));
                return;
            }

            // 3. 把 wzPaths 多出的部分追加到 paths
            for (int i = 0; i < wzPaths.length; i++) {
                int pIndex = commonStart + i;
                if (pIndex < paths.size()) {
                    paths.set(pIndex, wzPaths[i]);
                } else {
                    paths.add(wzPaths[i]);
                }
            }

            editPane.focusNodeByPath(paths);
        });
        saveBtn.addActionListener(e -> {
            String[] p = data.getPath().split("/");
            String fileName = p[p.length - 1] + ".png";
            File preFile = new File(fileName);
            File file = FileDialog.chooseSaveFile(null, MainFrame.i18n.get("save") + " " + fileName, preFile, new String[]{"png"});
            if (file == null) return;

            saveBtn.setEnabled(false);
            new SwingWorker<Void, Void>() {
                @Override
                protected Void doInBackground() throws IOException {
                    BufferedImage image = data.getImage();
                    if (image == null) throw new IOException("图片没有像素数据");
                    if (!ImageIO.write(image, "PNG", file)) throw new IOException("PNG 编码失败");
                    return null;
                }

                @Override
                protected void done() {
                    saveBtn.setEnabled(true);
                    try { get(); }
                    catch (Exception ex) {
                        log.error("图片保存失败: {}", data.getPath(), ex);
                        JMessageUtil.error(MainFrame.i18n.get("sniffer.failed"));
                    }
                }
            }.execute();
        });

        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowPopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowPopup(e);
            }

            private void maybeShowPopup(MouseEvent e) {
                if (e.isPopupTrigger()) {  // Windows/Linux mouseReleased, Mac mousePressed
                    cellMenu.show(e.getComponent(), e.getX(), e.getY());
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                // 单击选中
                if (e.getClickCount() == 1) {
                    selectionAction.run();
                }
                // 双击放大
                else if (e.getClickCount() == 2) {
                    showPreview();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                if (!isSelected) {
                    setBorder(BorderFactory.createLineBorder(Color.ORANGE, 1));
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (!isSelected) {
                    setBorder(BorderFactory.createLineBorder(Color.GRAY, 1));
                }
            }
        });
    }

    public void setSelectionAction(Runnable action) { selectionAction = action; }

    public void setSelected(boolean selected) {
        isSelected = selected;
        setBorder(BorderFactory.createLineBorder(selected ? Color.CYAN : Color.GRAY, selected ? 2 : 1));
    }

    public void setPreviewBackground(PreviewBackground background) {
        previewBackground = background;
        repaint();
    }

    public void setEnlargeImages(boolean enlarge) {
        enlargeImages = enlarge;
        repaint();
    }

    public boolean isThumbnailLoaded() { return loaded; }

    public void setThumbnail(BufferedImage image) {
        thumbnail = image;
        loaded = true;
        repaint();
    }

    private String buildTooltip() {
        return "<html>"
                + data.getPath() + "<br>"
                + data.getWidth() + " × " + data.getHeight() + "<br>"
                + data.getFormat()
                + "</html>";
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        previewBackground.paint(g, getWidth(), getHeight());

        BufferedImage image = thumbnail;
        if (image == null) {
            g.setColor(previewBackground.textColor());
            g.drawString(MainFrame.i18n.get(loaded ? "sniffer.thumbnail_failed" : "sniffer.loading"), 15, 90);
            return;
        }

        // 抗锯齿
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING,
                RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);

        int panelW = getWidth();
        int panelH = getHeight();

        int imgW = Math.max(1, data.getWidth());
        int imgH = Math.max(1, data.getHeight());

        double fitScale = Math.min(
                Math.max(1, panelW - 4) / (double) imgW,
                Math.max(1, panelH - 4) / (double) imgH
        );

        double scale = enlargeImages ? fitScale : Math.min(1.0, fitScale);

        int drawW = Math.max(1, (int) (imgW * scale));
        int drawH = Math.max(1, (int) (imgH * scale));

        int x = (panelW - drawW) / 2;
        int y = (panelH - drawH) / 2;

        g2.drawImage(image, x, y, drawW, drawH, this);
        g2.dispose();
    }

    private void showPreview() {
        JDialog dialog = new JDialog(
                SwingUtilities.getWindowAncestor(this),
                MainFrame.i18n.get("test.temp0062", data.getPath()),
                Dialog.ModalityType.APPLICATION_MODAL
        );

        dialog.setSize(800, 600);
        dialog.setLocationRelativeTo(imageGridPanel);

        dialog.add(new JLabel(MainFrame.i18n.get("sniffer.loading"), SwingConstants.CENTER));
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        SwingWorker<BufferedImage, Void> worker = new SwingWorker<>() {
            @Override
            protected BufferedImage doInBackground() { return data.getImage(); }

            @Override
            protected void done() {
                if (!dialog.isDisplayable() || isCancelled()) return;
                try {
                    BufferedImage image = get();
                    if (image == null) throw new IllegalStateException("图片没有像素数据");
                    PreviewImagePanel preview = new PreviewImagePanel(image);
                    preview.setPreviewBackground(imageGridPanel.getPreviewBackground());
                    JComboBox<PreviewBackground> background = new JComboBox<>(PreviewBackground.values());
                    background.setSelectedItem(imageGridPanel.getPreviewBackground());
                    background.addActionListener(e -> preview.setPreviewBackground((PreviewBackground) background.getSelectedItem()));
                    JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT));
                    options.add(new JLabel(MainFrame.i18n.get("sniffer.background")));
                    options.add(background);
                    JPanel content = new JPanel(new BorderLayout());
                    content.add(options, BorderLayout.NORTH);
                    content.add(new JScrollPane(preview), BorderLayout.CENTER);
                    dialog.setContentPane(content);
                    dialog.revalidate();
                } catch (Exception e) {
                    log.warn("图片预览失败: {}", data.getPath(), e);
                    dialog.setContentPane(new JLabel(MainFrame.i18n.get("sniffer.thumbnail_failed"), SwingConstants.CENTER));
                    dialog.revalidate();
                }
            }
        };
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) { worker.cancel(true); }
        });
        worker.execute();
        dialog.setVisible(true);
    }
}
