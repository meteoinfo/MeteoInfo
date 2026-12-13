package org.meteoinfo.chart.jogl;

import com.jogamp.common.nio.Buffers;
import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLAutoDrawable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.meteoinfo.chart.ChartColorBar;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.geo.ProjectUtil;
import org.meteoinfo.chart.graphic.GraphicFactory;
import org.meteoinfo.chart.graphic.QuadMeshGraphic;
import org.meteoinfo.chart.graphic.VolumeGraphic;
import org.meteoinfo.chart.render.jogl.EarthVolumeRender;
import org.meteoinfo.common.*;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.legend.LegendManage;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.geometry.legend.LegendScheme;
import org.meteoinfo.geometry.legend.PolygonBreak;
import org.meteoinfo.geometry.GeometryType;
import org.meteoinfo.image.ImageUtil;
import org.meteoinfo.ndarray.Array;
import org.meteoinfo.ndarray.DataType;
import org.meteoinfo.ndarray.math.ArrayUtil;
import org.meteoinfo.projection.KnownCoordinateSystems;
import org.meteoinfo.projection.ProjectionInfo;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * 3D plot drawn on a spherical earth.
 * <p>
 * Graphics are added in geographic coordinates (longitude / latitude / altitude in km
 * above the earth surface) and are converted to earth centred cartesian coordinates by
 * {@link SphericalTransform}. A {@link VolumeGraphic} keeps its geographic extent and is
 * ray cast against the spherical shell sector between its altitude bounds by
 * {@link org.meteoinfo.chart.render.jogl.EarthVolumeRender}, so the volume follows the
 * curvature of the earth instead of the axis aligned box used by a plain 3D plot.
 */
public class EarthAxes extends Axes {
    // <editor-fold desc="Variables">
    private float radius = 6371.f;
    private QuadMeshGraphic surface;
    private Extent dataExtent;
    // </editor-fold>
    // <editor-fold desc="Constructor">
    /**
     * Constructor
     */
    public EarthAxes() {
        super();

        this.auto2D = false;
        //A globe must keep its shape: no stretch-to-fill by default.
        this.stretchToFill = false;
        this.projInfo = KnownCoordinateSystems.geographic.world.WGS1984;
        //earthSurface(50);
        //addGraphic(this.surface);
    }

    /**
     * Initialize angles
     */
    public void initAngles() {
        this.angleX = -45.f;
        this.angleY = 160.f;
        this.headAngle = 0.f;
        this.pitchAngle = 0.f;
    }

    // </editor-fold>
    // <editor-fold desc="GetSet">

    /**
     * Get earth radius
     * @return Earth radius
     */
    public float getRadius() {
        return this.radius;
    }

    /**
     * Set earth radius. The spherical transform uses a static radius, so it is kept in
     * sync here - the radius has to be set before graphics are added, afterwards the
     * already transformed graphics would not match the earth surface any more.
     *
     * @param value Earth radius
     */
    public void setRadius(float value) {
        if (value <= 0 || this.radius == value) {
            return;
        }
        this.radius = value;
        SphericalTransform.radius = value;
        // The volume shell mesh and the surface textures depend on the radius
        this.alwaysUpdateBuffers = true;
    }

    @Override
    public void setDrawExtent(Extent value) {
        this.drawExtent = ensureNonZeroExtent(value);
        this.transform.setExtent(this.drawExtent);
    }

    /**
     * Make sure the scene extent has non-zero ranges in all three dimensions.
     * A zero range would produce an infinite scale in {@link Transform}.
     *
     * @param value Extent
     * @return Non-zero extent
     */
    private static Extent ensureNonZeroExtent(Extent value) {
        Extent extent = (Extent) value.clone();
        extent.asNonZero();
        if (extent.getWidth() == 0) {
            extent.minX -= 1;
            extent.maxX += 1;
        }
        if (extent.getHeight() == 0) {
            extent.minY -= 1;
            extent.maxY += 1;
        }
        if (extent.getZLength() == 0) {
            extent.minZ -= 1;
            extent.maxZ += 1;
        }
        return extent;
    }

    /**
     * The scene coordinates of an earth plot are earth centred cartesian
     * coordinates.  Zooming changes the draw extent (the camera scale), not the
     * data bounds, so screen space point/line symbols must be clipped by the
     * full transformed graphic extent.  Otherwise zooming in would cull the
     * points on the earth surface.
     *
     * @return Clip extent
     */
    @Override
    protected Extent getClipExtent() {
        return this.graphicExtent;
    }

    // </editor-fold>
    // <editor-fold desc="Method">

    void updateDataExtent() {
        xAxis.setMinMaxValue(dataExtent.minX, dataExtent.maxX);
        yAxis.setMinMaxValue(dataExtent.minY, dataExtent.maxY);
        zAxis.setMinMaxValue(dataExtent.minZ, dataExtent.maxZ);
    }

    /**
     * Transform a geographic coordinate to a pixel coordinate of the canvas.
     * The longitude / latitude / altitude position is converted to the earth
     * centred cartesian scene coordinates before the camera projection is
     * applied.
     *
     * @param x Longitude
     * @param y Latitude
     * @param z Altitude above the earth surface in km
     * @return Pixel coordinate of the canvas
     */
    @Override
    public Point2D dataToScreen(double x, double y, double z) {
        Vector3f xyz = SphericalTransform.transform((float) x, (float) y, (float) z);
        return super.dataToScreen(xyz.x, xyz.y, xyz.z);
    }

    /**
     * Add a graphic
     * @param graphic The graphic
     */
    @Override
    public void addGraphic(Graphic graphic) {
        // dataExtent keeps the geographic meaning (lon/lat/alt) for the axis ticks,
        // while the graphic collection extent is the transformed ECEF box for the scene scale.
        if (this.dataExtent == null) {
            this.dataExtent = (Extent) graphic.getExtent().clone();
        } else {
            this.dataExtent = this.dataExtent.union(graphic.getExtent());
        }
        updateDataExtent();

        this.graphics.add(SphericalTransform.transform(graphic));
        Extent ex = ensureNonZeroExtent(this.graphics.getExtent());
        this.graphicExtent = ex;
        this.setDrawExtent((Extent) ex.clone());
        // A volume renderer keeps its own GPU buffers / textures, refresh them
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Add a graphic
     *
     * @param index The index
     * @param graphic The graphic
     */
    @Override
    public void addGraphic(int index, Graphic graphic) {
        if (this.dataExtent == null) {
            this.dataExtent = (Extent) graphic.getExtent().clone();
        } else {
            this.dataExtent = this.dataExtent.union(graphic.getExtent());
        }
        updateDataExtent();

        this.graphics.add(index, SphericalTransform.transform(graphic));
        Extent ex = ensureNonZeroExtent(this.graphics.getExtent());
        this.graphicExtent = ex;
        this.setDrawExtent((Extent) ex.clone());
        this.alwaysUpdateBuffers = true;
    }

    /**
     * Add a graphic
     *
     * @param graphic The graphic
     * @param proj The graphic projection
     */
    @Override
    public void addGraphic(Graphic graphic, ProjectionInfo proj) {
        if (! proj.equals(this.projInfo)) {
            Graphic nGraphic = ProjectUtil.projectGraphic(graphic, proj, this.projInfo);
            addGraphic(nGraphic);
        } else {
            addGraphic(graphic);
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
        if (! proj.equals(this.projInfo)) {
            Graphic nGraphic = ProjectUtil.projectGraphic(graphic, proj, this.projInfo);
            addGraphic(index, nGraphic);
        } else {
            addGraphic(index, graphic);
        }
    }

    /**
     * Set earth surface
     * @param n The sphere has n*n faces
     */
    public QuadMeshGraphic earthSurface(int n) {
        Array lon = ArrayUtil.lineSpace(-180.f, 180.f, n + 1, true);
        Array lat = ArrayUtil.lineSpace(-90.f, 90.f, n + 1, true);
        lat = lat.flip(0).copy();
        Array[] lonlat = ArrayUtil.meshgrid(lon, lat);
        lon = lonlat[0];
        lat = lonlat[1];
        Array alt = ArrayUtil.zeros(lon.getShape(), DataType.FLOAT);
        LegendScheme ls = LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, Color.cyan, 1);
        ((PolygonBreak) ls.getLegendBreak(0)).setDrawOutline(false);
        ((PolygonBreak) ls.getLegendBreak(0)).setOutlineColor(Color.white);
        surface = GraphicFactory.surface(lon, lat, alt, ls);
        surface.setFaceInterp(true);

        return surface;
    }

    /**
     * Set earth image
     * @param imageFile
     * @throws IOException
     */
    public void earthImage(String imageFile) throws IOException {
        BufferedImage image = ImageUtil.imageLoad(imageFile);
        if (this.surface == null) {
            this.earthSurface(50);
            this.addGraphic(this.surface);
        }
        this.surface.setImage(image);
    }

    @Override
    public void display(GLAutoDrawable drawable) {
        this.updateSurfaceScale(drawable);
        final GL2 gl = drawable.getGL().getGL2();
        gl.glLoadIdentity();

        Color bg = this.background == null ? Color.white : this.background;
        float[] rgba = bg.getRGBComponents(null);
        gl.glClearColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glClear(GL2.GL_COLOR_BUFFER_BIT | GL2.GL_DEPTH_BUFFER_BIT | GL2.GL_STENCIL_BUFFER_BIT);

        this.updateTextRender(this.xAxis.getTickLabelFont());

        //Set light position - follow glLoadIdentity
        this.lighting.setPosition(gl);

        gl.glPushMatrix();

        this.modelViewMatrix = new Matrix4f();
        if (pitchAngle != 0) {
            float ss = getScale();
            modelViewMatrix.translate(0, 0, ss);
            modelViewMatrix.rotate((float) Math.toRadians(70.f * (pitchAngle / 90.f)), 1.0f, 0.0f, 0.0f);
            modelViewMatrix.translate(0, 0, -ss);
        }
        modelViewMatrix.rotate((float) Math.toRadians(angleX), 1.0f, 0.0f, 0.0f);
        modelViewMatrix.rotate((float) Math.toRadians(angleY), 0.0f, 0.0f, 1.0f);
        if (headAngle != 0) {
            modelViewMatrix.rotate((float) Math.toRadians(headAngle), 0.0f, 1.0f, 0.0f);
        }
        modelViewMatrixR = new Matrix4f(modelViewMatrix);

        Vector3f center = transform.getCenter();
        Vector3f scale = transform.getScale();
        modelViewMatrix.scale(scale);
        modelViewMatrix.translate(center.negate());

        FloatBuffer fb = Buffers.newDirectFloatBuffer(16);
        gl.glLoadMatrixf(modelViewMatrix.get(fb));

        /*if (pitchAngle != 0) {
            float scale = getScale();
            gl.glTranslatef(0, 0, scale);
            gl.glRotatef(70.f * (pitchAngle / 90.f), 1.0f, 0.0f, 0.0f);
            gl.glTranslatef(0, 0, -scale);
        }
        gl.glRotatef(angleX, 1.0f, 0.0f, 0.0f);
        gl.glRotatef(angleY, 0.0f, 0.0f, 1.0f);
        if (headAngle != 0) {
            gl.glRotatef(headAngle, 0.0f, 1.0f, 0.0f);
        }*/

        this.updateMatrix(gl);

        //Lighting
        this.setLight(gl);

        for (int m = 0; m < this.graphics.getNumGraphics(); m++) {
            Graphic graphic = this.graphics.get(m);
            drawGraphics(gl, graphic);
        }

        //Stop lighting
        if (this.lighting.isEnable()) {
            this.lighting.stop(gl);
        }

        //Draw axis
        this.drawAllZAxis(gl);

        //Draw legend
        gl.glPopMatrix();
        this.updateMatrix(gl);
        if (!this.legends.isEmpty()) {
            ChartColorBar legend = (ChartColorBar) this.legends.get(0);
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
        if (this.doScreenShot) {
            AWTGLReadBufferUtil glReadBufferUtil = new AWTGLReadBufferUtil(drawable.getGLProfile(), false);
            this.screenImage = glReadBufferUtil.readPixelsToBufferedImage(drawable.getGL(), true);
            this.doScreenShot = false;
        }*/

        //Disable always update buffers
        if (this.alwaysUpdateBuffers)
            this.alwaysUpdateBuffers = false;
    }

    @Override
    protected void drawZAxis(GL2 gl, PointF loc) {
        float[] rgba;
        float x, y, z, v;
        int skip = 1;
        XAlign xAlign;
        YAlign yAlign;
        Rectangle2D rect;
        float strWidth, strHeight;

        //z axis line
        rgba = this.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        Vector3f xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.dataExtent.minZ);
        x = xyz.x;
        y = xyz.y;
        z = xyz.z;
        gl.glVertex3f(x, y, z);
        xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.dataExtent.maxZ);
        x = xyz.x;
        y = xyz.y;
        z = xyz.z;
        gl.glVertex3f(x, y, z);
        gl.glEnd();

        //z axis ticks
        this.zAxis.updateTickLabels();
        List<ChartText> tlabs = this.zAxis.getTickLabels();
        //float axisLen = this.toScreenLength(x, y, zMin, x, y, zMax);
        //skip = getLabelGap(this.zAxis.getTickLabelFont(), tlabs, axisLen);
        float x1 = x;
        float y1 = y;
        float tickLen = this.zAxis.getTickLength() * this.lenScale;
        xAlign = XAlign.RIGHT;
        yAlign = YAlign.CENTER;
        Vector3f center = this.transform.getCenter();
        strWidth = 0.0f;
        for (int i = 0; i < this.zAxis.getTickValues().length; i += skip) {
            v = (float) this.zAxis.getTickValues()[i];
            if (v < dataExtent.minZ || v > dataExtent.maxZ) {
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
            rgba = this.zAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
            gl.glBegin(GL2.GL_LINES);
            gl.glVertex3f(x, y, z);
            gl.glVertex3f(x1, y1, z);
            gl.glEnd();

            //Draw tick label
            rect = drawString(gl, tlabs.get(i), x1, y1, z, xAlign, yAlign, -this.tickSpace, 0);
            if (strWidth < rect.getWidth()) {
                strWidth = (float) rect.getWidth();
            }
        }

        //Draw z axis label
        ChartText label = this.zAxis.getLabel();
        if (label != null) {
            v = (float) (dataExtent.minZ + dataExtent.maxZ) / 2;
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
            float yShift = strWidth + this.tickSpace * 3;
            drawString(gl, label, x1, y1, z, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
        }
    }

    protected void drawZAxis(GL2 gl, ZAxisOption zAxisOption) {
        Matrix4f mvMatrix = toMatrix(mvmatrix);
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
        rgba = this.zAxis.getLineColor().getRGBComponents(null);
        gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
        gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
        gl.glBegin(GL2.GL_LINES);
        Vector3f xyz = SphericalTransform.transform(loc.X, loc.Y, (float) this.dataExtent.minZ);
        //xyz = this.transform.transform(xyz);
        gl.glVertex3f(xyz.x, xyz.y, xyz.z);
        Vector3f xyz1 = SphericalTransform.transform(loc.X, loc.Y, (float) this.dataExtent.maxZ);
        //xyz1 = this.transform.transform(xyz1);
        gl.glVertex3f(xyz1.x, xyz1.y, xyz1.z);
        gl.glEnd();

        //Load identity
        gl.glLoadIdentity();
        this.updateMatrix(gl);

        //z axis ticks positions
        this.zAxis.updateTickLabels();
        List<ChartText> tlabs = this.zAxis.getTickLabels();
        float tickLen = this.zAxis.getTickLength() * this.lenScale;
        xAlign = XAlign.RIGHT;
        yAlign = YAlign.CENTER;
        strWidth = 0.0f;
        for (int i = 0; i < this.zAxis.getTickValues().length; i += skip) {
            v = (float) this.zAxis.getTickValues()[i];
            if (v < dataExtent.minZ || v > dataExtent.maxZ) {
                continue;
            }

            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            //xyz = this.transform.transform(xyz);
            mvMatrix.transformPosition(xyz);
            xyz1 = new Vector3f(xyz.x, xyz.y, xyz.z);
            float xShift;
            if (left) {
                xyz1.x -= tickLen;
                xAlign = XAlign.RIGHT;
                xShift = -this.tickSpace;
            } else {
                xyz1.x += tickLen;
                xAlign = XAlign.LEFT;
                xShift = this.tickSpace;
            }
            if (i == tlabs.size()) {
                break;
            }

            //Draw tick line
            rgba = this.zAxis.getLineColor().getRGBComponents(null);
            gl.glColor4f(rgba[0], rgba[1], rgba[2], rgba[3]);
            gl.glLineWidth(this.zAxis.getLineWidth() * this.dpiScale);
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
        ChartText label = this.zAxis.getLabel();
        if (label != null) {
            v = (float) (dataExtent.minZ + dataExtent.maxZ) / 2;
            xyz = SphericalTransform.transform(loc.X, loc.Y, v);
            //xyz = this.transform.transform(xyz);
            mvMatrix.transformPosition(xyz);
            if (left) {
                xyz.x -= tickLen;
                float yShift = strWidth + this.tickSpace * 3;
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.BOTTOM, 90.f, 0, yShift);
            } else {
                xyz.x += tickLen;
                float yShift = -(strWidth + this.tickSpace * 3);
                drawString(gl, label, xyz.x, xyz.y, xyz.z, XAlign.CENTER, YAlign.TOP, 90.f, 0, yShift);
            }
        }

        gl.glPopMatrix();
        this.updateMatrix(gl);
    }

    /**
     * Draw graphics - the volume graphic is ray cast against the earth shell instead of
     * the axis aligned box used by the plain 3D plot.
     *
     * @param gl The GL2 object
     * @param graphic The graphic
     */
    @Override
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
                    renderMap.put(graphic, new EarthVolumeRender(gl, volume));
                }
                render = (EarthVolumeRender) renderMap.get(graphic);
                render.setRadius(this.radius);
                render.setDpiScale(this.dpiScale);
                render.setTransform(this.transform, this.alwaysUpdateBuffers);
                render.setOrthographic(this.orthographic);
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
