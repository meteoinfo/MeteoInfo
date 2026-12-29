package org.meteoinfo.chart.jogl;

import com.jogamp.common.nio.Buffers;
import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLAutoDrawable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.meteoinfo.chart.*;
import org.meteoinfo.chart.graphic.*;
import org.meteoinfo.chart.render.jogl.EarthVolumeRender;
import org.meteoinfo.common.*;
import org.meteoinfo.geometry.*;
import org.meteoinfo.geometry.legend.*;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * Renderer for a spherical {@link EarthAxes}.  It keeps the Earth-specific
 * camera projection, Z-axis, volume ray casting and display loop out of the
 * plot model.
 */
public class EarthAxesRenderer extends AxesRenderer {
    private final EarthAxes earthPlot;

    public EarthAxesRenderer(EarthAxes plot) {
        super(plot);
        this.earthPlot = plot;
    }

    protected Extent getClipExtent() {
        return this.earthPlot.graphicExtent;
    }

    public void display(GLAutoDrawable drawable) {
        this.updateSurfaceScale(drawable);
        final GL2 gl = drawable.getGL().getGL2();
        gl.glLoadIdentity();

        Color bg = this.earthPlot.background == null ? Color.white : this.earthPlot.background;
        float[] rgba = bg.getRGBComponents(null);
        gl.glClearColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glClear(GL2.GL_COLOR_BUFFER_BIT | GL2.GL_DEPTH_BUFFER_BIT | GL2.GL_STENCIL_BUFFER_BIT);

        this.updateTextRender(this.earthPlot.xAxis.getTickLabelFont());

        //Set light position - follow glLoadIdentity
        this.earthPlot.lighting.setPosition(gl);

        gl.glPushMatrix();

        this.modelViewMatrix = new Matrix4f();
        if (this.earthPlot.pitchAngle != 0) {
            float ss = this.earthPlot.getScale();
            this.modelViewMatrix.translate(0, 0, ss);
            this.modelViewMatrix.rotate((float) Math.toRadians(70.f * (this.earthPlot.pitchAngle / 90.f)), 1.0f, 0.0f, 0.0f);
            this.modelViewMatrix.translate(0, 0, -ss);
        }
        this.modelViewMatrix.rotate((float) Math.toRadians(this.earthPlot.angleX), 1.0f, 0.0f, 0.0f);
        this.modelViewMatrix.rotate((float) Math.toRadians(this.earthPlot.angleY), 0.0f, 0.0f, 1.0f);
        if (this.earthPlot.headAngle != 0) {
            this.modelViewMatrix.rotate((float) Math.toRadians(this.earthPlot.headAngle), 0.0f, 1.0f, 0.0f);
        }
        this.modelViewMatrixR = new Matrix4f(this.modelViewMatrix);

        Vector3f center = this.earthPlot.transform.getCenter();
        Vector3f scale = this.earthPlot.transform.getScale();
        this.modelViewMatrix.scale(scale);
        this.modelViewMatrix.translate(center.negate());

        FloatBuffer fb = Buffers.newDirectFloatBuffer(16);
        gl.glLoadMatrixf(this.modelViewMatrix.get(fb));

        /*if (this.earthPlot.pitchAngle != 0) {
            float scale = this.earthPlot.getScale();
            gl.glTranslatef(0, 0, scale);
            gl.glRotatef(70.f * (this.earthPlot.pitchAngle / 90.f), 1.0f, 0.0f, 0.0f);
            gl.glTranslatef(0, 0, -scale);
        }
        gl.glRotatef(this.earthPlot.angleX, 1.0f, 0.0f, 0.0f);
        gl.glRotatef(this.earthPlot.angleY, 0.0f, 0.0f, 1.0f);
        if (this.earthPlot.headAngle != 0) {
            gl.glRotatef(this.earthPlot.headAngle, 0.0f, 1.0f, 0.0f);
        }*/

        this.updateMatrix(gl);
        this.captureDataMatrices();

        //Lighting
        this.setLight(gl);

        for (int m = 0; m < this.earthPlot.graphics.getNumGraphics(); m++) {
            Graphic graphic = this.earthPlot.graphics.get(m);
            this.drawGraphics(gl, graphic);
        }

        //Stop lighting
        if (this.earthPlot.lighting.isEnable()) {
            this.earthPlot.lighting.stop(gl);
        }

        //Draw axis
        this.drawAllZAxis(gl);

        //Draw legend
        gl.glPopMatrix();
        this.updateMatrix(gl);
        if (!this.earthPlot.legends.isEmpty()) {
            ChartColorBar legend = (ChartColorBar) this.earthPlot.legends.get(0);
            if (legend.getLegendScheme().getColorMap() == null)
                this.drawLegend(gl, legend);
            else
                this.drawColorbar(gl, legend);
        }

        //Draw title
        this.drawTitle();

        this.textRenderer.dispose();
        this.textRenderer = null;

        gl.glFlush();

        /*//Do screenshot
        if (this.earthPlot.doScreenShot) {
            AWTGLReadBufferUtil glReadBufferUtil = new AWTGLReadBufferUtil(drawable.getGLProfile(), false);
            this.earthPlot.screenImage = glReadBufferUtil.readPixelsToBufferedImage(drawable.getGL(), true);
            this.earthPlot.doScreenShot = false;
        }*/

        //Disable always update buffers
        if (this.earthPlot.alwaysUpdateBuffers)
            this.earthPlot.alwaysUpdateBuffers = false;
    }

    @Override
    public Point2D dataToScreen(double x, double y, double z) {
        Vector3f xyz = SphericalTransform.transform((float) x, (float) y, (float) z);
        return super.dataToScreen(xyz.x, xyz.y, xyz.z);
    }

    protected void drawZAxis(GL2 gl, PointF loc) {
        float[] rgba;
        float x, y, z, v;
        int skip = 1;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;

        //z axis line
        rgba = this.earthPlot.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.earthPlot.zAxis.getLineWidth() * this.earthPlot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        Vector3f xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.earthPlot.getDataExtent().minZ);
        x = xyz.x;
        y = xyz.y;
        z = xyz.z;
        gl.glVertex3f(x, y, z);
        xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.earthPlot.getDataExtent().maxZ);
        x = xyz.x;
        y = xyz.y;
        z = xyz.z;
        gl.glVertex3f(x, y, z);
        gl.glEnd();

        //z axis ticks
        this.earthPlot.zAxis.updateTickLabels();
        List<ChartText> tlabs = this.earthPlot.zAxis.getTickLabels();
        //float axisLen = this.earthPlot.toScreenLength(x, y, zMin, x, y, zMax);
        //skip = getLabelGap(this.earthPlot.zAxis.getTickLabelFont(), tlabs, axisLen);
        float x1 = x;
        float y1 = y;
        float tickLen = this.earthPlot.zAxis.getTickLength() * this.earthPlot.lenScale;
        xAlign = XAlign.RIGHT;
        yAlign = YAlign.CENTER;
        Vector3f center = this.earthPlot.transform.getCenter();
        strWidth = 0.0f;
        for (int i = 0; i < this.earthPlot.zAxis.getTickValues().length; i += skip) {
            v = (float) this.earthPlot.zAxis.getTickValues()[i];
            if (v < this.earthPlot.getDataExtent().minZ || v > this.earthPlot.getDataExtent().maxZ) {
                continue;
            }

            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            x = xyz.x;
            y = xyz.y;
            z = xyz.z;
            x1 = x;
            y1 = y;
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
            if (i == tlabs.size()) {
                break;
            }

            //Draw tick line
            rgba = this.earthPlot.zAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.earthPlot.zAxis.getLineWidth() * this.earthPlot.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(x, y, z);
            gl.glVertex3f(x1, y1, z);
            gl.glEnd();

            //Draw tick label
            rect = drawString(gl, tlabs.get(i), x1, y1, z, xAlign, yAlign, -this.earthPlot.tickSpace, 0);
            if (strWidth < rect.getWidth()) {
                strWidth = (float) rect.getWidth();
            }
        }

        //Draw z axis label
        ChartText label = this.earthPlot.zAxis.getLabel();
        if (label != null) {
            v = (float) (this.earthPlot.getDataExtent().minZ + this.earthPlot.getDataExtent().maxZ) / 2;
            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            x = xyz.x;
            y = xyz.y;
            z = xyz.z;
            x1 = x;
            y1 = y;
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
            float yShift = strWidth + this.earthPlot.tickSpace * 3;
            drawString(gl, label, x1, y1, z, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
        }
    }

    protected void drawZAxis(GL2 gl, ZAxisOption zAxisOption) {
        Matrix4f mvMatrix = this.toMatrix(this.mvmatrix);
        gl.glPushMatrix();

        float[] rgba;
        float v;
        int skip = 1;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;

        PointF loc = zAxisOption.getLocation();
        boolean left = zAxisOption.isLeft();

        //z axis line
        rgba = this.earthPlot.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.earthPlot.zAxis.getLineWidth() * this.earthPlot.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        Vector3f xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.earthPlot.getDataExtent().minZ);
        //xyz = this.earthPlot.transform.transform(xyz);
        gl.glVertex3f(xyz.x, xyz.y, xyz.z);
        Vector3f xyz1 = SphericalTransform.transform(loc.X, loc.Y, (float) this.earthPlot.getDataExtent().maxZ);
        //xyz1 = this.earthPlot.transform.transform(xyz1);
        gl.glVertex3f(xyz1.x, xyz1.y, xyz1.z);
        gl.glEnd();

        //Load identity
        gl.glLoadIdentity();
        this.updateMatrix(gl);

        //z axis ticks positions
        this.earthPlot.zAxis.updateTickLabels();
        List<ChartText> tlabs = this.earthPlot.zAxis.getTickLabels();
        float tickLen = this.earthPlot.zAxis.getTickLength() * this.earthPlot.lenScale;
        xAlign = XAlign.RIGHT;
        yAlign = YAlign.CENTER;
        strWidth = 0.0f;
        for (int i = 0; i < this.earthPlot.zAxis.getTickValues().length; i += skip) {
            v = (float) this.earthPlot.zAxis.getTickValues()[i];
            if (v < this.earthPlot.getDataExtent().minZ || v > this.earthPlot.getDataExtent().maxZ) {
                continue;
            }

            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            //xyz = this.earthPlot.transform.transform(xyz);
            mvMatrix.transformPosition(xyz);
            xyz1 = new Vector3f(xyz.x, xyz.y, xyz.z);
            float xShift;
            if (left) {
                xyz1.x -= tickLen;
                xAlign = XAlign.RIGHT;
                xShift = -this.earthPlot.tickSpace;
            } else {
                xyz1.x += tickLen;
                xAlign = XAlign.LEFT;
                xShift = this.earthPlot.tickSpace;
            }
            if (i == tlabs.size()) {
                break;
            }

            //Draw tick line
            rgba = this.earthPlot.zAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.earthPlot.zAxis.getLineWidth() * this.earthPlot.dpiScale);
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
        ChartText label = this.earthPlot.zAxis.getLabel();
        if (label != null) {
            v = (float) (this.earthPlot.getDataExtent().minZ + this.earthPlot.getDataExtent().maxZ) / 2;
            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            //xyz = this.earthPlot.transform.transform(xyz);
            mvMatrix.transformPosition(xyz);
            if (left) {
                xyz.x -= tickLen;
                float yShift = strWidth + this.earthPlot.tickSpace * 3;
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
            } else {
                xyz.x += tickLen;
                float yShift = -(strWidth + this.earthPlot.tickSpace * 3);
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.TOP, 90.f, 0, yShift);
            }
        }

        gl.glPopMatrix();
        this.updateMatrix(gl);
    }

    protected void drawGraphics(GL2 gl, Graphic graphic) {
        if (graphic instanceof VolumeGraphic) {
            VolumeGraphic volume = (VolumeGraphic) graphic;
            if (!volume.isSpherical()) {
                // Not transformed to the earth shell - draw as a normal 3D volume
                super.drawGraphics(gl, graphic);
                return;
            }
            try {
                EarthVolumeRender render;
                if (!this.renderMap.containsKey(graphic)) {
                    this.renderMap.put(graphic, new EarthVolumeRender(gl, volume));
                }
                render = (EarthVolumeRender) this.renderMap.get(graphic);
                render.setRadius(this.earthPlot.getRadius());
                render.setDpiScale(this.earthPlot.dpiScale);
                render.setTransform(this.earthPlot.transform, this.earthPlot.alwaysUpdateBuffers);
                render.setOrthographic(this.earthPlot.orthographic);
                render.updateMatrix();
                render.draw();
            } catch (Exception e) {
                e.printStackTrace();
            }
        } else {
            super.drawGraphics(gl, graphic);
        }
    }
}
