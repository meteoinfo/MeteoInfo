import com.jogamp.opengl.GLAutoDrawable;
import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawableFactory;
import com.jogamp.opengl.GLEventListener;
import com.jogamp.opengl.GLOffscreenAutoDrawable;
import com.jogamp.opengl.GLProfile;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.chart.graphic.GraphicFactory;
import org.meteoinfo.chart.jogl.EarthAxes;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.GeometryType;
import org.meteoinfo.geometry.legend.LegendManage;
import org.meteoinfo.geometry.legend.LegendScheme;
import org.meteoinfo.geometry.special.WindArrow3D;
import org.meteoinfo.ndarray.Array;
import org.meteoinfo.ndarray.DataType;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Verifies that quiver3 arrows in EarthGLPlot start and end on the earth
 * surface (local east/north tangent plane) instead of using lon/lat deltas.
 */
public class EarthQuiver3RenderTest {

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "target/earth-quiver-test");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Cannot create " + dir);
        }

        final EarthAxes plot = new EarthAxes();
        plot.setBackground(Color.WHITE);
        plot.setForeground(Color.BLACK);
        plot.setDrawBoundingBox(false);
        plot.setBoxed(false);
        plot.setDrawBase(false);
        plot.getGridLine().setDrawXLine(false);
        plot.getGridLine().setDrawYLine(false);
        plot.getGridLine().setDrawZLine(false);
        plot.setAngleX(0);
        plot.setAngleY(0);
        plot.setHeadAngle(-90);
        plot.addGraphic(plot.earthSurface(50));

        int n = 12;
        double[] x = new double[n], y = new double[n], z = new double[n];
        double[] u = new double[n], v = new double[n], w = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = -30 + (i % 4) * 20;
            y[i] = -15 + (i / 4) * 15;
            z[i] = 0;
            u[i] = 10;
            v[i] = 10;
            w[i] = 0;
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
                xa, ya, za, ua, va, wa, 300.0f, 2.5f, 4.0f, null, ls);
        plot.addGraphic((Graphic) arrows);

        GraphicCollection plotGraphics = plot.getGraphics();
        WindArrow3D arrow = (WindArrow3D) plotGraphics.getGraphicN(1).getGraphicN(0).getGeometry();
        Coordinate start = arrow.getCoordinate();
        Coordinate end = arrow.getEndPoint();
        double rs = Math.sqrt(start.x * start.x + start.y * start.y + start.z * start.z);
        double re = Math.sqrt(end.x * end.x + end.y * end.y + end.z * end.z);
        System.out.println("start radius=" + rs + " end radius=" + re
                + " length=" + Math.sqrt((end.x-start.x)*(end.x-start.x)
                + (end.y-start.y)*(end.y-start.y) + (end.z-start.z)*(end.z-start.z)));
        check(Math.abs(rs - 6377.371) < 1.0, "arrow start is not on the earth surface");
        check(re >= rs - 1.0, "arrow end is below the earth surface");
        double normalDot = start.x * (end.x - start.x) + start.y * (end.y - start.y)
                + start.z * (end.z - start.z);
        check(Math.abs(normalDot) < 5.0, "arrow is not tangent to the earth surface");

        GLProfile profile = GLProfile.get(GLProfile.GL2);
        GLCapabilities caps = new GLCapabilities(profile);
        caps.setDoubleBuffered(true);
        GLOffscreenAutoDrawable drawable = GLDrawableFactory.getFactory(profile)
                .createOffscreenAutoDrawable(null, caps, null, 800, 600);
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
        ImageIO.write(image, "png", new File(dir, "earth-quiver3.png"));
        int red = countColor(image, Color.RED, 40);
        System.out.println("red=" + red);
        check(red > 100, "earth quiver3 arrows were not drawn");
        System.out.println("OK");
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
