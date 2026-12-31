package org.meteoinfo.chart.axes;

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
import com.jogamp.nativewindow.ScalableSurface;
import com.jogamp.opengl.*;
import com.jogamp.opengl.glu.GLUquadric;
import com.jogamp.opengl.util.awt.TextRenderer;
import com.jogamp.opengl.util.gl2.GLUT;
import com.jogamp.opengl.util.texture.Texture;
import com.jogamp.opengl.util.texture.awt.AWTTextureIO;
import org.joml.*;
import org.meteoinfo.chart.*;
import org.meteoinfo.chart.axis.Axis;
import org.meteoinfo.chart.axis.LogAxis;
import org.meteoinfo.chart.axis.PositionType;
import org.meteoinfo.chart.geo.MapPlot;
import org.meteoinfo.chart.graphic.*;
import org.meteoinfo.chart.graphic.pipe.Pipe;
import org.meteoinfo.chart.graphic.pipe.PipeShape;
import org.meteoinfo.chart.axes.tessellator.TessPolygon;
import org.meteoinfo.chart.plot.PlotOrientation;
import org.meteoinfo.chart.render.jogl.*;
import org.meteoinfo.chart.shape.TextureShape;
import org.meteoinfo.common.*;
import org.meteoinfo.common.colors.ColorMap;
import org.meteoinfo.data.mapdata.webmap.*;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import org.meteoinfo.geometry.*;
import org.meteoinfo.geometry.Point;
import org.meteoinfo.geometry.Polygon;
import org.meteoinfo.geometry.special.Image;
import org.meteoinfo.render.java2d.Draw;
import org.meteoinfo.render.java2d.StringType;
import org.meteoinfo.geometry.colors.BoundaryNorm;
import org.meteoinfo.geometry.colors.ExtendType;
import org.meteoinfo.geometry.colors.LogNorm;
import org.meteoinfo.geometry.colors.Normalize;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.geometry.legend.*;
import org.meteoinfo.geometry.special.*;
import org.meteoinfo.math.meteo.MeteoMath;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.Math;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static com.jogamp.opengl.GL.*;
import static com.jogamp.opengl.GL.GL_TRIANGLE_STRIP;
import static com.jogamp.opengl.GL2ES2.GL_TEXTURE_3D;
import static com.jogamp.opengl.GL2ES2.GL_TEXTURE_WRAP_R;
import static com.jogamp.opengl.GL2ES3.GL_TEXTURE_BASE_LEVEL;

/**
 * OpenGL renderer for a {@link Axes}.
 * <p>
 * The plot owns its data, extents, transforms, layout geometry and styling.
 * This base renderer owns the JOGL lifecycle, viewport/projection setup, the
 * drawing pass order and the default rendering implementations.  Specialized
 * renderers such as EarthAxesRenderer, MapAxesRenderer and PieAxesRenderer
 * override the relevant drawing hooks.  The plot model does not contain
 * rendering implementations.
 */
public class AxesRenderer implements GLEventListener {

    private static final float MIN_2D_AXIS_MARGIN = 90.0f;
    private static final float MIN_2D_TICK_LENGTH = 8.0f;
    private static final float MIN_2D_GRID_GAP = 25.0f;

    protected final Axes plot;
    protected GL2 gl;
    protected GLU glu = new GLU();
    protected final GLUT glut = new GLUT();
    protected TextRenderer textRenderer;
    protected final Map<Graphic, JOGLGraphicRender> renderMap = new HashMap<>();
    protected int viewport[] = new int[4];
    protected float mvmatrix[] = new float[16];
    protected float projmatrix[] = new float[16];
    protected float[] dataMvmatrix = new float[16];
    protected float[] dataProjmatrix = new float[16];
    protected boolean matricesValid;
    protected Matrix4f modelViewMatrix = new Matrix4f();
    protected Matrix4f projectionMatrix = new Matrix4f();
    protected Matrix4f viewProjMatrix = new Matrix4f();
    protected Matrix4f modelViewMatrixR = new Matrix4f();
    /** Cached 2-D MapPlot view used by scale bar / north arrow helpers. */
    private MapPlot overlayMapPlot;
    /** Screen offset applied while free annotations are drawn in full this.viewport. */
    private float textScreenOffsetX = 0f, textScreenOffsetY = 0f;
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
    /** Maximum number of image textures kept in the image texture cache. */
    private static final int MAX_IMAGE_TEXTURES = 16;
    /**
     * Image textures keyed by the image object, in least-recently-used order.
     * Texture objects belong to this renderer's GL context, so the cache is
     * renderer state rather than plot-model state.
     */
    private final Map<BufferedImage, Texture> imageTextureCache =
            new LinkedHashMap<BufferedImage, Texture>(MAX_IMAGE_TEXTURES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<BufferedImage, Texture> eldest) {
                    if (this.size() > MAX_IMAGE_TEXTURES) {
                        Texture t = eldest.getValue();
                        if (t != null) {
                            try {
                                t.destroy(AxesRenderer.this.gl);
                            } catch (Exception e) {
                                //The context may already be gone
                            }
                        }
                        return true;
                    }
                    return false;
                }
            };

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
    /**
     * Drop the cached graphic renderer for a removed graphic.
     */
    void removeGraphicRender(Graphic graphic) {
        this.renderMap.remove(graphic);
    }

    /**
     * Drop all cached graphic renderers.
     */
    void clearGraphicRenders() {
        this.renderMap.clear();
    }

    public Axes getPlot() {
        return this.plot;
    }

    @Override
    public void init(GLAutoDrawable drawable) {
        this.plot.drawable = drawable;
        drawable.getGL().setSwapInterval(1);
        this.updateSurfaceScale(drawable);

        GL2 gl = drawable.getGL().getGL2();
        this.gl = gl;
        this.glu = GLU.createGLU(gl);
        //Textures of a previous context are not valid in the new one
        this.clearImageTextureCache(null);
        Font font = this.plot.xAxis.getTickLabelFont();
        this.updateTextRender(font);

        gl.glEnable(GL2.GL_POINT_SMOOTH);
        gl.glEnable(GL2.GL_DEPTH_TEST);
        gl.glShadeModel(GL2.GL_SMOOTH);
        gl.glDepthFunc(GL2.GL_LEQUAL);
        gl.glHint(GL2.GL_PERSPECTIVE_CORRECTION_HINT, GL2.GL_NICEST);

        this.plot.setPositionArea(new Rectangle2D.Double(0, 0, 1, 1));
    }

    @Override
    public void dispose(GLAutoDrawable drawable) {
        GL2 gl = drawable.getGL().getGL2();
        Program.destroyAllPrograms(gl);
        this.clearImageTextureCache(gl);
        this.plot.alwaysUpdateBuffers = true;
    }

    /**
     * Draw the plot.
     *
     * @param drawable GL drawable
     */
    public void display(GLAutoDrawable drawable) {
        
        this.updateSurfaceScale(drawable);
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

        this.updateTextRender(this.plot.xAxis.getTickLabelFont());

        this.plot.lighting.setPosition(gl);

        gl.glPushMatrix();

        this.modelViewMatrix = new Matrix4f();
        this.modelViewMatrix.rotate((float) Math.toRadians(this.plot.angleX), 1.0f, 0.0f, 0.0f);
        this.modelViewMatrix.rotate((float) Math.toRadians(this.plot.angleY), 0.0f, 0.0f, 1.0f);
        if (this.plot.headAngle != 0) {
            this.modelViewMatrix.rotate((float) Math.toRadians(this.plot.headAngle), 0.0f, 1.0f, 0.0f);
        }
        this.modelViewMatrixR = new Matrix4f(this.modelViewMatrix);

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
        this.modelViewMatrix.scale(scale);
        this.modelViewMatrix.translate(center.negate());

        FloatBuffer fb = Buffers.newDirectFloatBuffer(16);
        
        gl.glLoadMatrixf(this.modelViewMatrix.get(fb));

        if (!this.plot.is2D() && this.plot.stretchToFill && this.plot.orthographic) {
            // Recompute the stretch projection for the current camera angles.
            this.updateStretchProjection(gl);
        }

        this.updateMatrix(gl);
        //Keep the data camera matrices: the ones read back at the end of the
        //frame hold the identity model-view used by the 2-D overlays.
        this.captureDataMatrices();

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
        this.drawBackground(gl);
        if (this.plot.drawBase) {
            this.drawBase(gl);
        }
        if (this.plot.boxed) {
            this.drawBox(gl);
        }

        if (this.plot.clipPlane) {
            this.enableClipPlane(gl);
        }

        //Projection boundary fill (below the map graphics).  MapAxesRenderer
        //overrides this hook; plain axes have no boundary.
        this.drawBoundaryFill(gl);
        this.drawGridLine(gl);
        this.setLight(gl);

        for (int m = 0; m < this.plot.graphics.getNumGraphics(); m++) {
            Graphic graphic = this.plot.graphics.get(m);
            //Dispatch through Axes so plot subclasses can keep custom
            //data-graphics overrides (EarthAxes uses this extension point).
            this.drawGraphics(gl, graphic);
        }

        //Projection boundary line (outline of the projected domain).  This is
        //a MapAxesRenderer hook so the base renderer knows nothing about map
        //axes.
        this.drawBoundary(gl);
        if (this.plot.clipPlane) {
            this.disableClipPlane(gl);
        }
        if (this.plot.lighting.isEnable()) {
            this.plot.lighting.stop(gl);
        }
        if (this.plot.drawBoundingBox) {
            this.drawBoundingBox(gl);
        }

        this.drawAxis(gl);
        this.drawAllZAxis(gl);
        if (this.shouldRedrawFrameAboveData()) {
            //Redraw the 2-D frame above the data graphics: the fills of map
            //layers would otherwise cover the top/right frame sides (the
            //bottom and left sides are redrawn by drawAxis).
            //Polar/pie axes override drawBase/drawBox (background circle,
            //no box): they must not be redrawn above their own data.
            gl.glDepthFunc(GL2.GL_ALWAYS);
            if (this.plot.drawBase) {
                this.drawBase(gl);
            }
            if (this.plot.boxed) {
                this.drawBox(gl);
            }
            gl.glDepthFunc(GL2.GL_LEQUAL);
        }
        this.drawTexts(gl);

        gl.glPopMatrix();
        this.updateMatrix(gl);
        for (ChartLegend legend : this.plot.legends) {
            if (legend instanceof ChartColorBar) {
                ChartColorBar bar = (ChartColorBar) legend;
                this.updateTextRender(bar.getTickLabelFont());
                //Use the legend breaks (colors and hatch styles) whenever the
                //scheme has them; only image style schemes fall back to the
                //color map based colorbar
                boolean imageScheme = bar.getLegendScheme().getShapeType()
                        == org.meteoinfo.geometry.GeometryType.IMAGE;
                if (bar.getLegendScheme().getColorMap() == null
                        || (bar.getLegendScheme().getBreakNum() > 0 && !imageScheme)) {
                    this.drawLegend(gl, bar);
                } else {
                    this.drawColorbar(gl, bar);
                }
            } else {
                this.drawSymbolLegend(gl, legend);
            }
        }

        this.drawTitle();
        this.textRenderer.dispose();
        this.textRenderer = null;

        gl.glFlush();

        if (this.plot.alwaysUpdateBuffers) {
            this.plot.alwaysUpdateBuffers = false;
        }
    }

    /**
     * Lay out the axes without an OpenGL context.  This computes the same
     * plot position, tight inset and render area as {@link #reshape}, and is
     * used by the Java2D renderer and by vector export, where no GL drawable
     * is available.
     *
     * @param width Canvas width
     * @param height Canvas height
     */
    public void layout(int width, int height) {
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
                tight = this.getTightInset(mg, outer);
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
            titleSpace = this.getTitleTopSpace(tg);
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
    }

    @Override
    public void reshape(GLAutoDrawable drawable, int x, int y, int width, int height) {
        this.updateSurfaceScale(drawable);
        this.layout(width, height);
        Rectangle2D renderArea = this.plot.renderArea;
        Rectangle2D dataArea = this.dataArea;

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
            this.glu.gluPerspective(this.plot.fieldOfView, aspect3D, near, far);
            float z = this.plot.distance * 45.f / this.plot.fieldOfView;
            this.glu.gluLookAt(0.0f, 0.0f, z,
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

    protected void drawTriMeshGraphic(GL2 gl, TriMeshGraphic graphic) {
        if (!this.renderMap.containsKey(graphic)) {
            registerRender(graphic, new TriMeshRender(gl, graphic));
        }
        TriMeshRender triMeshRender = (TriMeshRender) this.renderMap.get(graphic);
        triMeshRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
        triMeshRender.setOrthographic(this.plot.orthographic);
        triMeshRender.setLighting(this.plot.lighting);
        triMeshRender.updateMatrix();
        triMeshRender.draw();
    }

    /**
     * Draw a graphic with fixed-function OpenGL for the 2-D display mode.  This
     * path intentionally avoids the 3-D shader renderers: it handles the common
     * planar point, line and polygon graphics directly and keeps a 2-D Axes
     * visually equivalent to a conventional 2-D plot.
     *
     * @param gl GL context
     * @param graphic graphic
     */
    protected void drawGraphics2D(GL2 gl, Graphic graphic) {
        // Keep the specialized 3-D renderers for volume, mesh, isosurface and
        // particle data.  At a top view they still produce the correct
        // top-down projection, whereas the fixed-function 2-D path would only
        // see their child graphics.
        if (graphic instanceof VolumeGraphic
                || graphic instanceof IsosurfaceGraphics
                || graphic instanceof MeshGraphic
                || graphic instanceof ParticleGraphics) {
            drawGraphics(gl, graphic);
            return;
        }
        if (graphic instanceof GraphicCollection) {
            for (Graphic child : ((GraphicCollection) graphic).getGraphics()) {
                drawGraphics2D(gl, child);
            }
            return;
        }
        Geometry geometry = graphic.getGeometry();
        if (geometry == null) {
            return;
        }
        ColorBreak cb = graphic.getLegendBreak();
        switch (geometry.getGeometryType()) {
            case POINT:
            case MULTI_POINT:
                drawPoints2D(gl, geometry.getCoordinates(), cb);
                break;
            case LINESTRING:
            case MULTI_LINESTRING:
                if (geometry instanceof MultiLineString) {
                    for (LineString line : ((MultiLineString) geometry).getPolylines()) {
                        drawLine2D(gl, line.getCoordinates(), cb);
                    }
                } else {
                    drawLine2D(gl, geometry.getCoordinates(), cb);
                }
                break;
            case POLYGON:
            case MULTI_POLYGON:
                if (geometry instanceof MultiPolygon) {
                    for (Polygon polygon : ((MultiPolygon) geometry).getPolygons()) {
                        drawPolygon2D(gl, polygon, cb);
                    }
                } else {
                    drawPolygon2D(gl, (Polygon) geometry, cb);
                }
                break;
            case ARC:
                drawArc(gl, graphic);
                break;
            case CIRCLE:
            case ELLIPSE:
                drawEllipse(gl, graphic);
                break;
            case RECTANGLE:
                drawRectangle(gl, graphic);
                break;
            case TEXT:
                if (geometry instanceof ChartText3D) {
                    boolean textClip = this.beginTextClip(gl);
                    drawText(gl, (ChartText3D) geometry);
                    if (textClip) {
                        gl.glDisable(GL.GL_SCISSOR_TEST);
                    }
                } else if (geometry instanceof ChartText) {
                    drawChartText(gl, (ChartText) geometry);
                }
                break;
            default:
                drawGraphics(gl, graphic);
                break;
        }
    }

    private void drawPoints2D(GL2 gl, List<Coordinate> coordinates, ColorBreak cb) {
        if (coordinates == null || coordinates.isEmpty()) {
            return;
        }
        Color color = cb == null ? Color.BLACK : cb.getColor();
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        float size = cb instanceof PointBreak ? ((PointBreak) cb).getSize() : 5.0f;
        gl.glPointSize(size * this.plot.dpiScale);
        gl.glBegin(GL2.GL_POINTS);
        for (Coordinate coordinate : coordinates) {
            gl.glVertex3f(this.plot.transform.xRender(coordinate.x), this.plot.transform.yRender(coordinate.y), this.plot.transform.zRender(zValue(coordinate.z)));
        }
        gl.glEnd();
    }

    /**
     * Draw the markers belonging to a log-axis line.  The regular LineRender
     * uploads raw data coordinates, so log axes use the fixed-function 2-D
     * path; that path must also draw the markers instead of only the line.
     */
    private void drawLineSymbols2D(GL2 gl, List<Coordinate> coordinates, PolylineBreak pb) {
        int interval = Math.max(1, pb.getSymbolInterval());
        PointStyle style = pb.getSymbolStyle();
        if (style == null) {
            style = PointStyle.CIRCLE;
        }
        Color fill = pb.getSymbolFillColor();
        if (fill == null) {
            fill = pb.getColor();
        }
        Color outline = pb.getSymbolColor();
        if (outline == null) {
            outline = fill;
        }
        float diameter = pb.getSymbolSize() * this.plot.dpiScale;
        for (int i = 0; i < coordinates.size(); i += interval) {
            Coordinate p = coordinates.get(i);
            float x = this.plot.transform.xRender(p.x);
            float y = this.plot.transform.yRender(p.y);
            float z = this.plot.transform.zRender(zValue(p.z));
            if (style == PointStyle.CIRCLE) {
                float radius = diameter * 0.5f;
                float rx = this.screenLengthToData(x, y, 1.0f, 0.0f, radius);
                float ry = this.screenLengthToData(x, y, 0.0f, 1.0f, radius);
                int segments = 24;
                if (pb.isFillSymbol() && fill != null) {
                    float[] rgba = fill.getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glBegin(GL2.GL_TRIANGLE_FAN);
                    gl.glVertex3f(x, y, z);
                    for (int j = 0; j <= segments; j++) {
                        double angle = 2.0 * Math.PI * j / segments;
                        gl.glVertex3f(x + (float) Math.cos(angle) * rx,
                                y + (float) Math.sin(angle) * ry, z);
                    }
                    gl.glEnd();
                }
                if (pb.isDrawSymbolOutline() && outline != null) {
                    float[] rgba = outline.getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(Math.max(1.0f, this.plot.dpiScale));
                    gl.glBegin(GL2.GL_LINE_LOOP);
                    for (int j = 0; j < segments; j++) {
                        double angle = 2.0 * Math.PI * j / segments;
                        gl.glVertex3f(x + (float) Math.cos(angle) * rx,
                                y + (float) Math.sin(angle) * ry, z);
                    }
                    gl.glEnd();
                }
            } else {
                //Other point styles are still rendered as intentionally
                //screen-sized symbols; the regular point path supplies the
                //shape coverage for those less common log-line markers.
                Color c = pb.isFillSymbol() && fill != null ? fill : outline;
                if (c == null) {
                    continue;
                }
                float[] rgba = c.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glPointSize(Math.max(1.0f, diameter));
                boolean pointSmooth = gl.glIsEnabled(GL2.GL_POINT_SMOOTH);
                gl.glEnable(GL2.GL_POINT_SMOOTH);
                gl.glBegin(GL2.GL_POINTS);
                gl.glVertex3f(x, y, z);
                gl.glEnd();
                if (!pointSmooth) {
                    gl.glDisable(GL2.GL_POINT_SMOOTH);
                }
            }
        }
    }

    private void drawLine2D(GL2 gl, List<Coordinate> coordinates, ColorBreak cb) {
        if (coordinates == null || coordinates.size() < 2) {
            return;
        }
        
        Color color = cb == null ? Color.BLACK : cb.getColor();
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        float width = cb instanceof PolylineBreak ? ((PolylineBreak) cb).getWidth() : 1.0f;
        gl.glLineWidth(Math.max(1.0f, width) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_STRIP);
        for (Coordinate coordinate : coordinates) {
            gl.glVertex3f(this.plot.transform.xRender(coordinate.x), this.plot.transform.yRender(coordinate.y), this.plot.transform.zRender(zValue(coordinate.z)));
        }
        gl.glEnd();
        if (cb instanceof PolylineBreak) {
            PolylineBreak pb = (PolylineBreak) cb;
            if (pb.isDrawSymbol()) {
                this.drawLineSymbols2D(gl, coordinates, pb);
            }
        }
    }

    private void drawPolygon2D(GL2 gl, Polygon polygon, ColorBreak cb) {
        List<Coordinate> coordinates = polygon.getCoordinates();
        if (coordinates == null || coordinates.size() < 3) {
            return;
        }
        Color color = cb == null ? Color.BLACK : cb.getColor();
        float[] rgba = color.getRGBComponents(null);
        boolean fill = !(cb instanceof PolygonBreak) || ((PolygonBreak) cb).isDrawFill();
        if (fill) {
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_POLYGON);
            for (Coordinate coordinate : coordinates) {
                gl.glVertex3f(this.plot.transform.xRender(coordinate.x), this.plot.transform.yRender(coordinate.y), this.plot.transform.zRender(zValue(coordinate.z)));
            }
            gl.glEnd();
        }
        if (cb instanceof PolygonBreak && !((PolygonBreak) cb).isDrawOutline()) {
            return;
        }
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_LOOP);
        for (Coordinate coordinate : coordinates) {
            gl.glVertex3f(this.plot.transform.xRender(coordinate.x), this.plot.transform.yRender(coordinate.y), this.plot.transform.zRender(zValue(coordinate.z)));
        }
        gl.glEnd();
    }

    /**
     * Draw an arc (pie, chord or open) graphic. The arc is tessellated into
     * line segments so it can be rendered by the same fixed-function path as
     * the other 2-D polygon graphics.
     *
     * @param gl GL context
     * @param graphic Arc graphic
     */
    private void drawArc(GL2 gl, Graphic graphic) {
        Geometry geometry = graphic.getGeometry();
        if (!(geometry instanceof Arc)) {
            return;
        }
        Arc arc = (Arc) geometry;
        ColorBreak cb = graphic.getLegendBreak();
        PolygonBreak pb = cb instanceof PolygonBreak ? (PolygonBreak) cb : null;
        Coordinate center = arc.getCenter();
        double a = arc.getA();
        double b = arc.getB();
        float startAngle = arc.getStartAngle();
        float sweepAngle = arc.getSweepAngle();
        if (sweepAngle == 0) {
            sweepAngle = 360;
        }
        int segments = Math.max(2, (int) Math.ceil(Math.abs(sweepAngle) / 2.0));
        if (segments > 360) {
            segments = 360;
        }
        float rotation = (float) Math.toRadians(arc.getAngle());
        float cos = (float) Math.cos(rotation);
        float sin = (float) Math.sin(rotation);
        List<Coordinate> points = new ArrayList<>();
        for (int i = 0; i <= segments; i++) {
            double theta = Math.toRadians(startAngle + (double) sweepAngle * i / segments);
            double px = a * Math.cos(theta);
            double py = b * Math.sin(theta);
            double x = px * cos - py * sin;
            double y = px * sin + py * cos;
            points.add(new Coordinate(center.x + x, center.y + y));
        }
        int closure = arc.getClosure();
        float centerZ = zValue(center.z);
        if (closure != Arc2D.OPEN && (pb == null || pb.isDrawFill())) {
            Color fillColor = cb != null && cb.getColor() != null ? cb.getColor() : Color.CYAN;
            float[] rgba = fillColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLE_FAN);
            if (closure == Arc2D.PIE) {
                gl.glVertex3f(this.plot.transform.xRender(center.x), this.plot.transform.yRender(center.y),
                        this.plot.transform.zRender(centerZ));
                for (Coordinate p : points) {
                    gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                            this.plot.transform.zRender(zValue(p.z)));
                }
            } else {
                for (Coordinate p : points) {
                    gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                            this.plot.transform.zRender(zValue(p.z)));
                }
            }
            gl.glEnd();
        }
        if (pb == null || pb.isDrawOutline()) {
            Color outlineColor = pb != null && pb.getOutlineColor() != null
                    ? pb.getOutlineColor() : Color.BLACK;
            float[] rgba = outlineColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb != null ? pb.getOutlineSize() : 1.0f) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (Coordinate p : points) {
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                        this.plot.transform.zRender(zValue(p.z)));
            }
            if (closure == Arc2D.PIE) {
                gl.glVertex3f(this.plot.transform.xRender(center.x), this.plot.transform.yRender(center.y),
                        this.plot.transform.zRender(centerZ));
                gl.glVertex3f(this.plot.transform.xRender(points.get(0).x),
                        this.plot.transform.yRender(points.get(0).y),
                        this.plot.transform.zRender(zValue(points.get(0).z)));
            } else if (closure == Arc2D.CHORD) {
                gl.glVertex3f(this.plot.transform.xRender(points.get(0).x),
                        this.plot.transform.yRender(points.get(0).y),
                        this.plot.transform.zRender(zValue(points.get(0).z)));
            }
            gl.glEnd();
        }
    }

    /**
     * Draw a circle or ellipse graphic.
     *
     * @param gl GL context
     * @param graphic Circle or ellipse graphic
     */
    private void drawEllipse(GL2 gl, Graphic graphic) {
        Geometry geometry = graphic.getGeometry();
        Coordinate center;
        double a, b;
        float rotation = 0;
        if (geometry instanceof Circle) {
            Circle circle = (Circle) geometry;
            center = circle.getCenter();
            a = circle.getRadius();
            b = a;
        } else if (geometry instanceof Ellipse) {
            Ellipse ellipse = (Ellipse) geometry;
            center = ellipse.getCenter();
            a = ellipse.getA();
            b = ellipse.getB();
            rotation = (float) Math.toRadians(ellipse.getAngle());
        } else {
            return;
        }
        ColorBreak cb = graphic.getLegendBreak();
        PolygonBreak pb = cb instanceof PolygonBreak ? (PolygonBreak) cb : null;
        int segments = 72;
        float cos = (float) Math.cos(rotation);
        float sin = (float) Math.sin(rotation);
        List<Coordinate> points = new ArrayList<>();
        for (int i = 0; i <= segments; i++) {
            double theta = 2.0 * Math.PI * i / segments;
            double px = a * Math.cos(theta);
            double py = b * Math.sin(theta);
            double x = px * cos - py * sin;
            double y = px * sin + py * cos;
            points.add(new Coordinate(center.x + x, center.y + y));
        }
        float centerZ = zValue(center.z);
        if (pb == null || pb.isDrawFill()) {
            Color fillColor = cb != null && cb.getColor() != null ? cb.getColor() : Color.CYAN;
            float[] rgba = fillColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLE_FAN);
            gl.glVertex3f(this.plot.transform.xRender(center.x), this.plot.transform.yRender(center.y),
                    this.plot.transform.zRender(centerZ));
            for (Coordinate p : points) {
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                        this.plot.transform.zRender(zValue(p.z)));
            }
            gl.glEnd();
        }
        if (pb == null || pb.isDrawOutline()) {
            Color outlineColor = pb != null && pb.getOutlineColor() != null
                    ? pb.getOutlineColor() : Color.BLACK;
            float[] rgba = outlineColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb != null ? pb.getOutlineSize() : 1.0f) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            for (Coordinate p : points) {
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                        this.plot.transform.zRender(zValue(p.z)));
            }
            gl.glEnd();
        }
    }

    /**
     * Draw a rectangle graphic.
     *
     * @param gl GL context
     * @param graphic Rectangle graphic
     */
    private void drawRectangle(GL2 gl, Graphic graphic) {
        Geometry geometry = graphic.getGeometry();
        if (!(geometry instanceof org.meteoinfo.geometry.special.Rectangle)) {
            return;
        }
        org.meteoinfo.geometry.special.Rectangle rectangle
                = (org.meteoinfo.geometry.special.Rectangle) geometry;
        List<Coordinate> coordinates = rectangle.getCoordinates();
        if (coordinates == null || coordinates.size() < 4) {
            return;
        }
        ColorBreak cb = graphic.getLegendBreak();
        PolygonBreak pb = cb instanceof PolygonBreak ? (PolygonBreak) cb : null;
        double angle = Math.toRadians(rectangle.getAngle());
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Coordinate origin = coordinates.get(0);
        List<Coordinate> points = new ArrayList<>();
        for (Coordinate p : coordinates) {
            double dx = p.x - origin.x;
            double dy = p.y - origin.y;
            points.add(new Coordinate(origin.x + dx * cos - dy * sin,
                    origin.y + dx * sin + dy * cos));
        }
        if (pb == null || pb.isDrawFill()) {
            Color fillColor = cb != null && cb.getColor() != null ? cb.getColor() : Color.CYAN;
            float[] rgba = fillColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLE_FAN);
            for (Coordinate p : points) {
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                        this.plot.transform.zRender(zValue(p.z)));
            }
            gl.glEnd();
        }
        if (pb == null || pb.isDrawOutline()) {
            Color outlineColor = pb != null && pb.getOutlineColor() != null
                    ? pb.getOutlineColor() : Color.BLACK;
            float[] rgba = outlineColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb != null ? pb.getOutlineSize() : 1.0f) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            for (Coordinate p : points) {
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                        this.plot.transform.zRender(zValue(p.z)));
            }
            gl.glEnd();
        }
    }

    private static float zValue(double z) {
        return Double.isNaN(z) ? 0.0f : (float) z;
    }

    /**
     * Get the extent used to clip screen space point and line symbols.
     *
     * @return Clip extent
     */
    protected Extent getClipExtent() {
        return this.plot.axesExtent;
    }

    /**
     * Register a graphic renderer and apply the current DPI scale.
     *
     * @param graphic Graphic
     * @param render Renderer
     * @return The renderer
     */
    private JOGLGraphicRender registerRender(Graphic graphic, JOGLGraphicRender render) {
        render.setDpiScale(this.plot.dpiScale);
        this.renderMap.put(graphic, render);
        return render;
    }

    /**
     * Draw an arrow line graphic (line + arrow head at its end).
     *
     * @param gl GL context
     * @param graphic Graphic with an ArrowLineBreak
     */
    private void drawArrowLineGraphic(GL2 gl, Graphic graphic) {
        ArrowLineBreak alb = (ArrowLineBreak) graphic.getLegendBreak();
        Color lineColor = alb.getColor() != null ? alb.getColor() : Color.BLACK;
        float[] rgba = lineColor.getRGBComponents(null);
        Color fillColor = alb.getArrowFillColor() != null
                ? alb.getArrowFillColor() : lineColor;
        float[] frgba = fillColor.getRGBComponents(null);
        float headLengthPix = Math.max(4.0f, alb.getArrowHeadLength()) * this.plot.dpiScale;
        float headWidthPix = Math.max(3.0f, alb.getArrowHeadWidth()) * this.plot.dpiScale;
        float overhang = alb.getArrowOverhang();
        java.util.List<LineString> geoms = new ArrayList<>();
        Geometry geom = graphic.getGeometry();
        if (geom instanceof MultiLineString) {
            geoms.addAll(((MultiLineString) geom).getPolylines());
        } else if (geom instanceof LineString) {
            geoms.add((LineString) geom);
        }
        for (LineString line : geoms) {
            java.util.List<Coordinate> coords = line.getCoordinates();
            if (coords == null || coords.size() < 2) {
                continue;
            }
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, alb.getWidth()) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (Coordinate c : coords) {
                gl.glVertex3f(this.plot.transform.xRender((float) c.x),
                        this.plot.transform.yRender((float) c.y), 0.0f);
            }
            gl.glEnd();

            Coordinate p0 = coords.get(coords.size() - 2);
            Coordinate p1 = coords.get(coords.size() - 1);
            float x0 = this.plot.transform.xRender((float) p0.x);
            float y0 = this.plot.transform.yRender((float) p0.y);
            float x1 = this.plot.transform.xRender((float) p1.x);
            float y1 = this.plot.transform.yRender((float) p1.y);
            float dx = x1 - x0;
            float dy = y1 - y0;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1.0e-9f) {
                continue;
            }
            dx /= len;
            dy /= len;
            float hl = this.screenLengthToData(x1, y1, dx, dy, headLengthPix);
            float hw = this.screenLengthToData(x1, y1, -dy, dx, headWidthPix);
            // Arrow tip stays exactly on the target point; overhang only sweeps
            // the barbs backwards (matplotlib-style)
            float tipX = x1;
            float tipY = y1;
            // overhang sweeps the barbs backwards; overhang == 1 means the
            // head is not filled at all (matplotlib semantics): only the two
            // barb lines are drawn.
            boolean openHead = overhang >= 1.0f;
            float backScale = openHead ? 1.0f : (1.0f + overhang);
            float baseX = tipX - dx * hl * backScale;
            float baseY = tipY - dy * hl * backScale;
            float px = -dy * hw * 0.5f;
            float py = dx * hw * 0.5f;
            if (openHead) {
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(tipX, tipY, 0.0f);
                gl.glVertex3f(baseX + px, baseY + py, 0.0f);
                gl.glVertex3f(tipX, tipY, 0.0f);
                gl.glVertex3f(baseX - px, baseY - py, 0.0f);
                gl.glEnd();
            } else {
                gl.glColor4f(frgba[0], frgba[1], frgba[2], frgba[3]);
                gl.glBegin(GL2.GL_POLYGON);
                gl.glVertex3f(tipX, tipY, 0.0f);
                gl.glVertex3f(baseX + px, baseY + py, 0.0f);
                gl.glVertex3f(baseX - px, baseY - py, 0.0f);
                gl.glEnd();
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glBegin(GL2.GL_LINE_LOOP);
                gl.glVertex3f(tipX, tipY, 0.0f);
                gl.glVertex3f(baseX + px, baseY + py, 0.0f);
                gl.glVertex3f(baseX - px, baseY - py, 0.0f);
                gl.glEnd();
            }
        }
    }

    /**
     * Whether a polygon graphic collection contains a graphic using a hatch
     * fill style.
     *
     * @param gc Graphic collection
     * @return True when at least one child uses a hatch style
     */
    private boolean hasHatchStyle(GraphicCollection gc) {
        for (Graphic g : gc.getGraphics()) {
            ColorBreak cb = g.getLegendBreak();
            if (cb instanceof PolygonBreak && ((PolygonBreak) cb).isUsingHatchStyle()) {
                return true;
            }
        }
        return false;
    }

    protected void drawGraphics(GL2 gl, Graphic graphic) {
        //Masked graphics (Graphic.setClipGraphic, set by masklayer): draw the
        //mask into the stencil buffer and clip the graphic to it.
        if (!graphic.isClip()) {
            this.drawGraphicsInternal(gl, graphic);
            return;
        }
        this.beginClipGraphic(gl, graphic.getClipGraphic());
        this.drawGraphicsInternal(gl, graphic);
        this.endClipGraphic(gl);
    }

    /**
     * Fill the clip graphic (polygons) into the stencil buffer, so the masked
     * graphic is drawn only inside it.
     */
    private void beginClipGraphic(GL2 gl, Graphic clipGraphic) {
        gl.glEnable(GL.GL_STENCIL_TEST);
        gl.glClearStencil(0);
        gl.glClear(GL.GL_STENCIL_BUFFER_BIT);
        gl.glColorMask(false, false, false, false);
        gl.glDepthMask(false);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glDisable(GL2.GL_POLYGON_OFFSET_FILL);
        gl.glStencilFunc(GL.GL_ALWAYS, 1, 0xFF);
        gl.glStencilOp(GL.GL_KEEP, GL.GL_KEEP, GL.GL_REPLACE);
        this.drawClipMask(gl, clipGraphic);
        gl.glColorMask(true, true, true, true);
        gl.glDepthMask(true);
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glStencilFunc(GL.GL_EQUAL, 1, 0xFF);
        gl.glStencilOp(GL.GL_KEEP, GL.GL_KEEP, GL.GL_KEEP);
    }

    private void endClipGraphic(GL2 gl) {
        gl.glDisable(GL.GL_STENCIL_TEST);
    }

    /**
     * Draw the polygon children of a clip graphic into the stencil buffer.
     */
    private void drawClipMask(GL2 gl, Graphic graphic) {
        if (graphic == null) {
            return;
        }
        if (graphic instanceof GraphicCollection) {
            GraphicCollection gc = (GraphicCollection) graphic;
            for (int i = 0; i < gc.getNumGraphics(); i++) {
                this.drawClipMask(gl, gc.getGraphicN(i));
            }
            return;
        }
        Geometry geom = graphic.getGeometry();
        if (geom instanceof Polygon) {
            this.drawClipPolygon(gl, (Polygon) geom);
        } else if (geom instanceof MultiPolygon) {
            for (Polygon poly : ((MultiPolygon) geom).getPolygons()) {
                this.drawClipPolygon(gl, poly);
            }
        }
    }

    private void drawClipPolygon(GL2 gl, Polygon poly) {
        try {
            TessPolygon tessPolygon = new TessPolygon(poly);
            gl.glBegin(GL2.GL_TRIANGLES);
            for (Triangle triangle : tessPolygon.getTriangles()) {
                for (Vector3f p : triangle.getPoints()) {
                    gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y),
                            this.plot.transform.zRender(p.z));
                }
            }
            gl.glEnd();
        } catch (Exception e) {
            //Ignore malformed polygons in the mask
        }
    }

    protected void drawGraphicsInternal(GL2 gl, Graphic graphic) {
        if (graphic instanceof WebMapImage) {
            this.drawWebMap(gl, (WebMapImage) graphic);
            return;
        }
        if (graphic.getLegendBreak() instanceof ArrowLineBreak
                && !(graphic.getLegendBreak() instanceof StreamlineBreak)) {
            this.drawArrowLineGraphic(gl, graphic);
            return;
        }
        // With logarithmic axes the line renderer (which uploads raw data
        // coordinates) cannot be used; the fixed-function 2-D path already
        // converts coordinates to the render (logarithmic) space.
        if (graphic instanceof LinealGraphic) {
                    }
        if (this.plot.is2D() && graphic instanceof LinealGraphic
                && (this.plot.transform.isXLog() || this.plot.transform.isYLog() || this.plot.transform.isZLog())) {
            this.drawGraphics2D(gl, graphic);
            return;
        }
        boolean lightEnabled = this.plot.lighting.isEnable();
        if (graphic instanceof GraphicCollection) {
            if (lightEnabled && !((GraphicCollection)graphic).isUsingLight()) {
                this.plot.lighting.stop(gl);
            }
        }

        if (graphic instanceof PolygonalGraphic) {
            PolygonalGraphic polygonalGraphic = (PolygonalGraphic) graphic;
            //A merged polygon collection uses per-vertex colors, so a hatch
            //style can only be applied per graphic: draw such collections
            //child by child.
            if (polygonalGraphic instanceof GraphicCollection
                    && this.hasHatchStyle((GraphicCollection) polygonalGraphic)) {
                for (Graphic child : ((GraphicCollection) polygonalGraphic).getGraphics()) {
                    this.drawGraphics(gl, child);
                }
            } else {
                if (!this.renderMap.containsKey(graphic)) {
                    if (polygonalGraphic.getLineVertex() == null) {
                        polygonalGraphic.updateLineVertex();
                    }
                    if (polygonalGraphic.isFill()) {
                        if (polygonalGraphic.isTessellateDirty()) {
                            polygonalGraphic.tessellate();
                        }
                    }
                    registerRender(graphic, new PolygonRender(gl, polygonalGraphic));
                }
                PolygonRender polygonRender = (PolygonRender) this.renderMap.get(graphic);
                polygonRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                polygonRender.setOrthographic(this.plot.orthographic);
                polygonRender.setLighting(this.plot.lighting);
                polygonRender.updateMatrix();
                polygonRender.setRotateModelView(this.modelViewMatrixR);
                polygonRender.draw();
            }
        } else if (graphic instanceof LinealGraphic) {
            LinealGraphic linealGraphic = (LinealGraphic) graphic;
            if (graphic.getGraphicN(0).getGeometry() instanceof PipeShape) {
                if (!this.renderMap.containsKey(graphic)) {
                    if (linealGraphic.getVertexPosition() == null) {
                        linealGraphic.updateVertex();
                    }
                    registerRender(graphic, new PipeRender(gl, (LinealGraphic) graphic));
                }
                PipeRender pipeRender = (PipeRender) this.renderMap.get(graphic);
                pipeRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                pipeRender.setOrthographic(this.plot.orthographic);
                pipeRender.setLighting(this.plot.lighting);
                pipeRender.updateMatrix();
                pipeRender.setRotateModelView(this.modelViewMatrixR);
                pipeRender.draw();
            } else if (this.plot.is2D() && graphic.getLegendBreak() instanceof PolylineBreak
                    && isFrontStyle(((PolylineBreak) graphic.getLegendBreak()).getStyle())) {
                //Weather front line styles (cold_front, warm_front, occluded_front,
                //stationary_front) need their own line color and symbols
                this.drawFrontLineGraphic(gl, linealGraphic,
                        ((PolylineBreak) graphic.getLegendBreak()).getStyle());
            } else {
                if (!this.renderMap.containsKey(graphic)) {
                    if (linealGraphic.getVertexPosition() == null) {
                        linealGraphic.updateVertex();
                    }
                    registerRender(graphic, new LineRender(gl, (LinealGraphic) graphic));
                }
                LineRender lineRender = (LineRender) this.renderMap.get(graphic);
                lineRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                lineRender.setOrthographic(this.plot.orthographic);
                lineRender.setLighting(this.plot.lighting);
                lineRender.setClipExtent(this.plot.clipPlane ? this.getClipExtent() : null);
                lineRender.updateMatrix();
                lineRender.setRotateModelView(this.modelViewMatrixR);
                lineRender.draw();
            }
        } else if (graphic instanceof PuntalGraphic) {
            if (!this.renderMap.containsKey(graphic)) {
                registerRender(graphic, new PointRender(gl, (PuntalGraphic) graphic));
            }
            PointRender pointRender = (PointRender) this.renderMap.get(graphic);
            pointRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
            pointRender.setOrthographic(this.plot.orthographic);
            pointRender.setLighting(this.plot.lighting);
            pointRender.setClipExtent(this.plot.clipPlane ? this.getClipExtent() : null);
            pointRender.updateMatrix();
            pointRender.setRotateModelView(this.modelViewMatrixR);
            pointRender.draw();
        } else if (graphic instanceof ModelGraphic) {
            if (!this.renderMap.containsKey(graphic)) {
                registerRender(graphic, new ModelRender(gl, (ModelGraphic) graphic));
            }
            ModelRender modelRender = (ModelRender) this.renderMap.get(graphic);
            modelRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
            modelRender.setOrthographic(this.plot.orthographic);
            modelRender.setLighting(this.plot.lighting);
            modelRender.updateMatrix();
            modelRender.setRotateModelView(this.modelViewMatrixR);
            modelRender.draw();
        } else if (graphic instanceof MeshGraphic) {
            if (!this.renderMap.containsKey(graphic)) {
                registerRender(graphic, new MeshRender(gl, (MeshGraphic) graphic));
            }
            MeshRender meshRender = (MeshRender) this.renderMap.get(graphic);
            meshRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
            meshRender.setOrthographic(this.plot.orthographic);
            meshRender.setLighting(this.plot.lighting);
            meshRender.updateMatrix();
            meshRender.draw();
        } else if (graphic instanceof ParticleGraphics) {
            if (!this.renderMap.containsKey(graphic)) {
                registerRender(graphic, new ParticleRender(gl, (ParticleGraphics) graphic));
            }
            ParticleRender particleRender = (ParticleRender) this.renderMap.get(graphic);
            particleRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
            particleRender.setOrthographic(this.plot.orthographic);
            particleRender.setLighting(this.plot.lighting);
            particleRender.updateMatrix();
            particleRender.draw();
        } else if (graphic instanceof VolumeGraphic) {
            try {
                if (this.plot.clipPlane)
                    this.disableClipPlane(gl);
                if (!this.renderMap.containsKey(graphic)) {
                    registerRender(graphic, new VolumeRender(gl, (VolumeGraphic) graphic));
                }
                VolumeRender volumeRender = (VolumeRender) this.renderMap.get(graphic);
                volumeRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                volumeRender.setOrthographic(this.plot.orthographic);
                volumeRender.updateMatrix();
                volumeRender.draw();
                if (this.plot.clipPlane)
                    this.enableClipPlane(gl);
            } catch (Exception e) {
                e.printStackTrace();
            }
        } else {
            boolean isDraw = true;
            if (graphic instanceof GraphicCollection) {
                if (graphic.getNumGraphics() == 0) {
                    isDraw = false;
                } else {
                    GraphicCollection gg = (GraphicCollection) graphic;
                    if (gg.isAllQuads()) {
                        this.drawQuadsPolygons(gl, gg);
                        isDraw = false;
                    } else if (gg.isAllTriangle()) {
                        this.drawTrianglePolygons(gl, gg);
                        isDraw = false;
                    }
                }
            }
            if (isDraw) {
                switch (graphic.getGraphicN(0).getShapeType()) {
                    /*case POINT:
                    case MULTI_POINT:
                        if (!this.renderMap.containsKey(graphic)) {
                            registerRender(graphic, new PointRender(gl, (GraphicCollection) graphic));
                        }
                        PointRender pointRender = (PointRender) this.renderMap.get(graphic);
                        pointRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                        pointRender.setOrthographic(this.plot.orthographic);
                        pointRender.setLighting(this.plot.lighting);
                        pointRender.updateMatrix();
                        pointRender.setRotateModelView(this.modelViewMatrixR);
                        pointRender.draw();
                        break;*/
                    /*case LINESTRING:
                    case MULTI_LINESTRING:
                        if (graphic.getGraphicN(0).getGeometry() instanceof PipeShape) {
                            if (!this.renderMap.containsKey(graphic)) {
                                this.renderMap.put(graphic, new PipeRender(gl, (GraphicCollection) graphic));
                            }
                            PipeRender pipeRender = (PipeRender) this.renderMap.get(graphic);
                            pipeRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                            pipeRender.setOrthographic(this.plot.orthographic);
                            pipeRender.setLighting(this.plot.lighting);
                            pipeRender.updateMatrix();
                            pipeRender.setRotateModelView(this.modelViewMatrixR);
                            pipeRender.draw();
                        } else {
                            if (!this.renderMap.containsKey(graphic)) {
                                this.renderMap.put(graphic, new LineRender(gl, (GraphicCollection) graphic));
                            }
                            LineRender lineRender = (LineRender) this.renderMap.get(graphic);
                            lineRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                            lineRender.setOrthographic(this.plot.orthographic);
                            lineRender.setLighting(this.plot.lighting);
                            lineRender.updateMatrix();
                            lineRender.setRotateModelView(this.modelViewMatrixR);
                            lineRender.draw();
                        }
                        break;*/
                    /*case POLYGON:
                    case MULTI_POLYGON:
                        if (!this.renderMap.containsKey(graphic)) {
                            this.renderMap.put(graphic, new PolygonRender(gl, (PolygonGraphicCollection) graphic));
                        }
                        PolygonRender polygonRender = (PolygonRender) this.renderMap.get(graphic);
                        polygonRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                        polygonRender.setOrthographic(this.plot.orthographic);
                        polygonRender.setLighting(this.plot.lighting);
                        polygonRender.updateMatrix();
                        polygonRender.setRotateModelView(this.modelViewMatrixR);
                        polygonRender.draw();
                        break;*/
                    case LINESTRING:
                    case MULTI_LINESTRING:
                        if (graphic.getGraphicN(0).getGeometry() instanceof PipeShape) {
                            this.drawPipe(gl, graphic);
                        } else if (graphic instanceof GraphicCollection
                                && graphic.getNumGraphics() > 1) {
                            //Error bar collections mix the data line with cap
                            //line strings: draw each child separately so the
                            //caps are rendered with the right orientation
                            GraphicCollection lgc = (GraphicCollection) graphic;
                            for (int i = 0; i < lgc.getNumGraphics(); i++) {
                                Graphic child = lgc.getGraphicN(i);
                                ColorBreak lcb = child.getLegendBreak();
                                boolean isStreamline = lcb instanceof StreamlineBreak
                                        || (lcb instanceof ColorBreakCollection
                                                && ((ColorBreakCollection) lcb).size() > 0
                                                && ((ColorBreakCollection) lcb).get(0) instanceof StreamlineBreak);
                                if (isStreamline) {
                                    this.drawStreamline(gl, child);
                                } else if (child.getGeometry() instanceof CapLineString) {
                                    this.drawCapLineString(gl, child);
                                } else if (child.getGeometry() instanceof MultiLineString
                                        || child.getGeometry() instanceof LineString) {
                                    this.drawLineStringWithSymbols(gl, child);
                                } else {
                                    this.drawGraphic(gl, child);
                                }
                            }
                        } else if (graphic.getLegendBreak() instanceof StreamlineBreak) {
                            this.drawStreamline(gl, graphic);
                        } else {
                            this.drawLineString(gl, graphic);
                        }
                        break;
                    case WIND_ARROW:
                        if (graphic instanceof GraphicCollection
                                && graphic.getGraphicN(0).getGeometry() instanceof WindArrow3D) {
                            if (!this.renderMap.containsKey(graphic)) {
                                registerRender(graphic, new QuiverRender(gl, (GraphicCollection) graphic));
                            }
                            QuiverRender quiverRender = (QuiverRender) this.renderMap.get(graphic);
                            quiverRender.setTransform(this.plot.transform, this.plot.alwaysUpdateBuffers);
                            quiverRender.setOrthographic(this.plot.orthographic);
                            quiverRender.setLighting(this.plot.lighting);
                            quiverRender.updateMatrix();
                            quiverRender.setRotateModelView(this.modelViewMatrixR);
                            quiverRender.draw();
                        } else {
                            //2-D wind arrows (and single clipped arrows) are
                            //drawn as fixed-function screen size arrows
                            for (int i = 0; i < graphic.getNumGraphics(); i++) {
                                this.drawWindArrow(gl, graphic.getGraphicN(i));
                            }
                        }
                        break;
                    default:
                        BarBreak barBreak = graphic.getLegendBreak() instanceof BarBreak
                                ? (BarBreak) graphic.getLegendBreak() : null;
                        for (int i = 0; i < graphic.getNumGraphics(); i++) {
                            Graphic gg = graphic.getGraphicN(i);
                            if (gg instanceof TriMeshGraphic) {
                                this.drawTriMeshGraphic(gl, (TriMeshGraphic) gg);
                            } else if (barBreak != null
                                    && gg.getGeometry() instanceof MultiLineString
                                    && gg.getNumPoints() == 2) {
                                this.drawBarErrorBar(gl, gg, barBreak);
                            } else if (gg.getGeometry() instanceof MultiLineString
                                    || gg.getGeometry() instanceof LineString) {
                                this.drawLineString(gl, gg);
                            } else {
                                this.drawGraphic(gl, gg);
                            }
                        }
                        break;
                }
            }
        }

        if (graphic instanceof GraphicCollection) {
            this.drawCollectionLabels(gl, (GraphicCollection) graphic);
            if (lightEnabled && !((GraphicCollection)graphic).isUsingLight()) {
                this.plot.lighting.start(gl);
            }
        }
    }

    protected void drawGraphic(GL2 gl, Graphic graphic) {
        Geometry shape = graphic.getGraphicN(0).getGeometry();
        // A collection may mix geometry types (e.g. box plots: boxes, median/
        // whisker lines and outlier points).  The fast batch renderers only
        // handle a single type, so draw such collections child by child.
        if (graphic instanceof GraphicCollection) {
            GraphicCollection gc = (GraphicCollection) graphic;
            if (gc.getNumGraphics() > 1) {
                GeometryType firstType = gc.getGraphicN(0).getGeometry().getGeometryType();
                boolean mixed = false;
                for (int i = 1; i < gc.getNumGraphics(); i++) {
                    if (gc.getGraphicN(i).getGeometry().getGeometryType() != firstType) {
                        mixed = true;
                        break;
                    }
                }
                if (mixed) {
                    for (Graphic child : gc.getGraphics()) {
                        Geometry cg = child.getGeometry();
                        if (cg instanceof MultiLineString || cg instanceof LineString) {
                            this.drawLineString(gl, child);
                        } else {
                            this.drawGraphic(gl, child);
                        }
                    }
                    return;
                }
            }
        }
        switch (shape.getGeometryType()) {
            case POINT:
            case MULTI_POINT:
                this.drawPoint(gl, graphic);
                break;
            case TEXT:
                if (this.plot.clipPlane)
                    this.disableClipPlane(gl);
                if (shape instanceof ChartText3D) {
                    boolean textClip = this.beginTextClip(gl);
                    this.drawText(gl, (ChartText3D) shape);
                    if (textClip) {
                        gl.glDisable(GL.GL_SCISSOR_TEST);
                    }
                } else if (shape instanceof ChartText) {
                    //Plain chart texts (pie labels) are drawn without the data
                    //area scissor so labels outside the pie stay visible.
                    this.drawChartText(gl, (ChartText) shape);
                }
                if (this.plot.clipPlane)
                    this.enableClipPlane(gl);
                break;
            case LINESTRING:
            case MULTI_LINESTRING:
                /*ColorBreak cb = graphic.getLegend();
                if (cb instanceof StreamlineBreak) {
                    if (shape instanceof PipeShape) {
                        this.plot.drawPipeStreamline(gl, graphic);
                    } else {
                        this.drawStreamline(gl, graphic);
                    }
                } else if (cb instanceof ColorBreakCollection) {
                    if (((ColorBreakCollection) cb).get(0) instanceof StreamlineBreak) {
                        if (shape instanceof PipeShape) {
                            this.plot.drawPipeStreamline(gl, graphic);
                        } else {
                            this.drawStreamline(gl, graphic);
                        }
                    } else {
                        if (graphic.getGraphicN(0).getGeometry() instanceof PipeShape) {
                            this.drawPipe(gl, graphic);
                        } else {
                            this.drawLineString(gl, graphic);
                        }
                    }
                } else {
                    if (shape instanceof PipeShape) {
                        this.drawPipe(gl, graphic);
                    } else {
                        this.drawLineString(gl, graphic);
                    }
                }*/
                break;
            case POLYGON:
            case MULTI_POLYGON:
                this.drawPolygonShape(gl, graphic);
                break;
            case WIND_ARROW:
                this.drawWindArrow(gl, graphic);
                break;
            case WIND_BARB:
                this.drawWindBarbGL(gl, graphic);
                break;
            case CUBIC:
                this.drawCubic(gl, graphic);
                break;
            case CYLINDER:
                this.drawCylinder(gl, graphic);
                break;
            case ARC:
                this.drawArc(gl, graphic);
                break;
            case CIRCLE:
            case ELLIPSE:
                this.drawEllipse(gl, graphic);
                break;
            case RECTANGLE:
                this.drawRectangle(gl, graphic);
                break;
            case IMAGE:
                this.drawImage(gl, graphic);
                break;
            case TEXTURE:
                this.drawTexture(gl, graphic);
                break;
        }
    }

    /**
     * Begin clipping data-space text to the axes plot area. Text placed
     * outside the current x/y limits must not spill into the margins.
     *
     * @param gl GL context
     * @return True when scissor clipping was enabled by this call
     */
    private boolean beginTextClip(GL2 gl) {
        if (!this.plot.is2D() || this.plot.getPositionArea() == null || this.plot.canvasHeight <= 0
                || this.plot.getPositionArea().getWidth() <= 1 || this.plot.getPositionArea().getHeight() <= 1
                || gl.glIsEnabled(GL.GL_SCISSOR_TEST)) {
            return false;
        }
        gl.glEnable(GL.GL_SCISSOR_TEST);
        gl.glScissor((int) Math.round(this.plot.getPositionArea().getX()),
                (int) Math.round(this.plot.canvasHeight - this.plot.getPositionArea().getY()
                        - this.plot.getPositionArea().getHeight()),
                (int) Math.round(this.plot.getPositionArea().getWidth()),
                (int) Math.round(this.plot.getPositionArea().getHeight()));
        return true;
    }

    /**
     * Draw the label points of a graphic collection (contour labels etc.).
     */
    private void drawCollectionLabels(GL2 gl, GraphicCollection gc) {
        java.util.List<Graphic> labelPoints;
        try {
            labelPoints = gc.getLabelPoints();
        } catch (Exception e) {
            return;
        }
        if (labelPoints == null || labelPoints.isEmpty()) {
            return;
        }
        LabelSet ls = gc.getLabelSet();
        if (ls != null && !ls.isDrawLabels()) {
            return;
        }
        // Labels are drawn in screen coordinates, so the data-space clip
        // planes (enabled while drawing the contours) would clip them away.
        boolean clip = this.plot.clipPlane;
        if (clip) {
            this.disableClipPlane(gl);
        }
        //Clip the labels to the axes frame (like the contour lines) so labels
        //placed outside the current xlim/ylim do not spill over the margins.
        //Nested label collections inherit the scissor rectangle of the outer
        //call instead of replacing it.
        boolean clipLabels = this.plot.is2D() && this.plot.getPositionArea() != null
                && this.plot.canvasHeight > 0
                && this.plot.getPositionArea().getWidth() > 1 && this.plot.getPositionArea().getHeight() > 1
                && !gl.glIsEnabled(GL.GL_SCISSOR_TEST);
        if (clipLabels) {
            gl.glEnable(GL.GL_SCISSOR_TEST);
            gl.glScissor((int) Math.round(this.plot.getPositionArea().getX()),
                    (int) Math.round(this.plot.canvasHeight - this.plot.getPositionArea().getY()
                            - this.plot.getPositionArea().getHeight()),
                    (int) Math.round(this.plot.getPositionArea().getWidth()),
                    (int) Math.round(this.plot.getPositionArea().getHeight()));
        }
        //3-D labels are textured quads drawn in data coordinates. The graphic
        //renderers leave their own model-view matrix loaded, so restore the
        //camera matrix here, otherwise the quads are scattered over the canvas.
        if (!this.plot.is2D()) {
            gl.glMatrixMode(GL2.GL_MODELVIEW);
            FloatBuffer mvb = Buffers.newDirectFloatBuffer(16);
            gl.glLoadMatrixf(this.modelViewMatrix.get(mvb));
        }
        gl.glDepthFunc(GL.GL_ALWAYS);
        //Collision boxes of the labels already placed in this frame. The
        //labels are laid out again on every frame, so the avoidance follows the
        //current zoom level: crowded labels are skipped when zoomed out and
        //show up again when zoomed in.
        java.util.List<Rectangle2D> usedRects = new java.util.ArrayList<>();
        for (Graphic lp : labelPoints) {
            Geometry geom = lp.getGeometry();
            if (!(geom instanceof Point)) {
                continue;
            }
            Coordinate p = (Coordinate) ((Point) geom).getCoordinate();
            if (Double.isNaN(p.x) || Double.isNaN(p.y)) {
                continue;
            }
            ColorBreak cb = lp.getLegendBreak();
            if (!(cb instanceof LabelBreak)) {
                continue;
            }
            LabelBreak lb = (LabelBreak) cb;
            String text = lb.getText();
            if (text == null || text.isEmpty()) {
                continue;
            }
            Font font = lb.getFont();
            Color color = lb.getColor();
            if (ls != null && !ls.isColorByLegend() && ls.getLabelColor() != null) {
                color = ls.getLabelColor();
            }
            if (color == null) {
                color = Color.BLACK;
            }
            XAlign xa = XAlign.CENTER;
            if (lb.getAlignType() == AlignType.LEFT) {
                xa = XAlign.LEFT;
            } else if (lb.getAlignType() == AlignType.RIGHT) {
                xa = XAlign.RIGHT;
            }
            float angle = lb.getAngle();
            float xs = lb.getXShift();
            float ys = lb.getYShift();
            //Screen position where the label is drawn (3-D labels use the
            //projected data point)
            double labelZ = Double.isNaN(p.z) ? this.plot.axesExtent.minZ : p.z;
            Vector2f sc;
            if (this.plot.is2D()) {
                sc = this.toScreen((float) p.x, (float) p.y, 0.0f);
            } else {
                sc = this.toScreen((float) this.plot.transform.xRender(p.x),
                        (float) this.plot.transform.yRender(p.y),
                        (float) this.plot.transform.zRender(labelZ));
            }
            if (ls != null && ls.isAvoidCollision()) {
                this.updateTextRender(font);
                this.textRenderer.beginRendering(this.plot.width, this.plot.height);
                Rectangle2D tb = this.textRenderer.getBounds(text);
                this.textRenderer.endRendering();
                double tw = tb.getWidth();
                double th = tb.getHeight();
                //The text box of the label: drawString draws the text with its
                //origin at (anchor + shift), shifting the anchor up by
                //0.3 * height for YAlign.CENTER. tb is the glyph bounds relative
                //to that origin (it may start below the baseline for descenders).
                double x0 = sc.x + xs + tb.getX();
                if (xa == XAlign.CENTER) {
                    x0 -= tw * 0.5;
                } else if (xa == XAlign.RIGHT) {
                    x0 -= tw;
                }
                double y0 = sc.y + ys - th * 0.3 + tb.getY();
                Rectangle2D lr = new Rectangle2D.Double(x0 - 1.0, y0 - 1.0, tw + 2.0, th + 2.0);
                boolean cross = false;
                for (Rectangle2D r : usedRects) {
                    if (r.intersects(lr)) {
                        cross = true;
                        break;
                    }
                }
                if (cross) {
                    continue;
                }
                usedRects.add(lr);
            }
            if (!this.plot.is2D()) {
                // Keep the label in the contour plane in 3-D views
                this.updateTextRender(font);
                float rx = (float) this.plot.transform.xRender(p.x);
                float ry = (float) this.plot.transform.yRender(p.y);
                float rz = (float) this.plot.transform.zRender(labelZ);
                Vector2f sp3 = this.toScreen(rx, ry, rz);
                Color bgc = (ls != null && ls.isDrawShadow()) ? ls.getShadowColor() : null;
                //Clip the 3-D label quads to the axes box so labels outside the
                //display range do not spill over the canvas.
                if (clip) {
                    this.enableClipPlane(gl);
                }
                this.drawLabelQuad3D(gl, text, font, color, bgc, rx, ry, rz);
                if (clip) {
                    this.disableClipPlane(gl);
                }
                continue;
            }
            if (ls != null && ls.isDrawShadow() && ls.getShadowColor() != null) {
                // Shadow color fills the label background box
                this.drawTextBackground(gl, text, font, ls.getShadowColor(),
                        (float) p.x, (float) p.y, xa, YAlign.CENTER, angle, xs, ys);
            }
            this.drawString(gl, text, font, color, (float) p.x, (float) p.y, 0.0f,
                    xa, YAlign.CENTER, angle, xs, ys);
        }
        if (clipLabels) {
            gl.glDisable(GL.GL_SCISSOR_TEST);
        }
        if (clip) {
            this.enableClipPlane(gl);
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    protected void drawText(GL2 gl, ChartText3D text) {
        Vector3f xyz = new Vector3f((float) text.getX(), (float) text.getY(), (float) text.getZ());
        this.updateTextRender(text.getFont());
        if (text.isDraw3D()) {
            this.drawString3D(gl, text, xyz.x, xyz.y, xyz.z);
        } else {
            this.drawString(gl, text, xyz.x, xyz.y, xyz.z, text.getXAlign(), text.getYAlign());
        }
    }

    /**
     * Draw a plain 2-D chart text (not a {@link ChartText3D}). Pie labels and
     * other chart texts added as graphics use this path. The text is rendered
     * in screen space without the data area scissor so labels placed just
     * outside a pie remain visible.
     *
     * @param gl GL context
     * @param text Chart text
     */
    protected void drawChartText(GL2 gl, ChartText text) {
        gl.glDepthFunc(GL.GL_ALWAYS);
        this.drawString(gl, text, (float) text.getX(), (float) text.getY(), 0.0f,
                text.getXAlign(), text.getYAlign(), text.getAngle());
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    protected void drawText3D(GL2 gl, ChartText3D text) {
        Vector3f xyz = new Vector3f((float) text.getX(), (float) text.getY(), (float) text.getZ());
        this.drawString3D(gl, text, xyz.x, xyz.y, xyz.z);
    }

    private void drawPoint(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            Point shape = (Point) graphic.getGeometry();
            PointBreak pb = (PointBreak) graphic.getLegendBreak();
            Coordinate p = (Coordinate) shape.getCoordinate();
            this.drawPointSymbol(gl, p, pb);
        }
    }

    private void drawPoints(GL2 gl, Graphic graphic) {
        for (Graphic gg : ((GraphicCollection) graphic).getGraphics()) {
            Point shape = (Point) gg.getGeometry();
            PointBreak pb = (PointBreak) gg.getLegendBreak();
            Coordinate p = (Coordinate) shape.getCoordinate();
            this.drawPointSymbol(gl, p, pb);
        }
    }

    /**
     * Draw one point symbol honouring the point style (matplotlib markers).
     */
    private void drawPointSymbol(GL2 gl, Coordinate p, PointBreak pb) {
        if (p == null || pb == null) {
            return;
        }
        float x = this.plot.transform.xRender(p.x);
        float y = this.plot.transform.yRender(p.y);
        float z = Double.isNaN(p.z) ? 0.0f : this.plot.transform.zRender(p.z);
        Color color = pb.getColor() != null ? pb.getColor() : Color.BLACK;
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        float size = Math.max(2.0f, pb.getSize()) * this.plot.dpiScale;
        PointStyle style = pb.getStyle();
        if (style == null) {
            gl.glPointSize(size);
            gl.glBegin(GL2.GL_POINTS);
            gl.glVertex3f(x, y, z);
            gl.glEnd();
            return;
        }
        float hx = this.screenLengthToData(x, y, 1.0f, 0.0f, size) * 0.5f;
        float hy = this.screenLengthToData(x, y, 0.0f, 1.0f, size) * 0.5f;
        switch (style) {
            case PLUS:
            case X_CROSS:
            case MINUS: {
                gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * this.plot.dpiScale);
                gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                if (style == PointStyle.PLUS) {
                    gl.glVertex3f(x - hx, y, z);
                    gl.glVertex3f(x + hx, y, z);
                    gl.glVertex3f(x, y - hy, z);
                    gl.glVertex3f(x, y + hy, z);
                } else if (style == PointStyle.MINUS) {
                    gl.glVertex3f(x - hx, y, z);
                    gl.glVertex3f(x + hx, y, z);
                } else {
                    gl.glVertex3f(x - hx, y - hy, z);
                    gl.glVertex3f(x + hx, y + hy, z);
                    gl.glVertex3f(x - hx, y + hy, z);
                    gl.glVertex3f(x + hx, y - hy, z);
                }
                gl.glEnd();
                break;
            }
            case CIRCLE:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 16, 0, pb);
                break;
            case DOUBLE_CIRCLE:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 16, 0, pb);
                this.drawPointPolygon(gl, x, y, z, hx * 0.6f, hy * 0.6f, 16, 0, pb);
                break;
            case CIRCLE_STAR:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 16, 0, pb);
                this.drawPointStar(gl, x, y, z, hx, hy, pb, 0.4);
                break;
            case SQUARE:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 4, 0, pb);
                break;
            case DIAMOND:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 4, Math.PI / 4, pb);
                break;
            case UP_TRIANGLE:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 3, Math.PI / 2, pb);
                break;
            case DOWN_TRIANGLE:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 3, -Math.PI / 2, pb);
                break;
            case PENTAGON:
                this.drawPointPolygon(gl, x, y, z, hx, hy, 5, Math.PI / 2, pb);
                break;
            case STAR:
                this.drawPointStar(gl, x, y, z, hx, hy, pb, 1.0);
                break;
            case STAR_LINES:
                this.drawPointLines(gl, x, y, z, hx, hy, pb);
                break;
            default:
                gl.glPointSize(size);
                gl.glBegin(GL2.GL_POINTS);
                gl.glVertex3f(x, y, z);
                gl.glEnd();
                break;
        }
    }

    private void drawPointPolygon(GL2 gl, float x, float y, float z, float hx, float hy,
            int sides, double startAngle, PointBreak pb) {
        if (pb.isDrawFill()) {
            Color fill = pb.getColor() != null ? pb.getColor() : Color.BLACK;
            float[] rgba = fill.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_POLYGON);
            for (int i = 0; i < sides; i++) {
                double a = startAngle + 2 * Math.PI * i / sides;
                gl.glVertex3f(x + hx * (float) Math.cos(a), y + hy * (float) Math.sin(a), z);
            }
            gl.glEnd();
        }
        if (pb.isDrawOutline()) {
            Color line = pb.getOutlineColor() != null ? pb.getOutlineColor()
                    : (pb.getColor() != null ? pb.getColor() : Color.BLACK);
            float[] rgba = line.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            for (int i = 0; i < sides; i++) {
                double a = startAngle + 2 * Math.PI * i / sides;
                gl.glVertex3f(x + hx * (float) Math.cos(a), y + hy * (float) Math.sin(a), z);
            }
            gl.glEnd();
        }
    }

    /**
     * Draw a 5-point star (the STAR / CIRCLE_STAR point styles). The star is
     * concave, so the fill is a triangle fan around the centre.
     */
    private void drawPointStar(GL2 gl, float x, float y, float z, float hx, float hy,
            PointBreak pb, double radius) {
        int n = 5;
        double inner = (3.0 - Math.sqrt(5.0)) / 2.0;
        double start = Math.PI / 2.0;
        double step = 2 * Math.PI / n;
        int num = n * 2;
        float[][] verts = new float[num][2];
        for (int i = 0; i < n; i++) {
            double a = start + i * step;
            verts[i * 2][0] = x + hx * (float) radius * (float) Math.cos(a);
            verts[i * 2][1] = y + hy * (float) radius * (float) Math.sin(a);
            double a2 = a + step * 0.5;
            verts[i * 2 + 1][0] = x + hx * (float) (radius * inner) * (float) Math.cos(a2);
            verts[i * 2 + 1][1] = y + hy * (float) (radius * inner) * (float) Math.sin(a2);
        }
        if (pb.isDrawFill()) {
            Color fill = pb.getColor() != null ? pb.getColor() : Color.BLACK;
            float[] rgba = fill.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            for (int i = 0; i < num; i++) {
                int j = (i + 1) % num;
                gl.glVertex3f(x, y, z);
                gl.glVertex3f(verts[i][0], verts[i][1], z);
                gl.glVertex3f(verts[j][0], verts[j][1], z);
            }
            gl.glEnd();
        }
        if (pb.isDrawOutline()) {
            Color line = pb.getOutlineColor() != null ? pb.getOutlineColor()
                    : (pb.getColor() != null ? pb.getColor() : Color.BLACK);
            float[] rgba = line.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            for (int i = 0; i < num; i++) {
                gl.glVertex3f(verts[i][0], verts[i][1], z);
            }
            gl.glEnd();
        }
    }

    /**
     * Draw the STAR_LINES (asterisk) point style.
     */
    private void drawPointLines(GL2 gl, float x, float y, float z, float hx, float hy,
            PointBreak pb) {
        Color line = pb.getOutlineColor() != null ? pb.getOutlineColor()
                : (pb.getColor() != null ? pb.getColor() : Color.BLACK);
        float[] rgba = line.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        gl.glVertex3f(x - hx, y - hy, z);
        gl.glVertex3f(x + hx, y + hy, z);
        gl.glVertex3f(x - hx, y + hy, z);
        gl.glVertex3f(x + hx, y - hy, z);
        gl.glVertex3f(x, y - hy, z);
        gl.glVertex3f(x, y + hy, z);
        gl.glVertex3f(x - hx, y, z);
        gl.glVertex3f(x + hx, y, z);
        gl.glEnd();
    }

    private void drawSphere(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            Point shape = (Point) graphic.getGeometry();
            PointBreak pb = (PointBreak) graphic.getLegendBreak();
            float[] rgba = pb.getColor().getRGBComponents(null);
            gl.glColor4fv(rgba, 0);
            gl.glPushMatrix();
            Coordinate p = (Coordinate) shape.getCoordinate();
            Vector3f xyz = new Vector3f((float) p.x, (float) p.y, (float) p.z);
            gl.glTranslated(xyz.x, xyz.y, xyz.z);
            GLUquadric sphere = this.glu.gluNewQuadric();
            this.glu.gluQuadricDrawStyle(sphere, GLU.GLU_FILL);
            this.glu.gluQuadricNormals(sphere, GLU.GLU_FLAT);
            this.glu.gluQuadricOrientation(sphere, GLU.GLU_OUTSIDE);
            this.glu.gluSphere(sphere, pb.getSize() * 0.005 * this.plot.dpiScale, 16, 16);
            this.glu.gluDeleteQuadric(sphere);
            gl.glPopMatrix();
        }
    }

    private void drawSpheres(GL2 gl, Graphic graphic) {
        for (Graphic gg : ((GraphicCollection) graphic).getGraphics()) {
            drawSphere(gl, gg);
        }
    }

    private void drawParticles(GL2 gl, ParticleGraphics particles) {
        for (Map.Entry<Integer, java.util.List> map : particles.getParticleList()) {
            gl.glPointSize(particles.getPointSize() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_POINTS);
            for (ParticleGraphics.Particle p : (java.util.List<ParticleGraphics.Particle>)map.getValue()) {
                float[] rgba = p.rgba;
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }
    }

    private int getTextureID(GL2 gl) {
        IntBuffer intBuffer = IntBuffer.allocate(1);
        gl.glGenTextures(1, intBuffer);
        return intBuffer.get(0);
    }

    private void drawVolume(GL2 gl, VolumeGraphic volume) throws Exception {
        gl.glDisable(GL_DEPTH_TEST);

        gl.glActiveTexture(GL_TEXTURE1);
        gl.glBindTexture(GL_TEXTURE_2D, getTextureID(gl));
        gl.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        gl.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        gl.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        gl.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        gl.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, Buffers.newDirectByteBuffer(volume.getColors()));

        int idData = getTextureID(gl);
        gl.glActiveTexture(GL_TEXTURE0);
        gl.glBindTexture(GL_TEXTURE_3D, idData);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_BASE_LEVEL, 0);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        gl.glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);

        String vertexShaderCode = Utils.loadResource("/shaders/volume/vertex.vert");
        String fragmentShaderCode = Utils.loadResource("/shaders/volume/maxValue.frag");
        final Program program = new Program("volume", vertexShaderCode, fragmentShaderCode);
        try {
            program.init(gl);
        } catch (Exception e) {
            e.printStackTrace();
        }

        IntBuffer intBuffer = IntBuffer.allocate(1);
        gl.glGenBuffers(1, intBuffer);
        int vertexBuffer = intBuffer.get(0);
        gl.glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
        float[] vertexBufferData = volume.getVertexBufferData(this.plot.transform);
        gl.glBufferData(GL_ARRAY_BUFFER, vertexBufferData.length * Float.BYTES, Buffers.newDirectFloatBuffer(vertexBufferData), GL_STATIC_DRAW);
        program.allocateUniform(gl, "orthographic", (gl2, loc) -> {
            gl2.glUniform1i(loc, this.plot.orthographic ? 1 : 0);
        });
        program.allocateUniform(gl, "MVP", (gl2, loc) -> {
            //gl2.glUniformMatrix4fv(loc, 1, false, this.plot.camera.getViewProjectionMatrix().get(Buffers.newDirectFloatBuffer(16)));
            gl2.glUniformMatrix4fv(loc, 1, false, this.viewProjMatrix.get(Buffers.newDirectFloatBuffer(16)));
        });
        program.allocateUniform(gl, "iV", (gl2, loc) -> {
            //gl2.glUniformMatrix4fv(loc, 1, false, this.plot.camera.getViewMatrix().invert().get(Buffers.newDirectFloatBuffer(16)));
            gl2.glUniformMatrix4fv(loc, 1, false, this.toMatrix(this.mvmatrix).invert().get(Buffers.newDirectFloatBuffer(16)));
        });
        program.allocateUniform(gl, "iP", (gl2, loc) -> {
            //gl2.glUniformMatrix4fv(loc, 1, false, this.plot.camera.getProjectionMatrix().invert().get(Buffers.newDirectFloatBuffer(16)));
            gl2.glUniformMatrix4fv(loc, 1, false, this.toMatrix(this.projmatrix).invert().get(Buffers.newDirectFloatBuffer(16)));
        });
        program.allocateUniform(gl, "viewSize", (gl2, loc) -> {
            gl2.glUniform2f(loc, this.plot.width, this.plot.height);
        });
        int sampleCount = 512;
        program.allocateUniform(gl, "depthSampleCount", (gl2, loc) -> {
            gl2.glUniform1i(loc, sampleCount);
        });
        program.allocateUniform(gl, "tex", (gl2, loc) -> {
            gl2.glUniform1i(loc, 0);
        });
        program.allocateUniform(gl, "colorMap", (gl2, loc) -> {
            gl2.glUniform1i(loc, 1);
        });
        float[] aabbMin = volume.getAabbMin();
        float[] aabbMax = volume.getAabbMax();
        program.allocateUniform(gl, "aabbMin", (gl2, loc) -> {
            gl2.glUniform3f(loc, aabbMin[0], aabbMin[1], aabbMin[2]);
        });
        program.allocateUniform(gl, "aabbMax", (gl2, loc) -> {
            gl2.glUniform3f(loc, aabbMax[0], aabbMax[1], aabbMax[2]);
        });

        program.use(gl);
        program.setUniforms(gl);

        gl.glActiveTexture(GL_TEXTURE1);
        gl.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, volume.getColorNum(), 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                Buffers.newDirectByteBuffer(volume.getColors()).rewind());

        gl.glActiveTexture(GL_TEXTURE0);
        gl.glBindTexture(GL_TEXTURE_3D, idData);
        gl.glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        gl.glTexImage3D(
                GL_TEXTURE_3D,  // target
                0,              // level
                GL_LUMINANCE,        // internal format
                volume.getWidth(),           // width
                volume.getHeight(),           // height
                volume.getDepth(),           // depth
                0,              // border
                GL_LUMINANCE,         // format
                GL_UNSIGNED_BYTE,       // type
                Buffers.newDirectByteBuffer(volume.getByteData()).rewind()           // pixel
        );

        // 1st attribute buffer : vertices
        gl.glEnableVertexAttribArray(0);
        gl.glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
        gl.glVertexAttribPointer(
                0,                  // attribute 0. No particular reason for 0, but must match the layout in the shader.
                3,                  // size
                GL_FLOAT,           // type
                false,           // normalized?
                3 * 4,                  // stride
                0            // array buffer offset
        );

        // Draw the triangle !
        gl.glDrawArrays(GL_TRIANGLES, 0, vertexBufferData.length / 3); // Starting from vertex 0; 3 vertices total -> 1 triangle
        gl.glDisableVertexAttribArray(0);

        Program.destroyAllPrograms(gl);
        gl.glUseProgram(0);
        gl.glEnable(GL_DEPTH_TEST);
    }

    /**
     * Draw a bar error bar with caps using the bar break settings.
     *
     * @param gl GL context
     * @param graphic Two-point vertical error line
     * @param bb Bar break
     */
    /**
     * Convert a screen pixel length to data units along a direction.
     *
     * @param x Data x
     * @param y Data y
     * @param ux Direction x (unit)
     * @param uy Direction y (unit)
     * @param pixels Length in pixels
     * @return Length in data units
     */
    private float screenLengthToData(float x, float y, float ux, float uy, float pixels) {
        float len = (float) Math.sqrt(ux * ux + uy * uy);
        if (len < 1.0e-12f) {
            return pixels;
        }
        //Probe with a step proportional to the data range: for projected maps
        //(meters) a one unit step is far below one pixel, so its projected
        //screen difference would be lost in the float precision and the symbol
        //size (and its x/y ratio) would come out wrong.
        float range = Math.max(Math.abs(this.plot.transform.getXLength()),
                Math.abs(this.plot.transform.getYLength()));
        float step = range > 0 ? range * 1.0e-2f : 1.0f;
        float dux = ux / len * step;
        float duy = uy / len * step;
        Vector2f p0 = this.toScreen(x, y, 0.0f);
        Vector2f p1 = this.toScreen(x + dux, y + duy, 0.0f);
        float dx = p1.x - p0.x;
        float dy = p1.y - p0.y;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        return d < 1.0e-5f ? pixels * step : pixels * step / d;
    }

    /**
     * Draw a filled background rectangle behind a text label.
     */
    /**
     * Draw a label (text + background fill) as a textured quad in the 3-D
     * scene, so it stays in the contour plane when the view rotates.
     */
    /**
     * Draw a label at screen coordinates with an optional filled background.
     */
    private void drawLabelScreen(GL2 gl, String text, Font font, Color textColor,
            Color bgColor, float sx, float sy) {
        Font dpiFont = this.getDpiFont(font);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        FontMetrics fm = pg.getFontMetrics(dpiFont);
        pg.dispose();
        float pad = 2.0f * this.plot.dpiScale;
        float w = fm.stringWidth(text);
        float asc = fm.getAscent();
        float desc = fm.getDescent();
        float baseY = sy - (asc - desc) * 0.5f;
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, plot.width, 0, plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glDisable(GL.GL_DEPTH_TEST);
        if (bgColor != null) {
            float[] rgba = bgColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            float left = sx - w * 0.5f - pad;
            float low = baseY - desc - pad;
            gl.glBegin(GL2.GL_QUADS);
            gl.glVertex3f(left, low, 0.0f);
            gl.glVertex3f(left + w + pad * 2, low, 0.0f);
            gl.glVertex3f(left + w + pad * 2, low + asc + desc + pad * 2, 0.0f);
            gl.glVertex3f(left, low + asc + desc + pad * 2, 0.0f);
            gl.glEnd();
        }
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        this.updateTextRender(font);
        gl.glDisable(GL.GL_DEPTH_TEST);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(textColor == null ? Color.BLACK : textColor);
        this.textRenderer.setSmoothing(true);
        this.textRenderer.draw(text, (int) (sx - w * 0.5f), (int) (baseY - desc));
        this.textRenderer.endRendering();
        gl.glEnable(GL.GL_DEPTH_TEST);
    }
    private void drawLabelQuad3D(GL2 gl, String text, Font font, Color textColor,
            Color bgColor, float rx, float ry, float rz) {
        Font dpiFont = this.getDpiFont(font);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        FontMetrics fm = pg.getFontMetrics(dpiFont);
        pg.dispose();
        int pad = (int) Math.ceil(2.0 * this.plot.dpiScale);
        int iw = Math.max(1, fm.stringWidth(text) + pad * 2);
        int ih = Math.max(1, fm.getAscent() + fm.getDescent() + pad * 2);
        BufferedImage image = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(bgColor);
        g2.fillRect(0, 0, iw, ih);
        g2.setFont(dpiFont);
        g2.setColor(textColor == null ? Color.BLACK : textColor);
        g2.drawString(text, pad, pad + fm.getAscent());
        g2.dispose();

        Vector2f p0 = this.toScreen(rx, ry, rz);
        Vector2f px = this.toScreen(rx + 1.0f, ry, rz);
        Vector2f py = this.toScreen(rx, ry + 1.0f, rz);
        float lenX = (float) Math.sqrt((px.x - p0.x) * (px.x - p0.x)
                + (px.y - p0.y) * (px.y - p0.y));
        float lenY = (float) Math.sqrt((py.x - p0.x) * (py.x - p0.x)
                + (py.y - p0.y) * (py.y - p0.y));
        float per = (lenX + lenY) * 0.5f;
        if (per < 1.0e-5f) {
            return;
        }
        // Uniform scale keeps the text aspect ratio in the projected plane
        float halfW = iw / per * 0.5f;
        float halfH = ih / per * 0.5f;
        gl.glEnable(GL2.GL_TEXTURE_2D);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
        Texture texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, texture.getTextureObject(gl));
        gl.glBegin(GL2.GL_QUADS);
        gl.glTexCoord2f(0.0f, 1.0f);
        gl.glVertex3f(rx - halfW, ry - halfH, rz);
        gl.glTexCoord2f(1.0f, 1.0f);
        gl.glVertex3f(rx + halfW, ry - halfH, rz);
        gl.glTexCoord2f(1.0f, 0.0f);
        gl.glVertex3f(rx + halfW, ry + halfH, rz);
        gl.glTexCoord2f(0.0f, 0.0f);
        gl.glVertex3f(rx - halfW, ry + halfH, rz);
        gl.glEnd();
        gl.glBindTexture(GL2.GL_TEXTURE_2D, 0);
        gl.glDisable(GL2.GL_TEXTURE_2D);
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glEnable(GL.GL_DEPTH_TEST);
    }
    private void drawTextBackground(GL2 gl, String text, Font font, Color color,
            float vx, float vy, XAlign xa, YAlign ya, float angle, float xs, float ys) {
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        Rectangle2D tb = this.textRenderer.getBounds(text);
        this.textRenderer.endRendering();
        float padX = 2.0f * this.plot.dpiScale;
        float padY = 1.0f * this.plot.dpiScale;
        float w = (float) tb.getWidth();
        float inkH = (float) tb.getHeight();
        float inkY = (float) tb.getY();
        float h = inkH;
        Vector2f sc = this.toScreen(vx, vy, 0.0f);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, plot.width, 0, plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(sc.x, sc.y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        float bx = 0;
        float by = 0;
        switch (xa) {
            case CENTER:
                bx -= w * 0.5f;
                break;
            case RIGHT:
                bx -= w;
                break;
            default:
                break;
        }
        switch (ya) {
            case CENTER:
                by -= h * 0.5f;
                break;
            case TOP:
                by -= h;
                break;
            default:
                break;
        }
        bx += xs;
        by += ys;
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glBegin(GL2.GL_QUADS);
        gl.glVertex3f(bx - padX, by - padY, 0.0f);
        gl.glVertex3f(bx + w + padX, by - padY, 0.0f);
        gl.glVertex3f(bx + w + padX, by + inkH + padY, 0.0f);
        gl.glVertex3f(bx - padX, by + inkH + padY, 0.0f);
        gl.glEnd();
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
    }
    /**
     * Draw a label with a filled background box, rendered as one texture so
     * the text stays centered in its box (shadow color = box fill).
     */
    private void drawLabelImage(GL2 gl, String text, Font font, Color textColor,
            Color bgColor, float vx, float vy, XAlign xa, YAlign ya, float angle,
            float xs, float ys) {
        Font dpiFont = this.getDpiFont(font);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        FontMetrics fm = pg.getFontMetrics(dpiFont);
        pg.dispose();
        int textW = fm.stringWidth(text);
        int ascend = fm.getAscent();
        int descend = fm.getDescent();
        int pad = (int) Math.ceil(2.0 * this.plot.dpiScale);
        int iw = Math.max(1, textW + pad * 2);
        int ih = Math.max(1, ascend + descend + pad * 2);
        BufferedImage image = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(bgColor);
        g2.fillRect(0, 0, iw, ih);
        g2.setFont(dpiFont);
        g2.setColor(textColor == null ? Color.BLACK : textColor);
        g2.drawString(text, pad, pad + ascend);
        g2.dispose();
        // Flip vertically: the texture path maps the image top to the quad bottom
        BufferedImage flipped = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
        Graphics2D fg = flipped.createGraphics();
        fg.drawImage(image, 0, 0, iw, ih, 0, ih, iw, 0, null);
        fg.dispose();
        image = flipped;

        Vector2f sc = this.toScreen(vx, vy, 0.0f);
        gl.glPushAttrib(GL2.GL_ENABLE_BIT | GL2.GL_TEXTURE_BIT | GL2.GL_TRANSFORM_BIT);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glDisable(GL.GL_CULL_FACE);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, plot.width, 0, plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(sc.x, sc.y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        float bx = 0;
        float by = 0;
        switch (xa) {
            case CENTER:
                bx -= iw * 0.5f;
                break;
            case RIGHT:
                bx -= iw;
                break;
            default:
                break;
        }
        switch (ya) {
            case CENTER:
                by -= ih * 0.5f;
                break;
            case TOP:
                by -= ih;
                break;
            default:
                break;
        }
        bx += xs;
        by += ys;
        Rectangle2D rect = new Rectangle2D.Float(bx, by, iw, ih);
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        Texture texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        this.drawTexture(gl, texture, rect, angle);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPopMatrix();
        gl.glPopAttrib();
    }
    private void drawBarErrorBar(GL2 gl, Graphic graphic, BarBreak bb) {
        MultiLineString mls = (MultiLineString) graphic.getGeometry();
        if (mls.getPolylines().isEmpty()) {
            return;
        }
        java.util.List<Coordinate> ps = mls.getPolylines().get(0).getCoordinates();
        if (ps.size() < 2) {
            return;
        }
        float x0 = this.plot.transform.xRender(ps.get(0).x);
        float y0 = this.plot.transform.yRender(ps.get(0).y);
        float x1 = this.plot.transform.xRender(ps.get(1).x);
        float y1 = this.plot.transform.yRender(ps.get(1).y);
        Color c = bb.getErrorColor() != null ? bb.getErrorColor()
                : (bb.getColor() != null ? bb.getColor() : Color.BLACK);
        float[] rgba = c.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, bb.getErrorSize()) * this.plot.dpiScale);
        // error line
        gl.glBegin(GL2.GL_LINES);
        gl.glVertex3f(x0, y0, 0.0f);
        gl.glVertex3f(x1, y1, 0.0f);
        gl.glEnd();
        // caps perpendicular to the error line (works for horizontal and vertical bars)
        float capPix = bb.getCapSize() > 0 ? bb.getCapSize() : 4.0f;
        if (graphic.getGeometry() instanceof CapLineString) {
            float capLen = ((CapLineString) graphic.getGeometry()).getCapLen();
            if (capLen > 0) {
                capPix = capLen;
            }
        }
        boolean horizontal = Math.abs(x1 - x0) >= Math.abs(y1 - y0);
        float midX = (x0 + x1) * 0.5f;
        float midY = (y0 + y1) * 0.5f;
        gl.glBegin(GL2.GL_LINES);
        if (horizontal) {
            float halfY = this.screenLengthToData(midX, midY, 0.0f, 1.0f, capPix) * 0.5f;
            gl.glVertex3f(x0, y0 - halfY, 0.0f);
            gl.glVertex3f(x0, y0 + halfY, 0.0f);
            gl.glVertex3f(x1, y1 - halfY, 0.0f);
            gl.glVertex3f(x1, y1 + halfY, 0.0f);
        } else {
            float halfX = this.screenLengthToData(midX, midY, 1.0f, 0.0f, capPix) * 0.5f;
            gl.glVertex3f(x0 - halfX, y0, 0.0f);
            gl.glVertex3f(x0 + halfX, y0, 0.0f);
            gl.glVertex3f(x1 - halfX, y1, 0.0f);
            gl.glVertex3f(x1 + halfX, y1, 0.0f);
        }
        gl.glEnd();
    }

    /**
     * Draw a line string honouring the legend break: the polyline is drawn only
     * when the break draws a polyline and the vertex symbols are drawn when the
     * break draws symbols (for example errorbar with fmt='o').
     *
     * @param gl OpenGL pipeline
     * @param graphic Line graphic
     */
    /**
     * Draw a streamline with the GL: the polyline plus the arrow heads at the
     * intervals of the StreamlineBreak, the same as the 2D Draw.drawStreamline.
     * The arrow head sizes are screen pixels and are converted to data units
     * with the axes pixel/data scale (like the wind arrows / barbs).
     *
     * @param gl GL2
     * @param graphic Streamline graphic
     */
    private void drawStreamline(GL2 gl, Graphic graphic) {
        ColorBreak cb = graphic.getLegendBreak();
        StreamlineBreak alb;
        ColorBreakCollection cbc = null;
        if (cb instanceof StreamlineBreak) {
            alb = (StreamlineBreak) cb;
        } else if (cb instanceof ColorBreakCollection && ((ColorBreakCollection) cb).size() > 0
                && ((ColorBreakCollection) cb).get(0) instanceof StreamlineBreak) {
            cbc = (ColorBreakCollection) cb;
            alb = (StreamlineBreak) cbc.get(0);
        } else {
            this.drawLineString(gl, graphic);
            return;
        }
        if (alb.isDrawPolyline()) {
            this.drawLineString(gl, graphic);
        }
        if (this.plot.getPositionArea() == null || this.plot.drawExtent == null) {
            return;
        }
        int interval = alb.getInterval() * 3;
        if (interval <= 0) {
            interval = 3;
        }
        Geometry geom = graphic.getGeometry();
        java.util.List<LineString> lines;
        if (geom instanceof MultiLineString) {
            lines = ((MultiLineString) geom).getPolylines();
        } else if (geom instanceof LineString) {
            lines = java.util.Collections.singletonList((LineString) geom);
        } else {
            return;
        }
        if (!this.plot.is2D()) {
            this.drawStreamline3D(gl, lines, alb, cbc, interval);
            return;
        }
        double dw = Math.abs(this.plot.drawExtent.maxX - this.plot.drawExtent.minX);
        double dh = Math.abs(this.plot.drawExtent.maxY - this.plot.drawExtent.minY);
        if (dw <= 0 || dh <= 0 || this.plot.getPositionArea().getWidth() <= 0
                || this.plot.getPositionArea().getHeight() <= 0) {
            return;
        }
        double pxPerX = this.plot.getPositionArea().getWidth() / dw;
        double pxPerY = this.plot.getPositionArea().getHeight() / dh;
        boolean lighting = gl.glIsEnabled(GL2.GL_LIGHTING);
        if (lighting) {
            gl.glDisable(GL2.GL_LIGHTING);
        }
        for (LineString line : lines) {
            java.util.List<Coordinate> ps = line.getCoordinates();
            for (int i = 1; i < ps.size() - 2; i++) {
                if (i % interval != 0) {
                    continue;
                }
                StreamlineBreak slb = alb;
                if (cbc != null) {
                    if (i >= cbc.size()) {
                        break;
                    }
                    slb = (StreamlineBreak) cbc.get(i);
                }
                //the arrow head sizes are logical screen pixels: scale them
                //with the DPI scale on HiDPI screens (like the line width)
                float headLength = slb.getArrowHeadLength() * this.plot.dpiScale;
                float headWidth = slb.getArrowHeadWidth() * this.plot.dpiScale;
                float overhang = slb.getArrowOverhang();
                if (overhang > 1) {
                    overhang = 1;
                } else if (overhang < 0) {
                    overhang = 0;
                }
                Color fillColor = slb.getArrowFillColor();
                Color outlineColor = slb.getArrowOutlineColor();
                Coordinate p1 = ps.get(i);
                Coordinate p2 = ps.get(i + 1);
                double dx = (p2.x - p1.x) * pxPerX;
                double dy = (p2.y - p1.y) * pxPerY;
                double dl = Math.sqrt(dx * dx + dy * dy);
                if (dl < 1.0e-9) {
                    continue;
                }
                dx /= dl;
                dy /= dl;
                //arrow head vertices in pixel offsets from p1 (tip at p1)
                double backX = -dx * headLength;
                double backY = -dy * headLength;
                double nX = -dy * headWidth * 0.5;
                double nY = dx * headWidth * 0.5;
                double z = this.plot.transform.zRender(Double.isNaN(p1.z) ? 0.0 : p1.z);
                if (overhang >= 1) {
                    if (fillColor != null) {
                        float[] rgba = fillColor.getRGBComponents(null);
                        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                        gl.glBegin(GL2.GL_TRIANGLES);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, 0, 0);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX + nX, backY + nY);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX - nX, backY - nY);
                        gl.glEnd();
                    }
                } else {
                    //the notch is (1 - overhang) * headLength behind the tip
                    double notchX = -dx * headLength * (1 - overhang);
                    double notchY = -dy * headLength * (1 - overhang);
                    if (fillColor != null) {
                        float[] rgba = fillColor.getRGBComponents(null);
                        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                        gl.glBegin(GL2.GL_TRIANGLES);
                        //first half: tip, back corner, notch
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, 0, 0);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX + nX, backY + nY);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, notchX, notchY);
                        //second half: tip, notch, other back corner
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, 0, 0);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, notchX, notchY);
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX - nX, backY - nY);
                        gl.glEnd();
                    }
                }
                if (outlineColor != null) {
                    float[] rgba = outlineColor.getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(Math.max(1f, alb.getWidth() * this.plot.dpiScale));
                    gl.glBegin(GL2.GL_LINE_LOOP);
                    this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, 0, 0);
                    this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX + nX, backY + nY);
                    if (overhang < 1) {
                        this.windArrowVertex(gl, p1, pxPerX, pxPerY, z,
                                -dx * headLength * (1 - overhang), -dy * headLength * (1 - overhang));
                    }
                    this.windArrowVertex(gl, p1, pxPerX, pxPerY, z, backX - nX, backY - nY);
                    gl.glEnd();
                }
            }
        }
        if (lighting) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
    }

    /**
     * Draw the arrow heads of streamlines lying in a 3-D plane.
     * <p>
     * The 2-D arrow code offsets only data X/Y at a constant Z. That is wrong
     * for a planar streamline such as streamplot(..., zdir='x'), where the
     * curve varies in Y/Z at a constant X: the arrow would lie in the XY
     * plane instead of the streamline plane. Build each head from its local
     * 3-D tangent and an in-plane perpendicular direction, scale those
     * directions in the current projection so the head keeps its pixel size,
     * and emit all vertices in the same plane as the polyline.
     *
     * @param gl OpenGL pipeline
     * @param lines Streamline polylines
     * @param alb Streamline break
     * @param cbc Optional per-vertex colour breaks
     * @param interval Arrow interval in polyline vertices
     */
    private void drawStreamline3D(GL2 gl, java.util.List<LineString> lines,
            StreamlineBreak alb, ColorBreakCollection cbc, int interval) {
        float range = Math.max(Math.abs(this.plot.transform.getXLength()),
                Math.max(Math.abs(this.plot.transform.getYLength()),
                        Math.abs(this.plot.transform.getZLength())));
        if (!(range > 0) || Float.isInfinite(range)) {
            range = 1.0f;
        }
        float probe = range * 1.0e-2f;
        boolean lighting = gl.glIsEnabled(GL2.GL_LIGHTING);
        if (lighting) {
            gl.glDisable(GL2.GL_LIGHTING);
        }
        for (LineString line : lines) {
            java.util.List<Coordinate> ps = line.getCoordinates();
            int np = ps.size();
            if (np < 3) {
                continue;
            }
            float[] rx = new float[np];
            float[] ry = new float[np];
            float[] rz = new float[np];
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            for (int k = 0; k < np; k++) {
                Coordinate pk = ps.get(k);
                rx[k] = this.plot.transform.xRender(pk.x);
                ry[k] = this.plot.transform.yRender(pk.y);
                rz[k] = this.plot.transform.zRender(Double.isNaN(pk.z) ? 0.0 : pk.z);
                minX = Math.min(minX, rx[k]);
                maxX = Math.max(maxX, rx[k]);
                minY = Math.min(minY, ry[k]);
                maxY = Math.max(maxY, ry[k]);
                minZ = Math.min(minZ, rz[k]);
                maxZ = Math.max(maxZ, rz[k]);
            }
            float spanX = maxX - minX;
            float spanY = maxY - minY;
            float spanZ = maxZ - minZ;
            float maxSpan = Math.max(spanX, Math.max(spanY, spanZ));
            if (!(maxSpan > 0)) {
                continue;
            }
            //streamplot() places each set of streamlines in a plane of
            //constant X, Y or Z (zdir='x'/'y'/'z'). Its normal is therefore
            //the axis whose rendered span is zero.
            float tol = Math.max(maxSpan * 1.0e-6f, 1.0e-12f);
            Vector3f planeAxis = null;
            if (spanX <= tol) {
                planeAxis = new Vector3f(1.0f, 0.0f, 0.0f);
            } else if (spanY <= tol) {
                planeAxis = new Vector3f(0.0f, 1.0f, 0.0f);
            } else if (spanZ <= tol) {
                planeAxis = new Vector3f(0.0f, 0.0f, 1.0f);
            }
            for (int i = 1; i < np - 2; i++) {
                if (i % interval != 0) {
                    continue;
                }
                StreamlineBreak slb = alb;
                if (cbc != null) {
                    if (i >= cbc.size()) {
                        break;
                    }
                    slb = (StreamlineBreak) cbc.get(i);
                }
                float headLength = slb.getArrowHeadLength() * this.plot.dpiScale;
                float headWidth = slb.getArrowHeadWidth() * this.plot.dpiScale;
                float overhang = slb.getArrowOverhang();
                if (overhang > 1) {
                    overhang = 1;
                } else if (overhang < 0) {
                    overhang = 0;
                }
                float x1 = rx[i];
                float y1 = ry[i];
                float z1 = rz[i];
                Vector3f tangent = new Vector3f(rx[i + 1] - x1,
                        ry[i + 1] - y1, rz[i + 1] - z1);
                float tlen = tangent.length();
                if (!(tlen > 1.0e-12f)) {
                    continue;
                }
                tangent.div(tlen);
                Vector3f normal;
                if (planeAxis != null) {
                    normal = new Vector3f(planeAxis).cross(tangent);
                    if (!(normal.lengthSquared() > 1.0e-16f)) {
                        continue;
                    }
                    normal.normalize();
                } else {
                    //For a genuinely 3-D streamline use the local bending
                    //direction as the in-plane width direction. If the line
                    //is locally straight any perpendicular direction is
                    //valid; pick a stable axis perpendicular to the tangent.
                    int j = Math.min(np - 1, i + 2);
                    float wxv = rx[j] - x1;
                    float wyv = ry[j] - y1;
                    float wzv = rz[j] - z1;
                    float wdot = wxv * tangent.x + wyv * tangent.y
                            + wzv * tangent.z;
                    wxv -= wdot * tangent.x;
                    wyv -= wdot * tangent.y;
                    wzv -= wdot * tangent.z;
                    float wlen2 = wxv * wxv + wyv * wyv + wzv * wzv;
                    if (wlen2 > range * range * 1.0e-10f) {
                        normal = new Vector3f(wxv, wyv, wzv).normalize();
                    } else if (Math.abs(tangent.z) < 0.9f) {
                        normal = new Vector3f(0.0f, 0.0f, 1.0f).cross(tangent)
                                .normalize();
                    } else {
                        normal = new Vector3f(0.0f, 1.0f, 0.0f).cross(tangent)
                                .normalize();
                    }
                }
                double pxPerT = this.pixelsPerRenderUnit(x1, y1, z1,
                        tangent.x, tangent.y, tangent.z, probe);
                double pxPerN = this.pixelsPerRenderUnit(x1, y1, z1,
                        normal.x, normal.y, normal.z, probe);
                if (!(pxPerT > 1.0e-12) || !(pxPerN > 1.0e-12)) {
                    continue;
                }
                //The world vectors whose projections are the requested head
                //length and half-width in screen pixels.
                float back = (float) (-headLength / pxPerT);
                float halfWidth = (float) (headWidth * 0.5 / pxPerN);
                this.drawStreamArrow3D(gl, x1, y1, z1,
                        tangent.x * back, tangent.y * back, tangent.z * back,
                        normal.x * halfWidth, normal.y * halfWidth,
                        normal.z * halfWidth, overhang,
                        slb.getArrowFillColor(), slb.getArrowOutlineColor(),
                        Math.max(1.0f, alb.getWidth() * this.plot.dpiScale));
            }
        }
        if (lighting) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
    }

    /**
     * Projected screen pixels per unit of a render-space direction.
     */
    private double pixelsPerRenderUnit(float x, float y, float z,
            float ux, float uy, float uz, float step) {
        Point2D p0 = this.dataToScreen(x, y, z);
        Point2D p1 = this.dataToScreen(x + ux * step, y + uy * step,
                z + uz * step);
        double dx = p1.getX() - p0.getX();
        double dy = p1.getY() - p0.getY();
        return Math.sqrt(dx * dx + dy * dy) / step;
    }

    /**
     * Draw a 3-D streamline arrow head from a tip, the vector to the back
     * centre and the half-width vector. All vertices are in render space and
     * therefore stay in the plane of the streamline.
     */
    private void drawStreamArrow3D(GL2 gl, float x, float y, float z,
            float bx, float by, float bz, float wx, float wy, float wz,
            float overhang, Color fillColor, Color outlineColor, float lineWidth) {
        float notchScale = 1.0f - overhang;
        if (fillColor != null) {
            float[] rgba = fillColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            if (overhang >= 1) {
                gl.glVertex3f(x, y, z);
                gl.glVertex3f(x + bx + wx, y + by + wy, z + bz + wz);
                gl.glVertex3f(x + bx - wx, y + by - wy, z + bz - wz);
            } else {
                float nx = x + bx * notchScale;
                float ny = y + by * notchScale;
                float nz = z + bz * notchScale;
                gl.glVertex3f(x, y, z);
                gl.glVertex3f(x + bx + wx, y + by + wy, z + bz + wz);
                gl.glVertex3f(nx, ny, nz);
                gl.glVertex3f(x, y, z);
                gl.glVertex3f(nx, ny, nz);
                gl.glVertex3f(x + bx - wx, y + by - wy, z + bz - wz);
            }
            gl.glEnd();
        }
        if (outlineColor != null) {
            float[] rgba = outlineColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(lineWidth);
            gl.glBegin(GL2.GL_LINE_LOOP);
            gl.glVertex3f(x, y, z);
            gl.glVertex3f(x + bx + wx, y + by + wy, z + bz + wz);
            if (overhang < 1) {
                gl.glVertex3f(x + bx * notchScale, y + by * notchScale,
                        z + bz * notchScale);
            }
            gl.glVertex3f(x + bx - wx, y + by - wy, z + bz - wz);
            gl.glEnd();
        }
    }

    private void drawLineStringWithSymbols(GL2 gl, Graphic graphic) {
        ColorBreak cb = graphic.getLegendBreak();
        if (cb instanceof PolylineBreak) {
            PolylineBreak lpb = (PolylineBreak) cb;
            if (lpb.isDrawPolyline()) {
                this.drawLineString(gl, graphic);
            }
            if (lpb.isDrawSymbol()) {
                PointBreak spb = new PointBreak();
                spb.setStyle(lpb.getSymbolStyle());
                spb.setSize(lpb.getSymbolSize());
                Color sc = lpb.getSymbolColor() != null ? lpb.getSymbolColor() : lpb.getColor();
                spb.setColor(sc);
                spb.setDrawFill(true);
                spb.setDrawOutline(true);
                spb.setOutlineColor(sc);
                spb.setOutlineSize(lpb.getWidth());
                Geometry geometry = graphic.getGeometry();
                if (geometry instanceof MultiLineString) {
                    for (LineString line : ((MultiLineString) geometry).getPolylines()) {
                        for (Coordinate p : line.getCoordinates()) {
                            this.drawPointSymbol(gl, p, spb);
                        }
                    }
                } else if (geometry instanceof LineString) {
                    for (Coordinate p : ((LineString) geometry).getCoordinates()) {
                        this.drawPointSymbol(gl, p, spb);
                    }
                }
            }
        } else {
            this.drawLineString(gl, graphic);
        }
    }

    /**
     * Draw a cap line string: a straight error bar segment with perpendicular
     * caps at both ends. The cap length is given in screen pixels.
     *
     * @param gl OpenGL pipeline
     * @param graphic Graphic with a CapLineString geometry
     */
    private void drawCapLineString(GL2 gl, Graphic graphic) {
        CapLineString cls = (CapLineString) graphic.getGeometry();
        if (cls.getPolylines().isEmpty()) {
            return;
        }
        java.util.List<Coordinate> ps = cls.getPolylines().get(0).getCoordinates();
        if (ps.size() < 2) {
            return;
        }
        Coordinate p0 = ps.get(0);
        Coordinate p1 = ps.get(1);
        float x0 = this.plot.transform.xRender(p0.x);
        float y0 = this.plot.transform.yRender(p0.y);
        float x1 = this.plot.transform.xRender(p1.x);
        float y1 = this.plot.transform.yRender(p1.y);
        float z0 = Double.isNaN(p0.z) ? (this.plot.is2D() ? 0.0f : Float.NaN)
                : (float) this.plot.transform.zRender(p0.z);
        float z1 = Double.isNaN(p1.z) ? (this.plot.is2D() ? 0.0f : Float.NaN)
                : (float) this.plot.transform.zRender(p1.z);
        ColorBreak cb = graphic.getLegendBreak();
        if (!(cb instanceof PolylineBreak)) {
            return;
        }
        PolylineBreak pb = (PolylineBreak) cb;
        float[] rgba = pb.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, pb.getWidth()) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        gl.glVertex3f(x0, y0, z0);
        gl.glVertex3f(x1, y1, z1);
        gl.glEnd();
        float capPix = cls.getCapLen();
        if (capPix > 0) {
            boolean horizontal = Math.abs(x1 - x0) >= Math.abs(y1 - y0);
            float midX = (x0 + x1) * 0.5f;
            float midY = (y0 + y1) * 0.5f;
            gl.glBegin(GL2.GL_LINES);
            if (horizontal) {
                float halfY = this.screenLengthToData(midX, midY, 0.0f, 1.0f, capPix) * 0.5f;
                gl.glVertex3f(x0, y0 - halfY, z0);
                gl.glVertex3f(x0, y0 + halfY, z0);
                gl.glVertex3f(x1, y1 - halfY, z1);
                gl.glVertex3f(x1, y1 + halfY, z1);
            } else {
                float halfX = this.screenLengthToData(midX, midY, 1.0f, 0.0f, capPix) * 0.5f;
                gl.glVertex3f(x0 - halfX, y0, z0);
                gl.glVertex3f(x0 + halfX, y0, z0);
                gl.glVertex3f(x1 - halfX, y1, z1);
                gl.glVertex3f(x1 + halfX, y1, z1);
            }
            gl.glEnd();
        }
    }

    private void drawLineString(GL2 gl, Graphic graphic) {
        
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            Geometry geometry = graphic.getGeometry();
            boolean isCurve = geometry.getGeometryType() == GeometryType.CURVE_LINE;
            MultiLineString shape;
            if (geometry instanceof MultiLineString) {
                shape = (MultiLineString) geometry;
            } else if (geometry instanceof LineString) {
                //A single LineString (including a one-element graphic
                //collection) still goes through the multi-line drawing path.
                shape = new MultiLineString(new LineString[]{(LineString) geometry});
            } else {
                return;
            }
            ColorBreak cb = graphic.getLegendBreak();
            if (cb.getBreakType() == BreakTypes.COLOR_BREAK_COLLECTION) {
                ColorBreakCollection cbc = (ColorBreakCollection) cb;
                LineString line = shape.getPolylines().get(0);
                java.util.List<Coordinate> ps = line.getCoordinates();
                float[] rgba;
                Coordinate p;
                gl.glLineWidth(((PolylineBreak) cbc.get(0)).getWidth() * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINE_STRIP);
                for (int i = 0; i < ps.size(); i++) {
                    PolylineBreak plb = (PolylineBreak) cbc.get(i);
                    rgba = plb.getColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(plb.getWidth() * this.plot.dpiScale);
                    p = ps.get(i);
                    float zz = Double.isNaN(p.z) ? (this.plot.is2D() ? 0.0f : Float.NaN) : (float) this.plot.transform.zRender(p.z);
                gl.glVertex3f((float) this.plot.transform.xRender(p.x), (float) this.plot.transform.yRender(p.y), zz);
                }
                gl.glEnd();
            } else {
                PolylineBreak pb = (PolylineBreak) cb;
                LineStyles lineStyle = pb.getStyle();
                boolean isFront = isFrontStyle(lineStyle);
                Color lineColor = isFront ? frontColor(lineStyle) : pb.getColor();
                float[] rgba = lineColor.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(pb.getWidth() * this.plot.dpiScale);
                this.applyLegendLineStipple(gl, lineStyle);
                for (LineString line : shape.getPolylines()) {
                    java.util.List<Coordinate> ps = this.getLineCoordinates(line, isCurve);
                    gl.glBegin(GL2.GL_LINE_STRIP);
                    for (Coordinate p : ps) {
                        float zz2 = Double.isNaN(p.z) ? (this.plot.is2D() ? 0.0f : Float.NaN) : (float) this.plot.transform.zRender(p.z);
                        gl.glVertex3f((float) this.plot.transform.xRender(p.x), (float) this.plot.transform.yRender(p.y), zz2);
                    }
                    gl.glEnd();
                    if (isFront) {
                        this.drawFrontSymbols(gl, ps, lineStyle);
                        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                        gl.glLineWidth(pb.getWidth() * this.plot.dpiScale);
                    }
                }
                gl.glDisable(GL2.GL_LINE_STIPPLE);
            }
        }
    }

    /**
     * Is the line style a weather front style?
     *
     * @param style Line style
     * @return Is a weather front style or not
     */
    private static boolean isFrontStyle(LineStyles style) {
        return style == LineStyles.COLD_FRONT || style == LineStyles.WARM_FRONT
                || style == LineStyles.OCCLUDED_FRONT || style == LineStyles.STATIONARY_FRONT;
    }

    /**
     * The line color of a weather front style (same as the 2-D renderer).
     *
     * @param style Front line style
     * @return Color
     */
    private static Color frontColor(LineStyles style) {
        if (style == LineStyles.WARM_FRONT) {
            return Color.red;
        }
        if (style == LineStyles.OCCLUDED_FRONT) {
            return new Color(255, 0, 255);
        }
        return Color.blue;
    }

    /**
     * Draw the weather front symbols (triangles and semi-circles) along a line.
     * The symbols are placed every 30 screen pixels with the same layout as the
     * 2-D renderer (Draw.drawPolyline): cold front - blue triangles, warm front
     * - red semi-circles, occluded front - magenta triangles and semi-circles
     * on opposite sides, stationary front - alternating blue triangles and red
     * semi-circles.
     *
     * @param gl GL
     * @param ps Line points (data coordinates)
     * @param style Front line style
     */
    private void drawFrontSymbols(GL2 gl, java.util.List<Coordinate> ps, LineStyles style) {
        java.util.List<Coordinate> spts = new java.util.ArrayList<>();
        for (Coordinate p : ps) {
            float zz = Double.isNaN(p.z) ? 0.0f : (float) this.plot.transform.zRender(p.z);
            Vector2f sp = this.toScreen((float) this.plot.transform.xRender(p.x),
                    (float) this.plot.transform.yRender(p.y), zz);
            spts.add(new Coordinate(sp.x, sp.y));
        }
        java.util.List<double[]> pos = new LineString(spts).getPositions(30);
        if (pos == null || pos.isEmpty()) {
            return;
        }
        boolean clip = this.plot.clipPlane;
        if (clip) {
            this.disableClipPlane(gl);
        }
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glOrtho(0, this.plot.width, 0, this.plot.height, -1, 1);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        boolean lighting = gl.glIsEnabled(GL2.GL_LIGHTING);
        boolean depthTest = gl.glIsEnabled(GL2.GL_DEPTH_TEST);
        gl.glDisable(GL2.GL_DEPTH_TEST);
        gl.glDisable(GL2.GL_LIGHTING);
        float r = 8.0f * this.plot.dpiScale;
        for (int i = 0; i < pos.size(); i++) {
            double[] pp = pos.get(i);
            Color c;
            int type;   //0 - triangle, 1 - up semicircle, 2 - down semicircle
            switch (style) {
                case WARM_FRONT:
                    c = Color.red;
                    type = 1;
                    break;
                case OCCLUDED_FRONT:
                    c = new Color(255, 0, 255);
                    type = i % 2 == 0 ? 0 : 2;
                    break;
                case STATIONARY_FRONT:
                    if (i % 2 == 0) {
                        c = Color.blue;
                        type = 0;
                    } else {
                        c = Color.red;
                        type = 1;
                    }
                    break;
                default:    //COLD_FRONT
                    c = Color.blue;
                    type = 0;
                    break;
            }
            float[] cc = c.getRGBComponents(null);
            gl.glColor4f(cc[0], cc[1], cc[2], cc[3]);
            float cx = (float) pp[0];
            float cy = (float) pp[1];
            double ang = Math.toRadians(pp[2]);
            float ux = (float) Math.cos(ang);
            float uy = (float) Math.sin(ang);
            float vx = -uy;
            float vy = ux;
            gl.glBegin(GL2.GL_POLYGON);
            if (type == 0) {
                //The base of the triangle sits on the line (not its centre), the
                //same as the 2-D drawPoint_Simple_Up: height 3/4 size, half base
                //1/4*sqrt(3) size
                gl.glVertex2f(cx + 1.5f * r * vx, cy + 1.5f * r * vy);
                gl.glVertex2f(cx - 0.8660254f * r * ux, cy - 0.8660254f * r * uy);
                gl.glVertex2f(cx + 0.8660254f * r * ux, cy + 0.8660254f * r * uy);
            } else {
                double start = type == 1 ? 0 : Math.PI;
                for (int k = 0; k <= 16; k++) {
                    double a = start + Math.PI * k / 16;
                    float lx = (float) (r * Math.cos(a));
                    float ly = (float) (r * Math.sin(a));
                    gl.glVertex2f(cx + lx * ux + ly * vx, cy + lx * uy + ly * vy);
                }
            }
            gl.glEnd();
        }
        if (depthTest) {
            gl.glEnable(GL2.GL_DEPTH_TEST);
        }
        if (lighting) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        if (clip) {
            this.enableClipPlane(gl);
        }
    }

    /**
     * Draw a weather front line graphic (plot with linestyle=cold_front etc.
     * or geoshow). The curve interpolation has already been applied to the
     * vertex array (see LineGraphic.updateVertex).
     */
    private void drawFrontLineGraphic(GL2 gl, LinealGraphic graphic, LineStyles style) {
        if (graphic.getVertexPosition() == null) {
            graphic.updateVertex();
        }
        float[] vp = graphic.getVertexPosition();
        java.util.List<Integer> nums = graphic.getLinePointNumbers();
        if (vp == null || nums == null) {
            return;
        }
        PolylineBreak pb = graphic.getLegendBreak() instanceof PolylineBreak
                ? (PolylineBreak) graphic.getLegendBreak() : null;
        float[] rgba = frontColor(style).getRGBComponents(null);
        float width = pb != null ? pb.getWidth() : 1.0f;
        int idx = 0;
        for (int i = 0; i < nums.size(); i++) {
            int np = nums.get(i);
            java.util.List<Coordinate> ps = new java.util.ArrayList<>();
            for (int k = 0; k < np; k++) {
                int j = (idx + k) * 3;
                ps.add(new Coordinate(vp[j], vp[j + 1], vp[j + 2]));
            }
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, width * this.plot.dpiScale));
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (Coordinate p : ps) {
                float zz = Double.isNaN(p.z) ? 0.0f : (float) this.plot.transform.zRender(p.z);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), zz);
            }
            gl.glEnd();
            this.drawFrontSymbols(gl, ps, style);
            idx += np;
        }
    }

    /**
     * Get the coordinates used to draw a line. A curve line (iscurve=True) is
     * interpolated with the same cardinal spline as the 2-D renderer.
     *
     * @param line Line string
     * @param curve Is a curve line or not
     * @return Coordinates to draw
     */
    private java.util.List<Coordinate> getLineCoordinates(LineString line, boolean curve) {
        java.util.List<Coordinate> ps = line.getCoordinates();
        if (curve && ps.size() > 2) {
            Coordinate[] coords = ps.toArray(new Coordinate[ps.size()]);
            coords = org.meteoinfo.geometry.geoprocess.Spline.cardinalSpline(coords, 5);
            ps = new java.util.ArrayList<>(java.util.Arrays.asList(coords));
        }
        return ps;
    }

    private void drawPipe(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            PipeShape shape = (PipeShape) graphic.getGeometry();
            ColorBreak cb = graphic.getLegendBreak();
            shape.transform(plot.transform);
            Pipe pipe = shape.getPipe();
            int count = pipe.getContourCount();
            if (cb.getBreakType() == BreakTypes.COLOR_BREAK_COLLECTION) {
                ColorBreakCollection cbc = (ColorBreakCollection) cb;
                float[] rgba;
                for (int i = 0; i < count - 1; i++) {
                    PolylineBreak plb = (PolylineBreak) cbc.get(i);
                    rgba = plb.getColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    List<Vector3f> c1 = pipe.getContour(i);
                    List<Vector3f> c2 = pipe.getContour(i+1);
                    List<Vector3f> n1 = pipe.getNormal(i);
                    List<Vector3f> n2 = pipe.getNormal(i+1);
                    gl.glBegin(GL_TRIANGLE_STRIP);
                    for(int j = 0; j < c2.size(); ++j)
                    {
                        gl.glNormal3fv(JOGLUtil.toArray(n2.get(j)), 0);
                        gl.glVertex3fv(JOGLUtil.toArray(c2.get(j)), 0);
                        gl.glNormal3fv(JOGLUtil.toArray(n1.get(j)), 0);
                        gl.glVertex3fv(JOGLUtil.toArray(c1.get(j)), 0);
                    }
                    gl.glEnd();
                }
                gl.glEnd();
            } else {
                PolylineBreak pb = (PolylineBreak) cb;
                float[] rgba = pb.getColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                for(int i = 0; i < count - 1; i++)
                {
                    List<Vector3f> c1 = pipe.getContour(i);
                    List<Vector3f> c2 = pipe.getContour(i+1);
                    List<Vector3f> n1 = pipe.getNormal(i);
                    List<Vector3f> n2 = pipe.getNormal(i+1);
                    gl.glBegin(GL_TRIANGLE_STRIP);
                    for(int j = 0; j < (int)c2.size(); ++j)
                    {
                        gl.glNormal3fv(JOGLUtil.toArray(n2.get(j)), 0);
                        gl.glVertex3fv(JOGLUtil.toArray(c2.get(j)), 0);
                        gl.glNormal3fv(JOGLUtil.toArray(n1.get(j)), 0);
                        gl.glVertex3fv(JOGLUtil.toArray(c1.get(j)), 0);
                    }
                    gl.glEnd();
                }
            }
        }
    }

    /**
     * Draw a 2-D wind arrow in screen (pixel) space. The length and the head are
     * screen sized (like the 2-D chart renderer), so the arrows keep the same
     * apparent size when the map extent changes.
     */
    /**
     * Draw a wind barb in the data x-y plane (z = 0) with the GL. The wind barb
     * offsets are defined in screen pixels (like the 2D drawing), they are
     * converted to data units with the axes pixel/data scale so that the barb
     * sticks to the x-y plane in a 3-D view instead of being drawn in screen
     * space.
     *
     * @param gl GL2
     * @param graphic Wind barb graphic
     */
    private void drawWindBarbGL(GL2 gl, Graphic graphic) {
        Geometry geom = graphic.getGeometry();
        if (!(geom instanceof WindBarb)) {
            return;
        }
        if (!(graphic.getLegendBreak() instanceof PointBreak)) {
            return;
        }
        if (this.plot.getPositionArea() == null || this.plot.drawExtent == null) {
            return;
        }
        WindBarb wb = (WindBarb) geom;
        PointBreak pb = (PointBreak) graphic.getLegendBreak();
        Coordinate c = wb.getCoordinate();
        if (c == null || Double.isNaN(c.x) || Double.isNaN(c.y)) {
            return;
        }
        double dw = Math.abs(this.plot.drawExtent.maxX - this.plot.drawExtent.minX);
        double dh = Math.abs(this.plot.drawExtent.maxY - this.plot.drawExtent.minY);
        if (dw <= 0 || dh <= 0 || this.plot.getPositionArea().getWidth() <= 0
                || this.plot.getPositionArea().getHeight() <= 0) {
            return;
        }
        double pxPerX = this.plot.getPositionArea().getWidth() / dw;
        double pxPerY = this.plot.getPositionArea().getHeight() / dh;

        //Wind barb lines as screen pixel offsets from the anchor (y down),
        //the same as Draw.drawWindBarb of the 2D renderer
        java.util.List<float[]> segs = new java.util.ArrayList<>();
        //Enlarge the wind barb: the 2D barb is pb.getSize()*2 pixels long,
        //draw the GL barb 1.5 times that long so that the barbs are clearer
        double len = pb.getSize() * 3;
        double aLen = len;
        double rad = wb.angle * Math.PI / 180;
        double ex = len * Math.sin(rad);
        double ey = -len * Math.cos(rad);
        segs.add(new float[]{0f, 0f, (float) ex, (float) ey});
        len = len / 2;
        double e1x, e1y;
        if (wb.windSpeesLine.W20 > 0) {
            for (int i = 0; i < wb.windSpeesLine.W20; i++) {
                e1x = ex - len * Math.sin(rad - 105.0 * Math.PI / 180.0);
                e1y = ey + len * Math.cos(rad - 105.0 * Math.PI / 180.0);
                segs.add(new float[]{(float) ex, (float) ey, (float) e1x, (float) e1y});
                ex -= aLen / 8 * Math.sin(rad);
                ey += aLen / 8 * Math.cos(rad);
                segs.add(new float[]{(float) ex, (float) ey, (float) e1x, (float) e1y});
            }
            ex -= aLen / 8 * Math.sin(rad);
            ey += aLen / 8 * Math.cos(rad);
        }
        if (wb.windSpeesLine.W4 > 0) {
            for (int i = 0; i < wb.windSpeesLine.W4; i++) {
                e1x = ex - len * Math.sin(rad - 120.0 * Math.PI / 180.0);
                e1y = ey + len * Math.cos(rad - 120.0 * Math.PI / 180.0);
                segs.add(new float[]{(float) ex, (float) ey, (float) e1x, (float) e1y});
                ex -= aLen / 8 * Math.sin(rad);
                ey += aLen / 8 * Math.cos(rad);
            }
        }
        if (wb.windSpeesLine.W2 > 0) {
            len = len / 2;
            e1x = ex - len * Math.sin(rad - 120.0 * Math.PI / 180.0);
            e1y = ey + len * Math.cos(rad - 120.0 * Math.PI / 180.0);
            segs.add(new float[]{(float) ex, (float) ey, (float) e1x, (float) e1y});
        }

        boolean lighting = gl.glIsEnabled(GL2.GL_LIGHTING);
        if (lighting) {
            gl.glDisable(GL2.GL_LIGHTING);
        }
        Color color = pb.getColor();
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1f, pb.getOutlineSize() * this.plot.dpiScale));
        double z = this.plot.transform.zRender(0.0);
        gl.glBegin(GL2.GL_LINES);
        for (float[] s : segs) {
            gl.glVertex3d(this.plot.transform.xRender(c.x + s[0] / pxPerX),
                    this.plot.transform.yRender(c.y - s[1] / pxPerY), z);
            gl.glVertex3d(this.plot.transform.xRender(c.x + s[2] / pxPerX),
                    this.plot.transform.yRender(c.y - s[3] / pxPerY), z);
        }
        gl.glEnd();
        if (lighting) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
    }

    /**
     * Draw a wind arrow in the data x-y plane (z = 0) with the GL. The arrow
     * offsets are defined in screen pixels (as the 2D drawing does), they are
     * converted to data units with the axes pixel/data scale so that the
     * arrows are clipped by the axes frame and stick to the data plane in a
     * 3-D view. The arrows are drawn 2 times the size of the 2D arrow (shaft,
     * head width and head length) so that the wind vectors are clearer.
     *
     * @param gl GL2
     * @param graphic Wind arrow graphic
     */
    private void drawWindArrow(GL2 gl, Graphic graphic) {
        Geometry geom = graphic.getGeometry();
        if (!(geom instanceof WindArrow)) {
            return;
        }
        if (!(graphic.getLegendBreak() instanceof ArrowBreak)) {
            return;
        }
        if (this.plot.getPositionArea() == null || this.plot.drawExtent == null) {
            return;
        }
        WindArrow arrow = (WindArrow) geom;
        ArrowBreak pb = (ArrowBreak) graphic.getLegendBreak();
        Coordinate c = arrow.getCoordinate();
        if (c == null || Double.isNaN(c.x) || Double.isNaN(c.y)) {
            return;
        }
        double dw = Math.abs(this.plot.drawExtent.maxX - this.plot.drawExtent.minX);
        double dh = Math.abs(this.plot.drawExtent.maxY - this.plot.drawExtent.minY);
        if (dw <= 0 || dh <= 0 || this.plot.getPositionArea().getWidth() <= 0
                || this.plot.getPositionArea().getHeight() <= 0) {
            return;
        }
        double pxPerX = this.plot.getPositionArea().getWidth() / dw;
        double pxPerY = this.plot.getPositionArea().getHeight() / dh;

        //Size the arrow in device pixels so its logical size stays the same on
        //HiDPI surfaces.  The legacy 2-D size is windSpeed * size / 10 pixels;
        //the previous hard-coded factor 2 made standard-DPI screens twice as
        //large as intended while only approximating HiDPI scaling.
        float dpiScale = this.plot.dpiScale > 0 ? this.plot.dpiScale : 1.0f;
        double zoom = pb.getSize() / 10.0 * dpiScale;
        double len = arrow.length * zoom;
        double angle = arrow.angle + 180;
        if (angle >= 360) {
            angle -= 360;
        }
        double rad = angle * Math.PI / 180;
        double dx = Math.sin(rad);
        double dy = Math.cos(rad);
        float headLength = pb.getHeadLength() * dpiScale;
        float headWidth = pb.getHeadWidth() * dpiScale;
        if (len <= headLength) {
            if (pb.isAutoScale()) {
                if (len < 2 * dpiScale) {
                    len = 2 * dpiScale;
                }
                headWidth = (float) (headWidth * len / headLength);
                headLength = (float) len;
            }
        }

        boolean lighting = gl.glIsEnabled(GL2.GL_LIGHTING);
        if (lighting) {
            gl.glDisable(GL2.GL_LIGHTING);
        }
        float[] rgba = pb.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        double z = this.plot.transform.zRender(0.0);

        if (len > headLength) {
            //extend the shaft a little into the head so the line and the
            //filled head touch (no gap after rasterization)
            double shaftLen = len - headLength
                    + Math.min(2.5 * dpiScale, headLength * 0.5);
            gl.glLineWidth(Math.max(1f, pb.getWidth() * this.plot.dpiScale));
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3d(this.plot.transform.xRender(c.x), this.plot.transform.yRender(c.y), z);
            gl.glVertex3d(this.plot.transform.xRender(c.x + shaftLen * dx / pxPerX),
                    this.plot.transform.yRender(c.y + shaftLen * dy / pxPerY), z);
            gl.glEnd();
        }
        float overhang = pb.getOverhang();
        if (overhang > 1) {
            overhang = 1;
        } else if (overhang < 0) {
            overhang = 0;
        }
        //arrow head vertices (pixel offsets from the anchor, y up), same
        //geometry as the 2D Draw.drawArraw: the notch is at the shaft end and
        //the swept back corners are behind it -> there is no gap between the
        //shaft line and the head
        double tipLen = len - overhang * headLength;
        double notchLen = len - headLength;
        double backLen = len - headLength * (1 + overhang);
        double tipX = tipLen * dx;
        double tipY = tipLen * dy;
        double nX = -dy * headWidth * 0.5;
        double nY = dx * headWidth * 0.5;
        double backX = backLen * dx;
        double backY = backLen * dy;
        double notchX = notchLen * dx;
        double notchY = notchLen * dy;
        gl.glBegin(GL2.GL_TRIANGLES);
        //first half: tip, swept back corner, notch
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, tipX, tipY);
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, backX + nX, backY + nY);
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, notchX, notchY);
        //second half: tip, notch, other swept back corner
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, tipX, tipY);
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, notchX, notchY);
        this.windArrowVertex(gl, c, pxPerX, pxPerY, z, backX - nX, backY - nY);
        gl.glEnd();

        if (lighting) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
    }

    /**
     * A wind arrow vertex: pixel offset from the anchor converted to data
     * units.
     */
    private void windArrowVertex(GL2 gl, Coordinate c, double pxPerX, double pxPerY,
            double z, double ox, double oy) {
        gl.glVertex3d(this.plot.transform.xRender(c.x + ox / pxPerX),
                this.plot.transform.yRender(c.y + oy / pxPerY), z);
    }

    /**
     * Render z: a NaN z (a 2-D geometry, e.g. the result of a JTS buffer) is
     * drawn on the z=0 plane instead of producing NaN vertices (which would not
     * be drawn at all).
     */
    private float renderZ(double z) {
        if (Double.isNaN(z)) {
            return 0.0f;
        }
        return this.plot.transform.zRender((float) z);
    }

    protected void drawPolygonShape(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            MultiPolygon shape = (MultiPolygon) graphic.getGeometry();
            PolygonBreak pb = (PolygonBreak) graphic.getLegendBreak();
            java.util.List<Polygon> polygons = shape.getPolygons();
            for (int i = 0; i < polygons.size(); i++) {
                Polygon polygonZ = polygons.get(i);
                if (pb.isDrawFill()) {
                    if (polygonZ instanceof TessPolygon) {
                        drawTessPolygon(gl, (TessPolygon) polygonZ, pb);
                    } else {
                        if (polygonZ.getOutLine().size() <= 5) {
                            drawConvexPolygon(gl, polygonZ, pb);
                        } else {
                            TessPolygon tessPolygon = new TessPolygon(polygonZ);
                            drawTessPolygon(gl, tessPolygon, pb);
                            polygons.set(i, tessPolygon);
                        }
                    }
                } else {
                    drawPolygon(gl, polygonZ, pb);
                }
            }
        }
    }

    private void drawTessPolygon(GL2 gl, TessPolygon tessPolygon, PolygonBreak aPGB) {
        if (aPGB.isDrawFill() && aPGB.getColor().getAlpha() > 0) {
            gl.glEnable(GL2.GL_POLYGON_OFFSET_FILL);
            gl.glPolygonOffset(1.0f, 1.0f);
            //2-D axes: the draw order defines the visibility of overlapping
            //polygons at the same z, so the fills must not be depth tested
            //(the polygon offset would make a later polygon fail the depth
            //test against an earlier one)
            if (this.plot.is2D()) {
                gl.glDepthFunc(GL2.GL_ALWAYS);
            }

            float[] rgba = aPGB.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);

            if (tessPolygon.getTriangles() != null) {
                try {
                    gl.glBegin(GL2.GL_TRIANGLES);
                    for (Triangle triangle : tessPolygon.getTriangles()) {
                        for (Vector3f p : triangle.getPoints()) {
                            gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
                        }
                    }
                    gl.glEnd();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            if (this.plot.is2D()) {
                gl.glDepthFunc(GL2.GL_LEQUAL);
            }
        }
        if (aPGB.isDrawOutline()) {
            float[] rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            Coordinate p;
            for (int i = 0; i < tessPolygon.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) tessPolygon.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();

            if (tessPolygon.hasHoles()) {
                java.util.List<Coordinate> newPList;
                for (int h = 0; h < tessPolygon.getHoleLines().size(); h++) {
                    gl.glBegin(GL2.GL_LINE_STRIP);
                    newPList = (java.util.List<Coordinate>) tessPolygon.getHoleLines().get(h);
                    for (int j = 0; j < newPList.size(); j++) {
                        p = newPList.get(j);
                        float zz2 = Double.isNaN(p.z) ? (this.plot.is2D() ? 0.0f : Float.NaN) : (float) this.plot.transform.zRender(p.z);
                        gl.glVertex3f((float) this.plot.transform.xRender(p.x), (float) this.plot.transform.yRender(p.y), zz2);
                    }
                    gl.glEnd();
                }
            }
            gl.glDisable(GL2.GL_POLYGON_OFFSET_FILL);
        }
    }

    private void drawPolygon(GL2 gl, Polygon aPG, PolygonBreak aPGB) {
        if (aPGB.isDrawFill() && aPGB.getColor().getAlpha() > 0) {
            gl.glEnable(GL2.GL_POLYGON_OFFSET_FILL);
            gl.glPolygonOffset(1.0f, 1.0f);

            float[] rgba = aPGB.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);

            try {
                TessPolygon tessPolygon = new TessPolygon(aPG);
                gl.glBegin(GL2.GL_TRIANGLES);
                for (Triangle triangle : tessPolygon.getTriangles()) {
                    for (Vector3f p : triangle.getPoints()) {
                        gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
                    }
                }
                gl.glEnd();
                aPG = tessPolygon;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (aPGB.isDrawOutline()) {
            float[] rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            Coordinate p;
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();

            if (aPG.hasHoles()) {
                java.util.List<Coordinate> newPList;
                gl.glBegin(GL2.GL_LINE_STRIP);
                for (int h = 0; h < aPG.getHoleLines().size(); h++) {
                    newPList = (java.util.List<Coordinate>) aPG.getHoleLines().get(h);
                    for (int j = 0; j < newPList.size(); j++) {
                        p = newPList.get(j);
                        gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
                    }
                }
                gl.glEnd();
            }
            gl.glDisable(GL2.GL_POLYGON_OFFSET_FILL);
        }
    }

    private void drawConvexPolygon(GL2 gl, Polygon aPG, PolygonBreak aPGB) {
        Coordinate p;
        if (aPGB.isDrawFill()) {
            float[] rgba = aPGB.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_POLYGON);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }

        if (aPGB.isDrawOutline()) {
            float[] rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }
    }

    private void drawQuadsPolygons(GL2 gl, GraphicCollection graphic) {
        Coordinate p;
        for (int i = 0; i < graphic.getNumGraphics(); i++) {
            Graphic gg = graphic.getGraphicN(i);
            boolean isDraw = true;
            if (this.plot.clipPlane)
                isDraw = this.intersectsDrawExtent(gg.getExtent());

            if (isDraw) {
                MultiPolygon shape = (MultiPolygon) gg.getGeometry();
                PolygonBreak pb = (PolygonBreak) gg.getLegendBreak();
                for (Polygon poly : shape.getPolygons()) {
                    drawQuads(gl, poly, pb);
                }
            }
        }
    }

    private void drawQuads(GL2 gl, Polygon aPG, PolygonBreak aPGB) {
        Coordinate p;
        float[] rgba = aPGB.getColor().getRGBComponents(null);
        if (aPGB.isDrawFill()) {
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }

        if (aPGB.isDrawOutline()) {
            rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }
    }

    private void drawTrianglePolygons(GL2 gl, GraphicCollection graphic) {
        Coordinate p;
        for (int i = 0; i < graphic.getNumGraphics(); i++) {
            Graphic gg = graphic.getGraphicN(i);
            boolean isDraw = true;
            if (this.plot.clipPlane)
                isDraw = this.intersectsDrawExtent(gg.getExtent());

            if (isDraw) {
                MultiPolygon shape = (MultiPolygon) gg.getGeometry();
                PolygonBreak pb = (PolygonBreak) gg.getLegendBreak();
                for (Polygon poly : shape.getPolygons()) {
                    drawTriangle(gl, poly, pb);
                }
            }
        }
    }

    private void drawTriangle(GL2 gl, Polygon aPG, PolygonBreak aPGB) {
        Coordinate p;
        float[] rgba = aPGB.getColor().getRGBComponents(null);
        if (aPGB.isDrawFill()) {
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }

        if (aPGB.isDrawOutline()) {
            rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i < aPG.getOutLine().size(); i++) {
                p = ((java.util.List<Coordinate>) aPG.getOutLine()).get(i);
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }
    }

    private void drawTriangle(GL2 gl, Coordinate[] points, PolygonBreak aPGB) {
        Coordinate p;
        float[] rgba = aPGB.getColor().getRGBComponents(null);
        if (aPGB.isDrawFill()) {
            gl.glEnable(GL2.GL_POLYGON_OFFSET_FILL);
            gl.glPolygonOffset(1.0f, 1.0f);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            float[] x0 = points[0].toFloatArray();
            float[] x1 = points[1].toFloatArray();
            float[] x2 = points[2].toFloatArray();
            gl.glBegin(GL2.GL_TRIANGLES);
            if (this.plot.lighting.isEnable()) {
                float[] normal = JOGLUtil.normalize(x0, x1, x2);
                gl.glNormal3fv(normal, 0);
            }
            gl.glVertex3fv(x0, 0);
            gl.glVertex3fv(x1, 0);
            gl.glVertex3fv(x2, 0);
            gl.glEnd();
        }

        if (aPGB.isDrawOutline()) {
            rgba = aPGB.getOutlineColor().getRGBComponents(null);
            gl.glLineWidth(aPGB.getOutlineSize() * this.plot.dpiScale);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i < 3; i++) {
                p = points[i];
                gl.glVertex3f(this.plot.transform.xRender(p.x), this.plot.transform.yRender(p.y), this.renderZ(p.z));
            }
            gl.glEnd();
        }
    }

    private void drawIsosurface(GL2 gl, IsosurfaceGraphics isosurface) {
        java.util.List<Coordinate[]> triangles = isosurface.getTriangles();
        PolygonBreak pgb = (PolygonBreak) isosurface.getLegendBreak();
        for (Coordinate[] triangle : triangles) {
            this.drawTriangle(gl, triangle, pgb);
        }
    }

    /**
     * Convert an axes data coordinate to the geographic position (lon/lat) used
     * by the web map tiles. Plain axes and lon-lat map axes use the identity.
     */
    protected Coordinate getWebMapGeoPosition(Coordinate dataPosition) {
        return dataPosition;
    }

    /**
     * Project a geographic position (lon/lat) to the axes data coordinate.
     */
    protected Coordinate getWebMapDataPosition(Coordinate geoPosition) {
        return geoPosition;
    }

    /**
     * Web map scale (tile pixels per data unit) at the given zoom level.
     */
    protected double getWebMapScale(int zoom, double width, double height, WebMapImage wmi) {
        Point2D center = wmi.getCenter();
        TileFactoryInfo info = wmi.getTileFactory().getInfo();
        double minx = center.getX() - width / 2.;
        double miny = center.getY() - height / 2.;
        double maxx = center.getX() + width / 2.;
        double maxy = center.getY() + height / 2.;
        GeoPosition pos1 = GeoUtil.getPosition(new Point2D.Double(minx, miny), zoom, info);
        GeoPosition pos2 = GeoUtil.getPosition(new Point2D.Double(maxx, maxy), zoom, info);
        Coordinate p1 = this.getWebMapDataPosition(new Coordinate(pos1.getLongitude(), pos1.getLatitude()));
        Coordinate p2 = this.getWebMapDataPosition(new Coordinate(pos2.getLongitude(), pos2.getLatitude()));
        if (pos2.getLongitude() - pos1.getLongitude() < 360.0 && pos2.getLongitude() <= 180) {
            double xlen = Math.abs(p2.x - p1.x);
            if (xlen == 0) {
                return 0;
            }
            return width / xlen;
        } else {
            double ylen = Math.abs(p2.y - p1.y);
            if (ylen == 0) {
                return 0;
            }
            return height / ylen;
        }
    }

    /**
     * Draw a web map background layer: fetch the tiles covering the axes area
     * and draw them as images (the same behaviour as the 2-D map plot).
     */
    protected void drawWebMap(GL2 gl, WebMapImage wmi) {
        if (this.plot.drawExtent == null || this.plot.width <= 0 || this.plot.height <= 0) {
            return;
        }
        if (wmi.getTileFactory() == null || wmi.getTileFactory().getInfo() == null) {
            return;
        }
        //Geographic center of the axes
        Coordinate center = new Coordinate((this.plot.drawExtent.minX + this.plot.drawExtent.maxX) / 2,
                (this.plot.drawExtent.minY + this.plot.drawExtent.maxY) / 2);
        Coordinate geoCenter = this.getWebMapGeoPosition(center);
        wmi.setAddressLocation(new GeoPosition(geoCenter.y, geoCenter.x));
        TileFactoryInfo info = wmi.getTileFactory().getInfo();

        //Screen area of the axes
        Vector2f p0 = this.toScreen((float) this.plot.drawExtent.minX, (float) this.plot.drawExtent.minY, 0f);
        Vector2f p1 = this.toScreen((float) this.plot.drawExtent.maxX, (float) this.plot.drawExtent.maxY, 0f);
        double areaX = Math.min(p0.x, p1.x);
        double areaY = Math.min(p0.y, p1.y);
        double areaW = Math.abs(p1.x - p0.x);
        double areaH = Math.abs(p1.y - p0.y);
        if (areaW < 1 || areaH < 1) {
            return;
        }
        //The axes scale: screen pixels per data unit
        double xScale = areaW / Math.abs(this.plot.drawExtent.maxX - this.plot.drawExtent.minX);

        //Choose the zoom level
        int minZoom = info.getMinimumZoomLevel();
        int maxZoom = info.getMaximumZoomLevel();
        int newZoom = minZoom;
        double scale = wmi.getWebMapScale();
        int oldZoom = wmi.getZoom();
        for (int i = maxZoom; i >= minZoom; i--) {
            wmi.setZoom(i);
            scale = this.getWebMapScale(i, areaW, areaH, wmi);
            if (xScale < scale) {
                newZoom = i;
                break;
            }
        }
        if (scale <= 0) {
            wmi.setZoom(oldZoom);
            return;
        }
        wmi.setWebMapScale(scale);
        wmi.setZoom(newZoom);
        Point2D tileCenter = wmi.getCenter();

        //Screen pixels per tile pixel (the tiles are scaled to the axes scale)
        double ratio = xScale / scale;
        double viewportX = tileCenter.getX() - areaW / ratio / 2;
        double viewportY = tileCenter.getY() - areaH / ratio / 2;
        int tileSize = wmi.getTileFactory().getTileSize(newZoom);
        Dimension mapSize = wmi.getTileFactory().getMapSize(newZoom);
        int numWide = (int) (areaW / ratio / tileSize) + 2;
        int numHigh = (int) (areaH / ratio / tileSize) + 2;
        int tpx = (int) Math.floor(viewportX / tileSize);
        int tpy = (int) Math.floor(viewportY / tileSize);
        Tile loadListenerTile = null;
        for (int x = 0; x <= numWide; x++) {
            for (int y = 0; y <= numHigh; y++) {
                int itpx = x + tpx;
                int itpy = y + tpy;
                if (itpy < 0 || itpy >= mapSize.getHeight()) {
                    continue;
                }
                Tile tile = wmi.getTileFactory().getTile(itpx, itpy, newZoom);
                if (!tile.isLoaded()) {
                    tile.addUniquePropertyChangeListener("loaded", testWebMapListener());
                    continue;
                }
                BufferedImage image = tile.getImage();
                if (image == null) {
                    continue;
                }
                double sx0 = areaX + (itpx * tileSize - viewportX) * ratio;
                double sx1 = sx0 + tileSize * ratio;
                double sy1 = areaY + areaH - (itpy * tileSize - viewportY) * ratio;
                double sy0 = sy1 - tileSize * ratio;
                //The screen y here is bottom-up (the same convention as
                //toScreen), so use fromScreen (bottom-up) to get the data
                //coordinates: screenToData expects the component (top-down) y
                Vector2f d0 = this.fromScreen((float) sx0, (float) sy1);
                Vector2f d1 = this.fromScreen((float) sx1, (float) sy0);
                double xmin = Math.min(d0.x, d1.x);
                double xmax = Math.max(d0.x, d1.x);
                double ymin = Math.min(d0.y, d1.y);
                double ymax = Math.max(d0.y, d1.y);
                Graphic tg = GraphicFactory.createImage(image, xmin, xmax, ymin, ymax,
                        0, "z", "nearest");
                this.drawImage(gl, tg);
            }
        }
    }

    private PropertyChangeListener webMapListener;
    private boolean webMapRepaintScheduled;

    private PropertyChangeListener testWebMapListener() {
        if (this.webMapListener == null) {
            this.webMapListener = new PropertyChangeListener() {
                @Override
                public void propertyChange(PropertyChangeEvent evt) {
                    if (!(plot.drawable instanceof Component)) {
                        return;
                    }
                    synchronized (plot) {
                        if (AxesRenderer.this.webMapRepaintScheduled) {
                            return;
                        }
                        AxesRenderer.this.webMapRepaintScheduled = true;
                    }
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            synchronized (plot) {
                                AxesRenderer.this.webMapRepaintScheduled = false;
                            }
                            Component c = (Component) plot.drawable;
                            if (c instanceof GLChartPanel) {
                                //GLJPanel only refreshes its offscreen frame
                                //when display() runs: use the same path as the
                                //zoom/drag handlers instead of a plain repaint
                                ((GLChartPanel) c).repaintNew();
                            } else {
                                c.repaint();
                            }
                        }
                    });
                }
            };
        }
        return this.webMapListener;
    }

    private void drawImage(GL2 gl, Graphic graphic) {
        Image ishape = (Image) graphic.getGeometry();
        BufferedImage image = ishape.getImage();
        Texture texture = this.imageTextureCache.get(image);
        if (texture == null) {
            BufferedImage key = image;
            //A sub-image (BufferedImage.getSubimage) shares the raster of its
            //parent image. The texture upload assumes the raster belongs to the
            //image itself, so a sub-image is drawn as horizontal stripes;
            //copying it to a standalone image fixes that.
            int dataSize = image.getRaster().getDataBuffer().getSize();
            int neededSize = image.getWidth() * image.getHeight()
                    * image.getRaster().getNumDataElements();
            if (dataSize > neededSize) {
                int type = image.getType() == 0 ? BufferedImage.TYPE_INT_ARGB : image.getType();
                BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), type);
                java.awt.Graphics2D g2 = copy.createGraphics();
                g2.drawImage(image, 0, 0, null);
                g2.dispose();
                image = copy;
            }
            texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
            this.imageTextureCache.put(key, texture);
        }
        int idTexture = texture.getTextureObject();
        java.util.List<Coordinate> coords = ishape.getCoords();

        gl.glEnable(GL2.GL_TEXTURE_2D);
        gl.glColor3f(1f, 1f, 1f);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, idTexture);

        // Texture parameterization. The interpolation of the image decides the
        // texture filter: nearest (the default, no smoothing) keeps the raster
        // pixels visible, bilinear / bicubic smooth the image when it is
        // magnified.
        Object interp = ishape.getInterpolation();
        boolean smooth = false;
        if (interp instanceof String) {
            String s = ((String) interp).toLowerCase();
            smooth = s.equals("bilinear") || s.equals("linear")
                    || s.equals("bicubic") || s.equals("cubic");
        } else {
            smooth = interp == RenderingHints.VALUE_INTERPOLATION_BILINEAR
                    || interp == RenderingHints.VALUE_INTERPOLATION_BICUBIC;
        }
        int filter = smooth ? GL2.GL_LINEAR : GL2.GL_NEAREST;
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, filter);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, filter);

        // Draw image
        // The image coordinates are given in the order bottom-left, bottom-right,
        // top-right, top-left (see GraphicFactory.createImage). AWT textures keep
        // the first image row at t = 1, so the bottom vertices use t = 1 and the
        // top vertices t = 0.
        gl.glBegin(GL2.GL_QUADS);
        // Front Face
        gl.glTexCoord2f(0.0f, 1.0f);
        gl.glVertex3f((float) coords.get(0).x, (float) coords.get(0).y, (float) coords.get(0).z);
        gl.glTexCoord2f(1.0f, 1.0f);
        gl.glVertex3f((float) coords.get(1).x, (float) coords.get(1).y, (float) coords.get(1).z);
        gl.glTexCoord2f(1.0f, 0.0f);
        gl.glVertex3f((float) coords.get(2).x, (float) coords.get(2).y, (float) coords.get(2).z);
        gl.glTexCoord2f(0.0f, 0.0f);
        gl.glVertex3f((float) coords.get(3).x, (float) coords.get(3).y, (float) coords.get(3).z);
        gl.glEnd();

        // Unbinding the texture
        gl.glBindTexture(GL2.GL_TEXTURE_2D, 0);
        gl.glDisable(GL2.GL_TEXTURE_2D);
    }

    /**
     * Drop the cached image textures. Called when the GL context is lost or
     * recreated, since the texture objects only exist in their own context.
     *
     * @param gl GL context used to destroy the textures, may be null
     */
    void clearImageTextureCache(GL2 gl) {
        if (gl != null) {
            for (Texture t : this.imageTextureCache.values()) {
                if (t != null) {
                    try {
                        t.destroy(gl);
                    } catch (Exception e) {
                        //The context may already be gone
                    }
                }
            }
        }
        this.imageTextureCache.clear();
    }

    private void drawImage(GL2 gl) throws IOException {
        File im = new File("D:\\Temp\\image\\lenna.jpg ");
        BufferedImage image = ImageIO.read(im);
        Texture t = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        //Texture t = TextureIO.newTexture(im, true);
        //Texture t = this.plot.imageCache.get(image);
        int idTexture = t.getTextureObject(gl);

        gl.glColor3f(1f, 1f, 1f);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, idTexture);

//        // Texture parameterization
//        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, GL2.GL_LINEAR_MIPMAP_LINEAR);
//        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, GL2.GL_LINEAR);
        // Draw image
        gl.glBegin(GL2.GL_QUADS);
        // Front Face
        gl.glTexCoord2f(0.0f, 0.0f);
        gl.glVertex3f(-1.0f, -1.0f, 1.0f);
        gl.glTexCoord2f(1.0f, 0.0f);
        gl.glVertex3f(1.0f, -1.0f, 1.0f);
        gl.glTexCoord2f(1.0f, 1.0f);
        gl.glVertex3f(1.0f, 1.0f, 1.0f);
        gl.glTexCoord2f(0.0f, 1.0f);
        gl.glVertex3f(-1.0f, 1.0f, 1.0f);
        gl.glEnd();

        // Unbinding the texture
        gl.glBindTexture(GL2.GL_TEXTURE_2D, 0);
    }

    private void drawTexture(GL2 gl, Graphic graphic) {
        TextureShape ishape = (TextureShape) graphic.getGeometry();
        ishape.updateTexture(gl);
        int idTexture = ishape.getTextureID();
        java.util.List<Coordinate> coords = ishape.getCoords();
        int xRepeat = ishape.getXRepeat();
        int yRepeat = ishape.getYRepeat();
        float width = (float) (coords.get(1).x - coords.get(0).x);
        float height = (float) (coords.get(1).y - coords.get(2).y);
        width = width * (xRepeat - 1);
        height = height * (yRepeat - 1);

        gl.glEnable(GL2.GL_TEXTURE_2D);
        gl.glColor3f(1f, 1f, 1f);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, idTexture);

        // Texture parameterization
        //gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, GL2.GL_NEAREST);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, GL2.GL_LINEAR_MIPMAP_LINEAR);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, GL2.GL_LINEAR);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_S, GL2.GL_REPEAT);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_T, GL2.GL_REPEAT);

        // Draw image
        gl.glBegin(GL2.GL_QUADS);
        // Front Face
        //gl.glTexCoord2f(0.0f, 0.0f);
        gl.glTexCoord2f(0.0f, 1.0f * yRepeat);
        gl.glVertex3f((float) coords.get(0).x, (float) coords.get(0).y + height, (float) coords.get(0).z);
        //gl.glTexCoord2f(1.0f, 0.0f);
        gl.glTexCoord2f(1.0f * xRepeat, 1.0f * yRepeat);
        gl.glVertex3f((float) coords.get(1).x + width, (float) coords.get(1).y + height, (float) coords.get(1).z);
        //gl.glTexCoord2f(1.0f, 1.0f);
        gl.glTexCoord2f(1.0f * xRepeat, 0.0f);
        gl.glVertex3f((float) coords.get(2).x + width, (float) coords.get(2).y, (float) coords.get(2).z);
        //gl.glTexCoord2f(0.0f, 1.0f);
        gl.glTexCoord2f(0.0f, 0.0f);
        gl.glVertex3f((float) coords.get(3).x, (float) coords.get(3).y, (float) coords.get(3).z);
        gl.glEnd();
        gl.glFlush();

        // Unbinding the texture
        gl.glBindTexture(GL2.GL_TEXTURE_2D, 0);
        gl.glDisable(GL2.GL_TEXTURE_2D);
    }

    void drawTexture(GL2 gl, Texture texture, Rectangle2D rect) {
        drawTexture(gl, texture, rect, 0);
    }

    void drawTexture(GL2 gl, Texture texture, Rectangle2D rect, float angle) {
        int idTexture = texture.getTextureObject(gl);
        int width = texture.getWidth();
        int height = texture.getHeight();

        gl.glEnable(GL2.GL_TEXTURE_2D);
        gl.glColor3f(1f, 1f, 1f);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, idTexture);

        // Texture parameterization
        int filter = GL2.GL_NEAREST;
        if (angle != 0 && angle != 90) {
            filter = GL_LINEAR;
        }
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, filter);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, filter);

        // Draw image
        gl.glBegin(GL2.GL_QUADS);
        // Front Face
        gl.glTexCoord2f(0.0f, 1.0f);
        gl.glVertex2f((float) rect.getX(), (float) rect.getY());
        gl.glTexCoord2f(1.0f, 1.0f);
        gl.glVertex2f((float) rect.getMaxX(), (float) rect.getY());
        gl.glTexCoord2f(1.0f, 0.0f);
        gl.glVertex2f((float) rect.getMaxX(), (float) rect.getMaxY());
        gl.glTexCoord2f(0.0f, 0.0f);
        gl.glVertex2f((float) rect.getX(), (float) rect.getMaxY());
        gl.glEnd();
        gl.glFlush();

        // Unbinding the texture
        gl.glBindTexture(GL2.GL_TEXTURE_2D, 0);
        gl.glDisable(GL2.GL_TEXTURE_2D);
    }

    void drawCircle(GL2 gl, float z, float radius, PolygonBreak bb) {
        drawCircle(gl, z, radius, bb, false);
    }

    void drawCircle(GL2 gl, float z, float radius, PolygonBreak bb, boolean clockwise) {
        int points = 100;
        java.util.List<float[]> vertex = new ArrayList<>();
        double angle = 0.0;
        if (clockwise) {
            for (int i = points - 1; i >= 0; i--) {
                angle = 2 * Math.PI * i / points;
                vertex.add(new float[]{(float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius, z});
            }
        } else {
            for (int i = 0; i < points; i++) {
                angle = 2 * Math.PI * i / points;
                vertex.add(new float[]{(float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius, z});
            }
        }

        if (bb.isDrawFill()) {
            float[] rgba = bb.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLE_FAN);
            if (this.plot.lighting.isEnable()) {
                int ii = points / 4;
                float[] normal;
                normal = JOGLUtil.normalize(vertex.get(0), vertex.get(ii), vertex.get(ii * 2));
                gl.glNormal3fv(normal, 0);
            }
            for(int i =0; i < points;i++){
                gl.glVertex3f(vertex.get(i)[0], vertex.get(i)[1], vertex.get(i)[2]);
            }
            gl.glEnd();
        }

        if (bb.isDrawOutline()) {
            float[] rgba = bb.getOutlineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(bb.getOutlineSize() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            for (int i = 0; i < points; i++) {
                gl.glVertex3f(vertex.get(i)[0], vertex.get(i)[1], vertex.get(i)[2]);
            }
            gl.glEnd();
        }
    }

    void drawCubic(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            Cubic cubic = (Cubic) graphic.getGeometry();
            BarBreak bb = (BarBreak) graphic.getLegendBreak();
            java.util.List<Coordinate> ps = cubic.getCoordinates();
            java.util.List<float[]> vertex = new ArrayList<>();
            for (Coordinate p : ps) {
                vertex.add(new float[]{(float) p.x, (float) p.y, (float) p.z});
            }

            gl.glEnable(GL2.GL_POLYGON_OFFSET_FILL);
            gl.glPolygonOffset(1.0f, 1.0f);
            int[][] index = cubic.getIndex();
            float[] rgba = bb.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            for (int[] ii : index) {
                if (this.plot.lighting.isEnable()) {
                    float[] normal = JOGLUtil.normalize(vertex.get(ii[0]), vertex.get(ii[1]), vertex.get(ii[2]));
                    gl.glNormal3fv(normal, 0);
                }
                for (int i : ii) {
                    gl.glVertex3f(vertex.get(i)[0], vertex.get(i)[1], vertex.get(i)[2]);
                }
            }
            gl.glEnd();
            gl.glDisable(GL2.GL_POLYGON_OFFSET_FILL);

            if (bb.isDrawOutline()) {
                rgba = bb.getOutlineColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(bb.getOutlineSize() * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                for (int[] ii : cubic.getLineIndex()) {
                    for (int i : ii) {
                        gl.glVertex3f(vertex.get(i)[0], vertex.get(i)[1], vertex.get(i)[2]);
                    }
                }
                gl.glEnd();
            }
        }
    }

    void drawCylinder(GL2 gl, Graphic graphic) {
        boolean isDraw = true;
        if (this.plot.clipPlane)
            isDraw = this.intersectsDrawExtent(graphic.getExtent());

        if (isDraw) {
            Cylinder cylinder = (Cylinder) graphic.getGeometry();
            BarBreak bb = (BarBreak) graphic.getLegendBreak();
            java.util.List<Coordinate> ps = cylinder.getCoordinates();
            java.util.List<float[]> vertex = new ArrayList<>();
            for (Coordinate p : ps) {
                vertex.add(new float[]{(float) p.x, (float) p.y, (float) p.z});
            }
            double height = vertex.get(1)[2] - vertex.get(0)[2];

            gl.glPushMatrix();
            gl.glPushAttrib(GL2.GL_POLYGON_BIT); // includes GL_CULL_FACE
            gl.glDisable(GL2.GL_CULL_FACE); // draw from all sides

            float[] rgba = bb.getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glTranslatef(vertex.get(0)[0], vertex.get(0)[1], vertex.get(0)[2]);
            GLUquadric cone_obj = this.glu.gluNewQuadric();
            this.glu.gluCylinder(cone_obj, cylinder.getRadius(), cylinder.getRadius(), height, 100, 1);
            bb.setDrawOutline(false);
            this.drawCircle(gl, (float) height, (float) cylinder.getRadius(), bb);
            this.drawCircle(gl, 0.f, (float) cylinder.getRadius(), bb, true);

            gl.glPopAttrib(); // GL_CULL_FACE
            gl.glPopMatrix();
        }
    }


    /**
     * Whether a legend scheme is a numeric unique value scheme, i.e. its break
     * values are increasing numbers. Such schemes are used as color block
     * boundaries (for example contourf with explicit levels and colors), so
     * the colorbar ticks must be placed at the block boundaries.
     *
     * @param ls Legend scheme
     * @return True for a numeric unique value scheme
     */
    boolean isNumericUniqueScheme(LegendScheme ls) {
        if (ls.getLegendType() != LegendType.UNIQUE_VALUE) {
            return false;
        }
        double prev = -Double.MAX_VALUE;
        for (ColorBreak cb : ls.getLegendBreaks()) {
            double v;
            try {
                v = Double.parseDouble(cb.getStartValue().toString());
            } catch (Exception ex) {
                return false;
            }
            if (v <= prev) {
                return false;
            }
            prev = v;
        }
        return true;
    }

    /**
     * Draw the chart texts added by {addText}.
     *
     * @param gl GL context
     */
    void drawTexts(GL2 gl) {
        if (this.plot.texts == null || this.plot.texts.isEmpty()) {
            return;
        }
        gl.glDepthFunc(GL.GL_ALWAYS);
        //Annotations added by text() must not be clipped by the axes area or
        //its render viewport: draw them in the viewport of the whole canvas
        //(like the 2D axes, whose texts are not clipped by the axes limits)
        int[] savedViewport = this.viewport.clone();
        int savedWidth = this.plot.width;
        int savedHeight = this.plot.height;
        int[] glViewport = new int[4];
        gl.glGetIntegerv(GL2.GL_VIEWPORT, glViewport, 0);
        this.textScreenOffsetX = savedViewport[0];
        this.textScreenOffsetY = savedViewport[1];
        gl.glViewport(0, 0, this.plot.canvasWidth, this.plot.canvasHeight);
        this.plot.width = this.plot.canvasWidth;
        this.plot.height = this.plot.canvasHeight;
        try {
            for (ChartText text : this.plot.texts) {
                if (text == null || text.getTexts() == null || text.getTexts().isEmpty()) {
                    continue;
                }
                float vx = (float) text.getX();
                float vy = (float) text.getY();
                if (text.getCoordinateType() == CoordinateType.AXES) {
                    vx = (float) (this.plot.axesExtent.minX + text.getX()
                            * (this.plot.axesExtent.maxX - this.plot.axesExtent.minX));
                    vy = (float) (this.plot.axesExtent.minY + text.getY()
                            * (this.plot.axesExtent.maxY - this.plot.axesExtent.minY));
                }

                this.drawString(gl, text, vx, vy, 0.0f, text.getXAlign(), text.getYAlign(),
                        text.getAngle(), (float) text.getXShift(), (float) text.getYShift());
            }
        } finally {
            gl.glViewport(glViewport[0], glViewport[1], glViewport[2], glViewport[3]);
            this.viewport = savedViewport;
            this.plot.width = savedWidth;
            this.plot.height = savedHeight;
            this.textScreenOffsetX = 0f;
            this.textScreenOffsetY = 0f;
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    void disableClipPlane(GL2 gl) {
        gl.glDisable(GL2.GL_CLIP_PLANE0);
        gl.glDisable(GL2.GL_CLIP_PLANE1);
        gl.glDisable(GL2.GL_CLIP_PLANE2);
        gl.glDisable(GL2.GL_CLIP_PLANE3);
        gl.glDisable(GL2.GL_CLIP_PLANE4);
        gl.glDisable(GL2.GL_CLIP_PLANE5);
    }

    void enableClipPlane(GL2 gl) {
        // Clip planes are evaluated in render coordinates: fixed-function
        // vertices are already converted with xRender/yRender/zRender, so the
        // planes must use the same space. The bounds are sorted so inverted
        // axes keep a valid clipping box.
        float rx0 = this.plot.transform.xRender(Math.min(this.plot.axesExtent.minX, this.plot.axesExtent.maxX));
        float rx1 = this.plot.transform.xRender(Math.max(this.plot.axesExtent.minX, this.plot.axesExtent.maxX));
        float ry0 = this.plot.transform.yRender(Math.min(this.plot.axesExtent.minY, this.plot.axesExtent.maxY));
        float ry1 = this.plot.transform.yRender(Math.max(this.plot.axesExtent.minY, this.plot.axesExtent.maxY));
        float rz0 = this.plot.transform.zRender(Math.min(this.plot.axesExtent.minZ, this.plot.axesExtent.maxZ));
        float rz1 = this.plot.transform.zRender(Math.max(this.plot.axesExtent.minZ, this.plot.axesExtent.maxZ));
        if (!Float.isFinite(rz0) || !Float.isFinite(rz1)) {
            rz0 = -1.0f;
            rz1 = 1.0f;
        }
        float xMin = rx0 - (rx1 - rx0) * 0.001f;
        float xMax = rx1 + (rx1 - rx0) * 0.001f;
        float yMin = ry0 - (ry1 - ry0) * 0.001f;
        float yMax = ry1 + (ry1 - ry0) * 0.001f;
        float zMin = rz0 - (rz1 - rz0) * 0.001f;
        float zMax = rz1 + (rz1 - rz0) * 0.001f;

        gl.glClipPlane(GL2.GL_CLIP_PLANE0, new double[]{-1, 0, 0, xMax}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE0);
        gl.glClipPlane(GL2.GL_CLIP_PLANE1, new double[]{1, 0, 0, -xMin}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE1);
        gl.glClipPlane(GL2.GL_CLIP_PLANE2, new double[]{0, -1, 0, yMax}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE2);
        gl.glClipPlane(GL2.GL_CLIP_PLANE3, new double[]{0, 1, 0, -yMin}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE3);
        gl.glClipPlane(GL2.GL_CLIP_PLANE4, new double[]{0, 0, -1, zMax}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE4);
        gl.glClipPlane(GL2.GL_CLIP_PLANE5, new double[]{0, 0, 1, -zMin}, 0);
        gl.glEnable(GL2.GL_CLIP_PLANE5);
    }

    protected void setLight(GL2 gl) {
        //Set lighting
        if (this.plot.lighting.isEnable()) {

            this.plot.lighting.start(gl);
            //keep material colors
            //gl.glColorMaterial(GL_FRONT_AND_BACK, GL2.GL_DIFFUSE);
            gl.glColorMaterial(GL2.GL_FRONT_AND_BACK, GL2.GL_AMBIENT_AND_DIFFUSE);
            gl.glEnable(GL2.GL_COLOR_MATERIAL);
            //double side normalize
            gl.glLightModeli(GL2.GL_LIGHT_MODEL_TWO_SIDE, GL2.GL_TRUE);
            //gl.glEnable(GL2.GL_RESCALE_NORMAL);
            gl.glEnable(GL2.GL_NORMALIZE);
            //gl.glMaterialfv(GL2.GL_FRONT_AND_BACK, GL2.GL_DIFFUSE, FloatBuffer.wrap(this.plot.lighting.mat_diffuse));
        }
    }

    /**
     * @param gl The GL context.
     * @param glu The GL unit.
     * @param distance The distance from the screen.
     */
    private void setCamera(GL2 gl, GLU glu, float distance) {
        // Change to projection matrix.
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glLoadIdentity();

        // Perspective.
        float widthHeightRatio = (float) this.viewport[2] / (float) this.viewport[3];
        glu.gluPerspective(45, widthHeightRatio, 1, 1000);
        glu.gluLookAt(0, 0, distance, 0, 0, 0, 0, 1, 0);
        //glu.gluLookAt(0, 0, 0, 0, 0, -1, 0, 1, 0);

        // Change back to model view matrix.
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glLoadIdentity();
    }

    /**
     * Hook for renderers that draw a projection boundary below the data
     * graphics.  Plain axes draw nothing.
     *
     * @param gl GL context
     */
    protected void drawBoundaryFill(GL2 gl) {
    }

    /**
     * Hook for renderers that draw a projection boundary above the data
     * graphics.  Plain axes draw nothing.
     *
     * @param gl GL context
     */
    protected void drawBoundary(GL2 gl) {
    }

    /**
     * Whether the 2-D axes frame is redrawn above the data graphics.  Polar
     * and pie renderers override this because their circular frame is not a
     * rectangular box.
     *
     * @return True when the rectangular base/box should be redrawn
     */
    protected boolean shouldRedrawFrameAboveData() {
        return this.plot.is2D();
    }

    /**
     * Extra space above the axes area reserved for a polar circular frame.
     *
     * @return Extra title top space in pixels
     */
    protected float getExtraTitleTopSpace() {
        return 0.0f;
    }

    /**
     * Fill the axes area with its background color. The renderer calls this for
     * every 2-D axes, also when the axes frame itself is hidden (axison=False),
     * so facecolor/bgcolor always paints the axes box. In a 3-D view the same
     * quad is the floor of the plot box (the plane z = zMin).
     */
    protected void drawBackground(GL2 gl) {
        if (this.plot.background == null) {
            return;
        }
        float xMin, xMax, yMin, yMax, zMin;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        float[] bg = this.plot.background.getRGBComponents(null);
        gl.glColor4f(bg[0], bg[1], bg[2], bg[3]);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glBegin(GL2.GL_QUADS);
        gl.glVertex3f(xMin, yMin, zMin);
        gl.glVertex3f(xMax, yMin, zMin);
        gl.glVertex3f(xMax, yMax, zMin);
        gl.glVertex3f(xMin, yMax, zMin);
        if (!this.plot.is2D()) {
            //Fill the two visible vertical walls as well so a 3-D axes has a
            //uniform background on its x-z and y-z panes.  Use the same wall
            //selection as drawBox(), so the chosen walls stay behind the data
            //for every camera azimuth.
            float zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);
            float xWall = (this.plot.angleY >= 180 && this.plot.angleY < 360) ? xMin : xMax;
            float yWall = (this.plot.angleY >= 90 && this.plot.angleY < 270) ? yMin : yMax;
            //x-z plane
            gl.glVertex3f(xWall, yMin, zMin);
            gl.glVertex3f(xWall, yMax, zMin);
            gl.glVertex3f(xWall, yMax, zMax);
            gl.glVertex3f(xWall, yMin, zMax);
            //y-z plane
            gl.glVertex3f(xMin, yWall, zMin);
            gl.glVertex3f(xMax, yWall, zMin);
            gl.glVertex3f(xMax, yWall, zMax);
            gl.glVertex3f(xMin, yWall, zMax);
        }
        gl.glEnd();
        gl.glEnable(GL.GL_DEPTH_TEST);
    }

    /**
     * Whether the axis is moved away from the plot area (positionType
     * OUTERWARD with a non-zero shift). The frame side at the plot edge is
     * then not drawn: the axis line is drawn at the shifted position.
     *
     * @param axis Axis
     * @return True when the axis is shifted outward
     */
    private boolean isAxisShiftedOut(Axis axis) {
        if (axis == null) {
            return false;
        }
        return axis.getPositionType() == PositionType.OUTERWARD && axis.getPosition() != 0;
    }

    protected void drawBase(GL2 gl) {
        if (this.plot.is2D() && !this.plot.xAxis.isVisible() && !this.plot.yAxis.isVisible()) {
            // Both axes hidden: no plot base either.
            return;
        }
        if (this.plot.is2D() && (this.plot.xAxis.getPositionType() == PositionType.DATA
                || this.plot.yAxis.getPositionType() == PositionType.DATA)) {
            // Axes placed at a data value: no base frame
            return;
        }
        float xMin, xMax, yMin, yMax, zMin;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);

        float[] rgba = this.plot.gridLine.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
        if (this.plot.is2D()) {
            //In 2-D the frame sides follow the axes: the bottom and left sides
            //are the visible x/y axes, while the top/right sides can be hidden
            //separately (xaxis/yaxis(location='top'/'right', visible=False))
            boolean bottom = this.plot.xAxis.isVisible() && !this.isAxisShiftedOut(this.plot.xAxis);
            boolean top = this.plot.xAxis.isVisible() && this.plot.topAxisVisible;
            boolean left = this.plot.yAxis.isVisible() && !this.isAxisShiftedOut(this.plot.yAxis);
            boolean right = this.plot.yAxis.isVisible() && this.plot.rightAxisVisible;
            gl.glBegin(GL2.GL_LINES);
            if (bottom) {
                gl.glVertex3f(xMin, yMin, zMin);
                gl.glVertex3f(xMax, yMin, zMin);
            }
            if (top) {
                gl.glVertex3f(xMin, yMax, zMin);
                gl.glVertex3f(xMax, yMax, zMin);
            }
            if (left) {
                gl.glVertex3f(xMin, yMin, zMin);
                gl.glVertex3f(xMin, yMax, zMin);
            }
            if (right) {
                gl.glVertex3f(xMax, yMin, zMin);
                gl.glVertex3f(xMax, yMax, zMin);
            }
            gl.glEnd();
            return;
        }
        gl.glBegin(GL2.GL_LINE_STRIP);
        gl.glVertex3f(xMin, yMax, zMin);
        gl.glVertex3f(xMin, yMin, zMin);
        gl.glVertex3f(xMax, yMin, zMin);
        gl.glVertex3f(xMax, yMax, zMin);
        gl.glVertex3f(xMin, yMax, zMin);
        gl.glEnd();
    }

    protected void drawBox(GL2 gl) {
        if (this.plot.is2D() && !this.plot.xAxis.isVisible() && !this.plot.yAxis.isVisible()) {
            // Both axes hidden: no plot frame either.
            return;
        }
        if (this.plot.is2D() && (this.plot.xAxis.getPositionType() == PositionType.DATA
                || this.plot.yAxis.getPositionType() == PositionType.DATA)) {
            // Axes placed at a data value (e.g. the origin) do not use the box
            return;
        }
        float xMin, xMax, yMin, yMax, zMin, zMax;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        if (this.plot.is2D()) {
            //A 2-D plot box is a flat frame, so all four sides are drawn with
            //the axis line style. The two faces of the 3-D box collapse to one
            //vertical and one horizontal edge in this view, which leaves the
            //frame open at the left and bottom (visible on an inset map with
            //the axis turned off).
            //A frame side follows its axis: the bottom and left sides are the
            //visible x/y axes, while the top/right sides can be hidden
            //separately (xaxis/yaxis(location='top'/'right', visible=False))
            Color frameColor = this.plot.xAxis.getLineColor() == null
                    ? Color.black : this.plot.xAxis.getLineColor();
            float[] frgba = frameColor.getRGBComponents(null);
            gl.glColor4f(frgba[0], frgba[1], frgba[2], frgba[3]);
            gl.glLineWidth(this.plot.xAxis.getLineWidth() * this.plot.dpiScale);
            boolean bottom = this.plot.xAxis.isVisible() && !this.isAxisShiftedOut(this.plot.xAxis);
            boolean top = this.plot.xAxis.isVisible() && this.plot.topAxisVisible;
            boolean left = this.plot.yAxis.isVisible() && !this.isAxisShiftedOut(this.plot.yAxis);
            boolean right = this.plot.yAxis.isVisible() && this.plot.rightAxisVisible;
            gl.glBegin(GL2.GL_LINES);
            if (bottom) {
                gl.glVertex3f(xMin, yMin, zMin);
                gl.glVertex3f(xMax, yMin, zMin);
            }
            if (top) {
                gl.glVertex3f(xMin, yMax, zMin);
                gl.glVertex3f(xMax, yMax, zMin);
            }
            if (left) {
                gl.glVertex3f(xMin, yMin, zMin);
                gl.glVertex3f(xMin, yMax, zMin);
            }
            if (right) {
                gl.glVertex3f(xMax, yMin, zMin);
                gl.glVertex3f(xMax, yMax, zMin);
            }
            gl.glEnd();
            return;
        }
        float[] rgba = this.plot.gridLine.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
        if (this.plot.angleY >= 180 && this.plot.angleY < 360) {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glVertex3f(xMin, yMin, zMax);
            gl.glVertex3f(xMin, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glEnd();
        } else {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glVertex3f(xMax, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMax);
            gl.glVertex3f(xMax, yMax, zMax);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glEnd();
        }
        if (this.plot.angleY >= 90 && this.plot.angleY < 270) {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMax);
            gl.glVertex3f(xMin, yMin, zMax);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glEnd();
        } else {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glVertex3f(xMax, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glEnd();
        }
    }

    protected void drawBoundingBox(GL2 gl) {
        float xMin, xMax, yMin, yMax, zMin, zMax;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        float[] rgba = this.plot.gridLine.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
        if (this.plot.angleY >= 180 && this.plot.angleY < 360) {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glVertex3f(xMax, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMax);
            gl.glVertex3f(xMax, yMax, zMax);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glEnd();
        } else {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glVertex3f(xMin, yMin, zMax);
            gl.glVertex3f(xMin, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glEnd();
        }
        if (this.plot.angleY >= 90 && this.plot.angleY < 270) {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glVertex3f(xMax, yMax, zMin);
            gl.glVertex3f(xMax, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMax);
            gl.glVertex3f(xMin, yMax, zMin);
            gl.glEnd();
        } else {
            gl.glBegin(GL2.GL_LINE_STRIP);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMin);
            gl.glVertex3f(xMax, yMin, zMax);
            gl.glVertex3f(xMin, yMin, zMax);
            gl.glVertex3f(xMin, yMin, zMin);
            gl.glEnd();
        }
    }

    protected void drawXYGridLine(GL2 gl) {
        float xMin, xMax, yMin, yMax, zMin, zMax;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        float[] rgba;
        float x, y, x1, y1, v;
        int skip;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;
        {
            if (this.plot.angleY >= 90 && this.plot.angleY < 270) {
                y = yMax;
                y1 = yMin;
            } else {
                y = yMin;
                y1 = yMax;
            }

            this.plot.xAxis.updateTickLabels();
            java.util.List<ChartText> tlabs = this.plot.xAxis.getTickLabels();
            float axisLen = this.toScreenLength(xMin, y, zMin, xMax, y, zMin);
            skip = this.getLabelGap(this.plot.xAxis.getTickLabelFont(), tlabs, axisLen, true);
            for (int i = 0; i < this.plot.xAxis.getTickValues().length; i += skip) {
                v = this.plot.transform.xRender(this.plot.xAxis.getTickValues()[i]);
                if (v < Math.min(xMin, xMax) || v > Math.max(xMin, xMax)) {
                    continue;
                }
                if (this.plot.is2D()) {
                    float gapLeft = Math.abs(this.toScreenLength(xMin, y, zMin, v, y, zMin));
                    float gapRight = Math.abs(this.toScreenLength(v, y, zMin, xMax, y, zMin));
                    if (Math.min(gapLeft, gapRight) < MIN_2D_GRID_GAP * this.plot.dpiScale) {
                        continue;
                    }
                }
                //v = this.plot.transform.transform_x(v);
                if (i == tlabs.size()) {
                    break;
                }

                //Draw grid line
                if (this.plot.gridLine.isDrawXLine()) {
                    rgba = this.plot.gridLine.getColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(v, y, zMin);
                    gl.glVertex3f(v, y1, zMin);
                    gl.glEnd();
                    if (this.plot.displayZ && this.plot.boxed) {
                        gl.glBegin(GL2.GL_LINES);
                        gl.glVertex3f(v, y1, zMin);
                        gl.glVertex3f(v, y1, zMax);
                        gl.glEnd();
                    }
                }
            }

            ////////////////////////////////////////////
            //y grid line
            if (this.plot.angleY >= 180 && this.plot.angleY < 360) {
                x = xMax;
                x1 = xMin;
            } else {
                x = xMin;
                x1 = xMax;
            }

            this.plot.yAxis.updateTickLabels();
            tlabs = this.plot.yAxis.getTickLabels();
            axisLen = this.toScreenLength(x, yMin, zMin, x, yMax, zMin);
            skip = this.getLabelGap(this.plot.yAxis.getTickLabelFont(), tlabs, axisLen);
            for (int i = 0; i < this.plot.yAxis.getTickValues().length; i += skip) {
                v = this.plot.transform.yRender(this.plot.yAxis.getTickValues()[i]);
                if (v < Math.min(yMin, yMax) || v > Math.max(yMin, yMax)) {
                    continue;
                }
                if (this.plot.is2D()) {
                    float gapBottom = Math.abs(this.toScreenLength(x, yMin, zMin, x, v, zMin));
                    float gapTop = Math.abs(this.toScreenLength(x, v, zMin, x, yMax, zMin));
                    if (Math.min(gapBottom, gapTop) < MIN_2D_GRID_GAP * this.plot.dpiScale) {
                        continue;
                    }
                }
                //v = this.plot.transform.transform_y(v);
                if (i == tlabs.size()) {
                    break;
                }

                //Draw grid line
                if (this.plot.gridLine.isDrawYLine()) {
                    rgba = this.plot.gridLine.getColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(x, v, zMin);
                    gl.glVertex3f(x1, v, zMin);
                    gl.glEnd();
                    if (this.plot.displayZ && this.plot.boxed) {
                        gl.glBegin(GL2.GL_LINES);
                        gl.glVertex3f(x1, v, zMin);
                        gl.glVertex3f(x1, v, zMax);
                        gl.glEnd();
                    }
                }
            }
        }
    }

    protected void drawZGridLine(GL2 gl) {
        float xMin, xMax, yMin, yMax, zMin, zMax;
        xMin = (float) this.plot.axesExtent.minX;
        xMax = (float) this.plot.axesExtent.maxX;
        yMin = (float) this.plot.axesExtent.minY;
        yMax = (float) this.plot.axesExtent.maxY;
        zMin = (float) this.plot.axesExtent.minZ;
        zMax = (float) this.plot.axesExtent.maxZ;
        /*xMin = this.plot.transform.transform_x((float) this.plot.axesExtent.minX);
        xMax = this.plot.transform.transform_x((float) this.plot.axesExtent.maxX);
        yMin = this.plot.transform.transform_y((float) this.plot.axesExtent.minY);
        yMax = this.plot.transform.transform_y((float) this.plot.axesExtent.maxY);
        zMin = this.plot.transform.transform_z((float) this.plot.axesExtent.minZ);
        zMax = this.plot.transform.transform_z((float) this.plot.axesExtent.maxZ);*/

        float[] rgba;
        float x, y, x1, y1, v;
        int skip;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;
        //z axis line
        if (this.plot.angleY < 90) {
            x = xMin;
            x1 = xMax;
            y = yMax;
            y1 = yMin;
        } else if (this.plot.angleY < 180) {
            x = xMax;
            x1 = xMin;
            y = yMax;
            y1 = yMin;
        } else if (this.plot.angleY < 270) {
            x = xMax;
            x1 = xMin;
            y = yMin;
            y1 = yMax;
        } else {
            x = xMin;
            x1 = xMax;
            y = yMin;
            y1 = yMax;
        }

        this.plot.zAxis.updateTickLabels();
        java.util.List<ChartText> tlabs = this.plot.zAxis.getTickLabels();
        float axisLen = this.toScreenLength(x, y, zMin, x, y, zMax);
        skip = this.getLabelGap(this.plot.zAxis.getTickLabelFont(), tlabs, axisLen);
        for (int i = 0; i < this.plot.zAxis.getTickValues().length; i += skip) {
            v = this.plot.transform.zRender(this.plot.zAxis.getTickValues()[i]);
            if (v < Math.min(zMin, zMax) || v > Math.max(zMin, zMax)) {
                continue;
            }
            //v = this.plot.transform.transform_z(v);
            if (i == tlabs.size()) {
                break;
            }

            //Draw grid line
            if (this.plot.gridLine.isDrawZLine() && this.plot.boxed) {
                rgba = this.plot.gridLine.getColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(this.plot.gridLine.getSize() * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINE_STRIP);
                gl.glVertex3f(x, y, v);
                if (x < x1) {
                    if (y > y1) {
                        gl.glVertex3f(x1, y, v);
                        gl.glVertex3f(x1, y1, v);
                    } else {
                        gl.glVertex3f(x, y1, v);
                        gl.glVertex3f(x1, y1, v);
                    }
                } else {
                    if (y > y1) {
                        gl.glVertex3f(x, y1, v);
                        gl.glVertex3f(x1, y1, v);
                    } else {
                        gl.glVertex3f(x1, y, v);
                        gl.glVertex3f(x1, y1, v);
                    }
                }
                gl.glEnd();
            }
        }
    }

    protected void drawGridLine(GL2 gl) {
        //Draw x/y grid line (the grid is independent of the axes frame:
        //grid(True) still draws the grid when axison=False)
        this.drawXYGridLine(gl);

        //Draw z grid line
        if (this.plot.displayZ) {
            this.drawZGridLine(gl);
        }
    }

    protected void drawBoxGrids(GL2 gl) {
        //Draw base
        if (this.plot.drawBase) {
            this.drawBase(gl);
        }

        //Draw box
        if (this.plot.boxed) {
            this.drawBox(gl);
        }

        //Draw grid lines
        this.drawGridLine(gl);
    }

    protected void drawAxis(GL2 gl) {
        
        float xMin, xMax, yMin, yMax, zMin, zMax;
        xMin = this.plot.transform.xRender(this.plot.axesExtent.minX);
        xMax = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        yMin = this.plot.transform.yRender(this.plot.axesExtent.minY);
        yMax = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        gl.glDepthFunc(GL.GL_ALWAYS);

        //Draw axis
        float[] rgba;
        float x, y, v;
        int skip;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        Vector3f center = this.plot.transform.getCenter();
        float strWidth, strHeight;
        if (this.plot.displayXY) {
            //Shared axis metrics (also used by the y axis ticks)
            float xAxisScreen = this.toScreenLength(xMin, yMin, zMin, xMax, yMin, zMin);
            float yAxisScreen = this.toScreenLength(xMin, yMin, zMin, xMin, yMax, zMin);
            float tickLen;
            java.util.List<ChartText> tlabs;
            //Draw x/y axis lines
            //x axis line
            if (this.plot.xAxis.isVisible()) {
            if (this.plot.topXAxis) {
                y = yMax;
            } else if (this.plot.angleY >= 90 && this.plot.angleY < 270) {
                y = yMax;
            } else {
                y = yMin;
            }
            // Position relative to the axes box: 0 is the bottom, 1 the top.
            if (this.plot.is2D() && this.plot.xAxis.getPositionType() == PositionType.AXES) {
                y = yMin + (float) this.plot.xAxis.getPosition() * (yMax - yMin);
            }
            // Position the x axis at a data value (e.g. y = 0)
            if (this.plot.is2D() && this.plot.xAxis.getPositionType() == PositionType.DATA) {
                float py = (float) this.plot.transform.yRender((float) this.plot.xAxis.getPosition());
                y = Math.max(Math.min(yMin, yMax), Math.min(Math.max(yMin, yMax), py));
            }
            // OUTERWARD position: shift the axis line, ticks and labels by the
            // given number of (logical) pixels away from the plot area
            if (this.plot.is2D() && this.plot.xAxis.getPositionType() == PositionType.OUTERWARD
                    && this.plot.xAxis.getPosition() != 0) {
                float shift = (float) this.plot.xAxis.getPosition() * this.plot.dpiScale
                        * Math.abs(yMax - yMin) / yAxisScreen;
                if (y < center.y) {
                    y -= shift;
                } else {
                    y += shift;
                }
            }
            rgba = this.plot.xAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.plot.xAxis.getLineWidth() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(xMin, y, zMin);
            gl.glVertex3f(xMax, y, zMin);
            gl.glEnd();

            //x axis ticks
            xAxisScreen = this.toScreenLength(xMin, yMin, zMin, xMax, yMin, zMin);
            yAxisScreen = this.toScreenLength(xMin, yMin, zMin, xMin, yMax, zMin);
            // Screen-based tick length in both 2-D and 3-D so the length
            // does not change with the view/zoom or with 2-D/3-D switching.
            float tickPixels = Math.max(Math.max(MIN_2D_TICK_LENGTH * this.plot.dpiScale,
                    (float) (this.plot.xAxis.getTickLength2D()
                    * Math.max(xAxisScreen, yAxisScreen))),
                    this.plot.xAxis.getTickLength() * this.plot.dpiScale) * 0.8f;
            tickLen = yAxisScreen > 0
                    ? (float) (tickPixels * Math.abs(yMax - yMin) / yAxisScreen)
                    : this.plot.xAxis.getTickLength() * this.plot.lenScale
                    * Math.abs(this.plot.transform.getYLength()) / 2;
            this.plot.xAxis.updateTickLabels();
            tlabs = this.plot.xAxis.getTickLabels();
            if (tlabs.size() > 0) {
                float axisLen = this.toScreenLength(xMin, y, zMin, xMax, y, zMin);
                skip = this.getLabelGap(this.plot.xAxis.getTickLabelFont(), tlabs, axisLen, true);
                float y1 = y > center.y ? y + tickLen : y - tickLen;
                // Tick lines point outward by default, inward when tickin=True
                boolean xTickIn = this.plot.xAxis.isInsideTick();
                float yTick = xTickIn ? (y > center.y ? y - tickLen : y + tickLen) : y1;
                float labelGap = (this.plot.is2D() && this.plot.xAxis.getPositionType() == PositionType.DATA ? 10.0f : 4.0f) * this.plot.dpiScale;
                if (this.plot.is2D()) {
                    xAlign = XAlign.CENTER;
                    yAlign = this.plot.topXAxis ? YAlign.BOTTOM : YAlign.TOP;
                } else {
                    if (this.plot.angleY < 90 || (this.plot.angleY >= 180 && this.plot.angleY < 270)) {
                        xAlign = XAlign.LEFT;
                    } else {
                        xAlign = XAlign.RIGHT;
                    }
                    if (this.plot.angleX > -120) {
                        yAlign = YAlign.TOP;
                    } else {
                        yAlign = YAlign.BOTTOM;
                    }
                }
                strWidth = 0.0f;
                strHeight = 0.0f;
                if (this.plot.xAxis.isDrawTickLabel()) {
                    this.updateTextRender(tlabs.get(0).getFont());
 
                }
                for (int i = 0; i < this.plot.xAxis.getTickValues().length; i += skip) {
                    v = this.plot.transform.xRender(this.plot.xAxis.getTickValues()[i]);
                    if (v < Math.min(xMin, xMax) || v > Math.max(xMin, xMax)) {
                        continue;
                    }
                    //v = this.plot.transform.transform_x(v);
                    if (i == tlabs.size()) {
                        break;
                    }

                    //Draw tick line
                    rgba = this.plot.xAxis.getTickColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.xAxis.getLineWidth() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(v, y, zMin);
                    gl.glVertex3f(v, yTick, zMin);
                    gl.glEnd();

                    //Draw tick label
                    if (this.plot.xAxis.isDrawTickLabel()) {
                        rect = this.plot.is2D()
                                ? drawString(gl, tlabs.get(i), v, y1, zMin, xAlign, yAlign,
                                0, 0, this.plot.topXAxis ? labelGap : -labelGap)
                                : drawString(gl, tlabs.get(i), v, y1, zMin, xAlign, yAlign);
                        if (strWidth < rect.getWidth()) {
                            strWidth = (float) rect.getWidth();
                        }
                        if (strHeight < rect.getHeight()) {
                            strHeight = (float) rect.getHeight();
                        }
                    }
                }

                //Draw x axis minor ticks
                if (this.plot.xAxis.isMinorTickVisible()) {
                    float y1m = y + (yTick - y) * 0.5f;
                    rgba = this.plot.xAxis.getTickColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.xAxis.getLineWidth() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    for (double mv : this.getMinorTickValues(this.plot.xAxis)) {
                        float vv = this.plot.transform.xRender(mv);
                        if (vv < Math.min(xMin, xMax) || vv > Math.max(xMin, xMax)) {
                            continue;
                        }
                        gl.glVertex3f(vv, y, zMin);
                        gl.glVertex3f(vv, y1m, zMin);
                    }
                    gl.glEnd();
                }

                //Draw x axis label
                if (this.plot.xAxis.isDrawLabel()) {
                    ChartText label = this.plot.xAxis.getLabel();
                    if (label != null) {
                        this.updateTextRender(label.getFont());
                        float angle = this.toScreenAngle(xMin, y, zMin, xMax, y, zMin);
                        angle = this.plot.is2D() ? 0.0f : (y < center.y ? 270 - angle : 90 - angle);
                        float yShift;
                        if (this.plot.is2D()) {
                            float xLabelHeight = Math.max(strHeight,
                                    this.plot.xAxis.getTickLabelFont().getSize2D());
                            yShift = labelGap + xLabelHeight + 2.0f * this.plot.dpiScale;
                            if (!this.plot.topXAxis) {
                                yShift = -yShift;
                            }
                        } else {
                            strWidth += this.plot.tickSpace * this.plot.dpiScale;
                            yShift = -strWidth;
                            if (this.plot.angleX <= -120) {
                                yShift = -yShift;
                            }
                        }
                        float x1 = (xMin + xMax) / 2;
                        drawString(gl, label, x1, y1, zMin, XAlign.CENTER, yAlign, angle,
                                (float) label.getXShift(), yShift + (float) label.getYShift());
                    }
                }
            }
            }

            ////////////////////////////////////////////
            //y axis line
            if (this.plot.yAxis.isVisible()) {
            boolean yAxisOnLeft = !(this.plot.angleY >= 180 && this.plot.angleY < 360);
            if (this.plot.isXInverted()) {
                // X inversion mirrors the data, but the y-axis itself should
                // stay on the same side of the plot as before.
                yAxisOnLeft = !yAxisOnLeft;
            }
            if (this.plot.rightYAxis) {
                yAxisOnLeft = false;
            }
            if (yAxisOnLeft) {
                x = xMin;
            } else {
                x = xMax;
            }
            // Position relative to the axes box: 0 is the left side, 1 the
            // right side.  A right-hand twin can be placed beyond the frame
            // with e.g. yaxis(position=['axes', 1.15]).
            if (this.plot.is2D() && this.plot.yAxis.getPositionType() == PositionType.AXES) {
                x = xMin + (float) this.plot.yAxis.getPosition() * (xMax - xMin);
            }
            // Position the y axis at a data value (e.g. x = 0)
            if (this.plot.is2D() && this.plot.yAxis.getPositionType() == PositionType.DATA) {
                float px = (float) this.plot.transform.xRender((float) this.plot.yAxis.getPosition());
                x = Math.max(Math.min(xMin, xMax), Math.min(Math.max(xMin, xMax), px));
            }
            // OUTERWARD position: shift the axis line, ticks and labels by the
            // given number of (logical) pixels away from the plot area
            if (this.plot.is2D() && this.plot.yAxis.getPositionType() == PositionType.OUTERWARD
                    && this.plot.yAxis.getPosition() != 0) {
                float shift = (float) this.plot.yAxis.getPosition() * this.plot.dpiScale
                        * Math.abs(xMax - xMin) / xAxisScreen;
                if (x < center.x) {
                    x -= shift;
                } else {
                    x += shift;
                }
            }
            rgba = this.plot.yAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.plot.yAxis.getLineWidth() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(x, yMin, zMin);
            gl.glVertex3f(x, yMax, zMin);
            gl.glEnd();

            //y axis ticks
            this.plot.yAxis.updateTickLabels();
            tlabs = this.plot.yAxis.getTickLabels();
            if (tlabs.size() > 0) {
                float axisLen = this.toScreenLength(x, yMin, zMin, x, yMax, zMin);
                skip = this.getLabelGap(this.plot.yAxis.getTickLabelFont(), tlabs, axisLen);
                float yTickPixels = Math.max(Math.max(MIN_2D_TICK_LENGTH * this.plot.dpiScale,
                        (float) (this.plot.yAxis.getTickLength2D()
                        * Math.max(xAxisScreen, yAxisScreen))),
                        this.plot.yAxis.getTickLength() * this.plot.dpiScale) * 0.8f;
                tickLen = xAxisScreen > 0
                        ? (float) (yTickPixels * Math.abs(xMax - xMin) / xAxisScreen)
                        : this.plot.yAxis.getTickLength() * this.plot.lenScale
                        * Math.abs(this.plot.transform.getXLength()) / 2;
                float x1 = x > center.x ? x + tickLen : x - tickLen;
                // Tick lines point outward by default, inward when tickin=True
                boolean yTickIn = this.plot.yAxis.isInsideTick();
                float xTick = yTickIn ? (x > center.x ? x - tickLen : x + tickLen) : x1;
                float labelGap = (this.plot.is2D() && this.plot.xAxis.getPositionType() == PositionType.DATA ? 10.0f : 4.0f) * this.plot.dpiScale;
                if (this.plot.is2D()) {
                    xAlign = this.plot.rightYAxis ? XAlign.LEFT : XAlign.RIGHT;
                    yAlign = YAlign.CENTER;
                } else {
                    if (this.plot.angleY < 90 || (this.plot.angleY >= 180 && this.plot.angleY < 270)) {
                        xAlign = XAlign.RIGHT;
                    } else {
                        xAlign = XAlign.LEFT;
                    }
                    if (this.plot.angleX > -120) {
                        yAlign = YAlign.TOP;
                    } else {
                        yAlign = YAlign.BOTTOM;
                    }
                }
                strWidth = 0.0f;
                strHeight = 0.0f;
                if (this.plot.yAxis.isDrawTickLabel()) {
                    this.updateTextRender(tlabs.get(0).getFont());
 
                }
                for (int i = 0; i < this.plot.yAxis.getTickValues().length; i += skip) {
                    v = this.plot.transform.yRender(this.plot.yAxis.getTickValues()[i]);
                    if (v < Math.min(yMin, yMax) || v > Math.max(yMin, yMax)) {
                        continue;
                    }
                    //v = this.plot.transform.transform_y(v);
                    if (i == tlabs.size()) {
                        break;
                    }

                    //Draw tick line
                    rgba = this.plot.yAxis.getTickColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.yAxis.getLineWidth() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(x, v, zMin);
                    gl.glVertex3f(xTick, v, zMin);
                    gl.glEnd();

                    //Draw tick label
                    if (this.plot.yAxis.isDrawTickLabel()) {
                        rect = this.plot.is2D()
                                ? drawString(gl, tlabs.get(i), x1, v, zMin, xAlign, yAlign,
                                0, this.plot.rightYAxis ? labelGap : -labelGap, 0)
                                : drawString(gl, tlabs.get(i), x1, v, zMin, xAlign, yAlign);
                        if (strWidth < rect.getWidth()) {
                            strWidth = (float) rect.getWidth();
                        }
                        if (strHeight < rect.getHeight()) {
                            strHeight = (float) rect.getHeight();
                        }
                    }
                }

                //Draw y axis minor ticks
                if (this.plot.yAxis.isMinorTickVisible()) {
                    float x1m = x + (xTick - x) * 0.5f;
                    rgba = this.plot.yAxis.getTickColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.plot.yAxis.getLineWidth() * this.plot.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    for (double mv : this.getMinorTickValues(this.plot.yAxis)) {
                        float vv = this.plot.transform.yRender(mv);
                        if (vv < Math.min(yMin, yMax) || vv > Math.max(yMin, yMax)) {
                            continue;
                        }
                        gl.glVertex3f(x, vv, zMin);
                        gl.glVertex3f(x1m, vv, zMin);
                    }
                    gl.glEnd();
                }

                //Draw y axis label
                if (this.plot.yAxis.isDrawLabel()) {
                    ChartText label = this.plot.yAxis.getLabel();
                    if (label != null) {
                        this.updateTextRender(label.getFont());
                        float angle = this.toScreenAngle(x, yMin, zMin, x, yMax, zMin);
                        angle = this.plot.is2D() ? 90.0f : (x > center.x ? 270 - angle : 90 - angle);
                        float yShift;
                        if (this.plot.is2D()) {
                            yShift = strWidth + labelGap
                                    + this.plot.tickSpace * this.plot.dpiScale
                                    + 12.0f * this.plot.dpiScale;
                            if (this.plot.rightYAxis) {
                                yShift = -yShift;
                            }
                        } else {
                            strWidth += this.plot.tickSpace * this.plot.dpiScale;
                            yShift = -strWidth;
                            if (this.plot.angleX <= -120) {
                                yShift = -yShift;
                            }
                        }
                        float y1 = (yMin + yMax) / 2;
                        // The label is rotated by 90 degrees in 2D: map the
                        // screen-space label shifts into the rotated space.
                        float labelXShift = 0;
                        float labelYShift = yShift;
                        if (this.plot.is2D()) {
                            labelXShift = (float) label.getYShift();
                            labelYShift = yShift - (float) label.getXShift();
                        }
                        drawString(gl, label, x1, y1, zMin, XAlign.CENTER, yAlign, angle,
                                labelXShift, labelYShift);
                        //drawString(gl, label, x1, y1, zMin, XAlign.CENTER, yAlign, 0, yShift);
                    }
                }
            }
            }
        }

        //Draw z axis
        if (this.plot.displayZ) {
            PointF loc = new PointF();
            if (this.plot.angleY < 90) {
                loc = new PointF(xMin, yMax);
            } else if (this.plot.angleY < 180) {
                loc = new PointF(xMax, yMax);
            } else if (this.plot.angleY < 270) {
                loc = new PointF(xMax, yMin);
            } else {
                loc = new PointF(xMin, yMin);
            }
            this.drawZAxis(gl, loc);
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    protected void drawZAxis(GL2 gl, PointF loc) {
        float[] rgba;
        float x, y, v;
        int skip;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;
        Vector3f center = this.plot.transform.getCenter();

        x = loc.X;
        y = loc.Y;
        float zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        float zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        //z axis line
        rgba = this.plot.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.zAxis.getLineWidth() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        gl.glVertex3f(x, y, zMin);
        gl.glVertex3f(x, y, zMax);
        gl.glEnd();

        //z axis ticks
        this.plot.zAxis.updateTickLabels();
        java.util.List<ChartText> tlabs = this.plot.zAxis.getTickLabels();
        float axisLen = this.toScreenLength(x, y, zMin, x, y, zMax);
        skip = this.getLabelGap(this.plot.zAxis.getTickLabelFont(), tlabs, axisLen);
        float x1 = x;
        float y1 = y;
        //Screen based tick length, same as the x and y axes
        float xMinA = this.plot.transform.xRender(this.plot.axesExtent.minX);
        float xMaxA = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        float yMinA = this.plot.transform.yRender(this.plot.axesExtent.minY);
        float yMaxA = this.plot.transform.yRender(this.plot.axesExtent.maxY);
        float xAxisScreen = this.toScreenLength(xMinA, yMinA, zMin, xMaxA, yMinA, zMin);
        float yAxisScreen = this.toScreenLength(xMinA, yMinA, zMin, xMinA, yMaxA, zMin);
        float zTickPixels = Math.max(Math.max(MIN_2D_TICK_LENGTH * this.plot.dpiScale,
                (float) (this.plot.zAxis.getTickLength2D() * axisLen)),
                this.plot.zAxis.getTickLength() * this.plot.dpiScale) * 0.8f;
        float yTickLen = yAxisScreen > 0
                ? (float) (zTickPixels * Math.abs(yMaxA - yMinA) / yAxisScreen)
                : this.plot.zAxis.getTickLength() * this.plot.lenScale * Math.abs(this.plot.transform.getYLength()) / 2;
        float xTickLen = xAxisScreen > 0
                ? (float) (zTickPixels * Math.abs(xMaxA - xMinA) / xAxisScreen)
                : this.plot.zAxis.getTickLength() * this.plot.lenScale * Math.abs(this.plot.transform.getXLength()) / 2;
        if (x < center.x) {
            if (y > center.y) {
                y1 += yTickLen;
            } else {
                x1 -= xTickLen;
            }
        } else {
            if (y > center.y) {
                x1 += xTickLen;
            } else {
                y1 -= yTickLen;
            }
        }
        xAlign = XAlign.RIGHT;
        yAlign = YAlign.CENTER;
        strWidth = 0.0f;
        if (this.plot.zAxis.isDrawTickLabel()) {
            this.updateTextRender(tlabs.get(0).getFont());
        }
        for (int i = 0; i < this.plot.zAxis.getTickValues().length; i += skip) {
            v = this.plot.transform.zRender(this.plot.zAxis.getTickValues()[i]);
            if (v < Math.min(zMin, zMax) || v > Math.max(zMin, zMax)) {
                continue;
            }
            //v = this.plot.transform.transform_z(v);
            if (i == tlabs.size()) {
                break;
            }

            //Draw tick line
            rgba = this.plot.zAxis.getTickColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.plot.zAxis.getLineWidth() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(x, y, v);
            gl.glVertex3f(x1, y1, v);
            gl.glEnd();

            //Draw tick label
            if (this.plot.zAxis.isDrawTickLabel()) {
                rect = drawString(gl, tlabs.get(i), x1, y1, v, xAlign, yAlign,
                        -this.plot.tickSpace * this.plot.dpiScale, 0);
                if (strWidth < rect.getWidth()) {
                    strWidth = (float) rect.getWidth();
                }
            }
        }

        //Draw z axis label
        if (this.plot.zAxis.isDrawLabel()) {
            ChartText label = this.plot.zAxis.getLabel();
            if (label != null) {
                this.updateTextRender(label.getFont());
                float yShift = strWidth + this.plot.tickSpace * 3 * this.plot.dpiScale;
                float z1 = (zMax + zMin) * 0.5f;
                drawString(gl, label, x1, y1, z1, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
            }
        }
    }

    protected void drawZAxis(GL2 gl, ZAxisOption zAxisOption) {
        Matrix4f mvMatrix = this.toMatrix(this.mvmatrix);
        gl.glPushMatrix();

        float[] rgba;
        float x, y, v;
        int skip;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;

        PointF loc = zAxisOption.getLocation();
        boolean left = zAxisOption.isLeft();

        x = loc.X;
        y = loc.Y;
        float zMin = this.plot.transform.zRender(this.plot.axesExtent.minZ);
        float zMax = this.plot.transform.zRender(this.plot.axesExtent.maxZ);

        //z axis line
        rgba = this.plot.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.plot.zAxis.getLineWidth() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        gl.glVertex3f(x, y, zMin);
        gl.glVertex3f(x, y, zMax);
        gl.glEnd();

        float axisLen = this.toScreenLength(x, y, zMin, x, y, zMax);

        //Load identity
        gl.glLoadIdentity();
        this.updateMatrix(gl);

        //z axis ticks
        Vector3f xyz, xyz1;
        this.plot.zAxis.updateTickLabels();
        java.util.List<ChartText> tlabs = this.plot.zAxis.getTickLabels();
        skip = this.getLabelGap(this.plot.zAxis.getTickLabelFont(), tlabs, axisLen);
        //Screen based tick length, same as the x and y axes
        float xMinB = this.plot.transform.xRender(this.plot.axesExtent.minX);
        float xMaxB = this.plot.transform.xRender(this.plot.axesExtent.maxX);
        float yMinB = this.plot.transform.yRender(this.plot.axesExtent.minY);
        float zTickPixels = Math.max(Math.max(MIN_2D_TICK_LENGTH * this.plot.dpiScale,
                (float) (this.plot.zAxis.getTickLength2D() * axisLen)),
                this.plot.zAxis.getTickLength() * this.plot.dpiScale) * 0.8f;
        float xAxisScreenB = this.toScreenLength(xMinB, yMinB, zMin, xMaxB, yMinB, zMin);
        float tickLen = xAxisScreenB > 0
                ? (float) (zTickPixels * Math.abs(xMaxB - xMinB) / xAxisScreenB)
                : this.plot.zAxis.getTickLength() * this.plot.lenScale;
        yAlign = YAlign.CENTER;
        strWidth = 0.0f;
        for (int i = 0; i < this.plot.zAxis.getTickValues().length; i += skip) {
            v = this.plot.transform.zRender(this.plot.zAxis.getTickValues()[i]);
            if (v < Math.min(zMin, zMax) || v > Math.max(zMin, zMax)) {
                continue;
            }
            //v = this.plot.transform.transform_z(v);
            if (i == tlabs.size()) {
                break;
            }

            xyz = new Vector3f(x, y, v);
            mvMatrix.transformPosition(xyz);
            xyz1 = new Vector3f(xyz.x, xyz.y, xyz.z);
            float xShift;
            if (left) {
                xyz1.x -= tickLen;
                xAlign = XAlign.RIGHT;
                xShift = -this.plot.tickSpace * this.plot.dpiScale;
            } else {
                xyz1.x += tickLen;
                xAlign = XAlign.LEFT;
                xShift = this.plot.tickSpace * this.plot.dpiScale;
            }

            //Draw tick line
            rgba = this.plot.zAxis.getTickColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.plot.zAxis.getLineWidth() * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(xyz.x, xyz.y, xyz.z);
            gl.glVertex3f(xyz1.x, xyz1.y, xyz1.z);
            gl.glEnd();

            //Draw tick label
            rect = drawString(gl, tlabs.get(i), xyz1.x, xyz1.y, xyz1.z, xAlign, yAlign, xShift, 0);
            if (strWidth < rect.getWidth()) {
                strWidth = (float) rect.getWidth();
            }
        }

        //Draw z axis label
        ChartText label = this.plot.zAxis.getLabel();
        if (label != null) {
            xyz = new Vector3f(x, y, 0);
            mvMatrix.transformPosition(xyz);
            if (left) {
                xyz.x -= tickLen;
                float yShift = strWidth + this.plot.tickSpace * 3 * this.plot.dpiScale;
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
            } else {
                xyz.x += tickLen;
                float yShift = -(strWidth + this.plot.tickSpace * 3 * this.plot.dpiScale);
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.TOP, 90.f, 0, yShift);
            }
        }

        gl.glPopMatrix();
        this.updateMatrix(gl);
    }

    protected void drawAllZAxis(GL2 gl) {
        for (ZAxisOption zAxisOption : this.plot.zAxisLocations) {
            this.drawZAxis(gl, zAxisOption);
        }
    }

    void updateTextRender(Font font) {
        Font dpiFont = this.getDpiFont(font);
        if (this.textRenderer == null || !this.textRenderer.getFont().equals(dpiFont)) {
            if (this.textRenderer != null) {
                this.textRenderer.dispose();
            }
            this.textRenderer = new TextRenderer(dpiFont, true, true);
        }
    }

    Rectangle2D drawString(GL2 gl, ChartText text, float vx, float vy, float vz, XAlign xAlign, YAlign yAlign) {
        return drawString(gl, text, vx, vy, vz, xAlign, yAlign, 0, 0);
    }

    Rectangle2D drawString(GL2 gl, ChartText text, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float xShift, float yShift) {
        return drawString(gl, text, vx, vy, vz, xAlign, yAlign, 0.0f, xShift, yShift);
    }

    Rectangle2D drawString(GL2 gl, String str, Font font, Color color, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign) {
        return drawString(gl, str, font, color, vx, vy, vz, xAlign, yAlign, 0, 0);
    }

    Rectangle2D drawString(GL2 gl, String str, Font font, Color color, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float xShift, float yShift) {
        if (Draw.getStringType(str) == StringType.LATEX) {
            return drawLaTex(gl, str, font, color, vx, vy, vz, xAlign, yAlign, xShift, yShift);
        }

        //Get screen coordinates
        Vector2f coord = this.toScreen(vx, vy, vz);
        float x = coord.x;
        float y = coord.y;

        //Rendering text string
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        Rectangle2D rect = this.textRenderer.getBounds(str.subSequence(0, str.length()));
        switch (xAlign) {
            case CENTER:
                x -= rect.getWidth() * 0.5;
                break;
            case RIGHT:
                x -= rect.getWidth();
                break;
        }
        switch (yAlign) {
            case CENTER:
                y -= rect.getHeight() * 0.3;
                break;
            case TOP:
                y -= rect.getHeight();
                break;
        }
        this.textRenderer.draw(str, (int) (x + xShift), (int) (y + yShift));
        this.textRenderer.endRendering();

        return rect;
    }

    private boolean isLatexSegment(String s) {
        return s.length() > 1 && s.startsWith("$") && s.endsWith("$");
    }

    private boolean hasLatexSegment(String str) {
        java.util.List<String> segs = Draw.splitMixingString(str);
        for (String s : segs) {
            if (isLatexSegment(s)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get the dimension of a string with mixed normal/LaTeX segments. The
     * caller must have started the text rendering.
     *
     * @param str String
     * @param font Font
     * @return Dimension
     */
    private Dimension getMixingDimension(String str, Font font) {
        java.util.List<String> segs = Draw.splitMixingString(str);
        this.updateTextRender(font);
        double w = 0;
        double h = 0;
        for (String s : segs) {
            if (isLatexSegment(s)) {
                Dimension d = this.getLaTexDimension(s, font);
                w += Math.max(0, d.width - Math.max(1, Math.round(5 * this.plot.dpiScale)));
                h = Math.max(h, d.height);
            } else {
                Rectangle2D b = this.textRenderer.getBounds(s);
                w += b.getWidth();
                h = Math.max(h, b.getHeight());
            }
        }
        return new Dimension((int) Math.ceil(w), (int) Math.ceil(h));
    }

    /**
     * Draw a string mixing normal text and LaTeX segments at screen
     * coordinates (bottom-left origin).
     *
     * @param gl GL context
     * @param str String
     * @param font Font
     * @param color Text color
     * @param x Screen x
     * @param y Screen y
     * @param xAlign Horizontal alignment
     * @param yAlign Vertical alignment
     * @return Drawn bounds
     */
    private Rectangle2D drawMixingStringScreen(GL2 gl, String str, Font font, Color color,
            float x, float y, XAlign xAlign, YAlign yAlign) {
        if (color == null) {
            color = Color.BLACK;
        }
        java.util.List<String> segs = Draw.splitMixingString(str);
        if (segs.isEmpty()) {
            return new Rectangle2D.Double(x, y, 0, 0);
        }
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        double[] widths = new double[segs.size()];
        double maxH = 0;
        for (int i = 0; i < segs.size(); i++) {
            String s = segs.get(i);
            if (isLatexSegment(s)) {
                Dimension d = this.getLaTexDimension(s, font);
                widths[i] = Math.max(0, d.width - Math.max(1, Math.round(5 * this.plot.dpiScale)));
                maxH = Math.max(maxH, d.height);
            } else {
                Rectangle2D b = this.textRenderer.getBounds(s);
                widths[i] = b.getWidth();
                maxH = Math.max(maxH, b.getHeight());
            }
        }
        this.textRenderer.endRendering();
        double totalW = 0;
        for (double w : widths) {
            totalW += w;
        }
        float bx = 0;
        float by = 0;
        switch (xAlign) {
            case CENTER:
                bx -= totalW / 2.0;
                break;
            case RIGHT:
                bx -= totalW;
                break;
        }
        switch (yAlign) {
            case CENTER:
                by -= maxH / 2.0;
                break;
            case TOP:
                by -= maxH;
                break;
        }
        float cx = x + bx;
        float cy = y + by;
        // Align normal text and LaTeX segments on the same baseline
        BufferedImage fmImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D fmGraphics = fmImage.createGraphics();
        FontMetrics fm = fmGraphics.getFontMetrics(this.getDpiFont(font));
        float textBaseline = cy + fm.getDescent();
        fmGraphics.dispose();
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        boolean rendering = false;
        for (int i = 0; i < segs.size(); i++) {
            String s = segs.get(i);
            if (isLatexSegment(s)) {
                if (rendering) {
                    this.textRenderer.endRendering();
                    rendering = false;
                }
                TeXIcon icon = this.createLaTexIcon(s, font);
                // Align the vertical center of the LaTeX content with the text
                int latexInset = Math.max(1, Math.round(5 * this.plot.dpiScale));
                float contentH = icon.getIconHeight() - 2.0f * latexInset;
                float textCenter = textBaseline + (fm.getAscent() - fm.getDescent()) / 2.0f;
                float yLatex = textCenter - latexInset - contentH / 2.0f - fm.getDescent() - 1.0f;
                this.drawLaTex(gl, s, font, color, cx, yLatex, XAlign.LEFT, YAlign.BOTTOM,
                        -inset, 0);
            } else {
                if (!rendering) {
                    this.textRenderer.beginRendering(this.plot.width, this.plot.height);
                    this.textRenderer.setColor(color);
                    this.textRenderer.setSmoothing(true);
                    rendering = true;
                }
                this.textRenderer.draw(s, (int) cx, (int) cy);
            }
            cx += widths[i];
        }
        if (rendering) {
            this.textRenderer.endRendering();
        }
        return new Rectangle2D.Double(x + bx, y + by, totalW, maxH);
    }

    /**
     * Create a LaTeX icon for a formula, with the same insets used when
     * drawing it.
     *
     * @param str Formula string
     * @param font Font
     * @return TeX icon
     */
    private TeXIcon createLaTexIcon(String str, Font font) {
        TeXFormula formula = new TeXFormula(str);
        Font dpiFont = this.getDpiFont(font);
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, dpiFont.getSize2D());
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        icon.setInsets(new Insets(inset, inset, inset, inset));
        return icon;
    }

    /**
     * Get the vertical center row of the rendered ink of a LaTeX icon image.
     *
     * @param image Icon image (top row is index 0)
     * @return Ink center row, or -1 when the image is empty
     */
    float getLatexInkCenterRow(BufferedImage image) {
        int rowTop = -1, rowBottom = -1;
        for (int r = 0; r < image.getHeight(); r++) {
            for (int c = 0; c < image.getWidth(); c++) {
                if ((image.getRGB(c, r) >>> 24) != 0) {
                    if (rowTop < 0) {
                        rowTop = r;
                    }
                    rowBottom = r;
                    break;
                }
            }
        }
        if (rowTop < 0) {
            return -1;
        }
        return (rowTop + rowBottom + 1) * 0.5f;
    }

    Rectangle2D drawLaTex(GL2 gl, String str, Font font, Color color, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float xShift, float yShift) {
        //Get screen coordinates
        Vector2f coord = this.toScreen(vx, vy, vz);
        float x = coord.x;
        float y = coord.y;

        return drawLaTex(gl, str, font, color, x, y, xAlign, yAlign, xShift, yShift);
    }

    Rectangle2D drawLaTex(GL2 gl, String str, Font font, Color color, float x, float y,
                          XAlign xAlign, YAlign yAlign, float xShift, float yShift) {
        // create a formula
        TeXFormula formula = new TeXFormula(str);

        // render the formula to an icon of the same size as the formula.
        Font dpiFont = this.getDpiFont(font);
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, dpiFont.getSize2D());

        // insert a border
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        icon.setInsets(new Insets(inset, inset, inset, inset));

        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();

        //Dimension dim = Draw.getStringDimension(str, g2);
        Dimension dim = new Dimension(icon.getIconWidth(), icon.getIconHeight());
        switch (xAlign) {
            case CENTER:
                x -= dim.width * 0.5;
                break;
            case RIGHT:
                x -= dim.width;
                break;
        }
        switch (yAlign) {
            case CENTER:
                y -= dim.height * 0.5;
                break;
            case TOP:
                y -= dim.height;
                break;
        }

        icon.setForeground(color);
        x += xShift;
        y += yShift;
        icon.paintIcon(null, g2, 0, 0);
        if (yAlign == YAlign.CENTER) {
            //Center the rendered ink, not the icon box (the LaTeX icon
            //has uneven ascent/descent and insets)
            float inkCenter = this.getLatexInkCenterRow(image);
            if (inkCenter > 0) {
                y -= inkCenter - dim.height * 0.5f;
            }
        }

        Rectangle2D rect = new Rectangle2D.Float(x, y, icon.getIconWidth(), icon.getIconHeight());

        final int attribBits =
                GL2.GL_ENABLE_BIT | GL2.GL_TEXTURE_BIT | GL.GL_COLOR_BUFFER_BIT |
                        (GL.GL_DEPTH_BUFFER_BIT | GL2.GL_TRANSFORM_BIT);
        gl.glPushAttrib(attribBits);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glDisable(GL.GL_CULL_FACE);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPushMatrix();
        gl.glLoadIdentity();

        Texture texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        this.drawTexture(gl, texture, rect);

        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPopMatrix();
        gl.glPopAttrib();

        return rect;
    }

    Rectangle2D drawString(GL2 gl, ChartText text, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float angle) {
        return drawString(gl, text, vx, vy, vz, xAlign, yAlign, angle, 0.0f, 0.0f);
    }

    Rectangle2D drawString(GL2 gl, ChartText text, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float angle, float xShift, float yShift) {
        //Fill / neatline box of the text (bbox), like ChartText.draw of the 2D
        //renderer. Drawn before the text so the glyphs stay on top.
        if (text.isFill() || text.isDrawNeatline()) {
            this.drawTextBox(gl, text, vx, vy, vz, xAlign, yAlign, angle,
                    (float) text.getXShift() + xShift, (float) text.getYShift() + yShift);
        }
        return drawString(gl, String.join("\n", text.getTexts()), text.getFont(), text.getColor(), vx, vy,
                vz, xAlign, yAlign, angle, (float) text.getXShift() + xShift,
                (float) text.getYShift() + yShift);
    }

    /**
     * Draw the fill and neatline box of a chart text (the bbox of the 2D
     * ChartText.draw). The box is placed in the rotated screen frame of the
     * text itself.
     */
    private void drawTextBox(GL2 gl, ChartText text, float vx, float vy, float vz,
            XAlign xa, YAlign ya, float angle, float xs, float ys) {
        String str = String.join("\n", text.getTexts());
        Font font = text.getFont();
        //The drawn content rectangle in the rotated screen frame (relative to
        //the anchor), measured the same way the text is drawn: LaTeX uses its
        //true formula size inside the icon padding, mixed strings the segment
        //widths and multi-line strings the line heights.
        Rectangle2D content = this.getTextContentRect(str, font, xa, ya,
                5.0f * this.plot.dpiScale);
        float gap = text.getGap() * this.plot.dpiScale;
        Vector2f sc = this.toScreen(vx, vy, vz);
        sc.x += this.textScreenOffsetX;
        sc.y += this.textScreenOffsetY;
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(sc.x, sc.y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        float x0 = (float) content.getX() - gap + xs;
        float y0 = (float) content.getY() - gap + ys;
        float x1 = (float) (content.getX() + content.getWidth()) + gap + xs;
        float y1 = (float) (content.getY() + content.getHeight()) + gap + ys;
        if (text.isFill()) {
            Color bg = text.getBackground();
            if (bg == null) {
                bg = Color.WHITE;
            }
            float[] rgba = bg.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            gl.glVertex3f(x0, y0, 0.0f);
            gl.glVertex3f(x1, y0, 0.0f);
            gl.glVertex3f(x1, y1, 0.0f);
            gl.glVertex3f(x0, y1, 0.0f);
            gl.glEnd();
        }
        if (text.isDrawNeatline()) {
            Color nc = text.getNeatlineColor();
            if (nc == null) {
                nc = Color.BLACK;
            }
            float[] rgba = nc.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, text.getNeatlineSize()) * this.plot.dpiScale);
            gl.glBegin(GL2.GL_LINE_LOOP);
            gl.glVertex3f(x0, y0, 0.0f);
            gl.glVertex3f(x1, y0, 0.0f);
            gl.glVertex3f(x1, y1, 0.0f);
            gl.glVertex3f(x0, y1, 0.0f);
            gl.glEnd();
        }
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
    }

    /**
     * Measure a text block the same way drawString / drawLaTex / the mixing and
     * multi-line paths place it: the width and height are the extents of the
     * drawn text in the rotated screen frame. LaTeX strings use their icon size
     * (including the padding), mixed strings the widths of their segments and
     * multi-line strings the sum of the line heights.
     */
    Dimension measureTextBlock(String str, Font font, float lineSpace) {
        if (Draw.getStringType(str) == StringType.LATEX) {
            return this.getLaTexDimension(str, font);
        }
        if (str.indexOf('\n') >= 0) {
            String[] lines = str.split("\n", -1);
            this.updateTextRender(font);
            this.textRenderer.beginRendering(this.plot.width, this.plot.height);
            double w = 0;
            double h = 0;
            for (String line : lines) {
                Rectangle2D b = this.textRenderer.getBounds(line);
                w = Math.max(w, b.getWidth());
                h += b.getHeight();
            }
            this.textRenderer.endRendering();
            if (lines.length > 1) {
                h += lineSpace * (lines.length - 1);
            }
            return new Dimension((int) Math.ceil(w), (int) Math.ceil(h));
        }
        if (this.hasLatexSegment(str)) {
            java.util.List<String> segs = Draw.splitMixingString(str);
            double w = 0;
            double h = 0;
            int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
            this.updateTextRender(font);
            this.textRenderer.beginRendering(this.plot.width, this.plot.height);
            for (String s : segs) {
                if (this.isLatexSegment(s)) {
                    Dimension d = this.getLaTexDimension(s, font);
                    w += Math.max(0, d.width - inset);
                    h = Math.max(h, d.height);
                } else {
                    Rectangle2D b = this.textRenderer.getBounds(s);
                    w += b.getWidth();
                    h = Math.max(h, b.getHeight());
                }
            }
            this.textRenderer.endRendering();
            return new Dimension((int) Math.ceil(w), (int) Math.ceil(h));
        }
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        Rectangle2D b = this.textRenderer.getBounds(str);
        this.textRenderer.endRendering();
        return new Dimension((int) Math.ceil(b.getWidth()), (int) Math.ceil(b.getHeight()));
    }

    Rectangle2D drawString(GL2 gl, String str, Font font, Color color, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float angle) {
        return drawString(gl, str, font, color, vx, vy, vz, xAlign, yAlign, angle, 0, 0);
    }

    Rectangle2D drawString(GL2 gl, String str, Font font, Color color, float vx, float vy, float vz,
                           XAlign xAlign, YAlign yAlign, float angle, float xShift, float yShift) {
        //Get screen coordinates
        Vector2f coord = this.toScreen(vx, vy, vz);
        float x = coord.x + this.textScreenOffsetX;
        float y = coord.y + this.textScreenOffsetY;

        if (Draw.getStringType(str) == StringType.LATEX) {
            if (angle == 0) {
                return drawLaTex(gl, str, font, color, x, y, xAlign, yAlign, xShift, yShift);
            }
            return drawLaTex(gl, str, font, color, x, y, xAlign, yAlign, angle, xShift, yShift);
        }

        if (angle == 0 && str.indexOf('$') >= 0) {
            // Mixed normal text and LaTeX segments, e.g. "OC (ug/m$^{3}$)"
            return this.drawMixingStringScreen(gl, str, font, color, x + xShift, y + yShift,
                    xAlign, yAlign);
        }

        if (str.indexOf('\n') >= 0) {
            return this.drawMultiLineString(gl, str, font, color, x, y, xAlign, yAlign,
                    angle, xShift, yShift, 5.0f * this.plot.dpiScale);
        }

        if (this.hasLatexSegment(str)) {
            return this.drawMixingImageScreen(gl, str, font, color, x, y, xAlign, yAlign,
                    angle, xShift, yShift);
        }

        //Rendering text string
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        Rectangle2D rect = this.textRenderer.getBounds(str.subSequence(0, str.length()));
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(x, y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        x = 0;
        y = 0;
        switch (xAlign) {
            case CENTER:
                x -= rect.getWidth() * 0.5;
                break;
            case RIGHT:
                x -= rect.getWidth();
                break;
        }
        switch (yAlign) {
            case CENTER:
                y -= rect.getHeight() * 0.5;
                break;
            case TOP:
                y -= rect.getHeight();
                break;
        }
        x += xShift;
        y += yShift;
        this.textRenderer.draw(str, (int) x, (int) y);
        this.textRenderer.endRendering();
        gl.glPopMatrix();

        return rect;
    }

    /**
     * Draw a multi-line string, centered line by line.
     *
     * @param gl GL context
     * @param str Text with new line characters
     * @param font Font
     * @param color Text color
     * @param x Screen x of the anchor
     * @param y Screen y of the anchor (bottom-up)
     * @param xAlign Horizontal alignment
     * @param yAlign Vertical alignment
     * @param angle Rotation angle
     * @param xShift X shift in pixels
     * @param yShift Y shift in pixels
     * @return Bounds of the text block
     */
    private Rectangle2D drawMixingImageScreen(GL2 gl, String str, Font font, Color color,
            float sx, float sy, XAlign xAlign, YAlign yAlign, float angle,
            float xShift, float yShift) {
        java.util.List<String> segs = Draw.splitMixingString(str);
        if (segs.isEmpty()) {
            return new Rectangle2D.Double(sx, sy, 0, 0);
        }
        Font dpiFont = this.getDpiFont(font);
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = probe.createGraphics();
        FontMetrics fm = pg.getFontMetrics(dpiFont);
        pg.dispose();
        int ascent = fm.getAscent();
        int descent = fm.getDescent();
        java.util.List<TeXIcon> icons = new ArrayList<>();
        java.util.List<Integer> widths = new ArrayList<>();
        int totalWidth = 0;
        for (String s : segs) {
            if (isLatexSegment(s)) {
                TeXIcon icon = this.createLaTexIcon(s, font);
                icons.add(icon);
                int w = Math.max(0, icon.getIconWidth() - 2 * inset);
                widths.add(w);
                ascent = Math.max(ascent, icon.getIconHeight() - inset - descent);
            } else {
                icons.add(null);
                int w = fm.stringWidth(s);
                widths.add(w);
            }
            totalWidth += widths.get(widths.size() - 1);
        }
        int totalHeight = ascent + descent;
        BufferedImage image = new BufferedImage(Math.max(1, totalWidth),
                Math.max(1, totalHeight), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setFont(dpiFont);
        Color c = color == null ? Color.BLACK : color;
        g2.setColor(c);
        int cx = 0;
        for (int i = 0; i < segs.size(); i++) {
            TeXIcon icon = icons.get(i);
            if (icon != null) {
                icon.setForeground(c);
                int iconAscent = icon.getIconHeight() - inset - descent;
                icon.paintIcon(null, g2, cx - inset, ascent - iconAscent);
            } else {
                g2.drawString(segs.get(i), cx, ascent);
            }
            cx += widths.get(i);
        }
        g2.dispose();

        final int attribBits = GL2.GL_ENABLE_BIT | GL2.GL_TEXTURE_BIT | GL.GL_COLOR_BUFFER_BIT
                | (GL.GL_DEPTH_BUFFER_BIT | GL2.GL_TRANSFORM_BIT);
        gl.glPushAttrib(attribBits);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glDisable(GL.GL_CULL_FACE);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(sx, sy, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        float ox = 0;
        float oy = 0;
        switch (xAlign) {
            case CENTER:
                ox -= totalWidth * 0.5f;
                break;
            case RIGHT:
                ox -= totalWidth;
                break;
            default:
                break;
        }
        switch (yAlign) {
            case CENTER:
                oy -= totalHeight * 0.5f;
                break;
            case TOP:
                oy -= totalHeight;
                break;
            default:
                break;
        }
        ox += xShift;
        oy += yShift;
        Rectangle2D rect = new Rectangle2D.Float(ox, oy, totalWidth, totalHeight);
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        Texture texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        this.drawTexture(gl, texture, rect, angle);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPopMatrix();
        gl.glPopAttrib();
        return rect;
    }

    private Rectangle2D drawMultiLineString(GL2 gl, String str, Font font, Color color,
            float x, float y, XAlign xAlign, YAlign yAlign, float angle,
            float xShift, float yShift, float lineSpace) {
        String[] lines = str.split("\n", -1);
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        Rectangle2D[] rs = new Rectangle2D[lines.length];
        double maxW = 0;
        double totalH = 0;
        for (int i = 0; i < lines.length; i++) {
            rs[i] = this.textRenderer.getBounds(lines[i]);
            maxW = Math.max(maxW, rs[i].getWidth());
            totalH += rs[i].getHeight();
        }
        if (lines.length > 1) {
            totalH += lineSpace * (lines.length - 1);
        }
        Rectangle2D rect = new Rectangle2D.Double(0, 0, maxW, totalH);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(x, y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        float bx = 0;
        float by = 0;
        switch (xAlign) {
            case CENTER:
                bx -= maxW * 0.5;
                break;
            case RIGHT:
                bx -= maxW;
                break;
        }
        switch (yAlign) {
            case CENTER:
                by -= totalH * 0.5;
                break;
            case TOP:
                by -= totalH;
                break;
        }
        bx += xShift;
        by += yShift;
        float yy = by + (float) totalH;
        for (int i = 0; i < lines.length; i++) {
            yy -= (float) rs[i].getHeight();
            float lx = bx + (float) ((maxW - rs[i].getWidth()) / 2.0);
            this.textRenderer.draw(lines[i], (int) lx, (int) yy);
            if (i < lines.length - 1) {
                yy -= lineSpace;
            }
        }
        this.textRenderer.endRendering();
        gl.glPopMatrix();

        return rect;
    }

    Rectangle2D drawLaTex(GL2 gl, String str, Font font, Color color, float x, float y,
                          XAlign xAlign, YAlign yAlign, float angle, float xShift, float yShift) {
        // create a formula
        TeXFormula formula = new TeXFormula(str);

        // render the formula to an icon of the same size as the formula.
        Font dpiFont = this.getDpiFont(font);
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, dpiFont.getSize2D());

        // insert a border
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        icon.setInsets(new Insets(inset, inset, inset, inset));

        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();

        final int attribBits =
                GL2.GL_ENABLE_BIT | GL2.GL_TEXTURE_BIT | GL.GL_COLOR_BUFFER_BIT |
                        (GL.GL_DEPTH_BUFFER_BIT | GL2.GL_TRANSFORM_BIT);
        gl.glPushAttrib(attribBits);
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glDisable(GL.GL_CULL_FACE);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glTranslatef(x, y, 0.0f);
        if (angle != 0) {
            gl.glRotatef(angle, 0.0f, 0.0f, 1.0f);
        }
        x = 0;
        y = 0;

        //Dimension dim = Draw.getStringDimension(str, g2);
        Dimension dim = new Dimension(icon.getIconWidth(), icon.getIconHeight());
        switch (xAlign) {
            case CENTER:
                x -= dim.width * 0.5;
                break;
            case RIGHT:
                x -= dim.width;
                break;
        }
        switch (yAlign) {
            case CENTER:
                y -= dim.height * 0.5;
                break;
            case TOP:
                y -= dim.height;
                break;
        }

        icon.setForeground(color);
        x += xShift;
        y += yShift;
        icon.paintIcon(null, g2, 0, 0);
        if (yAlign == YAlign.CENTER) {
            //Center the rendered ink, not the icon box (the LaTeX icon
            //has uneven ascent/descent and insets)
            float inkCenter = this.getLatexInkCenterRow(image);
            if (inkCenter > 0) {
                y -= inkCenter - dim.height * 0.5f;
            }
        }

        Rectangle2D rect = new Rectangle2D.Float(x, y, icon.getIconWidth(), icon.getIconHeight());

        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPushMatrix();
        gl.glLoadIdentity();

        Texture texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        this.drawTexture(gl, texture, rect, angle);

        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        gl.glMatrixMode(GL.GL_TEXTURE);
        gl.glPopMatrix();
        gl.glPopAttrib();

        return rect;
    }

    Rectangle2D drawString3D(GL2 gl, ChartText3D text3D, float vx, float vy, float vz) {
        return drawString3D(gl, text3D.getText(), text3D.getColor(), vx, vy, vz);
    }

    Rectangle2D drawString3D(GL2 gl, String str, Color color, float vx, float vy, float vz) {
        //Rendering text string
        float scale = 0.5f;
        this.textRenderer.begin3DRendering();
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        Rectangle2D rect = this.textRenderer.getBounds(str.subSequence(0, str.length()));
        this.textRenderer.draw3D(str, vx, vy, vz, scale);
        this.textRenderer.end3DRendering();

        return rect;
    }

    void drawTitle() {
        ChartText title = this.plot.title;
        ChartText leftTitle = this.plot.leftTitle;
        ChartText rightTitle = this.plot.rightTitle;
        GL2 gl = this.gl;
        if (title == null && leftTitle == null && rightTitle == null) {
            return;
        }
        {
            if (gl == null) {
                this.gl = GLContext.getCurrentGL().getGL2();
                gl = this.gl;
            }
            // Center on the axes position area (the render area may be offset
            // and wider because of the margins/labels).
            float cx = (float) (this.plot.width / 2.0);
            if (this.plot.getPositionArea() != null && this.plot.renderArea != null) {
                cx = (float) (this.plot.getPositionArea().getX() + this.plot.getPositionArea().getWidth() / 2.0
                        - this.plot.renderArea.getX());
            }
            float x = cx;
            // Bottom of the title block: keep a small gap above the axes area
            float gap = 10.0f * this.plot.dpiScale;
            if (this.plot.topXAxis) {
                //The twin title sits above its top tick labels and axis label.
                java.awt.image.BufferedImage measure =
                        new java.awt.image.BufferedImage(1, 1,
                                java.awt.image.BufferedImage.TYPE_INT_ARGB);
                java.awt.Graphics2D tg = measure.createGraphics();
                try {
                    float tickHeight = 0;
                    this.plot.xAxis.updateTickLabels();
                    for (ChartText label : this.plot.xAxis.getTickLabels()) {
                        tickHeight = Math.max(tickHeight,
                                label.getTrueDimension(tg).height);
                    }
                    gap += tickHeight * this.plot.dpiScale;
                    if (this.hasAxisLabel(this.plot.xAxis)) {
                        gap += this.plot.xAxis.getLabel().getTrueDimension(tg).height
                                * this.plot.dpiScale + 6.0f * this.plot.dpiScale;
                    }
                    gap += 8.0f * this.plot.dpiScale;
                } finally {
                    tg.dispose();
                }
            }
            //Polar axes reserve extra room above the circular frame (e.g. for
            //the angular "N" label); the specialized renderer supplies it.
            gap += this.getExtraTitleTopSpace();
            float titleBottom = this.plot.height - 10.0f * this.plot.dpiScale;
            if (this.plot.getPositionArea() != null) {
                // positionArea is in canvas (AWT) pixels: convert the axes top
                // to the viewport screen y used for drawing, so sub-plots get
                // their title right above their own box.
                float canvasTop = (float) this.plot.getPositionArea().getY();
                float viewportBottom = this.viewport == null ? 0 : this.viewport[1];
                titleBottom = this.plot.canvasHeight - canvasTop - viewportBottom + gap;
            }
            if (title != null) {
            float y = titleBottom;
            if (this.plot.leftTitle != null || this.plot.rightTitle != null) {
                // The center title sits above the left/right titles.
                float sideHeight = Math.max(this.getChartTextHeight(this.plot.leftTitle),
                        this.getChartTextHeight(this.plot.rightTitle));
                y = titleBottom + sideHeight + 4.0f * this.plot.dpiScale;
            }
            if (Draw.getStringType(title.getText()) == StringType.LATEX) {
                if (gl == null) {
                    this.gl = GLContext.getCurrentGL().getGL2();
                    gl = this.gl;
                }
                int latexInset = Math.max(1, Math.round(5 * this.plot.dpiScale));
                drawLaTex(gl, title.getText(), title.getFont(), title.getColor(),
                        x, y - latexInset, XAlign.CENTER, YAlign.BOTTOM, 0, 0);
            } else {
                //Rendering text string (multi-line title supported, mixed
                //normal/LaTeX segments are supported per line)
                Font font = title.getFont();
                this.updateTextRender(font);
                String text = String.join("\n", title.getTexts());
                String[] lines = text.split("\n", -1);
                double[] widths = new double[lines.length];
                double[] heights = new double[lines.length];
                float lineSpace = title.getLineSpace() * this.plot.dpiScale;
                this.textRenderer.beginRendering(this.plot.width, this.plot.height);
                this.textRenderer.setColor(title.getColor());
                this.textRenderer.setSmoothing(true);
                for (int i = 0; i < lines.length; i++) {
                    if (this.hasLatexSegment(lines[i])) {
                        Dimension d = this.getMixingDimension(lines[i], font);
                        widths[i] = d.width;
                        heights[i] = d.height;
                    } else {
                        Rectangle2D b = this.textRenderer.getBounds(lines[i]);
                        widths[i] = b.getWidth();
                        heights[i] = b.getHeight();
                    }
                }
                float totalH = 0;
                for (int i = 0; i < lines.length; i++) {
                    totalH += (float) heights[i];
                }
                if (lines.length > 1) {
                    totalH += lineSpace * (lines.length - 1);
                }
                float ty = y + totalH;
                boolean rendering = true;
                for (int i = 0; i < lines.length; i++) {
                    ty -= (float) heights[i];
                    float lx = cx - (float) (widths[i] / 2.0);
                    if (this.hasLatexSegment(lines[i])) {
                        this.textRenderer.endRendering();
                        rendering = false;
                        this.drawMixingStringScreen(gl, lines[i], font, title.getColor(),
                                lx, ty, XAlign.LEFT, YAlign.BOTTOM);
                    } else {
                        if (!rendering) {
                            this.textRenderer.beginRendering(this.plot.width, this.plot.height);
                            this.textRenderer.setColor(title.getColor());
                            this.textRenderer.setSmoothing(true);
                            rendering = true;
                        }
                        this.textRenderer.draw(lines[i], (int) lx, (int) ty);
                    }
                    if (i < lines.length - 1) {
                        ty -= lineSpace;
                    }
                }
                if (rendering) {
                    this.textRenderer.endRendering();
                }
            }
            }
            // Left / right titles share the center title baseline.
            if (this.plot.leftTitle != null && this.plot.getPositionArea() != null && this.plot.renderArea != null) {
                float lx = (float) (this.plot.getPositionArea().getX() - this.plot.renderArea.getX());
                this.drawSideTitle(gl, this.plot.leftTitle, lx, titleBottom, XAlign.LEFT);
            }
            if (this.plot.rightTitle != null && this.plot.getPositionArea() != null && this.plot.renderArea != null) {
                float rx = (float) (this.plot.getPositionArea().getMaxX() - this.plot.renderArea.getX());
                this.drawSideTitle(gl, this.plot.rightTitle, rx, titleBottom, XAlign.RIGHT);
            }
        }
    }

    /**
     * Get the height of a chart text (plain, mixed or LaTeX).
     *
     * @param text Chart text, may be null
     * @return Height in pixels
     */
    private float getChartTextHeight(ChartText text) {
        if (text == null) {
            return 0.0f;
        }
        this.updateTextRender(text.getFont());
        String str = String.join("\n", text.getTexts());
        if (Draw.getStringType(str) == StringType.LATEX) {
            return this.createLaTexIcon(str, text.getFont()).getIconHeight();
        }
        if (this.hasLatexSegment(str)) {
            return this.getMixingDimension(str, text.getFont()).height;
        }
        return (float) this.textRenderer.getBounds(str).getHeight();
    }

    /**
     * Draw a left/right title at the given screen position.
     *
     * @param gl GL context
     * @param text Chart text
     * @param screenX Screen x of the anchor
     * @param screenY Screen y of the text bottom
     * @param xAlign Horizontal alignment
     */
    private void drawSideTitle(GL2 gl, ChartText text, float screenX, float screenY,
            XAlign xAlign) {
        if (text == null) {
            return;
        }
        this.updateTextRender(text.getFont());
        String str = String.join("\n", text.getTexts());
        if (Draw.getStringType(str) == StringType.LATEX) {
            this.drawLaTex(gl, str, text.getFont(), text.getColor(), screenX, screenY,
                    xAlign, YAlign.BOTTOM, 0, 0);
            return;
        }
        if (this.hasLatexSegment(str)) {
            this.drawMixingStringScreen(gl, str, text.getFont(), text.getColor(),
                    screenX, screenY, xAlign, YAlign.BOTTOM);
            return;
        }
        String[] lines = str.split("\n", -1);
        Rectangle2D[] rs = new Rectangle2D[lines.length];
        double maxW = 0;
        double totalH = 0;
        for (int i = 0; i < lines.length; i++) {
            rs[i] = this.textRenderer.getBounds(lines[i]);
            maxW = Math.max(maxW, rs[i].getWidth());
            totalH += rs[i].getHeight();
        }
        float lineSpace = text.getLineSpace() * this.plot.dpiScale;
        if (lines.length > 1) {
            totalH += lineSpace * (lines.length - 1);
        }
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(text.getColor() == null ? Color.BLACK : text.getColor());
        this.textRenderer.setSmoothing(true);
        float bx;
        switch (xAlign) {
            case CENTER:
                bx = screenX - (float) (maxW / 2.0);
                break;
            case RIGHT:
                bx = screenX - (float) maxW;
                break;
            default:
                bx = screenX;
                break;
        }
        float ty = screenY + (float) totalH;
        for (int i = 0; i < lines.length; i++) {
            ty -= (float) rs[i].getHeight();
            this.textRenderer.draw(lines[i], (int) bx, (int) ty);
            if (i < lines.length - 1) {
                ty -= lineSpace;
            }
        }
        this.textRenderer.endRendering();
    }

    /**
     * Draw a text string at a screen position (GL/viewport pixels), so its
     * position does not depend on the current 3D projection.
     *
     * @return Text bounds
     */
    private Rectangle2D drawStringScreen(GL2 gl, String str, Font font, Color color,
                                         float sx, float sy, XAlign xAlign, YAlign yAlign,
                                         float xShift, float yShift) {
        if (Draw.getStringType(str) == StringType.LATEX) {
            Vector2f w = this.fromScreenAtZ(sx, sy, 0.0f);
            return this.drawString(gl, str, font, color, w.x, w.y, 0, xAlign, yAlign, xShift, yShift);
        }
        this.updateTextRender(font);
        this.textRenderer.beginRendering(this.plot.width, this.plot.height);
        this.textRenderer.setColor(color);
        this.textRenderer.setSmoothing(true);
        Rectangle2D rect = this.textRenderer.getBounds(str.subSequence(0, str.length()));
        switch (xAlign) {
            case CENTER:
                sx -= rect.getWidth() * 0.5;
                break;
            case RIGHT:
                sx -= rect.getWidth();
                break;
        }
        switch (yAlign) {
            case CENTER:
                sy -= rect.getHeight() * 0.3;
                break;
            case TOP:
                sy -= rect.getHeight();
                break;
        }
        this.textRenderer.draw(str, (int) (sx + xShift), (int) (sy + yShift));
        this.textRenderer.endRendering();
        return rect;
    }

    private void drawScreenTicks(GL2 gl, ChartColorBar legend, float edgeX,
                                 java.util.List<Float> screenYs, float tickPx) {
        if (screenYs.isEmpty()) {
            return;
        }
        float[] rgba = legend.getTickColor().getRGBComponents(null);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, legend.getTickWidth()) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        for (float sy : screenYs) {
            if (legend.isInsideTick()) {
                gl.glVertex3f(edgeX - tickPx, sy, 0.0f);
            } else {
                gl.glVertex3f(edgeX + tickPx, sy, 0.0f);
            }
            gl.glVertex3f(edgeX, sy, 0.0f);
        }
        gl.glEnd();
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
    }

    /**
     * Legacy colorbar extension triangle length: about the bar width (or the
     * bar thickness for a horizontal colorbar) in screen pixels.
     */
    private float getLegacyTriangleLength(ChartColorBar legend, float totalLength,
                                          float fallback) {
        return this.getLegacyTriangleLength(legend, totalLength, fallback, false);
    }

    private float getLegacyTriangleLength(ChartColorBar legend, float totalLength,
                                          float fallback, boolean horizontal) {
        if (this.plot.getPositionArea() == null || this.plot.canvasHeight <= 0) {
            return fallback;
        }
        Rectangle2D pixRect = this.getColorbarPixelArea(legend);
        if (pixRect.getWidth() <= 0 || pixRect.getHeight() <= 0) {
            return fallback;
        }
        return horizontal
                ? (float) (pixRect.getHeight() * totalLength / pixRect.getWidth())
                : (float) (pixRect.getWidth() * totalLength / pixRect.getHeight());
    }

    /**
     * Length of one colorbar extension triangle. With an explicit
     * {@link ExtendFraction} the triangle length is a multiple of one color
     * block ('auto' = one block, a length fraction = that multiple). Without
     * it the legacy triangle length is used.
     */
    private float getExtendTriangleLength(ChartColorBar legend, float totalLength,
                                          int blockNum, int extNum, float fallback,
                                          float legacyLength) {
        ExtendFraction ef = legend.getExtendFraction();
        if (extNum <= 0 || ef == null || ef == ExtendFraction.NONE) {
            return legacyLength;
        }
        float f = ef == ExtendFraction.AUTO ? 1.0f : ef.fraction;
        if (f <= 0) {
            return legacyLength;
        }
        //block = (total - extNum * block * f) / blockNum
        return f * totalLength / (Math.max(1, blockNum) + extNum * f);
    }

    /**
     * Draw the hatch pattern of a colorbar block over a screen rectangle.
     *
     * @param gl OpenGL pipeline
     * @param pb Polygon break with the hatch style
     * @param x0 Left in screen pixels
     * @param y0 Bottom in screen pixels
     * @param x1 Right in screen pixels
     * @param y1 Top in screen pixels
     */
    private void drawColorbarHatch(GL2 gl, PolygonBreak pb, float x0, float y0,
                                   float x1, float y1) {
        if (pb == null || x1 <= x0 || y1 <= y0) {
            return;
        }
        HatchStyle style = pb.getStyle();
        if (style == null || style == HatchStyle.NONE) {
            return;
        }
        float spacing = Math.max(3.0f, pb.getStyleSize() * this.plot.dpiScale);
        float lw = Math.max(1.0f, pb.getStyleLineWidth() * this.plot.dpiScale);
        //The polygon hatch lines are drawn with the fill color over the
        //background, so the colorbar uses the same color and spacing
        float[] rgba = pb.getColor().getRGBComponents(null);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glDisable(GL.GL_DEPTH_TEST);
        gl.glEnable(GL.GL_SCISSOR_TEST);
        gl.glScissor((int) Math.round(this.viewport[0] + x0),
                (int) Math.round(this.viewport[1] + y0),
                Math.max(1, (int) Math.round(x1 - x0)),
                Math.max(1, (int) Math.round(y1 - y0)));
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(lw);
        //Clear client arrays / texture state left by the polygon hatch renderer
        gl.glDisable(GL2.GL_TEXTURE_2D);
        gl.glDisableClientState(GL2.GL_TEXTURE_COORD_ARRAY);
        gl.glBegin(GL2.GL_LINES);
        float w = x1 - x0;
        float h = y1 - y0;
        switch (style) {
            case HORIZONTAL:
                for (float yy = y0; yy <= y1; yy += spacing) {
                    gl.glVertex2f(x0, yy);
                    gl.glVertex2f(x1, yy);
                }
                break;
            case VERTICAL:
                for (float xx = x0; xx <= x1; xx += spacing) {
                    gl.glVertex2f(xx, y0);
                    gl.glVertex2f(xx, y1);
                }
                break;
            case FORWARD_DIAGONAL:
                //45 degree lines: the offset step is the perpendicular spacing
                //times sqrt(2) so the pattern matches the polygon hatch
                for (float t = -h; t <= w; t += spacing * 1.4f) {
                    gl.glVertex2f(x0 + t, y1);
                    gl.glVertex2f(x0 + t + h, y0);
                }
                break;
            case BACKWARD_DIAGONAL:
                for (float t = -h; t <= w; t += spacing * 1.4f) {
                    gl.glVertex2f(x0 + t, y0);
                    gl.glVertex2f(x0 + t + h, y1);
                }
                break;
            case CROSS:
                for (float yy = y0; yy <= y1; yy += spacing) {
                    gl.glVertex2f(x0, yy);
                    gl.glVertex2f(x1, yy);
                }
                for (float xx = x0; xx <= x1; xx += spacing) {
                    gl.glVertex2f(xx, y0);
                    gl.glVertex2f(xx, y1);
                }
                break;
            case DIAGONAL_CROSS:
                for (float t = -h; t <= w; t += spacing * 1.4f) {
                    gl.glVertex2f(x0 + t, y1);
                    gl.glVertex2f(x0 + t + h, y0);
                }
                for (float t = -h; t <= w; t += spacing * 1.4f) {
                    gl.glVertex2f(x0 + t, y0);
                    gl.glVertex2f(x0 + t + h, y1);
                }
                break;
            default:
                break;
        }
        gl.glEnd();
        gl.glDisable(GL.GL_SCISSOR_TEST);
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
    }

    void drawLegend(GL2 gl, ChartColorBar legend) {
        if (legend.getPlotOrientation() == PlotOrientation.HORIZONTAL) {
            this.drawLegendHorizontal(gl, legend);
            return;
        }
        LegendScheme ls = legend.getLegendScheme();
        int bNum = ls.getBreakNum();
        if (ls.getLegendBreaks().get(bNum - 1).isNoData()) {
            bNum -= 1;
        }

        float[] legendRect = this.getColorbarLayoutRect(legend);
        float x = legendRect[0];
        float y = legendRect[1];
        float lHeight = legendRect[3] - legendRect[1];
        float lWidth = legendRect[2] - legendRect[0];
        java.util.List<Integer> labelIdxs = new ArrayList<>();
        List<String> tLabels = new ArrayList<>();
        if (legend.isAutoTick()) {
            float legendLen = this.toScreenLength(x, y, 0.0f, x, y + lHeight, 0.0f);
            int tickGap = this.getLegendTickGap(legend, legendLen);
            int sIdx = (bNum % tickGap) / 2;
            int labNum = bNum - 1;
            if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                labNum += 1;
            } else if (legend.isDrawMinLabel()) {
                sIdx = 0;
                labNum = bNum;
            }
            while (sIdx < labNum) {
                labelIdxs.add(sIdx);
                sIdx += tickGap;
            }
        } else {
            int tickIdx;
            for (int i = 0; i < bNum; i++) {
                ColorBreak cb = ls.getLegendBreaks().get(i);
                double v = Double.parseDouble(cb.getEndValue().toString());
                if (legend.getTickLocations().contains(v)) {
                    labelIdxs.add(i);
                    tickIdx = legend.getTickLocations().indexOf(v);
                    tLabels.add(legend.getTickLabels().get(tickIdx).getText());
                }
            }
        }

        //Extension triangles for out-of-range colors: the under/over breaks
        //are drawn as triangles instead of blocks.
        boolean extendMin = false, extendMax = false;
        boolean uniqueValues = ls.getLegendType() == LegendType.UNIQUE_VALUE;
        if ((ls.getLegendType() == LegendType.GRADUATED_COLOR || uniqueValues)
                && legend.getExtendType() != null) {
            extendMin = legend.getExtendType() == ExtendType.MIN
                    || legend.getExtendType() == ExtendType.BOTH;
            extendMax = legend.getExtendType() == ExtendType.MAX
                    || legend.getExtendType() == ExtendType.BOTH;
        }
        //Numeric unique value schemes use their values as the block
        //boundaries: N values produce N-1 color blocks and N boundary ticks
        boolean boundaryMode = this.isNumericUniqueScheme(ls);
        //Graduated color schemes have a boundary interval below the first
        //level and above the last level. Those are not color blocks: they are
        //drawn as extension triangles when extended, or omitted (the blocks
        //always span the level range, e.g. extend='max' starts at the first
        //level). Unique value schemes keep all their breaks as blocks.
        int innerStart = uniqueValues ? 0 : 1;
        int innerEnd = bNum - (uniqueValues ? (boundaryMode ? 1 : 0) : 1);
        int innerNum = Math.max(1, innerEnd - innerStart);
        //Triangle height: 'auto' equals one color block, an extendfrac value
        //is that multiple of a block; otherwise keep the legacy bar width
        float triHeight = this.getExtendTriangleLength(legend, lHeight, innerNum,
                (extendMin ? 1 : 0) + (extendMax ? 1 : 0), lWidth,
                this.getLegacyTriangleLength(legend, lHeight, lWidth));
        float barBottom = y + (extendMin ? triHeight : 0);
        float barTop = y + lHeight - (extendMax ? triHeight : 0);
        float barHeight = (barTop - barBottom) / innerNum;

        //Draw color bar
        gl.glDepthFunc(GL.GL_ALWAYS);
        float yy = barBottom;
        float[] rgba;
        for (int i = innerStart; i < innerEnd; i++) {
            ColorBreak cb = ls.getLegendBreak(i);
            boolean hatch = cb instanceof PolygonBreak
                    && ((PolygonBreak) cb).isUsingHatchStyle();
            //Fill color (hatched blocks show the pattern instead of a fill)
            java.awt.Color fill = cb.getColor();
            if (hatch) {
                fill = ((PolygonBreak) cb).getBackColor();
            }
            if (fill != null && fill.getAlpha() > 0) {
                rgba = fill.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glBegin(GL2.GL_QUADS);
                gl.glVertex2f(x, yy);
                gl.glVertex2f(x + lWidth, yy);
                gl.glVertex2f(x + lWidth, yy + barHeight);
                gl.glVertex2f(x, yy + barHeight);
                gl.glEnd();
            }
            yy += barHeight;
        }

        //Draw extension triangles
        if (extendMin) {
            rgba = ls.getLegendBreak(0).getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(x, barBottom);
            gl.glVertex2f(x + lWidth, barBottom);
            gl.glVertex2f(x + lWidth * 0.5f, y);
            gl.glEnd();
        }
        if (extendMax) {
            rgba = ls.getLegendBreak(bNum - 1).getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(x, barTop);
            gl.glVertex2f(x + lWidth, barTop);
            gl.glVertex2f(x + lWidth * 0.5f, y + lHeight);
            gl.glEnd();
        }

        //Hatch patterns of the color blocks
        if (this.plot.getPositionArea() != null && this.plot.canvasHeight > 0) {
            Rectangle2D hatchRect = this.getColorbarPixelArea(legend);
            float hy = barBottom;
            for (int i = innerStart; i < innerEnd; i++) {
                ColorBreak cb = ls.getLegendBreak(i);
                if (cb instanceof PolygonBreak && ((PolygonBreak) cb).isUsingHatchStyle()) {
                    float sy0 = (float) (hatchRect.getY()
                            + (hy - y) / lHeight * hatchRect.getHeight());
                    float sy1 = (float) (hatchRect.getY()
                            + (hy + barHeight - y) / lHeight * hatchRect.getHeight());
                    this.drawColorbarHatch(gl, (PolygonBreak) cb,
                            (float) hatchRect.getX(), sy0,
                            (float) (hatchRect.getX() + hatchRect.getWidth()), sy1);
                }
                hy += barHeight;
            }
        }

        //Draw neatline
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(legend.getNeatLineSize() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_STRIP);
        gl.glVertex2f(x, barBottom);
        if (extendMin) {
            gl.glVertex2f(x + lWidth * 0.5f, y);
        }
        gl.glVertex2f(x + lWidth, barBottom);
        gl.glVertex2f(x + lWidth, barTop);
        if (extendMax) {
            gl.glVertex2f(x + lWidth * 0.5f, y + lHeight);
        }
        gl.glVertex2f(x, barTop);
        gl.glVertex2f(x, barBottom);
        gl.glEnd();

        //Draw ticks
        int idx = 0;
        String caption;
        //Tick lines are drawn in screen space so their length does not change
        //when a 3D view is rotated
        float tickPx = 5.0f * this.plot.dpiScale;
        float labelX = x + lWidth;
        float strWidth = 0;
        Rectangle2D rect;
        float xShift = this.plot.tickSpace * this.plot.dpiScale;
        if (!legend.isInsideTick()) {
            xShift += tickPx;
        }
        java.util.List<Float> tickPositions = new java.util.ArrayList<>();
        Rectangle2D pixRect = null;
        if (this.plot.getPositionArea() != null && this.plot.canvasHeight > 0) {
            pixRect = this.getColorbarPixelArea(legend);
        }
        this.updateTextRender(legend.getTickLabelFont());
        for (int i = 0; i < bNum; i++) {
            if (labelIdxs.contains(i)) {
                ColorBreak cb = ls.getLegendBreaks().get(i);
                if (legend.isAutoTick()) {
                    if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                        caption = cb.getCaption();
                    } else {
                        caption = DataConvert.removeTailingZeros(cb.getEndValue().toString());
                    }
                } else {
                    caption = tLabels.get(idx);
                }
                float blockY = barBottom + (i - innerStart) * barHeight;
                float yPos;
                if (boundaryMode) {
                    //Value i is the boundary between block i-1 and block i
                    yPos = barBottom + i * barHeight;
                } else if (i < innerStart) {
                    yPos = barBottom;
                } else if (i >= innerEnd) {
                    yPos = barTop;
                } else if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                    //Categorical unique values label the block center
                    yPos = blockY + barHeight * 0.5f;
                } else {
                    yPos = blockY + barHeight;
                }
                float tickX, tickY;
                if (pixRect != null) {
                    tickX = (float) (pixRect.getX() + pixRect.getWidth());
                    tickY = (float) (pixRect.getY() + (yPos - y) / lHeight * pixRect.getHeight());
                } else {
                    Vector2f scr = this.toScreen(x + lWidth, yPos, 0.0f);
                    tickX = scr.x;
                    tickY = scr.y;
                }
                tickPositions.add(tickY);
                rect = this.drawStringScreen(gl, caption, legend.getTickLabelFont(), legend.getTickLabelColor(),
                        tickX, tickY, XAlign.LEFT, YAlign.CENTER, xShift, 0);
                if (strWidth < rect.getWidth())
                    strWidth = (float) rect.getWidth();

                idx += 1;
            }
        }
        //Explicit tick locations that do not coincide with a block boundary
        //(e.g. a tick below the lowest level): draw them at the normalized
        //position like the 2D colorbar does (clamped to the bar ends)
        if (!legend.isAutoTick() && legend.getTickLocations() != null) {
            double vmin = ls.getMinValue();
            double vmax = ls.getMaxValue();
            for (int i = 0; i < legend.getTickLocations().size(); i++) {
                double tv = legend.getTickLocations().get(i);
                boolean matched = false;
                for (int j = 0; j < bNum; j++) {
                    ColorBreak cb = ls.getLegendBreaks().get(j);
                    double ev = Double.parseDouble(cb.getEndValue().toString());
                    if (ev == tv) {
                        matched = true;
                        break;
                    }
                }
                if (matched) {
                    continue;
                }
                double f = vmax > vmin ? (tv - vmin) / (vmax - vmin) : 0.0;
                if (f < 0) {
                    f = 0;
                } else if (f > 1) {
                    f = 1;
                }
                float yPos = barBottom + (float) f * (barTop - barBottom);
                float tickX, tickY;
                if (pixRect != null) {
                    tickX = (float) (pixRect.getX() + pixRect.getWidth());
                    tickY = (float) (pixRect.getY() + (yPos - y) / lHeight * pixRect.getHeight());
                } else {
                    Vector2f scr = this.toScreen(x + lWidth, yPos, 0.0f);
                    tickX = scr.x;
                    tickY = scr.y;
                }
                tickPositions.add(tickY);
                String extraCaption = legend.getTickLabels().get(i).getText();
                rect = this.drawStringScreen(gl, extraCaption, legend.getTickLabelFont(),
                        legend.getTickLabelColor(), tickX, tickY, XAlign.LEFT, YAlign.CENTER, xShift, 0);
                if (strWidth < rect.getWidth())
                    strWidth = (float) rect.getWidth();
            }
        }
        float tickEdge;
        if (pixRect != null) {
            tickEdge = (float) (pixRect.getX() + pixRect.getWidth());
        } else {
            tickEdge = this.toScreen(x + lWidth, y, 0.0f).x;
        }
        this.drawScreenTicks(gl, legend, tickEdge, tickPositions, tickPx);

        //Draw label
        ChartText label = legend.getLabel();
        if (label != null) {
            this.updateTextRender(legend.getLabelFont());
            label.setColor(legend.getTickColor());
            float sx, sy;
            float yShift = this.plot.tickSpace * this.plot.dpiScale;
            float lshift = legend.getLabelShift() * this.plot.dpiScale;
            switch (legend.getLabelLocation()) {
                case "top":
                    // Top/bottom labels are left aligned with the color bar
                    sx = x;
                    sy = y + lHeight;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.LEFT, YAlign.BOTTOM, 0, lshift, yShift);
                    break;
                case "bottom":
                    sx = x;
                    sy = y;
                    yShift = -yShift;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.LEFT, YAlign.TOP, 0, lshift, yShift);
                    break;
                case "left":
                case "in":
                    sx = x;
                    sy = y + lHeight * 0.5f;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift - lshift);
                    break;
                default:
                    sx = labelX;
                    sy = y + lHeight * 0.5f;
                    yShift = -strWidth - yShift;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.CENTER, YAlign.TOP, 90.f, 0, yShift - lshift);
                    break;
            }
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    /**
     * Convert an AWT pixel position to plot coordinates.
     *
     * @param px X in AWT pixels
     * @param pyAwt Y in AWT pixels (y grows down)
     * @return Plot coordinates {x, y}
     */
    private float[] toWorldPixel(float px, float pyAwt) {
        Vector2f v = this.fromScreenAtZ(px - (float) this.plot.renderArea.getX(),
                this.plot.canvasHeight - pyAwt - this.viewport[1], 0.0f);
        return new float[]{v.x, v.y};
    }

    /**
     * Apply a line stipple pattern for legend samples.
     *
     * @param gl GL context
     * @param style Line style
     */
    void applyLegendLineStipple(GL2 gl, LineStyles style) {
        int factor = Math.max(1, Math.round(this.plot.dpiScale));
        if (style == null) {
            gl.glDisable(GL2.GL_LINE_STIPPLE);
            return;
        }
        switch (style) {
            case DASH:
                gl.glLineStipple(factor, (short) 0x0F0F);
                gl.glEnable(GL2.GL_LINE_STIPPLE);
                break;
            case DOT:
                gl.glLineStipple(factor, (short) 0x3333);
                gl.glEnable(GL2.GL_LINE_STIPPLE);
                break;
            case DASH_DOT:
                gl.glLineStipple(factor, (short) 0x087F);
                gl.glEnable(GL2.GL_LINE_STIPPLE);
                break;
            case DASH_DOT_DOT:
                gl.glLineStipple(2 * factor, (short) 0x111F);
                gl.glEnable(GL2.GL_LINE_STIPPLE);
                break;
            default:
                gl.glDisable(GL2.GL_LINE_STIPPLE);
                break;
        }
    }

    /**
     * Draw a marker sample in the legend.
     *
     * @param gl GL context
     * @param style Marker style
     * @param cx Center x in AWT pixels
     * @param cy Center y in AWT pixels
     * @param radius Marker radius in pixels
     * @param fillColor Fill color, may be null
     * @param lineColor Line color
     */
    private void drawLegendMarker(GL2 gl, PointStyle style, float cx, float cy, float radius,
            Color fillColor, Color lineColor) {
        if (style == null) {
            style = PointStyle.SQUARE;
        }
        float r = Math.max(2.0f, radius);
        Color color = fillColor != null ? fillColor : (lineColor != null ? lineColor : Color.BLACK);
        float[] rgba = color.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        switch (style) {
            case CIRCLE:
            case DOUBLE_CIRCLE:
            case CIRCLE_STAR:
                gl.glBegin(GL2.GL_POLYGON);
                for (int k = 0; k < 16; k++) {
                    double a = Math.PI * 2 * k / 16.0;
                    float[] wp = this.toWorldPixel(cx + r * (float) Math.cos(a),
                            cy + r * (float) Math.sin(a));
                    gl.glVertex3f(wp[0], wp[1], 0);
                }
                gl.glEnd();
                break;
            case UP_TRIANGLE: {
                float[][] pts = new float[][]{{0, -r}, {-0.87f * r, 0.6f * r},
                        {0.87f * r, 0.6f * r}};
                this.drawLegendPolygon(gl, cx, cy, pts);
                break;
            }
            case DOWN_TRIANGLE: {
                float[][] pts = new float[][]{{0, r}, {-0.87f * r, -0.6f * r},
                        {0.87f * r, -0.6f * r}};
                this.drawLegendPolygon(gl, cx, cy, pts);
                break;
            }
            case DIAMOND: {
                float[][] pts = new float[][]{{0, -r}, {r, 0}, {0, r}, {-r, 0}};
                this.drawLegendPolygon(gl, cx, cy, pts);
                break;
            }
            case PLUS:
                gl.glLineWidth(1.5f * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                this.legendVertex(gl, cx - r, cy);
                this.legendVertex(gl, cx + r, cy);
                this.legendVertex(gl, cx, cy - r);
                this.legendVertex(gl, cx, cy + r);
                gl.glEnd();
                break;
            case X_CROSS:
                gl.glLineWidth(1.5f * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                this.legendVertex(gl, cx - r, cy - r);
                this.legendVertex(gl, cx + r, cy + r);
                this.legendVertex(gl, cx - r, cy + r);
                this.legendVertex(gl, cx + r, cy - r);
                gl.glEnd();
                break;
            case MINUS:
                gl.glLineWidth(1.5f * this.plot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                this.legendVertex(gl, cx - r, cy);
                this.legendVertex(gl, cx + r, cy);
                gl.glEnd();
                break;
            case STAR: {
                float[][] pts = new float[10][2];
                for (int k = 0; k < 10; k++) {
                    double a = -Math.PI / 2 + Math.PI * 2 * k / 10.0;
                    float rr = (k % 2 == 0) ? r : 0.45f * r;
                    pts[k][0] = rr * (float) Math.cos(a);
                    pts[k][1] = rr * (float) Math.sin(a);
                }
                this.drawLegendPolygon(gl, cx, cy, pts);
                break;
            }
            default: {
                float[][] pts = new float[][]{{-r, -r}, {r, -r}, {r, r}, {-r, r}};
                this.drawLegendPolygon(gl, cx, cy, pts);
                break;
            }
        }
    }

    private void drawLegendPolygon(GL2 gl, float cx, float cy, float[][] pts) {
        gl.glBegin(GL2.GL_POLYGON);
        for (float[] p : pts) {
            this.legendVertex(gl, cx + p[0], cy + p[1]);
        }
        gl.glEnd();
    }

    private void legendVertex(GL2 gl, float px, float pyAwt) {
        float[] w = this.toWorldPixel(px, pyAwt);
        gl.glVertex3f(w[0], w[1], 0);
    }

    void drawSymbolLegend(GL2 gl, ChartLegend legend) {
        java.util.List<ColorBreak> breaks = legend.getLegendBreaks();
        if (breaks == null || breaks.isEmpty() || this.plot.getPositionArea() == null
                || this.plot.renderArea == null) {
            return;
        }
        float dpi = this.plot.dpiScale;
        Font font = legend.getTickLabelFont();
        if (font == null) {
            font = this.plot.xAxis.getTickLabelFont();
        }
        float lineHeight = 18.0f * dpi;
        float symWidth = 24.0f * dpi;
        float gap = 5.0f * dpi;
        this.updateTextRender(font);
        float maxText = 0;
        for (ColorBreak cb : breaks) {
            String cap = cb.getCaption();
            if (cap == null || cap.isEmpty()) {
                cap = " ";
            }
            if (this.hasLatexSegment(cap) || Draw.getStringType(cap) == StringType.LATEX) {
                maxText = Math.max(maxText, this.getMixingDimension(cap, font).width);
            } else {
                maxText = Math.max(maxText, (float) this.textRenderer.getBounds(cap).getWidth());
            }
        }
        ChartText legendTitle = legend.getLabel();
        String titleStr = null;
        float titleH = 0;
        float titleSpace = 0;
        if (legendTitle != null) {
            titleStr = String.join("\n", legendTitle.getTexts());
            this.updateTextRender(legendTitle.getFont());
            Rectangle2D tr = this.textRenderer.getBounds(titleStr);
            titleH = (float) tr.getHeight();
            titleSpace = legend.getTitleSpace() * dpi;
            maxText = Math.max(maxText, (float) tr.getWidth());
        }
        float w = symWidth + gap * 2 + maxText + 10.0f * dpi;
        float h = lineHeight * breaks.size() + 8.0f * dpi
                + (titleStr == null ? 0 : titleH + titleSpace);
        Rectangle2D parea = this.plot.getPositionArea();
        //Base position for the upper left corner of the legend
        float px = (float) parea.getX() + 8.0f * dpi;
        float py = (float) parea.getY() + 8.0f * dpi;
        LegendPosition pos = legend.getPosition();
        if (pos == LegendPosition.CUSTOM) {
            //x/y are normalized to the axes outer position area (the subplot
            //rectangle), with y measured from its bottom. For a single axes
            //the outer area is the whole figure.
            float fw = this.plot.canvasWidth > 0 ? this.plot.canvasWidth
                    : (float) (parea.getX() + parea.getWidth());
            float fh = this.plot.canvasHeight > 0 ? this.plot.canvasHeight
                    : (float) (parea.getY() + parea.getHeight());
            Rectangle2D oarea = this.plot.getOuterPositionArea(
                    new Rectangle2D.Double(0, 0, fw, fh));
            px = (float) (oarea.getX() + oarea.getWidth() * legend.getX());
            py = (float) (oarea.getY() + oarea.getHeight()
                    * (1.0 - legend.getY()) - h);
        } else if (pos == LegendPosition.UPPER_RIGHT) {
            px = (float) (parea.getX() + parea.getWidth()) - w - 8.0f * dpi;
        } else if (pos == LegendPosition.UPPER_CENTER) {
            px = (float) (parea.getX() + (parea.getWidth() - w) / 2.0);
        } else if (pos == LegendPosition.LOWER_LEFT) {
            py = (float) (parea.getY() + parea.getHeight()) - h - 8.0f * dpi;
        } else if (pos == LegendPosition.LOWER_RIGHT) {
            px = (float) (parea.getX() + parea.getWidth()) - w - 8.0f * dpi;
            py = (float) (parea.getY() + parea.getHeight()) - h - 8.0f * dpi;
        } else if (pos == LegendPosition.LOWER_CENTER) {
            px = (float) (parea.getX() + (parea.getWidth() - w) / 2.0);
            py = (float) (parea.getY() + parea.getHeight()) - h - 8.0f * dpi;
        } else if (pos == LegendPosition.CENTER || pos == LegendPosition.CENTER_LEFT
                || pos == LegendPosition.CENTER_RIGHT) {
            py = (float) (parea.getY() + (parea.getHeight() - h) / 2.0);
            if (pos == LegendPosition.CENTER) {
                px = (float) (parea.getX() + (parea.getWidth() - w) / 2.0);
            } else if (pos == LegendPosition.CENTER_RIGHT) {
                px = (float) (parea.getX() + parea.getWidth()) - w - 8.0f * dpi;
            }
        }
        //Apply the explicit pixel shift after the position was resolved, so
        //xshift/yshift work for every legend location (not only upper left).
        //Same sign convention as the 2-D legend (ChartLegend.draw translates
        //by xShift/yShift in screen pixels): positive yshift moves the legend
        //down, negative yshift moves it up.
        px += legend.getXShift() * dpi;
        py += legend.getYShift() * dpi;

        gl.glDepthFunc(GL.GL_ALWAYS);
        float[] p0 = this.toWorldPixel(px, py);
        float[] p1 = this.toWorldPixel(px + w, py + h);
        if (legend.isDrawBackground()) {
            float[] rgba = legend.getBackground().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            gl.glVertex3f(p0[0], p0[1], 0);
            gl.glVertex3f(p1[0], p0[1], 0);
            gl.glVertex3f(p1[0], p1[1], 0);
            gl.glVertex3f(p0[0], p1[1], 0);
            gl.glEnd();
        }
        if (legend.isDrawNeatLine()) {
            float[] rgba = legend.getNeatLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(legend.getNeatLineSize() * dpi);
            gl.glBegin(GL2.GL_LINE_LOOP);
            gl.glVertex3f(p0[0], p0[1], 0);
            gl.glVertex3f(p1[0], p0[1], 0);
            gl.glVertex3f(p1[0], p1[1], 0);
            gl.glVertex3f(p0[0], p1[1], 0);
            gl.glEnd();
        }

        if (titleStr != null) {
            Color titleColor = legendTitle.getColor() != null
                    ? legendTitle.getColor() : Color.BLACK;
            float[] tw = this.toWorldPixel(px + w / 2.0f, py + 4.0f * dpi + titleH / 2.0f);
            this.drawString(gl, titleStr, legendTitle.getFont(), titleColor,
                    tw[0], tw[1], 0, XAlign.CENTER, YAlign.CENTER, 0, 0);
        }

        for (int i = 0; i < breaks.size(); i++) {
            ColorBreak cb = breaks.get(i);
                  float cy = py + 4.0f * dpi
                    + (titleStr == null ? 0 : titleH + titleSpace)
                    + lineHeight * (i + 0.5f);
            float sx0 = px + gap;
            float sx1 = sx0 + symWidth;
            float[] w0 = this.toWorldPixel(sx0, cy);
            float[] w1 = this.toWorldPixel(sx1, cy);
            if (cb instanceof PolylineBreak) {
                PolylineBreak pb = (PolylineBreak) cb;
                Color lineColor = pb.getColor() != null ? pb.getColor() : Color.BLACK;
                // Legend samples always show a short line segment (with the
                // marker in the middle), also for marker-only series, so the
                // legend reads like the reference figure
                if (pb.isDrawPolyline() || pb.isDrawSymbol()) {
                    float[] rgba = lineColor.getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(Math.max(1.0f, pb.getWidth()) * dpi);
                    LineStyles ls = pb.isDrawPolyline() ? pb.getStyle() : LineStyles.SOLID;
                    this.applyLegendLineStipple(gl, ls);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(w0[0], w0[1], 0);
                    gl.glVertex3f(w1[0], w1[1], 0);
                    gl.glEnd();
                    gl.glDisable(GL2.GL_LINE_STIPPLE);
                }
                PointStyle ps = pb.getSymbolStyle();
                if (ps != null && pb.isDrawSymbol()) {
                    Color fc = pb.getSymbolFillColor() != null
                            ? pb.getSymbolFillColor() : pb.getSymbolColor();
                    if (fc == null) {
                        fc = lineColor;
                    }
                    Color lc = pb.getSymbolColor() != null ? pb.getSymbolColor() : lineColor;
                    float size = pb.getSymbolSize() > 0 ? pb.getSymbolSize() : 6.0f;
                    //Keep the legend marker clear but smaller than before
                    float radius = Math.max(3.5f, Math.max(size, 8.0f) * 0.6f) * dpi;
                    this.drawLegendMarker(gl, ps, sx0 + symWidth / 2.0f, cy,
                            radius, fc, lc);
                }
            } else if (cb instanceof PointBreak) {
                PointBreak pb = (PointBreak) cb;
                Color color = pb.getColor() != null ? pb.getColor() : Color.BLACK;
                Color fc = pb.isDrawFill() ? color : null;
                Color lc = pb.getOutlineColor() != null ? pb.getOutlineColor() : color;
                this.drawLegendMarker(gl, pb.getStyle(), sx0 + symWidth / 2.0f, cy,
                        Math.max(2.5f, pb.getSize() * 0.4f) * dpi, fc, lc);
            } else if (cb instanceof PolygonBreak) {
                PolygonBreak pb = (PolygonBreak) cb;
                float[] rgba = pb.getColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                //Smaller swatch: shorter and flatter than the text row
                float half = Math.max(4.0f * dpi, lineHeight * 0.32f);
                float[] c0 = this.toWorldPixel(sx0, cy - half);
                float[] c1 = this.toWorldPixel(sx1, cy + half);
                gl.glBegin(GL2.GL_QUADS);
                gl.glVertex3f(c0[0], c0[1], 0);
                gl.glVertex3f(c1[0], c0[1], 0);
                gl.glVertex3f(c1[0], c1[1], 0);
                gl.glVertex3f(c0[0], c1[1], 0);
                gl.glEnd();
                if (pb.isDrawOutline() && pb.getOutlineColor() != null) {
                    float[] orgba = pb.getOutlineColor().getRGBComponents(null);
                    gl.glColor4f(orgba[0], orgba[1], orgba[2], orgba[3]);
                    gl.glLineWidth(Math.max(1.0f, pb.getOutlineSize()) * dpi);
                    gl.glBegin(GL2.GL_LINE_LOOP);
                    gl.glVertex3f(c0[0], c0[1], 0);
                    gl.glVertex3f(c1[0], c0[1], 0);
                    gl.glVertex3f(c1[0], c1[1], 0);
                    gl.glVertex3f(c0[0], c1[1], 0);
                    gl.glEnd();
                }
            } else if (cb.getColor() != null) {
                //Plain color breaks (image / raster legend schemes) have no
                //symbol of their own: draw a filled swatch so every level shows
                //its color in the legend.
                float[] rgba = cb.getColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                float half = Math.max(4.0f * dpi, lineHeight * 0.32f);
                float[] c0 = this.toWorldPixel(sx0, cy - half);
                float[] c1 = this.toWorldPixel(sx1, cy + half);
                gl.glBegin(GL2.GL_QUADS);
                gl.glVertex3f(c0[0], c0[1], 0);
                gl.glVertex3f(c1[0], c0[1], 0);
                gl.glVertex3f(c1[0], c1[1], 0);
                gl.glVertex3f(c0[0], c1[1], 0);
                gl.glEnd();
                //A thin outline keeps neighbouring light colors distinguishable
                gl.glColor4f(0f, 0f, 0f, 1f);
                gl.glLineWidth(Math.max(1.0f, 1.0f) * dpi);
                gl.glBegin(GL2.GL_LINE_LOOP);
                gl.glVertex3f(c0[0], c0[1], 0);
                gl.glVertex3f(c1[0], c0[1], 0);
                gl.glVertex3f(c1[0], c1[1], 0);
                gl.glVertex3f(c0[0], c1[1], 0);
                gl.glEnd();
            }
            String cap = cb.getCaption();
            if (cap == null) {
                cap = "";
            }
            float[] tw = this.toWorldPixel(sx1 + gap, cy);
            // Optical vertical centering: put the text baseline so that the
            // glyph box center (ascent/descent) sits on the row center line
            BufferedImage fmImg = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D fmG = fmImg.createGraphics();
            FontMetrics fm = fmG.getFontMetrics(this.getDpiFont(font));
            float baselineShift = (fm.getAscent() - fm.getDescent()) / 2.0f;
            fmG.dispose();
            if (this.hasLatexSegment(cap) || Draw.getStringType(cap) == StringType.LATEX) {
                Vector2f sp = this.toScreen(tw[0], tw[1], 0.0f);
                this.drawMixingStringScreen(gl, cap, font, Color.BLACK,
                        sp.x, sp.y - baselineShift, XAlign.LEFT, YAlign.BOTTOM);
            } else {
                //Align the rendered ink center of the caption with the sample
                //row center: YAlign.CENTER applies a 0.3*height baseline shift
                this.drawString(gl, cap, font, Color.BLACK, tw[0], tw[1], 0,
                        XAlign.LEFT, YAlign.CENTER, 0, 0);
            }
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    void drawColorbar(GL2 gl, ChartColorBar legend) {
        if (legend.getPlotOrientation() == PlotOrientation.HORIZONTAL) {
            this.drawColorbarHorizontal(gl, legend);
            return;
        }
        LegendScheme ls = legend.getLegendScheme();
        ColorMap colorMap = ls.getColorMap();
        Normalize normalize = ls.getNormalize();
        int bNum = colorMap.getColorCount();
        if (normalize instanceof BoundaryNorm) {
            bNum = ((BoundaryNorm) normalize).getNRegions();
        }

        float[] legendRect = this.getColorbarLayoutRect(legend);
        float x = legendRect[0];
        float y = legendRect[1];
        float legendHeight = legendRect[3] - legendRect[1];
        float barWidth = legendRect[2] - legendRect[0];
        boolean extendMin = legend.getExtendType() == ExtendType.MIN
                || legend.getExtendType() == ExtendType.BOTH;
        boolean extendMax = legend.getExtendType() == ExtendType.MAX
                || legend.getExtendType() == ExtendType.BOTH;
        //Triangle height: 'auto' equals one color block, an extendfrac value
        //is that multiple of a block; otherwise keep the legacy bar width
        float triHeight = this.getExtendTriangleLength(legend, legendHeight, bNum,
                (extendMin ? 1 : 0) + (extendMax ? 1 : 0), barWidth,
                this.getLegacyTriangleLength(legend, legendHeight, barWidth));
        float barBottom = y + (extendMin ? triHeight : 0);
        float barTop = y + legendHeight - (extendMax ? triHeight : 0);
        float minMaxHeight = barTop - barBottom;
        float barHeight = minMaxHeight / bNum;

        //Draw color bar
        gl.glDepthFunc(GL.GL_ALWAYS);
        float yy = barBottom;
        float[] rgba;
        Color[] colors = colorMap.getColors(bNum);
        for (int i = 0; i < bNum; i++) {
            //Fill color
            rgba = colors[i].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            gl.glVertex2f(x, yy);
            gl.glVertex2f(x + barWidth, yy);
            gl.glVertex2f(x + barWidth, yy + barHeight);
            gl.glVertex2f(x, yy + barHeight);
            gl.glEnd();
            yy += barHeight;
        }

        //Draw extension triangles
        if (extendMin) {
            rgba = colors[0].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(x, barBottom);
            gl.glVertex2f(x + barWidth, barBottom);
            gl.glVertex2f(x + barWidth * 0.5f, y);
            gl.glEnd();
        }
        if (extendMax) {
            rgba = colors[bNum - 1].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(x, barTop);
            gl.glVertex2f(x + barWidth, barTop);
            gl.glVertex2f(x + barWidth * 0.5f, y + legendHeight);
            gl.glEnd();
        }

        //Draw neatline
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(legend.getNeatLineSize() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_STRIP);
        gl.glVertex2f(x, barBottom);
        if (extendMin) {
            gl.glVertex2f(x + barWidth * 0.5f, y);
        }
        gl.glVertex2f(x + barWidth, barBottom);
        gl.glVertex2f(x + barWidth, barTop);
        if (extendMax) {
            gl.glVertex2f(x + barWidth * 0.5f, y + legendHeight);
        }
        gl.glVertex2f(x, barTop);
        gl.glVertex2f(x, barBottom);
        gl.glEnd();

        //Draw ticks
        int idx = 0;
        yy = barBottom;
        String caption;
        //Tick lines are drawn in screen space so their length does not change
        //when a 3D view is rotated
        float tickPx = 5.0f * this.plot.dpiScale;
        float labelX = x + barWidth;
        float strWidth = 0;
        Rectangle2D rect;
        float xShift = this.plot.tickSpace * this.plot.dpiScale;
        if (!legend.isInsideTick()) {
            xShift += tickPx;
        }
        java.util.List<Float> tickPositions = new java.util.ArrayList<>();
        Rectangle2D pixRect = null;
        if (this.plot.getPositionArea() != null && this.plot.canvasHeight > 0) {
            pixRect = this.getColorbarPixelArea(legend);
        }
        this.updateTextRender(legend.getTickLabelFont());
        for (int i = 0; i < legend.getTickLocations().size(); i++) {
            yy = barBottom + minMaxHeight * normalize.apply(legend.getTickLocations().get(i)).floatValue();
            String label = legend.getTickLabels().get(i).getText();
            float tickX, tickY;
            if (pixRect != null) {
                tickX = (float) (pixRect.getX() + pixRect.getWidth());
                tickY = (float) (pixRect.getY() + (yy - y) / legendHeight * pixRect.getHeight());
            } else {
                Vector2f scr = this.toScreen(x + barWidth, yy, 0.0f);
                tickX = scr.x;
                tickY = scr.y;
            }
            tickPositions.add(tickY);
            rect = this.drawStringScreen(gl, label, legend.getTickLabelFont(), legend.getTickLabelColor(),
                    tickX, tickY, XAlign.LEFT, YAlign.CENTER, xShift, 0);
            if (strWidth < rect.getWidth())
                strWidth = (float) rect.getWidth();
        }
        float tickEdge;
        if (pixRect != null) {
            tickEdge = (float) (pixRect.getX() + pixRect.getWidth());
        } else {
            tickEdge = this.toScreen(x + barWidth, y, 0.0f).x;
        }
        this.drawScreenTicks(gl, legend, tickEdge, tickPositions, tickPx);

        //Draw logarithmic minor tick lines
        if (legend.isDrawMinorTick() && normalize instanceof LogNorm) {
            java.util.List<Float> minorPositions = new java.util.ArrayList<>();
            for (int i = 0; i < legend.getTickLocations().size() - 1; i++) {
                double v1 = legend.getTickLocations().get(i);
                double v2 = legend.getTickLocations().get(i + 1);
                for (int j = 2; j <= 9; j++) {
                    double v = v1 * j;
                    if (v >= v2) {
                        break;
                    }
                    float my = barBottom + minMaxHeight * normalize.apply(v).floatValue();
                    if (pixRect != null) {
                        minorPositions.add((float) (pixRect.getY()
                                + (my - y) / legendHeight * pixRect.getHeight()));
                    } else {
                        minorPositions.add(this.toScreen(x + barWidth, my, 0.0f).y);
                    }
                }
            }
            this.drawScreenTicks(gl, legend, tickEdge, minorPositions, tickPx * 0.6f);
        }

        //Draw label
        ChartText label = legend.getLabel();
        if (label != null) {
            this.updateTextRender(legend.getLabelFont());
            label.setColor(legend.getTickColor());
            float sx, sy;
            float yShift = this.plot.tickSpace * this.plot.dpiScale;
            float lshift = legend.getLabelShift() * this.plot.dpiScale;
            switch (legend.getLabelLocation()) {
                case "top":
                    // Top/bottom labels are left aligned with the color bar
                    sx = x;
                    sy = y + legendHeight;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.LEFT, YAlign.BOTTOM, 0, lshift, yShift);
                    break;
                case "bottom":
                    sx = x;
                    sy = y;
                    yShift = -yShift;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.LEFT, YAlign.TOP, 0, lshift, yShift);
                    break;
                case "left":
                case "in":
                    sx = x;
                    sy = y + legendHeight * 0.5f;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift - lshift);
                    break;
                default:
                    sx = labelX;
                    sy = y + legendHeight * 0.5f;
                    yShift = -strWidth - yShift;
                    drawString(gl, label, sx, sy, 0.0f, XAlign.CENTER, YAlign.TOP, 90.f, 0, yShift - lshift);
                    break;
            }
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    /**
     * Draw a horizontal colorbar below the plot box. The rectangle comes from
     * the same layout as the vertical colorbar, so the room reserved by the
     * tight inset is used consistently.
     *
     * @param gl GL context
     * @param legend Colorbar
     */
    void drawColorbarHorizontal(GL2 gl, ChartColorBar legend) {

        LegendScheme ls = legend.getLegendScheme();
        ColorMap colorMap = ls.getColorMap();
        Normalize normalize = ls.getNormalize();
        int bNum = colorMap.getColorCount();
        if (normalize instanceof BoundaryNorm) {
            bNum = ((BoundaryNorm) normalize).getNRegions();
        }

        float[] rect = this.getColorbarLayoutRect(legend);
        float x = rect[0];
        float y = rect[1];
        float barLength = rect[2] - rect[0];
        float barThickness = rect[3] - rect[1];
        boolean extendMin = legend.getExtendType() == ExtendType.MIN
                || legend.getExtendType() == ExtendType.BOTH;
        boolean extendMax = legend.getExtendType() == ExtendType.MAX
                || legend.getExtendType() == ExtendType.BOTH;
        //Triangle length: 'auto' equals one color block, an extendfrac value
        //is that multiple of a block; otherwise keep the legacy bar thickness
        float triWidth = this.getExtendTriangleLength(legend, barLength, bNum,
                (extendMin ? 1 : 0) + (extendMax ? 1 : 0), barThickness,
                this.getLegacyTriangleLength(legend, barLength, barThickness, true));
        float barStart = x + (extendMin ? triWidth : 0);
        float barEnd = x + barLength - (extendMax ? triWidth : 0);
        float barWidth = (barEnd - barStart) / bNum;

        //Draw color bar
        gl.glDepthFunc(GL.GL_ALWAYS);
        Color[] colors = colorMap.getColors(bNum);
        float xx = barStart;
        float[] rgba;
        for (int i = 0; i < bNum; i++) {
            rgba = colors[i].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUADS);
            gl.glVertex2f(xx, y);
            gl.glVertex2f(xx + barWidth, y);
            gl.glVertex2f(xx + barWidth, y + barThickness);
            gl.glVertex2f(xx, y + barThickness);
            gl.glEnd();
            xx += barWidth;
        }

        //Draw extension triangles
        if (extendMin) {
            rgba = colors[0].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(barStart, y);
            gl.glVertex2f(barStart, y + barThickness);
            gl.glVertex2f(x, y + barThickness * 0.5f);
            gl.glEnd();
        }
        if (extendMax) {
            rgba = colors[bNum - 1].getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(barEnd, y);
            gl.glVertex2f(barEnd, y + barThickness);
            gl.glVertex2f(x + barLength, y + barThickness * 0.5f);
            gl.glEnd();
        }

        //Draw neatline
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(legend.getNeatLineSize() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_STRIP);
        gl.glVertex2f(barStart, y);
        if (extendMin) {
            gl.glVertex2f(x, y + barThickness * 0.5f);
        }
        gl.glVertex2f(barStart, y + barThickness);
        gl.glVertex2f(barEnd, y + barThickness);
        if (extendMax) {
            gl.glVertex2f(x + barLength, y + barThickness * 0.5f);
        }
        gl.glVertex2f(barEnd, y);
        gl.glVertex2f(barStart, y);
        gl.glEnd();

        //Draw ticks
        float tickLen = this.screenSizedLength(x, y, 5.0f * this.plot.dpiScale);
        if (legend.isInsideTick() && tickLen > barThickness) {
            tickLen = barThickness;
        }
        float labelY = y;
        if (!legend.isInsideTick()) {
            labelY -= tickLen;
        }
        float labelShift = this.plot.tickSpace * this.plot.dpiScale;
        // Draw tick marks in screen space so they are always visible
        Vector2f barScrPt = this.toScreen(x, y, 0.0f);
        float tickPx = 5.0f * this.plot.dpiScale;
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glDisable(GL.GL_DEPTH_TEST);
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, legend.getTickWidth()) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        for (int i = 0; i < legend.getTickLocations().size(); i++) {
            float tx2 = barStart + (barEnd - barStart) * normalize.apply(
                    legend.getTickLocations().get(i)).floatValue();
            float sx2 = this.toScreen(tx2, y, 0.0f).x;
            gl.glVertex3f(sx2, barScrPt.y, 0.0f);
            gl.glVertex3f(sx2, barScrPt.y - tickPx, 0.0f);
        }
        //Draw logarithmic minor tick lines
        if (legend.isDrawMinorTick() && normalize instanceof LogNorm) {
            for (int i = 0; i < legend.getTickLocations().size() - 1; i++) {
                double v1 = legend.getTickLocations().get(i);
                double v2 = legend.getTickLocations().get(i + 1);
                for (int j = 2; j <= 9; j++) {
                    double v = v1 * j;
                    if (v >= v2) {
                        break;
                    }
                    float tx2 = barStart + (barEnd - barStart)
                            * normalize.apply(v).floatValue();
                    float sx2 = this.toScreen(tx2, y, 0.0f).x;
                    gl.glVertex3f(sx2, barScrPt.y, 0.0f);
                    gl.glVertex3f(sx2, barScrPt.y - tickPx * 0.6f, 0.0f);
                }
            }
        }
        gl.glEnd();
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        this.updateTextRender(legend.getTickLabelFont());
        for (int i = 0; i < legend.getTickLocations().size(); i++) {
            float tx = barStart + (barEnd - barStart) * normalize.apply(legend.getTickLocations().get(i)).floatValue();
            String label = legend.getTickLabels().get(i).getText();
            this.drawString(gl, label, legend.getTickLabelFont(), legend.getTickLabelColor(),
                    tx, labelY, 0, XAlign.CENTER, YAlign.TOP, 0, 0, -labelShift);
        }

        //Draw label
        ChartText label = legend.getLabel();
        if (label != null) {
            float tickTextHeight = (float) new TextRenderer(this.getDpiFont(legend.getTickLabelFont()))
                    .getBounds("Text".subSequence(0, 4)).getHeight();
            this.updateTextRender(legend.getLabelFont());
            label.setColor(legend.getTickColor());
            String labelLoc2 = legend.getLabelLocation();
            float lshift2 = legend.getLabelShift() * this.plot.dpiScale;
            if ("left".equals(labelLoc2)) {
                this.drawString(gl, label, x - labelShift, y + barThickness * 0.5f, 0.0f,
                        XAlign.RIGHT, YAlign.CENTER, 0, 0, lshift2);
            } else if ("right".equals(labelLoc2)) {
                this.drawString(gl, label, x + barLength + labelShift, y + barThickness * 0.5f, 0.0f,
                        XAlign.LEFT, YAlign.CENTER, 0, 0, lshift2);
            } else {
                float tickPix2 = 0;
                com.jogamp.opengl.util.awt.TextRenderer tr2 =
                        new com.jogamp.opengl.util.awt.TextRenderer(
                                this.getDpiFont(legend.getTickLabelFont()));
                for (ChartText tl : legend.getTickLabels()) {
                    tickPix2 = Math.max(tickPix2,
                            (float) tr2.getBounds(tl.getText()).getHeight());
                }
                Vector2f bp2 = this.toScreen(x + barLength * 0.5f, labelY, 0.0f);
                Vector2f lp2 = this.fromScreenAtZ(bp2.x, bp2.y - tickPix2
                        - (18.0f + legend.getLabelShift()) * this.plot.dpiScale, 0.0f);
                this.drawString(gl, label, lp2.x, lp2.y, 0.0f,
                        XAlign.CENTER, YAlign.TOP, 0, 0, 0);
            }
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    /**
     * Draw a horizontal categorical legend below the plot box.
     *
     * @param gl GL context
     * @param legend Legend
     */
    void drawLegendHorizontal(GL2 gl, ChartColorBar legend) {

        LegendScheme ls = legend.getLegendScheme();
        int bNum = ls.getBreakNum();
        if (ls.getLegendBreaks().get(bNum - 1).isNoData()) {
            bNum -= 1;
        }

        float[] rect = this.getColorbarLayoutRect(legend);
        float x = rect[0];
        float y = rect[1];
        float barLength = rect[2] - rect[0];
        float barThickness = rect[3] - rect[1];
        boolean extendMin = false, extendMax = false;
        boolean uniqueValues = ls.getLegendType() == LegendType.UNIQUE_VALUE;
        if ((ls.getLegendType() == LegendType.GRADUATED_COLOR || uniqueValues)
                && legend.getExtendType() != null) {
            extendMin = legend.getExtendType() == ExtendType.MIN
                    || legend.getExtendType() == ExtendType.BOTH;
            extendMax = legend.getExtendType() == ExtendType.MAX
                    || legend.getExtendType() == ExtendType.BOTH;
        }
        //Numeric unique value schemes use their values as the block
        //boundaries: N values produce N-1 color blocks and N boundary ticks
        boolean boundaryMode = this.isNumericUniqueScheme(ls);
        //Graduated color schemes have a boundary interval below the first
        //level and above the last level. Those are not color blocks: they are
        //drawn as extension triangles when extended, or omitted (the blocks
        //always span the level range, e.g. extend='max' starts at the first
        //level). Unique value schemes keep all their breaks as blocks.
        int innerStart = uniqueValues ? 0 : 1;
        int innerEnd = bNum - (uniqueValues ? (boundaryMode ? 1 : 0) : 1);
        int innerNum = Math.max(1, innerEnd - innerStart);
        //Triangle length: 'auto' equals one color block, an extendfrac value
        //is that multiple of a block; otherwise keep the legacy bar thickness
        float triWidth = this.getExtendTriangleLength(legend, barLength, innerNum,
                (extendMin ? 1 : 0) + (extendMax ? 1 : 0), barThickness,
                this.getLegacyTriangleLength(legend, barLength, barThickness, true));
        float barStart = x + (extendMin ? triWidth : 0);
        float barEnd = x + barLength - (extendMax ? triWidth : 0);
        float blockWidth = (barEnd - barStart) / innerNum;

        //Draw color blocks
        gl.glDepthFunc(GL.GL_ALWAYS);
        float[] rgba;
        float xx = barStart;
        for (int i = innerStart; i < innerEnd; i++) {
            ColorBreak cb = ls.getLegendBreak(i);
            boolean hatch = cb instanceof PolygonBreak
                    && ((PolygonBreak) cb).isUsingHatchStyle();
            //Fill color (hatched blocks show the pattern instead of a fill)
            java.awt.Color fill = cb.getColor();
            if (hatch) {
                fill = ((PolygonBreak) cb).getBackColor();
            }
            if (fill != null && fill.getAlpha() > 0) {
                rgba = fill.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glBegin(GL2.GL_QUADS);
                gl.glVertex2f(xx, y);
                gl.glVertex2f(xx + blockWidth, y);
                gl.glVertex2f(xx + blockWidth, y + barThickness);
                gl.glVertex2f(xx, y + barThickness);
                gl.glEnd();
            }
            xx += blockWidth;
        }

        //Draw extension triangles
        if (extendMin) {
            rgba = ls.getLegendBreak(0).getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(barStart, y);
            gl.glVertex2f(barStart, y + barThickness);
            gl.glVertex2f(x, y + barThickness * 0.5f);
            gl.glEnd();
        }
        if (extendMax) {
            rgba = ls.getLegendBreak(bNum - 1).getColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_TRIANGLES);
            gl.glVertex2f(barEnd, y);
            gl.glVertex2f(barEnd, y + barThickness);
            gl.glVertex2f(x + barLength, y + barThickness * 0.5f);
            gl.glEnd();
        }

        //Hatch patterns of the color blocks
        if (this.plot.getPositionArea() != null && this.plot.canvasHeight > 0) {
            Rectangle2D hatchRect = this.getColorbarPixelArea(legend);
            float hx = barStart;
            for (int i = innerStart; i < innerEnd; i++) {
                ColorBreak cb = ls.getLegendBreak(i);
                if (cb instanceof PolygonBreak && ((PolygonBreak) cb).isUsingHatchStyle()) {
                    float sx0 = (float) (hatchRect.getX()
                            + (hx - x) / barLength * hatchRect.getWidth());
                    float sx1 = (float) (hatchRect.getX()
                            + (hx + blockWidth - x) / barLength * hatchRect.getWidth());
                    this.drawColorbarHatch(gl, (PolygonBreak) cb, sx0,
                            (float) hatchRect.getY(), sx1,
                            (float) (hatchRect.getY() + hatchRect.getHeight()));
                }
                hx += blockWidth;
            }
        }

        //Draw neatline
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(legend.getNeatLineSize() * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINE_STRIP);
        gl.glVertex2f(barStart, y);
        if (extendMin) {
            gl.glVertex2f(x, y + barThickness * 0.5f);
        }
        gl.glVertex2f(barStart, y + barThickness);
        gl.glVertex2f(barEnd, y + barThickness);
        if (extendMax) {
            gl.glVertex2f(x + barLength, y + barThickness * 0.5f);
        }
        gl.glVertex2f(barEnd, y);
        gl.glVertex2f(barStart, y);
        gl.glEnd();

        //Draw captions
        float barPixels = this.toScreenLength(x, y, 0.0f, x + barLength, y, 0.0f);
        int tickGap = this.getLegendTickGapH(legend, barPixels, bNum);
        java.util.List<Integer> labelIdxs = new ArrayList<>();
        List<String> tLabels = new ArrayList<>();
        if (legend.isAutoTick()) {
            int sIdx = (bNum % tickGap) / 2;
            int labNum = bNum - 1;
            if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                labNum += 1;
            } else if (legend.isDrawMinLabel()) {
                sIdx = 0;
                labNum = bNum;
            }
            while (sIdx < labNum) {
                labelIdxs.add(sIdx);
                sIdx += tickGap;
            }
        } else {
            for (int i = 0; i < bNum; i++) {
                ColorBreak cb = ls.getLegendBreaks().get(i);
                double v = Double.parseDouble(cb.getEndValue().toString());
                if (legend.getTickLocations().contains(v)) {
                    labelIdxs.add(i);
                    tLabels.add(legend.getTickLabels().get(legend.getTickLocations().indexOf(v)).getText());
                }
            }
        }
        //Draw tick marks below the bar (screen space, always visible)
        //The tick of a legend break marks its end value, i.e. the boundary at
        //the right edge of its color block - the same convention as the
        //vertical legend where the tick is drawn at the top edge of the block.
        //Unique value legends label the block itself, so they use its center.
        float tickBlockOffset = boundaryMode ? 0.0f
                : (ls.getLegendType() == LegendType.UNIQUE_VALUE ? 0.5f : 1.0f);
        Vector2f barScr = this.toScreen(x, y, 0.0f);
        float tickPx = 5.0f * this.plot.dpiScale;
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        this.glu.gluOrtho2D(0, this.plot.width, 0, this.plot.height);
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPushMatrix();
        gl.glLoadIdentity();
        gl.glDisable(GL.GL_DEPTH_TEST);
        rgba = legend.getTickColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, legend.getTickWidth()) * this.plot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        for (int idx = 0; idx < labelIdxs.size(); idx++) {
            int i2 = labelIdxs.get(idx);
            float txc = barStart + blockWidth * (i2 - innerStart + tickBlockOffset);
            float sxc = this.toScreen(txc, y, 0.0f).x;
            gl.glVertex3f(sxc, barScr.y, 0.0f);
            gl.glVertex3f(sxc, barScr.y - tickPx, 0.0f);
        }
        gl.glEnd();
        gl.glEnable(GL.GL_DEPTH_TEST);
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glPopMatrix();
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glPopMatrix();
        float labelShift = this.plot.tickSpace * this.plot.dpiScale;
        this.updateTextRender(legend.getTickLabelFont());
        for (int idx = 0; idx < labelIdxs.size(); idx++) {
            int i = labelIdxs.get(idx);
            ColorBreak cb = ls.getLegendBreaks().get(i);
            String caption;
            if (legend.isAutoTick()) {
                if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                    caption = cb.getCaption();
                } else {
                    caption = DataConvert.removeTailingZeros(cb.getEndValue().toString());
                }
            } else {
                caption = tLabels.get(idx);
            }
            float tx = barStart + blockWidth * (i - innerStart + tickBlockOffset);
            this.updateTextRender(legend.getTickLabelFont());
            Rectangle2D cbBounds = this.textRenderer.getBounds(caption);
            Vector2f capScr = this.toScreen(tx, y, 0.0f);
            Vector2f capWorld = this.fromScreenAtZ(capScr.x, capScr.y - tickPx
                    - labelShift - (float) cbBounds.getHeight() * 0.5f, 0.0f);
            this.drawString(gl, caption, legend.getTickLabelFont(), legend.getTickLabelColor(),
                    capWorld.x, capWorld.y, 0, XAlign.CENTER, YAlign.CENTER, 0, 0, 0);
        }

        //Draw label
        ChartText label = legend.getLabel();
        if (label != null) {
            float tickTextHeight = (float) new TextRenderer(this.getDpiFont(legend.getTickLabelFont()))
                    .getBounds("Text".subSequence(0, 4)).getHeight();
            this.updateTextRender(legend.getLabelFont());
            label.setColor(legend.getTickColor());
            String labelLoc = legend.getLabelLocation();

            Rectangle2D pixRect = this.getColorbarPixelArea(legend);
            float midY = (float) (pixRect.getY() + pixRect.getHeight() / 2.0);
            float lshift = legend.getLabelShift() * this.plot.dpiScale;
            if ("left".equals(labelLoc)) {
                // Right-aligned when the label is at the left end of the bar
                Vector2f wp = this.fromScreenAtZ((float) pixRect.getX() - labelShift, midY, 0.0f);
                this.drawString(gl, label, wp.x, wp.y, 0.0f,
                        XAlign.RIGHT, YAlign.CENTER, 0, 0, lshift);
            } else if ("right".equals(labelLoc)) {
                // Left-aligned when the label is at the right end of the bar
                Vector2f wp = this.fromScreenAtZ(
                        (float) (pixRect.getX() + pixRect.getWidth()) + labelShift, midY, 0.0f);
                this.drawString(gl, label, wp.x, wp.y, 0.0f,
                        XAlign.LEFT, YAlign.CENTER, 0, 0, lshift);
            } else {
                float tickPix = 0;
                com.jogamp.opengl.util.awt.TextRenderer tr =
                        new com.jogamp.opengl.util.awt.TextRenderer(
                                this.getDpiFont(legend.getTickLabelFont()));
                for (ChartText tl : legend.getTickLabels()) {
                    tickPix = Math.max(tickPix,
                            (float) tr.getBounds(tl.getText()).getHeight());
                }
                Vector2f bp = this.toScreen(x + barLength * 0.5f, y, 0.0f);
                Vector2f lp = this.fromScreenAtZ(bp.x, bp.y - tickPix
                        - (18.0f + legend.getLabelShift()) * this.plot.dpiScale, 0.0f);
                this.drawString(gl, label, lp.x, lp.y + (float) (label.getYShift() * 0), 0.0f,
                        XAlign.CENTER, YAlign.TOP, 0, 0, 0);
            }
        }
        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    /**
     * Update projections
     */
    public void updateProjections(GLAutoDrawable drawable) {
        final GL2 gl = drawable.getGL().getGL2();

        final float h = this.plot.height == 0 ? 1.0f : (float) this.plot.width / (float) this.plot.height;
        gl.glMatrixMode(GL2.GL_PROJECTION);
        gl.glLoadIdentity();

        if (this.plot.orthographic) {
            float v = 1.9f;
            float xv = v * Math.max(1.0f, h);
            float yv = v * Math.max(1.0f, 1.0f / h);
            gl.glOrthof(-xv, xv, -yv, yv, -this.plot.distance, this.plot.distance);
            if (this.plot.stretchToFill && !this.plot.is2D()) {
                this.updateStretchProjection(gl);
            }
        } else {
            float near = 0.1f;
            float far = 1000.0f;
            this.glu.gluPerspective(45.0f, h, near, far);
            this.glu.gluLookAt(0.0f, 0.0f, this.plot.distance, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f);
        }
        gl.glMatrixMode(GL2.GL_MODELVIEW);
        gl.glLoadIdentity();
    }

    /**
     * Read the current viewport and camera matrices from the GL context.
     */
    protected void updateMatrix(GL2 gl) {
        gl.glGetIntegerv(GL2.GL_VIEWPORT, this.viewport, 0);
        gl.glGetFloatv(GL2.GL_MODELVIEW_MATRIX, this.mvmatrix, 0);
        gl.glGetFloatv(GL2.GL_PROJECTION_MATRIX, this.projmatrix, 0);
        this.modelViewMatrix = this.toMatrix(this.mvmatrix);
        this.projectionMatrix = this.toMatrix(this.projmatrix);
        this.viewProjMatrix = this.projectionMatrix
                .mul(this.modelViewMatrix);
    }

    /**
     * Capture the camera matrices of the current (data) rendering pass so data
     * coordinates can be transformed to pixels after the frame is finished.
     */
    void captureDataMatrices() {
        System.arraycopy(this.mvmatrix, 0, this.dataMvmatrix, 0, 16);
        System.arraycopy(this.projmatrix, 0, this.dataProjmatrix, 0, 16);
        this.matricesValid = true;
    }

    /**
     * Get 3D coordinates from screen 2D coordinates using the active context.
     */
    public Vector3f unProject(float x, float y) {
        if (this.gl == null) {
            return new Vector3f();
        }
        return this.unProject(x, y, this.gl);
    }

    /**
     * Get 3D coordinates from screen 2D coordinates using the given context.
     */
    public Vector3f unProject(float x, float y, GL2 gl) {
        y = this.viewport[3] - y;
        FloatBuffer buffer = FloatBuffer.allocate(4);
        gl.glReadPixels((int) x, (int) y, 1, 1,
                gl.GL_DEPTH_COMPONENT, gl.GL_FLOAT, buffer);
        float z = buffer.get();
        float[] out = new float[4];
        this.glu.gluUnProject(
                x,
                y,
                z,
                this.mvmatrix, 0,
                this.projmatrix, 0,
                this.viewport, 0,
                out, 0
        );
        return new Vector3f(out[0], out[1], out[2]);
    }

    /**
     * GLU tessellation callback used by polygon fills.  The callback emits GL
     * primitives directly, so it is renderer-owned state/behaviour.
     */
    public static class TessCallback extends com.jogamp.opengl.glu.GLUtessellatorCallbackAdapter {
        GL2 gl;
        GLU glu;

        public TessCallback(GL2 gl, GLU glu) {
            this.gl = gl;
            this.glu = glu;
        }

        public void begin(int type) {
            gl.glBegin(type);
        }

        public void end() {
            gl.glEnd();
        }

        public void vertex(Object data) {
            if (data instanceof double[]) {
                double[] d = (double[]) data;
                if (d.length == 6) {
                    gl.glColor3dv(d, 3);
                }
                gl.glVertex3dv(d, 0);
            }
        }

        public void error(int errnum) {
            String estring = glu.gluErrorString(errnum);
            System.out.println("Tessellation Error: " + estring);
            throw new RuntimeException();
        }

        public void combine(double[] coords, Object[] data,
                            float[] weight, Object[] outData) {
            double[] vertex = new double[6];
            vertex[0] = coords[0];
            vertex[1] = coords[1];
            vertex[2] = coords[2];
            for (int i = 3; i < 6; i++) {
                vertex[i] = weight[0] * ((double[]) data[0])[i]
                        + weight[1] * ((double[]) data[1])[i]
                        + weight[2] * ((double[]) data[2])[i]
                        + weight[3] * ((double[]) data[3])[i];
            }
            outData[0] = vertex;
        }
    }

    public void drawOverlay(Graphics2D g2, Rectangle2D area) {
        if (this.plot.getScaleBar() != null) {
            float x = (float) (area.getWidth() * this.plot.getScaleBar().getX());
            float y = (float) (area.getHeight() * (1 - this.plot.getScaleBar().getY()));
            this.plot.getScaleBar().draw(g2, x, y);
        }
        if (this.plot.getNorthArrow() != null) {
            float x = (float) (area.getWidth() * this.plot.getNorthArrow().getX());
            float y = (float) (area.getHeight() * (1 - this.plot.getNorthArrow().getY()));
            this.plot.getNorthArrow().draw(g2, x, y);
        }
        this.drawStationModels(g2);
        this.drawWindArrowKey(g2, area);
    }

    /**
     * Draw the quiver key (ChartWindArrow) on the AWT overlay of the GL frame.
     * The 2-D chart draws it in the plot, the GL chart uses the same Java2D
     * drawing on top of the GL frame (like the scale bar and north arrow).
     *
     * @param g2 Graphics2D
     * @param area Figure drawing area
     */
    private void drawWindArrowKey(Graphics2D g2, Rectangle2D area) {
        if (this.plot.getWindArrow() == null || this.plot.getPositionArea() == null) {
            return;
        }
        float x = 0, y = 0;
        float scale = this.plot.surfaceScale > 0 ? this.plot.surfaceScale : 1.0f;
        CoordinateType ct = this.plot.getWindArrow().getCoordinate();
        if (ct == CoordinateType.FIGURE) {
            //Figure.draw translates the Graphics2D to the area origin
            x = (float) (area.getWidth() * this.plot.getWindArrow().getX());
            y = (float) (area.getHeight() * (1 - this.plot.getWindArrow().getY()));
        } else if (ct == CoordinateType.DATA) {
            Point2D sc = this.dataToScreen(this.plot.getWindArrow().getX(), this.plot.getWindArrow().getY(), 0.0);
            x = (float) (sc.getX() / scale);
            y = (float) ((this.plot.canvasHeight - sc.getY()) / scale);
        } else {
            x = (float) ((this.plot.getPositionArea().getX() + this.plot.getPositionArea().getWidth()
                    * this.plot.getWindArrow().getX()) / scale);
            y = (float) ((this.plot.getPositionArea().getY() + this.plot.getPositionArea().getHeight()
                    * (1 - this.plot.getWindArrow().getY())) / scale);
        }
        this.plot.getWindArrow().draw(g2, x, y);
    }

    /**
     * Draw the station model graphics on the AWT overlay of the GL frame. The
     * jogl renderer has no station model primitive, so the station models are
     * drawn with the Java2D station model drawing of the 2D map plot.
     *
     * @param g2 Graphics2D
     */
    private void drawStationModels(Graphics2D g2) {
        if (this.plot.graphics == null || this.plot.graphics.getNumGraphics() == 0
                || this.plot.getPositionArea() == null || this.plot.canvasHeight <= 0
                || this.viewport == null || this.viewport[2] <= 0) {
            return;
        }
        float scale = this.plot.surfaceScale > 0 ? this.plot.surfaceScale : 1.0f;
        java.awt.Shape oldClip = g2.getClip();
        //Keep the axes frame visible: the station models are drawn on top of
        //the GL frame, so clip them slightly inside the frame line
        double inset = 2.0;
        g2.clip(new Rectangle2D.Double((this.plot.getPositionArea().getX() + inset) / scale,
                (this.plot.getPositionArea().getY() + inset) / scale,
                (this.plot.getPositionArea().getWidth() - 2 * inset) / scale,
                (this.plot.getPositionArea().getHeight() - 2 * inset) / scale));
        try {
            for (Graphic graphic : this.plot.graphics.getGraphics()) {
                if (!(graphic instanceof GraphicCollection)) {
                    continue;
                }
                GraphicCollection gc = (GraphicCollection) graphic;
                if (gc.getNumGraphics() == 0 || !gc.isVisible()
                        || !(gc.getGraphicN(0).getGeometry() instanceof StationModel)) {
                    continue;
                }
                LegendScheme ls = gc.getLegendScheme();
                if (ls == null) {
                    continue;
                }
                ColorBreak cb = ls.getLegendBreak(0);
                if (!(cb instanceof PointBreak)) {
                    continue;
                }
                PointBreak pb = (PointBreak) cb;
                if (!pb.isDrawShape()) {
                    continue;
                }
                java.util.List<Extent> extentList = new java.util.ArrayList<>();
                Extent maxExtent = new Extent();
                boolean avoidColl = gc.isAvoidCollision();
                float aSize = pb.getSize();
                for (Graphic child : gc.getGraphics()) {
                    Geometry geom = child.getGeometry();
                    if (!(geom instanceof StationModel)) {
                        continue;
                    }
                    StationModel sm = (StationModel) geom;
                    Coordinate p = sm.getCoordinate();
                    if (this.plot.drawExtent != null && (p.x < this.plot.drawExtent.minX
                            || p.x > this.plot.drawExtent.maxX || p.y < this.plot.drawExtent.minY
                            || p.y > this.plot.drawExtent.maxY)) {
                        continue;
                    }
                    //Data -> canvas window coordinates (the data camera matrices
                    //of the last GL frame) -> AWT component coordinates (top-down)
                    Point2D sc = this.dataToScreen(p.x, p.y, 0.0);
                    PointF pf = new PointF();
                    pf.X = (float) (sc.getX() / scale);
                    pf.Y = (float) ((this.plot.canvasHeight - sc.getY()) / scale);
                    if (avoidColl) {
                        Extent aExtent = new Extent();
                        aExtent.minX = pf.X - aSize;
                        aExtent.maxX = pf.X + aSize;
                        aExtent.minY = pf.Y - aSize;
                        aExtent.maxY = pf.Y + aSize;
                        boolean isDraw = true;
                        if (extentList.isEmpty()) {
                            maxExtent = (Extent) aExtent.clone();
                            extentList.add(aExtent);
                        } else if (!GeometryUtil.isExtentCross(aExtent, maxExtent)) {
                            extentList.add(aExtent);
                            maxExtent = GeometryUtil.getLagerExtent(maxExtent, aExtent);
                        } else {
                            for (Extent extent : extentList) {
                                if (GeometryUtil.isExtentCross(aExtent, extent)) {
                                    isDraw = false;
                                    break;
                                }
                            }
                            if (isDraw) {
                                extentList.add(aExtent);
                                maxExtent = GeometryUtil.getLagerExtent(maxExtent, aExtent);
                            }
                        }
                        if (!isDraw) {
                            continue;
                        }
                    }
                    Draw.drawStationModel(pb.getColor(), pb.getOutlineColor(), pf, sm, g2,
                            pb.getSize(), pb.getSize() / 8 * 3);
                }
            }
        } finally {
            g2.setClip(oldClip);
        }
    }

    /**
     * Update the automatic HiDPI scale from the JOGL surface size or the
     * surface scale reported by JOGL.
     *
     * @param drawable GL drawable
     */
    protected void updateSurfaceScale(GLAutoDrawable drawable) {
        if (drawable == null) {
            return;
        }
        float scale = -1.0f;
        // The surface size in physical pixels versus the AWT component size in
        // logical pixels is the most reliable HiDPI scale.
        if (drawable instanceof Component) {
            Component component = (Component) drawable;
            int componentWidth = component.getWidth();
            int surfaceWidth = drawable.getSurfaceWidth();
            if (componentWidth > 0 && surfaceWidth > 0) {
                scale = (float) surfaceWidth / componentWidth;
            }
        }
        if (scale <= 0 && drawable instanceof ScalableSurface) {
            float[] scales = ((ScalableSurface) drawable).getCurrentSurfaceScale(new float[2]);
            if (scales != null && scales.length > 0 && scales[0] > 0) {
                scale = scales[0];
            }
        }
        if (scale <= 0 || Float.isNaN(scale)) {
            scale = 1.0f;
        }
        if (Float.compare(scale, this.plot.surfaceScale) != 0) {
            this.plot.surfaceScale = scale;
            this.recalcDpiScale();
        }
    }

    /**
     * Recalculate the effective DPI scale and update all graphic renderers.
     */
    void recalcDpiScale() {
        this.plot.dpiScale = this.plot.manualDpiScale * this.plot.surfaceScale;
        for (JOGLGraphicRender render : this.renderMap.values()) {
            render.setDpiScale(this.plot.dpiScale);
        }
    }

    /**
     * Get a MapPlot view of this GL axes for the 2-D map annotations (scale bar
     * and north arrow): the 2-D helper classes read the x scale and the extent
     * from a map plot.
     *
     * @return MapPlot view
     */
    public MapPlot getOverlayMapPlot() {
        if (this.overlayMapPlot == null) {
            this.overlayMapPlot = new MapPlot(this.plot.getProjInfo()) {
                @Override
                public double getXScale() {
                    if (AxesRenderer.this.plot.getPositionArea() != null
                            && AxesRenderer.this.plot.drawExtent != null) {
                        double s = AxesRenderer.this.plot.surfaceScale > 0
                                ? AxesRenderer.this.plot.surfaceScale : 1.0;
                        double width = AxesRenderer.this.plot.getPositionArea().getWidth() / s;
                        double dx = Math.abs(AxesRenderer.this.plot.drawExtent.maxX
                                - AxesRenderer.this.plot.drawExtent.minX);
                        if (width > 0 && dx > 0) {
                            return width / dx;
                        }
                    }
                    return super.getXScale();
                }

                @Override
                public Extent getDrawExtent() {
                    return AxesRenderer.this.plot.drawExtent;
                }
            };
        }
        return this.overlayMapPlot;
    }

    /**
     * Check whether an extent intersects the draw extent. Inverted axes
     * (min/max swapped) are supported.
     *
     * @param extent Extent to test
     * @return Intersects or not
     */
    protected boolean intersectsDrawExtent(Extent extent) {
        if (extent == null) {
            return false;
        }
        double minX = Math.min(this.plot.drawExtent.minX, this.plot.drawExtent.maxX);
        double maxX = Math.max(this.plot.drawExtent.minX, this.plot.drawExtent.maxX);
        double minY = Math.min(this.plot.drawExtent.minY, this.plot.drawExtent.maxY);
        double maxY = Math.max(this.plot.drawExtent.minY, this.plot.drawExtent.maxY);
        double minZ = Math.min(this.plot.drawExtent.minZ, this.plot.drawExtent.maxZ);
        double maxZ = Math.max(this.plot.drawExtent.minZ, this.plot.drawExtent.maxZ);
        if (!Double.isNaN(extent.minZ) && !Double.isNaN(extent.maxZ)
                && (extent.maxZ < minZ || extent.minZ > maxZ)) {
            return false;
        }
        return extent.maxX >= minX && extent.minX <= maxX
                && extent.maxY >= minY && extent.minY <= maxY;
    }

    protected Matrix4f toMatrix(float[] data) {
        Matrix4f matrix4f = new Matrix4f();
        matrix4f.set(data);
        return matrix4f;
    }

    protected Vector2f toScreen(float vx, float vy, float vz) {
        //Get screen coordinates
        float coord[] = new float[4];// x, y;// returned xy 2d coords
        this.glu.gluProject(vx, vy, vz, this.mvmatrix, 0, this.projmatrix, 0, this.viewport, 0, coord, 0);
        if (this.viewport[0] != 0)
            coord[0] -= this.viewport[0];
        if (this.viewport[1] != 0)
            coord[1] -= this.viewport[1];

        return new Vector2f(coord[0], coord[1]);
    }

    /**
     * Transform a data coordinate to a pixel coordinate of the canvas.
     * <p>
     * The camera matrices of the last rendered frame are used, so the axes has
     * to be drawn at least once (a GUI repaint or an off-screen display) before
     * this method is called. The returned point is measured in canvas pixels
     * from the bottom left corner, which is the pixel origin used by the axes
     * position when its units are {@code pixels}.
     * </p>
     *
     * @param x Data x coordinate
     * @param y Data y coordinate
     * @param z Data z coordinate
     * @return Pixel coordinate of the canvas
     */
    public Point2D dataToScreen(double x, double y, double z) {
        if (!this.matricesValid) {
            throw new IllegalStateException("The axes has not been drawn yet, "
                    + "call draw() before transforming data coordinates to pixels.");
        }
        float[] coord = new float[4];
        this.glu.gluProject((float) x, (float) y, (float) z, this.dataMvmatrix, 0,
                this.dataProjmatrix, 0, this.viewport, 0, coord, 0);

        return new Point2D.Double(coord[0], coord[1]);
    }

    /**
     * Transform a data coordinate to a pixel coordinate of the canvas.
     *
     * @param x Data x coordinate
     * @param y Data y coordinate
     * @return Pixel coordinate of the canvas
     */
    public Point2D dataToScreen(double x, double y) {
        return this.dataToScreen(x, y, 0.0);
    }

    /**
     * Transform a canvas (AWT component) pixel coordinate to a data coordinate
     * of the last rendered frame.
     * <p>
     * The input uses the AWT convention: origin at the top-left corner, y down
     * and logical (component) pixels; the HiDPI surface scale is applied
     * internally. The point is unprojected with the data camera matrices of the
     * last frame, so the result follows the current view exactly (equal aspect,
     * inverted axes, in-plane rotation). In a 3-D view the point is taken on the
     * plane halfway through the depth range.
     * </p>
     *
     * @param x X pixel coordinate (component space)
     * @param y Y pixel coordinate (component space)
     * @return Data coordinate, or null if the axes has not been drawn yet
     */
    public Point2D screenToData(double x, double y) {
        if (!this.matricesValid || this.glu == null) {
            return null;
        }
        double scale = this.plot.surfaceScale > 0 ? this.plot.surfaceScale : 1.0;
        float px = (float) (x * scale);
        float py = (float) (this.plot.canvasHeight - y * scale);
        float[] out = new float[4];
        this.glu.gluUnProject(px, py, 0.5f, this.dataMvmatrix, 0,
                this.dataProjmatrix, 0, this.viewport, 0, out, 0);
        return new Point2D.Double(out[0], out[1]);
    }

    /**
     * Convert a screen pixel length to plot units along the x direction at a
     * given location, so the drawn length stays constant on screen while the
     * 3-D view rotates.
     *
     * @param wx X coordinate
     * @param wy Y coordinate
     * @param pixelLength Length in screen pixels
     * @return Length in plot coordinates
     */
    float screenSizedLength(float wx, float wy, float pixelLength) {
        Vector2f p0 = this.toScreen(wx, wy, 0.0f);
        Vector2f p1 = this.toScreen(wx + 1.0f, wy, 0.0f);
        float perUnit = Math.abs(p1.x - p0.x);
        if (perUnit < 1.0e-5f) {
            return pixelLength;
        }
        return pixelLength / perUnit;
    }

    protected float toScreenLength(float x1, float y1, float z1, float x2, float y2, float z2) {
        Vector2f coord = toScreen(x1, y1, z1);
        float sx1 = coord.x;
        float sy1 = coord.y;
        coord = toScreen(x2, y2, z2);
        float sx2 = coord.x;
        float sy2 = coord.y;

        return (float) Math.sqrt(Math.pow(sx2 - sx1, 2) + Math.pow(sy2 - sy1, 2));
    }

    protected float toScreenAngle(float x1, float y1, float z1, float x2, float y2, float z2) {
        Vector2f coord = toScreen(x1, y1, z1);
        float sx1 = coord.x;
        float sy1 = coord.y;
        coord = toScreen(x2, y2, z2);
        float sx2 = coord.x;
        float sy2 = coord.y;

        return (float) MeteoMath.uv2ds(sx2 - sx1, sy2 - sy1)[0];
    }

    /**
     * Get world coordinates from screen pixel coordinates.
     *
     * @param x X coordinate relative to the viewport origin
     * @param y Y coordinate relative to the viewport origin (bottom-up)
     * @return World coordinates of the plot
     */
    protected Vector2f fromScreen(float x, float y) {
        if (this.glu == null) {
            return new Vector2f(x, y);
        }
        float[] out = new float[4];
        this.glu.gluUnProject(x + this.viewport[0], y + this.viewport[1], 0.5f,
                this.mvmatrix, 0, this.projmatrix, 0, this.viewport, 0, out, 0);
        return new Vector2f(out[0], out[1]);
    }

    /**
     * Get world coordinates from screen pixel coordinates at a given world Z.
     * <p>
     * The 2-D overlays (legends) are drawn with {@code glVertex2f}, i.e. at
     * z = 0.  Unprojecting at a fixed normalized depth only gives that plane
     * for parallel projections; with a perspective camera it lands on a
     * different, nearer plane and the result is distorted.  Intersect the
     * screen ray with the requested world-Z plane instead, so screen-space
     * rectangles converted to world coordinates map back to the same pixels
     * in both orthographic and perspective views.
     * </p>
     *
     * @param x screen X coordinate relative to the viewport origin
     * @param y screen Y coordinate relative to the viewport origin (bottom-up)
     * @param worldZ world Z coordinate of the plane
     * @return World coordinates on the plane
     */
    protected Vector2f fromScreenAtZ(float x, float y, float worldZ) {
        if (this.glu == null) {
            return new Vector2f(x, y);
        }
        float wx = x + this.viewport[0];
        float wy = y + this.viewport[1];
        float[] near = new float[4];
        float[] far = new float[4];
        this.glu.gluUnProject(wx, wy, -1.0f,
                this.mvmatrix, 0, this.projmatrix, 0, this.viewport, 0, near, 0);
        this.glu.gluUnProject(wx, wy, 1.0f,
                this.mvmatrix, 0, this.projmatrix, 0, this.viewport, 0, far, 0);
        float dz = far[2] - near[2];
        if (Math.abs(dz) > 1.0e-12f) {
            float t = (worldZ - near[2]) / dz;
            return new Vector2f(near[0] + t * (far[0] - near[0]),
                    near[1] + t * (far[1] - near[1]));
        }
        return this.fromScreen(x, y);
    }

    /**
     * Get the colorbar rectangle in screen pixels. The rectangle is placed to
     * the right of the axes position area, i.e. in the room that
     * {@link #getTightInset(java.awt.Graphics2D, java.awt.geom.Rectangle2D)}
     * reserves for it.
     *
     * @param legend Colorbar
     * @return Rectangle in viewport pixel coordinates (bottom-up)
     */
    protected Rectangle2D getColorbarPixelArea(ChartColorBar legend) {
        Rectangle2D parea = this.plot.getPositionArea();
        float shrink = legend.getShrink();
        if (legend.getPlotOrientation() == PlotOrientation.HORIZONTAL) {
            float wPix = (float) (parea.getWidth() * shrink);
            float hPix = wPix / legend.getAspect();
            float left = (float) (parea.getX() + (parea.getWidth() - wPix) / 2.0)
                    + legend.getXShift() * this.plot.dpiScale;
            // Place the bar below the x tick labels / axis label, not on them
            float below = 0;
            try {
                java.awt.image.BufferedImage probe = new java.awt.image.BufferedImage(1, 1,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D pg = probe.createGraphics();
                if (this.plot.xAxis.isDrawTickLabel()) {
                    float th = 0;
                    for (ChartText tl : this.plot.xAxis.getTickLabels()) {
                        th = Math.max(th, tl.getTrueDimension(pg).height);
                    }
                    //Tick length + tick label + padding
                    below += th * this.plot.dpiScale + 5.0f * this.plot.dpiScale
                            + 10.0f * this.plot.dpiScale;
                }
                if (this.hasAxisLabel(this.plot.xAxis)) {
                    below += this.plot.xAxis.getLabel().getTrueDimension(pg).height
                            * this.plot.dpiScale + 8.0f * this.plot.dpiScale;
                }
                pg.dispose();
            } catch (Exception ex) {
                below = 25.0f * this.plot.dpiScale;
            }
            // Anchor the horizontal colorbar to the canvas bottom so 2-D and
            // 3-D views place it at exactly the same screen position.
            float tickH2 = 0;
            try {
                java.awt.image.BufferedImage probe2 = new java.awt.image.BufferedImage(1, 1,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D pg2 = probe2.createGraphics();
                for (ChartText tl : legend.getTickLabels()) {
                    //The rectangle is in device pixels, text is measured with
                    //the base font - scale it like the GL renderer does.
                    tickH2 = Math.max(tickH2, tl.getTrueDimension(pg2).height * this.plot.dpiScale);
                }
                pg2.dispose();
            } catch (Exception ex) {
                tickH2 = 14.0f * this.plot.dpiScale;
            }
            float labelH2 = 0;
            if (legend.getLabel() != null) {
                java.awt.image.BufferedImage probe3 = new java.awt.image.BufferedImage(1, 1,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D pg3 = probe3.createGraphics();
                labelH2 = legend.getLabel().getTrueDimension(pg3).height * this.plot.dpiScale;
                pg3.dispose();
            }
            float tailH = tickH2 + labelH2 + 32.0f * this.plot.dpiScale;
            float topAwt = this.plot.canvasHeight - hPix - tailH
                    + legend.getYShift() * this.plot.dpiScale;
            if (this.plot.is2D()) {
                //The bar must start below the x tick labels (and the x axis
                //label), otherwise it overlaps them
                float minTop = (float) (parea.getY() + parea.getHeight())
                        + below + 4.0f * this.plot.dpiScale
                        + legend.getYShift() * this.plot.dpiScale;
                if (topAwt < minTop) {
                    topAwt = minTop;
                }
            }
            return this.toPixelRect(left, topAwt, wPix, hPix);
        }
        float hPix = (float) (parea.getHeight() * shrink);
        float wPix = hPix / legend.getAspect();
        // Anchor the vertical bar to the canvas right edge so the 2-D and 3-D
        // views agree (the 3-D plot area fills the whole canvas).
        float tickW;
        try {
            java.awt.image.BufferedImage probeV = new java.awt.image.BufferedImage(1, 1,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D pgV = probeV.createGraphics();
            tickW = this.getColorbarTickLabelWidth(legend, pgV);
            pgV.dispose();
        } catch (Exception ex) {
            tickW = 20.0f * this.plot.dpiScale;
        }
        float labelW = 0;
        if (legend.getLabel() != null) {
            java.awt.image.BufferedImage probeL = new java.awt.image.BufferedImage(1, 1,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D pgL = probeL.createGraphics();
            Dimension ld = this.getColorbarLabelDeviceSize(legend, pgL);
            pgL.dispose();
            String labelLoc = legend.getLabelLocation();
            if ("top".equals(labelLoc) || "bottom".equals(labelLoc)) {
                //Horizontal label left aligned at the bar: keep the glyphs
                //inside the canvas with a small trailing gap only
                labelW = Math.max(0, ld.width - wPix);
            } else {
                labelW = ld.height;
            }
        }
        float rightEdge = (float) (this.plot.renderArea.getX() + this.plot.renderArea.getWidth());
        String labelLocV = legend.getLabel() != null ? legend.getLabelLocation() : "";
        boolean horizontalLabel = "top".equals(labelLocV) || "bottom".equals(labelLocV);
        float left;
        if (horizontalLabel) {
            //The label is drawn left aligned at the bar, so the bar is placed
            //so that the label block ends with a small margin at the canvas
            int latexInset = Math.max(1, Math.round(5 * this.plot.dpiScale));
            left = rightEdge - (labelW + wPix) - 2 * latexInset
                    - legend.getLabelShift() * this.plot.dpiScale
                    - 4.0f * this.plot.dpiScale + legend.getXShift() * this.plot.dpiScale;
        } else {
            left = rightEdge - wPix - tickW - labelW - 14.0f * this.plot.dpiScale
                    + legend.getXShift() * this.plot.dpiScale;
        }
        if (this.plot.is2D()) {
            //Place the bar a small gap right of the actual plot box: the axes
            //box can be much narrower than the canvas (equal-aspect maps), so
            //anchoring to the canvas edge leaves a large gap.
            float boxRight = (float) (parea.getX() + parea.getWidth());
            float gap = 14.0f * this.plot.dpiScale + legend.getXShift() * this.plot.dpiScale;
            float canvasRight = (float) (this.plot.renderArea.getX() + this.plot.renderArea.getWidth());
            float needed = wPix + tickW + labelW + 10.0f * this.plot.dpiScale;
            left = Math.min(boxRight + gap, canvasRight - needed);
            if (left < boxRight + 2.0f * this.plot.dpiScale) {
                left = boxRight + 2.0f * this.plot.dpiScale;
            }
        }
        float topAwt = (float) (parea.getY() + (parea.getHeight() - hPix) / 2.0);
        return this.toPixelRect(left, topAwt, wPix, hPix);
    }

    /**
     * Convert a rectangle given in AWT canvas pixels to viewport pixels.
     *
     * @param left Left in AWT pixels
     * @param topAwt Top in AWT pixels (y grows down)
     * @param width Width in pixels
     * @param height Height in pixels
     * @return Rectangle in viewport pixel coordinates (bottom-up)
     */
    private Rectangle2D toPixelRect(float left, float topAwt, float width, float height) {
        float leftRel = left - (float) this.plot.renderArea.getX();
        float bottomRel = this.plot.canvasHeight - (topAwt + height) - this.viewport[1];
        return new Rectangle2D.Double(leftRel, bottomRel, width, height);
    }

    /**
     * Get the colorbar rectangle in plot (world) coordinates.
     *
     * @param legend Colorbar
     * @return World rectangle as {xmin, ymin, xmax, ymax}
     */
    protected float[] getColorbarWorldRect(ChartColorBar legend) {
        Rectangle2D rect = this.getColorbarPixelArea(legend);
        Vector2f p0 = this.fromScreenAtZ((float) rect.getX(), (float) rect.getY(), 0.0f);
        Vector2f p1 = this.fromScreenAtZ((float) (rect.getX() + rect.getWidth()),
                (float) (rect.getY() + rect.getHeight()), 0.0f);
        return new float[]{p0.x, p0.y, p1.x, p1.y};
    }

    /**
     * Get the colorbar rectangle in plot (world) coordinates, falling back to
     * the legacy fixed position for horizontal colorbars.
     *
     * @param legend Colorbar
     * @return World rectangle as {xmin, ymin, xmax, ymax}
     */
    protected float[] getColorbarLayoutRect(ChartColorBar legend) {
        if (this.plot.getPositionArea() != null && this.plot.renderArea != null
                && this.plot.canvasHeight > 0) {
            return this.getColorbarWorldRect(legend);
        }
        float x = 1.35f + legend.getXShift() * this.plot.lenScale;
        float y = -1.0f;
        float lHeight = 2.0f;
        float lWidth = lHeight / legend.getAspect();
        return new float[]{x, y, x + lWidth, y + lHeight};
    }

    protected int getLabelGap(Font font, java.util.List<ChartText> labels, double len) {
        return getLabelGap(font, labels, len, false);
    }

    protected int getLabelGap(Font font, java.util.List<ChartText> labels,
            double len, boolean horizontal) {
        TextRenderer textRenderer = new TextRenderer(getDpiFont(font));
        int n = labels.size();
        int nn;
        Rectangle2D rect = textRenderer.getBounds("Text".subSequence(0, 4));
        double unit = horizontal ? rect.getWidth() : rect.getHeight();
        for (ChartText label : labels) {
            Rectangle2D lr = textRenderer.getBounds(label.getText());
            unit = Math.max(unit, horizontal ? lr.getWidth() : lr.getHeight());
        }
        nn = (int) (len / unit);
        if (nn == 0) {
            nn = 1;
        }
        return n / nn + 1;
    }

    protected int getLegendTickGap(ChartColorBar legend, double len) {
        if (legend.getTickLabelAngle() != 0) {
            return 1;
        }

        Font font = getDpiFont(legend.getTickLabelFont());
        TextRenderer textRenderer = new TextRenderer(font);
        int n = legend.getLegendScheme().getBreakNum();
        int nn;
        Rectangle2D rect = textRenderer.getBounds("Text".subSequence(0, 4));
        nn = (int) (len / rect.getHeight());
        if (nn == 0) {
            nn = 1;
        }
        return n / nn + 1;
    }

    /**
     * Scale a font for the current DPI scale.
     *
     * @param font Font
     * @return Scaled font
     */
    Font getDpiFont(Font font) {
        if (font == null) {
            return null;
        }
        if (Math.abs(this.plot.dpiScale - 1.0f) < 1.0e-4f) {
            return font;
        }
        return font.deriveFont(font.getSize2D() * this.plot.dpiScale);
    }

    /**
     * Get the dimension of a LaTeX formula.
     *
     * @param str LaTeX string
     * @param font Font
     * @return Dimension
     */
    Dimension getLaTexDimension(String str, Font font) {
        TeXFormula formula = new TeXFormula(str);
        Font dpiFont = getDpiFont(font);
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, dpiFont.getSize2D());
        int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
        icon.setInsets(new Insets(inset, inset, inset, inset));
        return new Dimension(icon.getIconWidth(), icon.getIconHeight());
    }

    /**
     * Get the drawn content rectangle of a text in the rotated screen frame,
     * relative to the text anchor. The measurement mirrors the drawing code:
     * LaTeX text is its true formula size inside the icon padding, mixed
     * strings the segment widths and multi-line strings the line heights.
     */
    Rectangle2D getTextContentRect(String str, Font font, XAlign xa, YAlign ya,
            float lineSpace) {
        if (Draw.getStringType(str) == StringType.LATEX) {
            TeXFormula formula = new TeXFormula(str);
            Font dpiFont = getDpiFont(font);
            TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, dpiFont.getSize2D());
            int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
            icon.setInsets(new Insets(inset, inset, inset, inset));
            float iw = icon.getIconWidth();
            float ih = icon.getIconHeight();
            //Alignment offsets applied to the icon box by drawLaTex
            float bx = 0.0f;
            float by = 0.0f;
            switch (xa) {
                case CENTER:
                    bx -= iw * 0.5f;
                    break;
                case RIGHT:
                    bx -= iw;
                    break;
                default:
                    break;
            }
            switch (ya) {
                case CENTER:
                    by -= ih * 0.5f;
                    break;
                case TOP:
                    by -= ih;
                    break;
                default:
                    break;
            }
            //Render the formula and use its real ink bounds: the formula box
            //has empty ascender / descender space, so the mathematical size
            //leaves the box off-center.
            BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = image.createGraphics();
            icon.setForeground(Color.BLACK);
            icon.paintIcon(null, g2, 0, 0);
            g2.dispose();
            if (ya == YAlign.CENTER) {
                float inkCenter = this.plot.getRenderer().getLatexInkCenterRow(image);
                if (inkCenter > 0) {
                    by -= inkCenter - ih * 0.5f;
                }
            }
            int rMin = image.getHeight();
            int rMax = -1;
            int cMin = image.getWidth();
            int cMax = -1;
            for (int r = 0; r < image.getHeight(); r++) {
                for (int c = 0; c < image.getWidth(); c++) {
                    if ((image.getRGB(c, r) & 0xFF000000) != 0) {
                        if (r < rMin) {
                            rMin = r;
                        }
                        if (r > rMax) {
                            rMax = r;
                        }
                        if (c < cMin) {
                            cMin = c;
                        }
                        if (c > cMax) {
                            cMax = c;
                        }
                    }
                }
            }
            if (rMax >= 0) {
                float x0 = bx + cMin;
                float x1 = bx + cMax + 1;
                float y0 = by + ih - rMax - 1;
                float y1 = by + ih - rMin;
                return new Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0);
            }
            return new Rectangle2D.Double(bx + inset, by + inset,
                    (float) icon.getTrueIconWidth(), (float) icon.getTrueIconHeight());
        }
        Dimension dim = this.plot.getRenderer().measureTextBlock(str, font, lineSpace);
        float w = (float) dim.getWidth();
        float h = (float) dim.getHeight();
        float bx = 0.0f;
        float by = 0.0f;
        switch (xa) {
            case CENTER:
                bx -= w * 0.5f;
                break;
            case RIGHT:
                bx -= w;
                break;
            default:
                break;
        }
        switch (ya) {
            case CENTER:
                by -= h * 0.5f;
                break;
            case TOP:
                by -= h;
                break;
            default:
                break;
        }
        return new Rectangle2D.Double(bx, by, w, h);
    }

    public float getTitleTopSpace(Graphics2D g) {
        float dpi = this.plot.dpiScale;
        float gap = 10.0f * dpi;
        gap += this.getExtraTitleTopSpace();
        float side = 0;
        if (this.plot.leftTitle != null) {
            side = Math.max(side, (float) this.plot.leftTitle.getTrueDimension(g).height * dpi);
        }
        if (this.plot.rightTitle != null) {
            side = Math.max(side, (float) this.plot.rightTitle.getTrueDimension(g).height * dpi);
        }
        float h = side;
        if (this.plot.title != null) {
            if (side > 0) {
                h += 4.0f * dpi;
            }
            h += (float) this.plot.title.getTrueDimension(g).height * dpi;
        }
        //A little extra room for the LaTeX icon insets / text rounding
        return gap + h + 16.0f * dpi;
    }

    /**
     * Get the tick gap of a horizontal legend.
     *
     * @param legend Legend
     * @param len Legend length in pixels
     * @param n Break number
     * @return Tick gap
     */
    protected int getLegendTickGapH(ChartColorBar legend, double len, int n) {
        TextRenderer textRenderer = new TextRenderer(getDpiFont(legend.getTickLabelFont()));
        float unit = (float) textRenderer.getBounds("Text".subSequence(0, 4)).getWidth();
        for (ChartText label : legend.getTickLabels()) {
            unit = Math.max(unit, (float) textRenderer.getBounds(label.getText()).getWidth());
        }
        //Keep at least a small gap between adjacent labels: the distance
        //between two labels is gap * (len / n)
        float spacing = (float) (len / Math.max(1, n));
        float need = unit + 4.0f * this.plot.dpiScale;
        int gap = (int) Math.ceil(need / Math.max(1.0f, spacing));
        return Math.max(1, gap);
    }

    /**
     * Get the minor tick values of an axis.
     *
     * @param axis Axis
     * @return Minor tick values in data coordinates
     */
    protected java.util.List<Double> getMinorTickValues(Axis axis) {
        java.util.List<Double> values = new java.util.ArrayList<>();
        double[] tvs = axis.getTickValues();
        if (tvs == null || tvs.length < 2) {
            return values;
        }
        double min = axis.getMinValue();
        double max = axis.getMaxValue();
        if (axis instanceof LogAxis) {
            int e0 = (int) Math.floor(Math.log10(min));
            int e1 = (int) Math.ceil(Math.log10(max));
            for (int e = e0; e <= e1; e++) {
                double base = Math.pow(10, e);
                for (int m = 2; m <= 9; m++) {
                    double v = m * base;
                    if (v > min && v < max) {
                        values.add(v);
                    }
                }
            }
        } else {
            int n = Math.max(1, axis.getMinorTickNum());
            for (int i = 0; i < tvs.length - 1; i++) {
                for (int k = 1; k < n; k++) {
                    values.add(tvs[i] + (tvs[i + 1] - tvs[i]) * k / n);
                }
            }
        }
        return values;
    }

    /**
     * Check whether an axis has a non-empty label.
     *
     * @param axis Axis
     * @return True if the axis draws a non-empty label
     */
    boolean hasAxisLabel(Axis axis) {
        if (!axis.isDrawLabel() || axis.getLabel() == null
                || axis.getLabel().getTexts() == null) {
            return false;
        }
        for (String line : axis.getLabel().getTexts()) {
            if (line != null && !line.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Measure a colorbar label in device (canvas) pixels. LaTeX labels are
     * measured with the TeX renderer so the reserved space matches the width
     * that is actually drawn.
     *
     * @param legend Colorbar
     * @param g Graphics context for plain text measurement
     * @return Label size in device pixels
     */
    private Dimension getColorbarLabelDeviceSize(ChartColorBar legend, Graphics2D g) {
        ChartText label = legend.getLabel();
        if (label == null) {
            return new Dimension(0, 0);
        }
        String str = label.getText();
        if (str != null && Draw.getStringType(str) == StringType.LATEX) {
            Dimension d = this.getLaTexDimension(str, label.getFont());
            //getLaTexDimension adds a padding inset on both sides; the drawn
            //glyphs are smaller, so remove it for the layout measurement
            int inset = Math.max(1, Math.round(5 * this.plot.dpiScale));
            return new Dimension(Math.max(1, d.width - 2 * inset),
                    Math.max(1, d.height - 2 * inset));
        }
        Dimension dim = label.getTrueDimension(g);
        return new Dimension((int) Math.ceil(dim.width * this.plot.dpiScale),
                (int) Math.ceil(dim.height * this.plot.dpiScale));
    }

    /**
     * Width (device pixels) of the widest colorbar tick label. The drawn tick
     * labels are the block boundaries (the end value of every break except the
     * last over-range interval); measuring them instead of a fixed "000"
     * template keeps 4 digit labels like 1000 inside the reserved space.
     *
     * @param legend Colorbar
     * @param g Graphics context for text measurement
     * @return Widest tick label width in device pixels
     */
    private float getColorbarTickLabelWidth(ChartColorBar legend, Graphics2D g) {
        Font font = legend.getTickLabelFont();
        if (font == null) {
            font = this.plot.xAxis.getTickLabelFont();
        }
        FontMetrics fm = g.getFontMetrics(font);
        float width = fm.stringWidth("000") * this.plot.dpiScale;
        for (ChartText tl : legend.getTickLabels()) {
            width = Math.max(width, (float) tl.getTrueDimension(g).width * this.plot.dpiScale);
        }
        LegendScheme ls = legend.getLegendScheme();
        //In auto-tick mode drawLegend()/drawLegendHorizontal() derive the
        //captions from the legend breaks. getTickLabels() may still contain
        //coarse labels generated by setLegendScheme() from Normalize, which
        //are not the labels actually drawn. Measuring only those stale labels
        //under-reserves the right margin (e.g. '-0.5' is narrower than the
        //drawn '-0.87') and clips the ends of the tick labels at the canvas
        //edge. Measure the captions that the auto-tick path will draw too.
        if (ls != null && (legend.isAutoTick() || legend.getTickLabels().isEmpty())) {
            if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                int n = Math.max(1, ls.getBreakNum() - 1);
                for (int i = 0; i < n; i++) {
                    ColorBreak cb = ls.getLegendBreak(i);
                    String caption = DataConvert.removeTailingZeros(cb.getEndValue().toString());
                    if (caption == null || caption.isEmpty()) {
                        continue;
                    }
                    width = Math.max(width, fm.stringWidth(caption) * this.plot.dpiScale);
                }
            } else if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
                for (int i = 0; i < ls.getBreakNum(); i++) {
                    String caption = ls.getLegendBreak(i).getCaption();
                    if (caption == null || caption.isEmpty()) {
                        continue;
                    }
                    width = Math.max(width, fm.stringWidth(caption) * this.plot.dpiScale);
                }
            }
        }
        return width;
    }

    public Margin getTightInset(Graphics2D g, Rectangle2D positionArea) {
        int left = 2, bottom = 2, right = 2, top = 5;
        int space = 2;
        // All text sizes below are measured with the base (unscaled) fonts;
        // the GL renderer draws them at dpiScale, so the margins have to grow
        // accordingly - otherwise labels/titles overflow the canvas on HiDPI.
        final float dpi = this.plot.dpiScale;

        // Tick labels and axis titles are outside the plot box.  Include them
        // when OuterPosition is used, so the MATLAB-style outer rectangle
        // contains all decorations.
        this.plot.xAxis.updateTickLabels();
        this.plot.yAxis.updateTickLabels();
        if (!this.plot.rightYAxis && this.plot.yAxis.isDrawTickLabel()) {
            float maxWidth = 0;
            java.util.List<ChartText> labels = this.plot.yAxis.getTickLabels();
            for (ChartText label : labels) {
                maxWidth = Math.max(maxWidth, label.getTrueDimension(g).width * dpi);
            }
            left += (int) Math.ceil(maxWidth) + 10 * dpi;
        }
        if (!this.plot.rightYAxis && this.hasAxisLabel(this.plot.yAxis)) {
            left += (int) Math.ceil(this.plot.yAxis.getLabel().getTrueDimension(g).width * dpi)
                    + 5 * dpi
                    + (int) Math.ceil(Math.max(0.0, -this.plot.yAxis.getLabel().getXShift()));
        }
        if (this.plot.rightYAxis) {
            if (this.plot.yAxis.isDrawTickLabel()) {
                float maxWidth = 0;
                for (ChartText label : this.plot.yAxis.getTickLabels()) {
                    maxWidth = Math.max(maxWidth,
                            label.getTrueDimension(g).width * dpi);
                }
                right += (int) Math.ceil(maxWidth) + 10 * dpi;
            }
            if (this.hasAxisLabel(this.plot.yAxis)) {
                right += (int) Math.ceil(
                        this.plot.yAxis.getLabel().getTrueDimension(g).width * dpi)
                        + 5 * dpi
                        + (int) Math.ceil(Math.max(0.0,
                                this.plot.yAxis.getLabel().getXShift()));
            }
            //The right-hand label is centred beyond the tick labels; leave
            //enough room for its glyph height so it is not clipped at the
            //canvas edge.
            right += (int) Math.ceil(20 * dpi);
        }
        if (!this.plot.topXAxis && this.plot.xAxis.isVisible() && this.plot.xAxis.isDrawTickLabel()) {
            float maxHeight = 0;
            java.util.List<ChartText> labels = this.plot.xAxis.getTickLabels();
            for (ChartText label : labels) {
                maxHeight = Math.max(maxHeight, label.getTrueDimension(g).height * dpi);
            }
            bottom += (int) Math.ceil(maxHeight) + 10 * dpi;
        }
        if (!this.plot.topXAxis && this.plot.xAxis.isVisible() && this.hasAxisLabel(this.plot.xAxis)) {
            bottom += (int) Math.ceil(this.plot.xAxis.getLabel().getTrueDimension(g).height * dpi)
                    + 5 * dpi
                    + (int) Math.ceil(Math.max(0.0, -this.plot.xAxis.getLabel().getYShift()));
        }
        // A little extra padding keeps the whole title/label glyphs inside the
        // outer rectangle.
        left += 10 * dpi;
        bottom += 10 * dpi;
        top += 10 * dpi;

        // Left margin follows the labels actually drawn: 2-D uses the y tick
        // labels / y axis label, 3-D uses the projected z tick labels and the
        // z axis label as well.
        int leftFloor = (int) Math.ceil(20 * this.plot.dpiScale);
        if (!this.plot.is2D()) {
            this.plot.zAxis.updateTickLabels();
            float zTickWidth = 0;
            for (ChartText label : this.plot.zAxis.getTickLabels()) {
                zTickWidth = Math.max(zTickWidth, label.getTrueDimension(g).width * dpi);
            }
            float zLabelHeight = 0;
            if (this.hasAxisLabel(this.plot.zAxis)) {
                zLabelHeight = this.plot.zAxis.getLabel().getTrueDimension(g).height * dpi;
            }
            leftFloor = (int) Math.ceil(zTickWidth + zLabelHeight + 22 * this.plot.dpiScale);
        }
        left = Math.max(left, leftFloor);
        right = Math.max(right, (int) Math.ceil(20 * this.plot.dpiScale));
        top = Math.max(top, (int) Math.ceil(35 * this.plot.dpiScale));
        // Bottom margin follows the x axis label: no label (or an empty one)
        // needs only the tick label room, not the extra label band. In 3-D the
        // x/y tick labels are projected below the box.
        int bottomFloor;
        if (this.plot.is2D()) {
            bottomFloor = (int) Math.ceil((this.hasAxisLabel(this.plot.xAxis) ? 65 : 20) * this.plot.dpiScale);
        } else {
            float tickHeight = 0;
            for (ChartText label : this.plot.xAxis.getTickLabels()) {
                tickHeight = Math.max(tickHeight, label.getTrueDimension(g).height * dpi);
            }
            for (ChartText label : this.plot.yAxis.getTickLabels()) {
                tickHeight = Math.max(tickHeight, label.getTrueDimension(g).height * dpi);
            }
            float labelHeight = 0;
            if (this.hasAxisLabel(this.plot.xAxis)) {
                labelHeight = Math.max(labelHeight,
                        this.plot.xAxis.getLabel().getTrueDimension(g).height * dpi);
            }
            if (this.hasAxisLabel(this.plot.yAxis)) {
                //The y label is rotated 90 degrees: its true (rotated)
                //dimension's height is the whole text width. What the bottom
                //margin has to hold is the glyph height (the unrotated
                //dimension); using the rotated height made the reserved bottom
                //band (up to ~70px for a large font) far too tall and squeezed
                //the 3-D plot box towards the top of the canvas.
                labelHeight = Math.max(labelHeight,
                        this.plot.yAxis.getLabel().getDimension(g).height * dpi);
            }
            bottomFloor = (int) Math.ceil(tickHeight + labelHeight + 15 * this.plot.dpiScale);
            //In 3-D the tick labels and axis labels are projected along the
            //box edges (mostly inside the box area): the 2-D style cumulative
            //label bands over-reserve the bottom margin (tick labels + axis
            //label + padding again). Use the floor only.
            bottom = bottomFloor;
        }
        bottom = Math.max(bottom, bottomFloor);

        int sideTitleHeight = 0;
        if (this.plot.leftTitle != null) {
            sideTitleHeight = Math.max(sideTitleHeight,
                    (int) Math.ceil(this.plot.leftTitle.getTrueDimension(g).height * dpi));
        }
        if (this.plot.rightTitle != null) {
            sideTitleHeight = Math.max(sideTitleHeight,
                    (int) Math.ceil(this.plot.rightTitle.getTrueDimension(g).height * dpi));
        }
        if (this.plot.title != null) {
            // Center title sits above the left/right titles: reserve both rows.
            int extra = sideTitleHeight > 0 ? sideTitleHeight + (int) Math.ceil(4 * dpi) : 0;
            top = (int) Math.ceil(8 * dpi) + extra
                    + (int) Math.ceil(this.plot.title.getTrueDimension(g).height * dpi)
                    + (int) Math.ceil(10 * dpi);
        } else if (sideTitleHeight > 0) {
            top = (int) Math.ceil(8 * dpi) + sideTitleHeight + (int) Math.ceil(10 * dpi);
        }

        if (this.plot.topXAxis) {
            //The twin X axis puts its tick labels and axis label above the box.
            float tickHeight = 0;
            if (this.plot.xAxis.isDrawTickLabel()) {
                for (ChartText label : this.plot.xAxis.getTickLabels()) {
                    tickHeight = Math.max(tickHeight,
                            label.getTrueDimension(g).height);
                }
            }
            top += (int) Math.ceil(tickHeight * dpi) + (int) Math.ceil(8 * dpi);
            if (this.hasAxisLabel(this.plot.xAxis)) {
                top += (int) Math.ceil(
                        this.plot.xAxis.getLabel().getTrueDimension(g).height * dpi)
                        + (int) Math.ceil(6 * dpi);
            }
        }

        this.plot.legendInset = new Margin();
        // Every legend contributes to the tight inset: colorbars are drawn
        // outside the plot box, symbol legends are drawn inside it.
        int colorbarLeft = 0, colorbarRight = 0, colorbarBottom = 0;
        for (ChartLegend legend : this.plot.legends) {
            Dimension dim = legend.getLegendDimension(g, new Dimension((int) positionArea.getWidth(),
                    (int) positionArea.getHeight()));
            if (!(legend instanceof ChartColorBar)) {
                continue;
            }
            if (legend.getPlotOrientation() == PlotOrientation.HORIZONTAL) {
                // Match the reserved room to the actual bar + tick labels +
                // colorbar label so the bottom margin is not over-reserved
                float barW = (float) positionArea.getWidth() * legend.getShrink();
                float barH = barW / legend.getAspect();
                float tickH = 0;
                for (ChartText tl : ((ChartColorBar) legend).getTickLabels()) {
                    tickH = Math.max(tickH, (float) Math.max(
                            tl.getTrueDimension(g).width, tl.getTrueDimension(g).height));
                }
                float labelH = legend.getLabel() != null
                        ? legend.getLabel().getTrueDimension(g).height : 0;
                if (tickH <= 0) {
                    //Auto tick labels are generated while drawing, so they may
                    //still be empty when the layout is measured. Reserve room
                    //from the font metrics instead of dropping the label band.
                    tickH = g.getFontMetrics(legend.getTickLabelFont()).getHeight();
                }
                //barH is derived from the position area, which is already in
                //device pixels - do not apply the DPI scale a second time.
                colorbarBottom += (int) Math.ceil(barH) + (int) Math.ceil(tickH * dpi)
                        + (int) Math.ceil(labelH * dpi) + (int) Math.ceil(legend.getYShift() * dpi)
                        + (int) Math.ceil(8 * dpi);
                if (legend.getLabel() != null) {
                    int labelWidth = (int) Math.ceil(
                            legend.getLabel().getTrueDimension(g).width * dpi)
                            + (int) Math.ceil(10 * dpi);
                    String labelLoc = legend.getLabelLocation();
                    //The horizontal bar is centered in the position area, so
                    //only the part of the label that overflows the centering
                    //margin needs extra canvas margin
                    float margin = Math.max(0.0f,
                            ((float) positionArea.getWidth() - barW) / 2.0f);
                    int overflow = (int) Math.max(0, labelWidth - margin);
                    if ("left".equals(labelLoc)) {
                        colorbarLeft += overflow;
                    } else if ("right".equals(labelLoc)) {
                        colorbarRight += overflow;
                    }
                }
            } else {
                // Reserve a layout-stable width: a fixed tick-label template
                // plus the bar itself, so several sub-plots with colorbars get
                // the same right margin (equal plot widths).
                ChartColorBar cbar = (ChartColorBar) legend;
                int tickWidth = (int) Math.ceil(
                        this.getColorbarTickLabelWidth(cbar, g));
                // The bar height is the inner (plot) height, not the outer one
                int innerHeight = (int) Math.max(10,
                        positionArea.getHeight() - top - bottom);
                int barWidthPx = (int) Math.ceil(innerHeight
                        * legend.getShrink() / legend.getAspect());
                int barWidth = barWidthPx + (int) Math.ceil(6 * dpi);
                int rightReserve = barWidth + tickWidth;
                if (legend.getLabel() != null) {
                    Dimension ld = this.getColorbarLabelDeviceSize((ChartColorBar) legend, g);
                    String labelLoc = legend.getLabelLocation();
                    if ("top".equals(labelLoc) || "bottom".equals(labelLoc)) {
                        //Horizontal label left aligned at the bar: the reserved
                        //room is the wider of bar+ticks and the label itself
                        int latexInset = Math.max(1, Math.round(5 * dpi));
                        rightReserve = Math.max(barWidth + tickWidth,
                                ld.width + 2 * latexInset)
                                + (int) Math.ceil(4 * dpi)
                                + (int) Math.ceil(legend.getLabelShift() * dpi)
                                + (int) Math.ceil(6 * dpi);
                        if ("top".equals(labelLoc)) {
                            top += ld.height
                                    + (int) Math.ceil(legend.getLabelShift() * dpi)
                                    + (int) Math.ceil(6 * dpi);
                        } else if (this.plot.is2D()) {
                            //In 3-D the bottom floor (getTightInset) already
                            //covers the labels printed around the projected
                            //box, so adding the colorbar label band again left
                            //a large empty strip at the bottom of the canvas.
                            bottom += ld.height
                                    + (int) Math.ceil(legend.getLabelShift() * dpi)
                                    + (int) Math.ceil(6 * dpi);
                        }
                    } else {
                        //Rotated label on the right side: its height is the
                        //horizontal room it needs
                        rightReserve += ld.height + (int) Math.ceil(3 * dpi);
                    }
                }
                colorbarRight += rightReserve
                        + (int) Math.ceil(legend.getXShift() * dpi) + (int) Math.ceil(6 * dpi);
            }
        }
        left += colorbarLeft;
        right += colorbarRight;
        bottom += colorbarBottom;
        this.plot.legendInset.setLeft(colorbarLeft);
        this.plot.legendInset.setRight(colorbarRight);
        this.plot.legendInset.setBottom(colorbarBottom);
        for (ChartLegend legend : this.plot.legends) {
            if (legend instanceof ChartColorBar) {
                continue;
            }
            Dimension dim = legend.getLegendDimension(g, new Dimension((int) positionArea.getWidth(),
                    (int) positionArea.getHeight()));
            switch (legend.getPosition()) {
                case UPPER_CENTER_OUTSIDE:
                    top += (int) Math.ceil(dim.height * dpi) + (int) Math.ceil(10 * dpi);
                    this.plot.legendInset.setTop(this.plot.legendInset.getTop()
                            + (int) Math.ceil(dim.height * dpi) + (int) Math.ceil(10 * dpi));
                    break;
                case LOWER_CENTER_OUTSIDE:
                    bottom += (int) Math.ceil(dim.height * dpi)
                            + (int) Math.ceil(legend.getYShift() * dpi) + (int) Math.ceil(10 * dpi);
                    this.plot.legendInset.setBottom(this.plot.legendInset.getBottom()
                            + (int) Math.ceil(dim.height * dpi)
                            + (int) Math.ceil(legend.getYShift() * dpi) + (int) Math.ceil(10 * dpi));
                    break;
                case LEFT_OUTSIDE:
                    left += (int) Math.ceil(dim.width * dpi) + (int) Math.ceil(10 * dpi);
                    this.plot.legendInset.setLeft(this.plot.legendInset.getLeft()
                            + (int) Math.ceil(dim.width * dpi) + (int) Math.ceil(10 * dpi));
                    break;
                case RIGHT_OUTSIDE:
                    right += (int) Math.ceil(dim.width * dpi)
                            + (int) Math.ceil(legend.getXShift() * dpi) + (int) Math.ceil(10 * dpi);
                    this.plot.legendInset.setRight(this.plot.legendInset.getRight()
                            + (int) Math.ceil(dim.width * dpi)
                            + (int) Math.ceil(legend.getXShift() * dpi) + (int) Math.ceil(10 * dpi));
                    break;
                default:
                    break;
            }
        }

        return new Margin(left, right, top, bottom);
    }
}
