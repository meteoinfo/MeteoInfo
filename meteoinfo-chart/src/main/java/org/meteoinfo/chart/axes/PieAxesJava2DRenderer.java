package org.meteoinfo.chart.axes;

import org.meteoinfo.chart.GridLine;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.common.DataConvert;
import org.meteoinfo.common.XAlign;
import org.meteoinfo.common.YAlign;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.legend.ColorBreak;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.geometry.special.Arc;
import org.meteoinfo.render.java2d.Draw;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.BasicStroke;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Java2D renderer for {@link PieAxes}.  Pie wedges, labels and the circular
 * polar frame/ticks are drawn as true vector graphics.  Polar grids and donut
 * wedges (arcs with a wedge width) need special handling because the legacy
 * Plot2D arc renderer assumes a full pie wedge.
 */
public class PieAxesJava2DRenderer extends AxesJava2DRenderer {

    private final PieAxes piePlot;

    public PieAxesJava2DRenderer(PieAxes plot) {
        super(plot);
        this.piePlot = plot;
    }

    @Override
    protected AdapterPlot2D createAdapter() {
        return new PieAdapter();
    }

    @Override
    protected void draw2D(Graphics2D g, Rectangle2D area) {
        AdapterPlot2D p = this.prepareAdapter();
        //Pie axes are not rectangular axes: there is no box, tick labels or
        //rectangular grid.  The circular frame and polar decorations are
        //drawn separately below.
        p.setAxisOn(false);
        p.setDrawNeatLine(false);
        p.setClip(false);
        p.setBackground(null);
        if (this.piePlot.getBackground() != null && this.piePlot.getRadius() > 0) {
            this.fillBackgroundCircle(g);
        }
        p.draw(g, area);
        if (this.piePlot.displayXY) {
            this.drawPolarFrame(g);
            if (this.piePlot.isPolarMode()) {
                this.drawPolarTicks(g);
            }
        }
    }

    private void fillBackgroundCircle(Graphics2D g) {
        double[] c = this.dataToJava2D(0, 0);
        double[] xr = this.dataToJava2D(this.piePlot.getRadius(), 0);
        double[] yr = this.dataToJava2D(0, this.piePlot.getRadius());
        double rx = Math.abs(xr[0] - c[0]);
        double ry = Math.abs(yr[1] - c[1]);
        g.setColor(this.piePlot.getBackground());
        g.fill(new Ellipse2D.Double(c[0] - rx, c[1] - ry, 2 * rx, 2 * ry));
    }

    private void drawPolarFrame(Graphics2D g) {
        if (!this.piePlot.isDrawPolarFrame() || this.piePlot.getRadius() <= 0) {
            return;
        }
        double[] c = this.dataToJava2D(0, 0);
        double[] xr = this.dataToJava2D(this.piePlot.getRadius(), 0);
        double[] yr = this.dataToJava2D(0, this.piePlot.getRadius());
        double rx = Math.abs(xr[0] - c[0]);
        double ry = Math.abs(yr[1] - c[1]);
        g.setColor(this.piePlot.getFrameColor());
        g.setStroke(new BasicStroke(Math.max(1.0f, this.piePlot.getFrameSize())));
        g.draw(new Ellipse2D.Double(c[0] - rx, c[1] - ry, 2 * rx, 2 * ry));
    }

    private void drawPolarTicks(Graphics2D g) {
        List<Double> thetaValues = this.piePlot.getThetaTickLocations();
        List<String> thetaLabels = this.piePlot.getThetaTickLabels();
        double radius = this.piePlot.getRadius();
        double tickLength = Math.max(radius * 0.02, 1.0e-6);
        boolean drawTickLine = this.piePlot.isDrawPolarTickLine();
        Font thetaFont = this.piePlot.getThetaTickFont();
        Color thetaColor = this.piePlot.getThetaTickColor();
        if (thetaValues != null) {
            for (int i = 0; i < thetaValues.size(); i++) {
                Double angle = thetaValues.get(i);
                if (angle == null || Double.isNaN(angle)) {
                    continue;
                }
                double rad = Math.toRadians(angle);
                double cos = Math.cos(rad);
                double sin = Math.sin(rad);
                if (drawTickLine) {
                    double[] a = this.dataToJava2D(radius * cos, radius * sin);
                    double[] b = this.dataToJava2D((radius + tickLength) * cos,
                            (radius + tickLength) * sin);
                    g.setColor(this.piePlot.getFrameColor());
                    g.setStroke(new BasicStroke(Math.max(1.0f, this.piePlot.getFrameSize())));
                    g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
                }
                String label = this.getThetaTickLabel(i, angle, thetaLabels);
                if (label == null || label.isEmpty()) {
                    continue;
                }
                double r = radius + tickLength * (drawTickLine ? 2.5 : 1.2);
                double[] p = this.dataToJava2D(r * cos, r * sin);
                XAlign xa;
                if (Math.abs(cos) < 0.1) {
                    xa = XAlign.CENTER;
                } else {
                    xa = cos > 0 ? XAlign.LEFT : XAlign.RIGHT;
                }
                YAlign ya;
                if (Math.abs(sin) < 0.1) {
                    ya = YAlign.CENTER;
                } else {
                    ya = sin > 0 ? YAlign.BOTTOM : YAlign.TOP;
                }
                g.setFont(thetaFont);
                g.setColor(thetaColor);
                Draw.drawString(g, (float) p[0], (float) p[1], label, xa, ya, true);
            }
        }

        List<Double> values = this.piePlot.getRadiusTickValues();
        List<String> labels = this.piePlot.getRadiusTickLabels();
        if (values == null) {
            return;
        }
        double labelAngle = Math.toRadians(this.piePlot.getRadiusTickLabelPos());
        double labelCos = Math.cos(labelAngle);
        double labelSin = Math.sin(labelAngle);
        Font radiusFont = this.piePlot.getRadiusTickFont();
        Color radiusColor = this.piePlot.getRadiusTickColor();
        for (int i = 0; i < values.size(); i++) {
            Double value = values.get(i);
            if (value == null || value <= 0) {
                continue;
            }
            double r = this.piePlot.getBottom() + value;
            if (r > radius + 1.0e-9) {
                continue;
            }
            String label = this.getRadiusTickLabel(i, value, labels);
            if (label == null || label.isEmpty()) {
                continue;
            }
            double[] p = this.dataToJava2D(r * labelCos, r * labelSin);
            g.setFont(radiusFont);
            g.setColor(radiusColor);
            Draw.drawString(g, (float) (p[0] + labelCos * 5.0),
                    (float) (p[1] - labelSin * 5.0), label,
                    XAlign.CENTER, YAlign.CENTER, true);
        }
    }

    private String getThetaTickLabel(int index, double angle, List<String> labels) {
        if (labels != null && index < labels.size()) {
            return labels.get(index);
        }
        return DataConvert.removeTailingZeros(String.valueOf((float) angle))
                + String.valueOf((char) 186);
    }

    private String getRadiusTickLabel(int index, double value, List<String> labels) {
        if (labels != null && index < labels.size()) {
            return labels.get(index);
        }
        if ("%".equals(this.piePlot.getRadiusTickFormat())) {
            double pct = Math.round(value * 100.0 * 1.0e6) / 1.0e6;
            return DataConvert.removeTailingZeros(String.valueOf(pct)) + "%";
        }
        return DataConvert.removeTailingZeros(String.valueOf(value));
    }

    /**
     * Adapter that draws polar grid lines and donut arcs in data coordinates.
     */
    private class PieAdapter extends AdapterPlot2D {
        @Override
        protected void drawGridLine(Graphics2D g, Rectangle2D area) {
            if (!piePlot.displayXY || !piePlot.isPolarMode()) {
                return;
            }
            GridLine gridLine = piePlot.getGridLine();
            if (!gridLine.isDrawXLine() && !gridLine.isDrawYLine()) {
                return;
            }
            g.setColor(gridLine.getColor());
            g.setStroke(new BasicStroke(Math.max(1.0f, gridLine.getSize())));
            double radius = piePlot.getRadius();
            double bottom = piePlot.getBottom();
            if (gridLine.isDrawXLine()) {
                List<Double> thetaValues = piePlot.getThetaTickLocations();
                if (thetaValues != null) {
                    for (Double angle : thetaValues) {
                        if (angle == null || Double.isNaN(angle)) {
                            continue;
                        }
                        double rad = Math.toRadians(angle);
                        double cos = Math.cos(rad);
                        double sin = Math.sin(rad);
                        double[] a = this.project(bottom * cos, bottom * sin);
                        double[] b = this.project(radius * cos, radius * sin);
                        g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
                    }
                }
            }
            if (gridLine.isDrawYLine()) {
                List<Double> values = piePlot.getRadiusTickValues();
                if (values != null) {
                    for (Double value : values) {
                        if (value == null || value < 0) {
                            continue;
                        }
                        double r = bottom + value;
                        if (r <= 0 || r >= radius) {
                            continue;
                        }
                        double[] c = this.project(0, 0);
                        double[] xr = this.project(r, 0);
                        double[] yr = this.project(0, r);
                        double rx = Math.abs(xr[0] - c[0]);
                        double ry = Math.abs(yr[1] - c[1]);
                        g.draw(new Ellipse2D.Double(c[0] - rx, c[1] - ry, 2 * rx, 2 * ry));
                    }
                }
            }
        }

        @Override
        protected void drawGraphic(Graphics2D g, Graphic graphic) {
            if (graphic instanceof GraphicCollection) {
                GraphicCollection gc = (GraphicCollection) graphic;
                boolean hasDonut = false;
                for (Graphic child : gc.getGraphics()) {
                    if (child.getGeometry() instanceof Arc) {
                        Arc arc = (Arc) child.getGeometry();
                        if (arc.getWedgeWidth() != null && arc.getWedgeWidth() > 0
                                && arc.getClosure() == Arc2D.PIE) {
                            hasDonut = true;
                            break;
                        }
                    }
                }
                if (hasDonut) {
                    for (Graphic child : gc.getGraphics()) {
                        if (child.getGeometry() instanceof Arc) {
                            Arc arc = (Arc) child.getGeometry();
                            if (arc.getWedgeWidth() != null && arc.getWedgeWidth() > 0
                                    && arc.getClosure() == Arc2D.PIE) {
                                this.drawDonutArc(g, child, arc);
                            } else {
                                super.drawGraphic(g, child);
                            }
                        } else {
                            super.drawGraphic(g, child);
                        }
                    }
                    return;
                }
            }
            if (graphic.getGeometry() instanceof Arc) {
                Arc arc = (Arc) graphic.getGeometry();
                Float wedgeWidth = arc.getWedgeWidth();
                if (wedgeWidth != null && wedgeWidth > 0
                        && arc.getClosure() == Arc2D.PIE) {
                    this.drawDonutArc(g, graphic, arc);
                    return;
                }
            }
            super.drawGraphic(g, graphic);
        }

        private double[] project(double x, double y) {
            Coordinate sp = this.transData.transform(new Coordinate(x, y));
            return new double[]{sp.x, sp.y};
        }

        private void drawDonutArc(Graphics2D g, Graphic graphic, Arc arc) {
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
                super.drawGraphic(g, graphic);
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
            double[][] outer = new double[segments + 1][2];
            double[][] inner = new double[segments + 1][2];
            for (int i = 0; i <= segments; i++) {
                double theta = Math.toRadians(startAngle + (double) sweepAngle * i / segments);
                double cos = Math.cos(theta);
                double sin = Math.sin(theta);
                double px = a * cos;
                double py = b * sin;
                outer[i] = this.project(center.x + px * cosR - py * sinR,
                        center.y + px * sinR + py * cosR);
                px = ai * cos;
                py = bi * sin;
                inner[i] = this.project(center.x + px * cosR - py * sinR,
                        center.y + px * sinR + py * cosR);
            }
            Path2D.Double path = new Path2D.Double();
            path.moveTo(outer[0][0], outer[0][1]);
            for (int i = 1; i <= segments; i++) {
                path.lineTo(outer[i][0], outer[i][1]);
            }
            for (int i = segments; i >= 0; i--) {
                path.lineTo(inner[i][0], inner[i][1]);
            }
            path.closePath();

            ColorBreak cb = graphic.getLegendBreak();
            PolygonBreak pb = cb instanceof PolygonBreak ? (PolygonBreak) cb : null;
            if (pb == null || pb.isDrawFill()) {
                g.setColor(cb != null && cb.getColor() != null ? cb.getColor() : Color.CYAN);
                g.fill(path);
            }
            if (pb == null || pb.isDrawOutline()) {
                g.setColor(pb != null && pb.getOutlineColor() != null
                        ? pb.getOutlineColor() : Color.BLACK);
                g.setStroke(new BasicStroke(Math.max(1.0f,
                        pb != null ? pb.getOutlineSize() : 1.0f)));
                g.draw(path);
            }
        }
    }
}
