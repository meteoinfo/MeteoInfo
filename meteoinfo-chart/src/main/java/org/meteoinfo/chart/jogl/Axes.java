package org.meteoinfo.chart.jogl;

import com.jogamp.opengl.*;
import org.joml.*;
import org.meteoinfo.chart.*;
import org.meteoinfo.chart.axis.Axis;
import org.meteoinfo.chart.axis.LogAxis;
import org.meteoinfo.chart.axis.PositionType;
import org.meteoinfo.chart.geo.MapPlot;
import org.meteoinfo.chart.geo.ProjectUtil;
import org.meteoinfo.chart.graphic.*;
import org.meteoinfo.chart.graphic.pipe.Pipe;
import org.meteoinfo.chart.graphic.pipe.PipeShape;
import org.meteoinfo.chart.jogl.tessellator.TessPolygon;
import org.meteoinfo.chart.GridLine;
import org.meteoinfo.chart.plot.Plot;
import org.meteoinfo.chart.plot.PlotOrientation;
import org.meteoinfo.chart.plot.PlotType;
import org.meteoinfo.chart.render.jogl.*;
import org.meteoinfo.chart.shape.TextureShape;
import org.meteoinfo.common.*;
import org.meteoinfo.common.colors.ColorMap;
import org.meteoinfo.data.Dataset;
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
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.geometry.legend.*;
import org.meteoinfo.geometry.special.*;
import org.meteoinfo.math.meteo.MeteoMath;
import org.meteoinfo.projection.ProjectionInfo;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.Math;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


/**
 * OpenGL 3-D plot.
 *
 * <p>The plot has an automatic two dimensional mode.  Like MATLAB, when the
 * camera is rotated close to the top-down view the plot is rendered in the
 * conventional 2-D form (X/Y grid, X/Y axes, no Z axis or 3-D box).  Rotating
 * away from the top view returns to normal 3-D rendering.  Planar graphics also
 * start in 2-D mode until the camera is first moved.  {@link #set2D(boolean)}
 * can force either mode explicitly.</p>
 *
 * <p>The plot also detects the HiDPI scale of the JOGL surface automatically.
 * Font sizes, line widths, point sizes and marker sizes are scaled by this
 * factor so that the rendered result has the same apparent size on normal and
 * high resolution displays.  {@link #setDpiScale(float)} can be used as an
 * additional multiplier, for example when exporting a high DPI image.</p>
 *
 * <p>All OpenGL drawing (data graphics, axes, grid, labels, titles, legends
 * and colorbars), coordinate projection, layout measurement, the tessellation
 * callback and the Java2D annotation overlay are implemented by
 * {@link AxesRenderer} and its specialized subclasses.  This class keeps the
 * plot data, extents, transforms, layout geometry, configuration and
 * interaction state.  {@link #getRenderer()} creates the concrete renderer;
 * plot subclasses select their renderer by overriding
 * {@link #createRenderer()}.</p>
 *
 * @author Yaqiang Wang
 */
public class Axes extends Plot {

    // <editor-fold desc="Variables">
    protected ProjectionInfo projInfo;
    protected boolean sampleBuffers = false;
    protected Color background = null;
    protected boolean doScreenShot;
    protected BufferedImage screenImage;
    protected GraphicCollection graphics;
    /** Most recently added graphic, independent of its drawing (z) order. */
    protected Graphic lastAddedGraphic;
    protected Extent graphicExtent;
    protected Extent drawExtent;
    protected Extent axesExtent;
    protected boolean fixExtent;
    /**
     * Whether an explicit Z limit has been set. In the automatic 2-D view the
     * Z range is normally replaced by a unit fallback (planar graphics get a
     * synthetic Z range), but a requested zlim() must be kept for a later 3-D
     * view. Cleared when fixed extents are released.
     */
    protected boolean zLimitSet = false;
    protected ChartText title;
    protected ChartText leftTitle;
    protected ChartText rightTitle;
    protected GridLine gridLine;
    protected java.util.List<ChartLegend> legends;
    protected java.util.List<ChartText> texts;
    /**
     * Room reserved for the chart legends by {@link #getTightInset}. It is also
     * removed from an explicitly given position so a colorbar never overflows
     * the canvas.
     */
    protected Margin legendInset = new Margin();
    protected Axis xAxis;
    protected Axis yAxis;
    protected Axis zAxis;
    protected java.util.List<ZAxisOption> zAxisLocations;
    protected Transform transform = new Transform();
    protected boolean clipPlane = true;
    protected boolean axesZoom = false;

    protected Color boxColor = Color.lightGray;

    protected boolean boxed, mesh, scaleBox, displayXY, displayZ,
            drawBoundingBox, hideOnDrag, drawBase;

    /** Visibility of the top and right sides of the 2-D base frame */
    protected boolean topAxisVisible = true, rightAxisVisible = true;
    /** Draw this axes' X axis/ticks/label on the top side (twin-x overlay). */
    protected boolean topXAxis = false;
    /** Draw this axes' Y axis/ticks/label on the right side (twin-y overlay). */
    protected boolean rightYAxis = false;
    /** Tight inset shared by overlaid axes (twin axes use the same plot box). */
    protected Margin sharedTightInset;

    protected float angleX;
    protected float angleY;
    protected float headAngle;
    protected float pitchAngle;
    protected AspectType aspectType = AspectType.AUTO;
    /**
     * Aspect ratio (y unit length / x unit length on screen) used when the
     * aspect type is {@link AspectType#RATIO}, like matplotlib
     * {@code set_aspect(aspect)} with a numeric value.
     */
    protected double aspect = 1.0;
    /**
     * Whether the 3-D plot box is stretched to fill the axes position area.
     * <p>
     * When {@code true} (the default) the projected box fills the axes area
     * and its projection is recalculated for every camera orientation, like
     * the MATLAB stretch-to-fill behaviour. When {@code false} the box keeps a
     * fixed, aspect-preserving shape while the camera rotates, like MATLAB's
     * {@code axis vis3d}.
     * </p>
     */
    protected boolean stretchToFill = true;

    /** Automatically display near-top views as a 2-D plot. */
    protected boolean auto2D = true;
    /** Whether the camera has been moved away from its initial orientation. */
    protected boolean cameraMoved = false;
    /** Hysteresis state for the near-top-view detection. */
    protected boolean nearTopView = false;
    /** Explicit override: {@code TRUE} 2-D, {@code FALSE} 3-D, {@code null} auto. */
    protected Boolean force2D = null;
    /** Enter 2-D mode when both camera angles are within this many degrees. */
    protected static final float TWO_D_ENTER_ANGLE = 2.0f;
    /** Leave 2-D mode when either camera angle exceeds this many degrees. */
    protected static final float TWO_D_EXIT_ANGLE = 4.0f;

    private AxesRenderer renderer;
    private AxesJava2DRenderer java2DRenderer;
    protected int width;
    protected int height;
    /** Height of the GL drawable in pixels; used to convert AWT to GL y coordinates. */
    protected int canvasHeight;
    /** Width of the GL drawable in pixels; used by custom legend placement. */
    protected int canvasWidth;
    protected Rectangle2D renderArea;
    protected float tickSpace = 5.0f;
    private boolean clearBuffer = true;
    private boolean xInverted, yInverted, zInverted;
    final protected float lenScale = 0.01f;
    protected Lighting lighting = new Lighting();
    protected boolean antialias;
    protected float dpiScale;   //DPI scale factor
    protected float manualDpiScale = 1.0f;  //explicit DPI scale for image export
    protected float surfaceScale = 1.0f;    //HiDPI surface scale reported by JOGL/AWT
    protected boolean orthographic;
    protected float distance;
    protected float fieldOfView;
    protected GLAutoDrawable drawable;

    protected boolean alwaysUpdateBuffers = false;

    // </editor-fold>
    // <editor-fold desc="Constructor">
    /**
     * Constructor
     */
    public Axes() {
        this.projInfo = null;
        this.doScreenShot = false;
        this.legends = new ArrayList<>();
        this.texts = new ArrayList<>();
        this.xAxis = new Axis();
        this.xAxis.setTickLength(8);
        this.yAxis = new Axis();
        this.yAxis.setTickLength(8);
        this.zAxis = new Axis();
        this.zAxis.setTickLength(8);
        this.zAxisLocations = new ArrayList<>();
        this.fixExtent = false;
        this.graphics = new GraphicCollection();
        this.hideOnDrag = false;
        this.boxed = true;
        this.gridLine = new GridLine();
        this.drawBase = true;
        this.displayXY = true;
        this.displayZ = true;
        this.drawBoundingBox = false;
        this.antialias = false;
        this.manualDpiScale = 1f;
        this.surfaceScale = 1f;
        this.dpiScale = 1;
        this.orthographic = true;
        this.distance = 5.f;
        this.fieldOfView = 45.f;
        this.initAngles();
        this.graphicExtent = new Extent();
        Extent extent = new Extent(-1, 1, -1, 1, -1, 1);
        this.drawExtent = (Extent) extent.clone();
        this.transform.setExtent(this.drawExtent);
        this.setAxesExtent(this.drawExtent);
    }

    /**
     * Initialize angles
     */
    public void initAngles() {
        this.angleX = -45.f;
        this.angleY = 45.f;
        this.headAngle = 0.f;
        this.pitchAngle = 0.f;
    }

    // </editor-fold>
    // <editor-fold desc="GetSet">
    /**
     * Get projection info
     * @return Projection info
     */
    public ProjectionInfo getProjInfo() {
        return this.projInfo;
    }

    /**
     * Set projection info
     * @param value Projection info
     */
    public void setProjInfo(ProjectionInfo value) {
        this.projInfo = value;
    }

    /**
     * Get is sample buffers or not
     * @return Boolean
     */
    public boolean isSampleBuffers() {
        return this.sampleBuffers;
    }

    /**
     * Set sample buffers or not
     * @param value Boolean
     */
    public void setSampleBuffers(boolean value) {
        this.sampleBuffers = value;
    }

    /**
     * Get background color
     * @return Background color
     */
    public Color getBackground() {
        return this.background;
    }

    /**
     * Set background color
     * @param value Background color
     */
    public void setBackground(Color value) {
        this.background = value;
        if (this.background == Color.black) {
            setForeground(Color.white);
        }
    }

    /**
     * Set foreground color
     * @param value Foreground color
     */
    public void setForeground(Color value) {
        this.boxColor = value;
        this.gridLine.setColor(value);
        this.xAxis.setColor_All(value);
        this.yAxis.setColor_All(value);
        this.zAxis.setColor_All(value);
    }

    /**
     * Get graphics
     * @return The graphics
     */
    public GraphicCollection getGraphics() {
        return this.graphics;
    }

    /**
     * Set graphics
     * @param value The graphics
     */
    public void setGraphics(GraphicCollection value) {
        this.graphics = value;
    }

    /**
     * Get the number of graphics
     * @return The number of graphics
     */
    public int getGraphicNumber() {
        return this.graphics.size();
    }

    /**
     * Get if do screenshot
     * @return Boolean
     */
    public boolean isDoScreenShot() {
        return this.doScreenShot;
    }

    /**
     * Set if do screenshot
     * @param value Boolean
     */
    public void setDoScreenShot(boolean value) {
        this.doScreenShot = value;
    }

    /**
     * Get screen image
     *
     * @return Screen image
     */
    public BufferedImage getScreenImage() {
        return this.screenImage;
    }

    /**
     * Get extent of all graphics
     * @return Extent of all graphics
     */
    public Extent getGraphicExtent() {
        return this.graphicExtent;
    }

    @Override
    public Extent getExtent() {
        return this.graphicExtent;
    }

    /**
     * Get extent
     *
     * @return Extent
     */
    public Extent getDrawExtent() {
        return this.drawExtent;
    }

    /**
     * Set draw extent
     *
     * @param value Extent
     */
    @Override
    public void setDrawExtent(Extent extent) {
        this.drawExtent = normalizeExtent(extent);
        this.updateTransformExtent();

        if (!this.axesZoom) {
            setAxesExtent(drawExtent);
        }
    }

    /**
     * Update the transform extent for the current view mode. 2-D equal-aspect
     * plots size the plot box to the data ratio, so the extent must not be
     * padded; 3-D equal scaling still uses the padded extent.
     */
    protected void updateTransformExtent() {
        this.transform.setAspect2D(this.is2D());
        this.transform.setExtent(this.drawExtent);
    }

    /**
     * Supply a unit Z range for an extent that has none (or for a planar plot
     * in its automatic 2-D view). Axes always needs a valid Z range, otherwise
     * the transform matrix would contain NaN values. Explicit Z limits are the
     * exception: zlim() is often called before view(3), so the requested range
     * must survive the 2-D view instead of flattening the Z axis later.
     *
     * @param extent source extent
     * @return extent with a valid Z range
     */
    private Extent normalizeExtent(Extent extent) {
        if (extent == null) {
            return new Extent(-1, 1, -1, 1, 0, 1);
        }
        if (extent.is2D() || Math.abs(extent.getZLength()) < 1.0e-12
                || (this.is2D() && !this.zLimitSet)) {
            // Copy the fields directly: the Extent constructor sorts min/max,
            // which would silently un-invert an inverted axis.
            Extent normalized = new Extent();
            normalized.minX = extent.minX;
            normalized.maxX = extent.maxX;
            normalized.minY = extent.minY;
            normalized.maxY = extent.maxY;
            normalized.minZ = 0;
            normalized.maxZ = 1;
            return normalized;
        }
        return extent;
    }

    /**
     * Get axes extent (axes boundary extent)
     * @return Axes extent
     */
    public Extent getAxesExtent() {
        return this.axesExtent;
    }

    /**
     * Set axes extent
     * @param value Axes extent
     */
    public void setAxesExtent(Extent value) {
        this.axesExtent = normalizeExtent(value);
        // Inverted axes are allowed (e.g. ylim(max, min)); the axes themselves
        // need ascending limits so the ticks are generated.
        xAxis.setMinMaxValue(Math.min(axesExtent.minX, axesExtent.maxX),
                Math.max(axesExtent.minX, axesExtent.maxX));
        yAxis.setMinMaxValue(Math.min(axesExtent.minY, axesExtent.maxY),
                Math.max(axesExtent.minY, axesExtent.maxY));
        zAxis.setMinMaxValue(Math.min(axesExtent.minZ, axesExtent.maxZ),
                Math.max(axesExtent.minZ, axesExtent.maxZ));
    }

    /**
     * Get whether fix extent when add graphic
     * @return Whether fix extent
     */
    public boolean isFixExtent() {
        return this.fixExtent;
    }

    /**
     * Set whether fix extent when add graphic
     * @param value Whether fix extent
     */
    public void setFixExtent(boolean value) {
        this.fixExtent = value;
        if (!value) {
            this.zLimitSet = false;
        }
    }

    /**
     * Get width
     * @return Width
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * Get height
     * @return Height
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * Get if clip plane
     * @return Boolean
     */
    public boolean isClipPlane() {
        return this.clipPlane;
    }

    /**
     * Set if clip plane
     * @param value Boolean
     */
    public void setClipPlane(boolean value) {
        this.clipPlane = value;
    }

    /**
     * Get whether zooming axes (boundary - axis, base, bounding box, grid)
     * @return Whether zooming axes
     */
    public boolean isAxesZoom() {
        return this.axesZoom;
    }

    /**
     * Set whether zooming axes (boundary - axis, base, bounding box, grid)
     * @param value Whether zooming axes
     */
    public void setAxesZoom(boolean value) {
        this.axesZoom = value;
        if (this.axesZoom) {
            this.clipPlane = false;
        }
    }

    /**
     * Get aspect ratio
     * @return Aspect ratio
     */
    public float getAspectRatio() {
        return (float) this.width / this.height;
    }

    /**
     * Get box color
     *
     * @return Box color
     */
    public Color getBoxColor() {
        return this.boxColor;
    }

    /**
     * Set box color
     *
     * @param value Box color
     */
    public void setBoxColor(Color value) {
        this.boxColor = value;
    }

    /**
     * Get box line color
     *
     * @return Box line color
     *//*
    public Color getLineBoxColor() {
        return this.lineBoxColor;
    }

    *//**
     * Set box line color
     *
     * @param value Box line color
     *//*
    public void setLineBoxColor(Color value) {
        this.lineBoxColor = value;
    }*/

    /**
     * Get if draw base rectangle
     * @return Boolean
     */
    public boolean isDrawBase() {
        return this.drawBase;
    }

    /**
     * Set if draw base rectangle
     * @param value Boolean
     */
    public void setDrawBase(boolean value) {
        this.drawBase = value;
    }

    /**
     * Get if draw bounding box or not
     *
     * @return Boolean
     */
    public boolean isDrawBoundingBox() {
        return this.drawBoundingBox;
    }

    /**
     * Set if draw bounding box or not
     *
     * @param value Boolean
     */
    public void setDrawBoundingBox(boolean value) {
        this.drawBoundingBox = value;
    }

    /**
     * Set display X/Y axis or not
     *
     * @param value Boolean
     */
    public void setDisplayXY(boolean value) {
        this.displayXY = value;
    }

    /**
     * Get if the x axis direction is inverted.
     *
     * @return Boolean
     */
    public boolean isXInverted() {
        return this.xInverted;
    }

    /**
     * Set if the x axis direction is inverted.
     *
     * @param value Boolean
     */
    public void setXInverted(boolean value) {
        this.xInverted = value;
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Get if the y axis direction is inverted.
     *
     * @return Boolean
     */
    public boolean isYInverted() {
        return this.yInverted;
    }

    /**
     * Set if the y axis direction is inverted.
     *
     * @param value Boolean
     */
    public void setYInverted(boolean value) {
        this.yInverted = value;
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Get if the z axis direction is inverted.
     *
     * @return Boolean
     */
    public boolean isZInverted() {
        return this.zInverted;
    }

    /**
     * Set if the z axis direction is inverted.
     *
     * @param value Boolean
     */
    public void setZInverted(boolean value) {
        this.zInverted = value;
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Set display Z axis or not
     *
     * @param value Boolean
     */
    public void setDisplayZ(boolean value) {
        this.displayZ = value;
    }

    /**
     * Get grid line
     *
     * @return Grid line
     */
    public GridLine getGridLine() {
        return this.gridLine;
    }

//    /**
//     * Get display grids or not
//     * @return Boolean
//     */
//    public boolean isDisplayGrids() {
//        return this.displayGrids;
//    }
//
//    /**
//     * Set display grids or not
//     *
//     * @param value Boolean
//     */
//    public void setDisplayGrids(boolean value) {
//        this.displayGrids = value;
//    }

    /**
     * Set display box or not
     *
     * @param value Boolean
     */
    public void setBoxed(boolean value) {
        this.boxed = value;
    }

    /**
     * Whether the top side of the 2-D base frame is visible. The jogl axes uses
     * one axis object for both the bottom and the top side, so the top frame
     * side has its own switch (xaxis(location='top', visible=False)).
     *
     * @return Top side visible or not
     */
    public boolean isTopAxisVisible() {
        return this.topAxisVisible;
    }

    /**
     * Set the top side of the 2-D base frame visible or not
     *
     * @param value Top side visible or not
     */
    public void setTopAxisVisible(boolean value) {
        this.topAxisVisible = value;
    }

    /**
     * Whether the right side of the 2-D base frame is visible.
     *
     * @return Right side visible or not
     */
    public boolean isRightAxisVisible() {
        return this.rightAxisVisible;
    }

    /**
     * Set the right side of the 2-D base frame visible or not
     *
     * @param value Right side visible or not
     */
    public void setRightAxisVisible(boolean value) {
        this.rightAxisVisible = value;
    }

    /**
     * Whether this axes is a top-axis overlay created by twiny().
     */
    public boolean isTopXAxis() {
        return this.topXAxis;
    }

    /**
     * Set whether this axes is a top-axis overlay.
     *
     * @param value True to draw the x axis on the top side
     */
    public void setTopXAxis(boolean value) {
        this.topXAxis = value;
    }

    /**
     * Whether this axes is a right-axis overlay created by twinx().
     */
    public boolean isRightYAxis() {
        return this.rightYAxis;
    }

    /**
     * Set whether this axes is a right-axis overlay.
     *
     * @param value True to draw the y axis on the right side
     */
    public void setRightYAxis(boolean value) {
        this.rightYAxis = value;
    }

    /**
     * Get the tight inset shared with the other axes at this position.
     *
     * @return Shared tight inset, or null for ordinary axes
     */
    public Margin getSharedTightInset() {
        return this.sharedTightInset;
    }

    /**
     * Set the tight inset shared with the other axes at this position.
     *
     * @param value Shared tight inset
     */
    public void setSharedTightInset(Margin value) {
        this.sharedTightInset = value;
    }

    /**
     * Get x rotate angle
     *
     * @return X rotate angle
     */
    public float getAngleX() {
        return this.angleX;
    }

    /**
     * Set x rotate angle
     *
     * @param value X rotate angle
     */
    public void setAngleX(float value) {
        this.angleX = value;
        this.cameraMoved = true;
        this.force2D = null;
    }

    /**
     * Get y rotate angle
     *
     * @return Y rotate angle
     */
    public float getAngleY() {
        return this.angleY;
    }

    /**
     * Set y rotate angle
     *
     * @param value Y rotate angle
     */
    public void setAngleY(float value) {
        this.angleY = value;
        this.cameraMoved = true;
        this.force2D = null;
    }

    /**
     * Get head angle
     * @return Head angle
     */
    public float getHeadAngle() {
        return this.headAngle;
    }

    /**
     * Set head angle
     * @param value Head angle
     */
    public void setHeadAngle(float value) {
        this.headAngle = value;
        this.cameraMoved = true;
        this.force2D = null;
    }

    /**
     * Whether all graphics in this plot are planar (2-D).
     *
     * @return {@code true} when there is at least one graphic and every graphic
     *         has a zero Z extent
     */
    public boolean isAllGraphics2D() {
        if (this.graphics == null || this.graphics.getNumGraphics() == 0) {
            return false;
        }
        return areAll2D(this.graphics);
    }

    private boolean areAll2D(Graphic graphic) {
        if (graphic instanceof VolumeGraphic
                || graphic instanceof IsosurfaceGraphics
                || graphic instanceof TriMeshGraphic) {
            return false;
        }
        if (graphic instanceof GraphicCollection) {
            GraphicCollection collection = (GraphicCollection) graphic;
            if (collection.getNumGraphics() == 0) {
                return true;
            }
            org.meteoinfo.geometry.Extent extent = collection.getExtent();
            if (extent != null && !extent.is2D()
                    && Math.abs(extent.getZLength()) > 1.0e-12) {
                return false;
            }
            if (extent != null && (Math.abs(extent.minZ) > 1.0e-12
                    || Math.abs(extent.maxZ) > 1.0e-12)) {
                //A planar graphic located away from z=0 (e.g.
                //geoshow(..., offset=5)) is positioned in 3-D space: keep the
                //3-D view (the automatic 2-D view would not draw it)
                return false;
            }
            for (Graphic child : collection.getGraphics()) {
                if (!areAll2D(child)) {
                    return false;
                }
            }
            return true;
        }
        return graphic.is2D();
    }

    /**
     * Whether the plot should currently be displayed as a 2-D plot.
     *
     * <p>Like MATLAB, a camera close to the top-down view is rendered using the
     * 2-D plotting form even for 3-D graphics.  When the camera is rotated away
     * from the top view the normal 3-D form is used again.  Planar graphics also
     * start in 2-D mode until the camera is first moved.</p>
     *
     * <p>A small hysteresis band (2 degrees to enter, 4 degrees to leave)
     * prevents flickering when the user rotates around the top view.</p>
     *
     * @return {@code true} for the current 2-D display mode
     */
    public boolean is2D() {
        if (this.force2D != null) {
            return this.force2D;
        }
        if (!this.auto2D) {
            return false;
        }
        if (isNearTopView()) {
            return true;
        }
        if (this.graphics == null || this.graphics.getNumGraphics() == 0) {
            //A new axes without any graphic yet is drawn in 2-D: otherwise the
            //GUI shows an empty 3-D box before the first graphic is added
            return !this.cameraMoved;
        }
        return isAllGraphics2D() && !this.cameraMoved;
    }

    /**
     * Test whether the camera is close to a top-down 2-D view.  The method keeps
     * hysteresis state, so it should be called via {@link #is2D()} during
     * rendering.
     *
     * <p>{@code angleX} must be close to 0 or +/-180 degrees (looking down or
     * up the Z axis).  {@code angleY} may be close to any multiple of 90
     * degrees: 0, 90, 180 and 270 degrees all represent a valid 2-D
     * orientation; only the in-plane X/Y axis direction changes.</p>
     *
     * @return boolean
     */
    public boolean isNearTopView() {
        float ax = normalizeAngle(this.angleX);
        // Distance in degrees to 0 or 180 (equivalent to 0, -180, +180).
        float axToCardinal = Math.min(ax, 180.0f - ax);
        float ay = normalizeAngle(this.angleY);
        // Distance in degrees to the nearest multiple of 90 (0, 90, 180, 270).
        float ayMod = ay % 90.0f;
        float ayToCardinal = Math.min(ayMod, 90.0f - ayMod);
        float limit = this.nearTopView ? TWO_D_EXIT_ANGLE : TWO_D_ENTER_ANGLE;
        this.nearTopView = axToCardinal <= limit && ayToCardinal <= limit;
        return this.nearTopView;
    }

    private static float normalizeAngle(float angle) {
        float value = angle % 360.0f;
        if (value > 180.0f) {
            value -= 360.0f;
        } else if (value < -180.0f) {
            value += 360.0f;
        }
        return Math.abs(value);
    }

    /**
     * Whether the plot is currently displayed as three dimensional.
     *
     * @return {@code true} when a 3-D camera is active
     */
    public boolean is3D() {
        return !is2D();
    }

    /**
     * Switch between the automatic 2-D and 3-D display modes.
     *
     * @param value {@code true} to use the 2-D view, {@code false} to use 3-D
     */
    public void set2D(boolean value) {
        this.force2D = value;
        this.nearTopView = value;
    }

    /**
     * Enable or disable automatic 2-D detection.
     *
     * @param value automatic mode flag
     */
    public void setAuto2D(boolean value) {
        this.auto2D = value;
        this.force2D = null;
        if (!value) {
            this.nearTopView = false;
        }
    }

    /**
     * Whether automatic 2-D detection is enabled.
     *
     * @return boolean
     */
    public boolean isAuto2D() {
        return this.auto2D;
    }

    /**
     * Force the next display to use the 3-D camera while keeping automatic
     * detection configured.
     */
    public void rotateTo3D() {
        this.force2D = Boolean.FALSE;
        this.nearTopView = false;
    }

    /**
     * Get pitch angle
     * @return Pitch angle
     */
    public float getPitchAngle() {
        return this.pitchAngle;
    }

    /**
     * Set pitch angle
     * @param value Pitch angle
     */
    public void setPitchAngle(float value) {
        this.pitchAngle = value;
    }

    /**
     * Get title
     *
     * @return Title
     */
    public ChartText getTitle() {
        return this.title;
    }

    /**
     * Set title
     *
     * @param value Title
     */
    public void setTitle(ChartText value) {
        this.title = value;
    }

    /**
     * Set title
     *
     * @param text Title text
     */
    public void setTitle(String text) {
        if (this.title == null) {
            this.title = new ChartText(text);
        } else {
            this.title.setText(text);
        }
    }

    /**
     * Get left title
     *
     * @return Left title
     */
    public ChartText getLeftTitle() {
        return this.leftTitle;
    }

    /**
     * Set left title
     *
     * @param value Left title
     */
    public void setLeftTitle(ChartText value) {
        this.leftTitle = value;
    }

    /**
     * Get right title
     *
     * @return Right title
     */
    public ChartText getRightTitle() {
        return this.rightTitle;
    }

    /**
     * Set right title
     *
     * @param value Right title
     */
    public void setRightTitle(ChartText value) {
        this.rightTitle = value;
    }

    /**
     * Get legends
     *
     * @return Legends
     */
    public java.util.List<ChartLegend> getLegends() {
        return this.legends;
    }

    /**
     * Get chart legend
     *
     * @param idx Index
     * @return Chart legend
     */
    public ChartLegend getLegend(int idx) {
        if (this.legends.isEmpty()) {
            return null;
        } else {
            return this.legends.get(idx);
        }
    }

    /**
     * Get chart legend
     *
     * @return Chart legend
     */
    public ChartLegend getLegend() {
        if (this.legends.isEmpty()) {
            return null;
        } else {
            return this.legends.get(this.legends.size() - 1);
        }
    }

    /**
     * Set chart legend
     *
     * @param value Legend
     */
    public void setLegend(ChartLegend value) {
        this.legends.clear();
        this.legends.add(value);
    }

    /**
     * Set legends
     *
     * @param value Legends
     */
    public void setLegends(java.util.List<ChartLegend> value) {
        this.legends = value;
    }

    /**
     * Get legend breaks of the graphics in this plot.
     *
     * @return Legend breaks
     */
    public java.util.List<ColorBreak> getLegendBreaks() {
        java.util.List<ColorBreak> breaks = new java.util.ArrayList<>();
        for (Graphic g : this.graphics.getGraphics()) {
            if (g instanceof GraphicCollection) {
                GraphicCollection gc = (GraphicCollection) g;
                LegendScheme ls = gc.getLegendScheme();
                if (ls != null && ls.getLegendType() == LegendType.SINGLE_SYMBOL) {
                    breaks.addAll(ls.getLegendBreaks());
                } else {
                    for (Graphic gg : gc.getGraphics()) {
                        ColorBreak cb = gg.getLegendBreak();
                        if (cb != null) {
                            breaks.add(cb);
                        }
                    }
                }
            } else {
                ColorBreak cb = g.getLegendBreak();
                if (cb != null) {
                    breaks.add(cb);
                }
            }
        }
        // Deduplicate by caption (a bar/error-bar collection repeats the
        // same caption for every element) and drop un-captioned helpers.
        java.util.List<ColorBreak> result = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ColorBreak cb : breaks) {
            String cap = cb.getCaption();
            if (cap == null || cap.trim().isEmpty()) {
                continue;
            }
            if (seen.contains(cap)) {
                continue;
            }
            seen.add(cap);
            result.add(cb);
        }
        if (result.isEmpty()) {
            return breaks;
        }
        return result;
    }

    /**
     * Get x axis
     *
     * @return X axis
     */
    public Axis getXAxis() {
        return this.xAxis;
    }

    /**
     * Get y axis
     *
     * @return Y axis
     */
    public Axis getYAxis() {
        return this.yAxis;
    }

    /**
     * Get z axis
     *
     * @return Z axis
     */
    public Axis getZAxis() {
        return this.zAxis;
    }

    /**
     * Get aspect type
     * @return Aspect type
     */
    public AspectType getAspectType() {
        return this.aspectType;
    }

    /**
     * Set aspect type
     * @param value Aspect type
     */
    public void setAspectType(AspectType value) {
        this.aspectType = value;
        this.transform.setAspectType(this.aspectType);
        this.alwaysUpdateBuffers = true;
        //The aspect changes the plot box size, so the layout has to be redone.
        if (this.drawable != null) {
            final Axes self = this;
            this.drawable.invoke(true, new GLRunnable() {
                @Override
                public boolean run(GLAutoDrawable drawable) {
                    self.getRenderer().reshape(drawable, 0, 0,
                            drawable.getSurfaceWidth(), drawable.getSurfaceHeight());
                    return false;
                }
            });
        }
    }

    /**
     * Get aspect ratio. It is the ratio of the y unit length to the x unit
     * length on screen and is only used when the aspect type is
     * {@link AspectType#RATIO}.
     *
     * @return Aspect ratio
     */
    public double getAspect() {
        return this.aspect;
    }

    /**
     * Set aspect ratio. The aspect type must be set to {@link AspectType#RATIO}
     * for the value to take effect.
     *
     * @param value Aspect ratio
     */
    public void setAspect(double value) {
        this.aspect = value;
    }

    /**
     * Set the x axis.
     *
     * @param value Axis
     */
    public void setXAxis(Axis value) {
        if (value == null) {
            return;
        }
        this.xAxis = value;
        this.transform.setXLog(value instanceof LogAxis);
        this.updateExtent();
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Set the y axis.
     *
     * @param value Axis
     */
    public void setYAxis(Axis value) {
        if (value == null) {
            return;
        }
        this.yAxis = value;
        this.transform.setYLog(value instanceof LogAxis);
        this.updateExtent();
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Set the z axis.
     *
     * @param value Axis
     */
    public void setZAxis(Axis value) {
        if (value == null) {
            return;
        }
        this.zAxis = value;
        this.transform.setZLog(value instanceof LogAxis);
        this.updateExtent();
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Get an axis by its location.
     *
     * @param loc Axis location
     * @return Axis
     */
    public Axis getAxis(Location loc) {
        switch (loc) {
            case LEFT:
            case RIGHT:
                return this.yAxis;
            case BOTTOM:
            case TOP:
                return this.xAxis;
            default:
                return this.zAxis;
        }
    }

    private Axis axisByIndex(int which) {
        switch (which) {
            case 0:
                return this.xAxis;
            case 1:
                return this.yAxis;
            default:
                return this.zAxis;
        }
    }

    private void setAxisScaleType(int which, String type) {
        boolean log = type != null && type.equalsIgnoreCase("log");
        Axis axis = this.axisByIndex(which);
        if (log && !(axis instanceof LogAxis)) {
            axis = new LogAxis(axis);
        } else if (!log && axis instanceof LogAxis) {
            axis = new Axis(axis);
        }
        switch (which) {
            case 0:
                this.xAxis = axis;
                this.transform.setXLog(log);
                break;
            case 1:
                this.yAxis = axis;
                this.transform.setYLog(log);
                break;
            default:
                this.zAxis = axis;
                this.transform.setZLog(log);
                break;
        }
        this.updateExtent();
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Set the x axis scale type.
     *
     * @param type Scale type: "linear" or "log"
     */
    public void setXScaleType(String type) {
        this.setAxisScaleType(0, type);
    }

    /**
     * Set the y axis scale type.
     *
     * @param type Scale type: "linear" or "log"
     */
    public void setYScaleType(String type) {
        this.setAxisScaleType(1, type);
    }

    /**
     * Set the z axis scale type.
     *
     * @param type Scale type: "linear" or "log"
     */
    public void setZScaleType(String type) {
        this.setAxisScaleType(2, type);
    }

    /**
     * Get the x axis scale type.
     *
     * @return Scale type string
     */
    public String getXScaleType() {
        return this.xAxis instanceof LogAxis ? "log" : "linear";
    }

    /**
     * Get the y axis scale type.
     *
     * @return Scale type string
     */
    public String getYScaleType() {
        return this.yAxis instanceof LogAxis ? "log" : "linear";
    }

    /**
     * Get the z axis scale type.
     *
     * @return Scale type string
     */
    public String getZScaleType() {
        return this.zAxis instanceof LogAxis ? "log" : "linear";
    }

    /**
     * Get whether the 3-D box is stretched to fill the axes position area
     * (MATLAB stretch-to-fill).
     *
     * @return Stretch to fill or not
     */
    public boolean isStretchToFill() {
        return this.stretchToFill;
    }

    /**
     * Set whether the 3-D box is stretched to fill the axes position area.
     * <p>
     * {@code true} (the default) is the MATLAB stretch-to-fill behaviour: the
     * projected box fills the axes area and its aspect is recomputed for every
     * camera orientation. {@code false} keeps a fixed, aspect-preserving box
     * while rotating, like MATLAB's {@code axis vis3d}.
     * </p>
     *
     * @param value Stretch to fill or not
     */
    public void setStretchToFill(boolean value) {
        this.stretchToFill = value;
        this.alwaysUpdateBuffers = true;

        if (this.drawable != null) {
            this.drawable.invoke(true, new GLRunnable() {
                public boolean run(GLAutoDrawable drawable) {
                    Axes.this.getRenderer().updateProjections(drawable);
                    return false;
                }
            });
        }
    }

    /**
     * Get z scale
     * @return Z scale
     */
    public float getZScale() {
        return this.transform.getZScale();
    }

    /**
     * Set z scale
     * @param value Z scale
     */
    public void setZScale(float value) {
        this.transform.zScale = value;
    }

    /**
     * Get x minimum
     *
     * @return X minimum
     */
    public float getXMin() {
        return (float) this.drawExtent.minX;
    }

    /**
     * Set minimum x
     *
     * @param value Minimum x
     */
    public void setXMin(float value) {
        this.drawExtent.minX = value;
        updateExtent();
        this.xAxis.setMinMaxValue(drawExtent.minX, drawExtent.maxX);
    }

    /**
     * Get x maximum
     *
     * @return X maximum
     */
    public float getXMax() {
        return (float) this.drawExtent.maxX;
    }

    /**
     * Set maximum x
     *
     * @param value Maximum x
     */
    public void setXMax(float value) {
        this.drawExtent.maxX = value;
        updateExtent();
        this.xAxis.setMinMaxValue(drawExtent.minX, drawExtent.maxX);
    }

    /**
     * Set x minimum and maximum values
     *
     * @param min Minimum value
     * @param max Maximum value
     */
    public void setXMinMax(double min, double max) {
        this.drawExtent.minX = min;
        this.drawExtent.maxX = max;
        updateExtent();
        this.xAxis.setMinMaxValue(Math.min(min, max), Math.max(min, max));
        this.fixExtent = true;
    }

    /**
     * Get y minimum
     *
     * @return Y minimum
     */
    public float getYMin() {
        return (float) this.drawExtent.minY;
    }

    /**
     * Set minimum y
     *
     * @param value Minimum y
     */
    public void setYMin(float value) {
        this.drawExtent.minY = value;
        updateExtent();
        this.yAxis.setMinMaxValue(drawExtent.minY, drawExtent.maxY);
    }

    /**
     * Get y maximum
     *
     * @return Y maximum
     */
    public float getYMax() {
        return (float) this.drawExtent.maxY;
    }

    /**
     * Set Maximum y
     *
     * @param value Maximum y
     */
    public void setYMax(float value) {
        this.drawExtent.maxY = value;
        updateExtent();
        this.yAxis.setMinMaxValue(drawExtent.minY, drawExtent.maxY);
    }

    /**
     * Set y minimum and maximum values
     *
     * @param min Minimum value
     * @param max Maximum value
     */
    public void setYMinMax(double min, double max) {
        this.drawExtent.minY = min;
        this.drawExtent.maxY = max;
        updateExtent();
        this.yAxis.setMinMaxValue(Math.min(min, max), Math.max(min, max));
        this.fixExtent = true;
    }

    /**
     * Get z minimum
     *
     * @return Z minimum
     */
    public float getZMin() {
        return (float) this.drawExtent.minZ;
    }

    /**
     * Set minimum z
     *
     * @param value Minimum z
     */
    public void setZMin(float value) {
        this.drawExtent.minZ = value;
        this.zLimitSet = true;
        updateExtent();
        this.zAxis.setMinMaxValue(drawExtent.minZ, drawExtent.maxZ);
    }

    /**
     * Get z maximum
     *
     * @return Z maximum
     */
    public float getZMax() {
        return (float) this.drawExtent.maxZ;
    }

    /**
     * Set maximum z
     *
     * @param value Maximum z
     */
    public void setZMax(float value) {
        this.drawExtent.maxZ = value;
        this.zLimitSet = true;
        updateExtent();
        this.zAxis.setMinMaxValue(drawExtent.minZ, drawExtent.maxZ);
    }

    /**
     * Set z minimum and maximum values
     *
     * @param min Minimum value
     * @param max Maximum value
     */
    public void setZMinMax(double min, double max) {
        this.drawExtent.minZ = min;
        this.drawExtent.maxZ = max;
        this.zLimitSet = true;
        updateExtent();
        this.zAxis.setMinMaxValue(Math.min(min, max), Math.max(min, max));
        this.fixExtent = true;
    }

    /**
     * Get lighting set
     *
     * @return Lighting set
     */
    public Lighting getLighting() {
        return this.lighting;
    }

    /**
     * Set lighting set
     *
     * @param value Lighting set
     */
    public void setLighting(Lighting value) {
        this.lighting = value;
    }

    /**
     * Get is antialias or not
     * @return Antialias or not
     */
    public boolean isAntialias() { return this.antialias; }

    /**
     * Set is antialias or not
     * @param value Antialias or not
     */
    public void setAntialias(boolean value) { this.antialias = value; }

    /**
     * Get the effective DPI scale, including the automatic HiDPI surface
     * scale.
     *
     * @return DPI scale
     */
    public float getDpiScale() {
        return this.dpiScale;
    }

    /**
     * Set DPI scale. The value is a multiplier on top of the automatic HiDPI
     * surface scale and is mainly used when rendering an image with a higher
     * DPI than the screen.
     *
     * @param value DPI scale
     */
    public void setDpiScale(float value) {
        this.manualDpiScale = value > 0 ? value : 1.0f;
        this.getRenderer().recalcDpiScale();
    }



    /**
     * Get is always update buffers or not
     * @return Is always update buffers or not
     */
    public boolean isAlwaysUpdateBuffers() {
        return this.alwaysUpdateBuffers;
    }

    /**
     * Set whether always update buffers
     * @param value Whether always update buffers
     */
    public void setAlwaysUpdateBuffers(boolean value) {
        this.alwaysUpdateBuffers = value;
    }

    /**
     * Get is orthographic or not
     * @return is orthographic or not
     */
    public boolean isOrthographic() {
        return this.orthographic;
    }

    /**
     * Set orthographic
     * @param value Orthographic or not
     */
    public void setOrthographic(boolean value) {
        this.orthographic = value;

        if (this.drawable != null) {
            this.drawable.invoke(true, new GLRunnable() {
                public boolean run(GLAutoDrawable drawable) {
                    Axes.this.getRenderer().updateProjections(drawable);
                    return false;
                }
            });
        }
    }

    /**
     * Get camera distance
     * @return Camera distance
     */
    public float getDistance() {
        return this.distance;
    }

    /**
     * Set camera distance
     * @param value Camera distance
     */
    public void setDistance(float value) {
        this.distance = value;
    }

    /**
     * Get field of view angle for perspective projection
     * @return Field of view angle in degrees
     */
    public float getFieldOfView() {
        return this.fieldOfView;
    }

    /**
     * Set field of view angle for perspective projection
     * @param value Field of view angle in degrees
     */
    public void setFieldOfView(float value) {
        this.fieldOfView = value;
    }

    // </editor-fold>
    // <editor-fold desc="methods">
    /**
     * Add a legend
     *
     * @param legend The legend
     */
    /**
     * Add a chart text to the axes.
     *
     * @param text Chart text
     */
    public void addText(ChartText text) {
        this.texts.add(text);
    }

    /**
     * Get chart texts.
     *
     * @return Chart texts
     */
    public java.util.List<ChartText> getTexts() {
        return this.texts;
    }

    /**
     * Set chart texts.
     *
     * @param value Chart texts
     */
    public void setTexts(java.util.List<ChartText> value) {
        this.texts = value;
    }

    /**
     * Clear chart texts.
     */
    public void clearTexts() {
        this.texts.clear();
    }


    public void addLegend(ChartLegend legend) {
        this.legends.add(legend);
    }

    /**
     * Remove a legend
     *
     * @param legend The legend
     */
    public void removeLegend(ChartLegend legend) {
        this.legends.remove(legend);
    }

    /**
     * Remove a legend by index
     *
     * @param idx The legend index
     */
    public void removeLegend(int idx) {
        this.legends.remove(idx);
    }

    /**
     * Get outer position area
     *
     * @param area Whole area
     * @return Position area
     */
    @Override
    public Rectangle2D getOuterPositionArea(Rectangle2D area) {
        Rectangle2D rect = this.getOuterPosition();
        double x = area.getWidth() * rect.getX() + area.getX();
        double y = area.getHeight() * (1 - rect.getHeight() - rect.getY()) + area.getY();
        double w = area.getWidth() * rect.getWidth();
        double h = area.getHeight() * rect.getHeight();
        return new Rectangle2D.Double(x, y, w, h);
    }

    @Override
    public Dataset getDataset() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public void setDataset(Dataset dataset) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public PlotType getPlotType() {
        return PlotType.XYZ;
    }

    private ChartScaleBar scaleBar;
    private ChartNorthArrow northArrow;
    private ChartWindArrow windArrow;

    /**
     * Get map scale bar
     *
     * @return Scale bar
     */
    public ChartScaleBar getScaleBar() {
        return this.scaleBar;
    }

    /**
     * Set map scale bar
     *
     * @param value Scale bar
     */
    public void setScaleBar(ChartScaleBar value) {
        this.scaleBar = value;
    }

    /**
     * Get map north arrow
     *
     * @return North arrow
     */
    public ChartNorthArrow getNorthArrow() {
        return this.northArrow;
    }

    /**
     * Set map north arrow
     *
     * @param value North arrow
     */
    public void setNorthArrow(ChartNorthArrow value) {
        this.northArrow = value;
    }

    /**
     * Get the quiver key (wind arrow)
     *
     * @return Wind arrow
     */
    public ChartWindArrow getWindArrow() {
        return this.windArrow;
    }

    /**
     * Set the quiver key (wind arrow)
     *
     * @param value Wind arrow
     */
    public void setWindArrow(ChartWindArrow value) {
        this.windArrow = value;
    }



    @Override
    public void draw(Graphics2D g2, Rectangle2D area) {

    }

    protected void updateExtent() {
        this.transform.setAspect2D(this.is2D());
        this.transform.setExtent(this.drawExtent);
        this.setAxesExtent(this.drawExtent);
    }

    /**
     * Set axis tick font
     *
     * @param font Font
     */
    public void setAxisTickFont(Font font) {
        this.xAxis.setTickLabelFont(font);
        this.yAxis.setTickLabelFont(font);
        this.zAxis.setTickLabelFont(font);
    }

    /**
     * Adjust the automatic extent computed from the graphics. Subclasses may
     * extend it (e.g. a projected map shows its whole projection domain).
     * @param extent Extent
     * @return Adjusted extent
     */
    protected Extent adjustAutoExtent(Extent extent) {
        return extent;
    }

    /**
     * Enlarge the automatic extent of graphics whose drawing extends beyond
     * the anchor points. Wind barbs are drawn from the anchor outward (shaft,
     * feathers), so a margin is added to show the edge barbs completely.
     *
     * @param graphic Graphic
     * @param extent Extent from the graphic coordinates
     * @return Adjusted extent
     */
    private Extent adjustGraphicExtent(Graphic graphic, Extent extent) {
        if (graphic instanceof GraphicCollection) {
            GraphicCollection gc = (GraphicCollection) graphic;
            if (gc.getNumGraphics() > 0) {
                Geometry g0 = gc.getGraphicN(0).getGeometry();
                if (g0 instanceof WindBarb || g0 instanceof WindArrow) {
                    double f = g0 instanceof WindArrow ? 0.08 : 0.06;
                    double dx = Math.abs(extent.maxX - extent.minX) * f;
                    double dy = Math.abs(extent.maxY - extent.minY) * f;
                    extent.minX -= dx;
                    extent.maxX += dx;
                    extent.minY -= dy;
                    extent.maxY += dy;
                } else if ((g0 instanceof Cubic || g0 instanceof Cylinder)
                        && gc.getGraphicN(0).getLegendBreak() instanceof BarBreak) {
                    //3-D bars: the bar extents are the bar values themselves, so
                    //the highest bar reaches the top of the auto range and lies
                    //on the top of the box. Add a margin like the 2-D autoscale
                    //so the bars are fully shown (the zero bottom is kept).
                    double dx = Math.abs(extent.maxX - extent.minX) * 0.05;
                    double dy = Math.abs(extent.maxY - extent.minY) * 0.05;
                    double dz = Math.abs(extent.maxZ - extent.minZ) * 0.05;
                    extent.minX -= dx;
                    extent.maxX += dx;
                    extent.minY -= dy;
                    extent.maxY += dy;
                    if (extent.maxZ > 0) {
                        extent.maxZ += dz;
                    }
                    if (extent.minZ < 0) {
                        extent.minZ -= dz;
                    }
                }
            }
        }
        return extent;
    }

    /**
     * In a 3-D axes the ignored (map) graphics still live at their z position
     * (usually z=0). Their x/y do not change the data range, but the z range
     * has to include them, otherwise e.g. a map drawn at z=0 falls outside the
     * automatic z range and is not shown.
     *
     * @param extent Extent to extend
     */
    private void includeIgnoredGraphicZ(Extent extent) {
        //Do not call this.is2D() here: it updates the near-top-view hysteresis
        //state and addGraphic must stay free of such state changes (the first
        //draw after a 2-D map-only frame would otherwise flip the view mode).
        //The z union below is a no-op for planar extents.
        for (Graphic g : this.graphics.getGraphics()) {
            if (g.isIgnoreExtent()) {
                Extent e = g.getExtent();
                if (e != null) {
                    extent.minZ = Math.min(extent.minZ, e.minZ);
                    extent.maxZ = Math.max(extent.maxZ, e.maxZ);
                }
            }
        }
    }

    /**
     * Add a graphic
     *
     * @param graphic Graphic
     */
    public void addGraphic(Graphic graphic) {
        graphic.doTransform();
        this.graphics.add(graphic);
        this.lastAddedGraphic = graphic;
        if (this.graphics.is2D()) {
            this.auto2D = true;
        }
        Extent ex = (Extent) this.graphics.getExtent().clone();
        ex.asNonZero();
        ex = this.adjustGraphicExtent(graphic, ex);
        this.includeIgnoredGraphicZ(ex);
        this.graphicExtent = this.adjustAutoExtent(ex);
        if (!fixExtent) {
            //Automatic limits replace any earlier partial Z-limit request.
            this.zLimitSet = false;
            this.setAxesExtent((Extent) graphicExtent.clone());
            this.setDrawExtent((Extent) this.graphicExtent.clone());
        }
    }

    /**
     * Add a graphic
     *
     * @param index Index
     * @param graphic Graphic
     */
    public void addGraphic(int index, Graphic graphic) {
        graphic.doTransform();
        this.graphics.add(index, graphic);
        this.lastAddedGraphic = graphic;
        if (this.graphics.is2D()) {
            this.auto2D = true;
        }
        Extent ex = (Extent) this.graphics.getExtent().clone();
        ex.asNonZero();
        ex = this.adjustGraphicExtent(graphic, ex);
        this.includeIgnoredGraphicZ(ex);
        this.graphicExtent = this.adjustAutoExtent(ex);
        if (!fixExtent) {
            //Automatic limits replace any earlier partial Z-limit request.
            this.zLimitSet = false;
            this.setAxesExtent((Extent) graphicExtent.clone());
            this.setDrawExtent((Extent) this.graphicExtent.clone());
        }
    }

    /**
     * Add a graphic
     *
     * @param graphic The graphic
     * @param proj The graphic projection
     */
    public void addGraphic(Graphic graphic, ProjectionInfo proj) {
        if (this.projInfo == null || proj.equals(this.projInfo)) {
            addGraphic(graphic);
        } else {
            Graphic nGraphic = ProjectUtil.projectGraphic(graphic, proj, this.projInfo);
            addGraphic(nGraphic);
        }
    }

    /**
     * Add a graphic
     *
     * @param index The index
     * @param graphic The graphic
     * @param proj The graphic projection
     */
    public void addGraphic(int index, Graphic graphic, ProjectionInfo proj) {
        if (this.projInfo == null || proj.equals(this.projInfo)) {
            addGraphic(index, graphic);
        } else {
            Graphic nGraphic = ProjectUtil.projectGraphic(graphic, proj, this.projInfo);
            addGraphic(index, nGraphic);
        }
    }

    /**
     * Remove a graphic
     *
     * @param graphic The graphic to be removed
     */
    public void removeGraphic(Graphic graphic) {
        if (this.graphics.contains(graphic)) {
            this.graphics.remove(graphic);
            this.getRenderer().removeGraphicRender(graphic);
        }
    }

    /**
     * Remove a graphic by index
     *
     * @param idx Index
     */
    public void removeGraphic(int idx) {
        this.graphics.remove(this.graphics.get(idx));
    }

    /**
     * Remove last graphic
     */
    public void removeLastGraphic() {
        this.graphics.remove(this.graphics.size() - 1);
    }

    /**
     * Remove all graphics
     */
    public void removeAllGraphics() {
        this.graphics.clear();
        this.getRenderer().clearGraphicRenders();
    }

    /**
     * Set auto extent
     */
    public void setAutoExtent() {
    }

    /**
     * Add z axis locations
     * @param x Location x
     * @param y Location y
     * @param left Whether left tick
     */
    public void addZAxis(float x, float y, boolean left) {
        this.zAxisLocations.add(new ZAxisOption(x, y, left));
    }

    /**
     * Set whether this plot clears the color buffer before drawing.  When
     * several overlapping GLPlots are rendered by one GLChart, only the chart
     * should clear color.
     *
     * @param value Clear color buffer or not
     */
    public void setClearBuffer(boolean value) {
        this.clearBuffer = value;
    }

    /**
     * Whether the color buffer is cleared by this plot.
     *
     * @return Clear color buffer or not
     */
    boolean isClearBuffer() {
        return this.clearBuffer;
    }


    /**
     * Get the plot renderer.
     *
     * @return Plot renderer
     */
    public synchronized AxesRenderer getRenderer() {
        if (this.renderer == null) {
            this.renderer = this.createRenderer();
        }
        return this.renderer;
    }

    /**
     * Create the renderer for this plot.  Subclasses override this to install
     * a specialized renderer while keeping all rendering implementation out
     * of the plot model.
     *
     * @return Renderer
     */
    protected AxesRenderer createRenderer() {
        return new AxesRenderer(this);
    }

    /**
     * Get the Java2D renderer, used for true vector output and for the
     * optional Java2D screen mode.  JOGL remains the default renderer.
     *
     * @return Java2D renderer
     */
    public synchronized AxesJava2DRenderer getJava2DRenderer() {
        if (this.java2DRenderer == null) {
            this.java2DRenderer = this.createJava2DRenderer();
        }
        return this.java2DRenderer;
    }

    /**
     * Create the Java2D renderer for this plot.  Subclasses override this to
     * install a specialized renderer, mirroring {@link #createRenderer()}.
     *
     * @return Java2D renderer
     */
    protected AxesJava2DRenderer createJava2DRenderer() {
        return new AxesJava2DRenderer(this);
    }

    /**
     * Use a 1:1 device scale for Java2D layout and rendering.  The JOGL
     * rendering path may have set a HiDPI surface scale; Java2D layouts are
     * measured in the logical pixel space of the target graphics.
     */
    public void resetDpiScaleForJava2D() {
        this.surfaceScale = 1.0f;
        this.manualDpiScale = 1.0f;
        this.dpiScale = 1.0f;
    }





    /**
     * Draws the base plane. The base plane is the x-y plane.
     *
     * @param g the graphics context to draw.
     * @param x used to retrieve x coordinates of drawn plane from this method.
     * @param y used to retrieve y coordinates of drawn plane from this method.
     */





























































    /**
     * The space above the position area needed by the title block (title gap +
     * title height + side title rows) in device pixels, matching the placement
     * used by drawTitle(). The layout can shrink the axes from the top when
     * this space is not available (e.g. a position close to the canvas top).
     *
     * @param g Graphics2D for measuring the title text
     * @return Height in device pixels
     */
    private float sharedTitleTopSpace = -1.0f;
    /** Uniform title shrink for subplot siblings, in device pixels. */
    private float sharedTitleShrink = -1.0f;

    /**
     * Set the title top space shared by the axes with the same position
     * (computed by the figure layout before the reshape). Axes with the same
     * position keep the same inner area even when only one of them has a title.
     *
     * @param value Space in device pixels, negative for automatic
     */
    public void setSharedTitleTopSpace(float value) {
        this.sharedTitleTopSpace = value;
    }

    /**
     * Get the shared title top space.
     *
     * @return Space in device pixels, negative when not set
     */
    public float getSharedTitleTopSpace() {
        return this.sharedTitleTopSpace;
    }

    /**
     * Set the title-driven top shrink shared by all subplots in the figure.
     * Using one amount for every subplot keeps their plot heights identical
     * when only some of them have a title.
     *
     * @param value Shrink in device pixels, negative for automatic
     */
    public void setSharedTitleShrink(float value) {
        this.sharedTitleShrink = value;
    }

    /**
     * Get the shared subplot title shrink.
     *
     * @return Shrink in device pixels, negative when not set
     */
    public float getSharedTitleShrink() {
        return this.sharedTitleShrink;
    }






















    /**
     * Draw a symbol legend (line / point / polygon samples with captions)
     * inside the axes area.
     *
     * @param gl GL context
     * @param legend Chart legend
     */










    /**
     * Get legend scheme
     *
     * @return Legend scheme
     */
    public LegendScheme getLegendScheme() {
        LegendScheme ls = null;
        //The default mappable is the graphic that was added last, not the one
        //that happens to be drawn last: a low zorder image is inserted below
        //geographic layers but must still supply colorbar()'s default legend.
        if (this.lastAddedGraphic instanceof GraphicCollection
                && this.graphics.contains(this.lastAddedGraphic)) {
            ls = ((GraphicCollection) this.lastAddedGraphic).getLegendScheme();
        }
        if (ls == null) {
            int n = this.graphics.getNumGraphics();
            for (int i = n - 1; i >= 0; i--) {
                Graphic g = this.graphics.getGraphicN(i);
                if (g instanceof GraphicCollection) {
                    ls = ((GraphicCollection)g).getLegendScheme();
                    break;
                }
            }
        }

        if (ls == null) {
            GeometryType stype = GeometryType.LINESTRING;
            ls = new LegendScheme(stype);
            for (Graphic g : this.graphics.getGraphics()) {
                if (g instanceof GraphicCollection
                        && ((GraphicCollection) g).getNumGraphics() == 0) {
                    continue;
                }
                ColorBreak cb = g.getLegendBreak();
                if (cb != null) {
                    ls.getLegendBreaks().add(cb);
                }
            }
        }
        return ls;
    }

    /**
     * Get extent scale - extent / draw extent
     * @return Extent scale
     */
    public float getScale() {
        return (float) (this.graphicExtent.getWidth() / this.drawExtent.getWidth());
    }

    @Override
    public Margin getTightInset(Graphics2D g, Rectangle2D positionArea) {
        return this.getRenderer().getTightInset(g, positionArea);
    }

    /**
     * Get the plot box area.
     * <p>
     * With MATLAB-style automatic layout (OuterPosition active) the base class
     * removes the whole tight inset. When the position is given explicitly the
     * legend part of the tight inset is still removed, so a colorbar gets its
     * own room instead of overflowing the canvas.
     * </p>
     *
     * @param area Figure area
     * @return Position area
     */
    @Override
    public Rectangle2D getPositionArea(Rectangle2D area) {
        //When the position is given explicitly it is authoritative: the plot
        //box keeps that rectangle and labels / colorbars are drawn outside it.
        //Only the automatic outer position layout shrinks the position by the
        //tight inset (MATLAB OuterPosition semantics).
        Rectangle2D rect = super.getPositionArea(area);
        return this.adjustAspectRatio(rect);
    }

    /**
     * Apply the aspect ratio rule of {@link #getPositionArea(Rectangle2D)} to a
     * position rectangle: size the box to the data aspect ratio (EQUAL /
     * XY_EQUAL) or the numeric aspect (RATIO) and center it inside the given
     * rectangle. Used by the layout after it shrinks the box (e.g. to make
     * room for the title) so the equal aspect (polar circle) is kept.
     *
     * @param rect Position rectangle
     * @return Adjusted rectangle
     */
    public Rectangle2D adjustAspectRatio(Rectangle2D rect) {
        //Equal data units: size the plot box to the data aspect ratio so one
        //x unit and one y unit have the same physical length (MATLAB
        //axis equal / xy_equal). The box is centered in the position area.
        //A numeric aspect (AspectType.RATIO) generalises this: the box keeps
        //width / height = (x range / y range) / aspect, like matplotlib.
        if (this.is2D() && (this.aspectType == AspectType.EQUAL
                || this.aspectType == AspectType.XY_EQUAL
                || this.aspectType == AspectType.RATIO)) {
            double dw = this.drawExtent.getWidth();
            double dh = this.drawExtent.getHeight();
            double aspect = this.aspectType == AspectType.RATIO ? this.aspect : 1.0;
            if (aspect <= 0) {
                aspect = 1.0;
            }
            if (dw > 0 && dh > 0 && rect.getWidth() > 0 && rect.getHeight() > 0) {
                double target = dw / dh / aspect;
                double ratio = rect.getWidth() / rect.getHeight();
                if (target > ratio) {
                    double h = rect.getWidth() / target;
                    double delta = rect.getHeight() - h;
                    rect = new Rectangle2D.Double(rect.getX(), rect.getY() + delta / 2,
                            rect.getWidth(), h);
                } else {
                    double w = rect.getHeight() * target;
                    double delta = rect.getWidth() - w;
                    rect = new Rectangle2D.Double(rect.getX() + delta / 2, rect.getY(),
                            w, rect.getHeight());
                }
            }
        }
        return rect;
    }

    /**
     * Clone
     * @return Cloned Plot3DGL
     */
    public Object clone() {
        Axes plot3DGL = new Axes();
        plot3DGL.graphics = this.graphics;
        plot3DGL.angleX = this.angleX;
        plot3DGL.angleY = this.angleY;
        plot3DGL.background = this.background;
        plot3DGL.sampleBuffers = this.sampleBuffers;
        plot3DGL.antialias = this.antialias;
        plot3DGL.boxColor = this.boxColor;
        plot3DGL.boxed = this.boxed;
        plot3DGL.clipPlane = this.clipPlane;
        plot3DGL.displayXY = this.displayXY;
        plot3DGL.displayZ = this.displayZ;
        plot3DGL.manualDpiScale = this.manualDpiScale;
        plot3DGL.surfaceScale = this.surfaceScale;
        plot3DGL.dpiScale = this.dpiScale;
        plot3DGL.drawBase = this.drawBase;
        plot3DGL.drawBoundingBox = this.drawBoundingBox;
        plot3DGL.setDrawExtent((Extent) this.drawExtent.clone());
        plot3DGL.gridLine = this.gridLine;
        plot3DGL.legends = this.legends;
        plot3DGL.hideOnDrag = this.hideOnDrag;
        plot3DGL.lighting = this.lighting;
        plot3DGL.title = this.title;

        return plot3DGL;
    }

    public static void main(String[] args) {

        final GLProfile gp = GLProfile.get(GLProfile.GL2);
        GLCapabilities cap = new GLCapabilities(gp);

        final GLChartPanel gc = new GLChartPanel();
        gc.setSize(400, 400);

        final JFrame frame = new JFrame("JOGL Line");
        frame.add(gc);
        frame.setSize(500, 400);
        frame.setVisible(true);

        //gc.animator_start();
    }

    // </editor-fold>

}
