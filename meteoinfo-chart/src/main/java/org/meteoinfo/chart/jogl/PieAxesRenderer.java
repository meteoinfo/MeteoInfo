package org.meteoinfo.chart.jogl;

import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;
import org.meteoinfo.chart.AspectType;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.ChartText3D;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.common.DataConvert;
import org.meteoinfo.common.XAlign;
import org.meteoinfo.common.YAlign;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Geometry;
import org.meteoinfo.geometry.legend.ColorBreak;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.geometry.special.Arc;

import java.awt.Color;
import java.awt.Font;
import java.awt.geom.Arc2D;
import java.util.List;

/**
 * Renderer for the polar/pie {@link PieAxes}.  The circular frame, polar grid,
 * angular/radial ticks and donut wedges are implementation details of this
 * renderer rather than methods on the plot model.
 */
public class PieAxesRenderer extends AxesRenderer {
    private final PieAxes piePlot;

    public PieAxesRenderer(PieAxes plot) {
        super(plot);
        this.piePlot = plot;
    }

    @Override
    protected boolean shouldRedrawFrameAboveData() {
        return false;
    }

    @Override
    protected float getExtraTitleTopSpace() {
        if (!this.piePlot.isPolarMode()) {
            return 0.0f;
        }
        Font tf = this.piePlot.getThetaTickFont();
        return (tf == null ? 14.0f : tf.getSize2D())
                + 6.0f * this.piePlot.dpiScale;
    }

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
        if (this.piePlot.background == null || this.piePlot.radius <= 0) {
            return;
        }
        float[] rgba = this.piePlot.background.getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glDisable(GL.GL_DEPTH_TEST);
        float z = this.piePlot.transform.zRender(this.piePlot.axesExtent.minZ);
        float cx = this.piePlot.transform.xRender(0);
        float cy = this.piePlot.transform.yRender(0);
        gl.glBegin(GL2.GL_TRIANGLE_FAN);
        gl.glVertex3f(cx, cy, z);
        for (int i = 0; i <= this.piePlot.circleSegments; i++) {
            double angle = 2.0 * Math.PI * i / this.piePlot.circleSegments;
            gl.glVertex3f(this.piePlot.transform.xRender(this.piePlot.radius * Math.cos(angle)),
                    this.piePlot.transform.yRender(this.piePlot.radius * Math.sin(angle)), z);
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
        if (!this.piePlot.displayXY || !this.piePlot.isPolarMode()) {
            return;
        }
        org.meteoinfo.chart.GridLine gridLine = this.piePlot.getGridLine();
        if (!gridLine.isDrawXLine() && !gridLine.isDrawYLine()) {
            return;
        }
        float[] rgba = gridLine.getColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(Math.max(1.0f, gridLine.getSize()) * this.piePlot.dpiScale);
        float z = this.piePlot.transform.zRender(this.piePlot.axesExtent.minZ);

        //Radial spokes
        if (gridLine.isDrawXLine() && this.piePlot.thetaTickLocations != null) {
            gl.glBegin(GL2.GL_LINES);
            for (Double angle : this.piePlot.thetaTickLocations) {
                if (angle == null || Double.isNaN(angle)) {
                    continue;
                }
                double rad = Math.toRadians(angle);
                double cos = Math.cos(rad);
                double sin = Math.sin(rad);
                gl.glVertex3f(this.piePlot.transform.xRender(this.piePlot.bottom * cos),
                        this.piePlot.transform.yRender(this.piePlot.bottom * sin), z);
                gl.glVertex3f(this.piePlot.transform.xRender(this.piePlot.radius * cos),
                        this.piePlot.transform.yRender(this.piePlot.radius * sin), z);
            }
            gl.glEnd();
        }

        //Concentric circles
        if (gridLine.isDrawYLine()) {
            for (Double value : this.piePlot.getRadiusTickValues()) {
                if (value == null || value < 0) {
                    continue;
                }
                double r = this.piePlot.bottom + value;
                if (r <= 0 || r >= this.piePlot.radius) {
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
        if (!this.piePlot.displayXY) {
            return;
        }
        gl.glDepthFunc(GL.GL_ALWAYS);
        float z = this.piePlot.transform.zRender(this.piePlot.axesExtent.minZ);

        if (this.piePlot.isDrawPolarFrame()) {
            float[] rgba = this.piePlot.frameColor.getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(Math.max(1.0f, this.piePlot.frameSize) * this.piePlot.dpiScale);
            this.drawCircle(gl, this.piePlot.radius, z);
        }

        if (this.piePlot.isPolarMode()) {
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
        if (this.piePlot.thetaTickLocations == null || this.piePlot.thetaTickLocations.isEmpty()) {
            return;
        }
        double tickLength = Math.max(this.piePlot.radius * 0.02, 1.0e-6);
        for (int i = 0; i < this.piePlot.thetaTickLocations.size(); i++) {
            Double angle = this.piePlot.thetaTickLocations.get(i);
            if (angle == null || Double.isNaN(angle)) {
                continue;
            }
            double rad = Math.toRadians(angle);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);

            //Optional short tick mark
            if (this.piePlot.drawPolarTickLine) {
                float[] rgba = this.piePlot.frameColor.getRGBComponents(null);
                gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
                gl.glLineWidth(Math.max(1.0f, this.piePlot.frameSize) * this.piePlot.dpiScale);
                gl.glBegin(GL2.GL_LINES);
                gl.glVertex3f(this.piePlot.transform.xRender(this.piePlot.radius * cos),
                        this.piePlot.transform.yRender(this.piePlot.radius * sin), z);
                gl.glVertex3f(this.piePlot.transform.xRender((this.piePlot.radius + tickLength) * cos),
                        this.piePlot.transform.yRender((this.piePlot.radius + tickLength) * sin), z);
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
            double r = this.piePlot.radius + tickLength * (this.piePlot.drawPolarTickLine ? 2.5 : 1.2);
            this.drawString(gl, label, this.piePlot.thetaTickFont, this.piePlot.thetaTickColor,
                    this.piePlot.transform.xRender(r * cos), this.piePlot.transform.yRender(r * sin),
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
        List<Double> values = this.piePlot.getRadiusTickValues();
        if (values == null || values.isEmpty()) {
            return;
        }
        double rad = Math.toRadians(this.piePlot.radiusTickLabelPos);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        //Shift the labels a few pixels outward so the grid line/circle does
        //not run through the text (especially the outermost tick on the frame).
        float shift = 5.0f * this.piePlot.dpiScale;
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
            double r = this.piePlot.bottom + value;
            if (r > this.piePlot.radius + 1.0e-9) {
                continue;
            }
            String label = this.getRadiusTickLabel(i, value);
            if (label == null || label.isEmpty()) {
                continue;
            }
            this.drawString(gl, label, this.piePlot.radiusTickFont, this.piePlot.radiusTickColor,
                    this.piePlot.transform.xRender(r * cos), this.piePlot.transform.yRender(r * sin),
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
        if (this.piePlot.thetaTickLabels != null && index < this.piePlot.thetaTickLabels.size()) {
            return this.piePlot.thetaTickLabels.get(index);
        }
        double angle = this.piePlot.thetaTickLocations.get(index);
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
        if (this.piePlot.radiusTickLabels != null && index < this.piePlot.radiusTickLabels.size()) {
            return this.piePlot.radiusTickLabels.get(index);
        }
        if ("%".equals(this.piePlot.radiusTickFormat)) {
            double pct = Math.round(value * 100.0 * 1.0e6) / 1.0e6;
            return DataConvert.removeTailingZeros(String.valueOf(pct)) + "%";
        }
        return DataConvert.removeTailingZeros(String.valueOf(value));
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
        int segments = Math.max(36, this.piePlot.circleSegments);
        gl.glBegin(GL2.GL_LINE_LOOP);
        for (int i = 0; i < segments; i++) {
            double angle = 2.0 * Math.PI * i / segments;
            gl.glVertex3f(this.piePlot.transform.xRender(r * Math.cos(angle)),
                    this.piePlot.transform.yRender(r * Math.sin(angle)), z);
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
        boolean clip = this.piePlot.clipPlane;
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
        float z = this.piePlot.transform.zRender(zValue);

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
                gl.glVertex3f(this.piePlot.transform.xRender(outer[i][0]),
                        this.piePlot.transform.yRender(outer[i][1]), z);
                gl.glVertex3f(this.piePlot.transform.xRender(inner[i][0]),
                        this.piePlot.transform.yRender(inner[i][1]), z);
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
                    * this.piePlot.dpiScale);
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i <= segments; i++) {
                gl.glVertex3f(this.piePlot.transform.xRender(outer[i][0]),
                        this.piePlot.transform.yRender(outer[i][1]), z);
            }
            gl.glEnd();
            gl.glBegin(GL2.GL_LINE_STRIP);
            for (int i = 0; i <= segments; i++) {
                gl.glVertex3f(this.piePlot.transform.xRender(inner[i][0]),
                        this.piePlot.transform.yRender(inner[i][1]), z);
            }
            gl.glEnd();
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(this.piePlot.transform.xRender(outer[0][0]),
                    this.piePlot.transform.yRender(outer[0][1]), z);
            gl.glVertex3f(this.piePlot.transform.xRender(inner[0][0]),
                    this.piePlot.transform.yRender(inner[0][1]), z);
            gl.glVertex3f(this.piePlot.transform.xRender(outer[segments][0]),
                    this.piePlot.transform.yRender(outer[segments][1]), z);
            gl.glVertex3f(this.piePlot.transform.xRender(inner[segments][0]),
                    this.piePlot.transform.yRender(inner[segments][1]), z);
            gl.glEnd();
        }
    }
}
