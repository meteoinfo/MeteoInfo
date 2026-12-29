import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawableFactory;
import com.jogamp.opengl.GLOffscreenAutoDrawable;
import com.jogamp.opengl.GLProfile;
import com.jogamp.opengl.GL2;
import com.jogamp.common.nio.Buffers;
import org.meteoinfo.chart.jogl.MapAxes;
import org.meteoinfo.projection.ProjectionInfo;
import org.meteoinfo.projection.info.LambertConformalConic;
import org.locationtech.proj4j.CRSFactory;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.nio.ByteBuffer;

/**
 * Regression test: the outline of a projected map domain, like the map data,
 * must be clipped to the displayed axes extent after xlim/ylim zooming.
 */
public class MapBoundaryClipTest {

    public static void main(String[] args) throws Exception {
        // Match geolib.LambertConformal(...): its default cutoff is -30, while
        // ProjectionInfo.factory(String) defaults to a much larger boundary.
        ProjectionInfo proj = new LambertConformalConic(new CRSFactory().createFromParameters(
                "custom", "+proj=lcc +lat_1=25 +lat_2=47 +lat_0=39 +lon_0=115 "
                        + "+x_0=0 +y_0=0 +datum=WGS84 +units=m +no_defs"), -30f);
        MapAxes plot = new MapAxes(proj);
        check(plot.getBoundary() != null, "the Lambert projection should have a boundary");

        plot.setBackground(Color.WHITE);
        plot.setForeground(Color.BLACK);
        // Leave only the boundary so any dark pixel outside the axes area is
        // an unclipped part of the boundary line.
        plot.setDrawBase(false);
        plot.setBoxed(false);
        plot.setDisplayXY(false);
        plot.setDisplayZ(false);
        plot.setDrawBoundingBox(false);

        plot.setZMinMax(0, 100);
        plot.setXMinMax(-11038863.0, 9419492.0);
        plot.setYMinMax(-6748053.5, 6014978.5);

        org.meteoinfo.geometry.Extent axesExtent = plot.getAxesExtent();
        org.meteoinfo.geometry.Extent boundaryExtent = plot.getBoundary().getExtent();
        System.out.printf("boundary extent x %.1f..%.1f y %.1f..%.1f%n",
                boundaryExtent.minX, boundaryExtent.maxX,
                boundaryExtent.minY, boundaryExtent.maxY);
        check(boundaryExtent.minX < axesExtent.minX
                        && boundaryExtent.maxX > axesExtent.maxX
                        && boundaryExtent.minY < axesExtent.minY
                        && boundaryExtent.maxY > axesExtent.maxY,
                "the test boundary should extend past the zoomed axes extent");

        GLProfile profile = GLProfile.get(GLProfile.GL2);
        GLCapabilities caps = new GLCapabilities(profile);
        caps.setOnscreen(false);
        caps.setPBuffer(true);
        GLOffscreenAutoDrawable drawable = GLDrawableFactory.getFactory(profile)
                .createOffscreenAutoDrawable(null, caps, null, 800, 600);
        drawable.addGLEventListener(new com.jogamp.opengl.GLEventListener() {
            @Override
            public void init(com.jogamp.opengl.GLAutoDrawable d) {
                plot.getRenderer().init(d);
            }

            @Override
            public void dispose(com.jogamp.opengl.GLAutoDrawable d) {
                plot.getRenderer().dispose(d);
            }

            @Override
            public void display(com.jogamp.opengl.GLAutoDrawable d) {
                plot.getRenderer().display(d);
            }

            @Override
            public void reshape(com.jogamp.opengl.GLAutoDrawable d,
                                int x, int y, int w, int h) {
                plot.getRenderer().reshape(d, x, y, w, h);
            }
        });
        drawable.display();
        drawable.display();

        drawable.getContext().makeCurrent();
        GL2 gl = drawable.getGL().getGL2();
        int width = drawable.getSurfaceWidth();
        int height = drawable.getSurfaceHeight();
        ByteBuffer buffer = Buffers.newDirectByteBuffer(width * height * 4);
        gl.glReadPixels(0, 0, width, height, GL2.GL_RGBA,
                GL2.GL_UNSIGNED_BYTE, buffer);
        int readError = gl.glGetError();
        check(readError == 0, "glReadPixels failed: 0x" + Integer.toHexString(readError));

        int count = 0;
        int minLuminance = 255;
        int nonWhite = 0;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = ((height - 1 - y) * width + x) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                int luminance = (r + g + b) / 3;
                minLuminance = Math.min(minLuminance, luminance);
                if (luminance < 250) {
                    nonWhite++;
                }
                if (luminance < 100) {
                    count++;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        System.out.println("min luminance=" + minLuminance + ", non-white=" + nonWhite);
        Rectangle2D area = plot.getPositionArea();
        System.out.printf("axes x %.1f..%.1f y %.1f..%.1f%n",
                area.getX(), area.getX() + area.getWidth(),
                area.getY(), area.getY() + area.getHeight());
        check(count > 0, "the clipped boundary line should still be visible");

        double tolerance = 2.0;
        System.out.printf("boundary pixels=%d, bbox x %d..%d y %d..%d, axes x %.1f..%.1f y %.1f..%.1f%n",
                count, minX, maxX, minY, maxY,
                area.getX(), area.getX() + area.getWidth(),
                area.getY(), area.getY() + area.getHeight());
        check(minX >= area.getX() - tolerance
                        && maxX <= area.getX() + area.getWidth() + tolerance
                        && minY >= area.getY() - tolerance
                        && maxY <= area.getY() + area.getHeight() + tolerance,
                "the map boundary outline was drawn outside the axes area");

        System.out.println("OK: Lambert projection boundary is clipped to the axes");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
