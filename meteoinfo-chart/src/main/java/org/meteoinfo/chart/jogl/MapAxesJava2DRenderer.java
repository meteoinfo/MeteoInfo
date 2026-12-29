package org.meteoinfo.chart.jogl;

import org.meteoinfo.chart.GridLabelPosition;
import org.meteoinfo.chart.GridLine;
import org.meteoinfo.chart.geo.MapGridLine;
import org.meteoinfo.chart.geo.MapGridLine3D;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.common.Direction;
import org.meteoinfo.common.XAlign;
import org.meteoinfo.common.YAlign;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.projection.GridLabel;
import org.meteoinfo.render.java2d.Draw;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Java2D renderer for a {@link MapAxes}.  Regular 2-D graphics, axes and
 * labels are drawn by the base adapter; the projected map graticule and the
 * projection boundary are drawn with their pre-projected graphics so that
 * vector output keeps the correct curved map geometry.
 */
public class MapAxesJava2DRenderer extends AxesJava2DRenderer {

    private final MapAxes mapPlot;

    public MapAxesJava2DRenderer(MapAxes plot) {
        super(plot);
        this.mapPlot = plot;
    }

    @Override
    protected AdapterPlot2D createAdapter() {
        return new MapAdapter();
    }

    @Override
    protected void draw2D(Graphics2D g, Rectangle2D area) {
        super.draw2D(g, area);
        //When the rectangular axes are hidden (axison=False), the projected
        //map still shows its longitude/latitude labels at the map boundary.
        if (!this.mapPlot.displayXY && this.mapPlot.getProjInfo() != null
                && !this.mapPlot.getProjInfo().isLonLat()) {
            this.drawMapGridLabels(g);
        }
    }

    /**
     * Draw the map graticule labels for the hidden-axes case.  This mirrors
     * the JOGL overlay's label selection and collision check in Java2D.
     */
    private void drawMapGridLabels(Graphics2D g) {
        GridLine gridLine = this.mapPlot.getGridLine();
        if (!(gridLine instanceof MapGridLine)) {
            return;
        }
        MapGridLine mapGridLine = (MapGridLine) gridLine;
        if (!mapGridLine.isLabelVisible()) {
            return;
        }
        List<GridLabel> labels = mapGridLine.getGridLabels();
        if (labels == null) {
            return;
        }
        Font font = mapGridLine.getLabelFont();
        Color color = mapGridLine.getLabelColor();
        GridLabelPosition position = mapGridLine.getLabelPosition();
        List<Extent> extentList = new ArrayList<>();
        float gap = 4.0f;
        g.setFont(font);
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics(font);
        int fontHeight = fm.getHeight();
        for (GridLabel aGL : labels) {
            Direction dir = aGL.getLabDirection();
            switch (position) {
                case LEFT_BOTTOM:
                    if (dir == Direction.East || dir == Direction.North) {
                        continue;
                    }
                    break;
                case LEFT_UP:
                    if (dir == Direction.East || dir == Direction.South) {
                        continue;
                    }
                    break;
                case RIGHT_BOTTOM:
                    if (dir == Direction.Weast || dir == Direction.North) {
                        continue;
                    }
                    break;
                case RIGHT_UP:
                    if (dir == Direction.Weast || dir == Direction.South) {
                        continue;
                    }
                    break;
                case ALL:
                default:
                    break;
            }
            String text = aGL.getLabString();
            if (text == null || text.isEmpty()) {
                continue;
            }
            Coordinate point = aGL.getCoord();
            double[] sp = this.dataToJava2D(point.x, point.y);
            float xShift = 0.0f;
            float yShift = 0.0f;
            XAlign xa = XAlign.CENTER;
            YAlign ya = YAlign.CENTER;
            switch (dir) {
                case South:
                    yShift = gap;
                    ya = YAlign.TOP;
                    break;
                case North:
                    yShift = -gap;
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
                default:
                    break;
            }
            float bx = (float) sp[0] + xShift;
            float by = (float) sp[1] + yShift;
            int textWidth = fm.stringWidth(text);
            double left = bx;
            if (xa == XAlign.CENTER) {
                left -= textWidth / 2.0;
            } else if (xa == XAlign.RIGHT) {
                left -= textWidth;
            }
            double top = by;
            if (ya == YAlign.CENTER) {
                top -= fontHeight / 2.0;
            } else if (ya == YAlign.BOTTOM) {
                top -= fontHeight;
            }
            Extent box = new Extent(left, left + textWidth, top, top + fontHeight);
            boolean draw = true;
            for (Extent e : extentList) {
                if (box.minX < e.maxX && box.maxX > e.minX
                        && box.minY < e.maxY && box.maxY > e.minY) {
                    draw = false;
                    break;
                }
            }
            if (!draw) {
                continue;
            }
            extentList.add(box);
            Draw.drawString(g, bx, by, text, xa, ya, true);
        }
    }

    /**
     * Adapter that replaces the straight legacy graticule with the projected
     * map grid lines and draws the projection boundary around the data.
     */
    private class MapAdapter extends AdapterPlot2D {
        @Override
        protected void drawGridLine(Graphics2D g, Rectangle2D area) {
            if (mapPlot.getProjInfo() == null || mapPlot.getProjInfo().isLonLat()) {
                super.drawGridLine(g, area);
                return;
            }
            GridLine gridLine = mapPlot.getGridLine();
            if (!(gridLine instanceof MapGridLine3D)) {
                super.drawGridLine(g, area);
                return;
            }
            MapGridLine3D mapGridLine = (MapGridLine3D) gridLine;
            if (mapGridLine.isDrawXLine() && mapGridLine.getLongitudeLines() != null) {
                this.drawGraphic(g, mapGridLine.getLongitudeLines());
            }
            if (mapGridLine.isDrawYLine() && mapGridLine.getLatitudeLines() != null) {
                this.drawGraphic(g, mapGridLine.getLatitudeLines());
            }
        }

        @Override
        protected void drawGraph(Graphics2D g, Rectangle2D area) {
            this.drawBoundary(g, true);
            super.drawGraph(g, area);
            this.drawBoundary(g, false);
        }

        private void drawBoundary(Graphics2D g, boolean fill) {
            Graphic boundary = mapPlot.getBoundary();
            if (boundary == null || !(boundary.getLegendBreak() instanceof PolygonBreak)) {
                return;
            }
            PolygonBreak pb = (PolygonBreak) boundary.getLegendBreak().clone();
            if (fill) {
                if (!pb.isDrawFill()) {
                    return;
                }
                pb.setDrawOutline(false);
            } else {
                pb.setDrawFill(false);
                if (!pb.isDrawOutline()) {
                    return;
                }
            }
            this.drawGraphic(g, new Graphic(boundary.getGeometry(), pb), pb);
        }
    }
}
