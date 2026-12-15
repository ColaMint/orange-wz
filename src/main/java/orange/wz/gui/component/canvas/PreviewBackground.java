package orange.wz.gui.component.canvas;

import orange.wz.gui.MainFrame;

import java.awt.*;
import java.awt.image.BufferedImage;

public enum PreviewBackground {
    WHITE("sniffer.background_white", Color.WHITE),
    BLACK("sniffer.background_black", Color.BLACK),
    CHECKERBOARD("sniffer.background_checkerboard", createCheckerboard());

    private final String label;
    private final Paint paint;

    PreviewBackground(String label, Paint paint) {
        this.label = label;
        this.paint = paint;
    }

    public void paint(Graphics graphics, int width, int height) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setPaint(paint);
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
    }

    public Color textColor() {
        return this == BLACK ? Color.LIGHT_GRAY : Color.DARK_GRAY;
    }

    @Override
    public String toString() {
        return MainFrame.i18n.get(label);
    }

    private static TexturePaint createCheckerboard() {
        BufferedImage tile = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = tile.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 16, 16);
            g.setColor(new Color(204, 204, 204));
            g.fillRect(0, 0, 8, 8);
            g.fillRect(8, 8, 8, 8);
        } finally {
            g.dispose();
        }
        return new TexturePaint(tile, new Rectangle(0, 0, 16, 16));
    }
}
