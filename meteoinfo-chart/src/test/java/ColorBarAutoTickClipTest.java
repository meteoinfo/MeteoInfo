import com.jogamp.common.nio.Buffers;
import com.jogamp.opengl.GLCapabilities;
import com.jogamp.opengl.GLDrawableFactory;
import com.jogamp.opengl.GLOffscreenAutoDrawable;
import com.jogamp.opengl.GLProfile;
import com.jogamp.opengl.GL2;
import org.meteoinfo.chart.ChartColorBar;
import org.meteoinfo.chart.LegendPosition;
import org.meteoinfo.chart.jogl.Axes;
import org.meteoinfo.chart.plot.PlotOrientation;
import org.meteoinfo.geometry.colors.Normalize;
import org.meteoinfo.geometry.legend.LegendManage;
import org.meteoinfo.geometry.legend.LegendScheme;

import java.awt.Color;
import java.nio.ByteBuffer;

/**
 * Regression test: a tall auto-ticked colorbar must reserve enough right
 * margin for the fine tick captions that are actually drawn. Its tick labels
 * used to be measured from older coarse Normalize labels such as "-0.5",
 * while rendering used longer break captions such as "-0.87", clipping the
 * last glyphs at the canvas edge.
 */
public class ColorBarAutoTickClipTest {

    public static void main(String[] args) throws Exception {
        LegendScheme ls = LegendManage.createLegendScheme(-0.87, 2.059, 100);
        ls.setNormalize(new Normalize(-0.87, 2.059));
        ChartColorBar bar = new ChartColorBar(ls);
        bar.setAspect(30);
        bar.setPlotOrientation(PlotOrientation.VERTICAL);
        bar.setPosition(LegendPosition.RIGHT_OUTSIDE);
        check(bar.isAutoTick(), "the colorbar should use automatic tick labels");
        check(!bar.getTickLabels().isEmpty(),
                "setLegendScheme should leave coarse Normalize tick labels");

        Axes plot = new Axes();
        plot.setBackground(Color.WHITE);
        plot.setForeground(Color.BLACK);
        plot.setDrawBase(false);
        plot.setBoxed(false);
        plot.setDisplayXY(false);
        plot.setDisplayZ(false);
        plot.setDrawBoundingBox(false);
        plot.setAngleX(-45);
        plot.setAngleY(45);
        check(!plot.is2D(), "the colorbar test should render in 3-D mode");
        plot.addLegend(bar);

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

        int rightColumnInk = 0;
        int rightSideInk = 0;
        for (int y = 0; y < height; y++) {
            for (int x = width - 120; x < width; x++) {
                int i = ((height - 1 - y) * width + x) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                if ((r + g + b) / 3 < 100) {
                    rightSideInk++;
                    if (x == width - 1) {
                        rightColumnInk++;
                    }
                }
            }
        }
        System.out.println("colorbar ink in rightmost column=" + rightColumnInk
                + ", in right margin=" + rightSideInk);
        check(rightSideInk > 100, "the colorbar should be visible on the right");
        check(rightColumnInk == 0,
                "auto-ticked colorbar labels are clipped at the canvas edge");

        System.out.println("OK: auto-ticked colorbar tick labels fit inside the canvas");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
