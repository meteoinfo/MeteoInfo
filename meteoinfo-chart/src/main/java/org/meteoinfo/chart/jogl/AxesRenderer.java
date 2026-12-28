package org.meteoinfo.chart.jogl;

import com.jogamp.common.nio.Buffers;
import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLAutoDrawable;
import com.jogamp.opengl.GLEventListener;
import com.jogamp.opengl.glu.GLU;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.meteoinfo.chart.ChartColorBar;
import org.meteoinfo.chart.ChartLegend;
import org.meteoinfo.chart.Margin;
import org.meteoinfo.chart.graphic.Graphic;

import java.awt.Font;
import java.awt.geom.Rectangle2D;
import java.nio.FloatBuffer;

/**
 * OpenGL renderer for a {@link Axes}.
 * <p>
 * The plot owns its data, axes, transforms and styling.  This renderer owns
 * the JOGL lifecycle, viewport/projection setup and the drawing pass order.
 * Keeping the two apart allows the same plot model to be rendered by another
 * backend without changing the plot class.
 */
public class AxesRenderer implements GLEventListener {

    private static final float MIN_2D_AXIS_MARGIN = 90.0f;

    private final Axes plot;
    /** Plot box area in canvas pixels (the MATLAB-style axes Position). */
    private Rectangle2D dataArea;
    /** Height of the drawable, needed to convert between AWT and GL y axes. */
    private int canvasHeight = 1;
    /** Scratch objects reused by the per-frame stretch projection. */
    private final Matrix4f cameraRotation = new Matrix4f();
    private final Vector3f cameraCorner = new Vector3f();
    /** Last drawable size, used to re-run the layout when a legend changes. */
    private int lastWidth;
    private int lastHeight;
    /** Legend properties that affect the layout. */
    private String legendSignature = "";
    /** Draw extent / view used for the last layout. */
    private String extentSignature = "";

    /**
     * Constructor.
     *
     * @param plot Plot model to render
     */
    public AxesRenderer(Axes plot) {
        if (plot == null) {
            throw new IllegalArgumentException("plot must not be null");
        }
        this.plot = plot;
    }

    /**
     * Get the plot model.
     *
     * @return Plot model
     */
    public Axes getPlot() {
        return this.plot;
    }

    @Override
    public void init(GLAutoDrawable drawable) {
        this.plot.drawable = drawable;
        drawable.getGL().setSwapInterval(1);
        this.plot.updateSurfaceScale(drawable);

        GL2 gl = drawable.getGL().getGL2();
        this.plot.gl = gl;
        this.plot.glu = GLU.createGLU(gl);
        //Textures of a previous context are not valid in the new one
        this.plot.clearImageTextureCache(null);
        Font font = this.plot.xAxis.getTickLabelFont();
        this.plot.updateTextRender(font);

        gl.glEnable(GL2.GL_POINT_SMOOTH);
        gl.glEnable(GL2.GL_DEPTH_TEST);
        gl.glShadeModel(GL2.GL_SMOOTH);
        gl.glDepthFunc(GL2.GL_LEQUAL);
        gl.glHint(GL2.GL_PERSPECTIVE_CORRECTION_HINT, GL2.GL_NICEST);

        this.plot.tessCallback = new Axes.TessCallback(gl, this.plot.glu);
        this.plot.setPositionArea(new Rectangle2D.Double(0, 0, 1, 1));
    }

    @Override
    public void dispose(GLAutoDrawable drawable) {
        GL2 gl = drawable.getGL().getGL2();
        Program.destroyAllPrograms(gl);
        this.plot.clearImageTextureCache(gl);
        this.plot.alwaysUpdateBuffers = true;
    }

    /**
     * Draw the plot.
     *
     * @param drawable GL drawable
     */
    public void display(GLAutoDrawable drawable) {
        
        this.plot.updateSurfaceScale(drawable);
        if (this.plot.is2D()) {
            boolean oldDisplayZ = this.plot.displayZ;
            float oldAngleX = this.plot.angleX;
            float oldAngleY = this.plot.angleY;
            this.plot.displayZ = false;
            this.plot.angleX = 0.f;
            this.plot.angleY = 0.f;
            this.display3D(drawable);
            //Restore the camera angles: zeroing them is only for this 2-D
            //rendering. Otherwise the first display of an empty 3-D axes
            //(before any graphic is added) would zero the camera for good and
            //the following 3-D graphics would be shown flat (near-top view).
            this.plot.angleX = oldAngleX;
            this.plot.angleY = oldAngleY;
            this.plot.displayZ = oldDisplayZ;
        } else {
            this.display3D(drawable);
        }
    }

    /**
     * Draw the plot with the 3-D camera.
     *
     * @param drawable GL drawable
     */
    public void display3D(GLAutoDrawable drawable) {
        // The plot box (equal data aspect) and the saved layout areas depend on
        // the data extent, so a zoom/pan needs a new layout, not only a new
        // frame: otherwise the drawn box and the graph area used by the mouse
        // handlers drift apart.
        this.checkExtentLayout(drawable);
        // A legend added or changed after the last reshape (very common from a
        // script: plot, then colorbar) needs a new layout so the room reserved
        // by the tight inset and the viewport stay in sync.
        this.checkLegendLayout(drawable);

        final GL2 gl = drawable.getGL().getGL2();
        gl.glLoadIdentity();

        this.plot.updateTextRender(this.plot.xAxis.getTickLabelFont());

        this.plot.lighting.setPosition(gl);

        gl.glPushMatrix();

        this.plot.modelViewMatrix = new Matrix4f();
        this.plot.modelViewMatrix.rotate((float) Math.toRadians(this.plot.angleX), 1.0f, 0.0f, 0.0f);
        this.plot.modelViewMatrix.rotate((float) Math.toRadians(this.plot.angleY), 0.0f, 0.0f, 1.0f);
        if (this.plot.headAngle != 0) {
            this.plot.modelViewMatrix.rotate((float) Math.toRadians(this.plot.headAngle), 0.0f, 1.0f, 0.0f);
        }
        this.plot.modelViewMatrixR = new Matrix4f(this.plot.modelViewMatrix);

        Vector3f center = this.plot.transform.getCenter();
        Vector3f scale = this.plot.transform.getScale();
        if (!Float.isFinite(scale.z) || Math.abs(scale.z) < 1.0e-20f) {
            scale.z = 1.0f;
        }
        if (this.plot.isXInverted()) {
            scale.x = -scale.x;
        }
        if (this.plot.isYInverted()) {
            scale.y = -scale.y;
        }
        if (this.plot.isZInverted()) {
            scale.z = -scale.z;
        }
        this.plot.modelViewMatrix.scale(scale);
        this.plot.modelViewMatrix.translate(center.negate());

        FloatBuffer fb = Buffers.newDirectFloatBuffer(16);
        
        gl.glLoadMatrixf(this.plot.modelViewMatrix.get(fb));

        if (!this.plot.is2D() && this.plot.stretchToFill && this.plot.orthographic) {
            // Recompute the stretch projection for the current camera angles.
            this.updateStretchProjection(gl);
        }

        this.plot.updateMatrix(gl);
        //Keep the data camera matrices: the ones read back at the end of the
        //frame hold the identity model-view used by the 2-D overlays.
        this.plot.captureDataMatrices();

        if (this.plot.background != null) {
            float[] rgba = this.plot.background.getRGBComponents(null);
            gl.glClearColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        }
        if (this.plot.isClearBuffer()) {
            gl.glClear(GL2.GL_COLOR_BUFFER_BIT | GL2.GL_DEPTH_BUFFER_BIT
                    | GL2.GL_STENCIL_BUFFER_BIT);
        } else {
            gl.glClear(GL2.GL_DEPTH_BUFFER_BIT | GL2.GL_STENCIL_BUFFER_BIT);
        }

        //The axes background is independent of the axes frame: an axes with
        //axison=False still paints its facecolor/bgcolor.
        this.plot.drawBackground(gl);
        if (this.plot.drawBase) {
            this.plot.drawBase(gl);
        }
        if (this.plot.boxed) {
            this.plot.drawBox(gl);
        }

        if (this.plot.clipPlane) {
            this.plot.enableClipPlane(gl);
        }

        if (this.plot instanceof MapAxes) {
            //Projection boundary fill (below the map graphics)
            ((MapAxes) this.plot).drawBoundaryFill(gl);
        }
        this.plot.drawGridLine(gl);
        this.plot.setLight(gl);

        for (int m = 0; m < this.plot.graphics.getNumGraphics(); m++) {
            Graphic graphic = this.plot.graphics.get(m);
            this.plot.drawGraphics(gl, graphic);
        }

        if (this.plot instanceof MapAxes) {
            //Projection boundary line (outline of the projected domain). It is
            //drawn above the data with depth testing disabled, but must still
            //be clipped to the displayed axes extent like the map layers;
            //otherwise zooming with xlim/ylim leaves the full projection
            //outline over the margins and outside the axes frame.
            ((MapAxes) this.plot).drawBoundary(gl);
        }
        if (this.plot.clipPlane) {
            this.plot.disableClipPlane(gl);
        }
        if (this.plot.lighting.isEnable()) {
            this.plot.lighting.stop(gl);
        }
        if (this.plot.drawBoundingBox) {
            this.plot.drawBoundingBox(gl);
        }

        this.plot.drawAxis(gl);
        this.plot.drawAllZAxis(gl);
        if (this.plot.is2D() && !(this.plot instanceof PieAxes)) {
            //Redraw the 2-D frame above the data graphics: the fills of map
            //layers would otherwise cover the top/right frame sides (the
            //bottom and left sides are redrawn by drawAxis).
            //Polar/pie axes override drawBase/drawBox (background circle,
            //no box): they must not be redrawn above their own data.
            gl.glDepthFunc(GL2.GL_ALWAYS);
            if (this.plot.drawBase) {
                this.plot.drawBase(gl);
            }
            if (this.plot.boxed) {
                this.plot.drawBox(gl);
            }
            gl.glDepthFunc(GL2.GL_LEQUAL);
        }
        this.plot.drawTexts(gl);

        gl.glPopMatrix();
        this.plot.updateMatrix(gl);
        for (ChartLegend legend : this.plot.legends) {
            if (legend instanceof ChartColorBar) {
                ChartColorBar bar = (ChartColorBar) legend;
                this.plot.updateTextRender(bar.getTickLabelFont());
                //Use the legend breaks (colors and hatch styles) whenever the
                //scheme has them; only image style schemes fall back to the
                //color map based colorbar
                boolean imageScheme = bar.getLegendScheme().getShapeType()
                        == org.meteoinfo.geometry.GeometryType.IMAGE;
                if (bar.getLegendScheme().getColorMap() == null
                        || (bar.getLegendScheme().getBreakNum() > 0 && !imageScheme)) {
                    this.plot.drawLegend(gl, bar);
                } else {
                    this.plot.drawColorbar(gl, bar);
                }
            } else {
                this.plot.drawSymbolLegend(gl, legend);
            }
        }

        this.plot.drawTitle();
        this.plot.textRenderer.dispose();
        this.plot.textRenderer = null;

        gl.glFlush();

        if (this.plot.alwaysUpdateBuffers) {
            this.plot.alwaysUpdateBuffers = false;
        }
    }

    @Override
    public void reshape(GLAutoDrawable drawable, int x, int y, int width, int height) {
        this.plot.updateSurfaceScale(drawable);
        this.lastWidth = width;
        this.lastHeight = height <= 0 ? 1 : height;
        //Refresh the transform for the current 2-D/3-D view mode: 2-D equal
        //aspect boxes are sized to the data ratio instead of padding the extent.
        this.plot.updateTransformExtent();
        // Measure the labels/titles against the outer box so OuterPosition
        // (when active) can be converted into the MATLAB-style plot Position.
        java.awt.image.BufferedImage measure =
                new java.awt.image.BufferedImage(1, 1,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D mg = measure.createGraphics();
        Margin tight;
        try {
            Rectangle2D outer = this.plot.getOuterPositionArea(
                    new Rectangle2D.Double(0, 0, width, height));
            tight = this.plot.getSharedTightInset();
            if (tight == null) {
                tight = this.plot.getTightInset(mg, outer);
            }
            this.plot.setTightInset(tight);
        } finally {
            mg.dispose();
        }

        Rectangle2D dataArea = this.plot.getPositionArea(
                new Rectangle2D.Double(0, 0, width, height));
        float titleSpace = this.plot.getSharedTitleTopSpace();
        if (titleSpace < 0 && (this.plot.getTitle() != null || this.plot.getLeftTitle() != null
                || this.plot.getRightTitle() != null)) {
            //If the title block would not fit between the axes top and the
            //canvas top (e.g. an axes position close to the top), shrink the
            //axes from the top so the title is fully shown.
            java.awt.image.BufferedImage titleMeasure = new java.awt.image.BufferedImage(1, 1,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D tg = titleMeasure.createGraphics();
            titleSpace = this.plot.getTitleTopSpace(tg);
            tg.dispose();
        }
        if (titleSpace > 0) {
            //Twin overlays use the same titleSpace and position.  Subplot
            //siblings also share the shrink amount so a title on one panel
            //does not make its plot box shorter than the others.
            float sharedShrink = this.plot.getSharedTitleShrink();
            double dy = sharedShrink >= 0
                    ? sharedShrink : titleSpace - dataArea.getY();
            if (dy > 0 && dy < dataArea.getHeight() * 0.8) {
                dataArea = new Rectangle2D.Double(dataArea.getX(), dataArea.getY() + dy,
                        dataArea.getWidth(), dataArea.getHeight() - dy);
                //the shrink broke the equal aspect (e.g. a polar circle):
                //apply the aspect rule again so circles stay circular
                dataArea = this.plot.adjustAspectRatio(dataArea);
            }
        }
        this.plot.setPositionArea(dataArea);
        this.plot.setGraphArea(dataArea);
        this.dataArea = dataArea;
        this.canvasHeight = height <= 0 ? 1 : height;
        this.plot.canvasHeight = this.canvasHeight;
        this.plot.canvasWidth = width <= 0 ? 1 : width;

        Rectangle2D renderArea = dataArea;
        float margin = MIN_2D_AXIS_MARGIN * this.plot.dpiScale;
        double left = Math.min(margin, dataArea.getX());
        double top = Math.min(margin, dataArea.getY());
        double right = Math.min(margin,
                width - dataArea.getX() - dataArea.getWidth());
        double bottom = Math.min(margin,
                height - dataArea.getY() - dataArea.getHeight());
        if (this.plot.is2D()) {
            //Axes shifted outward (yaxis/xaxis(..., shift=N)): enlarge the
            //render area on that side so the shifted tick labels / axis label
            //stay inside the viewport and are not clipped
            if (this.plot.yAxis.isVisible()
                    && this.plot.yAxis.getPositionType()
                            == org.meteoinfo.chart.axis.PositionType.OUTERWARD) {
                double s = this.plot.yAxis.getPosition() * this.plot.dpiScale;
                if (s > 0) {
                    left = Math.min(left + s, dataArea.getX());
                }
            }
            if (this.plot.xAxis.isVisible()
                    && this.plot.xAxis.getPositionType()
                            == org.meteoinfo.chart.axis.PositionType.OUTERWARD) {
                double s = this.plot.xAxis.getPosition() * this.plot.dpiScale;
                if (s > 0) {
                    bottom = Math.min(bottom + s,
                            height - dataArea.getY() - dataArea.getHeight());
                }
            }
        }
        if (!this.plot.legends.isEmpty()) {
            // The tight inset already reserves the colorbar room, so the
            // viewport must include it as well - otherwise the colorbar is
            // clipped at the render area edge.
            Rectangle2D outer = this.plot.getOuterPositionArea(
                    new Rectangle2D.Double(0, 0, width, height));
            boolean fullCanvas = outer.getX() <= 1.0 && outer.getY() <= 1.0
                    && outer.getX() + outer.getWidth() >= width - 1.0
                    && outer.getY() + outer.getHeight() >= height - 1.0;
            if (fullCanvas) {
                // Single axes filling the canvas: draw the colorbar from the
                // canvas edge so its labels are not clipped and no extra gap
                // is left on the right of the bar.
                right = width - dataArea.getX() - dataArea.getWidth();
            } else {
                right = Math.min(Math.max(right, Math.max(90.0 * this.plot.dpiScale,
                        tight.getRight())), width - dataArea.getX() - dataArea.getWidth());
            }
            bottom = Math.min(Math.max(bottom, tight.getBottom()),
                    height - dataArea.getY() - dataArea.getHeight());
        }
        renderArea = new Rectangle2D.Double(dataArea.getX() - left,
                dataArea.getY() - top,
                dataArea.getWidth() + left + right,
                dataArea.getHeight() + top + bottom);
        this.plot.renderArea = renderArea;
        this.plot.width = (int) renderArea.getWidth();
        this.plot.height = (int) renderArea.getHeight();

        final GL2 gl = drawable.getGL().getGL2();
        if (height <= 0) {
            height = 1;
        }

        gl.glViewport((int) renderArea.getX(),
                (int) (height - renderArea.getHeight() - renderArea.getY()),
                this.plot.width, this.plot.height);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glLoadIdentity();

        if (this.plot.is2D()) {
            // Asymmetric orthographic projection: the normalized device box
            // [-1, 1] must map exactly onto the plot position rectangle, so the
            // plot box stays centered even when the viewport margins differ on
            // each side (labels on one side, colorbar on the other).
            double vw = renderArea.getWidth();
            double vh = renderArea.getHeight();
            double vx0 = renderArea.getX();
            double vy0 = height - (renderArea.getY() + renderArea.getHeight());
            double dw = Math.max(1.0, dataArea.getWidth());
            double dh = Math.max(1.0, dataArea.getHeight());
            double scaleX = 2.0 * vw / dw;
            double scaleY = 2.0 * vh / dh;
            double orthoLeft = -1.0 - (dataArea.getX() - vx0) * scaleX / vw;
            double orthoRight = orthoLeft + scaleX;
            double dataBottom = height - (dataArea.getY() + dataArea.getHeight());
            double orthoBottom = -1.0 - (dataBottom - vy0) * scaleY / vh;
            double orthoTop = orthoBottom + scaleY;
            gl.glOrthof((float) orthoLeft, (float) orthoRight, (float) orthoBottom,
                    (float) orthoTop, -this.plot.distance, this.plot.distance);
        } else if (this.plot.orthographic) {
            float aspect3D = this.plot.height == 0
                    ? 1.0f : (float) this.plot.width / (float) this.plot.height;
            float v = 1.9f;
            float xv = v * Math.max(1.0f, aspect3D);
            float yv = v * Math.max(1.0f, 1.0f / aspect3D);
            gl.glOrthof(-xv, xv, -yv, yv,
                    -this.plot.distance, this.plot.distance);
            if (this.plot.stretchToFill) {
                // Stretch-to-fill: override the fixed aspect preserving
                // projection with one that fills the axes position area.
                this.updateStretchProjection(gl);
            }
        } else {
            float near = 0.1f;
            float far = 1000.0f;
            float aspect3D = this.plot.height == 0
                    ? 1.0f : (float) this.plot.width / (float) this.plot.height;
            this.plot.glu.gluPerspective(this.plot.fieldOfView, aspect3D, near, far);
            float z = this.plot.distance * 45.f / this.plot.fieldOfView;
            this.plot.glu.gluLookAt(0.0f, 0.0f, z,
                    0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f);
        }
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glLoadIdentity();
        this.legendSignature = this.legendSignature();
    }

    /**
     * Update the orthographic projection so that the projected 3-D box fills
     * the axes position area (MATLAB stretch-to-fill).
     * <p>
     * The 2-D bounding box of the rotated unit cube is computed from the
     * current camera angles and mapped onto the plot position rectangle. The
     * mapping is recomputed for every frame, so the apparent size of the box
     * changes while the camera rotates, like in MATLAB. When
     * {@link Axes#isStretchToFill()} is {@code false} the caller keeps the
     * fixed aspect preserving projection (MATLAB {@code axis vis3d}).
     * </p>
     *
     * @param gl GL context
     * @return {@code true} when the stretch projection was applied
     */
    public boolean updateStretchProjection(GL2 gl) {
        Rectangle2D parea = this.plot.getPositionArea();
        Rectangle2D rarea = this.plot.renderArea;
        if (this.plot.is2D() || this.dataArea == null
                || parea == null || rarea == null
                || parea.getWidth() <= 0 || parea.getHeight() <= 0
                || rarea.getWidth() <= 0 || rarea.getHeight() <= 0) {
            return false;
        }

        // Camera space bounding box of the unit cube after the same rotations
        // used for the model-view matrix.
        Matrix4f rotation = this.cameraRotation.identity();
        rotation.rotate((float) Math.toRadians(this.plot.angleX), 1.0f, 0.0f, 0.0f);
        rotation.rotate((float) Math.toRadians(this.plot.angleY), 0.0f, 0.0f, 1.0f);
        if (this.plot.headAngle != 0) {
            rotation.rotate((float) Math.toRadians(this.plot.headAngle), 0.0f, 1.0f, 0.0f);
        }

        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        Vector3f corner = this.cameraCorner;
        for (int i = 0; i < 8; i++) {
            corner.set((i & 1) == 0 ? -1.0f : 1.0f,
                    (i & 2) == 0 ? -1.0f : 1.0f,
                    (i & 4) == 0 ? -1.0f : 1.0f);
            rotation.transformPosition(corner);
            minX = Math.min(minX, corner.x);
            maxX = Math.max(maxX, corner.x);
            minY = Math.min(minY, corner.y);
            maxY = Math.max(maxY, corner.y);
        }

        // A small margin keeps the box edges away from the area border.
        final float pad = 1.02f;
        float centerX = (minX + maxX) / 2.0f;
        float centerY = (minY + maxY) / 2.0f;
        float camWidth = (maxX - minX) * pad;
        float camHeight = (maxY - minY) * pad;
        if (camWidth < 1.0e-5f || camHeight < 1.0e-5f) {
            return false;
        }
        float camMinX = centerX - camWidth / 2.0f;
        float camMinY = centerY - camHeight / 2.0f;

        double pw = parea.getWidth();
        double ph = parea.getHeight();
        float vx0 = (float) rarea.getX();
        float vy0 = this.canvasHeight - (float) (rarea.getY() + rarea.getHeight());
        float vw = (float) rarea.getWidth();
        float vh = (float) rarea.getHeight();

        // Map the projected box onto the position rectangle so that the
        // viewport rectangle (which also holds the tick labels) is filled.
        float left = (vx0 - (float) parea.getX() + camMinX * (float) pw / camWidth)
                * camWidth / (float) pw;
        float right = left + vw * camWidth / (float) pw;
        float baseY = this.canvasHeight - (float) (parea.getY() + parea.getHeight());
        float bottom = (vy0 - baseY + camMinY * (float) ph / camHeight)
                * camHeight / (float) ph;
        float top = bottom + vh * camHeight / (float) ph;

        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glLoadIdentity();
        gl.glOrthof(left, right, bottom, top,
                -this.plot.distance, this.plot.distance);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        return true;
    }

    /**
     * Re-run the layout when the visible extent changed since the last reshape.
     * Equal-aspect axes size their plot box from the data extent, so after a
     * zoom/pan the box (and the graph area the mouse handlers use) has to be
     * recomputed, not just the frame.
     *
     * @param drawable GL drawable
     */
    private void checkExtentLayout(GLAutoDrawable drawable) {
        if (this.lastWidth <= 0 || this.lastHeight <= 0) {
            return;
        }
        org.meteoinfo.geometry.Extent e = this.plot.getDrawExtent();
        String sig = e.minX + "," + e.maxX + "," + e.minY + "," + e.maxY
                + "|" + this.plot.getAngleX() + "," + this.plot.getAngleY();
        if (!sig.equals(this.extentSignature)) {
            this.extentSignature = sig;
            this.reshape(drawable, 0, 0, this.lastWidth, this.lastHeight);
        }
    }

    /**
     * Re-run the layout when a legend changed since the last reshape.
     *
     * @param drawable GL drawable
     */
    private void checkLegendLayout(GLAutoDrawable drawable) {
        if (this.lastWidth <= 0 || this.lastHeight <= 0) {
            return;
        }
        String signature = this.legendSignature();
        if (!signature.equals(this.legendSignature)) {
            this.legendSignature = signature;
            this.reshape(drawable, 0, 0, this.lastWidth, this.lastHeight);
        }
    }

    /**
     * Build a signature of the legend properties that affect the layout.
     *
     * @return Signature string
     */
    private String legendSignature() {
        StringBuilder sb = new StringBuilder();
        for (ChartLegend legend : this.plot.legends) {
            sb.append(legend.getPosition()).append('|')
                    .append(legend.getPlotOrientation()).append('|')
                    .append(legend.getShrink()).append('|')
                    .append(legend.getAspect()).append('|')
                    .append(legend.getXShift()).append('|')
                    .append(legend.getYShift()).append('|')
                    .append(legend.getLabel() != null).append('|');
            if (legend instanceof ChartColorBar) {
                ChartColorBar bar = (ChartColorBar) legend;
                sb.append(bar.getTickLabelFont() == null ? 0 : bar.getTickLabelFont().getSize())
                        .append('|')
                        .append(bar.getExtendType()).append('|');
            }
            sb.append(';');
        }
        return sb.toString();
    }
}
