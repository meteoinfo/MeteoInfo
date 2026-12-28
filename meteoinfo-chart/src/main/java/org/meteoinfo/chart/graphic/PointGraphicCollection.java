package org.meteoinfo.chart.graphic;

import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.legend.ColorBreak;
import org.meteoinfo.geometry.legend.LegendScheme;
import org.meteoinfo.geometry.legend.LegendType;
import org.meteoinfo.geometry.legend.PointBreak;
import org.meteoinfo.geometry.Point;
import org.meteoinfo.geometry.GeometryType;
import org.meteoinfo.ndarray.Array;
import org.meteoinfo.ndarray.IndexIterator;

import java.util.ArrayList;
import java.util.List;

public class PointGraphicCollection extends GraphicCollection implements PuntalGraphic {
    private Array xData;
    private Array yData;
    private Array zData;
    private Array cData;
    protected boolean sphere = false;

    /**
     * Constructor
     */
    public PointGraphicCollection() {
        super();
        this.graphics = new ArrayList<PointGraphic>();
    }

    /**
     * Constructor
     * @param graphics Graphics
     */
    public PointGraphicCollection(List<PointGraphic> graphics) {
        this();
        this.graphics = graphics;
        this.legendBreak = new PointBreak();
    }

    /**
     * Constructor
     * @param xData X data
     * @param yData Y data
     * @param pointBreak Point break
     */
    public PointGraphicCollection(Array xData, Array yData, PointBreak pointBreak) {
        this(xData, yData, null, pointBreak);
    }

    /**
     * Constructor
     * @param xData X data
     * @param yData Y data
     * @param zData Z data
     * @param pointBreak Point break
     */
    public PointGraphicCollection(Array xData, Array yData, Array zData, PointBreak pointBreak) {
        this();
        this.xData = xData;
        this.yData = yData;
        this.zData = zData;
        this.updateGraphics(pointBreak);
    }

    /**
     * Constructor
     * @param xData X data
     * @param yData Y data
     * @param pointBreak Point break
     */
    public PointGraphicCollection(Array xData, Array yData, List<ColorBreak> cbs) {
        this(xData, yData, null, cbs);
    }

    /**
     * Constructor
     * @param xData X data
     * @param yData Y data
     * @param zData Z data
     * @param pointBreak Point break
     */
    public PointGraphicCollection(Array xData, Array yData, Array zData, List<ColorBreak> cbs) {
        this();
        this.xData = xData;
        this.yData = yData;
        this.zData = zData;
        this.updateGraphics(cbs);
    }

    /**
     * Constructor
     *
     * @param xData X data
     * @param yData Y data
     * @param cData Color data
     * @param ls Legend scheme
     */
    public PointGraphicCollection(Array xData, Array yData, Array cData, LegendScheme ls) {
        this(xData, yData, null, cData, ls);
    }

    /**
     * Constructor
     *
     * @param xData X data
     * @param yData Y data
     * @param zData Z data
     * @param cData Color data
     * @param ls Legend scheme
     */
    public PointGraphicCollection(Array xData, Array yData, Array zData, Array cData, LegendScheme ls) {
        this();
        this.xData = xData;
        this.yData = yData;
        this.zData = zData;
        this.cData = cData;
        this.updateGraphics(ls);
    }

    /**
     * Return has color data array or not
     *
     * @return Has color data array of not
     */
    public boolean hasColorData() {
        return this.cData != null;
    }

    /**
     * Get x data
     * @return X data
     */
    public Array getXData() {
        return this.xData;
    }

    /**
     * Set x data
     * @param xData X data
     */
    public void setXData(Array xData) {
        this.xData = xData;
        updateShape();
    }

    /**
     * Get y data
     * @return Y data
     */
    public Array getYData() {
        return this.yData;
    }

    /**
     * Set y data
     * @param yData Y data
     */
    public void setYData(Array yData) {
        this.yData = yData;
        updateShape();
    }

    /**
     * Get z data
     * @return Z data
     */
    public Array getZData() {
        return this.zData;
    }

    /**
     * Set z data
     * @param zData Z data
     */
    public void setZData(Array zData) {
        this.zData = zData;
        updateShape();
    }

    /**
     * Get color data
     * @return Color data
     */
    public Array getColorData() {
        return this.cData;
    }

    protected void updateShape() {
        if (updateCoordinatesInPlace()) {
            this.setUpdated(true);
            return;
        }
        if (this.legendScheme != null) {
            if (this.hasColorData()) {
                updateGraphics(this.legendScheme);
            } else {
                updateGraphics(this.legendScheme.getLegendBreaks());
            }
        } else {
            updateGraphics((PointBreak) this.legendBreak);
        }
        //The OpenGL renderers keep their vertex buffers between frames, so the
        //change has to be reported to them (data animation).
        this.setUpdated(true);
    }

    /**
     * An animation commonly changes only x/y coordinates while keeping the
     * same point count and styles.  In that case update the existing Point
     * geometries in place instead of allocating and republishing a complete
     * new point list twice per frame.  Any structural change (different
     * count, NaN filtering, missing styles) falls back to the atomic rebuild.
     *
     * @return true when all existing coordinates were updated in place
     */
    private boolean updateCoordinatesInPlace() {
        int n = (int) this.xData.getSize();
        if (this.yData.getSize() < n) {
            n = (int) this.yData.getSize();
        }
        if (this.zData != null && this.zData.getSize() < n) {
            n = (int) this.zData.getSize();
        }
        if (n == 0 || this.graphics.size() != n) {
            return false;
        }
        List<? extends Graphic> snapshot = this.graphics;
        IndexIterator xIter = this.xData.getIndexIterator();
        IndexIterator yIter = this.yData.getIndexIterator();
        IndexIterator zIter = this.zData == null ? null : this.zData.getIndexIterator();
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        boolean hasExtent = false;
        try {
            for (int i = 0; i < n; i++) {
                double x = xIter.getDoubleNext();
                double y = yIter.getDoubleNext();
                if (Double.isNaN(x) || Double.isNaN(y)) {
                    return false;
                }
                Graphic graphic = snapshot.get(i);
                if (!(graphic.getGeometry() instanceof Point)) {
                    return false;
                }
                if (graphic.isIgnoreExtent()) {
                    return false;
                }
                Point point = (Point) graphic.getGeometry();
                Coordinate coordinate = point.getCoordinate();
                if (coordinate == null) {
                    return false;
                }
                coordinate.x = x;
                coordinate.y = y;
                if (zIter != null) {
                    coordinate.z = zIter.getDoubleNext();
                }
                //Update the existing Point extent without allocating a new
                //Extent object for every point on every animation frame.
                Extent pointExtent = point.getExtent();
                pointExtent.minX = x;
                pointExtent.maxX = x;
                pointExtent.minY = y;
                pointExtent.maxY = y;
                pointExtent.minZ = coordinate.z;
                pointExtent.maxZ = coordinate.z;
                if (!hasExtent) {
                    minX = maxX = x;
                    minY = maxY = y;
                    minZ = maxZ = coordinate.z;
                    hasExtent = true;
                } else {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    minZ = Math.min(minZ, coordinate.z);
                    maxZ = Math.max(maxZ, coordinate.z);
                }
                graphic.transform = this.transform;
            }
        } catch (RuntimeException ex) {
            return false;
        }
        //All coordinates are valid: publish the already computed extent.
        this.extent = new Extent(minX, maxX, minY, maxY, minZ, maxZ);
        this.extentGraphicNum = n;
        return true;
    }

    protected void updateGraphics() {
        updateGraphics((PointBreak) this.legendBreak);
    }

    protected void updateGraphics(PointBreak pointBreak) {
        this.legendBreak = pointBreak;
        List<Graphic> newGraphics = new ArrayList<>();
        IndexIterator xIter = this.xData.getIndexIterator();
        IndexIterator yIter = this.yData.getIndexIterator();
        double x, y, z;
        if (zData == null) {
            while (xIter.hasNext() && yIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (Double.isNaN(x) || Double.isNaN(y)) {
                    continue;
                }
                Point shape = new Point(new Coordinate(x, y));
                newGraphics.add(new PointGraphic(shape, pointBreak));
            }
        } else {
            IndexIterator zIter = this.zData.getIndexIterator();
            while (xIter.hasNext() && yIter.hasNext() && zIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                z = zIter.getDoubleNext();
                if (Double.isNaN(x) || Double.isNaN(y)) {
                    continue;
                }
                Point shape = new Point(new Coordinate(x, y, z));
                newGraphics.add(new PointGraphic(shape, pointBreak));
            }
        }
        this.publishGraphics(newGraphics);
    }

    protected void updateGraphics(List<ColorBreak> cbs) {
        List<Graphic> newGraphics = new ArrayList<>();
        IndexIterator xIter = this.xData.getIndexIterator();
        IndexIterator yIter = this.yData.getIndexIterator();
        double x, y, z;
        if (cbs.size() == this.xData.getSize()) {
            int i = 0;
            if (zData == null) {
                while (xIter.hasNext() && yIter.hasNext()) {
                    x = xIter.getDoubleNext();
                    y = yIter.getDoubleNext();
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }
                    Point shape = new Point(new Coordinate(x, y));
                    newGraphics.add(new PointGraphic(shape, (PointBreak) cbs.get(i)));
                    i += 1;
                }
            } else {
                IndexIterator zIter = this.zData.getIndexIterator();
                while (xIter.hasNext() && yIter.hasNext() && zIter.hasNext()) {
                    x = xIter.getDoubleNext();
                    y = yIter.getDoubleNext();
                    z = zIter.getDoubleNext();
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }
                    Point shape = new Point(new Coordinate(x, y, z));
                    newGraphics.add(new PointGraphic(shape, (PointBreak) cbs.get(i)));
                    i += 1;
                }
            }
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.UNIQUE_VALUE);
            ls.setShapeType(GeometryType.POINT);
            this.singleLegend = false;
            this.legendScheme = ls;
            this.publishGraphics(newGraphics);
        } else {
            updateGraphics((PointBreak) cbs.get(0));
        }
    }

    protected void updateGraphics(LegendScheme ls) {
        List<Graphic> newGraphics = new ArrayList<>();
        Point ps;
        double c;
        ColorBreak cb;
        IndexIterator xIter = this.xData.getIndexIterator();
        IndexIterator yIter = this.yData.getIndexIterator();
        IndexIterator cIter = this.cData.getIndexIterator();
        if (ls.getLegendType() == LegendType.UNIQUE_VALUE && this.xData.getSize() == ls.getBreakNum()) {
            int i = 0;
            if (zData == null) {
                while (xIter.hasNext() && yIter.hasNext() && cIter.hasNext()) {
                    ps = new Point();
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                    c = cIter.getDoubleNext();
                    ps.setValue(c);
                    cb = ls.getLegendBreak(i);
                    newGraphics.add(new PointGraphic(ps, (PointBreak) cb));
                    i += 1;
                }
            } else {
                IndexIterator zIter = this.zData.getIndexIterator();
                while (xIter.hasNext() && yIter.hasNext() && zIter.hasNext() && cIter.hasNext()) {
                    ps = new Point();
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(),
                            zIter.getDoubleNext()));
                    c = cIter.getDoubleNext();
                    ps.setValue(c);
                    cb = ls.getLegendBreak(i);
                    newGraphics.add(new PointGraphic(ps, (PointBreak) cb));
                    i += 1;
                }
            }
        } else {
            if (zData == null) {
                while (xIter.hasNext() && yIter.hasNext() && cIter.hasNext()) {
                    ps = new Point();
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                    c = cIter.getDoubleNext();
                    ps.setValue(c);
                    cb = ls.findLegendBreak(c);
                    if (cb != null) {
                        newGraphics.add(new PointGraphic(ps, (PointBreak) cb));
                    }
                }
            } else {
                IndexIterator zIter = this.zData.getIndexIterator();
                while (xIter.hasNext() && yIter.hasNext() && zIter.hasNext() && cIter.hasNext()) {
                    ps = new Point();
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(),
                            zIter.getDoubleNext()));
                    c = cIter.getDoubleNext();
                    ps.setValue(c);
                    cb = ls.findLegendBreak(c);
                    if (cb != null) {
                        newGraphics.add(new PointGraphic(ps, (PointBreak) cb));
                    }
                }
            }
        }
        this.singleLegend = false;
        this.legendScheme = ls;
        this.publishGraphics(newGraphics);
    }

    /**
     * Publish a fully built point list in one operation.  An animation updates
     * the collection on the script thread while Swing may repaint the previous
     * frame on the EDT; publishing a complete immutable snapshot prevents the
     * renderer from iterating a list that is still being populated.
     */
    private void publishGraphics(List<Graphic> newGraphics) {
        for (Graphic graphic : newGraphics) {
            graphic.transform = this.transform;
        }
        this.extent = new Extent();
        this.extentGraphicNum = 0;
        for (int i = 0; i < newGraphics.size(); i++) {
            this.extendExtent(newGraphics.get(i), i == 0);
        }
        //Volatile publication of the fully populated list; readers keep the
        //old snapshot until this assignment and then see the complete new one.
        this.graphics = newGraphics;
        this.setUpdated(true);
    }

    /**
     * Set x and y data
     * @param xData X data array
     * @param yData Y data array
     */
    public void setData(Array xData, Array yData) {
        this.xData = xData;
        this.yData = yData;
        updateShape();
    }

    /**
     * Set x and y data
     * @param xData X data array
     * @param yData Y data array
     * @param zData Z data array
     */
    public void setData(Array xData, Array yData, Array zData) {
        this.xData = xData;
        this.yData = yData;
        this.zData = zData;
        updateShape();
    }

    @Override
    public boolean isSphere() {
        return this.sphere;
    }

    @Override
    public void setSphere(boolean value) {
        this.sphere = value;
    }
}
