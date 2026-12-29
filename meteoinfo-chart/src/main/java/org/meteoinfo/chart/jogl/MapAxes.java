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

    @Override
    protected AxesRenderer createRenderer() {
        return new MapAxesRenderer(this);
    }

    @Override
    protected AxesJava2DRenderer createJava2DRenderer() {
        return new MapAxesJava2DRenderer(this);
    }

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












}
