import com.jogamp.opengl.GLAutoDrawable;
import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawableFactory;
import com.jogamp.opengl.GLEventListener;
import com.jogamp.opengl.GLOffscreenAutoDrawable;
import com.jogamp.opengl.GLProfile;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.chart.graphic.GraphicFactory;
import org.meteoinfo.chart.jogl.Axes;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.GeometryType;
import org.meteoinfo.geometry.legend.LegendManage;
import org.meteoinfo.geometry.legend.LegendScheme;
import org.meteoinfo.ndarray.Array;
import org.meteoinfo.ndarray.DataType;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Verifies the two 3-D quiver arrow head styles: MATLAB style short lines
 * (default) and the old cone style.
 */
public class Quiver3ArrowStyleTest {

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "target/quiver3-test");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Cannot create " + dir);
        }

        BufferedImage lineImage = render(dir, true);
        BufferedImage coneImage = render(dir, false);
        int lineRed = countColor(lineImage, new Color(255, 0, 0), 40);
        int coneRed = countColor(coneImage, new Color(255, 0, 0), 40);
        System.out.println("lineRed=" + lineRed + " coneRed=" + coneRed);

        check(lineRed > 50, "line arrow head was not drawn");
        check(coneRed > 50, "cone arrow head was not drawn");
        check(lineRed != coneRed, "line and cone styles should render differently");
        System.out.println("OK");
    }

    private static BufferedImage render(File dir, final boolean lineHead) throws Exception {
        int n = 6;
        double[] x = new double[n], y = new double[n], z = new double[n];
        double[] u = new double[n], v = new double[n], w = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = -1 + i * 0.4;
            y[i] = 0;
            z[i] = 0;
            u[i] = 0.1 * (i + 1);
            v[i] = (i % 2 == 0) ? 0.3 : -0.3;
            w[i] = 0.2;
        }
        Array xa = Array.factory(DataType.DOUBLE, new int[]{n}, x);
        Array ya = Array.factory(DataType.DOUBLE, new int[]{n}, y);
        Array za = Array.factory(DataType.DOUBLE, new int[]{n}, z);
        Array ua = Array.factory(DataType.DOUBLE, new int[]{n}, u);
        Array va = Array.factory(DataType.DOUBLE, new int[]{n}, v);
        Array wa = Array.factory(DataType.DOUBLE, new int[]{n}, w);
        LegendScheme ls = LegendManage.createSingleSymbolLegendScheme(
                GeometryType.POINT, Color.RED, 10);
        GraphicCollection arrows = GraphicFactory.createArrows3D(
                xa, ya, za, ua, va, wa, 1.0f, 1.5f, 2.5f, null, ls, lineHead);

        final Axes plot = new Axes();
        plot.setBackground(Color.WHITE);
        plot.setOrthographic(true);
        plot.setDrawBoundingBox(false);
        plot.setBoxed(false);
        plot.setDrawBase(false);
        plot.getGridLine().setDrawXLine(false);
        plot.getGridLine().setDrawYLine(false);
        plot.getGridLine().setDrawZLine(false);
        plot.addGraphic((Graphic) arrows);
        plot.setDrawExtent(new Extent(-1.5, 1.5, -1.5, 1.5, -1.5, 1.5));

        GLProfile profile = GLProfile.get(GLProfile.GL2);
        GLCapabilities caps = new GLCapabilities(profile);
        GLOffscreenAutoDrawable drawable = GLDrawableFactory.getFactory(profile)
                .createOffscreenAutoDrawable(null, caps, null, 600, 500);
        drawable.addGLEventListener(new GLEventListener() {
            @Override
            public void init(GLAutoDrawable d) {
                plot.getRenderer().init(d);
            }

            @Override
            public void dispose(GLAutoDrawable d) {
                plot.getRenderer().dispose(d);
            }

            @Override
            public void display(GLAutoDrawable d) {
                plot.getRenderer().display(d);
            }

            @Override
            public void reshape(GLAutoDrawable d, int x, int y, int w, int h) {
                plot.getRenderer().reshape(d, x, y, w, h);
            }
        });
        drawable.display();
        drawable.display();
        BufferedImage image = readImage(drawable);
        ImageIO.write(image, "png", new File(dir, lineHead ? "quiver3-line.png" : "quiver3-cone.png"));
        return image;
    }

    private static int countColor(BufferedImage image, Color color, int tolerance) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (Math.abs(r - color.getRed()) + Math.abs(g - color.getGreen())
                        + Math.abs(b - color.getBlue()) <= tolerance) {
                    count++;
                }
            }
        }
        return count;
    }

    private static BufferedImage readImage(GLOffscreenAutoDrawable drawable) {
        drawable.getContext().makeCurrent();
        com.jogamp.opengl.GL2 gl = drawable.getGL().getGL2();
        int w = drawable.getSurfaceWidth();
        int h = drawable.getSurfaceHeight();
        java.nio.ByteBuffer buffer = com.jogamp.common.nio.Buffers.newDirectByteBuffer(w * h * 4);
        gl.glReadPixels(0, 0, w, h, com.jogamp.opengl.GL2.GL_RGBA,
                com.jogamp.opengl.GL2.GL_UNSIGNED_BYTE, buffer);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                int a = buffer.get(i + 3) & 0xFF;
                image.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        return image;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
