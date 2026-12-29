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

    @Override
    protected AxesRenderer createRenderer() {
        return new EarthAxesRenderer(this);
    }

    @Override
    protected AxesJava2DRenderer createJava2DRenderer() {
        return new EarthAxesJava2DRenderer(this);
    }

    /**
     * Get the geographic data extent used for the Earth axis ticks.
     *
     * @return Geographic data extent
     */
    Extent getDataExtent() {
        return this.dataExtent;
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

    // </editor-fold>
    // <editor-fold desc="Method">

    void updateDataExtent() {
        xAxis.setMinMaxValue(dataExtent.minX, dataExtent.maxX);
        yAxis.setMinMaxValue(dataExtent.minY, dataExtent.maxY);
        zAxis.setMinMaxValue(dataExtent.minZ, dataExtent.maxZ);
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

}
