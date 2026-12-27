package org.meteoinfo.chart;

import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLAutoDrawable;
import com.jogamp.opengl.GLEventListener;
import com.jogamp.opengl.glu.GLU;
import com.jogamp.opengl.util.awt.AWTGLReadBufferUtil;
import com.jogamp.opengl.util.gl2.GLUT;
import org.meteoinfo.chart.jogl.Axes;
import org.meteoinfo.chart.jogl.Program;

import java.util.List;

/**
 * OpenGL renderer for a {@link Figure}.
 * <p>
 * The chart owns the model (plots, titles, layout and style); this class owns
 * the JOGL event handling and drawing state.  Keeping the renderer separate
 * makes it possible to use the same chart model with a different drawable or
 * rendering backend.
 */
public class FigureRenderer implements GLEventListener {

    private final Figure chart;
    private GLAutoDrawable drawable;
    private GL2 gl;
    private GLU glu;
    private final GLUT glut = new GLUT();
    private Axes.TessCallback tessCallback;
    private int width;
    private int height;

    /**
     * Constructor.
     *
     * @param chart Chart model to render
     */
    public FigureRenderer(Figure chart) {
        if (chart == null) {
            throw new IllegalArgumentException("chart must not be null");
        }
        this.chart = chart;
    }

    /**
     * Get the chart model.
     *
     * @return Chart model
     */
    public Figure getChart() {
        return this.chart;
    }

    @Override
    public void init(GLAutoDrawable drawable) {
        this.drawable = drawable;
        drawable.getGL().setSwapInterval(1);

        GL2 gl = drawable.getGL().getGL2();
        this.gl = gl;
        this.glu = GLU.createGLU(gl);

        gl.glEnable(GL2.GL_POINT_SMOOTH);
        gl.glEnable(GL2.GL_DEPTH_TEST);
        gl.glShadeModel(GL2.GL_SMOOTH);
        gl.glDepthFunc(GL2.GL_LEQUAL);
        gl.glHint(GL2.GL_PERSPECTIVE_CORRECTION_HINT, GL2.GL_NICEST);

        // JOGL specific tessellation callback.
        this.tessCallback = new Axes.TessCallback(gl, glu);
    }

    @Override
    public void dispose(GLAutoDrawable drawable) {
        GL2 gl = drawable.getGL().getGL2();
        Program.destroyAllPrograms(gl);
        this.chart.setAlwaysUpdateBuffers(true);
    }

    @Override
    public void display(GLAutoDrawable drawable) {
        if (!this.chart.containsGLPlot()) {
            return;
        }

        //A frame may leave the viewport restricted to a plot or colorbar
        //area, and clipping/masks changed by a graphic.  Reset the whole
        //canvas before clearing: glClear only affects the current viewport
        //and scissor box, so clearing a stale sub-rectangle would leave old
        //pixels outside it as ghost outlines while the 3-D view rotates.
        this.gl.glViewport(0, 0, Math.max(1, this.width), Math.max(1, this.height));
        this.gl.glDisable(GL2.GL_SCISSOR_TEST);
        this.gl.glColorMask(true, true, true, true);
        this.gl.glDepthMask(true);
        this.gl.glStencilMask(0xFF);

        java.awt.Color background = this.chart.getBackground();
        if (background != null) {
            float[] rgba = background.getRGBComponents(null);
            this.gl.glClearColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        } else {
            //No figure background (transparent figure)
            this.gl.glClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        }
        this.gl.glClear(GL2.GL_COLOR_BUFFER_BIT | GL2.GL_DEPTH_BUFFER_BIT
                | GL2.GL_STENCIL_BUFFER_BIT);
        this.gl.glShadeModel(GL2.GL_SMOOTH);
        this.gl.glEnable(GL2.GL_BLEND);
        this.gl.glBlendFunc(GL2.GL_SRC_ALPHA, GL2.GL_ONE_MINUS_SRC_ALPHA);

        if (this.chart.isAntialias()) {
            if (this.chart.isSampleBuffers()) {
                this.gl.glEnable(GL2.GL_MULTISAMPLE);
            } else {
                this.gl.glEnable(GL2.GL_LINE_SMOOTH);
                this.gl.glHint(GL2.GL_LINE_SMOOTH_HINT, GL2.GL_NICEST);
                this.gl.glEnable(GL2.GL_POINT_SMOOTH);
                this.gl.glHint(GL2.GL_POINT_SMOOTH_HINT, GL2.GL_NICEST);
            }
        } else {
            if (this.chart.isSampleBuffers()) {
                this.gl.glDisable(GL2.GL_MULTISAMPLE);
            } else {
                this.gl.glDisable(GL2.GL_LINE_SMOOTH);
                this.gl.glHint(GL2.GL_LINE_SMOOTH_HINT, GL2.GL_FASTEST);
                this.gl.glDisable(GL2.GL_POINT_SMOOTH);
                this.gl.glHint(GL2.GL_POINT_SMOOTH_HINT, GL2.GL_FASTEST);
            }
        }

        List<Axes> glPlots = this.chart.getGLPlots();
        this.updateSharedTitleTopSpace(glPlots);
        this.updateSharedTightInsets(glPlots);
        for (Axes glPlot : glPlots) {
            glPlot.reshape(drawable, 0, 0, this.width, this.height);
            // The chart has already cleared the shared color buffer.  Clearing
            // it again for a second overlapping axes would erase the first one.
            glPlot.setClearBuffer(false);
            glPlot.display(drawable);
        }

        this.drawFigureTitle();

        if (this.chart.doScreenShot) {
            AWTGLReadBufferUtil readBufferUtil =
                    new AWTGLReadBufferUtil(drawable.getGLProfile(), false);
            this.chart.screenImage = readBufferUtil.readPixelsToBufferedImage(
                    drawable.getGL(), true);
            this.chart.doScreenShot = false;
        }
    }

    /**
     * Draw the figure (super) title and sub title above all plots.
     */
    private void drawFigureTitle() {
        org.meteoinfo.chart.ChartText title = this.chart.getTitle();
        if (title == null) {
            return;
        }
        // Reset the viewport: drawing the last sub-plot leaves it set to that
        // plot area, which would place the title inside that axes.
        this.gl.glViewport(0, 0, this.width, this.height);
        com.jogamp.opengl.util.awt.TextRenderer tr =
                new com.jogamp.opengl.util.awt.TextRenderer(title.getFont(), true, true);
        tr.beginRendering(this.width, this.height);
        tr.setColor(title.getColor() == null ? java.awt.Color.BLACK : title.getColor());
        tr.setSmoothing(true);
        float lineHeight = (float) tr.getBounds("Ag").getHeight();
        float y = this.height - 8.0f;
        java.util.List<String> lines = title.getTexts();
        if (lines != null) {
            for (String line : lines) {
                java.awt.geom.Rectangle2D b = tr.getBounds(line);
                y -= lineHeight;
                tr.draw(line, (int) ((this.width - b.getWidth()) / 2.0), (int) y);
            }
        }
        tr.endRendering();
        tr.dispose();
    }

    /**
     * Two axes with the same position must keep the same inner area even when
     * only one of them has a title: compute the largest title top space per
     * position group and share it among the group members.
     */
    private void updateSharedTitleTopSpace(List<Axes> plots) {
        int n = plots.size();
        if (n == 0) {
            return;
        }
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(1, 1,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = image.createGraphics();
        try {
            String[] keys = new String[n];
            float[] spaces = new float[n];
            boolean[] titled = new boolean[n];
            java.util.Map<String, Float> group = new java.util.HashMap<>();
            java.awt.geom.Rectangle2D area = new java.awt.geom.Rectangle2D.Double(
                    0, 0, Math.max(1, this.width), Math.max(1, this.height));
            for (int i = 0; i < n; i++) {
                Axes p = plots.get(i);
                spaces[i] = p.getTitleTopSpace(g);
                titled[i] = p.getTitle() != null || p.getLeftTitle() != null
                        || p.getRightTitle() != null;
                java.awt.geom.Rectangle2D pos = p.getPositionArea(area);
                keys[i] = Math.round(pos.getX()) + "," + Math.round(pos.getY()) + ","
                        + Math.round(pos.getWidth()) + "," + Math.round(pos.getHeight());
                if (titled[i]) {
                    Float old = group.get(keys[i]);
                    if (old == null || old < spaces[i]) {
                        group.put(keys[i], spaces[i]);
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                Float sp = group.get(keys[i]);
                plots.get(i).setSharedTitleTopSpace(sp == null ? -1.0f : sp);
            }
        } finally {
            g.dispose();
        }
    }

    /**
     * Overlaid axes created by twiny()/twinx() must use one plot box.  Their
     * decorations live on opposite sides, so use the union of the tight
     * insets of all same-position same-shrink axes for each member of the
     * group.  Ordinary axes keep their own measured inset.
     */
    private void updateSharedTightInsets(List<Axes> plots) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(1, 1,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = image.createGraphics();
        try {
            java.awt.geom.Rectangle2D area = new java.awt.geom.Rectangle2D.Double(
                    0, 0, Math.max(1, this.width), Math.max(1, this.height));
            int n = plots.size();
            String[] keys = new String[n];
            java.util.Map<String, Margin> group = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) {
                Axes p = plots.get(i);
                p.setSharedTightInset(null);
                if (!p.isSameShrink()) {
                    continue;
                }
                java.awt.geom.Rectangle2D outer = p.getOuterPositionArea(area);
                keys[i] = Math.round(outer.getX()) + "," + Math.round(outer.getY())
                        + "," + Math.round(outer.getWidth()) + ","
                        + Math.round(outer.getHeight());
                Margin m = p.getTightInset(g, outer);
                Margin old = group.get(keys[i]);
                if (old == null) {
                    group.put(keys[i], new Margin(m.getLeft(), m.getRight(),
                            m.getTop(), m.getBottom()));
                } else {
                    old.setLeft(Math.max(old.getLeft(), m.getLeft()));
                    old.setRight(Math.max(old.getRight(), m.getRight()));
                    old.setTop(Math.max(old.getTop(), m.getTop()));
                    old.setBottom(Math.max(old.getBottom(), m.getBottom()));
                }
            }
            for (int i = 0; i < n; i++) {
                if (keys[i] != null) {
                    plots.get(i).setSharedTightInset(group.get(keys[i]));
                }
            }
        } finally {
            g.dispose();
        }
    }

    @Override
    public void reshape(GLAutoDrawable drawable, int x, int y, int width, int height) {
        this.width = width;
        this.height = height;

        GL2 gl = drawable.getGL().getGL2();
        gl.glViewport(x, y, width, height);
    }

    /**
     * Get the current viewport width.
     *
     * @return Viewport width
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * Get the current viewport height.
     *
     * @return Viewport height
     */
    public int getHeight() {
        return this.height;
    }
}
