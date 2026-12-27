package org.meteoinfo.chart.jogl;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;
import org.joml.Vector3f;
import org.joml.Vector2f;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.GridLabelPosition;
import java.awt.Color;
import java.awt.Font;
import org.meteoinfo.chart.axis.Axis;
import org.meteoinfo.chart.axis.LonLatAxis;
import org.meteoinfo.projection.GridLabel;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.chart.graphic.GraphicProjectionUtil;
import org.meteoinfo.chart.geo.MapGridLine;
import org.meteoinfo.chart.geo.MapGridLine3D;
import org.meteoinfo.common.*;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.geometry.Polygon;
import org.meteoinfo.geometry.MultiPolygon;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Point;
import org.meteoinfo.projection.ProjectionUtil;
import org.meteoinfo.projection.ProjectionInfo;
import org.meteoinfo.projection.Reproject;
import org.meteoinfo.projection.KnownCoordinateSystems;

import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.ArrayList;

public class MapAxes extends Axes {
    private ProjectionInfo projInfo;
    private Graphic boundary;

    /**
     * Constructor
     */
    public MapAxes() {
        this(ProjectionInfo.LONG_LAT);
    }

    /**
     * Constructor
     * @param projInfo Projection info
     */
    public MapAxes(ProjectionInfo projInfo) {
        super();
        //3-D map axes use aspect='xy_equal' by default, which pads the x-y
        //extent to equal units (a square footprint in the data cube). Keep the
        //normal axes behaviour and stretch the projected box to fill the axes
        //area; otherwise the box stays a small cube in the middle of the area
        //and the x-y plane looks tiny compared with the z axis.
        this.stretchToFill = true;
        this.gridLine = new MapGridLine3D();
        this.projInfo = projInfo;
        this.updateAxisTypes();
        this.updateBoundary();
        updateExtent();
    }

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
        if (!projInfo.isLonLat())
            ((MapGridLine3D) this.gridLine).setProjInfo(projInfo);
        this.updateAxisTypes();
        this.updateBoundary();
    }

    /**
     * A projected map that only holds map layers (which do not contribute to
     * the automatic range) shows its whole projection domain, so e.g. the
     * polar areas of a geostationary disc are not cut: the graphics extent is
     * extended by the projection boundary extent.
     */
    @Override
    protected Extent adjustAutoExtent(Extent extent) {
        if (this.graphics.getExtentGraphicNum() == 0 && this.boundary != null) {
            Extent be = this.boundary.getExtent();
            double ew = extent.maxX - extent.minX;
            double eh = extent.maxY - extent.minY;
            double bw = be.maxX - be.minX;
            double bh = be.maxY - be.minY;
            //The map layers cover (nearly) the whole projection domain (a world
            //map): show the complete domain so its edges (e.g. the polar areas
            //of a geostationary disc) are not cut. A regional layer keeps its
            //own extent (e.g. a regional map is not zoomed out to the world).
            if (ew >= bw * 0.8 && eh >= bh * 0.8) {
                extent = new Extent(Math.min(extent.minX, be.minX),
                        Math.max(extent.maxX, be.maxX),
                        Math.min(extent.minY, be.minY),
                        Math.max(extent.maxY, be.maxY));
            }
        }
        return extent;
    }

    /**
     * Set the projection boundary graphic: the outline of the projected domain
     * (e.g. the fan of a conic projection), drawn like the 2D map plot does.
     */
    private void updateBoundary() {
        if (this.projInfo == null || this.projInfo.getBoundary() == null) {
            this.boundary = null;
            return;
        }
        PolygonBreak pb = new PolygonBreak();
        pb.setOutlineSize(1.5f);
        pb.setDrawFill(false);
        this.boundary = new Graphic(this.projInfo.getBoundary(), pb);
    }

    /**
     * Get the projection boundary graphic.
     * @return Boundary graphic
     */
    public Graphic getBoundary() {
        return this.boundary;
    }

    /**
     * Convert a data coordinate to the geographic position (lon/lat) for the
     * web map tiles.
     */
    @Override
    protected Coordinate getWebMapGeoPosition(Coordinate dataPosition) {
        if (this.projInfo.isLonLat()) {
            return dataPosition;
        }
        return Reproject.reprojectPoint(dataPosition, this.projInfo,
                KnownCoordinateSystems.geographic.world.WGS1984);
    }

    /**
     * Project a geographic position (lon/lat) to the axes data coordinate.
     */
    @Override
    protected Coordinate getWebMapDataPosition(Coordinate geoPosition) {
        if (this.projInfo.isLonLat()) {
            return geoPosition;
        }
        return Reproject.reprojectPoint(geoPosition,
                KnownCoordinateSystems.geographic.world.WGS1984, this.projInfo);
    }

    /**
     * Set the projection boundary graphic.
     * @param value Boundary graphic
     */
    public void setBoundary(Graphic value) {
        this.boundary = value;
    }

    /**
     * Set the projection boundary properties.
     * @param pb Boundary polygon break
     */
    public void setBoundaryProp(PolygonBreak pb) {
        if (this.boundary != null) {
            this.boundary = new Graphic(this.boundary.getGeometry(), pb);
        }
    }

    /**
     * Fill the projection boundary (drawn below the map graphics, like the 2D
     * map plot does).
     * @param gl GL2
     */
    public void drawBoundaryFill(GL2 gl) {
        if (this.boundary == null) {
            return;
        }
        PolygonBreak pb = (PolygonBreak) this.boundary.getLegendBreak();
        if (!pb.isDrawFill()) {
            return;
        }
        PolygonBreak fpb = (PolygonBreak) pb.clone();
        fpb.setDrawOutline(false);
        gl.glDepthFunc(GL.GL_ALWAYS);
        this.drawGraphics(gl, new Graphic(this.boundary.getGeometry(), fpb));
        gl.glDepthFunc(GL.GL_LEQUAL);
    }

    /**
     * Draw the projection boundary line (drawn above the map graphics).
     * @param gl GL2
     */
    public void drawBoundary(GL2 gl) {
        if (this.boundary == null) {
            return;
        }
        PolygonBreak pb = (PolygonBreak) this.boundary.getLegendBreak().clone();
        pb.setDrawFill(false);
        gl.glDepthFunc(GL.GL_ALWAYS);
        this.drawGraphics(gl, new Graphic(this.boundary.getGeometry(), pb));
        gl.glDepthFunc(GL.GL_LEQUAL);
    }

    /**
     * A lon/lat map labels its axes with longitude/latitude values such as
     * "50°N" or "100°E". A projected map keeps the plain numeric labels of the
     * projected coordinates; its axis labels are drawn from the map grid line.
     */
    private void updateAxisTypes() {
        boolean lonlat = this.projInfo != null && this.projInfo.isLonLat();
        if (lonlat) {
            if (!(this.xAxis instanceof LonLatAxis)) {
                this.xAxis = createLonLatAxis(this.xAxis, "Longitude", true);
            }
            if (!(this.yAxis instanceof LonLatAxis)) {
                this.yAxis = createLonLatAxis(this.yAxis, "Latitude", false);
            }
        } else {
            if (!(this.xAxis instanceof MapProjAxis)) {
                this.xAxis = createProjAxis(this.xAxis, "Longitude", true, true);
            }
            if (!(this.yAxis instanceof MapProjAxis)) {
                this.yAxis = createProjAxis(this.yAxis, "Latitude", false, false);
            }
        }
    }

    /**
     * Create a longitude/latitude axis with the style of the source axis.
     */
    private static LonLatAxis createLonLatAxis(Axis source, String label, boolean longitude) {
        LonLatAxis axis = new MapLonLatAxis(label, longitude);
        copyAxisStyle(source, axis);
        return axis;
    }

    /**
     * Create an axis for a projected map whose ticks and labels are the
     * longitude/latitude grid labels of the map grid line.
     */
    private Axis createProjAxis(Axis source, String label, boolean xAxis, boolean longitude) {
        Axis axis = new MapProjAxis(label, xAxis, longitude);
        copyAxisStyle(source, axis);
        axis.setAutoTick(false);
        return axis;
    }

    private static void copyAxisStyle(Axis from, Axis to) {
        to.setTickLength(from.getTickLength());
        to.setTickWidth(from.getTickWidth());
        to.setTickColor(from.getTickColor());
        to.setLineColor(from.getLineColor());
        to.setLineWidth(from.getLineWidth());
        to.setLineStyle(from.getLineStyle());
        to.setTickLabelFont(from.getTickLabelFont());
        to.setTickLabelColor(from.getTickLabelColor());
        to.setDrawLabel(from.isDrawLabel());
        to.setDrawTickLabel(from.isDrawTickLabel());
        to.setDrawTickLine(from.isDrawTickLine());
        to.setVisible(from.isVisible());
        to.setAutoTick(from.isAutoTick());
    }

    /**
     * Longitude/latitude axis whose tick labels use the axis tick label font
     * and color. The jogl renderer draws the label texts itself, so the labels
     * have to carry those 2-D style attributes.
     */
    private static class MapLonLatAxis extends LonLatAxis {
        MapLonLatAxis(String label, boolean xAxis) {
            super(label, xAxis);
        }

        @Override
        public void updateTickLabels() {
            super.updateTickLabels();
            List<ChartText> labels = this.getTickLabels();
            for (ChartText label : labels) {
                label.setFont(this.getTickLabelFont());
                label.setColor(this.getTickLabelColor());
            }
        }
    }

    /**
     * Axis of a projected map: its tick locations and labels are the
     * longitude/latitude grid labels of the map grid line. The generic axis
     * drawing then shows the map labels with the same tick length, label gap
     * and layout margins as the other plots.
     */
    private class MapProjAxis extends Axis {
        private final boolean longitude;

        MapProjAxis(String label, boolean xAxis, boolean longitude) {
            super(label, xAxis);
            this.longitude = longitude;
        }

        @Override
        public void updateTickLabels() {
            java.util.List<Double> locs = new java.util.ArrayList<>();
            List<ChartText> tls = new java.util.ArrayList<>();
            MapGridLine mgl = (MapGridLine) MapAxes.this.gridLine;
            if (mgl != null) {
                List<GridLabel> labels = this.longitude
                        ? mgl.getLongitudeLabels() : mgl.getLatitudeLabels();
                if (labels != null) {
                    for (GridLabel gl : labels) {
                        Coordinate p = gl.getCoord();
                        double v = this.longitude ? p.x : p.y;
                        if (v < this.minValue || v > this.maxValue) {
                            continue;
                        }
                        locs.add(v);
                        tls.add(new ChartText(gl.getLabString(), this.getTickLabelFont(),
                                this.getTickLabelColor()));
                    }
                }
            }
            this.tickLocations.clear();
            this.tickLocations.addAll(locs);
            this.tickLabels.clear();
            this.tickLabels.addAll(tls);
        }
    }

    /**
     * Add a graphic
     *
     * @param graphic The graphic
     * @param proj The graphic projection
     */
    @Override
    public void addGraphic(Graphic graphic, ProjectionInfo proj) {
        if (proj.equals(this.projInfo)) {
            super.addGraphic(graphic);
        } else {
            Graphic nGraphic = GraphicProjectionUtil.projectClipGraphic(graphic, proj, this.projInfo);
            if (nGraphic instanceof GraphicCollection) {
                ((GraphicCollection) nGraphic).setUsingLight(((GraphicCollection) graphic).isUsingLight());
            }
            super.addGraphic(nGraphic);
        }
    }

    /**
     * Add a graphic
     *
     * @param index The index
     * @param graphic The graphic
     * @param proj The graphic projection
     */
    @Override
    public void addGraphic(int index, Graphic graphic, ProjectionInfo proj) {
        if (proj.equals(this.projInfo)) {
            super.addGraphic(index, graphic);
        } else {
            Graphic nGraphic = GraphicProjectionUtil.projectClipGraphic(graphic, proj, this.projInfo);
            super.addGraphic(index, nGraphic);
        }
    }

    /**
     * Set draw extent
     *
     * @param value Extent
     */
    @Override
    public void setDrawExtent(Extent value) {
        super.setDrawExtent(value);

        if (!this.projInfo.isLonLat()) {
            //Use the normalized extent: the raw extent of a 2-D graphic has an
            //artificial z range (Extent.asNonZero) which would place the grid
            //lines outside the z clip range and hide them.
            ((MapGridLine3D) this.gridLine).setExtent(this.drawExtent);
        }
    }

    @Override
    protected void updateExtent() {
        super.updateExtent();
        if (!this.projInfo.isLonLat()) {
            ((MapGridLine3D) this.gridLine).setExtent(this.drawExtent);
        }
    }

    /**
     * Add a chart text. For a projected map the text position is given in
     * longitude/latitude and is projected to the map coordinates.
     *
     * @param text Chart text
     * @param isLonLat Whether the text position is longitude/latitude
     */
    public void addText(ChartText text, boolean isLonLat) {
        if (isLonLat && this.projInfo != null && !this.projInfo.isLonLat()) {
            Point ps = new Point(new Coordinate(text.getX(), text.getY()));
            Point nps = ProjectionUtil.projectPointShape(ps, ProjectionInfo.LONG_LAT, this.projInfo);
            if (nps != null) {
                text.setX(nps.getCoordinate().x);
                text.setY(nps.getCoordinate().y);
            }
        }
        super.addText(text);
    }

    @Override
    protected void drawXYGridLine(GL2 gl) {
        if (this.projInfo.isLonLat()) {
            super.drawXYGridLine(gl);
        } else {
            MapGridLine mapGridLine = (MapGridLine3D) gridLine;
            //Longitude
            if (mapGridLine.isDrawXLine()) {
                if (mapGridLine.getLongitudeLines() != null) {
                    this.drawGraphics(gl, mapGridLine.getLongitudeLines());
                }
            }
            //Latitude
            if (mapGridLine.isDrawYLine()) {
                if (mapGridLine.getLatitudeLines() != null) {
                    this.drawGraphics(gl, mapGridLine.getLatitudeLines());
                }
            }
            if (this.lighting.isStarted()) {
                this.lighting.stop(gl);
            }
        }
    }

    @Override
    protected void drawAxis(GL2 gl) {
        //Longitude/latitude labels are now the tick labels of the axes (see
        //updateAxisTypes), so the generic axis drawing handles the tick length,
        //the label gap and the layout margins for projected maps as well.
        super.drawAxis(gl);
        //Map graticule labels: grid(tickvisible=True) draws the lon/lat labels at
        //the map boundary, also when the axes frame/labels are hidden
        //(axison=False), as the 2D map plot does
        if (!this.projInfo.isLonLat() && !this.displayXY) {
            this.drawMapGridLabels(gl);
        }
    }

    /**
     * Draw the lon/lat labels of the map grid at the projected map boundary.
     */
    private void drawMapGridLabels(GL2 gl) {
        MapGridLine mapGridLine = (MapGridLine) this.gridLine;
        if (!mapGridLine.isLabelVisible()) {
            return;
        }
        List<GridLabel> gLabels = mapGridLine.getGridLabels();
        if (gLabels == null) {
            return;
        }
        Font font = mapGridLine.getLabelFont();
        Color color = mapGridLine.getLabelColor();
        GridLabelPosition position = mapGridLine.getLabelPosition();
        //Keep the labels from overlapping each other (like the 2D map plot)
        List<Extent> extentList = new ArrayList<>();
        Rectangle2D rect;
        Extent labelExtent;
        Vector2f sp;
        float labX, labY, gap = 4.0f * this.dpiScale;
        XAlign xa;
        YAlign ya;
        for (int i = 0; i < gLabels.size(); i++) {
            GridLabel aGL = gLabels.get(i);
            switch (position) {
                case LEFT_BOTTOM:
                    if (aGL.getLabDirection() == Direction.East
                            || aGL.getLabDirection() == Direction.North) {
                        continue;
                    }
                    break;
                case LEFT_UP:
                    if (aGL.getLabDirection() == Direction.East
                            || aGL.getLabDirection() == Direction.South) {
                        continue;
                    }
                    break;
                case RIGHT_BOTTOM:
                    if (aGL.getLabDirection() == Direction.Weast
                            || aGL.getLabDirection() == Direction.North) {
                        continue;
                    }
                    break;
                case RIGHT_UP:
                    if (aGL.getLabDirection() == Direction.Weast
                            || aGL.getLabDirection() == Direction.South) {
                        continue;
                    }
                    break;
            }

            Coordinate point = aGL.getCoord();
            labX = (float) point.x;
            labY = (float) point.y;
            xa = XAlign.CENTER;
            ya = YAlign.CENTER;
            float xShift = 0.0f, yShift = 0.0f;
            boolean onBoundary = false;
            Vector2f normal = null;
            if (this.boundary != null) {
                Vector2f dir = this.getOutwardDir(point.x, point.y);
                if (dir != null) {
                    float[] c = this.getBoundaryCenter();
                    double pr = Math.sqrt((point.x - c[0]) * (point.x - c[0])
                            + (point.y - c[1]) * (point.y - c[1]));
                    double br = this.getBoundaryRadius(point.x, point.y);
                    Extent be = this.boundary.getExtent();
                    double bsize = Math.sqrt((be.maxX - be.minX) * (be.maxX - be.minX)
                            + (be.maxY - be.minY) * (be.maxY - be.minY));
                    if (br > 0 && Math.abs(br - pr) < bsize * 0.05) {
                        //A border label whose anchor touches the projection
                        //boundary is a tangency artifact (the grid line ends at
                        //the domain edge, it does not cross the extent): skip
                        //it, the grid line's end label is the boundary label
                        if (aGL.isBorder()) {
                            continue;
                        }
                        //The label is on (or just inside) the projection
                        //boundary: snap it onto the boundary, then place it
                        //along the outward normal of the boundary (not the
                        //radial from the boundary centre: for a non-convex
                        //domain such as a conic fan the radial is far from the
                        //normal, which would drift the label along the edge)
                        labX = (float) (c[0] + br * dir.x);
                        labY = (float) (c[1] + br * dir.y);
                        normal = this.getBoundaryNormal(labX, labY);
                        onBoundary = true;
                    }
                }
            }
            if (onBoundary && normal != null) {
                if (normal.x > 0.35f) {
                    xShift = gap;
                    xa = XAlign.LEFT;
                } else if (normal.x < -0.35f) {
                    xShift = -gap;
                    xa = XAlign.RIGHT;
                }
                if (normal.y > 0.35f) {
                    yShift = gap;
                    ya = YAlign.BOTTOM;
                } else if (normal.y < -0.35f) {
                    yShift = -gap;
                    ya = YAlign.TOP;
                }
            } else {
                //Not on the projection boundary (e.g. at the extent frame): the
                //label sits outside the map, on the side the grid line ends at
                switch (aGL.getLabDirection()) {
                    case South:
                        yShift = -gap;
                        ya = YAlign.TOP;
                        break;
                    case North:
                        yShift = gap;
                        ya = YAlign.BOTTOM;
                        break;
                    case Weast:
                        xShift = -gap;
                        xa = XAlign.RIGHT;
                        break;
                    case East:
                        xShift = gap;
                        xa = XAlign.LEFT;
                        break;
                }
            }

            this.updateTextRender(font);
            rect = this.textRenderer.getBounds(aGL.getLabString());
            sp = this.toScreen(labX, labY, 0.0f);
            //Desired box of the text, relative to the anchor
            float boxLeft = sp.x + xShift;
            switch (xa) {
                case CENTER:
                    boxLeft -= rect.getWidth() * 0.5f;
                    break;
                case RIGHT:
                    boxLeft -= rect.getWidth();
                    break;
            }
            float boxBottom = sp.y + yShift;
            switch (ya) {
                case CENTER:
                    boxBottom -= rect.getHeight() * 0.5f;
                    break;
                case TOP:
                    boxBottom -= rect.getHeight();
                    break;
            }
            labelExtent = new Extent(boxLeft, boxLeft + rect.getWidth(),
                    boxBottom, boxBottom + rect.getHeight());
            //Push the box outwards along the boundary normal until it is clear
            //of the projection boundary: a corner aligned box (horizontal
            //bottom/vertical side) can still cross a slanted boundary edge
            if (this.boundary != null && normal != null) {
                float step = Math.max(1.0f, this.dpiScale);
                int guard = 0;
                while (guard < 200 && this.boundaryIntersectsBox(labelExtent)) {
                    boxLeft += normal.x * step;
                    boxBottom += normal.y * step;
                    labelExtent = new Extent(boxLeft, boxLeft + rect.getWidth(),
                            boxBottom, boxBottom + rect.getHeight());
                    guard += 1;
                }
            }
            boolean draw = true;
            for (int j = 0; j < extentList.size(); j++) {
                Extent e = extentList.get(j);
                if (labelExtent.minX < e.maxX && labelExtent.maxX > e.minX
                        && labelExtent.minY < e.maxY && labelExtent.maxY > e.minY) {
                    draw = false;
                    break;
                }
            }
            if (!draw) {
                continue;
            }
            extentList.add(labelExtent);
            //The text renderer draws the string with its ink bottom at the
            //draw y: draw with the bottom-left alignment at the box corner
            this.drawString(gl, aGL.getLabString(), font, color, labX, labY, 0.0f,
                    XAlign.LEFT, YAlign.BOTTOM, boxLeft - sp.x, boxBottom - sp.y);
        }
    }

    /**
     * Whether the projection boundary passes through a screen box.
     */
    private boolean boundaryIntersectsBox(Extent box) {
        if (this.boundary == null
                || !(this.boundary.getGeometry() instanceof MultiPolygon)) {
            return false;
        }
        //Keep the label gap from the boundary
        float pad = Math.max(3.0f, 4.0f * this.dpiScale);
        float x0 = (float) box.minX - pad;
        float x1 = (float) box.maxX + pad;
        float y0 = (float) box.minY - pad;
        float y1 = (float) box.maxY + pad;
        for (Polygon poly : ((MultiPolygon) this.boundary.getGeometry()).getPolygons()) {
            java.util.List<Coordinate> cs = poly.getOutLine();
            Vector2f p0 = null;
            for (int i = 0; i < cs.size(); i++) {
                Coordinate c = cs.get(i);
                Vector2f p1 = this.toScreen((float) c.x, (float) c.y, 0.0f);
                if (p0 != null && this.segmentIntersectsBox(p0, p1, x0, y0, x1, y1)) {
                    return true;
                }
                p0 = p1;
            }
        }
        return false;
    }

    private boolean segmentIntersectsBox(Vector2f p0, Vector2f p1,
            float x0, float y0, float x1, float y1) {
        if (Math.max(p0.x, p1.x) < x0 || Math.min(p0.x, p1.x) > x1
                || Math.max(p0.y, p1.y) < y0 || Math.min(p0.y, p1.y) > y1) {
            return false;
        }
        if ((p0.x >= x0 && p0.x <= x1 && p0.y >= y0 && p0.y <= y1)
                || (p1.x >= x0 && p1.x <= x1 && p1.y >= y0 && p1.y <= y1)) {
            return true;
        }
        return this.segmentsIntersect(p0, p1, x0, y0, x1, y0)
                || this.segmentsIntersect(p0, p1, x1, y0, x1, y1)
                || this.segmentsIntersect(p0, p1, x1, y1, x0, y1)
                || this.segmentsIntersect(p0, p1, x0, y1, x0, y0);
    }

    private boolean segmentsIntersect(Vector2f p0, Vector2f p1,
            float x1, float y1, float x2, float y2) {
        double d1 = (p1.x - p0.x) * (y1 - p0.y) - (p1.y - p0.y) * (x1 - p0.x);
        double d2 = (p1.x - p0.x) * (y2 - p0.y) - (p1.y - p0.y) * (x2 - p0.x);
        double d3 = (x2 - x1) * (p0.y - y1) - (y2 - y1) * (p0.x - x1);
        double d4 = (x2 - x1) * (p1.y - y1) - (y2 - y1) * (p1.x - x1);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
                && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) {
            return true;
        }
        if (d1 == 0 && this.onSegment(p0.x, p0.y, p1.x, p1.y, x1, y1)) {
            return true;
        }
        if (d2 == 0 && this.onSegment(p0.x, p0.y, p1.x, p1.y, x2, y2)) {
            return true;
        }
        if (d3 == 0 && this.onSegment(x1, y1, x2, y2, p0.x, p0.y)) {
            return true;
        }
        if (d4 == 0 && this.onSegment(x1, y1, x2, y2, p1.x, p1.y)) {
            return true;
        }
        return false;
    }

    private boolean onSegment(double ax, double ay, double bx, double by,
            double px, double py) {
        return px >= Math.min(ax, bx) && px <= Math.max(ax, bx)
                && py >= Math.min(ay, by) && py <= Math.max(ay, by);
    }

    /**
     * Centre of the projection boundary extent.
     */
    private float[] getBoundaryCenter() {
        Extent be = this.boundary.getExtent();
        return new float[]{(float) ((be.minX + be.maxX) * 0.5),
                (float) ((be.minY + be.maxY) * 0.5)};
    }

    /**
     * Distance from the boundary centre to the projection boundary along the ray
     * through (x, y), or -1 when there is no boundary or no crossing.
     */
    private double getBoundaryRadius(double x, double y) {
        if (this.boundary == null) {
            return -1;
        }
        float[] c = this.getBoundaryCenter();
        double dx = x - c[0];
        double dy = y - c[1];
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1.0e-6) {
            return -1;
        }
        dx /= len;
        dy /= len;
        if (!(this.boundary.getGeometry() instanceof MultiPolygon)) {
            return -1;
        }
        double tmax = -1;
        for (Polygon poly : ((MultiPolygon) this.boundary.getGeometry()).getPolygons()) {
            java.util.List<Coordinate> cs = poly.getOutLine();
            for (int i = 0; i < cs.size() - 1; i++) {
                Coordinate a = cs.get(i);
                Coordinate b = cs.get(i + 1);
                double ex = b.x - a.x;
                double ey = b.y - a.y;
                double denom = ex * dy - dx * ey;
                if (Math.abs(denom) < 1.0e-12) {
                    continue;
                }
                double t = (ex * (a.y - c[1]) - ey * (a.x - c[0])) / denom;
                double u = (dx * (a.y - c[1]) - dy * (a.x - c[0])) / denom;
                if (t > 0 && u >= 0 && u <= 1 && t > tmax) {
                    tmax = t;
                }
            }
        }
        return tmax;
    }

    /**
     * Outward unit normal of the projection boundary at (x, y): the normal of
     * the nearest boundary segment, pointing away from the boundary polygon.
     */
    private Vector2f getBoundaryNormal(double x, double y) {
        if (this.boundary == null
                || !(this.boundary.getGeometry() instanceof MultiPolygon)) {
            return null;
        }
        MultiPolygon mp = (MultiPolygon) this.boundary.getGeometry();
        double best = Double.MAX_VALUE;
        double nx = 0, ny = 0;
        for (Polygon poly : mp.getPolygons()) {
            java.util.List<Coordinate> cs = poly.getOutLine();
            for (int i = 0; i < cs.size() - 1; i++) {
                Coordinate a = cs.get(i);
                Coordinate b = cs.get(i + 1);
                double ex = b.x - a.x;
                double ey = b.y - a.y;
                double len2 = ex * ex + ey * ey;
                if (len2 < 1.0e-12) {
                    continue;
                }
                double t = ((x - a.x) * ex + (y - a.y) * ey) / len2;
                if (t < 0) {
                    t = 0;
                } else if (t > 1) {
                    t = 1;
                }
                double px = a.x + t * ex;
                double py = a.y + t * ey;
                double d2 = (x - px) * (x - px) + (y - py) * (y - py);
                if (d2 < best) {
                    best = d2;
                    double len = Math.sqrt(len2);
                    nx = -ey / len;
                    ny = ex / len;
                }
            }
        }
        if (best == Double.MAX_VALUE) {
            return null;
        }
        //Make the normal point away from the map: test a point just outside
        Extent be = this.boundary.getExtent();
        double eps = Math.max(Math.abs(be.maxX - be.minX),
                Math.abs(be.maxY - be.minY)) * 1.0e-5;
        if (org.meteoinfo.geometry.geoprocess.GeoComputation.pointInPolygon(mp,
                x + nx * eps, y + ny * eps)) {
            nx = -nx;
            ny = -ny;
        }
        return new Vector2f((float) nx, (float) ny);
    }

    /**
     * Outward unit direction of a point relative to the centre of the projection
     * boundary, or null when there is no boundary.
     */
    private Vector2f getOutwardDir(double x, double y) {
        if (this.boundary == null) {
            return null;
        }
        Extent be = this.boundary.getExtent();
        float cx = (float) ((be.minX + be.maxX) * 0.5);
        float cy = (float) ((be.minY + be.maxY) * 0.5);
        float dx = (float) x - cx;
        float dy = (float) y - cy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1.0e-6f) {
            return null;
        }
        return new Vector2f(dx / len, dy / len);
    }

    /**
     * Legacy projected map axis drawing, kept for reference (unused).
     */
    private void drawProjectedAxis(GL2 gl) {
        if (this.projInfo.isLonLat()) {
            super.drawAxis(gl);
        } else {
            float xMin, xMax, yMin, yMax, zMin, zMax;
            xMin = (float) axesExtent.minX;
            xMax = (float) axesExtent.maxX;
            yMin = (float) axesExtent.minY;
            yMax = (float) axesExtent.maxY;
            zMin = (float) axesExtent.minZ;
            zMax = (float) axesExtent.maxZ;

            gl.glDepthFunc(GL.GL_ALWAYS);

            //Draw axis
            float[] rgba;
            float x, y;
            int skip;
            XAlign xAlign;
            YAlign yAlign;
            Rectangle2D rect;
            Vector3f center = this.transform.getCenter();
            float strWidth, strHeight;
            MapGridLine3D mapGridLine = (MapGridLine3D) gridLine;
            if (this.displayXY) {
                //Draw x/y axis lines
                //x axis line
                if (this.angleY >= 90 && this.angleY < 270) {
                    y = yMax;
                } else {
                    y = yMin;
                }
                rgba = this.xAxis.getLineColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(this.xAxis.getLineWidth() * this.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(xMin, y, zMin);
                gl.glVertex3f(xMax, y, zMin);
                gl.glEnd();

                //Longitude axis ticks
                float tickLen = this.xAxis.getTickLength() * this.lenScale * transform.getYLength() / 2;
                float axisLen = this.toScreenLength(xMin, y, zMin, xMax, y, zMin);
                float y1 = y > center.y ? y + tickLen : y - tickLen;
                if (this.angleY < 90 || (this.angleY >= 180 && this.angleY < 270)) {
                    xAlign = XAlign.LEFT;
                } else {
                    xAlign = XAlign.RIGHT;
                }
                if (this.angleX > -120) {
                    yAlign = YAlign.TOP;
                } else {
                    yAlign = YAlign.BOTTOM;
                }
                strWidth = 0.0f;
                strHeight = 0.0f;
                List<GridLabel> lonLabels = mapGridLine.getLongitudeLabels();
                for (int i = 0; i < lonLabels.size(); i++) {
                    GridLabel gridLabel = lonLabels.get(i);
                    Coordinate point = gridLabel.getCoord();
                    x = (float) point.x;
                    if (x < axesExtent.minX || x > axesExtent.maxX) {
                        continue;
                    }
                    //x = this.transform.transform_x(x);

                    //Draw tick line
                    rgba = this.xAxis.getLineColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.xAxis.getLineWidth() * this.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(x, y, zMin);
                    gl.glVertex3f(x, y1, zMin);
                    gl.glEnd();

                    //Draw tick label
                    rect = drawString(gl, gridLabel.getLabString(), this.xAxis.getTickLabelFont(),
                            this.xAxis.getTickLabelColor(), x, y1, zMin, xAlign, yAlign);
                    if (strWidth < rect.getWidth()) {
                        strWidth = (float) rect.getWidth();
                    }
                    if (strHeight < rect.getHeight()) {
                        strHeight = (float) rect.getHeight();
                    }
                }

                //Draw x axis label
                ChartText label = this.xAxis.getLabel();
                if (label != null && this.xAxis.isDrawLabel()) {
                    this.updateTextRender(label.getFont());
                    strWidth += this.tickSpace;
                    float angle = this.toScreenAngle(xMin, y, zMin, xMax, y, zMin);
                    angle = y < center.y ? 270 - angle : 90 - angle;
                    float yShift = Math.min(-strWidth, -strWidth);
                    if (this.angleX <= -120) {
                        yShift = -yShift;
                    }
                    float x1 = (xMin + xMax) / 2;
                    drawString(gl, label, x1, y1, zMin, XAlign.CENTER, yAlign, angle, 0, yShift);
                }

                ////////////////////////////////////////////
                //y axis line
                if (this.angleY >= 180 && this.angleY < 360) {
                    x = xMax;
                } else {
                    x = xMin;
                }
                rgba = this.yAxis.getLineColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(this.yAxis.getLineWidth() * this.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(x, yMin, zMin);
                gl.glVertex3f(x, yMax, zMin);
                gl.glEnd();

                //y axis ticks
                axisLen = this.toScreenLength(x, yMin, zMin, x, yMax, zMin);
                tickLen = this.yAxis.getTickLength() * this.lenScale * transform.getXLength() / 2;
                float x1 = x > center.x ? x + tickLen : x - tickLen;
                if (this.angleY < 90 || (this.angleY >= 180 && this.angleY < 270)) {
                    xAlign = XAlign.RIGHT;
                } else {
                    xAlign = XAlign.LEFT;
                }
                if (this.angleX > -120) {
                    yAlign = YAlign.TOP;
                } else {
                    yAlign = YAlign.BOTTOM;
                }
                strWidth = 0.0f;
                strHeight = 0.0f;
                List<GridLabel> latLabels = mapGridLine.getLatitudeLabels();
                for (int i = 0; i < latLabels.size(); i++) {
                    GridLabel gridLabel = latLabels.get(i);
                    Coordinate point = gridLabel.getCoord();
                    y = (float) point.y;
                    if (y < axesExtent.minY || y > axesExtent.maxY) {
                        continue;
                    }
                    //y = this.transform.transform_y(y);

                    //Draw tick line
                    rgba = this.yAxis.getLineColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.yAxis.getLineWidth() * this.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(x, y, zMin);
                    gl.glVertex3f(x1, y, zMin);
                    gl.glEnd();

                    //Draw tick label
                    rect = drawString(gl, gridLabel.getLabString(), this.yAxis.getTickLabelFont(),
                            this.yAxis.getTickLabelColor(), x1, y, zMin, xAlign, yAlign);
                    if (strWidth < rect.getWidth()) {
                        strWidth = (float) rect.getWidth();
                    }
                    if (strHeight < rect.getHeight()) {
                        strHeight = (float) rect.getHeight();
                    }
                }

                //Draw y axis label
                label = this.yAxis.getLabel();
                if (label != null && this.yAxis.isDrawLabel()) {
                    this.updateTextRender(label.getFont());
                    strWidth += this.tickSpace;
                    float angle = this.toScreenAngle(x, yMin, zMin, x, yMax, zMin);
                    angle = x > center.x ? 270 - angle : 90 - angle;
                    float yShift = Math.min(-strWidth, -strWidth);
                    if (this.angleX <= -120) {
                        yShift = -yShift;
                    }
                    y1 = (yMin + yMax) / 2;
                    drawString(gl, label, x1, y1, zMin, XAlign.CENTER, yAlign, angle, 0, yShift);
                }
            }

            //Draw z axis
            if (this.displayZ) {
                //z axis line
                if (this.angleY < 90) {
                    x = xMin;
                    y = yMax;
                } else if (this.angleY < 180) {
                    x = xMax;
                    y = yMax;
                } else if (this.angleY < 270) {
                    x = xMax;
                    y = yMin;
                } else {
                    x = xMin;
                    y = yMin;
                }
                rgba = this.zAxis.getLineColor().getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(x, y, zMin);
                gl.glVertex3f(x, y, zMax);
                gl.glEnd();

                //z axis ticks
                this.zAxis.updateTickLabels();
                List<ChartText> tlabs = this.zAxis.getTickLabels();
                float axisLen = this.toScreenLength(x, y, zMin, x, y, zMax);
                skip = getLabelGap(this.zAxis.getTickLabelFont(), tlabs, axisLen);
                float x1 = x;
                float y1 = y;
                float tickLen = this.zAxis.getTickLength() * this.lenScale * transform.getYLength() / 2;
                if (x < center.x) {
                    if (y > center.y) {
                        y1 += tickLen;
                    } else {
                        x1 -= tickLen;
                    }
                } else {
                    if (y > center.y) {
                        x1 += tickLen;
                    } else {
                        y1 -= tickLen;
                    }
                }
                xAlign = XAlign.RIGHT;
                yAlign = YAlign.CENTER;
                strWidth = 0.0f;
                float v;
                for (int i = 0; i < this.zAxis.getTickValues().length; i += skip) {
                    v = (float) this.zAxis.getTickValues()[i];
                    if (v < axesExtent.minZ || v > axesExtent.maxZ) {
                        continue;
                    }
                    //v = this.transform.transform_z(v);
                    if (i == tlabs.size()) {
                        break;
                    }

                    //Draw tick line
                    rgba = this.zAxis.getLineColor().getRGBComponents(null);
                    gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                    gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
                    gl.glBegin(GL2.GL_LINES);
                    gl.glVertex3f(x, y, v);
                    gl.glVertex3f(x1, y1, v);
                    gl.glEnd();

                    //Draw tick label
                    rect = drawString(gl, tlabs.get(i), x1, y1, v, xAlign, yAlign, -this.tickSpace, 0);
                    if (strWidth < rect.getWidth()) {
                        strWidth = (float) rect.getWidth();
                    }
                }

                //Draw z axis label
                ChartText label = this.zAxis.getLabel();
                if (label != null) {
                    float yShift = strWidth + this.tickSpace * 3;
                    float z1 = (zMax + zMin) * 0.5f;
                    drawString(gl, label, x1, y1, z1, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
                }
            }
            gl.glDepthFunc(GL2.GL_LEQUAL);
        }
    }
}
