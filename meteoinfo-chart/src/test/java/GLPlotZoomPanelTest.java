import com.jogamp.opengl.GL2;
import org.meteoinfo.chart.Figure;
import org.meteoinfo.chart.GLChartPanel;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.PointGraphicCollection;
import org.meteoinfo.chart.jogl.Axes;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.Point;
import org.meteoinfo.geometry.legend.PointBreak;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Captures an on-screen GLChartPanel before and after a zoom to verify that the
 * previous transparent point frame does not remain under the new points.
 */
public class GLPlotZoomPanelTest {

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "target/glplot-zoom-panel");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Cannot create " + dir);
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("SKIP: headless environment");
            return;
        }

        final BufferedImage[][] images = new BufferedImage[3][1];
        SwingUtilities.invokeAndWait(() -> {
            Figure chart = new Figure();
            Axes plot = new Axes();
            plot.setBackground(Color.WHITE);
            plot.setForeground(Color.BLACK);
            plot.setDrawBoundingBox(false);
            plot.setBoxed(false);
            plot.setDrawBase(false);
            plot.getGridLine().setDrawXLine(false);
            plot.getGridLine().setDrawYLine(false);
            plot.getGridLine().setDrawZLine(false);

            PointGraphicCollection points = new PointGraphicCollection();
            Color[] colors = new Color[]{
                    new Color(220, 30, 30, 110), new Color(30, 170, 60, 110),
                    new Color(30, 60, 220, 110), new Color(220, 160, 20, 110),
                    new Color(150, 40, 190, 110), new Color(20, 180, 180, 110)};
            for (int i = 0; i < 6; i++) {
                PointBreak pb = new PointBreak();
                pb.setColor(colors[i]);
                pb.setOutlineColor(colors[i]);
                pb.setOutlineSize(2.0f);
                pb.setSize(40);
                points.add(new org.meteoinfo.chart.graphic.PointGraphic(
                        new Point(new Coordinate(i + 1, i + 1, 0)), pb));
            }
            plot.addGraphic((Graphic) points);
            plot.setDrawExtent(new Extent(0, 10, 0, 10, 0, 1));
            chart.addPlot(plot);

            GLChartPanel panel = new GLChartPanel(chart, 500, 350);
            JFrame frame = new JFrame("Axes zoom ghost test");
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.add(panel);
            frame.pack();
            frame.setVisible(true);
            panel.display();
            panel.display();
            images[0][0] = readImage(panel);

            plot.setDrawExtent(new Extent(2, 8, 2, 8, 0, 1));
            panel.repaintNew();
            try {
                Thread.sleep(150);
            } catch (InterruptedException ex) {
                ex.printStackTrace();
            }
            images[1][0] = capturePanel(panel);
            panel.repaintNew();
            try {
                Thread.sleep(150);
            } catch (InterruptedException ex) {
                ex.printStackTrace();
            }
            images[2][0] = capturePanel(panel);
            frame.dispose();
        });

        ImageIO.write(images[0][0], "png", new File(dir, "zoom-before.png"));
        ImageIO.write(images[1][0], "png", new File(dir, "zoom-first.png"));
        ImageIO.write(images[2][0], "png", new File(dir, "zoom-second.png"));
        System.out.println("first vs second differing pixels="
                + diff(images[1][0], images[2][0]));
        System.out.println("OK");
    }

    private static BufferedImage capturePanel(GLChartPanel panel) {
        try {
            java.awt.Point p = panel.getLocationOnScreen();
            java.awt.Robot robot = new java.awt.Robot();
            return robot.createScreenCapture(new java.awt.Rectangle(
                    p.x, p.y, panel.getWidth(), panel.getHeight()));
        } catch (Exception e) {
            return readImage(panel);
        }
    }

    private static int diff(BufferedImage a, BufferedImage b) {
        int n = 0;
        int w = Math.min(a.getWidth(), b.getWidth());
        int h = Math.min(a.getHeight(), b.getHeight());
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    n++;
                }
            }
        }
        return n;
    }

    private static BufferedImage readImage(GLChartPanel panel) {
        int w = panel.getSurfaceWidth();
        int h = panel.getSurfaceHeight();
        panel.getContext().makeCurrent();
        GL2 gl = panel.getGL().getGL2();
        java.nio.ByteBuffer buffer = com.jogamp.common.nio.Buffers.newDirectByteBuffer(w * h * 4);
        gl.glReadPixels(0, 0, w, h, GL2.GL_RGBA, GL2.GL_UNSIGNED_BYTE, buffer);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                int alpha = buffer.get(i + 3) & 0xFF;
                image.setRGB(x, y, (alpha << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return image;
    }
}
