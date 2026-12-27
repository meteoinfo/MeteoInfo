package org.meteoinfo.chart.jogl;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;
import org.meteoinfo.chart.AspectType;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.ChartText3D;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.common.DataConvert;
import org.meteoinfo.common.MIMath;
import org.meteoinfo.common.XAlign;
import org.meteoinfo.common.YAlign;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.Geometry;
import org.meteoinfo.geometry.GeometryCollection;
import org.meteoinfo.geometry.Polygon;
import org.meteoinfo.geometry.legend.ColorBreak;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.geometry.special.Arc;

import java.awt.Color;
import java.awt.Font;
import java.awt.geom.Arc2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Two dimensional polar axes drawn with OpenGL.
 *
 * <p>
 * The axes maps a circular polar coordinate system onto the plot box. Data
 * graphics added with {@link #addGraphic(Graphic)} are given as
 * (angle, radius) coordinate pairs and are converted to Cartesian coordinates
 * (the same conversion used by
 * {@link org.meteoinfo.chart.plot.PolarPlot}, so the angle is in radians),
 * while {@link Arc} graphics - the wedges created by
 * {@link org.meteoinfo.chart.graphic.GraphicFactory#createPieArcs} - are used
 * directly to draw pie charts. Text graphics (the pie labels) are converted to
 * 3-D chart texts so they can be rendered by the OpenGL axes.
 * </p>
 *
 * <p>
 * The axes always keeps a square, symmetric data range around the origin. This
 * makes one x unit and one y unit equally long on screen (like
 * {@link AspectType#EQUAL}), so circles remain circular. In polar mode the
 * rectangular plot box is replaced by a circular frame, and angular and radial
 * grid lines, tick marks and tick labels are drawn on top of the data. Pie
 * charts are drawn without a frame, like a conventional pie chart. The polar
 * mode is selected automatically: axes that contain pie wedges show a clean pie
 * chart, axes that contain only polar data show the polar frame and labels. Use
 * {@link #setPolarMode(boolean)} to override the automatic choice.
 * </p>
 *
 * @author Yaqiang Wang
 */
public class PieAxes extends Axes {

    // <editor-fold desc="Variables">
    /** Radius of the circular frame, including {@link #bottom}. */
    protected double radius = 1.0;
    /** Inner radius of the polar coordinate system (calm circle of wind roses). */
    protected double bottom = 0.0;
    /** Extra space around the content, as a fraction of the content radius. */
    protected double padding = 0.15;
    /**
     * Explicit polar mode. {@code null} means automatic: pie axes (containing
     * arc graphics) do not show polar ticks, polar plots do.
     */
    protected Boolean polarMode = null;
    /** Whether graphics are converted from (angle, radius) to x/y. */
    protected boolean polarCoordinates = true;
    /** Whether the circular frame is drawn. {@code null} means automatic. */
    protected Boolean drawPolarFrame = null;
    /**
     * Whether short tick marks are drawn around the frame. They are off by
     * default: the polar grid already marks the tick positions.
     */
    protected boolean drawPolarTickLine = false;
    /** Frame color and line width. */
    protected Color frameColor = Color.BLACK;
    protected float frameSize = 1.0f;

    /** Angular (theta) tick locations in degrees and their labels. */
    protected List<Double> thetaTickLocations;
    protected List<String> thetaTickLabels;
    protected Font thetaTickFont = new Font("Arial", Font.PLAIN, 12);
    protected Color thetaTickColor = Color.BLACK;

    /** Radial tick locations and labels. */
    protected boolean radiusTickAuto = true;
    protected List<Double> radiusTickLocations;
    protected List<String> radiusTickLabels;
    protected float radiusTickLabelPos = 22.5f;
    /**
     * Nice radial tick interval selected together with the polar frame, in
     * data radius units (excluding {@link #bottom}).
     */
    protected double radiusTickStep = 0.0;
    protected String radiusTickFormat = "";
    protected Font radiusTickFont = new Font("Arial", Font.PLAIN, 12);
    protected Color radiusTickColor = Color.BLACK;

    /** Number of segments used to tessellate the frame and grid circles. */
    protected int circleSegments = 180;
    // </editor-fold>
    // <editor-fold desc="Constructor">
    /**
     * Constructor
     */
    public PieAxes() {
        super();

        //A polar plot is always planar and needs equal x/y scaling so circles
        //stay circular.
        this.aspectType = AspectType.EQUAL;
        this.transform.setAspectType(AspectType.EQUAL);
        this.auto2D = true;
        this.force2D = Boolean.TRUE;
        this.stretchToFill = false;
        this.boxed = false;
        this.displayXY = true;
        this.displayZ = false;

        //A polar axes shows the polar grid by default; the short tick marks
        //are off because the grid lines already mark the tick positions.
        this.gridLine.setDrawXLine(true);
        this.gridLine.setDrawYLine(true);

        //The rectangular axes are replaced by the circular frame, so hide them
        //to keep the base Axes from drawing its box.
        this.xAxis.setVisible(false);
        this.yAxis.setVisible(false);
        this.zAxis.setVisible(false);

        //Follow the tick style of the standard axes.
        this.thetaTickFont = this.xAxis.getTickLabelFont();
        this.thetaTickColor = this.xAxis.getTickLabelColor() == null
                ? Color.BLACK : this.xAxis.getTickLabelColor();
        this.radiusTickFont = this.yAxis.getTickLabelFont();
        this.radiusTickColor = this.yAxis.getTickLabelColor() == null
                ? Color.BLACK : this.yAxis.getTickLabelColor();

        //Default angular ticks: every 45 degrees.
        this.thetaTickLocations = new ArrayList<>();
        this.thetaTickLabels = new ArrayList<>();
        double angle = 0;
        while (angle < 360) {
            this.thetaTickLocations.add(angle);
            this.thetaTickLabels.add(DataConvert.removeTailingZeros(String.valueOf(angle))
                    + String.valueOf((char) 186));
            angle += 45;
        }

        this.setDrawExtent(new Extent(-1, 1, -1, 1));
    }
    // </editor-fold>
    // <editor-fold desc="Get Set Methods">
    /**
     * Get the circular frame radius (including the inner radius).
     *
     * @return Frame radius
     */
    public double getRadius() {
        return this.radius;
    }

    /**
     * Set the maximum polar radius. The circular frame is drawn at
     * {@code value + bottom}.
     *
     * @param value Maximum data radius
     */
    public void setRadius(double value) {
        if (Double.isNaN(value)) {
            return;
        }
        this.radius = value + this.bottom;
        if (this.radius <= 0) {
            this.radius = 1;
        }
        //An explicit radius selects its own tick interval again.
        this.radiusTickStep = 0;
        super.setDrawExtent(new Extent(-this.radius, this.radius,
                -this.radius, this.radius));
    }

    /**
     * Get the inner radius of the polar coordinate system.
     *
     * @return Inner radius
     */
    public double getBottom() {
        return this.bottom;
    }

    /**
     * Set the inner radius of the polar coordinate system (e.g. the calm wind
     * circle of a wind rose). It is added to the radius of subsequently added
     * polar graphics.
     *
     * @param value Inner radius
     */
    public void setBottom(double value) {
        this.bottom = value;
    }

    /**
     * Get the space reserved around the content, as a fraction of the content
     * radius.
     *
     * @return Padding
     */
    public double getPadding() {
        return this.padding;
    }

    /**
     * Set the space reserved around the content, as a fraction of the content
     * radius. It leaves room for pie labels outside the wedges.
     *
     * @param value Padding
     */
    public void setPadding(double value) {
        this.padding = Math.max(0, value);
    }

    /**
     * Whether polar mode is active. When it is not explicitly set, pie axes
     * (containing {@link Arc} graphics) use pie mode and all other axes use
     * polar mode.
     *
     * @return Polar mode or not
     */
    public boolean isPolarMode() {
        if (this.polarMode != null) {
            return this.polarMode;
        }
        return !this.hasArcGraphics();
    }

    /**
     * Set polar mode explicitly.
     *
     * @param value True for polar ticks and grid, false for a plain pie frame
     */
    public void setPolarMode(boolean value) {
        this.polarMode = value;
    }

    /**
     * Restore the automatic polar/pie mode selection.
     */
    public void setAutoPolarMode() {
        this.polarMode = null;
    }

    /**
     * Whether the mode was set explicitly.
     *
     * @return True when the mode is explicit
     */
    public boolean isAutoPolarMode() {
        return this.polarMode == null;
    }

    /**
     * Whether added graphics are converted from polar (angle, radius) to
     * Cartesian coordinates.
     *
     * @return Convert coordinates or not
     */
    public boolean isPolarCoordinates() {
        return this.polarCoordinates;
    }

    /**
     * Set whether added graphics are converted from polar (angle, radius) to
     * Cartesian coordinates. Arc and text graphics are never converted.
     *
     * @param value Convert coordinates or not
     */
    public void setPolarCoordinates(boolean value) {
        this.polarCoordinates = value;
    }

    /**
     * Whether the circular frame is drawn. When it is not set explicitly the
     * frame is drawn in polar mode only, so pie charts stay clean.
     *
     * @return Draw frame or not
     */
    public boolean isDrawPolarFrame() {
        if (this.drawPolarFrame != null) {
            return this.drawPolarFrame;
        }
        return this.isPolarMode();
    }

    /**
     * Set whether the circular frame is drawn explicitly.
     *
     * @param value Draw frame or not
     */
    public void setDrawPolarFrame(boolean value) {
        this.drawPolarFrame = value;
    }

    /**
     * Restore the automatic frame selection (frame in polar mode only).
     */
    public void setAutoDrawPolarFrame() {
        this.drawPolarFrame = null;
    }

    /**
     * Whether short tick marks are drawn around the frame. Default is
     * {@code false}; the polar grid marks the tick positions instead.
     *
     * @return Draw tick marks or not
     */
    public boolean isDrawPolarTickLine() {
        return this.drawPolarTickLine;
    }

    /**
     * Set whether short tick marks are drawn around the frame.
     *
     * @param value Draw tick marks or not
     */
    public void setDrawPolarTickLine(boolean value) {
        this.drawPolarTickLine = value;
    }

    /**
     * Get the frame color.
     *
     * @return Frame color
     */
    public Color getFrameColor() {
        return this.frameColor;
    }

    /**
     * Set the frame color.
     *
     * @param value Frame color
     */
    public void setFrameColor(Color value) {
        this.frameColor = value;
    }

    /**
     * Get the frame line width.
     *
     * @return Frame line width
     */
    public float getFrameSize() {
        return this.frameSize;
    }

    /**
     * Set the frame line width.
     *
     * @param value Frame line width
     */
    public void setFrameSize(float value) {
        this.frameSize = value;
    }

    /**
     * Get the angular tick font.
     *
     * @return Angular tick font
     */
    public Font getThetaTickFont() {
        return this.thetaTickFont;
    }

    /**
     * Set the angular tick font.
     *
     * @param value Angular tick font
     */
    public void setThetaTickFont(Font value) {
        this.thetaTickFont = value;
    }

    /**
     * Get the angular tick label color.
     *
     * @return Angular tick label color
     */
    public Color getThetaTickColor() {
        return this.thetaTickColor;
    }

    /**
     * Set the angular tick label color.
     *
     * @param value Angular tick label color
     */
    public void setThetaTickColor(Color value) {
        this.thetaTickColor = value;
    }

    /**
     * Get the angular tick locations in degrees.
     *
     * @return Angular tick locations
     */
    public List<Double> getThetaTickLocations() {
        return this.thetaTickLocations;
    }

    /**
     * Set the angular tick locations in degrees.
     *
     * @param value Angular tick locations
     */
    public void setThetaTickLocations(List<Number> value) {
        this.thetaTickLocations = new ArrayList<>();
        for (Number v : value) {
            this.thetaTickLocations.add(v.doubleValue());
        }
        if (this.thetaTickLabels == null || this.thetaTickLabels.size() != value.size()) {
            this.thetaTickLabels = new ArrayList<>();
            for (Number v : value) {
                this.thetaTickLabels.add(DataConvert.removeTailingZeros(
                        String.valueOf(v.floatValue())) + String.valueOf((char) 186));
            }
        }
    }

    /**
     * Get the angular tick labels.
     *
     * @return Angular tick labels
     */
    public List<String> getThetaTickLabels() {
        return this.thetaTickLabels;
    }

    /**
     * Set the angular tick labels.
     *
     * @param value Angular tick labels
     */
    public void setThetaTickLabels(List<String> value) {
        this.thetaTickLabels = value;
    }

    /**
     * Get the angular tick font (alias of {@link #getThetaTickFont()}).
     *
     * @return Angular tick font
     */
    public Font getXTickFont() {
        return this.getThetaTickFont();
    }

    /**
     * Set the angular tick font (alias).
     *
     * @param value Angular tick font
     */
    public void setXTickFont(Font value) {
        this.setThetaTickFont(value);
    }

    /**
     * Get the angular tick label color (alias).
     *
     * @return Angular tick label color
     */
    public Color getXTickColor() {
        return this.getThetaTickColor();
    }

    /**
     * Set the angular tick label color (alias).
     *
     * @param value Angular tick label color
     */
    public void setXTickColor(Color value) {
        this.setThetaTickColor(value);
    }

    /**
     * Get the angular tick locations (alias of
     * {@link #getThetaTickLocations()}).
     *
     * @return Angular tick locations
     */
    public List<Double> getXTickLocations() {
        return this.getThetaTickLocations();
    }

    /**
     * Set the angular tick locations (alias).
     *
     * @param value Angular tick locations
     */
    public void setXTickLocations(List<Number> value) {
        this.setThetaTickLocations(value);
    }

    /**
     * Get the angular tick labels (alias).
     *
     * @return Angular tick labels
     */
    public List<String> getXTickLabels() {
        return this.getThetaTickLabels();
    }

    /**
     * Set the angular tick labels (alias).
     *
     * @param value Angular tick labels
     */
    public void setXTickLabels(List<String> value) {
        this.setThetaTickLabels(value);
    }

    /**
     * Get the radial tick font.
     *
     * @return Radial tick font
     */
    public Font getRadiusTickFont() {
        return this.radiusTickFont;
    }

    /**
     * Set the radial tick font.
     *
     * @param value Radial tick font
     */
    public void setRadiusTickFont(Font value) {
        this.radiusTickFont = value;
    }

    /**
     * Get the radial tick label color.
     *
     * @return Radial tick label color
     */
    public Color getRadiusTickColor() {
        return this.radiusTickColor;
    }

    /**
     * Set the radial tick label color.
     *
     * @param value Radial tick label color
     */
    public void setRadiusTickColor(Color value) {
        this.radiusTickColor = value;
    }

    /**
     * Get the radial tick locations. When no locations were set they are
     * generated from the frame radius.
     *
     * @return Radial tick locations
     */
    public List<Double> getRadiusTickLocations() {
        if (this.radiusTickAuto || this.radiusTickLocations == null) {
            this.radiusTickLocations = this.getRadiusTickValues();
        }
        return this.radiusTickLocations;
    }

    /**
     * Set the radial tick locations.
     *
     * @param value Radial tick locations
     */
    public void setRadiusTickLocations(List<Number> value) {
        this.radiusTickLocations = new ArrayList<>();
        for (Number v : value) {
            this.radiusTickLocations.add(v.doubleValue());
        }
        this.radiusTickAuto = false;
    }

    /**
     * Get the radial tick labels.
     *
     * @return Radial tick labels
     */
    public List<String> getRadiusTickLabels() {
        return this.radiusTickLabels;
    }

    /**
     * Set the radial tick labels.
     *
     * @param value Radial tick labels
     */
    public void setRadiusTickLabels(List<String> value) {
        this.radiusTickLabels = value;
        this.radiusTickAuto = false;
    }

    /**
     * Get the angle (degrees) at which the radial tick labels are drawn.
     *
     * @return Radial tick label position
     */
    public float getRadiusTickLabelPos() {
        return this.radiusTickLabelPos;
    }

    /**
     * Set the angle (degrees) at which the radial tick labels are drawn.
     *
     * @param value Radial tick label position
     */
    public void setRadiusTickLabelPos(float value) {
        this.radiusTickLabelPos = value;
    }

    /**
     * Get the radial tick format. An empty string uses the numeric value,
     * {@code "%"} formats the value as a percentage.
     *
     * @return Radial tick format
     */
    public String getRadiusTickFormat() {
        return this.radiusTickFormat;
    }

    /**
     * Set the radial tick format.
     *
     * @param value Radial tick format
     */
    public void setRadiusTickFormat(String value) {
        this.radiusTickFormat = value;
    }

    /**
     * Get the radial tick font (alias).
     *
     * @return Radial tick font
     */
    public Font getYTickFont() {
        return this.getRadiusTickFont();
    }

    /**
     * Set the radial tick font (alias).
     *
     * @param value Radial tick font
     */
    public void setYTickFont(Font value) {
        this.setRadiusTickFont(value);
    }

    /**
     * Get the radial tick label color (alias).
     *
     * @return Radial tick label color
     */
    public Color getYTickColor() {
        return this.getRadiusTickColor();
    }

    /**
     * Set the radial tick label color (alias).
     *
     * @param value Radial tick label color
     */
    public void setYTickColor(Color value) {
        this.setRadiusTickColor(value);
    }

    /**
     * Get the radial tick locations (alias).
     *
     * @return Radial tick locations
     */
    public List<Double> getYTickLocations() {
        return this.getRadiusTickLocations();
    }

    /**
     * Set the radial tick locations (alias).
     *
     * @param value Radial tick locations
     */
    public void setYTickLocations(List<Number> value) {
        this.setRadiusTickLocations(value);
    }

    /**
     * Get the radial tick labels (alias).
     *
     * @return Radial tick labels
     */
    public List<String> getYTickLabels() {
        return this.getRadiusTickLabels();
    }

    /**
     * Set the radial tick labels (alias).
     *
     * @param value Radial tick labels
     */
    public void setYTickLabels(List<String> value) {
        this.setRadiusTickLabels(value);
    }

    /**
     * Get the radial tick label position (alias).
     *
     * @return Radial tick label position
     */
    public float getYTickLabelPos() {
        return this.getRadiusTickLabelPos();
    }

    /**
     * Set the radial tick label position (alias).
     *
     * @param value Radial tick label position
     */
    public void setYTickLabelPos(float value) {
        this.setRadiusTickLabelPos(value);
    }

    /**
     * Get the radial tick format (alias).
     *
     * @return Radial tick format
     */
    public String getYTickFormat() {
        return this.getRadiusTickFormat();
    }

    /**
     * Set the radial tick format (alias).
     *
     * @param value Radial tick format
     */
    public void setYTickFormat(String value) {
        this.setRadiusTickFormat(value);
    }

    /**
     * Get the number of segments used to tessellate the frame and grid
     * circles.
     *
     * @return Circle segments
     */
    public int getCircleSegments() {
        return this.circleSegments;
    }

    /**
     * Set the number of segments used to tessellate the frame and grid
     * circles.
     *
     * @param value Circle segments
     */
    public void setCircleSegments(int value) {
        this.circleSegments = Math.max(12, value);
    }

    /**
     * Set the axis tick font. The polar tick fonts follow the standard axes
     * tick font.
     *
     * @param font Font
     */
    @Override
    public void setAxisTickFont(Font font) {
        super.setAxisTickFont(font);
        this.thetaTickFont = font;
        this.radiusTickFont = font;
    }
    // </editor-fold>
    // <editor-fold desc="Methods">
    /**
     * Add a graphic. Polar data graphics are converted from (angle, radius) to
     * Cartesian coordinates, pie labels are converted to 3-D chart texts, and
     * the axes range is kept square and symmetric.
     *
     * @param graphic Graphic
     */
    @Override
    public void addGraphic(Graphic graphic) {
        Graphic g = this.prepareGraphic(graphic);
        g.doTransform();
        this.graphics.add(g);
        this.updatePieExtent();
    }

    /**
     * Add a graphic at an index.
     *
     * @param index Index
     * @param graphic Graphic
     */
    @Override
    public void addGraphic(int index, Graphic graphic) {
        Graphic g = this.prepareGraphic(graphic);
        g.doTransform();
        this.graphics.add(index, g);
        this.updatePieExtent();
    }

    /**
     * Add the graphic collections returned by
     * {@link org.meteoinfo.chart.graphic.GraphicFactory#createPieArcs}. The
     * first collection holds the pie wedges, the following ones hold the
     * labels and percentages.
     *
     * @param graphics Pie graphic collections
     */
    public void addPie(GraphicCollection... graphics) {
        for (GraphicCollection gc : graphics) {
            if (gc != null && gc.getNumGraphics() > 0) {
                this.addGraphic(gc);
            }
        }
    }

    /**
     * Prepare a graphic for the pie/polar axes. Pie wedges are left untouched,
     * polar data coordinates are converted to Cartesian coordinates, and plain
     * chart texts are converted to 3-D chart texts.
     *
     * @param graphic Graphic
     * @return Prepared graphic
     */
    private Graphic prepareGraphic(Graphic graphic) {
        if (graphic instanceof GraphicCollection) {
            GraphicCollection gc = (GraphicCollection) graphic;
            for (Graphic child : gc.getGraphics()) {
                this.prepareGraphic(child);
            }
            gc.updateExtent();
            return gc;
        }

        Geometry geometry = graphic.getGeometry();
        if (geometry == null) {
            return graphic;
        }
        if (geometry instanceof ChartText) {
            //The OpenGL axes renders ChartText3D geometries only.
            if (!(geometry instanceof ChartText3D)) {
                graphic.setGeometry(toChartText3D((ChartText) geometry));
            }
        } else if (this.polarCoordinates && !(geometry instanceof Arc)) {
            this.polarToCartesian(geometry);
        }
        return graphic;
    }

    /**
     * Convert the coordinates of a geometry from (angle, radius) to x/y. The
     * coordinates are modified in place, so multipolygons and polygons keep
     * their internal structure.
     *
     * @param geometry Geometry
     */
    private void polarToCartesian(Geometry geometry) {
        List<Coordinate> coordinates = geometry.getCoordinates();
        if (coordinates == null || coordinates.isEmpty()) {
            return;
        }
        for (Coordinate p : coordinates) {
            if (p == null) {
                continue;
            }
            double[] xy = MIMath.polarToCartesian(p.x, p.y + this.bottom);
            p.x = xy[0];
            p.y = xy[1];
        }
        updateGeometryExtents(geometry);
    }

    /**
     * Recompute the cached extent of a geometry and all its children after the
     * coordinates were modified in place.
     *
     * @param geometry Geometry
     */
    private static void updateGeometryExtents(Geometry geometry) {
        if (geometry instanceof Polygon) {
            //A polygon caches the extents of its rings, so they have to be
            //refreshed before the polygon extent is recomputed.
            Polygon polygon = (Polygon) geometry;
            if (polygon.getExteriorRing() != null) {
                polygon.getExteriorRing().updateExtent();
            }
            for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
                polygon.getInteriorRingN(i).updateExtent();
            }
        } else if (geometry instanceof GeometryCollection) {
            for (Geometry child : ((GeometryCollection) geometry).getGeometries()) {
                updateGeometryExtents(child);
            }
        }
        geometry.updateExtent();
    }

    /**
     * Copy a chart text to a 3-D chart text so the OpenGL renderer can draw
     * it.
     *
     * @param text Chart text
     * @return 3-D chart text
     */
    private static ChartText3D toChartText3D(ChartText text) {
        ChartText3D text3D = new ChartText3D();
        text3D.setTexts(text.getTexts() == null
                ? new ArrayList<String>() : new ArrayList<>(text.getTexts()));
        text3D.setFont(text.getFont());
        text3D.setColor(text.getColor());
        text3D.setXAlign(text.getXAlign());
        text3D.setYAlign(text.getYAlign());
        text3D.setAngle(text.getAngle());
        text3D.setXShift(text.getXShift());
        text3D.setYShift(text.getYShift());
        text3D.setLineSpace(text.getLineSpace());
        text3D.setGap(text.getGap());
        text3D.setBackground(text.getBackground());
        text3D.setFill(text.isFill());
        text3D.setDrawNeatline(text.isDrawNeatline());
        text3D.setNeatlineColor(text.getNeatlineColor());
        text3D.setNeatlineSize(text.getNeatlineSize());
        text3D.setUseExternalFont(text.isUseExternalFont());
        text3D.setPoint(text.getX(), text.getY());
        return text3D;
    }

    /**
     * Recompute the graphic extent and keep the axes range square and
     * symmetric around the origin. Extra padding is added for pie labels that
     * were added as separate text graphics.
     */
    private void updatePieExtent() {
        Extent extent = this.graphics.getExtent();
        if (extent == null) {
            return;
        }
        extent = (Extent) extent.clone();
        extent.asNonZero();
        this.graphicExtent = extent;

        if (this.fixExtent) {
            return;
        }

        double content = this.contentRadius(this.graphics);
        if (content > 0) {
            if (this.isPolarMode()) {
                //The radial scale is measured from the inner circle
                //(bottom), so the innermost value is 0. When the data maximum
                //already sits on a tick, one extra interval of headroom is
                //added: data max 2.985 with step 1 gives a frame at data
                //radius 4 (display radius 5).
                double maxData = Math.max(0, content - this.bottom);
                double step = niceStep(maxData, 5);
                double top = Math.ceil(maxData / step) * step;
                double frameData = top;
                if (top - maxData <= step * 0.1) {
                    frameData = top + step;
                }
                this.radiusTickStep = step;
                this.radius = this.bottom + roundTickValue(frameData, step);
            } else {
                //Pie charts keep their data radius.
                this.radius = content;
                this.radiusTickStep = 0;
            }
        }
        double bound = maxAbs(extent);
        double outer = Math.max(this.radius, bound);
        if (outer <= 0 || Double.isNaN(outer)) {
            outer = 1;
        }
        outer *= 1.0 + this.padding;
        super.setDrawExtent(new Extent(-outer, outer, -outer, outer));
    }

    /**
     * Set the draw extent. The extent is made square and symmetric around the
     * origin, so polar plots are never distorted.
     *
     * @param extent Extent
     */
    @Override
    public void setDrawExtent(Extent extent) {
        double max = maxAbs(extent);
        if (max <= 0 || Double.isNaN(max)) {
            max = 1;
        }
        this.radius = max;
        this.radiusTickStep = 0;
        super.setDrawExtent(new Extent(-max, max, -max, max));
    }

    /**
     * Get the maximum radius of the data content of a graphic.
     *
     * @param graphic Graphic
     * @return Content radius
     */
    private double contentRadius(Graphic graphic) {
        if (graphic instanceof GraphicCollection) {
            double r = 0;
            for (Graphic child : ((GraphicCollection) graphic).getGraphics()) {
                r = Math.max(r, this.contentRadius(child));
            }
            return r;
        }
        Geometry shape = graphic.getGeometry();
        if (shape == null || shape instanceof ChartText) {
            return 0;
        }
        if (shape instanceof Arc) {
            //The exploded wedges are offset from the center; the frame follows
            //the pie radius, not the offset of a single wedge.
            Arc arc = (Arc) shape;
            Coordinate center = arc.getCenter();
            double a = arc.getA();
            double b = arc.getB();
            return Math.max(Math.hypot(center.x, center.y), Math.max(a, b));
        }
        List<Coordinate> coordinates = shape.getCoordinates();
        if (coordinates == null) {
            return 0;
        }
        double r = 0;
        for (Coordinate p : coordinates) {
            if (p == null || Double.isNaN(p.x) || Double.isNaN(p.y)) {
                continue;
            }
            r = Math.max(r, Math.hypot(p.x, p.y));
        }
        return r;
    }

    /**
     * Get the maximum absolute value of a planar extent.
     *
     * @param extent Extent
     * @return Maximum absolute x/y bound
     */
    private static double maxAbs(Extent extent) {
        if (extent == null) {
            return 0;
        }
        double max = Math.max(Math.abs(extent.minX), Math.abs(extent.maxX));
        max = Math.max(max, Math.abs(extent.minY));
        max = Math.max(max, Math.abs(extent.maxY));
        return Double.isNaN(max) ? 0 : max;
    }

    /**
     * Whether any graphic of the axes is a pie wedge.
     *
     * @return Contains arc graphics or not
     */
    private boolean hasArcGraphics() {
        for (Graphic graphic : this.graphics.getGraphics()) {
            if (hasArcGraphic(graphic)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasArcGraphic(Graphic graphic) {
        if (graphic instanceof GraphicCollection) {
            for (Graphic child : ((GraphicCollection) graphic).getGraphics()) {
                if (hasArcGraphic(child)) {
                    return true;
                }
            }
            return false;
        }
        return graphic.getGeometry() instanceof Arc;
    }

    /**
     * Draw the (circular) axes background.
     *
     * @param gl GL context
     */
    /**
     * The polar/pie background is the circle filled by drawBase; the
     * rectangular axes area is not filled (white outside the circle).
     *
     * @param gl GL context
     */
    @Override
    protected void drawBackground(GL2 gl) {
        //No rectangular background: drawBase fills the polar circle
    }

    @Override
    protected void drawBase(GL2 gl) {
        if (this.background == null || this.radius <= 0) {
            return;
        }
        float[] rgba = this.background.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glDisable(GL.GL_DEPTH_TEST);
        float z = this.transform.zRender(this.axesExtent.minZ);
        float cx = this.transform.xRender(0);
        float cy = this.transform.yRender(0);
        gl.glBegin(GL2.GL_TRIANGLE_FAN);
        gl.glVertex3f(cx, cy, z);
        for (int i = 0; i <= this.circleSegments; i++) {
            double angle = 2.0 * Math.PI * i / this.circleSegments;
            gl.glVertex3f(this.transform.xRender(this.radius * Math.cos(angle)),
                    this.transform.yRender(this.radius * Math.sin(angle)), z);
        }
        gl.glEnd();
        gl.glEnable(GL.GL_DEPTH_TEST);
    }

    /**
     * There is no rectangular plot box for polar and pie axes.
     *
     * @param gl GL context
     */
    @Override
    protected void drawBox(GL2 gl) {
        //No rectangular box
    }

    /**
     * Draw the polar grid: radial spokes for every angular tick and
     * concentric circles for every radial tick. The grid is enabled by
     * default and is a polar decoration - it is not drawn for pie charts.
     *
     * @param gl GL context
     */
    @Override
    protected void drawXYGridLine(GL2 gl) {
        if (!this.displayXY || !this.isPolarMode()) {
            return;
        }
        org.meteoinfo.chart.GridLine gridLine = this.getGridLine();
        if (!gridLine.isDrawXLine() && !gridLine.isDrawYLine()) {
            return;
        }
        float[] rgba = gridLine.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, gridLine.getSize()) * this.dpiScale);
        float z = this.transform.zRender(this.axesExtent.minZ);

        //Radial spokes
        if (gridLine.isDrawXLine() && this.thetaTickLocations != null) {
            gl.glBegin(GL2.GL_LINES);
            for (Double angle : this.thetaTickLocations) {
                if (angle == null || Double.isNaN(angle)) {
                    continue;
                }
                double rad = Math.toRadians(angle);
                double cos = Math.cos(rad);
                double sin = Math.sin(rad);
                gl.glVertex3f(this.transform.xRender(this.bottom * cos),
                        this.transform.yRender(this.bottom * sin), z);
                gl.glVertex3f(this.transform.xRender(this.radius * cos),
                        this.transform.yRender(this.radius * sin), z);
            }
            gl.glEnd();
        }

        //Concentric circles
        if (gridLine.isDrawYLine()) {
            for (Double value : this.getRadiusTickValues()) {
                if (value == null || value < 0) {
                    continue;
                }
                double r = this.bottom + value;
                if (r <= 0 || r >= this.radius) {
                    continue;
                }
                this.drawCircle(gl, r, z);
            }
        }
    }

    /**
     * Draw the circular frame and, in polar mode, the angular and radial tick
     * marks and labels.
     *
     * @param gl GL context
     */
    @Override
    protected void drawAxis(GL2 gl) {
        if (!this.displayXY) {
            return;
        }
        gl.glDepthFunc(GL.GL_ALWAYS);
        float z = this.transform.zRender(this.axesExtent.minZ);

        if (this.isDrawPolarFrame()) {
            float[] rgba = this.frameColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, this.frameSize) * this.dpiScale);
            this.drawCircle(gl, this.radius, z);
        }

        if (this.isPolarMode()) {
            this.drawThetaTicks(gl, z);
            this.drawRadiusTicks(gl, z);
        }

        gl.glDepthFunc(GL2.GL_LEQUAL);
    }

    /**
     * Draw the angular tick labels around the frame. Short tick marks are
     * optional and off by default; the polar grid already marks the angular
     * positions.
     *
     * @param gl GL context
     * @param z Z coordinate in render space
     */
    private void drawThetaTicks(GL2 gl, float z) {
        if (this.thetaTickLocations == null || this.thetaTickLocations.isEmpty()) {
            return;
        }
        double tickLength = Math.max(this.radius * 0.02, 1.0e-6);
        for (int i = 0; i < this.thetaTickLocations.size(); i++) {
            Double angle = this.thetaTickLocations.get(i);
            if (angle == null || Double.isNaN(angle)) {
                continue;
            }
            double rad = Math.toRadians(angle);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);

            //Optional short tick mark
            if (this.drawPolarTickLine) {
                float[] rgba = this.frameColor.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(Math.max(1.0f, this.frameSize) * this.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(this.transform.xRender(this.radius * cos),
                        this.transform.yRender(this.radius * sin), z);
                gl.glVertex3f(this.transform.xRender((this.radius + tickLength) * cos),
                        this.transform.yRender((this.radius + tickLength) * sin), z);
                gl.glEnd();
            }

            //Tick label
            String label = this.getThetaTickLabel(i);
            if (label == null || label.isEmpty()) {
                continue;
            }
            XAlign xAlign;
            YAlign yAlign;
            if (Math.abs(cos) < 0.1) {
                xAlign = XAlign.CENTER;
            } else {
                xAlign = cos > 0 ? XAlign.LEFT : XAlign.RIGHT;
            }
            if (Math.abs(sin) < 0.1) {
                yAlign = YAlign.CENTER;
            } else {
                yAlign = sin > 0 ? YAlign.BOTTOM : YAlign.TOP;
            }
            double r = this.radius + tickLength * (this.drawPolarTickLine ? 2.5 : 1.2);
            this.drawString(gl, label, this.thetaTickFont, this.thetaTickColor,
                    this.transform.xRender(r * cos), this.transform.yRender(r * sin),
                    z, xAlign, yAlign);
        }
    }

    /**
     * Draw the radial tick labels along the configured label angle.
     *
     * @param gl GL context
     * @param z Z coordinate in render space
     */
    private void drawRadiusTicks(GL2 gl, float z) {
        List<Double> values = this.getRadiusTickValues();
        if (values == null || values.isEmpty()) {
            return;
        }
        double rad = Math.toRadians(this.radiusTickLabelPos);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        //Shift the labels a few pixels outward so the grid line/circle does
        //not run through the text (especially the outermost tick on the frame).
        float shift = 5.0f * this.dpiScale;
        float xShift = (float) (cos * shift);
        float yShift = (float) (sin * shift);
        for (int i = 0; i < values.size(); i++) {
            Double value = values.get(i);
            //The innermost circle is the zero level. Its label is omitted like
            //in a conventional polar chart, so the first visible label (1) is
            //drawn on the second circle.
            if (value == null || value <= 0) {
                continue;
            }
            double r = this.bottom + value;
            if (r > this.radius + 1.0e-9) {
                continue;
            }
            String label = this.getRadiusTickLabel(i, value);
            if (label == null || label.isEmpty()) {
                continue;
            }
            this.drawString(gl, label, this.radiusTickFont, this.radiusTickColor,
                    this.transform.xRender(r * cos), this.transform.yRender(r * sin),
                    z, XAlign.CENTER, YAlign.CENTER, xShift, yShift);
        }
    }

    /**
     * Get the label of an angular tick.
     *
     * @param index Tick index
     * @return Tick label
     */
    private String getThetaTickLabel(int index) {
        if (this.thetaTickLabels != null && index < this.thetaTickLabels.size()) {
            return this.thetaTickLabels.get(index);
        }
        double angle = this.thetaTickLocations.get(index);
        return DataConvert.removeTailingZeros(String.valueOf((float) angle))
                + String.valueOf((char) 186);
    }

    /**
     * Get the label of a radial tick.
     *
     * @param index Tick index
     * @param value Tick value
     * @return Tick label
     */
    private String getRadiusTickLabel(int index, double value) {
        if (this.radiusTickLabels != null && index < this.radiusTickLabels.size()) {
            return this.radiusTickLabels.get(index);
        }
        if ("%".equals(this.radiusTickFormat)) {
            double pct = Math.round(value * 100.0 * 1.0e6) / 1.0e6;
            return DataConvert.removeTailingZeros(String.valueOf(pct)) + "%";
        }
        return DataConvert.removeTailingZeros(String.valueOf(value));
    }

    /**
     * Get the radial tick values, generated from the frame radius when no
     * explicit locations were set. The values are data radii measured from the
     * inner circle, so the innermost value is 0; its circle is drawn at
     * {@code bottom} and the labels of the other values are placed at
     * {@code bottom + value}.
     * <p>
     * The interval is a "nice" value (1, 2, 2.5 or 5 times a power of ten).
     * With {@code bottom=1} and a data maximum of about 3 the values are
     * 0, 1, 2, 3, 4: the frame gets one interval of headroom and its label is
     * 4, while the inner circle is 0.
     * </p>
     *
     * @return Radial tick values
     */
    public List<Double> getRadiusTickValues() {
        if (!this.radiusTickAuto && this.radiusTickLocations != null) {
            return this.radiusTickLocations;
        }
        double max = Math.max(0, this.radius - this.bottom);
        List<Double> values = new ArrayList<>();
        if (max < 0 || Double.isNaN(max)) {
            return values;
        }
        double step = this.radiusTickStep > 0
                ? this.radiusTickStep : niceStep(max, 5);
        int n1 = (int) Math.floor(max / step + 1.0e-9);
        for (int i = 0; i <= n1; i++) {
            double v = roundTickValue(i * step, step);
            if (v <= max + 1.0e-9) {
                values.add(v);
            }
        }
        if (values.isEmpty()) {
            values.add(0.0);
        }
        return values;
    }

    /**
     * Get a "nice" tick interval for a range: 1, 2, 2.5 or 5 times a power of
     * ten, choosing about {@code target} intervals.
     *
     * @param range Axis range
     * @param target Target number of intervals
     * @return Tick interval
     */
    private static double niceStep(double range, int target) {
        if (range <= 0 || Double.isNaN(range) || target <= 0) {
            return 1;
        }
        double raw = range / target;
        double exp = Math.floor(Math.log10(raw));
        double base = Math.pow(10, exp);
        double f = raw / base;
        double nice;
        if (f <= 1.0) {
            nice = 1.0;
        } else if (f <= 2.0) {
            nice = 2.0;
        } else if (f <= 2.5) {
            nice = 2.5;
        } else if (f <= 5.0) {
            nice = 5.0;
        } else {
            nice = 10.0;
        }
        return nice * base;
    }

    /**
     * Round a tick value to the precision of its step, so floating point
     * accumulation does not produce labels like 60.00000000000001.
     *
     * @param value Tick value
     * @param step Tick interval
     * @return Rounded tick value
     */
    private static double roundTickValue(double value, double step) {
        if (step <= 0 || Double.isNaN(step) || Double.isInfinite(step)) {
            return value;
        }
        double digits = Math.max(0, Math.ceil(-Math.log10(step)) + 2);
        double factor = Math.pow(10, digits);
        return Math.round(value * factor) / factor;
    }

    /**
     * Draw a circle in data coordinates.
     *
     * @param gl GL context
     * @param r Circle radius
     * @param z Z coordinate in render space
     */
    private void drawCircle(GL2 gl, double r, float z) {
        if (r <= 0) {
            return;
        }
        int segments = Math.max(36, this.circleSegments);
        gl.glBegin(GL2.GL_LINE_LOOP);
        for (int i = 0; i < segments; i++) {
            double angle = 2.0 * Math.PI * i / segments;
            gl.glVertex3f(this.transform.xRender(r * Math.cos(angle)),
                    this.transform.yRender(r * Math.sin(angle)), z);
        }
        gl.glEnd();
    }

    /**
     * Draw a graphic. Donut pie wedges (arcs with a wedge width) are drawn as
     * an annulus here, chart texts are drawn without the data area clipping
     * rectangle that would cut off pie labels outside the wedges, and all other
     * graphics use the standard Axes renderer.
     *
     * @param gl GL context
     * @param graphic Graphic
     */
    @Override
    protected void drawGraphic(GL2 gl, Graphic graphic) {
        Geometry geometry = graphic.getGeometry();
        if (geometry instanceof Arc) {
            Arc arc = (Arc) geometry;
            Float wedgeWidth = arc.getWedgeWidth();
            if (wedgeWidth != null && wedgeWidth > 0
                    && arc.getClosure() == Arc2D.PIE) {
                this.drawDonutArc(gl, graphic, arc);
                return;
            }
        } else if (geometry instanceof ChartText3D) {
            this.drawTextGraphic(gl, (ChartText3D) geometry);
            return;
        }
        super.drawGraphic(gl, graphic);
    }

    /**
     * Draw a chart text. The standard 2-D path clips text to the axes position
     * rectangle; pie labels are placed just outside the wedges and must stay
     * visible, so they are drawn directly.
     *
     * @param gl GL context
     * @param text Chart text
     */
    private void drawTextGraphic(GL2 gl, ChartText3D text) {
        boolean clip = this.clipPlane;
        if (clip) {
            this.disableClipPlane(gl);
        }
        gl.glDepthFunc(GL.GL_ALWAYS);
        this.drawString(gl, text, (float) text.getX(), (float) text.getY(),
                (float) text.getZ(), text.getXAlign(), text.getYAlign(),
                text.getAngle());
        gl.glDepthFunc(GL2.GL_LEQUAL);
        if (clip) {
            this.enableClipPlane(gl);
        }
    }

    /**
     * Draw a pie wedge with an inner radius (donut chart).
     *
     * @param gl GL context
     * @param graphic Arc graphic
     * @param arc Arc geometry
     */
    private void drawDonutArc(GL2 gl, Graphic graphic, Arc arc) {
        double a = arc.getA();
        double b = arc.getB();
        if (a <= 0 || b <= 0) {
            return;
        }
        float startAngle = arc.getStartAngle();
        float sweepAngle = arc.getSweepAngle();
        if (sweepAngle == 0) {
            return;
        }
        double wedgeWidth = arc.getWedgeWidth();
        double ai = Math.max(a - wedgeWidth, 0);
        double bi = Math.max(b - wedgeWidth, 0);
        if (ai <= 0 || bi <= 0) {
            //The hole is not smaller than the wedge: fall back to a full pie
            super.drawGraphic(gl, graphic);
            return;
        }

        int segments = Math.max(2, (int) Math.ceil(Math.abs(sweepAngle) / 2.0));
        if (segments > 720) {
            segments = 720;
        }
        Coordinate center = arc.getCenter();
        double rotation = Math.toRadians(arc.getAngle());
        double cosR = Math.cos(rotation);
        double sinR = Math.sin(rotation);
        double zValue = Double.isNaN(center.z) ? 0.0 : center.z;
        float z = this.transform.zRender(zValue);

        double[][] outer = new double[segments + 1][2];
        double[][] inner = new double[segments + 1][2];
        for (int i = 0; i <= segments; i++) {
            double theta = Math.toRadians(startAngle + (double) sweepAngle * i / segments);
            double cos = Math.cos(theta);
            double sin = Math.sin(theta);
            double px = a * cos;
            double py = b * sin;
            outer[i][0] = center.x + px * cosR - py * sinR;
            outer[i][1] = center.y + px * sinR + py * cosR;
            px = ai * cos;
            py = bi * sin;
            inner[i][0] = center.x + px * cosR - py * sinR;
            inner[i][1] = center.y + px * sinR + py * cosR;
        }

        ColorBreak cb = graphic.getLegendBreak();
        PolygonBreak pb = cb instanceof PolygonBreak ? (PolygonBreak) cb : null;

        //Fill the annulus
        if (pb == null || pb.isDrawFill()) {
            Color fillColor = cb != null && cb.getColor() != null ? cb.getColor() : Color.CYAN;
            float[] rgba = fillColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glBegin(GL2.GL_QUAD_STRIP);
            for (int i = 0; i <= segments; i++) {
                gl.glVertex3f(this.transform.xRender(outer[i][0]),
                        this.transform.yRender(outer[i][1]), z);
                gl.glVertex3f(this.transform.xRender(inner[i][0]),
                        this.transform.yRender(inner[i][1]), z);
            }
            gl.glEnd();
        }

        //Outline the outer arc, the inner arc and the two radial edges
        if (pb == null || pb.isDrawOutline()) {
            Color outlineColor = pb != null && pb.getOutlineColor() != null
                    ? pb.getOutlineColor() : Color.BLACK;
            float[] rgba = outlineColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, pb != null ? pb.getOutlineSize() : 1.0f)
                    * this.dpiScale);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i <= segments; i++) {
                gl.glVertex3f(this.transform.xRender(outer[i][0]),
                        this.transform.yRender(outer[i][1]), z);
            }
            gl.glEnd();
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i <= segments; i++) {
                gl.glVertex3f(this.transform.xRender(inner[i][0]),
                        this.transform.yRender(inner[i][1]), z);
            }
            gl.glEnd();
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(this.transform.xRender(outer[0][0]),
                    this.transform.yRender(outer[0][1]), z);
            gl.glVertex3f(this.transform.xRender(inner[0][0]),
                    this.transform.yRender(inner[0][1]), z);
            gl.glVertex3f(this.transform.xRender(outer[segments][0]),
                    this.transform.yRender(outer[segments][1]), z);
            gl.glVertex3f(this.transform.xRender(inner[segments][0]),
                    this.transform.yRender(inner[segments][1]), z);
            gl.glEnd();
        }
    }
    // </editor-fold>
}
