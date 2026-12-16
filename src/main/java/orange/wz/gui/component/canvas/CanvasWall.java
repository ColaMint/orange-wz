package orange.wz.gui.component.canvas;

import lombok.extern.slf4j.Slf4j;
import orange.wz.gui.MainFrame;
import orange.wz.gui.component.FileDialog;
import orange.wz.gui.component.panel.EditPane;
import orange.wz.gui.utils.CanvasUtilData;
import orange.wz.gui.utils.JMessageUtil;
import orange.wz.provider.WzObject;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
public final class CanvasWall extends JFrame {
    private SwingWorker<Integer, Void> exportWorker;

    public CanvasWall(List<CanvasUtilData> data, String title, DefaultMutableTreeNode node, EditPane editPane,
                      Map<WzObject, DefaultMutableTreeNode> sourceNodes) {
        super(MainFrame.i18n.get("canvas_wall") + " " + title);
        setIconImage(MainFrame.getInstance().getIconImage()); // 继承主窗口 icon
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setExtendedState(JFrame.MAXIMIZED_BOTH); // 最大化
        setExtendedState(JFrame.NORMAL); // 默认不是最大化

        // esc 关闭
        KeyStroke esc = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(esc, "ESC_CLOSE");
        getRootPane().getActionMap().put("ESC_CLOSE", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });


        // 顶层容器
        JPanel mainPanel = new JPanel(new BorderLayout());
        setContentPane(mainPanel);

        // --- 1. 底部操作和路径面板 ---
        JPanel bottomPanel = new JPanel(new BorderLayout(0, 6));
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(0, 10, 10, 10));
        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        JButton saveAllBtn = new JButton(MainFrame.i18n.get("canvas_wall.save_all"));
        topPanel.add(saveAllBtn);
        bottomPanel.add(topPanel, BorderLayout.NORTH);
        JTextField selectedPath = new JTextField();
        selectedPath.setEditable(false);
        selectedPath.setToolTipText(MainFrame.i18n.get("sniffer.path_hint"));
        JPanel pathPanel = new JPanel(new BorderLayout(8, 0));
        pathPanel.add(new JLabel(MainFrame.i18n.get("sniffer.path")), BorderLayout.WEST);
        pathPanel.add(selectedPath, BorderLayout.CENTER);
        bottomPanel.add(pathPanel, BorderLayout.CENTER);
        mainPanel.add(bottomPanel, BorderLayout.SOUTH);

        JProgressBar exportProgress = new JProgressBar(0, data.size());
        exportProgress.setStringPainted(true);
        exportProgress.setVisible(false);
        JButton cancelExport = new JButton(MainFrame.i18n.get("sniffer.cancel"));
        cancelExport.setVisible(false);
        topPanel.add(exportProgress);
        topPanel.add(cancelExport);
        JLabel count = new JLabel(MainFrame.i18n.get("sniffer.count", data.size()));
        topPanel.add(count);

        saveAllBtn.addActionListener(e -> {
            File folder = FileDialog.chooseOpenFolder(MainFrame.i18n.get("canvas_wall.save_path"));
            if (folder == null) return;
            saveAllBtn.setEnabled(false);
            exportProgress.setValue(0);
            exportProgress.setVisible(true);
            cancelExport.setVisible(true);
            exportWorker = new SwingWorker<>() {
                @Override
                protected Integer doInBackground() {
                    int failed = 0;
                    int completed = 0;
                    for (CanvasUtilData image : data) {
                        if (isCancelled()) break;
                        try {
                            java.awt.image.BufferedImage pixels = image.getImage();
                            if (pixels == null) throw new IOException("图片没有像素数据");
                            if (isCancelled()) break;
                            java.nio.file.Path file = folder.toPath().resolve(image.getPath() + ".png");
                            java.nio.file.Files.createDirectories(file.getParent());
                            if (!ImageIO.write(pixels, "PNG", file.toFile())) throw new IOException("PNG 编码失败");
                        } catch (Exception ex) {
                            failed++;
                            log.warn("图片导出失败: {}", image.getPath(), ex);
                        }
                        completed++;
                        // SwingWorker 合并进度事件，避免每张图片都阻塞 EDT。
                        setProgress((int) (completed * 100L / data.size()));
                    }
                    return failed;
                }

                @Override
                protected void done() {
                    exportProgress.setVisible(false);
                    cancelExport.setVisible(false);
                    saveAllBtn.setEnabled(true);
                    if (!isDisplayable() || isCancelled()) return;
                    try {
                        int failed = get();
                        exportProgress.setValue(data.size());
                        if (failed == 0) JMessageUtil.info(MainFrame.i18n.get("canvas_wall.saved"));
                        else JMessageUtil.warn(MainFrame.i18n.get("sniffer.export_failed", failed));
                    } catch (Exception ex) {
                        log.error("图片导出失败", ex);
                        JMessageUtil.error(MainFrame.i18n.get("sniffer.failed"));
                    }
                }
            };
            exportWorker.addPropertyChangeListener(event -> {
                if ("progress".equals(event.getPropertyName())) {
                    exportProgress.setValue((int) ((Integer) event.getNewValue() * data.size() / 100L));
                }
            });
            exportWorker.execute();
        });
        cancelExport.addActionListener(e -> {
            if (exportWorker != null) exportWorker.cancel(true);
        });

        // --- 2. 图片网格面板 ---
        ImageGridPanel gridPanel = new ImageGridPanel(data, node, editPane, sourceNodes);
        gridPanel.addPropertyChangeListener("selectedPath", event -> {
            String path = (String) event.getNewValue();
            selectedPath.setText(path);
            selectedPath.setCaretPosition(0);
            selectedPath.setToolTipText(path);
        });
        JComboBox<PreviewBackground> background = new JComboBox<>(PreviewBackground.values());
        background.setSelectedItem(gridPanel.getPreviewBackground());
        background.addActionListener(e -> gridPanel.setPreviewBackground((PreviewBackground) background.getSelectedItem()));
        topPanel.add(new JLabel(MainFrame.i18n.get("sniffer.background")));
        topPanel.add(background);
        JSlider cellSize = new JSlider(ImageGridPanel.MIN_CELL_SIZE, ImageGridPanel.MAX_CELL_SIZE, gridPanel.getCellSize());
        cellSize.setPreferredSize(new Dimension(140, cellSize.getPreferredSize().height));
        JLabel cellSizeLabel = new JLabel(MainFrame.i18n.get("sniffer.cell_size"));
        cellSizeLabel.setLabelFor(cellSize);
        JLabel cellSizeValue = new JLabel(gridPanel.getCellSize() + " px", SwingConstants.LEFT);
        cellSizeValue.setPreferredSize(new Dimension(48, cellSizeValue.getPreferredSize().height));
        cellSize.addChangeListener(e -> {
            gridPanel.setCellSize(cellSize.getValue());
            cellSizeValue.setText(cellSize.getValue() + " px");
        });
        JPanel sizeControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        sizeControls.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
        sizeControls.add(cellSizeLabel);
        sizeControls.add(cellSize);
        sizeControls.add(cellSizeValue);
        topPanel.add(sizeControls, 0);
        mainPanel.add(gridPanel, BorderLayout.CENTER);
        pack();
        // 使用实际窗口装饰和滚动条宽度，使初始视口恰好容纳四列。
        setSize(getWidth() - gridPanel.getWidth() + gridPanel.getPreferredSize().width, 600);
        setLocationRelativeTo(null);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                gridPanel.close();
                if (exportWorker != null) exportWorker.cancel(true);
            }
        });
    }
}
