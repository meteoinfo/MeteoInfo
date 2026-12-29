package org.meteoinfo.chart.jogl;

import org.meteoinfo.chart.AspectType;
import org.meteoinfo.chart.ChartLegend;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.GridLine;
import org.meteoinfo.chart.Location;
import org.meteoinfo.chart.axis.Axis;
import org.meteoinfo.chart.axis.LogAxis;
import org.meteoinfo.chart.geo.MapPlot;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.chart.plot.Plot2D;
import org.meteoinfo.common.PointF;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.Geometry;
import org.meteoinfo.geometry.GeometryUtil;
import org.meteoinfo.geometry.legend.ColorBreak;
import org.meteoinfo.geometry.legend.LegendScheme;
import org.meteoinfo.geometry.legend.PointBreak;
import org.meteoinfo.geometry.special.StationModel;
import org.meteoinfo.render.java2d.Draw;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Java2D renderer for a {@link Axes}.  It adapts the JOGL axes model to the
 * legacy Java2D plot renderer so exported 2-D figures stay vector graphics.
 * 3-D plots are handled by specialized subclasses or by the JOGL renderer.
 */
public class AxesJava2DRenderer {

    protected final Axes plot;
    private AdapterPlot2D adapter;
    private double canvasHeight = 1.0;
    private Rectangle2D lastArea = new Rectangle2D.Double();

    public AxesJava2DRenderer(Axes plot) {
        this.plot = plot;
    }

    public Axes getPlot() {
        return this.plot;
    }

    /**
     * Get the legacy map plot used by scale bar / north arrow helpers.  The
     * helper only needs the projection and draw extent, so it is shared with
     * the JOGL renderer's overlay map plot.
     *
     * @return Overlay map plot
     */
    public MapPlot getOverlayMapPlot() {
        return this.plot.getRenderer().getOverlayMapPlot();
    }

    /**
     * Draw the axes into a Java2D graphics context.
     *
     * @param g Graphics2D
     * @param area Figure drawing area
     */
    public void draw(Graphics2D g, Rectangle2D area) {
        this.lastArea = (Rectangle2D) area.clone();
        this.canvasHeight = Math.max(1.0, area.getHeight());
        if (!this.plot.is2D()) {
            this.draw3D(g, area);
            return;
        }
        this.draw2D(g, area);
    }

    protected void draw2D(Graphics2D g, Rectangle2D area) {
        AdapterPlot2D p = this.prepareAdapter();
        p.draw(g, area);
        this.drawOverlay(g, area);
    }

    /**
     * Draw a non-2-D axes.  A 3-D plot cannot generally be reproduced by
     * Java2D; embed the last JOGL frame when the axes has one, otherwise draw
     * a transparent placeholder.  Specialized 3-D renderers can override this
     * to provide a genuine Java2D implementation.
     */
    protected void draw3D(Graphics2D g, Rectangle2D area) {
        Rectangle2D target = this.plot.getPositionArea();
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) {
            target = area;
        }
        BufferedImage image = this.plot.getScreenImage();
        if (image != null) {
            g.drawImage(image, (int) target.getX(), (int) target.getY(),
                    (int) target.getWidth(), (int) target.getHeight(), null);
            return;
        }
        Color oldColor = g.getColor();
        try {
            g.setColor(new Color(245, 245, 245));
            g.fill(target);
            g.setColor(Color.DARK_GRAY);
            g.drawString("3-D axes requires JOGL rendering",
                    (float) target.getX() + 8,
                    (float) (target.getY() + target.getHeight() / 2));
        } finally {
            g.setColor(oldColor);
        }
    }

    /**
     * Draw Java2D-only annotations on top of the data graphics.
     */
    protected void drawOverlay(Graphics2D g, Rectangle2D area) {
        if (this.plot.getScaleBar() != null) {
            float x = (float) (area.getWidth() * this.plot.getScaleBar().getX());
            float y = (float) (area.getHeight() * (1 - this.plot.getScaleBar().getY()));
            this.plot.getScaleBar().draw(g, x, y);
        }
        if (this.plot.getNorthArrow() != null) {
            float x = (float) (area.getWidth() * this.plot.getNorthArrow().getX());
            float y = (float) (area.getHeight() * (1 - this.plot.getNorthArrow().getY()));
            this.plot.getNorthArrow().draw(g, x, y);
        }
        this.drawStationModels(g);
    }

    /**
     * Draw station models with Java2D.  The GL renderer draws them with the
     * same Java2D helper as an overlay, so the Java2D renderer does the same.
     */
    private void drawStationModels(Graphics2D g2) {
        if (this.plot.graphics == null || this.plot.graphics.getNumGraphics() == 0
                || this.plot.getPositionArea() == null) {
            return;
        }
        java.awt.Shape oldClip = g2.getClip();
        Rectangle2D pa = this.plot.getPositionArea();
        double inset = 2.0;
        g2.clip(new Rectangle2D.Double(pa.getX() + inset, pa.getY() + inset,
                pa.getWidth() - 2 * inset, pa.getHeight() - 2 * inset));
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
                List<Extent> extentList = new ArrayList<>();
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
                            || p.x > this.plot.drawExtent.maxX
                            || p.y < this.plot.drawExtent.minY
                            || p.y > this.plot.drawExtent.maxY)) {
                        continue;
                    }
                    double[] xy = this.dataToJava2D(p.x, p.y);
                    PointF pf = new PointF((float) xy[0], (float) xy[1]);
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

    protected AdapterPlot2D prepareAdapter() {
        if (this.adapter == null) {
            this.adapter = this.createAdapter();
        }
        AdapterPlot2D p = this.adapter;
        p.setGraphics(this.plot.getGraphics());
        p.setBackground(this.plot.getBackground());
        p.setTitle(this.plot.getTitle());
        p.setLeftTitle(this.plot.getLeftTitle());
        p.setRightTitle(this.plot.getRightTitle());
        p.setLegends(new ArrayList<ChartLegend>(this.plot.getLegends()));
        p.setTexts(this.plot.getTexts());
        p.setGridLineRef(this.plot.getGridLine());
        p.setWindArrow(this.plot.getWindArrow());
        p.setAntiAlias(this.plot.isAntialias());
        p.setSymbolAntiAlias(true);
        p.setClip(true);
        // The GL renderer draws the top/right sides of the frame without tick
        // labels unless this axes is a top-x / right-y overlay.  The legacy
        // Java2D axes would otherwise draw duplicate tick labels on both
        // sides.  Use the legacy neat line for the visible box sides instead.
        boolean displayXY = this.plot.displayXY;
        p.setDrawNeatLine(this.plot.boxed && displayXY);
        p.setNeatLineColor(this.plot.getXAxis().getLineColor());
        p.setNeatLineWidth(1.0f);

        Axis xAxis = cloneAxis(this.plot.getXAxis());
        Axis yAxis = cloneAxis(this.plot.getYAxis());
        //JOGL Axes creates both axes with the legacy default xAxis=true and
        //selects the drawing direction from which field is used.  The legacy
        //renderer dispatches on this flag instead, so a cloned y axis would
        //otherwise be drawn as a horizontal axis at the top.
        xAxis.setXAxis(true);
        yAxis.setXAxis(false);
        p.setXAxis(xAxis);
        p.setYAxis(yAxis);
        p.setXAxisLocation(this.plot.isTopXAxis() ? Location.TOP : Location.BOTTOM);
        p.setYAxisLocation(this.plot.isRightYAxis() ? Location.RIGHT : Location.LEFT);
        //Log scales also configure the legacy transform, so they must always
        //go through setXScaleType()/setYScaleType().  Linear specializations
        //(map longitude/latitude, projected-coordinate and time axes) are
        //already correct when cloned and must not be replaced by a plain Axis.
        boolean xLog = "log".equalsIgnoreCase(this.plot.getXScaleType());
        if (xLog || xAxis instanceof LogAxis) {
            p.setXScaleType(this.plot.getXScaleType());
        }
        boolean yLog = "log".equalsIgnoreCase(this.plot.getYScaleType());
        if (yLog || yAxis instanceof LogAxis) {
            p.setYScaleType(this.plot.getYScaleType());
        }
        //Scale-type changes recreate/clone the top and right axes, so their
        //visibility must be applied after the scale is set.
        p.getAxis(Location.BOTTOM).setVisible(displayXY
                && this.plot.getXAxis().isVisible());
        p.getAxis(Location.LEFT).setVisible(displayXY
                && this.plot.getYAxis().isVisible());
        p.getAxis(Location.TOP).setVisible(displayXY
                && this.plot.getXAxis().isVisible() && this.plot.isTopXAxis());
        p.getAxis(Location.RIGHT).setVisible(displayXY
                && this.plot.getYAxis().isVisible() && this.plot.isRightYAxis());
        p.setXInverted(this.plot.isXInverted());
        p.setYInverted(this.plot.isYInverted());
        p.setDrawExtent((Extent) this.plot.getDrawExtent().clone());
        p.setAspectType(AspectType.AUTO);
        p.setAspect(this.plot.getAspect());

        Rectangle2D graphArea = (Rectangle2D) this.plot.getGraphArea().clone();
        Rectangle2D positionArea = (Rectangle2D) this.plot.getPositionArea().clone();
        if (positionArea.getWidth() <= 0 || positionArea.getHeight() <= 0) {
            positionArea = graphArea;
        }
        p.setPositionArea(positionArea);
        p.setGraphArea(positionArea);
        return p;
    }

    /**
     * Create the legacy Java2D plot used as the rendering adapter.  Map, pie
     * and other specialized renderers override this to install an adapter
     * with their own grid/arc drawing.
     *
     * @return Java2D adapter
     */
    protected AdapterPlot2D createAdapter() {
        return new AdapterPlot2D();
    }

    protected static Axis cloneAxis(Axis axis) {
        Axis result;
        try {
            result = (Axis) axis.clone();
        } catch (CloneNotSupportedException ex) {
            result = new Axis(axis);
        }
        if (result.getLabel() == null) {
            //The GL renderer tolerates a missing axis label; the legacy axis
            //reads its font during tick-label layout even when the label is
            //not drawn.  Supply an empty label and hide it.
            result.setLabel(new ChartText(""));
            result.setDrawLabel(false);
        }
        return result;
    }

    /**
     * Convert data coordinates to canvas pixels with the AWT top-left origin.
     * This is the coordinate system used by the Java2D plot adapters.
     */
    protected double[] dataToJava2D(double x, double y) {
        Rectangle2D ga = this.plot.getGraphArea();
        Extent ext = this.plot.getDrawExtent();
        double minX = ext.minX;
        double maxX = ext.maxX;
        double minY = ext.minY;
        double maxY = ext.maxY;
        double fx;
        double fy;
        if ("log".equalsIgnoreCase(this.plot.getXScaleType())) {
            fx = (Math.log10(x) - Math.log10(minX))
                    / (Math.log10(maxX) - Math.log10(minX));
        } else {
            fx = (x - minX) / (maxX - minX);
        }
        if ("log".equalsIgnoreCase(this.plot.getYScaleType())) {
            fy = (Math.log10(y) - Math.log10(minY))
                    / (Math.log10(maxY) - Math.log10(minY));
        } else {
            fy = (y - minY) / (maxY - minY);
        }
        if (this.plot.isXInverted()) {
            fx = 1.0 - fx;
        }
        if (this.plot.isYInverted()) {
            fy = 1.0 - fy;
        }
        double px = ga.getX() + fx * ga.getWidth();
        double py = ga.getY() + ga.getHeight() - fy * ga.getHeight();
        return new double[]{px, py};
    }

    /**
     * Convert canvas pixels with the AWT top-left origin to data coordinates.
     */
    protected double[] java2DToData(double px, double py) {
        Rectangle2D ga = this.plot.getGraphArea();
        Extent ext = this.plot.getDrawExtent();
        double fx = (px - ga.getX()) / ga.getWidth();
        double fy = 1.0 - (py - ga.getY()) / ga.getHeight();
        if (this.plot.isXInverted()) {
            fx = 1.0 - fx;
        }
        if (this.plot.isYInverted()) {
            fy = 1.0 - fy;
        }
        double minX = ext.minX;
        double maxX = ext.maxX;
        double minY = ext.minY;
        double maxY = ext.maxY;
        double x;
        double y;
        if ("log".equalsIgnoreCase(this.plot.getXScaleType())) {
            x = Math.pow(10.0, Math.log10(minX)
                    + fx * (Math.log10(maxX) - Math.log10(minX)));
        } else {
            x = minX + fx * (maxX - minX);
        }
        if ("log".equalsIgnoreCase(this.plot.getYScaleType())) {
            y = Math.pow(10.0, Math.log10(minY)
                    + fy * (Math.log10(maxY) - Math.log10(minY)));
        } else {
            y = minY + fy * (maxY - minY);
        }
        return new double[]{x, y};
    }

    /**
     * Data -> screen pixel coordinate, measured from the bottom-left corner.
     */
    public Point2D dataToScreen(double x, double y, double z) {
        double[] p = this.dataToJava2D(x, y);
        return new Point2D.Double(p[0], this.canvasHeight - p[1]);
    }

    /**
     * Data -> screen pixel coordinate in a 2-D axes.
     */
    public Point2D dataToScreen(double x, double y) {
        return this.dataToScreen(x, y, 0.0);
    }

    /**
     * Screen pixel coordinate (AWT top-left origin) -> data coordinate.
     */
    public Point2D screenToData(double x, double y) {
        double[] p = this.java2DToData(x + this.lastArea.getX(),
                y + this.lastArea.getY());
        return new Point2D.Double(p[0], p[1]);
    }

    /**
     * Adapter exposing the protected grid-line slot of the legacy Plot2D
     * renderer to this package.
     */
    protected static class AdapterPlot2D extends Plot2D {
        void setGridLineRef(GridLine gridLine) {
            this.gridLine = gridLine;
        }

        @Override
        protected void drawGraphic(Graphics2D g, Graphic graphic) {
            if (graphic.getNumGraphics() > 0
                    && graphic.getGraphicN(0).getGeometry() instanceof StationModel) {
                //Station models are drawn by the renderer's Java2D overlay;
                //the legacy Plot2D graphics path does not support them.
                return;
            }
            super.drawGraphic(g, graphic);
        }
    }
}
