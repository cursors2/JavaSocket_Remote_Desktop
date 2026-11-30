package syncdesktop.host;

import java.awt.AWTException;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 화면을 캡처해 JPEG로 압축한다. 캡처 스레드 하나에서만 사용한다.
 * Robot 캡처에는 마우스 커서가 찍히지 않으므로 직접 그려 넣는다.
 */
final class ScreenCapturer {

    private static final int[] CURSOR_X = {0, 0, 4, 7, 10, 7, 12};
    private static final int[] CURSOR_Y = {0, 16, 12, 19, 18, 11, 11};

    private final Robot robot;
    private final Rectangle bounds;
    private final int maxWidth;
    private final ImageWriter writer;
    private final ImageWriteParam param;

    ScreenCapturer(Rectangle bounds, int maxWidth, float quality) throws AWTException {
        this.robot = new Robot();
        this.bounds = new Rectangle(bounds);
        this.maxWidth = maxWidth;
        this.writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        this.param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
    }

    byte[] captureJpeg() throws IOException {
        BufferedImage shot = robot.createScreenCapture(bounds);
        drawCursor(shot);
        BufferedImage image = scaleToMaxWidth(shot);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256 * 1024);
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.setOutput(null);
        }
        return bytes.toByteArray();
    }

    void dispose() {
        writer.dispose();
    }

    private void drawCursor(BufferedImage shot) {
        PointerInfo pointer = MouseInfo.getPointerInfo();
        if (pointer == null) {
            return;
        }
        Point p = pointer.getLocation();
        if (!bounds.contains(p)) {
            return;
        }
        Polygon arrow = new Polygon(CURSOR_X, CURSOR_Y, CURSOR_X.length);
        arrow.translate(p.x - bounds.x, p.y - bounds.y);

        Graphics2D g = shot.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fill(arrow);
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(1f));
            g.draw(arrow);
        } finally {
            g.dispose();
        }
    }

    private BufferedImage scaleToMaxWidth(BufferedImage source) {
        if (source.getWidth() <= maxWidth) {
            return source;
        }
        int height = Math.max(1, Math.round(source.getHeight() * (maxWidth / (float) source.getWidth())));
        BufferedImage scaled = new BufferedImage(maxWidth, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, maxWidth, height, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }
}
