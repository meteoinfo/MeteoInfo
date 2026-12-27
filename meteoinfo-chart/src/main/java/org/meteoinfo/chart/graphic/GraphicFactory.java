/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package org.meteoinfo.chart.graphic;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.math4.legacy.analysis.BivariateFunction;
import org.apache.commons.numbers.gamma.RegularizedGamma;
import org.meteoinfo.chart.ChartText;
import org.meteoinfo.chart.ChartText3D;
import org.meteoinfo.chart.jogl.mc.CallbackMC;
import org.meteoinfo.chart.jogl.mc.MarchingCubes;
import org.meteoinfo.chart.graphic.pipe.PipeShape;
import org.meteoinfo.chart.shape.TextureShape;
import org.meteoinfo.common.*;
import org.meteoinfo.common.colors.ColorMap;
import org.meteoinfo.data.GridArray;
import org.meteoinfo.data.GridData;
import org.meteoinfo.data.XYListDataset;
import org.meteoinfo.data.analysis.Statistics;
import org.meteoinfo.data.meteodata.StationModelData;
import org.meteoinfo.geometry.*;
import org.meteoinfo.geometry.Point;
import org.meteoinfo.geometry.Polygon;
import org.meteoinfo.geometry.special.Image;
import org.meteoinfo.geometry.special.Rectangle;
import org.meteoinfo.render.java2d.ContourDraw;
import org.meteoinfo.render.java2d.Draw;
import org.meteoinfo.geometry.legend.LegendManage;
import org.meteoinfo.geometry.colors.ExtendType;
import org.meteoinfo.geometry.colors.Normalize;
import org.meteoinfo.geometry.colors.OpacityTransferFunction;
import org.meteoinfo.geometry.colors.TransferFunction;
import org.meteoinfo.geometry.legend.*;
import org.meteoinfo.geometry.special.*;
import org.meteoinfo.geometry.geoprocess.GeoComputation;
import org.meteoinfo.math.interpolate.InterpUtil;
import org.meteoinfo.math.interpolate.InterpolationMethod;
import org.meteoinfo.math.interpolate.RectNearestInterpolator3D;
import org.meteoinfo.math.meteo.MeteoMath;
import org.meteoinfo.ndarray.*;
import org.meteoinfo.ndarray.math.ArrayMath;
import org.meteoinfo.ndarray.math.ArrayUtil;
import org.meteoinfo.ndarray.util.BigDecimalUtil;
import org.meteoinfo.projection.ProjectionInfo;
import wcontour.Contour;
import wcontour.global.Point3D;
import wcontour.global.PolyLine;
import wcontour.global.PolyLine3D;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.*;

/**
 *
 * @author Yaqiang Wang
 */
public class GraphicFactory {

    /**
     * Create LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cb Color break
     * @return LineString graphic
     */
    public static GraphicCollection createLineString(Array xdata, Array ydata, ColorBreak cb) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, y;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        while (xIter.hasNext()) {
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (Double.isNaN(y) || Double.isNaN(x) || Double.isInfinite(y) || Double.isInfinite(x)) {
                if (points.isEmpty()) {
                    continue;
                }
                if (points.size() == 1) {
                    points.add((Coordinate) points.get(0).clone());
                }
                pls = new MultiLineString();
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cb));
                points = new ArrayList<>();
            } else {
                points.add(new Coordinate(x, y));
            }
        }
        if (!points.isEmpty()) {
            if (points.size() == 1) {
                points.add((Coordinate) points.get(0).clone());
            }
            pls = new MultiLineString();
            pls.setCoordinates(points);
            gc.add(new Graphic(pls, cb));
        }

        return gc;
    }

    /**
     * Create LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cb Color break
     * @param iscurve Is curve line or not
     * @return LineString graphic
     */
    public static GraphicCollection createLineString(Array xdata, Array ydata, ColorBreak cb, boolean iscurve) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, y;
        if (xdata.getRank() == 1) {
            IndexIterator xIter = xdata.getIndexIterator();
            IndexIterator yIter = ydata.getIndexIterator();
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (Double.isNaN(y) || Double.isNaN(x) || Double.isInfinite(y) || Double.isInfinite(x)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                } else {
                    points.add(new Coordinate(x, y));
                }
            }
            if (!points.isEmpty()) {
                if (points.size() == 1) {
                    points.add((Coordinate) points.get(0).clone());
                }
                if (iscurve) {
                    pls = new CurveLineString();
                } else {
                    pls = new MultiLineString();
                }
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cb));
            }
        } else {    //Two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            Index2D xIndex = (Index2D) xdata.getIndex();
            Index2D yIndex = (Index2D) ydata.getIndex();
            for (int i = 0; i < xn; i++) {
                points = new ArrayList<>();
                for (int j = 0; j < yn; j++) {
                    xIndex.set(j, i);
                    yIndex.set(j, i);
                    x = xdata.getDouble(xIndex);
                    y = ydata.getDouble(yIndex);
                    if (Double.isNaN(y) || Double.isNaN(x)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() == 1) {
                            points.add((Coordinate) points.get(0).clone());
                        }
                        if (iscurve) {
                            pls = new CurveLineString();
                        } else {
                            pls = new MultiLineString();
                        }
                        pls.setCoordinates(points);
                        gc.add(new Graphic(pls, cb));
                        points = new ArrayList<>();
                    } else {
                        points.add(new Coordinate(x, y));
                    }
                }
                if (points.size() > 1) {
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                }
            }
        }

        return gc;
    }

    /**
     * Create LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cbs Color break list
     * @param iscurve Is curve line or not
     * @return LineString graphic
     */
    public static GraphicCollection createLineString(Array xdata, Array ydata, List<ColorBreak> cbs, boolean iscurve) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points;
        double x, y;
        ColorBreak cb;
        if (xdata.getRank() == 1) {
            IndexIterator xIter = xdata.getIndexIterator();
            IndexIterator yIter = ydata.getIndexIterator();
            points = new ArrayList<>();
            int i = 0;
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (Double.isNaN(y) || Double.isNaN(x)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    cb = cbs.get(i);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                    i += 1;
                } else {
                    points.add(new Coordinate(x, y));
                }
            }
            if (points.size() > 1) {
                if (iscurve) {
                    pls = new CurveLineString();
                } else {
                    pls = new MultiLineString();
                }
                pls.setCoordinates(points);
                cb = cbs.get(i);
                gc.add(new Graphic(pls, cb));
            }
        } else {    //Two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            Index2D xIndex = (Index2D) xdata.getIndex();
            Index2D yIndex = (Index2D) ydata.getIndex();
            for (int i = 0; i < xn; i++) {
                points = new ArrayList<>();
                cb = cbs.get(i);
                for (int j = 0; j < yn; j++) {
                    xIndex.set(j, i);
                    yIndex.set(j, i);
                    x = xdata.getDouble(xIndex);
                    y = ydata.getDouble(yIndex);
                    if (Double.isNaN(y) || Double.isNaN(x)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() == 1) {
                            points.add((Coordinate) points.get(0).clone());
                        }
                        if (iscurve) {
                            pls = new CurveLineString();
                        } else {
                            pls = new MultiLineString();
                        }
                        pls.setCoordinates(points);
                        gc.add(new Graphic(pls, cb));
                        points = new ArrayList<>();
                    } else {
                        points.add(new Coordinate(x, y));
                    }
                }
                if (points.size() > 1) {
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                }
            }
        }
        gc.setSingleLegend(false);

        return gc;
    }

    /**
     * Create LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cdata Color data array
     * @param ls Legend scheme
     * @param iscurve Is curve line or not
     * @return LineString graphic
     */
    public static GraphicCollection createLineString(Array xdata, Array ydata, Array cdata, LegendScheme ls, boolean iscurve) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points;
        ColorBreakCollection cbc;
        double x, y, c;
        ColorBreak cb;
        if (xdata.getRank() == 1) {
            IndexIterator xIter = xdata.getIndexIterator();
            IndexIterator yIter = ydata.getIndexIterator();
            IndexIterator cIter = cdata.getIndexIterator();
            points = new ArrayList<>();
            cbc = new ColorBreakCollection();
            while (xIter.hasNext()){
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                c = cIter.getDoubleNext();
                cb = ls.findLegendBreak(c);
                if (Double.isNaN(y) || Double.isNaN(x)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cbc));
                    points = new ArrayList<>();
                    cbc = new ColorBreakCollection();
                } else {
                    points.add(new Coordinate(x, y));
                    cbc.add(cb);
                }
            }
            if (points.size() > 1) {
                if (iscurve) {
                    pls = new CurveLineString();
                } else {
                    pls = new MultiLineString();
                }
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cbc));
            }
            gc.setLegendScheme(ls);
        } else {    //Two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            Index2D xIndex = (Index2D) xdata.getIndex();
            Index2D yIndex = (Index2D) ydata.getIndex();
            Index2D cIndex = (Index2D) cdata.getIndex();
            for (int i = 0; i < xn; i++) {
                points = new ArrayList<>();
                cbc = new ColorBreakCollection();
                for (int j = 0; j < yn; j++) {
                    xIndex.set(j, i);
                    yIndex.set(j, i);
                    cIndex.set(j, i);
                    x = xdata.getDouble(xIndex);
                    y = ydata.getDouble(yIndex);
                    c = cdata.getDouble(cIndex);
                    cb = ls.findLegendBreak(c);
                    points.add(new Coordinate(x, y));
                    cbc.add(cb);
                }
                if (points.size() > 1) {
                    if (iscurve) {
                        pls = new CurveLineString();
                    } else {
                        pls = new MultiLineString();
                    }
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cbc));
                }
            }
            gc.setLegendScheme(ls);
            gc.setSingleLegend(false);
        }

        return gc;
    }

    /**
     * Create LineString graphic
     *
     * @param data Y data array
     * @param cbs Color breaks
     * @return LineString graphic
     */
    public static GraphicCollection createLineString(XYListDataset data, List<ColorBreak> cbs) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points;
        double x, y;
        for (int i = 0; i < data.getSeriesCount(); i++) {
            points = new ArrayList<>();
            for (int j = 0; j < data.getItemCount(i); j++) {
                x = data.getX(i, j);
                y = data.getY(i, j);
                points.add(new Coordinate(x, y));
            }
            pls = new MultiLineString();
            pls.setCoordinates(points);
            gc.add(new Graphic(pls, cbs.get(i)));
        }
        gc.setSingleLegend(false);

        return gc;
    }

    /**
     * Create 3D LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cb Color break
     * @return LineString graphic
     */
    public static GraphicCollection createLineString3D(Array xdata, Array ydata, Array zdata, ColorBreak cb) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, y, z = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        boolean fixZ = false;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z = zdata.getDouble(0);
        }
        if (xdata.getRank() == 1) {
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (!fixZ) {
                    z = zIter.getDoubleNext();
                }
                if (Double.isNaN(y) || Double.isNaN(x) || Double.isNaN(z)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                } else {
                    points.add(new Coordinate(x, y, z));
                }
            }
            if (points.size() > 1) {
                pls = new MultiLineString();
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cb));
            }
        } else {    //two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            for (int j = 0; j < yn; j++) {
                for (int i = 0; i < xn; i++) {
                    x = xIter.getDoubleNext();
                    y = yIter.getDoubleNext();
                    //x = xdata.getDouble(j * xn + i);
                    //y = ydata.getDouble(j * xn + i);
                    if (!fixZ) {
                        z = zIter.getDoubleNext();
                        //z = zdata.getDouble(j * xn + i);
                    }
                    if (Double.isNaN(y) || Double.isNaN(x)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() == 1) {
                            points.add((Coordinate) points.get(0).clone());
                        }
                        pls = new MultiLineString();
                        pls.setCoordinates(points);
                        gc.add(new Graphic(pls, cb));
                        points = new ArrayList<>();
                    } else {
                        points.add(new Coordinate(x, y, z));
                    }
                }
                if (points.size() > 1) {
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                }
            }
        }

        return gc;
    }

    /**
     * Create 3D LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cbs Color break list
     * @return LineString graphic
     */
    public static GraphicCollection createLineString3D(Array xdata, Array ydata, Array zdata, List<ColorBreak> cbs) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, y, z = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        boolean fixZ = false;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z = zdata.getDouble(0);
        }
        ColorBreak cb;
        if (xdata.getRank() == 1) {
            int i = 0;
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (!fixZ) {
                    z = zIter.getDoubleNext();
                }
                if (Double.isNaN(y) || Double.isNaN(x)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    cb = cbs.get(i);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                    i += 1;
                } else {
                    points.add(new Coordinate(x, y, z));
                }
            }
            if (points.size() > 1) {
                pls = new MultiLineString();
                pls.setCoordinates(points);
                cb = cbs.get(i);
                gc.add(new Graphic(pls, cb));
            }
        } else {    //two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            for (int j = 0; j < yn; j++) {
                cb = cbs.get(j);
                for (int i = 0; i < xn; i++) {
                    x = xIter.getDoubleNext();
                    y = yIter.getDoubleNext();
                    //x = xdata.getDouble(j * xn + i);
                    //y = ydata.getDouble(j * xn + i);
                    if (!fixZ) {
                        z = zIter.getDoubleNext();
                        //z = zdata.getDouble(j * xn + i);
                    }
                    if (Double.isNaN(y) || Double.isNaN(x)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() == 1) {
                            points.add((Coordinate) points.get(0).clone());
                        }
                        pls = new MultiLineString();
                        pls.setCoordinates(points);
                        gc.add(new Graphic(pls, cb));
                        points = new ArrayList<>();
                    } else {
                        points.add(new Coordinate(x, y, z));
                    }
                }
                if (points.size() > 1) {
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                    points = new ArrayList<>();
                }
            }
        }

        return gc;
    }

    /**
     * LineString 3D to pipe graphics
     * @param lines LineStrings
     * @param radius Radius
     * @param steps Steps
     * @return Pipe graphics
     */
    public static LineGraphicCollection lineString3DToPipe(LineGraphicCollection lines, float radius,
                                                         int steps) {
        for (LineGraphic graphic : (List<LineGraphic>) lines.getGraphics()) {
            LineString shape = (LineString) graphic.getGeometry();
            PipeShape pipeShape = new PipeShape(shape, radius, steps);
            graphic.setGeometry(pipeShape);
        }
        return lines;
    }

    /**
     * Convert the streamlines returned by createStreamlines3D to pipes.
     * <p>
     * 3-D streamlines are stored as regular {@link GraphicCollection} children
     * with a MultiLineString geometry.  They are not a
     * {@link LineGraphicCollection}, so the original pipe converter could not
     * accept them.  Convert each polyline into a PipeShape and collect the
     * resulting children into a LineGraphicCollection, which the JOGL pipe
     * renderer expects.  The original legend breaks and scheme (including
     * per-vertex streamline colours) are preserved.
     * </p>
     *
     * @param lines Line graphics, for example the result of createStreamlines3D
     * @param radius Pipe radius
     * @param steps Number of sides of the pipe cross-section
     * @return Pipe graphics
     */
    public static LineGraphicCollection lineString3DToPipe(GraphicCollection lines, float radius,
                                                         int steps) {
        LineGraphicCollection pipes = new LineGraphicCollection();
        for (Graphic graphic : lines.getGraphics()) {
            Geometry geometry = graphic.getGeometry();
            if (geometry instanceof MultiLineString) {
                List<LineString> polylines = ((MultiLineString) geometry).getPolylines();
                if (polylines.isEmpty()) {
                    continue;
                }
                ColorBreak legend = graphic.getLegendBreak();
                LineGraphic pipeGraphic;
                if (graphic instanceof LineGraphic) {
                    pipeGraphic = (LineGraphic) graphic;
                } else {
                    pipeGraphic = new LineGraphic(null, (PolylineBreak) null);
                    pipeGraphic.setLegendBreak(legend);
                }
                pipeGraphic.setGeometry(new PipeShape(polylines.get(0), radius, steps));
                pipes.add(pipeGraphic);
                for (int i = 1; i < polylines.size(); i++) {
                    LineGraphic extra = new LineGraphic(
                            new PipeShape(polylines.get(i), radius, steps),
                            (PolylineBreak) null);
                    extra.setLegendBreak(legend);
                    pipes.add(extra);
                }
            } else if (geometry instanceof LineString) {
                LineGraphic pipeGraphic;
                if (graphic instanceof LineGraphic) {
                    pipeGraphic = (LineGraphic) graphic;
                } else {
                    pipeGraphic = new LineGraphic(null, (PolylineBreak) null);
                    pipeGraphic.setLegendBreak(graphic.getLegendBreak());
                }
                if (!(geometry instanceof PipeShape)) {
                    pipeGraphic.setGeometry(new PipeShape((LineString) geometry, radius, steps));
                }
                pipes.add(pipeGraphic);
            }
        }
        //Assign the scheme directly: setLegendScheme would rebuild a
        //per-vertex ColorBreakCollection and is not needed here.
        pipes.legendScheme = lines.getLegendScheme();
        pipes.setSingleLegend(lines.isSingleLegend());
        pipes.setUsingLight(lines.isUsingLight());
        pipes.setZDir(lines.getZDir());
        return pipes;
    }

    /**
     * Create 3D LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param mdata M data array
     * @param ls Legend scheme
     * @return LineString graphic
     */
    public static LineGraphicCollection createLineString3D(Array xdata, Array ydata, Array zdata, Array mdata,
            LegendScheme ls) {
        LineGraphicCollection gc = new LineGraphicCollection();
        LineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, y, z = 0, m;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator mIter = mdata.getIndexIterator();
        boolean fixZ = false;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z = zdata.getDouble(0);
        }
        ColorBreak cb;
        ColorBreakCollection cbs;
        if (xdata.getRank() == 1) {
            cbs = new ColorBreakCollection();
            while (xIter.hasNext()){
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (!fixZ) {
                    z = zIter.getDoubleNext();
                }
                m = mIter.getDoubleNext();
                cb = ls.findLegendBreak(m);
                if (Double.isNaN(y) || Double.isNaN(x)) {
                    if (points.isEmpty()) {
                        continue;
                    }
                    if (points.size() == 1) {
                        points.add((Coordinate) points.get(0).clone());
                    }
                    pls = new LineString();
                    pls.setCoordinates(points);
                    gc.add(Graphic.factory(pls, cbs));
                    points = new ArrayList<>();
                    cbs = new ColorBreakCollection();
                } else {
                    points.add(new Coordinate(x, y, z, m));
                    cbs.add(cb);
                }
            }
            if (points.size() > 1) {
                pls = new LineString();
                pls.setCoordinates(points);
                gc.add(Graphic.factory(pls, cbs));
            }
        } else {    //two dimensions
            int[] shape = xdata.getShape();
            int yn = shape[0];
            int xn = shape[1];
            for (int j = 0; j < yn; j++) {
                cbs = new ColorBreakCollection();
                for (int i = 0; i < xn; i++) {
                    x = xIter.getDoubleNext();
                    y = yIter.getDoubleNext();
                    //x = xdata.getDouble(j * xn + i);
                    //y = ydata.getDouble(j * xn + i);
                    if (!fixZ) {
                        z = zIter.getDoubleNext();
                        //z = zdata.getDouble(j * xn + i);
                    }
                    m = mIter.getDoubleNext();
                    //m = mdata.getDouble(j * xn + i);
                    cb = ls.findLegendBreak(m);
                    if (Double.isNaN(y) || Double.isNaN(x)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() == 1) {
                            points.add((Coordinate) points.get(0).clone());
                        }
                        pls = new LineString();
                        pls.setCoordinates(points);
                        gc.add(Graphic.factory(pls, cbs));
                        points = new ArrayList<>();
                        cbs = new ColorBreakCollection();
                    } else {
                        points.add(new Coordinate(x, y, z, m));
                        cbs.add(cb);
                    }
                }
                if (points.size() > 1) {
                    pls = new LineString();
                    pls.setCoordinates(points);
                    gc.add(Graphic.factory(pls, cbs));
                    points = new ArrayList<>();
                }
            }
        }
        gc.setLegendScheme(ls);

        return gc;
    }

    /**
     * Create error LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param xErrorLeft X error array - left
     * @param xErrorRight X error array - right
     * @param yErrorBottom Y error array - bottom
     * @param yErrorUp Y error array - up
     * @param cb Color break
     * @param ecb Error bar color break
     * @param capSize The length of the error bar caps.
     * @return LineString graphics
     */
    public static GraphicCollection createErrorLineString(Array xdata, Array ydata, Array xErrorLeft,
                                                          Array xErrorRight, Array yErrorBottom, Array yErrorUp, ColorBreak cb, PolylineBreak ecb, float capSize) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        CapLineString epls;
        List<Coordinate> points = new ArrayList<>();
        List<Coordinate> eps;
        double x, y, xerrL, xerrR, yerrB, yerrU;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator xelIter = xErrorLeft == null ? null : xErrorLeft.getIndexIterator();
        IndexIterator xerIter = xErrorRight == null ? null : xErrorRight.getIndexIterator();
        IndexIterator yebIter = yErrorBottom == null ? null : yErrorBottom.getIndexIterator();
        IndexIterator yeuIter = yErrorUp == null ? null : yErrorUp.getIndexIterator();
        //Loop
        while (xIter.hasNext()) {
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (Double.isNaN(y) || Double.isNaN(x)) {
                if (points.isEmpty()) {
                    continue;
                }
                if (points.size() == 1) {
                    points.add((Coordinate) points.get(0).clone());
                }
                pls = new MultiLineString();
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cb));
                points = new ArrayList<>();
                if (yebIter != null) {
                    yebIter.next();
                    yeuIter.next();
                }
                if (xelIter != null) {
                    xelIter.next();
                    xerIter.next();
                }
            } else {
                points.add(new Coordinate(x, y));
                if (yebIter != null) {
                    yerrB = yebIter.getDoubleNext();
                    yerrU = yeuIter.getDoubleNext();
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x, y + yerrU));
                    eps.add(new Coordinate(x, y - yerrB));
                    epls = new CapLineString();
                    epls.setCapLen(capSize);
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                }
                if (xelIter != null) {
                    xerrL = xelIter.getDoubleNext();
                    xerrR = xerIter.getDoubleNext();
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x - xerrL, y));
                    eps.add(new Coordinate(x + xerrR, y));
                    epls = new CapLineString();
                    epls.setCapLen(capSize);
                    epls.setCapAngle(90);
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                }
            }
        }
        if (!points.isEmpty()) {
            if (points.size() == 1) {
                points.add((Coordinate) points.get(0).clone());
            }
            pls = new MultiLineString();
            pls.setCoordinates(points);
            gc.add(new Graphic(pls, cb));
        }
        gc.setSingleLegend(false);
        if (cb instanceof PolylineBreak) {
            //The legend shows the data line/marker style (not the error bars)
            PolylineBreak lb = (PolylineBreak) cb.clone();
            lb.setDrawPolyline(((PolylineBreak) cb).isDrawPolyline());
            lb.setCaption(cb.getCaption());
            gc.setLegendBreak(lb);
        } else {
            PolylineBreak lb = (PolylineBreak) ecb.clone();
            lb.setSymbol((PointBreak) cb);
            lb.setCaption(cb.getCaption());
            gc.setLegendBreak(lb);
        }

        return gc;
    }

    /**
     * Create error LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param xErrorLeft X error array - left
     * @param xErrorRight X error array - right
     * @param yErrorBottom Y error array - bottom
     * @param yErrorUp Y error array - up
     * @param cb Color break
     * @param ecb Error bar color break
     * @param capSize The length of the error bar caps.
     * @return LineString graphics
     */
    public static GraphicCollection createErrorLineString_bak1(Array xdata, Array ydata, Array xErrorLeft,
            Array xErrorRight, Array yErrorBottom, Array yErrorUp, ColorBreak cb, ColorBreak ecb, Double capSize) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls, epls;
        List<Coordinate> points = new ArrayList<>();
        List<Coordinate> eps;
        double x, y, xerrL, xerrR, yerrB, yerrU;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator xelIter = xErrorLeft == null ? null : xErrorLeft.getIndexIterator();
        IndexIterator xerIter = xErrorRight == null ? null : xErrorRight.getIndexIterator();
        IndexIterator yebIter = yErrorBottom == null ? null : yErrorBottom.getIndexIterator();
        IndexIterator yeuIter = yErrorUp == null ? null : yErrorUp.getIndexIterator();
        double width;
        if (capSize == null) {
            width = (ArrayMath.getMaximum(xdata) - ArrayMath.getMinimum(xdata)) / xdata.getSize() * 0.1;
        } else {
            width = capSize * 0.5;
        }
        //Loop
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (Double.isNaN(y) || Double.isNaN(x)) {
                if (points.isEmpty()) {
                    continue;
                }
                if (points.size() == 1) {
                    points.add((Coordinate) points.get(0).clone());
                }
                pls = new MultiLineString();
                pls.setCoordinates(points);
                gc.add(new Graphic(pls, cb));
                points = new ArrayList<>();
                if (yebIter != null) {
                    yebIter.next();
                    yeuIter.next();
                }
                if (xelIter != null) {
                    xelIter.next();
                    xerIter.next();
                }
            } else {
                points.add(new Coordinate(x, y));
                if (yErrorBottom != null) {
                    yerrB = yebIter.getDoubleNext();
                    yerrU = yeuIter.getDoubleNext();
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x, y + yerrU));
                    eps.add(new Coordinate(x, y - yerrB));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x - width, y + yerrU));
                    eps.add(new Coordinate(x + width, y + yerrU));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x - width, y - yerrB));
                    eps.add(new Coordinate(x + width, y - yerrB));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                }
                if (xErrorLeft != null) {
                    xerrL = xelIter.getDoubleNext();
                    xerrR = xerIter.getDoubleNext();
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x - xerrL, y));
                    eps.add(new Coordinate(x + xerrR, y));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x - xerrL, y - width));
                    eps.add(new Coordinate(x - xerrL, y + width));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                    eps = new ArrayList<>();
                    eps.add(new Coordinate(x + xerrR, y - width));
                    eps.add(new Coordinate(x + xerrR, y + width));
                    epls = new MultiLineString();
                    epls.setCoordinates(eps);
                    gc.add(new Graphic(epls, ecb));
                }
            }
        }
        if (!points.isEmpty()) {
            if (points.size() == 1) {
                points.add((Coordinate) points.get(0).clone());
            }
            pls = new MultiLineString();
            pls.setCoordinates(points);
            gc.add(new Graphic(pls, cb));
        }
        gc.setSingleLegend(false);

        return gc;
    }

    /**
     * Create step LineString graphic
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cb Color break
     * @param where Where - pre, post, mid
     * @return LineString graphic
     */
    public static GraphicCollection createStepLineString(Array xdata, Array ydata, ColorBreak cb, String where) {
        GraphicCollection gc = new GraphicCollection();
        MultiLineString pls;
        List<Coordinate> points = new ArrayList<>();
        double x, x1, x2, y, y1, y2;
        if (!xdata.getIndexPrivate().isFastIterator()) {
            xdata = xdata.copy();
        }
        if (!ydata.getIndexPrivate().isFastIterator()) {
            ydata = ydata.copy();
        }
        switch (where) {
            case "mid":
                for (int i = 0; i < xdata.getSize() - 1; i++) {
                    x1 = xdata.getDouble(i);
                    x2 = xdata.getDouble(i + 1);
                    y1 = ydata.getDouble(i);
                    y2 = ydata.getDouble(i + 1);
                    if (Double.isNaN(y1) || Double.isNaN(x1) || Double.isNaN(x2)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() > 1) {
                            pls = new MultiLineString();
                            pls.setCoordinates(points);
                            gc.add(new Graphic(pls, cb));
                            points = new ArrayList<>();
                        }
                    } else {
                        x = x1 + (x2 - x1) * 0.5;
                        if (i == 0) {
                            points.add(new Coordinate(x1, y1));
                            points.add(new Coordinate(x, y1));
                            points.add(new Coordinate(x, y2));
                        } else if (i == xdata.getSize() - 2) {
                            points.add(new Coordinate(x, y1));
                            points.add(new Coordinate(x, y2));
                            points.add(new Coordinate(x2, y2));
                        } else {
                            points.add(new Coordinate(x, y1));
                            points.add(new Coordinate(x, y2));
                        }
                    }
                }
                if (points.size() > 1) {
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                }
                break;
            case "post":
                for (int i = 0; i < xdata.getSize() - 1; i++) {
                    x1 = xdata.getDouble(i);
                    x2 = xdata.getDouble(i + 1);
                    y = ydata.getDouble(i);
                    if (Double.isNaN(y) || Double.isNaN(x1) || Double.isNaN(x2)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() > 1) {
                            pls = new MultiLineString();
                            pls.setCoordinates(points);
                            gc.add(new Graphic(pls, cb));
                            points = new ArrayList<>();
                        }
                    } else {
                        points.add(new Coordinate(x1, y));
                        points.add(new Coordinate(x2, y));
                        if (i == xdata.getSize() - 2) {
                            points.add(new Coordinate(x2, ydata.getDouble(i + 1)));
                        }
                    }
                }
                if (points.size() > 1) {
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                }
                break;
            default:
                for (int i = 0; i < xdata.getSize() - 1; i++) {
                    x1 = xdata.getDouble(i);
                    x2 = xdata.getDouble(i + 1);
                    y = ydata.getDouble(i + 1);
                    if (Double.isNaN(y) || Double.isNaN(x1) || Double.isNaN(x2)) {
                        if (points.isEmpty()) {
                            continue;
                        }
                        if (points.size() > 1) {
                            pls = new MultiLineString();
                            pls.setCoordinates(points);
                            gc.add(new Graphic(pls, cb));
                            points = new ArrayList<>();
                        }
                    } else {
                        if (i == 0) {
                            points.add(new Coordinate(x1, ydata.getDouble(i)));
                        }
                        points.add(new Coordinate(x1, y));
                        points.add(new Coordinate(x2, y));
                    }
                }
                if (points.size() > 1) {
                    pls = new MultiLineString();
                    pls.setCoordinates(points);
                    gc.add(new Graphic(pls, cb));
                }
                break;
        }

        return gc;
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cb Color break
     * @return LineString graphic
     */
    public static GraphicCollection createGraphics(Array xdata, Array ydata, ColorBreak cb) {
        GraphicCollection graphics = new GraphicCollection();
        if (cb instanceof PolylineBreak) {
            graphics.add(createLineString(xdata, ydata, cb));
        } else {
            Point ps;
            IndexIterator xIter = xdata.getIndexIterator();
            IndexIterator yIter = ydata.getIndexIterator();
            while (xIter.hasNext()){
                ps = new Point();
                ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                graphics.add(new Graphic(ps, cb));
            }
        }
        return graphics;
    }

    /**
     * Create a point graphic
     * @param x X
     * @param y Y
     * @param pb Point legend break
     * @return Point graphic
     */
    public static Graphic createPoint(float x, float y, PointBreak pb) {
        Point ps = new Point();
        ps.setCoordinate(new Coordinate(x, y));
        return new Graphic(ps, pb);
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param pb Point legend break
     * @return Point graphics
     */
    public static GraphicCollection createPoints(Array xdata, Array ydata, PointBreak pb) {
        GraphicCollection graphics = new GraphicCollection();
        Point ps;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        while (xIter.hasNext()) {
            ps = new Point();
            ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
            graphics.add(new Graphic(ps, pb));
        }
        return graphics;
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param cbs Color breaks
     * @return Point graphics
     */
    public static GraphicCollection createPoints(Array xdata, Array ydata, List<ColorBreak> cbs) {
        GraphicCollection graphics = new GraphicCollection();
        Point ps;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        if (cbs.size() == xdata.getSize()) {
            int i = 0;
            while (xIter.hasNext()){
                ps = new Point();
                ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                graphics.add(new Graphic(ps, cbs.get(i)));
                i++;
            }
            graphics.setSingleLegend(false);
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.UNIQUE_VALUE);
            ls.setShapeType(GeometryType.POINT);
            graphics.setLegendScheme(ls);
        } else {
            while (xIter.hasNext()){
                ps = new Point();
                ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                graphics.add(new Graphic(ps, cbs.get(0)));
            }
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.SINGLE_SYMBOL);
            ls.setShapeType(GeometryType.POINT);
            graphics.setLegendScheme(ls);
        }
        return graphics;
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param ls Legend scheme
     * @return LineString graphic
     */
    public static GraphicCollection createPoints(Array xdata, Array ydata, Array zdata, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        Point ps;
        double z;
        ColorBreak cb;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        if (ls.getLegendType() == LegendType.UNIQUE_VALUE && xdata.getSize() == ls.getBreakNum()) {
            int i = 0;
            while (xIter.hasNext()) {
                ps = new Point();
                ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                z = zIter.getDoubleNext();
                cb = ls.getLegendBreak(i);
                graphics.add(new Graphic(ps, cb));
                i += 1;
            }
        } else {
            while (xIter.hasNext()) {
                ps = new Point();
                ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
                z = zIter.getDoubleNext();
                cb = ls.findLegendBreak(z);
                if (cb != null) {
                    graphics.add(new Graphic(ps, cb));
                }
            }
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);
        return graphics;
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cb Color break
     * @return LineString graphic
     */
    public static GraphicCollection createPoints3D(Array xdata, Array ydata, Array zdata, ColorBreak cb) {
        List<ColorBreak> cbs = new ArrayList<>();
        cbs.add(cb);
        return createPoints3D(xdata, ydata, zdata, cbs);
    }

    /**
     * Create graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cbs Color breaks
     * @return LineString graphic
     */
    public static GraphicCollection createPoints3D(Array xdata, Array ydata, Array zdata, List<ColorBreak> cbs) {
        GraphicCollection graphics = new GraphicCollection();
        Point ps;
        boolean fixZ = false;
        double z = 0;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z = zdata.getDouble(0);
        }
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        if (cbs.size() == xdata.getSize()) {
            int i = 0;
            while (xIter.hasNext()) {
                ps = new Point();
                if (fixZ) {
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(), z));
                } else {
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(), zIter.getDoubleNext()));
                }
                graphics.add(new Graphic(ps, cbs.get(i)));
                i++;
            }
            graphics.setSingleLegend(false);
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.UNIQUE_VALUE);
            ls.setShapeType(GeometryType.POINT);
            graphics.setLegendScheme(ls);
        } else {
            while (xIter.hasNext()) {
                ps = new Point();
                if (fixZ) {
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(), z));
                } else {
                    ps.setCoordinate(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext(), zIter.getDoubleNext()));
                }
                graphics.add(new Graphic(ps, cbs.get(0)));
                LegendScheme ls = new LegendScheme();
                ls.setLegendBreaks(cbs);
                ls.setLegendType(LegendType.SINGLE_SYMBOL);
                ls.setShapeType(GeometryType.POINT);
                graphics.setLegendScheme(ls);
            }
        }
        return graphics;
    }

    /**
     * Create 3D point graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cdata C data array
     * @param ls Legend scheme
     * @return 3D point graphics
     */
    public static GraphicCollection createPoints3D(Array xdata, Array ydata, Array zdata, Array cdata, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        Point ps;
        double c;
        ColorBreak cb;
        boolean fixZ = false;
        double x, y, z = 0;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z = zdata.getDouble(0);
        }
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator cIter = cdata.getIndexIterator();
        while (xIter.hasNext()) {
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            c = cIter.getDoubleNext();
            if (!fixZ) {
                z = zIter.getDoubleNext();
            }
            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z) || Double.isNaN(c)) {
                continue;
            }

            ps = new Point();
            ps.setCoordinate(new Coordinate(x, y, z));
            cb = ls.findLegendBreak(c);
            graphics.add(new Graphic(ps, cb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);
        return graphics;
    }

    /**
     * Create 3D text graphics
     *
     * @param xa X data array
     * @param ya Y data array
     * @param za Z data array
     * @param sa  data array
     * @param text Text 3d
     * @return 3D point graphics
     */
    public static GraphicCollection createTexts3D(Array xa, Array ya, Array za, Array sa, ChartText3D text) {
        GraphicCollection graphics = new GraphicCollection();
        IndexIterator xIter = xa.getIndexIterator();
        IndexIterator yIter = ya.getIndexIterator();
        IndexIterator zIter = za.getIndexIterator();
        IndexIterator sIter = sa.getIndexIterator();
        double x, y, z;
        String s;
        while (xIter.hasNext()) {
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            z = zIter.getDoubleNext();
            s = sIter.getStringNext();
            ChartText3D text3D = (ChartText3D) text.clone();
            text3D.setText(s);
            text3D.setPoint(x, y, z);
            graphics.add(new Graphic(text3D, null));
        }

        return graphics;
    }

    /**
     * Create 3D stem graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cbs Color breaks
     * @param plb Stem line break
     * @param bottom Stem bottom
     * @param sameStemColor Same stem line and point color or not
     * @return Graphics
     */
    public static GraphicCollection[] createStems3D(Array xdata, Array ydata, Array zdata, List<ColorBreak> cbs,
            PolylineBreak plb, double bottom, boolean sameStemColor) {
        //Use the point collection so the stem heads are rendered by
        // PointRender as camera-facing billboards instead of flat markers
        // fixed in the data XY plane.
        PointGraphicCollection graphics = new PointGraphicCollection();
        GraphicCollection stemlines = new GraphicCollection();
        Point ps;
        boolean fixZ = false;
        double x, y, z, z0 = 0;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z0 = zdata.getDouble(0);
        }
        List<Coordinate> pzs;
        MultiLineString pls;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        if (cbs.size() == xdata.getSize()) {
            int i = 0;
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (Double.isNaN(x) || Double.isNaN(y)) {
                    continue;
                }
                ps = new Point();
                pzs = new ArrayList<>();
                if (fixZ) {
                    ps.setCoordinate(new Coordinate(x, y, z0));
                    pzs.add(new Coordinate(x, y, bottom));
                    pzs.add(new Coordinate(x, y, z0));
                } else {
                    z = zIter.getDoubleNext();
                    if (Double.isNaN(z)) {
                        continue;
                    }
                    ps.setCoordinate(new Coordinate(x, y, z));
                    pzs.add(new Coordinate(x, y, bottom));
                    pzs.add(new Coordinate(x, y, z));
                }
                graphics.add(new Graphic(ps, cbs.get(i)));
                pls = new MultiLineString();
                pls.setCoordinates(pzs);
                if (sameStemColor) {
                    PolylineBreak nplb = (PolylineBreak) plb.clone();
                    nplb.setColor(cbs.get(i).getColor());
                    stemlines.add(new Graphic(pls, nplb));
                } else {
                    stemlines.add(new Graphic(pls, plb));
                }
                i++;
            }
            graphics.setSingleLegend(false);
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.UNIQUE_VALUE);
            ls.setShapeType(GeometryType.POINT);
            graphics.setLegendScheme(ls);
        } else {
            while (xIter.hasNext()) {
                ps = new Point();
                pzs = new ArrayList<>();
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (fixZ) {
                    ps.setCoordinate(new Coordinate(x, y, z0));
                    pzs.add(new Coordinate(x, y, bottom));
                    pzs.add(new Coordinate(x, y, z0));
                } else {
                    z = zIter.getDoubleNext();
                    ps.setCoordinate(new Coordinate(x, y, z));
                    pzs.add(new Coordinate(x, y, bottom));
                    pzs.add(new Coordinate(x, y, z));
                }
                graphics.add(new Graphic(ps, cbs.get(0)));
                pls = new MultiLineString();
                pls.setCoordinates(pzs);
                if (sameStemColor) {
                    PolylineBreak nplb = (PolylineBreak) plb.clone();
                    nplb.setColor(cbs.get(0).getColor());
                    stemlines.add(new Graphic(pls, nplb));
                } else {
                    stemlines.add(new Graphic(pls, plb));
                }
            }
            LegendScheme ls = new LegendScheme();
            ls.setLegendBreaks(cbs);
            ls.setLegendType(LegendType.SINGLE_SYMBOL);
            ls.setShapeType(GeometryType.POINT);
            graphics.setLegendScheme(ls);
        }
        return new GraphicCollection[]{stemlines, graphics};
    }

    /**
     * Create 3D stem graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cdata C data array
     * @param ls Legend scheme
     * @param plb Stem line break
     * @param bottom Stem bottom
     * @param sameStemColor Same stem line and point color or not
     * @return 3D point graphics
     */
    public static GraphicCollection[] createStems3D(Array xdata, Array ydata, Array zdata, Array cdata, LegendScheme ls,
            PolylineBreak plb, double bottom, boolean sameStemColor) {
        //Use the point collection so the stem heads are rendered by
        // PointRender as camera-facing billboards instead of flat markers
        // fixed in the data XY plane.
        PointGraphicCollection graphics = new PointGraphicCollection();
        GraphicCollection stemlines = new GraphicCollection();
        Point ps;
        double c;
        ColorBreak cb;
        boolean fixZ = false;
        double x, y, z, z0 = 0;
        if (zdata.getSize() == 1 && xdata.getSize() > 1) {
            fixZ = true;
            z0 = zdata.getDouble(0);
        }
        List<Coordinate> pzs;
        MultiLineString pls;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator cIter = cdata.getIndexIterator();
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (Double.isNaN(x) || Double.isNaN(y)) {
                continue;
            }
            ps = new Point();
            pzs = new ArrayList<>();
            if (fixZ) {
                ps.setCoordinate(new Coordinate(x, y, z0));
                pzs.add(new Coordinate(x, y, bottom));
                pzs.add(new Coordinate(x, y, z0));
            } else {
                z = zIter.getDoubleNext();
                if (Double.isNaN(z)) {
                    continue;
                }
                ps.setCoordinate(new Coordinate(x, y, z));
                pzs.add(new Coordinate(x, y, bottom));
                pzs.add(new Coordinate(x, y, z));
            }
            c = cIter.getDoubleNext();
            cb = ls.findLegendBreak(c);
            graphics.add(new Graphic(ps, cb));
            pls = new MultiLineString();
            pls.setCoordinates(pzs);
            if (sameStemColor) {
                PolylineBreak nplb = (PolylineBreak) plb.clone();
                nplb.setColor(cb.getColor());
                stemlines.add(new Graphic(pls, nplb));
            } else {
                stemlines.add(new Graphic(pls, plb));
            }
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);
        return new GraphicCollection[]{stemlines, graphics};
    }

    /**
     * Create a polygon
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param pgb PolygonBreak
     * @return Graphic
     */
    public static Graphic createPolygon(Array xa, Array ya, PolygonBreak pgb) {
        double x, y;
        int n = (int) xa.getSize();
        MultiPolygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        IndexIterator xIter = xa.getIndexIterator();
        IndexIterator yIter = ya.getIndexIterator();
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            p = new Coordinate(x, y);
            points.add(p);
        }
        if (points.size() > 2) {
            pgs = new MultiPolygon();
            pgs.setCoordinates(points);
            Graphic graphic = new Graphic(pgs, pgb);
            return graphic;
        }
        return null;
    }

    /**
     * Create a polygon
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param pgb PolygonBreak
     * @return Graphic
     */
    public static Graphic createPolygon(Array xy, PolygonBreak pgb) {
        double x, y;
        int n = xy.getShape()[0];
        MultiPolygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        IndexIterator iter = xy.getIndexIterator();
        while (iter.hasNext()){
            x = iter.getDoubleNext();
            y = iter.getDoubleNext();
            p = new Coordinate(x, y);
            points.add(p);
        }
        if (points.size() > 2) {
            pgs = new MultiPolygon();
            pgs.setCoordinates(points);
            Graphic graphic = new Graphic(pgs, pgb);
            return graphic;
        }
        return null;
    }

    /**
     * Add polygons
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param pgb PolygonBreak
     * @return Graphics
     */
    public static GraphicCollection createPolygons(Array xa, Array ya, PolygonBreak pgb) {
        xa = xa.copyIfView();
        ya = ya.copyIfView();

        GraphicCollection graphics = new GraphicCollection();
        double x, y;
        int n = (int) xa.getSize();
        MultiPolygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        if (xa.getRank() == 1) {
            IndexIterator xIter = xa.getIndexIterator();
            IndexIterator yIter = ya.getIndexIterator();
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                if (Double.isNaN(x)) {
                    if (points.size() > 2) {
                        pgs = new MultiPolygon();
                        pgs.setCoordinates(points);
                        Graphic aGraphic = new Graphic(pgs, pgb);
                        graphics.add(aGraphic);
                    }
                    points = new ArrayList<>();
                } else {
                    p = new Coordinate(x, y);
                    points.add(p);
                }
            }
            if (points.size() > 2) {
                pgs = new MultiPolygon();
                pgs.setCoordinates(points);
                Graphic aGraphic = new Graphic(pgs, pgb);
                graphics.add(aGraphic);
            }
        } else {
            int[] shape = xa.getShape();
            int nRow = shape[0];
            int nCol = shape[1];
            int idx;
            for (int i = 0; i < nCol; i++) {
                points = new ArrayList<>();
                for (int j = 0; j < nRow; j++) {
                    idx = j * nCol + i;
                    x = xa.getDouble(idx);
                    y = ya.getDouble(idx);
                    points.add(new Coordinate(x, y));
                }
                pgs = new MultiPolygon();
                pgs.setCoordinates(points);
                graphics.add(new Graphic(pgs, pgb));
            }
        }
        return graphics;
    }

    /**
     * Create 3D polygons
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param pgb PolygonBreak
     * @return Graphics
     */
    public static GraphicCollection createPolygons3D(Array xa, Array ya, Array za, PolygonBreak pgb) {
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        GraphicCollection graphics = new GraphicCollection();
        double x, y, z;
        int n = (int) xa.getSize();
        MultiPolygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        if (xa.getRank() == 1) {
            IndexIterator xIter = xa.getIndexIterator();
            IndexIterator yIter = ya.getIndexIterator();
            IndexIterator zIter = za.getIndexIterator();
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                z = zIter.getDoubleNext();
                points.add(new Coordinate(x, y, z));
            }
            if (points.size() > 2) {
                pgs = new MultiPolygon();
                pgs.setCoordinates(points);
                Graphic aGraphic = new Graphic(pgs, pgb);
                graphics.add(aGraphic);
            }
        } else {
            int[] shape = xa.getShape();
            int nRow = shape[0];
            int nCol = shape[1];
            int idx;
            for (int i = 0; i < nCol; i++) {
                points = new ArrayList<>();
                for (int j = 0; j < nRow; j++) {
                    idx = j * nCol + i;
                    x = xa.getDouble(idx);
                    y = ya.getDouble(idx);
                    z = za.getDouble(idx);
                    points.add(new Coordinate(x, y, z));
                }
                pgs = new MultiPolygon();
                pgs.setCoordinates(points);
                graphics.add(new Graphic(pgs, pgb));
            }
        }
        return graphics;
    }

    /**
     * Create 3D polygons
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param pgbs PolygonBreak list
     * @return Graphics
     */
    public static PolygonGraphicCollection createPolygons3D(Array xa, Array ya, Array za, List<PolygonBreak> pgbs) {
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        PolygonGraphicCollection graphics = new PolygonGraphicCollection();
        double x, y, z;
        int n = (int) xa.getSize();
        Polygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        if (xa.getRank() == 1) {
            IndexIterator xIter = xa.getIndexIterator();
            IndexIterator yIter = ya.getIndexIterator();
            IndexIterator zIter = za.getIndexIterator();
            int ii = 0;
            while (xIter.hasNext()) {
                x = xIter.getDoubleNext();
                y = yIter.getDoubleNext();
                z = zIter.getDoubleNext();
                points.add(new Coordinate(x, y, z));
            }
            if (points.size() > 2) {
                points.add((Coordinate) points.get(0).clone());
                pgs = new Polygon();
                pgs.setCoordinates(points);
                Graphic aGraphic = Graphic.factory(pgs, pgbs.get(ii));
                graphics.add(aGraphic);
                ii++;
            }
        } else {
            int[] shape = xa.getShape();
            int nRow = shape[0];
            int nCol = shape[1];
            int idx;
            for (int i = 0; i < nCol; i++) {
                points = new ArrayList<>();
                for (int j = 0; j < nRow; j++) {
                    idx = j * nCol + i;
                    x = xa.getDouble(idx);
                    y = ya.getDouble(idx);
                    z = za.getDouble(idx);
                    points.add(new Coordinate(x, y, z));
                }
                points.add((Coordinate) points.get(0).clone());
                pgs = new Polygon();
                pgs.setCoordinates(points);
                graphics.add(Graphic.factory(pgs, pgbs.get(i)));
            }
        }
        return graphics;
    }

    /**
     * Create 3D polygons
     *
     * @param faces Faces array
     * @param vertices Vertices array
     * @param polygonBreak PolygonBreak list
     * @return Graphics
     */
    public static PolygonGraphicCollection createPolygons3D(Array faces, Array vertices, PolygonBreak polygonBreak) {
        faces = faces.copyIfView();
        vertices = vertices.copyIfView();

        PolygonGraphicCollection graphics = new PolygonGraphicCollection();
        int vIdx;
        double x, y, z;
        Polygon pgs;
        Coordinate p;
        List<Coordinate> points = new ArrayList<>();
        if (faces.getRank() == 1) {
            IndexIterator fIter = faces.getIndexIterator();
            Index index = vertices.getIndex();
            while (fIter.hasNext()) {
                vIdx = fIter.getIntNext() - 1;
                index.set0(vIdx);
                x = vertices.getDouble(index.set1(0));
                y = vertices.getDouble(index.set1(1));
                z = vertices.getDouble(index.set1(2));
                points.add(new Coordinate(x, y, z));
            }
            if (points.size() > 2) {
                points.add((Coordinate) points.get(0).clone());
                pgs = new Polygon();
                pgs.setCoordinates(points);
                Graphic aGraphic = Graphic.factory(pgs, polygonBreak);
                graphics.add(aGraphic);
            }
        } else {
            int[] shape = faces.getShape();
            int nRow = shape[0];
            int nCol = shape[1];
            Index fIndex = faces.getIndex();
            Index vIndex = vertices.getIndex();
            for (int i = 0; i < nRow; i++) {
                fIndex.set0(i);
                points = new ArrayList<>();
                for (int j = 0; j < nCol; j++) {
                    fIndex.set1(j);
                    vIdx = faces.getInt(fIndex) - 1;
                    vIndex.set0(vIdx);
                    x = vertices.getDouble(vIndex.set1(0));
                    y = vertices.getDouble(vIndex.set1(1));
                    z = vertices.getDouble(vIndex.set1(2));
                    points.add(new Coordinate(x, y, z));
                }
                points.add((Coordinate) points.get(0).clone());
                pgs = new Polygon();
                pgs.setCoordinates(points);
                graphics.add(Graphic.factory(pgs, polygonBreak));
            }
        }
        return graphics;
    }

    /**
     * Create station model graphics
     *
     * @param stationModelData Station model data
     * @param ls Legend scheme
     * @param isSurface If is surface
     * @return Station model graphics
     */
    public static GraphicCollection createStationModel(StationModelData stationModelData,
                                                      LegendScheme ls, boolean isSurface) {
        int i;
        StationModel aSM;
        float windDir, windSpeed;
        int weather, cCover, temp, dewPoint, pressure;
        Coordinate aPoint;

        GraphicCollection graphics = new GraphicCollection();

        for (i = 0; i < stationModelData.getDataNum(); i++) {
            org.meteoinfo.data.meteodata.StationModel sm = stationModelData.getData().get(i);
            windDir = (float) sm.getWindDirection();
            windSpeed = (float) sm.getWindSpeed();
            if (!(MIMath.doubleEquals(windDir, stationModelData.getMissingValue()))) {
                if (!(MIMath.doubleEquals(windSpeed, stationModelData.getMissingValue()))) {
                    aPoint = new Coordinate();
                    aPoint.x = (float) sm.getLongitude();
                    aPoint.y = (float) sm.getLatitude();
                    weather = (int) sm.getWeather();
                    cCover = (int) sm.getCloudCover();
                    temp = (int) sm.getTemperature();
                    dewPoint = (int) sm.getDewPoint();
                    pressure = (int) sm.getPressure();
                    if (isSurface) {
                        if (!(MIMath.doubleEquals(sm.getPressure(), stationModelData.getMissingValue()))) {
                            //pressure = (int)((stationModelData[9, i] - 1000) * 10);
                            String pStr = String.valueOf((int) (sm.getPressure() * 10));
                            if (pStr.length() < 3) {
                                pressure = (int) stationModelData.getMissingValue();
                            } else {
                                pStr = pStr.substring(pStr.length() - 3);
                                pressure = Integer.parseInt(pStr);
                            }
                        }
                    }

                    aSM = Draw.calStationModel(windDir, windSpeed, 0, 12, aPoint, weather,
                            temp, dewPoint, pressure, cCover);

                    graphics.add(new Graphic(aSM, new ColorBreak()));
                }
            }
        }

        graphics.setLegendScheme(ls);
        graphics.setAvoidCollision(true);

        return graphics;
    }

    /**
     * Add wireframe polylines
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param pb Polyline break
     * @return Graphics
     */
    public static GraphicCollection createWireframe(Array xa, Array ya, Array za, PolylineBreak pb) {
        GraphicCollection graphics = new GraphicCollection();
        int[] shape = xa.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        double z1, z2, z3, z4, z;
        int idx1, idx2, idx3, idx4;
        if (!xa.getIndexPrivate().isFastIterator())
            xa = xa.copy();
        if (!ya.getIndexPrivate().isFastIterator())
            ya = ya.copy();
        if (!za.getIndexPrivate().isFastIterator())
            za = za.copy();
        for (int i = 0; i < rowNum - 1; i++) {
            for (int j = 0; j < colNum - 1; j++) {
                idx1 = i * colNum + j;
                idx2 = i * colNum + j + 1;
                idx3 = (i + 1) * colNum + j;
                idx4 = (i + 1) * colNum + j + 1;
                z1 = za.getDouble(idx1);
                z2 = za.getDouble(idx2);
                z3 = za.getDouble(idx3);
                z4 = za.getDouble(idx4);
                z = (z1 + z2 + z3 + z4) / 4.0;
                MultiLineString ps = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx1), ya.getDouble(idx1), z1));
                points.add(new Coordinate(xa.getDouble(idx3), ya.getDouble(idx3), z3));
                points.add(new Coordinate(xa.getDouble(idx4), ya.getDouble(idx4), z4));
                points.add(new Coordinate(xa.getDouble(idx2), ya.getDouble(idx2), z2));
                points.add((Coordinate) points.get(0).clone());
                ps.setCoordinates(points);
                Graphic graphic = new Graphic(ps, pb);
                graphics.add(graphic);
            }
        }

        return graphics;
    }

    /**
     * Add wireframe polylines
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ls Legend scheme
     * @return Graphics
     */
    public static GraphicCollection createWireframe(Array xa, Array ya, Array za, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        int[] shape = xa.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        double z1, z2, z3, z4, z;
        int idx1, idx2, idx3, idx4;
        PolylineBreak pb;
        MultiLineString ps;
        Graphic graphic;
        List<Coordinate> points;
        if (!xa.getIndexPrivate().isFastIterator())
            xa = xa.copy();
        if (!ya.getIndexPrivate().isFastIterator())
            ya = ya.copy();
        if (!za.getIndexPrivate().isFastIterator())
            za = za.copy();
        for (int i = 0; i < rowNum - 1; i++) {
            for (int j = 0; j < colNum - 1; j++) {
                idx1 = i * colNum + j;
                idx2 = i * colNum + j + 1;
                idx3 = (i + 1) * colNum + j;
                idx4 = (i + 1) * colNum + j + 1;
                z1 = za.getDouble(idx1);
                z2 = za.getDouble(idx2);
                z3 = za.getDouble(idx3);
                z4 = za.getDouble(idx4);
                ps = new MultiLineString();
                points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx1), ya.getDouble(idx1), z1));
                points.add(new Coordinate(xa.getDouble(idx3), ya.getDouble(idx3), z3));
                ps.setCoordinates(points);
                z = (z1 + z3) * 0.5;
                ps.setValue(z);
                pb = (PolylineBreak) ls.findLegendBreak(z);
                graphic = new Graphic(ps, pb);
                graphics.add(graphic);
                ps = new MultiLineString();
                points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx3), ya.getDouble(idx3), z3));
                points.add(new Coordinate(xa.getDouble(idx4), ya.getDouble(idx4), z4));
                ps.setCoordinates(points);
                z = (z3 + z4) * 0.5;
                ps.setValue(z);
                pb = (PolylineBreak) ls.findLegendBreak(z);
                graphic = new Graphic(ps, pb);
                graphics.add(graphic);
                ps = new MultiLineString();
                points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx4), ya.getDouble(idx4), z4));
                points.add(new Coordinate(xa.getDouble(idx2), ya.getDouble(idx2), z2));
                ps.setCoordinates(points);
                z = (z4 + z2) * 0.5;
                ps.setValue(z);
                pb = (PolylineBreak) ls.findLegendBreak(z);
                graphic = new Graphic(ps, pb);
                graphics.add(graphic);
                ps = new MultiLineString();
                points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx2), ya.getDouble(idx2), z2));
                points.add(new Coordinate(xa.getDouble(idx1), ya.getDouble(idx1), z1));
                ps.setCoordinates(points);
                z = (z1 + z2) * 0.5;
                ps.setValue(z);
                pb = (PolylineBreak) ls.findLegendBreak(z);
                graphic = new Graphic(ps, pb);
                graphics.add(graphic);
            }
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Add mesh polygons
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ls Legend scheme
     * @return Graphics
     */
    public static GraphicCollection createMeshPolygons(Array xa, Array ya, Array za, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        int[] shape = xa.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        double z1, z2, z3, z4, z;
        int idx1, idx2, idx3, idx4;
        PolygonBreak pb;
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();
        for (int i = 0; i < rowNum - 1; i++) {
            for (int j = 0; j < colNum - 1; j++) {
                idx1 = i * colNum + j;
                idx2 = i * colNum + j + 1;
                idx3 = (i + 1) * colNum + j;
                idx4 = (i + 1) * colNum + j + 1;
                z1 = za.getDouble(idx1);
                z2 = za.getDouble(idx2);
                z3 = za.getDouble(idx3);
                z4 = za.getDouble(idx4);
                z = (z1 + z2 + z3 + z4) / 4.0;
                MultiPolygon ps = new MultiPolygon();
                List<Coordinate> points = new ArrayList<>();
                points.add(new Coordinate(xa.getDouble(idx1), ya.getDouble(idx1), z1));
                points.add(new Coordinate(xa.getDouble(idx3), ya.getDouble(idx3), z3));
                points.add(new Coordinate(xa.getDouble(idx4), ya.getDouble(idx4), z4));
                points.add(new Coordinate(xa.getDouble(idx2), ya.getDouble(idx2), z2));
                points.add((Coordinate) points.get(0).clone());
                ps.setCoordinates(points);
                ps.lowValue = z;
                ps.highValue = ps.lowValue;
                pb = (PolygonBreak) ls.findLegendBreak(z);
                //pb.setDrawOutline(true);
                Graphic graphic = new Graphic(ps, pb);
                graphics.add(graphic);
            }
        }
        graphics.setAllQuads(true);
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);
        return graphics;
    }

    /**
     * Create rectangle graphic
     *
     * @param pos Rectangle position
     * @param curvature Curvature
     * @param pgb Polygon break
     * @return
     */
    public static Graphic createRectangle(List<Number> pos, List<Number> curvature, PolygonBreak pgb) {
        if (curvature == null) {
            // Use a polygon so the rectangle is rendered by the common polygon
            // path (and honors logarithmic axes).
            double x0 = pos.get(0).doubleValue();
            double y0 = pos.get(1).doubleValue();
            double w = pos.get(2).doubleValue();
            double h = pos.get(3).doubleValue();
            List<Coordinate> points = new ArrayList<>();
            points.add(new Coordinate(x0, y0));
            points.add(new Coordinate(x0 + w, y0));
            points.add(new Coordinate(x0 + w, y0 + h));
            points.add(new Coordinate(x0, y0 + h));
            points.add(new Coordinate(x0, y0));
            Polygon pgs = new Polygon();
            pgs.setCoordinates(points);
            return new PolygonGraphic(pgs, pgb);
        }
        Rectangle rect = new Rectangle(pos.get(0).doubleValue(), pos.get(1).doubleValue(),
                pos.get(2).doubleValue(), pos.get(3).doubleValue());
        if (curvature != null) {
            rect.setRoundX(curvature.get(0).doubleValue());
            rect.setRoundY(curvature.get(1).doubleValue());
        }
        Graphic graphic = new Graphic(rect, pgb);
        return graphic;
    }

    /**
     * Create bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param drawError Is draw error or not
     * @param error Error
     * @param drawBottom Is draw bottom or not
     * @param bottom Bottom
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createBars(Array xdata, Array ydata, boolean autoWidth,
            Array widths, boolean drawError, Array error, boolean drawBottom, Array bottom,
            List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y;
        BarBreak bb = bbs.get(0);
        PolylineBreak ebreak = new PolylineBreak();
        ebreak.setColor(bb.getErrorColor());
        ebreak.setWidth(bb.getErrorSize());
        float capeSize = bb.getCapSize();
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        if (drawBottom) {
            bot = bottom.getDouble(0);
        }
        double miny = 0;
        //boolean baseLine = false;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        int i = 0;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            // Add bar
            if (drawBottom) {
                if (bottom.getSize() > i) {
                    bot = bottom.getDouble(i);
                }
                miny = bot;
                y += miny;
            }
//            if (y < miny) {
//                baseLine = true;
//            }
            if (widths.getSize() > 1 && widths.getSize() > i) {
                width = widths.getDouble(i);
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(x, miny));
            pList.add(new Coordinate(x, y));
            pList.add(new Coordinate(x + width, y));
            pList.add(new Coordinate(x + width, miny));
            pList.add(new Coordinate(x, miny));
            MultiPolygon pgs = new MultiPolygon();
            pgs.setCoordinates(pList);
            if (bbs.size() > i) {
                bb = bbs.get(i);
            }
            graphics.add(new Graphic(pgs, bb));

            if (drawError) {
                //Add error line
                double e = error.getDouble(i);
                pList = new ArrayList<>();
                pList.add(new Coordinate(x + width * 0.5, y - e));
                pList.add(new Coordinate(x + width * 0.5, y + e));
                CapLineString pls = new CapLineString();
                pls.setCoordinates(pList);
                pls.setCapLen(capeSize);
                graphics.add(new Graphic(pls, ebreak));
                /*//Add cap
                double cape = capeSize == null ? width * 0.25 : capeSize * 0.5;
                pList = new ArrayList<>();
                pList.add(new PointZ(x + width * 0.5 - cape, y - e));
                pList.add(new PointZ(x + width * 0.5 + cape, y - e));
                pls = new PolylineShape();
                pls.setPoints(pList);
                graphics.add(new Graphic(pls, ebreak));
                pList = new ArrayList<>();
                pList.add(new PointZ(x + width * 0.5 - cape, y + e));
                pList.add(new PointZ(x + width * 0.5 + cape, y + e));
                pls = new PolylineShape();
                pls.setPoints(pList);
                graphics.add(new Graphic(pls, ebreak));*/
            }
            i++;
        }

//        if (baseLine) {
//            List<PointZ> pList = new ArrayList<>();
//            double x1 = xdata.getDouble(0);
//            double x2 = xdata.getDouble((int) xdata.getSize() - 1);
//            x1 -= (x2 - x1);
//            x2 += (x2 - x1);
//            pList.add(new PointZ(x1, miny));
//            pList.add(new PointZ(x2, miny));
//            PolylineShape pls = new PolylineShape();
//            pls.setPoints(pList);
//            ebreak = new PolylineBreak();
//            ebreak.setColor(Color.black);
//            graphics.add(new Graphic(pls, ebreak));
//        }

        if (bbs.size() == 1) {
            graphics.setLegendBreak(bb);
        }
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create horizontal bar graphics
     *
     * @param ydata Y data array
     * @param xdata X data array
     * @param autoHeight Is auto height or not
     * @param heights Heights
     * @param drawError Is draw error or not
     * @param error Error
     * @param drawLeft Is draw left or not
     * @param left Left
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createHBars(Array ydata, Array xdata, boolean autoHeight,
            Array heights, boolean drawError, Array error, boolean drawLeft, Array left,
            List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) ydata.getSize();
        double x, y;
        BarBreak bb = bbs.get(0);
        PolylineBreak ebreak = new PolylineBreak();
        ebreak.setColor(bb.getErrorColor());
        ebreak.setWidth(bb.getErrorSize());
        double height = heights.getDouble(0);
        if (autoHeight && ydata.getSize() > 1) {
            height = (ydata.getDouble(1) - ydata.getDouble(0)) * height;
        }
        double bot = 0;
        if (drawLeft) {
            bot = left.getDouble(0);
        }
        double minx = 0;
        //boolean baseLine = false;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        int i = 0;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            // Add bar
            if (drawLeft) {
                if (left.getSize() > i) {
                    bot = left.getDouble(i);
                }
                minx = bot;
                x += minx;
            }
//            if (x < minx) {
//                baseLine = true;
//            }
            if (heights.getSize() > 1 && heights.getSize() > i) {
                height = heights.getDouble(i);
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(minx, y));
            pList.add(new Coordinate(x, y));
            pList.add(new Coordinate(x, y + height));
            pList.add(new Coordinate(minx, y + height));
            pList.add(new Coordinate(minx, y));
            MultiPolygon pgs = new MultiPolygon();
            pgs.setCoordinates(pList);
            if (bbs.size() > i) {
                bb = bbs.get(i);
            }
            graphics.add(new Graphic(pgs, bb));

            if (drawError) {
                //Add horizontal error line (caps are drawn by the renderer)
                double e = error.getDouble(i);
                pList = new ArrayList<>();
                pList.add(new Coordinate(x - e, y + height * 0.5));
                pList.add(new Coordinate(x + e, y + height * 0.5));
                CapLineString pls = new CapLineString();
                pls.setCoordinates(pList);
                pls.setCapLen(bb.getCapSize());
                graphics.add(new Graphic(pls, ebreak));
            }
            i++;
        }

//        if (baseLine) {
//            List<PointZ> pList = new ArrayList<>();
//            double y1 = ydata.getDouble(0);
//            double y2 = ydata.getDouble((int) ydata.getSize() - 1);
//            y1 -= (y2 - y1);
//            y2 += (y2 - y1);
//            pList.add(new PointZ(minx, y1));
//            pList.add(new PointZ(minx, y2));
//            PolylineShape pls = new PolylineShape();
//            pls.setPoints(pList);
//            ebreak = new PolylineBreak();
//            ebreak.setColor(Color.black);
//            graphics.add(new Graphic(pls, ebreak));
//        }

        if (bbs.size() == 1) {
            graphics.setLegendBreak(bb);
        }
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param drawError Is draw error or not
     * @param error Error
     * @param drawBottom Is draw bottom or not
     * @param bottom Bottom
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createBars1(Array xdata, Array ydata, boolean autoWidth,
            Array widths, boolean drawError, Array error, boolean drawBottom, Array bottom,
            List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y;
        BarBreak bb = bbs.get(0);
        PolylineBreak ebreak = new PolylineBreak();
        ebreak.setColor(bb.getErrorColor());
        ebreak.setWidth(bb.getErrorSize());
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        if (drawBottom) {
            bot = bottom.getDouble(0);
        }
        double miny = 0;
        boolean baseLine = false;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        int i = 0;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            // Add bar
            if (drawBottom) {
                if (bottom.getSize() > i) {
                    bot = bottom.getDouble(i);
                }
                miny = bot;
                y += miny;
            }
            if (y < miny) {
                baseLine = true;
            }
            if (widths.getSize() > 1 && widths.getSize() > i) {
                width = widths.getDouble(i);
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(x, miny));
            for (double x1 = x; x1 < x + width; x1 += width / 100) {
                pList.add(new Coordinate(x1, y));
            }
            pList.add(new Coordinate(x + width, y));
            for (double x1 = x + width; x1 > x; x1 -= width / 20) {
                pList.add(new Coordinate(x1, miny));
            }
            pList.add(new Coordinate(x, miny));
            MultiPolygon pgs = new MultiPolygon();
            pgs.setCoordinates(pList);
            if (bbs.size() > i) {
                bb = bbs.get(i);
            }
            graphics.add(new Graphic(pgs, bb));

            if (drawError) {
                //Add error line
                double e = error.getDouble(i);
                pList = new ArrayList<>();
                pList.add(new Coordinate(x + width * 0.5, y - e));
                pList.add(new Coordinate(x + width * 0.5, y + e));
                MultiLineString pls = new MultiLineString();
                pls.setCoordinates(pList);
                graphics.add(new Graphic(pls, ebreak));
                //Add cap
                pList = new ArrayList<>();
                pList.add(new Coordinate(x + width * 0.25, y - e));
                pList.add(new Coordinate(x + width * 0.75, y - e));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                graphics.add(new Graphic(pls, ebreak));
                pList = new ArrayList<>();
                pList.add(new Coordinate(x + width * 0.25, y + e));
                pList.add(new Coordinate(x + width * 0.75, y + e));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                graphics.add(new Graphic(pls, ebreak));
            }
            i++;
        }

        if (baseLine) {
            List<Coordinate> pList = new ArrayList<>();
            double x1 = xdata.getDouble(0);
            double x2 = xdata.getDouble((int) xdata.getSize() - 1);
            x1 -= (x2 - x1);
            x2 += (x2 - x1);
            pList.add(new Coordinate(x1, miny));
            pList.add(new Coordinate(x2, miny));
            MultiLineString pls = new MultiLineString();
            pls.setCoordinates(pList);
            ebreak = new PolylineBreak();
            ebreak.setColor(Color.black);
            graphics.add(new Graphic(pls, ebreak));
        }

        if (bbs.size() == 1) {
            graphics.setLegendBreak(bb);
        }
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create 3D bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param bottom Bottom
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createBars3D(Array xdata, Array ydata, Array zdata, boolean autoWidth,
            Array widths, Array bottom, List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y, z;
        BarBreak bb = bbs.get(0);
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        double minz = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        int i = 0;
        double hw = width * 0.5;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            z = zIter.getDoubleNext();
            if (!Double.isNaN(z)) {
                // Add bar
                if (widths.getSize() > 1 && widths.getSize() > i) {
                    width = widths.getDouble(i);
                    hw = width * 0.5;
                }
                List<Coordinate> pList = new ArrayList<>();
                pList.add(new Coordinate(x + hw, y + hw, minz));
                pList.add(new Coordinate(x + hw, y - hw, minz));
                pList.add(new Coordinate(x + hw, y + hw, z));
                pList.add(new Coordinate(x + hw, y - hw, z));
                pList.add(new Coordinate(x - hw, y + hw, minz));
                pList.add(new Coordinate(x - hw, y - hw, minz));
                pList.add(new Coordinate(x - hw, y + hw, z));
                pList.add(new Coordinate(x - hw, y - hw, z));
                Cubic cs = new Cubic();
                cs.setCoordinates(pList);
                if (bbs.size() > i) {
                    bb = bbs.get(i);
                }
                graphics.add(new Graphic(cs, bb));

                i++;
            }
        }

        LegendScheme ls = new LegendScheme();
        for (BarBreak barBreak : bbs) {
            ls.addLegendBreak(barBreak);
        }
        graphics.setLegendScheme(ls);
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create 3D bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cdata Color data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param bottom Bottom
     * @param ls Legend scheme
     * @return Bar graphics
     */
    public static GraphicCollection createBars3D(Array xdata, Array ydata, Array zdata, Array cdata, boolean autoWidth,
                                                   Array widths, Array bottom, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y, z, v;
        BarBreak bb;
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        double minz = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator cIter = cdata.getIndexIterator();
        int i = 0;
        double hw = width * 0.5;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            z = zIter.getDoubleNext();
            v = cIter.getDoubleNext();
            if (!Double.isNaN(z)) {
                // Add bar
                if (widths.getSize() > 1 && widths.getSize() > i) {
                    width = widths.getDouble(i);
                    hw = width * 0.5;
                }
                List<Coordinate> pList = new ArrayList<>();
                pList.add(new Coordinate(x + hw, y + hw, minz));
                pList.add(new Coordinate(x + hw, y - hw, minz));
                pList.add(new Coordinate(x + hw, y + hw, z));
                pList.add(new Coordinate(x + hw, y - hw, z));
                pList.add(new Coordinate(x - hw, y + hw, minz));
                pList.add(new Coordinate(x - hw, y - hw, minz));
                pList.add(new Coordinate(x - hw, y + hw, z));
                pList.add(new Coordinate(x - hw, y - hw, z));
                Cubic cs = new Cubic();
                cs.setCoordinates(pList);
                bb = new BarBreak((PolygonBreak) ls.findLegendBreak(v));
                graphics.add(new Graphic(cs, bb));

                i++;
            }
        }
        graphics.setLegendScheme(ls);
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create 3D cylinder bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param bottom Bottom
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createCylinderBars3D(Array xdata, Array ydata, Array zdata, boolean autoWidth,
                                                 Array widths, Array bottom, List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y, z;
        BarBreak bb = bbs.get(0);
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        double minz = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        int i = 0;
        double hw = width * 0.5;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            z = zIter.getDoubleNext();
            // Add bar
            if (widths.getSize() > 1 && widths.getSize() > i) {
                width = widths.getDouble(i);
                hw = width * 0.5;
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(x, y, minz));
            pList.add(new Coordinate(x, y, z));
            Cylinder cs = new Cylinder(pList, hw);
            if (bbs.size() > i) {
                bb = bbs.get(i);
            }
            graphics.add(new Graphic(cs, bb));

            i++;
        }

        LegendScheme ls = new LegendScheme();
        for (BarBreak barBreak : bbs) {
            ls.addLegendBreak(barBreak);
        }
        graphics.setLegendScheme(ls);
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create 3D cylinder bar graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param cdata Color data array
     * @param autoWidth Is auto width or not
     * @param widths Width
     * @param bottom Bottom
     * @param ls Legend scheme
     * @return Bar graphics
     */
    public static GraphicCollection createCylinderBars3D(Array xdata, Array ydata, Array zdata, Array cdata, boolean autoWidth,
                                                           Array widths, Array bottom, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y, z, v;
        BarBreak bb;
        double width = widths.getDouble(0);
        if (autoWidth && xdata.getSize() > 1) {
            width = (xdata.getDouble(1) - xdata.getDouble(0)) * width;
        }
        double bot = 0;
        double minz = 0;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator cIter = cdata.getIndexIterator();
        int i = 0;
        double hw = width * 0.5;
        while (xIter.hasNext()){
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            z = zIter.getDoubleNext();
            v = cIter.getDoubleNext();
            // Add bar
            if (widths.getSize() > 1 && widths.getSize() > i) {
                width = widths.getDouble(i);
                hw = width * 0.5;
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(x, y, minz));
            pList.add(new Coordinate(x, y, z));
            Cylinder cs = new Cylinder(pList, hw);
            bb = new BarBreak((PolygonBreak) ls.findLegendBreak(v));
            graphics.add(new Graphic(cs, bb));

            i++;
        }

        graphics.setLegendScheme(ls);
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create histogram bar graphics
     *
     * @param data The data array
     * @param bins Bins number
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createHistBars(Array data, int bins,
            List<BarBreak> bbs) {
        List<Array> r = ArrayUtil.histogram(data, bins);
        Array xdata = r.get(1);
        Array ydata = r.get(0);
        return createHistBars(data, xdata, ydata, bbs);
    }

    /**
     * Create histogram bar graphics
     *
     * @param data The data array
     * @param bins Bins array
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createHistBars(Array data, Array bins,
            List<BarBreak> bbs) {
        List<Array> r = ArrayUtil.histogram(data, bins);
        Array xdata = r.get(1);
        Array ydata = r.get(0);
        return createHistBars(data, xdata, ydata, bbs);
    }

    /**
     * Create histogram bar graphics
     *
     * @param data The data array
     * @param xdata X bins data
     * @param ydata Y bins data
     * @param bbs Bar breaks
     * @return Bar graphics
     */
    public static GraphicCollection createHistBars(Array data, Array xdata, Array ydata,
            List<BarBreak> bbs) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) ydata.getSize();
        double x, y, width;
        BarBreak bb = bbs.get(0);
        if (!xdata.getIndexPrivate().isFastIterator())
            xdata = xdata.copy();
        if (!ydata.getIndexPrivate().isFastIterator())
            ydata = ydata.copy();
        for (int i = 0; i < n; i++) {
            x = (xdata.getDouble(i + 1) + xdata.getDouble(i)) * 0.5;
            width = xdata.getDouble(i + 1) - xdata.getDouble(i);
            y = ydata.getDouble(i);
            Bar bs = new Bar();
            bs.setCoordinate(new Coordinate(x, y));
            bs.setAutoWidth(false);
            bs.setWidth(width);
            bs.setDrawBottom(false);
            if (bbs.size() > i) {
                bb = bbs.get(i);
            }
            graphics.add(new Graphic(bs, bb));
        }
        if (bbs.size() == 1) {
            graphics.setSingleLegend(true);
        } else {
            graphics.setSingleLegend(false);
        }

        return graphics;
    }

    /**
     * Create stem graphics
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param plb Polyline break
     * @param pb Point break
     * @param bplb Baseline break
     * @param bottom Bottom
     * @return Bar graphics
     */
    public static GraphicCollection createStems(Array xdata, Array ydata, PolylineBreak plb, PointBreak pb,
            PolylineBreak bplb, double bottom) {
        GraphicCollection graphics = new GraphicCollection();
        int n = (int) xdata.getSize();
        double x, y;
        double miny = bottom;
        boolean baseLine = false;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        while (xIter.hasNext()) {
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (Double.isNaN(x) || Double.isNaN(y)) {
                continue;
            }
            // Add stem
            if (y < miny) {
                baseLine = true;
            }
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(x, miny));
            pList.add(new Coordinate(x, y));
            MultiLineString pls = new MultiLineString();
            pls.setCoordinates(pList);
            graphics.add(new Graphic(pls, plb));
            Point ps = new Point();
            ps.setCoordinate(new Coordinate(x, y));
            graphics.add(new Graphic(ps, pb));
        }

        if (baseLine) {
            List<Coordinate> pList = new ArrayList<>();
            Index xIdx = xdata.getIndex();
            xIdx.setCurrentCounter(0);
            double x1 = xdata.getDouble(xIdx);
            xIdx.setCurrentCounter((int)xdata.getSize() - 1);
            double x2 = xdata.getDouble(xIdx);
            pList.add(new Coordinate(x1, miny));
            pList.add(new Coordinate(x2, miny));
            MultiLineString pls = new MultiLineString();
            pls.setCoordinates(pList);
            graphics.add(new Graphic(pls, bplb));
        }
        graphics.setSingleLegend(false);

        return graphics;
    }

    /**
     * Create an image graphic
     *
     * @param image The image
     * @return Image graphic
     */
    public static Graphic createImage(BufferedImage image) {
        Image ishape = new Image();
        ishape.setCoordinate(new Coordinate(0, 0));
        ishape.setImage(image);
        ishape.setExtent(new Extent(0, image.getWidth(), 0, image.getHeight()));
        return new Graphic(ishape, new ColorBreak());
    }

    /**
     * Create an image graphic from a buffered image placed on a given extent.
     * The image coordinates are stored bottom-left, bottom-right, top-right,
     * top-left, which is the order the renderers expect.
     *
     * @param image The buffered image
     * @param xmin Minimum x coordinate
     * @param xmax Maximum x coordinate
     * @param ymin Minimum y coordinate
     * @param ymax Maximum y coordinate
     * @param offset Offset of the z axis
     * @param zdir Z direction - x, y or z
     * @param interpolation Interpolation option
     * @return Image graphic
     */
    public static Graphic createImage(BufferedImage image, double xmin, double xmax,
                                      double ymin, double ymax, double offset,
                                      String zdir, String interpolation) {
        Image ishape = new Image();
        ishape.setImage(image);
        if (interpolation != null) {
            ishape.setInterpolation(interpolation);
        }
        List<Coordinate> coords = new ArrayList<>();
        Extent ex3;
        switch (zdir == null ? "z" : zdir.toLowerCase()) {
            case "x":
                ex3 = new Extent(offset, offset, xmin, xmax, ymin, ymax);
                coords.add(new Coordinate(offset, xmin, ymin));
                coords.add(new Coordinate(offset, xmax, ymin));
                coords.add(new Coordinate(offset, xmax, ymax));
                coords.add(new Coordinate(offset, xmin, ymax));
                break;
            case "y":
                ex3 = new Extent(xmin, xmax, offset, offset, ymin, ymax);
                coords.add(new Coordinate(xmin, offset, ymin));
                coords.add(new Coordinate(xmax, offset, ymin));
                coords.add(new Coordinate(xmax, offset, ymax));
                coords.add(new Coordinate(xmin, offset, ymax));
                break;
            default:
                ex3 = new Extent(xmin, xmax, ymin, ymax, offset, offset);
                coords.add(new Coordinate(xmin, ymin, offset));
                coords.add(new Coordinate(xmax, ymin, offset));
                coords.add(new Coordinate(xmax, ymax, offset));
                coords.add(new Coordinate(xmin, ymax, offset));
                break;
        }
        // setCoordinate also updates the extent from the point, so the extent
        // and the corner coordinates have to be set afterwards
        ishape.setCoordinate(new Coordinate(xmin, ymin, offset));
        ishape.setExtent(ex3);
        ishape.setCoords(coords);
        return new Graphic(ishape, new ColorBreak());
    }

    /**
     * Create image
     *
     * @param gdata data array
     * @param extent Extent
     * @return Image graphic
     */
    public static Graphic createImage(Array gdata, List<Number> extent) {
        return createImage(gdata, extent, false);
    }

    /**
     * Create image
     *
     * @param gdata data array
     * @param extent Extent
     * @param yReverse Y axis reverse or not
     * @return Image graphic
     */
    public static Graphic createImage(Array gdata, List<Number> extent, boolean yReverse) {
        int width, height;
        width = gdata.getShape()[1];
        height = gdata.getShape()[0];
        Color undefColor = Color.white;
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Color color;
        Index index = gdata.getIndex();
        boolean isAlpha = gdata.getShape()[2] == 4;
        if (gdata.getDataType() == DataType.FLOAT || gdata.getDataType() == DataType.DOUBLE) {
            float r, g, b;
            if (isAlpha) {
                float a;
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = gdata.getFloat(index.set(i, j, 0));
                        g = gdata.getFloat(index.set(i, j, 1));
                        b = gdata.getFloat(index.set(i, j, 2));
                        a = gdata.getFloat(index.set(i, j, 3));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b) || Double.isNaN(a)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b, a);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            } else {
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = gdata.getFloat(index.set(i, j, 0));
                        g = gdata.getFloat(index.set(i, j, 1));
                        b = gdata.getFloat(index.set(i, j, 2));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            }
        } else {
            int r, g, b;
            if (isAlpha) {
                int a;
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = gdata.getInt(index.set(i, j, 0));
                        g = gdata.getInt(index.set(i, j, 1));
                        b = gdata.getInt(index.set(i, j, 2));
                        a = gdata.getInt(index.set(i, j, 3));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b) || Double.isNaN(a)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b, a);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            } else {
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = gdata.getInt(index.set(i, j, 0));
                        g = gdata.getInt(index.set(i, j, 1));
                        b = gdata.getInt(index.set(i, j, 2));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            }
        }

        Image ishape = new Image();
        double minx, maxx, miny, maxy;
        if (extent == null) {
            minx = 0;
            maxx = width;
            miny = 0;
            maxy = height;
        } else {
            minx = extent.get(0).doubleValue();
            maxx = extent.get(1).doubleValue();
            miny = extent.get(2).doubleValue();
            maxy = extent.get(3).doubleValue();
        }
        ishape.setCoordinate(new Coordinate(minx, miny));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(minx, maxx, miny, maxy));
        return new Graphic(ishape, new ColorBreak());
    }

    /**
     * Create image by RGB data array
     *
     * @param data RGB data array list
     * @param extent Extent
     * @return Image graphic
     */
    public static Graphic createImage(List<Array> data, List<Number> extent) {
        return createImage(data, extent, false);
    }

    /**
     * Create image by RGB data array
     *
     * @param data RGB data array list
     * @param extent Extent
     * @param yReverse Y coordinate reverse or not
     * @return Image graphic
     */
    public static Graphic createImage(List<Array> data, List<Number> extent, boolean yReverse) {
        int width, height;
        width = data.get(0).getShape()[1];
        height = data.get(0).getShape()[0];
        Color undefColor = Color.white;
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Color color;
        boolean isAlpha = data.size() == 4;
        Array rdata = data.get(0);
        Array gdata = data.get(1);
        Array bdata = data.get(2);
        Index rindex = rdata.getIndex();
        Index gindex = gdata.getIndex();
        Index bindex = bdata.getIndex();
        if (rdata.getDataType() == DataType.FLOAT || rdata.getDataType() == DataType.DOUBLE) {
            float r, g, b;
            if (isAlpha) {
                float a;
                Array adata = data.get(3);
                Index aindex = adata.getIndex();
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = rdata.getFloat(rindex.set(i, j));
                        g = gdata.getFloat(gindex.set(i, j));
                        b = bdata.getFloat(bindex.set(i, j));
                        a = adata.getFloat(aindex.set(i, j));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b) || Double.isNaN(a)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b, a);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            } else {
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = rdata.getFloat(rindex.set(i, j));
                        g = gdata.getFloat(gindex.set(i, j));
                        b = bdata.getFloat(bindex.set(i, j));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            }
        } else {
            int r, g, b;
            if (isAlpha) {
                int a;
                Array adata = data.get(3);
                Index aindex = adata.getIndex();
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = rdata.getInt(rindex.set(i, j));
                        g = gdata.getInt(gindex.set(i, j));
                        b = bdata.getInt(bindex.set(i, j));
                        a = adata.getInt(aindex.set(i, j));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b) || Double.isNaN(a)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b, a);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            } else {
                for (int i = 0; i < height; i++) {
                    for (int j = 0; j < width; j++) {
                        r = rdata.getInt(rindex.set(i, j));
                        g = gdata.getInt(gindex.set(i, j));
                        b = bdata.getInt(bindex.set(i, j));
                        if (Double.isNaN(r) || Double.isNaN(g) || Double.isNaN(b)) {
                            color = undefColor;
                        } else {
                            color = new Color(r, g, b);
                        }
                        if (yReverse)
                            aImage.setRGB(j, i, color.getRGB());
                        else
                            aImage.setRGB(j, height - i - 1, color.getRGB());
                    }
                }
            }
        }

        Image ishape = new Image();
        double minx, maxx, miny, maxy;
        if (extent == null) {
            minx = 0;
            maxx = width;
            miny = 0;
            maxy = height;
        } else {
            minx = extent.get(0).doubleValue();
            maxx = extent.get(1).doubleValue();
            miny = extent.get(2).doubleValue();
            maxy = extent.get(3).doubleValue();
        }
        ishape.setCoordinate(new Coordinate(minx, miny));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(minx, maxx, miny, maxy));
        return new Graphic(ishape, new ColorBreak());
    }

    /**
     * Create image by RGB data array
     *
     * @param x X data array
     * @param y Y data array
     * @param data RGB data array list
     * @param offset Offset in z axis
     * @param zdir Z direction - x, y or z
     * @param interpolation Interpolation
     * @return Graphics
     */
    public static GraphicCollection createImage(Array x, Array y, List<Array> data, double offset,
            String zdir, String interpolation) {
        Graphic gg = createImage(data, null);
        if (interpolation != null) {
            ((Image) gg.getGeometry()).setInterpolation(interpolation);
        }
        Image shape = (Image)gg.getGeometry();
        Extent extent = new Extent(x.getDouble(0), x.getDouble((int) x.getSize() - 1),
                y.getDouble(0), y.getDouble((int) y.getSize() - 1));
        Extent ex3 = new Extent();
        List<Coordinate> coords = new ArrayList<>();
        switch (zdir.toLowerCase()) {
            case "x":
                ex3 = new Extent(offset, offset, extent.minX, extent.maxX, extent.minY, extent.maxY);
                coords.add(new Coordinate(offset, extent.minX, extent.minY));
                coords.add(new Coordinate(offset, extent.maxX, extent.minY));
                coords.add(new Coordinate(offset, extent.maxX, extent.maxY));
                coords.add(new Coordinate(offset, extent.minX, extent.maxY));
                break;
            case "y":
                ex3 = new Extent(extent.minX, extent.maxX, offset, offset, extent.minY, extent.maxY);
                coords.add(new Coordinate(extent.minX, offset, extent.minY));
                coords.add(new Coordinate(extent.maxX, offset, extent.minY));
                coords.add(new Coordinate(extent.maxX, offset, extent.maxY));
                coords.add(new Coordinate(extent.minX, offset, extent.maxY));
                break;
            case "z":
                ex3 = new Extent(extent.minX, extent.maxX, extent.minY, extent.maxY, offset, offset);
                coords.add(new Coordinate(extent.minX, extent.minY, offset));
                coords.add(new Coordinate(extent.maxX, extent.minY, offset));
                coords.add(new Coordinate(extent.maxX, extent.maxY, offset));
                coords.add(new Coordinate(extent.minX, extent.maxY, offset));
                break;
        }
        shape.setExtent(ex3);
        shape.setCoords(coords);
        GraphicCollection graphics = new GraphicCollection();
        graphics.setFixZ(true);
        graphics.setZDir(zdir);
        graphics.setZValue(offset);
        graphics.add(gg);
        return graphics;
    }

    /**
     * Create image
     *
     * @param gdata Grid data array
     * @param ls Legend scheme
     * @return Image
     */
    public static BufferedImage createImage(Array gdata, LegendScheme ls) {
        gdata = gdata.copyIfView();

        int width, height, breakNum;
        width = gdata.getShape()[1];
        height = gdata.getShape()[0];
        breakNum = ls.getBreakNum();
        double[] breakValue = new double[breakNum];
        Color[] breakColor = new Color[breakNum];
        Color undefColor = Color.white;
        for (int i = 0; i < breakNum; i++) {
            breakValue[i] = Double.parseDouble(ls.getLegendBreaks().get(i).getEndValue().toString());
            breakColor[i] = ls.getLegendBreaks().get(i).getColor();
            if (ls.getLegendBreaks().get(i).isNoData()) {
                undefColor = ls.getLegendBreaks().get(i).getColor();
            }
        }
        Color defaultColor = breakColor[breakNum - 1];    //Last color
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        double oneValue;
        Color oneColor;
        Index index = gdata.getIndex();
        for (int i = 0; i < height; i++) {
            for (int j = 0; j < width; j++) {
                index.set(i, j);
                oneValue = gdata.getDouble(index);
                if (Double.isNaN(oneValue)) {
                    oneColor = undefColor;
                } else {
                    oneColor = defaultColor;
                    if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                        for (int k = 0; k < breakNum - 1; k++) {
                            if (oneValue < breakValue[k]) {
                                oneColor = breakColor[k];
                                break;
                            }
                        }
                    } else {
                        for (int k = 0; k < breakNum - 1; k++) {
                            if (oneValue == breakValue[k]) {
                                oneColor = breakColor[k];
                                break;
                            }
                        }
                    }
                }
                //aImage.setRGB(j, height - i - 1, oneColor.getRGB());
                aImage.setRGB(j, i, oneColor.getRGB());
            }
        }

        return aImage;
    }

    /**
     * Create image
     *
     * @param gdata Grid data array
     * @param ls Legend scheme
     * @param extent Extent
     * @return Image graphic
     */
    public static Graphic createImage(Array gdata, LegendScheme ls, List<Number> extent) {
        int width, height, breakNum;
        width = gdata.getShape()[1];
        height = gdata.getShape()[0];
        breakNum = ls.getBreakNum();
        double[] breakValue = new double[breakNum];
        Color[] breakColor = new Color[breakNum];
        Color undefColor = Color.white;
        for (int i = 0; i < breakNum; i++) {
            breakValue[i] = Double.parseDouble(ls.getLegendBreaks().get(i).getEndValue().toString());
            breakColor[i] = ls.getLegendBreaks().get(i).getColor();
            if (ls.getLegendBreaks().get(i).isNoData()) {
                undefColor = ls.getLegendBreaks().get(i).getColor();
            }
        }
        Color defaultColor = breakColor[breakNum - 1];    //Last color
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        double oneValue;
        Color oneColor;
        Index index = gdata.getIndex();
        for (int i = 0; i < height; i++) {
            for (int j = 0; j < width; j++) {
                index.set(i, j);
                oneValue = gdata.getDouble(index);
                if (Double.isNaN(oneValue)) {
                    oneColor = undefColor;
                } else {
                    oneColor = defaultColor;
                    if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                        for (int k = 0; k < breakNum - 1; k++) {
                            if (oneValue < breakValue[k]) {
                                oneColor = breakColor[k];
                                break;
                            }
                        }
                    } else {
                        for (int k = 0; k < breakNum - 1; k++) {
                            if (oneValue == breakValue[k]) {
                                oneColor = breakColor[k];
                                break;
                            }
                        }
                    }
                }
                aImage.setRGB(j, height - i - 1, oneColor.getRGB());
            }
        }

        Image ishape = new Image();
        double minx, maxx, miny, maxy;
        if (extent == null) {
            minx = 0;
            maxx = width;
            miny = 0;
            maxy = height;
        } else {
            minx = extent.get(0).doubleValue();
            maxx = extent.get(1).doubleValue();
            miny = extent.get(2).doubleValue();
            maxy = extent.get(3).doubleValue();
        }
        ishape.setCoordinate(new Coordinate(minx, miny));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(minx, maxx, miny, maxy));
        return new Graphic(ishape, new ColorBreak());
    }

    /**
     * Create image
     *
     * @param gdata Grid data array
     * @param ls Legend scheme
     * @return Image graphic
     */
    public static Graphic createImage(GridArray gdata, LegendScheme ls) {
        int width, height;
        width = gdata.getXNum();
        height = gdata.getYNum();
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (ls.getColorMap() == null) {
            int breakNum = ls.getBreakNum();
            double[] breakValue = new double[breakNum];
            Color[] breakColor = new Color[breakNum];
            Color undefColor = Color.white;
            for (int i = 0; i < breakNum; i++) {
                breakValue[i] = Double.parseDouble(ls.getLegendBreaks().get(i).getEndValue().toString());
                breakColor[i] = ls.getLegendBreaks().get(i).getColor();
                if (ls.getLegendBreaks().get(i).isNoData()) {
                    undefColor = ls.getLegendBreaks().get(i).getColor();
                }
            }
            Color defaultColor = breakColor[breakNum - 1];    //Last color
            double oneValue;
            Color oneColor;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    oneValue = gdata.getDoubleValue(i, j);
                    if (Double.isNaN(oneValue) || MIMath.doubleEquals(oneValue, gdata.missingValue)) {
                        oneColor = undefColor;
                    } else {
                        oneColor = defaultColor;
                        if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue < breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        } else {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue == breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        }
                    }
                    aImage.setRGB(j, height - i - 1, oneColor.getRGB());
                }
            }
        } else {
            ColorMap colorMap = ls.getColorMap();
            int n = colorMap.getColorCount();
            Normalize normalize = ls.getNormalize();
            if (normalize == null) {
                normalize = new Normalize(ls.getMinValue(), ls.getMaxValue());
            }
            double v;
            Color fillColor = colorMap.getFillColor();
            Color color;
            int idx;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    v = gdata.getDoubleValue(i, j);
                    if (Double.isNaN(v) || MIMath.doubleEquals(v, gdata.missingValue)) {
                        color = fillColor;
                    } else {
                        idx = (int) (normalize.apply(v).floatValue() * n);
                        if (idx < 0)
                            idx = 0;
                        else if (idx >= n)
                            idx = n - 1;
                        color = colorMap.getColor(idx);
                    }
                    aImage.setRGB(j, height - i - 1, color.getRGB());
                }
            }
        }

        Image ishape = new Image();
        double xdelta = BigDecimalUtil.mul(gdata.getXDelt(), 0.5);
        double xmin = BigDecimalUtil.sub(gdata.xArray[0], xdelta);
        double xmax = BigDecimalUtil.add(gdata.getXMax(), xdelta);
        double ydelta = BigDecimalUtil.mul(gdata.getYDelt(), 0.5);
        double ymin = BigDecimalUtil.sub(gdata.yArray[0], ydelta);
        double ymax = BigDecimalUtil.add(gdata.getYMax(), ydelta);
        ishape.setCoordinate(new Coordinate(xmin, ymin));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(xmin, xmax, ymin, ymax));
        return new ImageGraphic(ishape, ls);
    }

    /**
     * Create image
     *
     * @param gdata Grid data array
     * @param ls Legend scheme
     * @param extent Extent
     * @return Image graphic
     */
    public static Graphic createImage(GridArray gdata, LegendScheme ls, List<Number> extent) {
        int width, height, breakNum;
        width = gdata.getXNum();
        height = gdata.getYNum();
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (ls.getColorMap() == null) {
            breakNum = ls.getValidBreakNum();
            double[] breakValue = new double[breakNum];
            Color[] breakColor = new Color[breakNum];
            Color undefColor = Color.white;
            int idx = 0;
            for (ColorBreak cb : ls.getLegendBreaks()) {
                if (cb.isNoData()) {
                    undefColor = cb.getColor();
                } else {
                    breakValue[idx] = Double.parseDouble(cb.getEndValue().toString());
                    breakColor[idx] = cb.getColor();
                    idx += 1;
                }
            }
            Color defaultColor = breakColor[breakNum - 1];    //Last color
            double oneValue;
            Color oneColor;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    oneValue = gdata.getDoubleValue(i, j);
                    if (Double.isNaN(oneValue) || MIMath.doubleEquals(oneValue, gdata.missingValue)) {
                        oneColor = undefColor;
                    } else {
                        oneColor = defaultColor;
                        if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue < breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        } else {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue == breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        }
                    }
                    aImage.setRGB(j, height - i - 1, oneColor.getRGB());
                }
            }
        } else {
            ColorMap colorMap = ls.getColorMap();
            int n = colorMap.getColorCount();
            Normalize normalize = ls.getNormalize();
            double v;
            Color fillColor = colorMap.getFillColor();
            Color color;
            int idx;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    v = gdata.getDoubleValue(i, j);
                    if (Double.isNaN(v) || MIMath.doubleEquals(v, gdata.missingValue)) {
                        color = fillColor;
                    } else {
                        idx = (int) (normalize.apply(v).floatValue() * n);
                        if (idx < 0)
                            idx = 0;
                        else if (idx >= n)
                            idx = n - 1;
                        color = colorMap.getColor(idx);
                    }
                    aImage.setRGB(j, height - i - 1, color.getRGB());
                }
            }
        }

        Image ishape = new Image();
        double xmin, xmax, ymin, ymax;
        if (extent == null) {
            double xdelta = BigDecimalUtil.mul(gdata.getXDelt(), 0.5);
            xmin = BigDecimalUtil.sub(gdata.xArray[0], xdelta);
            xmax = BigDecimalUtil.add(gdata.getXMax(), xdelta);
            double ydelta = BigDecimalUtil.mul(gdata.getYDelt(), 0.5);
            ymin = BigDecimalUtil.sub(gdata.yArray[0], ydelta);
            ymax = BigDecimalUtil.add(gdata.getYMax(), ydelta);
        } else {
            xmin = extent.get(0).doubleValue();
            xmax = extent.get(1).doubleValue();
            ymin = extent.get(2).doubleValue();
            ymax = extent.get(3).doubleValue();
        }
        ishape.setCoordinate(new Coordinate(xmin, ymin));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(xmin, xmax, ymin, ymax));
        return new ImageGraphic(ishape, ls);
    }

    /**
     * Create image
     *
     * @param data Grid data array
     * @param xa X coordinates array
     * @param ya Y coordinates array
     * @param ls Legend scheme
     * @param extent Extent
     * @return Image graphic
     */
    public static Graphic createImage(Array data, Array xa, Array ya, LegendScheme ls, List<Number> extent) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();

        if (xa.getDouble(1) - xa.getDouble(0) < 0) {
            xa = xa.flip(0);
            data = data.flip(1);
        }
        if (ya.getDouble(1) - ya.getDouble(0) < 0) {
            ya = ya.flip(0);
            data = data.flip(0);
        }

        int width, height, breakNum;
        width = (int) xa.getSize();
        height = (int) ya.getSize();
        BufferedImage aImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (ls.getColorMap() == null) {
            breakNum = ls.getValidBreakNum();
            double[] breakValue = new double[breakNum];
            Color[] breakColor = new Color[breakNum];
            Color undefColor = Color.white;
            int idx = 0;
            for (ColorBreak cb : ls.getLegendBreaks()) {
                if (cb.isNoData()) {
                    undefColor = cb.getColor();
                } else {
                    breakValue[idx] = Double.parseDouble(cb.getEndValue().toString());
                    breakColor[idx] = cb.getColor();
                    idx += 1;
                }
            }
            Color defaultColor = breakColor[breakNum - 1];    //Last color
            double oneValue;
            Color oneColor;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    oneValue = data.getDouble(i * width + j);
                    if (Double.isNaN(oneValue)) {
                        oneColor = undefColor;
                    } else {
                        oneColor = defaultColor;
                        if (ls.getLegendType() == LegendType.GRADUATED_COLOR) {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue < breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        } else {
                            for (int k = 0; k < breakNum - 1; k++) {
                                if (oneValue == breakValue[k]) {
                                    oneColor = breakColor[k];
                                    break;
                                }
                            }
                        }
                    }
                    aImage.setRGB(j, height - i - 1, oneColor.getRGB());
                }
            }
        } else {
            ColorMap colorMap = ls.getColorMap();
            int n = colorMap.getColorCount();
            Normalize normalize = ls.getNormalize();
            double v;
            Color fillColor = colorMap.getFillColor();
            Color color;
            int idx;
            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    v = data.getDouble(i * width + j);
                    if (Double.isNaN(v)) {
                        color = fillColor;
                    } else {
                        idx = (int) (normalize.apply(v).floatValue() * n);
                        if (idx < 0)
                            idx = 0;
                        else if (idx >= n)
                            idx = n - 1;
                        color = colorMap.getColor(idx);
                    }
                    aImage.setRGB(j, height - i - 1, color.getRGB());
                }
            }
        }

        Image ishape = new Image();
        double xmin, xmax, ymin, ymax;
        if (extent == null) {
            double xdelta = BigDecimalUtil.mul(xa.getDouble(1) - xa.getDouble(0), 0.5);
            xmin = BigDecimalUtil.sub(xa.getDouble(0), xdelta);
            xmax = BigDecimalUtil.add(xa.getDouble(width - 1), xdelta);
            double ydelta = BigDecimalUtil.mul(ya.getDouble(1) - ya.getDouble(0), 0.5);
            ymin = BigDecimalUtil.sub(ya.getDouble(0), ydelta);
            ymax = BigDecimalUtil.add(ya.getDouble(height - 1), ydelta);
        } else {
            xmin = extent.get(0).doubleValue();
            xmax = extent.get(1).doubleValue();
            ymin = extent.get(2).doubleValue();
            ymax = extent.get(3).doubleValue();
        }
        ishape.setCoordinate(new Coordinate(xmin, ymin));
        ishape.setImage(aImage);
        ishape.setExtent(new Extent(xmin, xmax, ymin, ymax));
        return new ImageGraphic(ishape, ls);
    }

    /**
     * Create image
     *
     * @param data Grid data array
     * @param xa X coordinates array
     * @param ya Y coordinates array
     * @param missingValue Missing value
     * @param ls Legend scheme
     * @param offset Offset of z axis
     * @param zdir Z direction - x, y or z
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @param interpolation Interpolation
     * @return Graphics
     */
    public static GraphicCollection createImage(Array data, Array xa, Array ya, Number missingValue, LegendScheme ls, double offset,
                                                String zdir, List<Number> sePoint, String interpolation) {
        GridArray gridArray = new GridArray(data, xa, ya, missingValue);
        return createImage(gridArray, ls, offset, zdir, sePoint, interpolation);
    }

    /**
     * Create image
     *
     * @param gdata Grid data array
     * @param ls Legend scheme
     * @param offset Offset of z axis
     * @param zdir Z direction - x, y or z
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @param interpolation Interpolation
     * @return Graphics
     */
    public static GraphicCollection createImage(GridArray gdata, LegendScheme ls, double offset,
                                                String zdir, List<Number> sePoint, String interpolation) {
        Graphic gg = createImage(gdata, ls);
        if (interpolation != null) {
            ((Image) gg.getGeometry()).setInterpolation(interpolation);
        }
        Image shape = (Image) gg.getGeometry();
        Extent extent = shape.getExtent();
        Extent ex3 = new Extent();
        List<Coordinate> coords = new ArrayList<>();
        switch (zdir.toLowerCase()) {
            case "x":
                ex3 = new Extent(offset, offset, extent.minX, extent.maxX, extent.minY, extent.maxY);
                coords.add(new Coordinate(offset, extent.minX, extent.minY));
                coords.add(new Coordinate(offset, extent.maxX, extent.minY));
                coords.add(new Coordinate(offset, extent.maxX, extent.maxY));
                coords.add(new Coordinate(offset, extent.minX, extent.maxY));
                break;
            case "y":
                ex3 = new Extent(extent.minX, extent.maxX, offset, offset, extent.minY, extent.maxY);
                coords.add(new Coordinate(extent.minX, offset, extent.minY));
                coords.add(new Coordinate(extent.maxX, offset, extent.minY));
                coords.add(new Coordinate(extent.maxX, offset, extent.maxY));
                coords.add(new Coordinate(extent.minX, offset, extent.maxY));
                break;
            case "xy":
                ex3 = new Extent(sePoint.get(0).doubleValue(), sePoint.get(2).doubleValue(),
                        sePoint.get(1).doubleValue(), sePoint.get(3).doubleValue(), extent.minY, extent.maxY);
                coords.add(new Coordinate(sePoint.get(0).doubleValue(), sePoint.get(1).doubleValue(), extent.minY));
                coords.add(new Coordinate(sePoint.get(2).doubleValue(), sePoint.get(1).doubleValue(), extent.minY));
                coords.add(new Coordinate(sePoint.get(2).doubleValue(), sePoint.get(3).doubleValue(), extent.maxY));
                coords.add(new Coordinate(sePoint.get(0).doubleValue(), sePoint.get(3).doubleValue(), extent.maxY));
                break;
            case "z":
                ex3 = new Extent(extent.minX, extent.maxX, extent.minY, extent.maxY, offset, offset);
                coords.add(new Coordinate(extent.minX, extent.minY, offset));
                coords.add(new Coordinate(extent.maxX, extent.minY, offset));
                coords.add(new Coordinate(extent.maxX, extent.maxY, offset));
                coords.add(new Coordinate(extent.minX, extent.maxY, offset));
                break;
        }
        shape.setExtent(ex3);
        shape.setCoords(coords);
        GraphicCollection graphics = new GraphicCollection();
        graphics.setFixZ(true);
        graphics.setZDir(zdir);
        graphics.setZValue(offset);
        graphics.setSEPoint(sePoint);
        graphics.add(gg);
        graphics.setLegendScheme(ls);
        graphics.setSingleLegend(false);
        return graphics;
    }

    /**
     * Create Texture
     *
     * @param layer         Image layer
     * @param offset        Offset of z axis
     * @param xshift        X shift - to shift the grahpics in x direction, normally
     *                      for map in 180 - 360 degree east
     * @param interpolation Interpolation
     * @return Graphics
     * @throws IOException
     */
    public static GraphicCollection createTexture(String fileName, BufferedImage image, Extent extent, double offset, double xshift,
                                                  String interpolation) throws IOException {
        GraphicCollection graphics = new GraphicCollection();
        graphics.setFixZ(true);
        graphics.setZDir("z");
        graphics.setZValue(offset);
        TextureShape ishape = new TextureShape();
        ishape.setFileName(fileName);
        ishape.setImage(image);
        Extent ex3 = new Extent(extent.minX + xshift, extent.maxX + xshift, extent.minY, extent.maxY, offset, offset);
        List<Coordinate> coords = new ArrayList<>();
        coords.add(new Coordinate(extent.minX + xshift, extent.minY, offset));
        coords.add(new Coordinate(extent.maxX + xshift, extent.minY, offset));
        coords.add(new Coordinate(extent.maxX + xshift, extent.maxY, offset));
        coords.add(new Coordinate(extent.minX + xshift, extent.maxY, offset));
        ishape.setExtent(ex3);
        ishape.setCoords(coords);
        Graphic gg = new Graphic(ishape, new ColorBreak());
        if (interpolation != null) {
            ((Image) gg.getGeometry()).setInterpolation(interpolation);
        }
        graphics.add(gg);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(Array xa, Array ya, Array va, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            va = va.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb = ls.findLegendBreak(0);
        LineGraphicCollection graphics = new LineGraphicCollection();
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (int j = 0; j < aLine.PointList.size(); j++) {
                aPoint = new Coordinate();
                aPoint.x = aLine.PointList.get(j).X;
                aPoint.y = aLine.PointList.get(j).Y;
                pList.add(aPoint);
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));

            switch (ls.getLegendType()) {
                case UNIQUE_VALUE:
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
                case GRADUATED_COLOR:
                    int blNum = 0;
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        blNum += 1;
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))
                                || (v > Double.parseDouble(cb.getStartValue().toString())
                                && v < Double.parseDouble(cb.getEndValue().toString()))
                                || (blNum == ls.getBreakNum() && v == Double.parseDouble(cb.getEndValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
            }
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param offset Offset in z direction
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(Array xa, Array ya, Array va, double offset,
                                                       String zdir, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            va = va.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb;
        LineGraphicCollection graphics = new LineGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = offset;
                        aPoint.y = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.y = offset;
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.y = aLine.PointList.get(j).Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));
            cbb = ls.findLegendBreak(v);
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3-D contour lines
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param za Z coordinate array - two dimension
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines3D(Array xa, Array ya, Array za, LegendScheme ls, boolean isSmooth) {
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[] shape = za.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            za = za.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            za = za.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(za, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb;
        LineGraphicCollection graphics = new LineGraphicCollection();
        BivariateFunction interpolator = InterpUtil.getBiInterpFunc(xa, ya, za.transpose(0, 1), "linear");
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (int j = 0; j < aLine.PointList.size(); j++) {
                aPoint = new Coordinate();
                aPoint.x = aLine.PointList.get(j).X;
                aPoint.y = aLine.PointList.get(j).Y;
                aPoint.z = interpolator.value(aPoint.x, aPoint.y);
                pList.add(aPoint);
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            cbb = ls.findLegendBreak(v);
            graphics.add(Graphic.factory(aPolyline, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param offset Offset in z direction
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(Array xa, Array ya, Array va, double offset,
                                                       String zdir, LegendScheme ls, boolean isSmooth, List<Number> sePoint) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] yy = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (xx[1] - xx[0] < 0) {
            ArrayUtils.reverse(xx);
            va = va.flip(1);
        }
        if (yy[1] - yy[0] < 0) {
            ArrayUtils.reverse(yy);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, xx, yy, missingValue, S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb;
        LineGraphicCollection graphics = new LineGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        graphics.setSEPoint(sePoint);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        double x, y, xs, xe, ys, ye;
        xs = sePoint.get(0).doubleValue();
        ys = sePoint.get(1).doubleValue();
        xe = sePoint.get(2).doubleValue();
        ye = sePoint.get(3).doubleValue();
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = offset;
                        aPoint.y = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.y = offset;
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "xy":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        x = aLine.PointList.get(j).X;
                        y = aLine.PointList.get(j).Y;
                        aPoint = new Coordinate();
                        aPoint.x = x;
                        aPoint.y = ys + (ye - ys) * (x - xs) / (xe - xs);
                        aPoint.z = y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.y = aLine.PointList.get(j).Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));
            cbb = ls.findLegendBreak(v);
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param gridData Grid data
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(GridData gridData, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] x = gridData.getXArray();
        double[] y = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(x);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(y);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, x, y, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb = ls.findLegendBreak(0);
        LineGraphicCollection graphics = new LineGraphicCollection();
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (int j = 0; j < aLine.PointList.size(); j++) {
                aPoint = new Coordinate();
                aPoint.x = aLine.PointList.get(j).X;
                aPoint.y = aLine.PointList.get(j).Y;
                pList.add(aPoint);
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));

            switch (ls.getLegendType()) {
                case UNIQUE_VALUE:
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
                case GRADUATED_COLOR:
                    int blNum = 0;
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        blNum += 1;
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))
                                || (v > Double.parseDouble(cb.getStartValue().toString())
                                && v < Double.parseDouble(cb.getEndValue().toString()))
                                || (blNum == ls.getBreakNum() && v == Double.parseDouble(cb.getEndValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
            }
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param gridData Grid data
     * @param offset Offset in z direction
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(GridData gridData, double offset,
            String zdir, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] x = gridData.getXArray();
        double[] y = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(x);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(y);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, x, y, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb;
        LineGraphicCollection graphics = new LineGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = offset;
                        aPoint.y = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.y = offset;
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.y = aLine.PointList.get(j).Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));
            cbb = ls.findLegendBreak(v);
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour lines
     *
     * @param gridData Grid data
     * @param offset Offset in z direction
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @return Contour lines
     */
    public static LineGraphicCollection createContourLines(GridData gridData, double offset,
            String zdir, LegendScheme ls, boolean isSmooth, List<Number> sePoint) {
        ls = ls.convertTo(GeometryType.LINESTRING);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] xArray = gridData.getXArray();
        double[] yArray = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(xArray);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(yArray);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, xArray, yArray, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> ContourLines = (List<PolyLine>) cbs[0];

        if (ContourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            ContourLines = Contour.smoothLines(ContourLines);
        }

        PolyLine aLine;
        double v;
        ColorBreak cbb;
        LineGraphicCollection graphics = new LineGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        graphics.setSEPoint(sePoint);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        double x, y, xs, xe, ys, ye;
        xs = sePoint.get(0).doubleValue();
        ys = sePoint.get(1).doubleValue();
        xe = sePoint.get(2).doubleValue();
        ye = sePoint.get(3).doubleValue();
        for (int i = 0; i < ContourLines.size(); i++) {
            aLine = ContourLines.get(i);
            v = aLine.Value;

            LineString aPolyline = new LineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = offset;
                        aPoint.y = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.y = offset;
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.z = aLine.PointList.get(j).Y;
                        pList.add(aPoint);
                    }
                    break;
                case "xy":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        x = aLine.PointList.get(j).X;
                        y = aLine.PointList.get(j).Y;
                        aPoint = new Coordinate();
                        aPoint.x = x;
                        aPoint.y = ys + (ye - ys) * (x - xs) / (xe - xs);
                        aPoint.z = y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (int j = 0; j < aLine.PointList.size(); j++) {
                        aPoint = new Coordinate();
                        aPoint.x = aLine.PointList.get(j).X;
                        aPoint.y = aLine.PointList.get(j).Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(v);
            aPolyline.setExtent(GeometryUtil.getPointsExtent(pList));
            cbb = ls.findLegendBreak(v);
            graphics.add(new LineGraphic(aPolyline, (PolylineBreak) cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice list
     * @param ySlice Y slice list
     * @param zSlice Z slice list
     * @param ls     Legend scheme
     * @param isSmooth Smooth contour lines or not
     * @return Contour slice graphics
     */
    public static List<LineGraphicCollection> contourSlice(Array data, Array xa, Array ya, Array za, List<Number> xSlice,
                                              List<Number> ySlice, List<Number> zSlice, LegendScheme ls,
                                                         boolean isSmooth) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        List<LineGraphicCollection> sgs = new ArrayList<>();

        int dim1, dim2;
        double x, y, z;

        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];
        double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] yy = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        double[] zz = (double[])ArrayUtil.copyToNDJavaArray_Double(za);

        //X slices
        dim1 = (int) za.getSize();
        dim2 = (int) ya.getSize();
        for (int s = 0; s < xSlice.size(); s++) {
            x = xSlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 2, xa, x);
            if (r != null) {
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, yy, zz, Double.NaN, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }

                LineGraphicCollection graphics = new LineGraphicCollection();
                ColorBreak cb;
                for (PolyLine line : contourLines) {
                    LineString shape = new LineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : line.PointList) {
                        points.add(new Coordinate(x, p.X, p.Y));
                    }
                    shape.setCoordinates(points);
                    shape.setValue(line.Value);
                    //shape.setExtent(GeometryUtil.getPointsExtent(points));
                    cb = ls.findLegendBreak(line.Value);
                    graphics.add(new LineGraphic(shape, (PolylineBreak) cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        //Y slices
        dim1 = (int) za.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < ySlice.size(); s++) {
            y = ySlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 1, ya, y);
            if (r != null) {
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, xx, zz, Double.NaN, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }

                LineGraphicCollection graphics = new LineGraphicCollection();
                ColorBreak cb;
                for (PolyLine line : contourLines) {
                    LineString shape = new LineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : line.PointList) {
                        points.add(new Coordinate(p.X, y, p.Y));
                    }
                    shape.setCoordinates(points);
                    shape.setValue(line.Value);
                    cb = ls.findLegendBreak(line.Value);
                    graphics.add(new LineGraphic(shape, (PolylineBreak) cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        //Z slices
        dim1 = (int) ya.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < zSlice.size(); s++) {
            z = zSlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 0, za, z);
            if (r != null) {
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, xx, yy, Double.NaN, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }

                LineGraphicCollection graphics = new LineGraphicCollection();
                ColorBreak cb;
                for (PolyLine line : contourLines) {
                    LineString shape = new LineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : line.PointList) {
                        points.add(new Coordinate(p.X, p.Y, z));
                    }
                    shape.setCoordinates(points);
                    shape.setValue(line.Value);
                    cb = ls.findLegendBreak(line.Value);
                    graphics.add(new LineGraphic(shape, (PolylineBreak) cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        return sgs;
    }

    /**
     * Create contour slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice array - 2D
     * @param ySlice Y slice array - 2D
     * @param zSlice Z slice array - 2D
     * @param ls     Legend scheme
     * @param isSmooth Smooth contour lines or not
     * @return Contour slice graphics
     */
    public static LineGraphicCollection contourSlice(Array data, Array xa, Array ya, Array za, Array xSlice,
                                                         Array ySlice, Array zSlice, LegendScheme ls,
                                                         boolean isSmooth) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();
        xSlice = xSlice.copyIfView();
        ySlice = ySlice.copyIfView();
        zSlice = zSlice.copyIfView();

        RectNearestInterpolator3D interpolator3D = new RectNearestInterpolator3D(xa, ya, za, data);
        Array r = interpolator3D.interpolate(xSlice, ySlice, zSlice);
        int[] shape = r.getShape();
        int dim1 = shape[0], dim2 = shape[1];
        double x, y, z;
        int[] origin = new int[2];
        Array xa1d = xSlice.section(origin, new int[]{1, dim2}).copy();
        Array ya1d = ySlice.section(origin, new int[]{dim1, 1}).copy();

        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];
        double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xa1d);
        double[] yy = (double[])ArrayUtil.copyToNDJavaArray_Double(ya1d);

        // Trace contours
        double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r);
        int[][] S1 = new int[dim1][dim2];
        Object[] cbs = ContourDraw.tracingContourLines(grid,
                cValues, xx, yy, Double.NaN, S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

        if (contourLines.isEmpty()) {
            return null;
        }

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }

        BivariateFunction interpolator = InterpUtil.getBiInterpFunc(xa1d, ya1d, zSlice.transpose(0, 1), "linear");
        LineGraphicCollection graphics = new LineGraphicCollection();
        ColorBreak cb;
        for (PolyLine line : contourLines) {
            LineString pls = new LineString();
            List<Coordinate> points = new ArrayList<>();
            for (wcontour.global.PointD p : line.PointList) {
                points.add(new Coordinate(p.X, p.Y, interpolator.value(p.X, p.Y)));
            }
            pls.setCoordinates(points);
            pls.setValue(line.Value);
            cb = ls.findLegendBreak(line.Value);
            graphics.add(new LineGraphic(pls, (PolylineBreak) cb));
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xySlice XY slice list
     * @param method Interpolation method
     * @param ls     Legend scheme
     * @param isSmooth Smooth contour lines or not
     * @return Contour slice graphics
     */
    public static LineGraphicCollection contourSlice(Array data, Array xa, Array ya, Array za, List<Number> xySlice,
                                                    InterpolationMethod method, LegendScheme ls, boolean isSmooth) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        int dim1, dim2;
        double x, y, z;

        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];
        double[] zz = (double[])ArrayUtil.copyToNDJavaArray_Double(za);
        double missingValue = -9999.0;

        //XY slices
        Array[] rxy = InterpUtil.sliceXY(xa, ya, za, data, xySlice, method);
        Array r = rxy[0];
        if (r != null) {
            Array xs = rxy[1];
            double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xs);
            int[] rShape = r.getShape();
            dim1 = rShape[0];
            dim2 = rShape[1];
            double x1 = xySlice.get(0).doubleValue();
            double y1 = xySlice.get(1).doubleValue();
            double x2 = xySlice.get(2).doubleValue();
            double y2 = xySlice.get(3).doubleValue();

            double minData = ArrayMath.getMinimum(r);
            double maxData = ArrayMath.getMaximum(r);
            double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r, missingValue);
            int[][] S1 = new int[dim1][dim2];
            Object[] cbs = ContourDraw.tracingContourLines(grid,
                    cValues, xx, zz, missingValue, S1);
            List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

            if (!contourLines.isEmpty()) {
                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }

                LineGraphicCollection graphics = new LineGraphicCollection();
                ColorBreak cb;
                Coordinate pz;
                for (PolyLine line : contourLines) {
                    LineString shape = new LineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : line.PointList) {
                        x = p.X;
                        y = p.Y;
                        pz = new Coordinate();
                        pz.x = x;
                        pz.y = y1 + (y2 - y1) * (x - x1) / (x2 - x1);
                        pz.z = y;
                        points.add(pz);
                    }
                    shape.setCoordinates(points);
                    shape.setValue(line.Value);
                    cb = ls.findLegendBreak(line.Value);
                    graphics.add(new LineGraphic(shape, (PolylineBreak) cb));
                }
                graphics.setLegendScheme(ls);
                return graphics;
            }
        }

        return null;
    }

    /**
     * Create contour polygon slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice list
     * @param ySlice Y slice list
     * @param zSlice Z slice list
     * @param ls     Legend scheme
     * @param isSmooth Smooth contour lines or not
     * @return Contour polygon slice graphics
     */
    public static List<PolygonGraphicCollection> contourfSlice(Array data, Array xa, Array ya, Array za, List<Number> xSlice,
                                                         List<Number> ySlice, List<Number> zSlice, LegendScheme ls,
                                                         boolean isSmooth) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        List<PolygonGraphicCollection> sgs = new ArrayList<>();

        int dim1, dim2;
        double x, y, z;

        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];
        double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] yy = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        double[] zz = (double[])ArrayUtil.copyToNDJavaArray_Double(za);
        double missingValue = -9999.0;

        //X slices
        dim1 = (int) za.getSize();
        dim2 = (int) ya.getSize();
        for (int s = 0; s < xSlice.size(); s++) {
            x = xSlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 2, xa, x);
            if (r != null) {
                double minData = ArrayMath.getMinimum(r);
                double maxData = ArrayMath.getMaximum(r);
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r, missingValue);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, yy, zz, missingValue, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }
                List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(grid, contourLines, borders, cValues);

                PolygonGraphicCollection graphics = new PolygonGraphicCollection();
                PolygonBreak cb;
                for (wcontour.global.Polygon polygon : contourPolygons) {
                    Polygon shape = new Polygon();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : polygon.OutLine.PointList) {
                        points.add(new Coordinate(x, p.X, p.Y));
                    }
                    if (!GeoComputation.isClockwise(points)) {
                        Collections.reverse(points);
                    }
                    shape.setCoordinates(points);
                    shape.lowValue = polygon.LowValue;
                    shape.highValue = polygon.HighValue;
                    //shape.setExtent(GeometryUtil.getPointsExtent(points));
                    if (polygon.HasHoles()) {
                        for (PolyLine holeLine : polygon.HoleLines) {
                            points = new ArrayList<>();
                            for (wcontour.global.PointD p : holeLine.PointList) {
                                points.add(new Coordinate(x, p.X, p.Y));
                            }
                            shape.addHole(points);
                        }
                    }
                    int valueIdx = Arrays.binarySearch(cValues, polygon.LowValue);
                    if (valueIdx < 0) {
                        valueIdx = -valueIdx;
                    }
                    //int valueIdx = findIndex(cValues, v);
                    if (valueIdx == cValues.length - 1) {
                        shape.highValue = maxData;
                    } else {
                        shape.highValue = cValues[valueIdx + 1];
                    }
                    if (!polygon.IsHighCenter && polygon.HighValue == polygon.LowValue) {
                        shape.highValue = polygon.LowValue;
                        if (valueIdx == 0) {
                            shape.lowValue = minData;
                        } else {
                            shape.lowValue = cValues[valueIdx - 1];
                        }
                    }
                    cb = (PolygonBreak) ls.findLegendBreak(shape.lowValue);
                    graphics.add(new PolygonGraphic(shape, cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        //Y slices
        dim1 = (int) za.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < ySlice.size(); s++) {
            y = ySlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 1, ya, y);
            if (r != null) {
                double minData = ArrayMath.getMinimum(r);
                double maxData = ArrayMath.getMaximum(r);
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r, missingValue);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, xx, zz, missingValue, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }
                List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(grid, contourLines, borders, cValues);

                PolygonGraphicCollection graphics = new PolygonGraphicCollection();
                PolygonBreak cb;
                for (wcontour.global.Polygon polygon : contourPolygons) {
                    Polygon shape = new Polygon();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : polygon.OutLine.PointList) {
                        points.add(new Coordinate(p.X, y, p.Y));
                    }
                    if (!GeoComputation.isClockwise(points)) {
                        Collections.reverse(points);
                    }
                    shape.setCoordinates(points);
                    shape.lowValue = polygon.LowValue;
                    shape.highValue = polygon.HighValue;
                    //shape.setExtent(GeometryUtil.getPointsExtent(points));
                    if (polygon.HasHoles()) {
                        for (PolyLine holeLine : polygon.HoleLines) {
                            points = new ArrayList<>();
                            for (wcontour.global.PointD p : holeLine.PointList) {
                                points.add(new Coordinate(p.X, y, p.Y));
                            }
                            shape.addHole(points);
                        }
                    }
                    int valueIdx = Arrays.binarySearch(cValues, polygon.LowValue);
                    if (valueIdx < 0) {
                        valueIdx = -valueIdx;
                    }
                    //int valueIdx = findIndex(cValues, v);
                    if (valueIdx == cValues.length - 1) {
                        shape.highValue = maxData;
                    } else {
                        shape.highValue = cValues[valueIdx + 1];
                    }
                    if (!polygon.IsHighCenter && polygon.HighValue == polygon.LowValue) {
                        shape.highValue = polygon.LowValue;
                        if (valueIdx == 0) {
                            shape.lowValue = minData;
                        } else {
                            shape.lowValue = cValues[valueIdx - 1];
                        }
                    }
                    cb = (PolygonBreak) ls.findLegendBreak(shape.lowValue);
                    graphics.add(new PolygonGraphic(shape, cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        //Z slices
        dim1 = (int) ya.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < zSlice.size(); s++) {
            z = zSlice.get(s).doubleValue();
            Array r = ArrayUtil.slice(data, 0, za, z);
            if (r != null) {
                double minData = ArrayMath.getMinimum(r);
                double maxData = ArrayMath.getMaximum(r);
                double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r, missingValue);
                int[][] S1 = new int[dim1][dim2];
                Object[] cbs = ContourDraw.tracingContourLines(grid,
                        cValues, xx, yy, missingValue, S1);
                List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

                if (contourLines.isEmpty()) {
                    continue;
                }

                List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }
                List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(grid, contourLines, borders, cValues);

                PolygonGraphicCollection graphics = new PolygonGraphicCollection();
                PolygonBreak cb;
                for (wcontour.global.Polygon polygon : contourPolygons) {
                    Polygon shape = new Polygon();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : polygon.OutLine.PointList) {
                        points.add(new Coordinate(p.X, p.Y, z));
                    }
                    if (!GeoComputation.isClockwise(points)) {
                        Collections.reverse(points);
                    }
                    shape.setCoordinates(points);
                    shape.lowValue = polygon.LowValue;
                    shape.highValue = polygon.HighValue;
                    //shape.setExtent(GeometryUtil.getPointsExtent(points));
                    if (polygon.HasHoles()) {
                        for (PolyLine holeLine : polygon.HoleLines) {
                            points = new ArrayList<>();
                            for (wcontour.global.PointD p : holeLine.PointList) {
                                points.add(new Coordinate(p.X, p.Y, z));
                            }
                            shape.addHole(points);
                        }
                    }
                    int valueIdx = Arrays.binarySearch(cValues, polygon.LowValue);
                    if (valueIdx < 0) {
                        valueIdx = -valueIdx;
                    }
                    //int valueIdx = findIndex(cValues, v);
                    if (valueIdx == cValues.length - 1) {
                        shape.highValue = maxData;
                    } else {
                        shape.highValue = cValues[valueIdx + 1];
                    }
                    if (!polygon.IsHighCenter && polygon.HighValue == polygon.LowValue) {
                        shape.highValue = polygon.LowValue;
                        if (valueIdx == 0) {
                            shape.lowValue = minData;
                        } else {
                            shape.lowValue = cValues[valueIdx - 1];
                        }
                    }
                    cb = (PolygonBreak) ls.findLegendBreak(shape.lowValue);
                    graphics.add(new PolygonGraphic(shape, cb));
                }
                graphics.setLegendScheme(ls);
                sgs.add(graphics);
            }
        }

        return sgs;
    }

    /**
     * Create contour polygon slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xySlice XY slice list
     * @param method Interpolation method
     * @param ls     Legend scheme
     * @param isSmooth Smooth contour lines or not
     * @return Contour polygon slice graphics
     */
    public static PolygonGraphicCollection contourfSlice(Array data, Array xa, Array ya, Array za, List<Number> xySlice,
                                                          InterpolationMethod method, LegendScheme ls, boolean isSmooth) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        int dim1, dim2;
        double x, y, z;

        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];
        double[] zz = (double[])ArrayUtil.copyToNDJavaArray_Double(za);
        double missingValue = -9999.0;

        //XY slices
        Array[] rxy = InterpUtil.sliceXY(xa, ya, za, data, xySlice, method);
        Array r = rxy[0];
        if (r != null) {
            Array xs = rxy[1];
            double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xs);
            int[] rShape = r.getShape();
            dim1 = rShape[0];
            dim2 = rShape[1];
            double x1 = xySlice.get(0).doubleValue();
            double y1 = xySlice.get(1).doubleValue();
            double x2 = xySlice.get(2).doubleValue();
            double y2 = xySlice.get(3).doubleValue();

            double minData = ArrayMath.getMinimum(r);
            double maxData = ArrayMath.getMaximum(r);
            double[][] grid = (double[][]) ArrayUtil.copyToNDJavaArray_Double(r, missingValue);
            int[][] S1 = new int[dim1][dim2];
            Object[] cbs = ContourDraw.tracingContourLines(grid,
                    cValues, xx, zz, missingValue, S1);
            List<PolyLine> contourLines = (List<PolyLine>) cbs[0];

            if (!contourLines.isEmpty()) {
                List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

                if (isSmooth) {
                    contourLines = Contour.smoothLines(contourLines);
                }
                List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(grid, contourLines, borders, cValues);

                PolygonGraphicCollection graphics = new PolygonGraphicCollection();
                PolygonBreak cb;
                Coordinate pz;
                for (wcontour.global.Polygon polygon : contourPolygons) {
                    Polygon shape = new Polygon();
                    List<Coordinate> points = new ArrayList<>();
                    for (wcontour.global.PointD p : polygon.OutLine.PointList) {
                        x = p.X;
                        y = p.Y;
                        pz = new Coordinate();
                        pz.x = x;
                        pz.y = y1 + (y2 - y1) * (x - x1) / (x2 - x1);
                        pz.z = y;
                        points.add(pz);
                    }
                    if (!GeoComputation.isClockwise(points)) {
                        Collections.reverse(points);
                    }
                    shape.setCoordinates(points);
                    shape.lowValue = polygon.LowValue;
                    shape.highValue = polygon.HighValue;
                    //shape.setExtent(GeometryUtil.getPointsExtent(points));
                    if (polygon.HasHoles()) {
                        for (PolyLine holeLine : polygon.HoleLines) {
                            points = new ArrayList<>();
                            for (wcontour.global.PointD p : holeLine.PointList) {
                                x = p.X;
                                y = p.Y;
                                pz = new Coordinate();
                                pz.x = x;
                                pz.y = y1 + (y2 - y1) * (x - x1) / (x2 - x1);
                                pz.z = y;
                                points.add(pz);
                            }
                            shape.addHole(points);
                        }
                    }
                    int valueIdx = Arrays.binarySearch(cValues, polygon.LowValue);
                    if (valueIdx < 0) {
                        valueIdx = -valueIdx;
                    }
                    //int valueIdx = findIndex(cValues, v);
                    if (valueIdx == cValues.length - 1) {
                        shape.highValue = maxData;
                    } else {
                        shape.highValue = cValues[valueIdx + 1];
                    }
                    if (!polygon.IsHighCenter && polygon.HighValue == polygon.LowValue) {
                        shape.highValue = polygon.LowValue;
                        if (valueIdx == 0) {
                            shape.lowValue = minData;
                        } else {
                            shape.lowValue = cValues[valueIdx - 1];
                        }
                    }
                    cb = (PolygonBreak) ls.findLegendBreak(shape.lowValue);
                    graphics.add(new PolygonGraphic(shape, cb));
                }
                graphics.setLegendScheme(ls);
                return graphics;
            }
        }

        return null;
    }

    /**
     * Create contour polygons
     *
     * @param gridData Grid data
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour polygons
     */
    public static GraphicCollection createContourPolygons(GridData gridData, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData;
        double maxData;
        double[] maxmin = new double[2];
        gridData.getMaxMinValue(maxmin);
        maxData = maxmin[0];
        minData = maxmin[1];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] xArray = gridData.getXArray();
        double[] yArray = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(xArray);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(yArray);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, xArray, yArray, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(gridData.getData(), contourLines, borders, cValues);

        double v;
        ColorBreak cbb = ls.findLegendBreak(0);
        GraphicCollection graphics = new GraphicCollection();
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                aPoint = new Coordinate();
                aPoint.x = pointList.X;
                aPoint.y = pointList.Y;
                pList.add(aPoint);
            }
            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            MultiPolygon aPolygonShape = new MultiPolygon();
            aPolygonShape.setCoordinates(pList);
            aPolygonShape.setExtent(GeometryUtil.getPointsExtent(pList));
            aPolygonShape.lowValue = v;
            if (poly.HasHoles()) {
                for (PolyLine holeLine : poly.HoleLines) {
                    pList = new ArrayList<>();
                    for (wcontour.global.PointD pointList : holeLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        pList.add(aPoint);
                    }
                    aPolygonShape.addHole(pList, 0);
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }
            //int valueIdx = findIndex(cValues, v);            
            if (valueIdx == cValues.length - 1) {
                aPolygonShape.highValue = maxData;
            } else {
                aPolygonShape.highValue = cValues[valueIdx + 1];
            }
//            if (!aPolygon.IsBorder) {
//                if (!aPolygon.IsHighCenter) {
//                    aPolygonShape.highValue = aValue;
//                    if (valueIdx == 0) {
//                        aPolygonShape.lowValue = minData;
//                    } else {
//                        aPolygonShape.lowValue = cValues[valueIdx - 1];
//                    }
//                }
//            }
            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                aPolygonShape.highValue = v;
                if (valueIdx == 0) {
                    aPolygonShape.lowValue = minData;
                } else {
                    aPolygonShape.lowValue = cValues[valueIdx - 1];
                }
            }

            v = aPolygonShape.lowValue;
            switch (ls.getLegendType()) {
                case UNIQUE_VALUE:
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
                case GRADUATED_COLOR:
                    int blNum = 0;
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        blNum += 1;
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))
                                || (v > Double.parseDouble(cb.getStartValue().toString())
                                && v < Double.parseDouble(cb.getEndValue().toString()))
                                || (blNum == ls.getBreakNum() && v == Double.parseDouble(cb.getEndValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
            }
            graphics.add(new Graphic(aPolygonShape, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour polygons
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour polygons
     */
    public static GraphicCollection createContourPolygons_bak(Array xa, Array ya, Array va, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData = ArrayMath.min(va).doubleValue();
        double maxData = ArrayMath.max(va).doubleValue();

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            va = va.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(data, contourLines, borders, cValues);

        double v;
        ColorBreak cbb = ls.findLegendBreak(0);
        GraphicCollection graphics = new GraphicCollection();
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                aPoint = new Coordinate();
                aPoint.x = pointList.X;
                aPoint.y = pointList.Y;
                pList.add(aPoint);
            }
            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            MultiPolygon aPolygonShape = new MultiPolygon();
            aPolygonShape.setCoordinates(pList);
            aPolygonShape.setExtent(GeometryUtil.getPointsExtent(pList));
            aPolygonShape.lowValue = v;
            if (poly.HasHoles()) {
                for (PolyLine holeLine : poly.HoleLines) {
                    pList = new ArrayList<>();
                    for (wcontour.global.PointD pointList : holeLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        pList.add(aPoint);
                    }
                    aPolygonShape.addHole(pList, 0);
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }

            if (valueIdx == cValues.length - 1) {
                aPolygonShape.highValue = maxData;
            } else {
                aPolygonShape.highValue = cValues[valueIdx + 1];
            }

            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                aPolygonShape.highValue = v;
                if (valueIdx == 0) {
                    aPolygonShape.lowValue = minData;
                } else {
                    aPolygonShape.lowValue = cValues[valueIdx - 1];
                }
            }

            v = aPolygonShape.lowValue;
            switch (ls.getLegendType()) {
                case UNIQUE_VALUE:
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
                case GRADUATED_COLOR:
                    int blNum = 0;
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        blNum += 1;
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))
                                || (v > Double.parseDouble(cb.getStartValue().toString())
                                && v < Double.parseDouble(cb.getEndValue().toString()))
                                || (blNum == ls.getBreakNum() && v == Double.parseDouble(cb.getEndValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
            }
            graphics.add(new Graphic(aPolygonShape, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create contour polygons
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour polygons
     */
    public static GraphicCollection createContourPolygons(Array xa, Array ya, Array va, LegendScheme ls, boolean isSmooth) {
        double minData = ArrayMath.min(va).doubleValue();
        double maxData = ArrayMath.max(va).doubleValue();

        ls = ls.convertTo(GeometryType.POLYGON);
        double[] cValues = ls.getValues(minData, maxData);
        int nv = cValues.length;

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            va = va.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(data, contourLines, borders, cValues);

        double v, min, max;
        ColorBreak cbb = ls.getLegendBreak(0);
        ExtendType extendType = ls.getExtendType();
        GraphicCollection graphics = new GraphicCollection();
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                if (valueIdx == -1) {
                    valueIdx = 0;
                } else {
                    valueIdx = -valueIdx;
                }
            }
            if (valueIdx == nv - 1) {
                if (poly.IsHighCenter) {
                    if (maxData > ls.getMaxValue()) {
                        switch (extendType) {
                            case NEITHER:
                            case MIN:
                                continue;
                        }
                    }
                    min = v;
                    max = maxData;
                } else {
                    if (poly.HighValue > ls.getMaxValue()) {
                        switch (extendType) {
                            case NEITHER:
                            case MIN:
                                continue;
                        }
                    }
                    max = v;
                    if (cValues.length > 1) {
                        min = cValues[valueIdx - 1];
                    } else {
                        min = ls.getMinValue();
                    }
                }
            } else if (valueIdx == 0){
                if (poly.IsHighCenter) {
                    if (v < ls.getMinValue()) {
                        switch (extendType) {
                            case NEITHER:
                            case MAX:
                                continue;
                        }
                    }
                    min = v;
                    if (cValues.length > 1) {
                        max = cValues[valueIdx + 1];
                    } else {
                        max = ls.getMaxValue();
                    }
                } else {
                    if (minData < ls.getMinValue()) {
                        switch (extendType) {
                            case NEITHER:
                            case MAX:
                                continue;
                        }
                    }
                    max = poly.HighValue;
                    min = minData;
                }
            } else {
                if (poly.LowValue == poly.HighValue) {
                    if (poly.IsHighCenter) {
                        min = v;
                        max = cValues[valueIdx + 1];
                    } else {
                        max = v;
                        min = cValues[valueIdx - 1];
                    }
                } else {
                    min = v;
                    max = poly.HighValue;
                }
            }

            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                aPoint = new Coordinate();
                aPoint.x = pointList.X;
                aPoint.y = pointList.Y;
                pList.add(aPoint);
            }
            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            MultiPolygon aPolygonShape = new MultiPolygon();
            aPolygonShape.setCoordinates(pList);
            aPolygonShape.setExtent(GeometryUtil.getPointsExtent(pList));
            aPolygonShape.lowValue = min;
            aPolygonShape.highValue = max;
            if (poly.HasHoles()) {
                for (PolyLine holeLine : poly.HoleLines) {
                    pList = new ArrayList<>();
                    for (wcontour.global.PointD pointList : holeLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        pList.add(aPoint);
                    }
                    aPolygonShape.addHole(pList, 0);
                }
            }

            v = aPolygonShape.lowValue;
            cbb = ls.getLegendBreak(0);
            switch (ls.getLegendType()) {
                case UNIQUE_VALUE:
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        if (MIMath.doubleEquals(v, Double.parseDouble(cb.getStartValue().toString()))) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
                case GRADUATED_COLOR:
                    int blNum = 0;
                    for (int j = 0; j < ls.getBreakNum(); j++) {
                        ColorBreak cb = ls.getLegendBreaks().get(j);
                        blNum += 1;
                        if ((blNum == 1 && v <= cb.getStartDoubleValue())
                                || (v >= cb.getStartDoubleValue()
                                && v < cb.getEndDoubleValue())
                                || (blNum == ls.getBreakNum() && v >= cb.getEndDoubleValue())) {
                            cbb = cb;
                            break;
                        }
                    }
                    break;
            }
            graphics.add(new Graphic(aPolygonShape, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3D contour polygons
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param offset Offset of z direction axis
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour polygons
     */
    public static PolygonGraphicCollection createContourPolygons(Array xa, Array ya, Array va, double offset,
                                                          String zdir, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData = ArrayMath.min(va).doubleValue();
        double maxData = ArrayMath.max(va).doubleValue();

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] x = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] y = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            va = va.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, x, y, missingValue, S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(data, contourLines, borders, cValues);

        double v;
        PolygonBreak cbb;
        PolygonGraphicCollection graphics = new PolygonGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.y = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.x = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.y = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }

            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            Polygon polygon = new Polygon();
            polygon.setCoordinates(pList);
            polygon.lowValue = v;
            if (poly.HasHoles()) {
                switch (zdir) {
                    case "x":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.y = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.x = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                    case "y":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.y = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                    case "z":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.y = pointList.Y;
                                aPoint.z = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }
            //int valueIdx = findIndex(cValues, v);
            if (valueIdx == cValues.length - 1) {
                polygon.highValue = maxData;
            } else {
                polygon.highValue = cValues[valueIdx + 1];
            }
            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                polygon.highValue = v;
                if (valueIdx == 0) {
                    polygon.lowValue = minData;
                } else {
                    polygon.lowValue = cValues[valueIdx - 1];
                }
            }

            v = polygon.lowValue;
            //With extend min/max only the requested out-of-range side is drawn
            if (cValues.length > 0) {
                ExtendType et = ls.getExtendType();
                boolean extendMin = et == ExtendType.MIN || et == ExtendType.BOTH;
                boolean extendMax = et == ExtendType.MAX || et == ExtendType.BOTH;
                if (!extendMin && polygon.highValue <= cValues[0]) {
                    continue;
                }
                if (!extendMax && polygon.lowValue >= cValues[cValues.length - 1]) {
                    continue;
                }
            }
            cbb = getPolygonBreak(ls, v);
            graphics.add(new PolygonGraphic(polygon, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3D contour polygons
     *
     * @param xa X coordinate array - one dimension
     * @param ya Y coordinate array - one dimension
     * @param va Data array - two dimension
     * @param offset Offset of z axis
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @return Contour polygons
     */
    public static PolygonGraphicCollection createContourPolygons(Array xa, Array ya, Array va, double offset,
                                                          String zdir, LegendScheme ls, boolean isSmooth, List<Number> sePoint) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData = ArrayMath.min(va).doubleValue();
        double maxData = ArrayMath.max(va).doubleValue();

        int[] shape = va.getShape();
        int[][] S1 = new int[shape[0]][shape[1]];
        double[] xx = (double[])ArrayUtil.copyToNDJavaArray_Double(xa);
        double[] yy = (double[])ArrayUtil.copyToNDJavaArray_Double(ya);
        if (xx[1] - xx[0] < 0) {
            ArrayUtils.reverse(xx);
            va = va.flip(1);
        }
        if (yy[1] - yy[0] < 0) {
            ArrayUtils.reverse(yy);
            va = va.flip(0);
        }
        double missingValue = -9999.0;
        double[][] data = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va, missingValue);
        Object[] cbs = ContourDraw.tracingContourLines(data,
                cValues, xx, yy, missingValue, S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(data, contourLines, borders, cValues);

        double v;
        PolygonBreak cbb;
        PolygonGraphicCollection graphics = new PolygonGraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        graphics.setSEPoint(sePoint);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        double x, y, xs, xe, ys, ye;
        xs = sePoint.get(0).doubleValue();
        ys = sePoint.get(1).doubleValue();
        xe = sePoint.get(2).doubleValue();
        ye = sePoint.get(3).doubleValue();
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.y = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.x = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.y = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "xy":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        x = pointList.X;
                        y = pointList.Y;
                        aPoint = new Coordinate();
                        aPoint.x = x;
                        aPoint.y = ys + (ye - ys) * (x - xs) / (xe - xs);
                        aPoint.z = y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }

            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            Polygon polygon = new Polygon();
            polygon.setCoordinates(pList);
            polygon.setExtent(GeometryUtil.getPointsExtent(pList));
            polygon.lowValue = v;
            if (poly.HasHoles()) {
                switch (zdir) {
                    case "x":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.y = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.x = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                    case "y":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.y = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                    case "z":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.y = pointList.Y;
                                aPoint.z = offset;
                                pList.add(aPoint);
                            }
                            polygon.addHole(pList);
                        }
                        break;
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }
            //int valueIdx = findIndex(cValues, v);
            if (valueIdx == cValues.length - 1) {
                polygon.highValue = maxData;
            } else {
                polygon.highValue = cValues[valueIdx + 1];
            }
            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                polygon.highValue = v;
                if (valueIdx == 0) {
                    polygon.lowValue = minData;
                } else {
                    polygon.lowValue = cValues[valueIdx - 1];
                }
            }

            v = polygon.lowValue;
            //With extend min/max only the requested out-of-range side is drawn
            if (cValues.length > 0) {
                ExtendType et = ls.getExtendType();
                boolean extendMin = et == ExtendType.MIN || et == ExtendType.BOTH;
                boolean extendMax = et == ExtendType.MAX || et == ExtendType.BOTH;
                if (!extendMin && polygon.highValue <= cValues[0]) {
                    continue;
                }
                if (!extendMax && polygon.lowValue >= cValues[cValues.length - 1]) {
                    continue;
                }
            }
            cbb = getPolygonBreak(ls, v);
            graphics.add(new PolygonGraphic(polygon, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3D contour polygons
     *
     * @param gridData Grid data
     * @param offset Offset of z axis
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @return Contour polygons
     */
    public static GraphicCollection createContourPolygons(GridData gridData, double offset,
            String zdir, LegendScheme ls, boolean isSmooth) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData;
        double maxData;
        double[] maxmin = new double[2];
        gridData.getMaxMinValue(maxmin);
        maxData = maxmin[0];
        minData = maxmin[1];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] xArray = gridData.getXArray();
        double[] yArray = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(xArray);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(yArray);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, xArray, yArray, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(gridData.getData(), contourLines, borders, cValues);

        double v;
        ColorBreak cbb;
        GraphicCollection graphics = new GraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.y = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.x = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.y = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }

            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            MultiPolygon aPolygonShape = new MultiPolygon();
            aPolygonShape.setCoordinates(pList);
            aPolygonShape.setExtent(GeometryUtil.getPointsExtent(pList));
            aPolygonShape.lowValue = v;
            if (poly.HasHoles()) {
                switch (zdir) {
                    case "x":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.y = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.x = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                    case "y":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.y = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                    case "z":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.y = pointList.Y;
                                aPoint.z = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }
            //int valueIdx = findIndex(cValues, v);           
            if (valueIdx == cValues.length - 1) {
                aPolygonShape.highValue = maxData;
            } else {
                aPolygonShape.highValue = cValues[valueIdx + 1];
            }
            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                aPolygonShape.highValue = v;
                if (valueIdx == 0) {
                    aPolygonShape.lowValue = minData;
                } else {
                    aPolygonShape.lowValue = cValues[valueIdx - 1];
                }
            }

            v = aPolygonShape.lowValue;
            cbb = ls.findLegendBreak(v);
            graphics.add(new Graphic(aPolygonShape, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3D contour polygons
     *
     * @param gridData Grid data
     * @param offset Offset of z axis
     * @param zdir Z direction - x, y or z
     * @param ls Legend scheme
     * @param isSmooth Is smooth or not
     * @param sePoint Start and end points [xstart, ystart, xend, yend]
     * @return Contour polygons
     */
    public static GraphicCollection createContourPolygons(GridData gridData, double offset,
            String zdir, LegendScheme ls, boolean isSmooth, List<Number> sePoint) {
        ls = ls.convertTo(GeometryType.POLYGON);
        Object[] ccs = LegendManage.getContoursAndColors(ls);
        double[] cValues = (double[]) ccs[0];

        double minData;
        double maxData;
        double[] maxmin = new double[2];
        gridData.getMaxMinValue(maxmin);
        maxData = maxmin[0];
        minData = maxmin[1];

        int[][] S1 = new int[gridData.getYNum()][gridData.getXNum()];
        double[] xArray = gridData.getXArray();
        double[] yArray = gridData.getYArray();
        if (gridData.getXDelta() < 0) {
            ArrayUtils.reverse(xArray);
            gridData.xReverse();
        }
        if (gridData.getYDelta() < 0) {
            ArrayUtils.reverse(yArray);
            gridData.yReverse();
        }
        Object[] cbs = ContourDraw.tracingContourLines(gridData.getData(),
                cValues, xArray, yArray, gridData.getDoubleMissingValue(), S1);
        List<PolyLine> contourLines = (List<PolyLine>) cbs[0];
        List<wcontour.global.Border> borders = (List<wcontour.global.Border>) cbs[1];

        if (isSmooth) {
            contourLines = Contour.smoothLines(contourLines);
        }
        List<wcontour.global.Polygon> contourPolygons = ContourDraw.tracingPolygons(gridData.getData(), contourLines, borders, cValues);

        double v;
        ColorBreak cbb;
        GraphicCollection graphics = new GraphicCollection();
        graphics.setFixZ(true);
        graphics.setZValue(offset);
        graphics.setSEPoint(sePoint);
        zdir = zdir.toLowerCase();
        graphics.setZDir(zdir);
        double x, y, xs, xe, ys, ye;
        xs = sePoint.get(0).doubleValue();
        ys = sePoint.get(1).doubleValue();
        xe = sePoint.get(2).doubleValue();
        ye = sePoint.get(3).doubleValue();
        for (int i = 0; i < contourPolygons.size(); i++) {
            wcontour.global.Polygon poly = contourPolygons.get(i);
            v = poly.LowValue;
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.y = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.x = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "y":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.z = pointList.Y;
                        aPoint.y = offset;
                        pList.add(aPoint);
                    }
                    break;
                case "xy":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        x = pointList.X;
                        y = pointList.Y;
                        aPoint = new Coordinate();
                        aPoint.x = x;
                        aPoint.y = ys + (ye - ys) * (x - xs) / (xe - xs);
                        aPoint.z = y;
                        pList.add(aPoint);
                    }
                    break;
                case "z":
                    for (wcontour.global.PointD pointList : poly.OutLine.PointList) {
                        aPoint = new Coordinate();
                        aPoint.x = pointList.X;
                        aPoint.y = pointList.Y;
                        aPoint.z = offset;
                        pList.add(aPoint);
                    }
                    break;
            }

            if (!GeoComputation.isClockwise(pList)) {
                Collections.reverse(pList);
            }
            MultiPolygon aPolygonShape = new MultiPolygon();
            aPolygonShape.setCoordinates(pList);
            aPolygonShape.setExtent(GeometryUtil.getPointsExtent(pList));
            aPolygonShape.lowValue = v;
            if (poly.HasHoles()) {
                switch (zdir) {
                    case "x":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.y = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.x = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                    case "y":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.z = pointList.Y;
                                aPoint.y = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                    case "z":
                        for (PolyLine holeLine : poly.HoleLines) {
                            pList = new ArrayList<>();
                            for (wcontour.global.PointD pointList : holeLine.PointList) {
                                aPoint = new Coordinate();
                                aPoint.x = pointList.X;
                                aPoint.y = pointList.Y;
                                aPoint.z = offset;
                                pList.add(aPoint);
                            }
                            aPolygonShape.addHole(pList, 0);
                        }
                        break;
                }
            }
            int valueIdx = Arrays.binarySearch(cValues, v);
            if (valueIdx < 0) {
                valueIdx = -valueIdx;
            }
            //int valueIdx = findIndex(cValues, v);           
            if (valueIdx == cValues.length - 1) {
                aPolygonShape.highValue = maxData;
            } else {
                aPolygonShape.highValue = cValues[valueIdx + 1];
            }
            if (!poly.IsHighCenter && poly.HighValue == poly.LowValue) {
                aPolygonShape.highValue = v;
                if (valueIdx == 0) {
                    aPolygonShape.lowValue = minData;
                } else {
                    aPolygonShape.lowValue = cValues[valueIdx - 1];
                }
            }

            v = aPolygonShape.lowValue;
            cbb = ls.findLegendBreak(v);
            graphics.add(new Graphic(aPolygonShape, cbb));
        }
        graphics.setSingleLegend(false);
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create pseudo color polygons
     *
     * @param x_s scatter X array - 2D
     * @param y_s scatter Y array - 2D
     * @param a scatter value array - 2D
     * @param ls Legend scheme
     * @return Mesh polygon layer
     */
    public static GraphicCollection createPColorPolygons(Array x_s, Array y_s, Array a, LegendScheme ls) {
        GraphicCollection gc = new GraphicCollection();

        int[] shape = x_s.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        double x1, x2, x3, x4, v;
        PolygonBreak pb;
        x_s = x_s.copyIfView();
        y_s = y_s.copyIfView();
        a = a.copyIfView();
        for (int i = 0; i < rowNum - 1; i++) {
            for (int j = 0; j < colNum - 1; j++) {
                v = a.getDouble(i * colNum + j);
                if (Double.isNaN(v)) {
                    continue;
                }
                pb = (PolygonBreak) ls.findLegendBreak(v);
                if (pb == null) {
                    continue;
                }
                x1 = x_s.getDouble(i * colNum + j);
                x2 = x_s.getDouble(i * colNum + j + 1);
                x3 = x_s.getDouble((i + 1) * colNum + j);
                x4 = x_s.getDouble((i + 1) * colNum + j + 1);
                MultiPolygon ps = new MultiPolygon();
                List<Coordinate> points = new ArrayList<>();
                points.add(new Coordinate(x1, y_s.getDouble(i * colNum + j)));
                points.add(new Coordinate(x3, y_s.getDouble((i + 1) * colNum + j)));
                points.add(new Coordinate(x4, y_s.getDouble((i + 1) * colNum + j + 1)));
                points.add(new Coordinate(x2, y_s.getDouble(i * colNum + j + 1)));
                points.add((Coordinate) points.get(0).clone());
                ps.setCoordinates(points);
                Graphic graphic = new Graphic(ps, pb);
                gc.add(graphic);
            }
        }

        gc.setSingleLegend(false);
        gc.setLegendScheme(ls);

        return gc;
    }

    /**
     * Create grid polygons
     *
     * @param x_s X array - 1D
     * @param y_s Y array - 1D
     * @param a scatter value array - 2D
     * @param ls Legend scheme
     * @return Grid polygons
     */
    public static GraphicCollection createGridPolygons(Array x_s, Array y_s, Array a, LegendScheme ls) {
        GraphicCollection gc = new GraphicCollection();

        if (!x_s.getIndexPrivate().isFastIterator())
            x_s = x_s.copy();
        if (!y_s.getIndexPrivate().isFastIterator())
            y_s = y_s.copy();
        if (!a.getIndexPrivate().isFastIterator())
            a = a.copy();

        int colNum = (int) x_s.getSize();
        int rowNum = (int) y_s.getSize();
        double x, x1 = 0, x2, y, y1 = 0, y2, xd, yd, v;
        PolygonBreak pb;
        for (int i = 0; i < rowNum; i++) {
            if (i == 0) {
                y1 = y_s.getDouble(i);
            }
            y = y_s.getDouble(i);
            if (i < rowNum - 1) {
                y2 = y_s.getDouble(i + 1);
                yd = y2 - y;
            } else {
                y2 = y_s.getDouble(i - 1);
                yd = y - y2;
            }
            if (i == 0) {
                y1 = y1 - yd * 0.5;
            }
            y2 = y + yd * 0.5;
            for (int j = 0; j < colNum; j++) {
                if (j == 0) {
                    x1 = x_s.getDouble(j);
                }
                x = x_s.getDouble(j);
                if (j < colNum - 1) {
                    x2 = x_s.getDouble(j + 1);
                    xd = x2 - x;
                } else {
                    x2 = x_s.getDouble(j - 1);
                    xd = x - x2;
                }
                if (j == 0) {
                    x1 = x1 - xd * 0.5;
                }
                x2 = x + xd * 0.5;
                MultiPolygon ps = new MultiPolygon();
                List<Coordinate> points = new ArrayList<>();
                points.add(new Coordinate(x1, y1));
                points.add(new Coordinate(x1, y2));
                points.add(new Coordinate(x2, y2));
                points.add(new Coordinate(x2, y1));
                points.add((Coordinate) points.get(0).clone());
                ps.setCoordinates(points);
                v = a.getDouble(i * colNum + j);
                pb = (PolygonBreak) ls.findLegendBreak(v);
                Graphic graphic = new Graphic(ps, pb);
                gc.add(graphic);
                x1 = x2;
            }
            y1 = y2;
        }

        gc.setSingleLegend(false);
        gc.setLegendScheme(ls);

        return gc;
    }

    /**
     * A contiguous part of a fill-between region where one curve is entirely
     * above (or below) the other one. Splitting the region at the curve
     * intersection points keeps every generated polygon simple, which is
     * required by the polygon fill tessellators (EarCut).
     */
    private static class FillBetweenSegment {
        int start;
        int end;
        boolean crossStart = false;
        boolean crossEnd = false;
        double startC;
        double startV;
        double endC;
        double endV;
    }

    /**
     * Split a fill-between region into simple polygon parts. The region is
     * split where the two curves cross each other (v1 - v2 changes sign), so
     * that the polygon built from the two curves does not intersect itself.
     *
     * @param cdata Coordinate data array (x or y)
     * @param v1data Value data array of the first curve
     * @param v2data Value data array of the second curve
     * @return Segment list
     */
    private static List<FillBetweenSegment> splitFillBetween(Array cdata, Array v1data, Array v2data) {
        int len = (int) cdata.getSize();
        List<FillBetweenSegment> segments = new ArrayList<>();
        if (len < 2) {
            return segments;
        }

        //Sign of (v1 - v2) at every point, zero values inherit the previous sign
        int[] signs = new int[len];
        int firstSign = 0;
        for (int i = 0; i < len; i++) {
            double d = v1data.getDouble(i) - v2data.getDouble(i);
            if (d > 0) {
                firstSign = 1;
                break;
            } else if (d < 0) {
                firstSign = -1;
                break;
            }
        }
        if (firstSign == 0) {
            firstSign = 1;
        }
        int sign = firstSign;
        for (int i = 0; i < len; i++) {
            double d = v1data.getDouble(i) - v2data.getDouble(i);
            if (d > 0) {
                sign = 1;
            } else if (d < 0) {
                sign = -1;
            }
            signs[i] = sign;
        }

        int i = 0;
        while (i < len) {
            FillBetweenSegment segment = new FillBetweenSegment();
            segment.start = i;
            int end = i;
            while (end + 1 < len && signs[end + 1] == signs[segment.start]) {
                end++;
            }
            segment.end = end;
            if (segment.start > 0) {
                segment.crossStart = true;
                double c0 = cdata.getDouble(segment.start - 1);
                double c1 = cdata.getDouble(segment.start);
                double p0 = v1data.getDouble(segment.start - 1);
                double p1 = v1data.getDouble(segment.start);
                double d0 = p0 - v2data.getDouble(segment.start - 1);
                double d1 = p1 - v2data.getDouble(segment.start);
                double t = d0 == d1 ? 0.5 : d0 / (d0 - d1);
                segment.startC = c0 + t * (c1 - c0);
                segment.startV = p0 + t * (p1 - p0);
            }
            if (segment.end < len - 1) {
                segment.crossEnd = true;
                double c0 = cdata.getDouble(segment.end);
                double c1 = cdata.getDouble(segment.end + 1);
                double p0 = v1data.getDouble(segment.end);
                double p1 = v1data.getDouble(segment.end + 1);
                double d0 = p0 - v2data.getDouble(segment.end);
                double d1 = p1 - v2data.getDouble(segment.end + 1);
                double t = d0 == d1 ? 0.5 : d0 / (d0 - d1);
                segment.endC = c0 + t * (c1 - c0);
                segment.endV = p0 + t * (p1 - p0);
            }
            segments.add(segment);
            i = end + 1;
        }

        return segments;
    }

    /**
     * Add fill-between graphics to a graphic collection. Every curve crossing
     * produces a separate simple polygon, so the filled region follows the
     * curves instead of a self-intersecting outline.
     *
     * @param gc Graphic collection
     * @param pb Polygon break
     * @param cdata Coordinate data array (x or y)
     * @param v1data Value data array of the first curve
     * @param v2data Value data array of the second curve
     * @param mode Coordinate mode: 2d, x, y, z or swap (x/y exchanged)
     * @param offset Offset value for 3D coordinates
     */
    private static void addFillBetweenGraphics(GraphicCollection gc, PolygonBreak pb,
            Array cdata, Array v1data, Array v2data, String mode, double offset) {
        for (FillBetweenSegment segment : splitFillBetween(cdata, v1data, v2data)) {
            List<Coordinate> points = new ArrayList<>();
            if (segment.crossStart) {
                addFillPoint(points, fillBetweenCoordinate(segment.startC, segment.startV, mode, offset));
            }
            for (int i = segment.start; i <= segment.end; i++) {
                addFillPoint(points, fillBetweenCoordinate(cdata.getDouble(i), v1data.getDouble(i), mode, offset));
            }
            if (segment.crossEnd) {
                addFillPoint(points, fillBetweenCoordinate(segment.endC, segment.endV, mode, offset));
            }
            for (int i = segment.end; i >= segment.start; i--) {
                addFillPoint(points, fillBetweenCoordinate(cdata.getDouble(i), v2data.getDouble(i), mode, offset));
            }
            if (points.size() >= 3) {
                MultiPolygon pgs = new MultiPolygon();
                pgs.setCoordinates(points);
                gc.add(new Graphic(pgs, pb));
            }
        }
    }

    private static Coordinate fillBetweenCoordinate(double c, double v, String mode, double offset) {
        switch (mode) {
            case "x":
                return new Coordinate(offset, c, v);
            case "y":
                return new Coordinate(c, offset, v);
            case "z":
                return new Coordinate(c, v, offset);
            case "swap":
                return new Coordinate(v, c);
            default:
                return new Coordinate(c, v);
        }
    }

    private static void addFillPoint(List<Coordinate> points, Coordinate point) {
        if (!points.isEmpty()) {
            Coordinate last = points.get(points.size() - 1);
            if (last.x == point.x && last.y == point.y && last.z == point.z) {
                return;
            }
        }
        points.add(point);
    }

    /**
     * Create fill between polygons
     *
     * @param xdata X data array
     * @param y1data Y1 data array
     * @param y2data Y2 data array
     * @param where Where data array
     * @param pb Polygon break
     * @return GraphicCollection
     */
    public static GraphicCollection createFillBetweenPolygons(Array xdata, Array y1data,
            Array y2data, Array where, PolygonBreak pb) {
        xdata = xdata.copyIfView();
        y1data = y1data.copyIfView();
        y2data = y2data.copyIfView();

        GraphicCollection gc = new GraphicCollection();
        int len = (int) xdata.getSize();
        if (len == 0) {
            return gc;
        }

        if (where == null) {
            if (ArrayMath.containsNaN(y1data) || ArrayMath.containsNaN(y2data)) {
                where = Array.factory(DataType.BOOLEAN, new int[]{len});
                double v1, v2;
                for (int i = 0; i < len; i++) {
                    v1 = y1data.getDouble(i);
                    v2 = y2data.getDouble(i);
                    if (Double.isNaN(v1) || Double.isNaN(v2)) {
                        where.setBoolean(i, false);
                    } else {
                        where.setBoolean(i, true);
                    }
                }
            }
        }
        if (where == null) {
            addFillBetweenGraphics(gc, pb, xdata, y1data, y2data, "2d", 0);
        } else {
            where = where.copyIfView();
            List<Coordinate> points1 = new ArrayList<>();
            List<Coordinate> points2 = new ArrayList<>();
            for (int i = 0; i < len; i++) {
                points1.add(new Coordinate(xdata.getDouble(i), y1data.getDouble(i)));
                points2.add(new Coordinate(xdata.getDouble(i), y2data.getDouble(i)));
            }
            MultiLineString polylineShape1 = new MultiLineString(points1);
            MultiLineString polylineShape2 = new MultiLineString(points2);
            Geometry intersection = polylineShape1.intersection(polylineShape2);
            Point[] pointShapes = new Point[0];
            if (intersection instanceof MultiPoint) {
                pointShapes = (Point[]) ((MultiPoint) intersection).getGeometries();
            }

            boolean ob = false;
            List<List<Integer>> idxs = new ArrayList<>();
            List<Integer> idx = new ArrayList<>();
            for (int j = 0; j < len; j++) {
                if (where.getInt(j) == 1) {
                    idx.add(j);
                } else if (ob) {
                    idxs.add(idx);
                    idx = new ArrayList<>();
                }
                ob = where.getInt(j) == 1;
            }
            if (!idx.isEmpty()) {
                idxs.add(idx);
            }
            for (List<Integer> index : idxs) {
                int nn = index.size();
                if (nn >= 2) {
                    MultiPolygon pgs = new MultiPolygon();
                    points1 = new ArrayList<>();
                    points2 = new ArrayList<>();
                    int ii;
                    for (int j = 0; j < nn; j++) {
                        ii = index.get(j);
                        points1.add(new Coordinate(xdata.getDouble(ii), y1data.getDouble(ii)));
                    }
                    for (int j = 0; j < nn; j++) {
                        ii = index.get(nn - j - 1);
                        points2.add(new Coordinate(xdata.getDouble(ii), y2data.getDouble(ii)));
                    }

                    Extent sExtent = null;
                    if (index.get(0) > 0) {
                        sExtent = new Extent(xdata.getDouble(index.get(0) - 1), xdata.getDouble(index.get(0)),
                                y1data.getDouble(index.get(0) - 1), y1data.getDouble(index.get(0)));
                    }
                    Extent eExtent = null;
                    if (index.get(nn - 1) < len - 1) {
                        eExtent = new Extent(xdata.getDouble(index.get(nn - 1)), xdata.getDouble(index.get(nn - 1) + 1),
                                y1data.getDouble(index.get(nn - 1)), y1data.getDouble(index.get(nn - 1) + 1));
                    }
                    List<Coordinate> points = new ArrayList<>();
                    if (pointShapes.length > 0) {
                        for (Point pointShape : pointShapes) {
                            if (sExtent != null && sExtent.contains(pointShape.getCoordinate())) {
                                points.add(pointShape.getCoordinate());
                                break;
                            }
                        }
                    }
                    points.addAll(points1);
                    if (pointShapes.length > 0) {
                        for (Point pointShape : pointShapes) {
                            if (eExtent != null && eExtent.contains(pointShape.getCoordinate())) {
                                points.add(pointShape.getCoordinate());
                                break;
                            }
                        }
                    }
                    points.addAll(points2);
                    pgs.setCoordinates(points);
                    Graphic graphic = new Graphic(pgs, pb);
                    gc.add(graphic);
                }
            }
        }

        return gc;
    }

    /**
     * Create fill between polygons - X direction
     *
     * @param ydata Y data array
     * @param x1data X1 data array
     * @param x2data X2 data array
     * @param where Where data array
     * @param pb Polygon break
     * @return GraphicCollection
     */
    public static GraphicCollection createFillBetweenPolygonsX(Array ydata, Array x1data,
            Array x2data, Array where, PolygonBreak pb) {
        ydata = ydata.copyIfView();
        x1data = x1data.copyIfView();
        x2data = x2data.copyIfView();
        GraphicCollection gc = new GraphicCollection();
        int len = (int) ydata.getSize();
        if (len == 0) {
            return gc;
        }

        if (where == null) {
            if (ArrayMath.containsNaN(x1data) || ArrayMath.containsNaN(x2data)) {
                where = Array.factory(DataType.BOOLEAN, new int[]{len});
                double v1, v2;
                for (int i = 0; i < len; i++) {
                    v1 = x1data.getDouble(i);
                    v2 = x2data.getDouble(i);
                    if (Double.isNaN(v1) || Double.isNaN(v2)) {
                        where.setBoolean(i, false);
                    } else {
                        where.setBoolean(i, true);
                    }
                }
            }
        }
        if (where == null) {
            addFillBetweenGraphics(gc, pb, ydata, x1data, x2data, "swap", 0);
        } else {
            where = where.copyIfView();
            List<Coordinate> points1 = new ArrayList<>();
            List<Coordinate> points2 = new ArrayList<>();
            for (int i = 0; i < len; i++) {
                points1.add(new Coordinate(x1data.getDouble(i), ydata.getDouble(i)));
                points2.add(new Coordinate(x2data.getDouble(i), ydata.getDouble(i)));
            }
            MultiLineString polylineShape1 = new MultiLineString(points1);
            MultiLineString polylineShape2 = new MultiLineString(points2);
            Geometry intersection = polylineShape1.intersection(polylineShape2);
            Point[] pointShapes = new Point[0];
            if (intersection instanceof MultiPoint) {
                pointShapes = (Point[]) ((MultiPoint) intersection).getGeometries();
            }

            boolean ob = false;
            List<List<Integer>> idxs = new ArrayList<>();
            List<Integer> idx = new ArrayList<>();
            for (int j = 0; j < len; j++) {
                if (where.getInt(j) == 1) {
                    idx.add(j);
                } else if (ob) {
                    idxs.add(idx);
                    idx = new ArrayList<>();
                }
                ob = where.getInt(j) == 1;
            }
            if (!idx.isEmpty()) {
                idxs.add(idx);
            }
            for (List<Integer> index : idxs) {
                int nn = index.size();
                if (nn >= 2) {
                    MultiPolygon pgs = new MultiPolygon();
                    points1 = new ArrayList<>();
                    points2 = new ArrayList<>();
                    int ii;
                    for (int j = 0; j < nn; j++) {
                        ii = index.get(j);
                        points1.add(new Coordinate(x1data.getDouble(ii), ydata.getDouble(ii)));
                    }
                    for (int j = 0; j < nn; j++) {
                        ii = index.get(nn - j - 1);
                        points2.add(new Coordinate(x2data.getDouble(ii), ydata.getDouble(ii)));
                    }

                    Extent sExtent = null;
                    if (index.get(0) > 0) {
                        sExtent = new Extent(x1data.getDouble(index.get(0) - 1), x1data.getDouble(index.get(0)),
                                ydata.getDouble(index.get(0) - 1), ydata.getDouble(index.get(0)));
                    }
                    Extent eExtent = null;
                    if (index.get(nn - 1) < len - 1) {
                        eExtent = new Extent(x2data.getDouble(index.get(nn - 1)), x2data.getDouble(index.get(nn - 1) + 1),
                                ydata.getDouble(index.get(nn - 1)), ydata.getDouble(index.get(nn - 1) + 1));
                    }
                    List<Coordinate> points = new ArrayList<>();
                    if (pointShapes.length > 0) {
                        for (Point pointShape : pointShapes) {
                            if (sExtent != null && sExtent.contains(pointShape.getCoordinate())) {
                                points.add(pointShape.getCoordinate());
                                break;
                            }
                        }
                    }
                    points.addAll(points1);
                    if (pointShapes.length > 0) {
                        for (Point pointShape : pointShapes) {
                            if (eExtent != null && eExtent.contains(pointShape.getCoordinate())) {
                                points.add(pointShape.getCoordinate());
                                break;
                            }
                        }
                    }
                    points.addAll(points2);
                    pgs.setCoordinates(points);
                    Graphic graphic = new Graphic(pgs, pb);
                    gc.add(graphic);
                }
            }
        }

        return gc;
    }

    /**
     * Create fill between polygons
     *
     * @param xdata X data array
     * @param y1data Y1 data array
     * @param y2data Y2 data array
     * @param where Where data array
     * @param pb Polygon break
     * @param offset Offset
     * @param zdir Zdir
     * @return GraphicCollection
     */
    public static GraphicCollection createFillBetweenPolygons(Array xdata, Array y1data,
            Array y2data, Array where, PolygonBreak pb, double offset, String zdir) {
        GraphicCollection gc = new GraphicCollection();
        gc.setFixZ(true);
        gc.setZValue(offset);
        gc.setZDir(zdir);
        int len = (int) xdata.getSize();
        if (!xdata.getIndexPrivate().isFastIterator())
            xdata = xdata.copy();
        if (!y1data.getIndexPrivate().isFastIterator())
            y1data = y1data.copy();
        if (!y2data.getIndexPrivate().isFastIterator())
            y2data = y2data.copy();
        if (where == null) {
            if (ArrayMath.containsNaN(y1data) || ArrayMath.containsNaN(y2data)) {
                where = Array.factory(DataType.BOOLEAN, new int[]{len});
                double v1, v2;
                for (int i = 0; i < len; i++) {
                    v1 = y1data.getDouble(i);
                    v2 = y2data.getDouble(i);
                    if (Double.isNaN(v1) || Double.isNaN(v2)) {
                        where.setBoolean(i, false);
                    } else {
                        where.setBoolean(i, true);
                    }
                }
            }
        }
        if (where == null) {
            addFillBetweenGraphics(gc, pb, xdata, y1data, y2data, zdir, offset);
        } else {
            if (!where.getIndexPrivate().isFastIterator())
                where = where.copy();
            boolean ob = false;
            List<List<Integer>> idxs = new ArrayList<>();
            List<Integer> idx = new ArrayList<>();
            for (int j = 0; j < len; j++) {
                if (where.getInt(j) == 1) {
                    idx.add(j);
                } else if (ob) {
                    idxs.add(idx);
                    idx = new ArrayList<>();
                }
                ob = where.getInt(j) == 1;
            }
            if (!idx.isEmpty()) {
                idxs.add(idx);
            }
            for (List<Integer> index : idxs) {
                int nn = index.size();
                if (nn >= 2) {
                    MultiPolygon pgs = new MultiPolygon();
                    List<Coordinate> points = new ArrayList<>();
                    int ii;
                    switch (zdir) {
                        case "x":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(offset, xdata.getDouble(ii), y1data.getDouble(ii)));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(offset, xdata.getDouble(ii), y2data.getDouble(ii)));
                            }
                            break;
                        case "y":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(xdata.getDouble(ii), offset, y1data.getDouble(ii)));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(xdata.getDouble(ii), offset, y2data.getDouble(ii)));
                            }
                            break;
                        case "z":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(xdata.getDouble(ii), y1data.getDouble(ii), offset));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(xdata.getDouble(ii), y2data.getDouble(ii), offset));
                            }
                            break;
                    }
                    pgs.setCoordinates(points);
                    Graphic graphic = new Graphic(pgs, pb);
                    gc.add(graphic);
                }
            }
        }

        return gc;
    }

    /**
     * Create fill between polygons
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param y1data Y1 data array
     * @param y2data Y2 data array
     * @param where Where data array
     * @param pb Polygon break
     * @param offset Offset
     * @param zdir Zdir
     * @return GraphicCollection
     */
    public static GraphicCollection createFillBetweenPolygons(Array xdata, Array ydata, Array y1data,
            Array y2data, Array where, PolygonBreak pb, double offset, String zdir) {
        GraphicCollection gc = new GraphicCollection();
        gc.setFixZ(true);
        gc.setZValue(offset);
        gc.setZDir(zdir);
        int len = (int) xdata.getSize();
        if (!xdata.getIndexPrivate().isFastIterator())
            xdata = xdata.copy();
        if (!y1data.getIndexPrivate().isFastIterator())
            y1data = y1data.copy();
        if (!y2data.getIndexPrivate().isFastIterator())
            y2data = y2data.copy();
        if (where == null) {
            MultiPolygon pgs = new MultiPolygon();
            List<Coordinate> points = new ArrayList<>();
            switch (zdir) {
                case "x":
                    for (int i = 0; i < len; i++) {
                        points.add(new Coordinate(offset, xdata.getDouble(i), y1data.getDouble(i)));
                    }
                    for (int i = len - 1; i >= 0; i--) {
                        points.add(new Coordinate(offset, xdata.getDouble(i), y2data.getDouble(i)));
                    }
                    break;
                case "y":
                    for (int i = 0; i < len; i++) {
                        points.add(new Coordinate(xdata.getDouble(i), offset, y1data.getDouble(i)));
                    }
                    for (int i = len - 1; i >= 0; i--) {
                        points.add(new Coordinate(xdata.getDouble(i), offset, y2data.getDouble(i)));
                    }
                    break;
                case "xy":
                    if (!ydata.getIndexPrivate().isFastIterator())
                        ydata = ydata.copy();
                    for (int i = 0; i < len; i++) {
                        points.add(new Coordinate(xdata.getDouble(i), ydata.getDouble(i), y1data.getDouble(i)));
                    }
                    for (int i = len - 1; i >= 0; i--) {
                        points.add(new Coordinate(xdata.getDouble(i), ydata.getDouble(i), y2data.getDouble(i)));
                    }
                    break;
                case "z":
                    for (int i = 0; i < len; i++) {
                        points.add(new Coordinate(xdata.getDouble(i), y1data.getDouble(i), offset));
                    }
                    for (int i = len - 1; i >= 0; i--) {
                        points.add(new Coordinate(xdata.getDouble(i), y2data.getDouble(i), offset));
                    }
                    break;
            }
            pgs.setCoordinates(points);
            Graphic graphic = new Graphic(pgs, pb);
            gc.add(graphic);
        } else {
            boolean ob = false;
            List<List<Integer>> idxs = new ArrayList<>();
            List<Integer> idx = new ArrayList<>();
            for (int j = 0; j < len; j++) {
                if (where.getInt(j) == 1) {
                    if (!ob) {
                        idx = new ArrayList<>();
                    }
                    idx.add(j);
                } else if (ob) {
                    idxs.add(idx);
                }
                ob = where.getInt(j) == 1;
            }
            for (List<Integer> index : idxs) {
                int nn = index.size();
                if (nn >= 2) {
                    MultiPolygon pgs = new MultiPolygon();
                    List<Coordinate> points = new ArrayList<>();
                    int ii;
                    switch (zdir) {
                        case "x":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(offset, xdata.getDouble(ii), y1data.getDouble(ii)));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(offset, xdata.getDouble(ii), y2data.getDouble(ii)));
                            }
                            break;
                        case "y":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(xdata.getDouble(ii), offset, y1data.getDouble(ii)));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(xdata.getDouble(ii), offset, y2data.getDouble(ii)));
                            }
                            break;
                        case "xy":
                            if (!ydata.getIndexPrivate().isFastIterator())
                                ydata = ydata.copy();
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(xdata.getDouble(ii), ydata.getDouble(ii), y1data.getDouble(ii)));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(xdata.getDouble(ii), ydata.getDouble(ii), y2data.getDouble(ii)));
                            }
                            break;
                        case "z":
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(j);
                                points.add(new Coordinate(xdata.getDouble(ii), y1data.getDouble(ii), offset));
                            }
                            for (int j = 0; j < nn; j++) {
                                ii = index.get(nn - j - 1);
                                points.add(new Coordinate(xdata.getDouble(ii), y2data.getDouble(ii), offset));
                            }
                            break;
                    }
                    pgs.setCoordinates(points);
                    Graphic graphic = new Graphic(pgs, pb);
                    gc.add(graphic);
                }
            }
        }

        return gc;
    }

    /**
     * Create wind barbs
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param udata U/WindDirection data array
     * @param vdata V/WindSpeed data array
     * @param cdata Colored data array
     * @param ls Legend scheme
     * @param isUV Is U/V or not
     * @return GraphicCollection
     */
    public static GraphicCollection createBarbs(Array xdata, Array ydata, Array udata, Array vdata,
            Array cdata, LegendScheme ls, boolean isUV) {
        GraphicCollection gc = new GraphicCollection();
        Array windDirData;
        Array windSpeedData;
        if (isUV) {
            Array[] wwData = MeteoMath.uv2ds(udata, vdata);
            windDirData = wwData[0];
            windSpeedData = wwData[1];
        } else {
            windDirData = udata;
            windSpeedData = vdata;
        }

        GeometryType sts = ls.getShapeType();
        ls = ls.convertTo(GeometryType.POINT);
        if (sts != GeometryType.POINT) {
            for (int i = 0; i < ls.getBreakNum(); i++) {
                ((PointBreak) ls.getLegendBreaks().get(i)).setSize(10);
            }
        }

        int i, j;
        WindBarb aWB;
        double windDir, windSpeed;
        Coordinate aPoint;
        ColorBreak cb;
        double v;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator wdIter = windDirData.getIndexIterator();
        IndexIterator wsIter = windSpeedData.getIndexIterator();
        IndexIterator cIter = cdata == null ? null : cdata.getIndexIterator();
        while (xIter.hasNext()){
            windDir = wdIter.getDoubleNext();
            windSpeed = wsIter.getDoubleNext();
            if (!Double.isNaN(windDir) && !Double.isNaN(windSpeed)) {
                aPoint = new Coordinate();
                aPoint.x = xIter.getDoubleNext();
                aPoint.y = yIter.getDoubleNext();
                aWB = Draw.calWindBarb((float) windDir, (float) windSpeed, 0, 10, aPoint);
                if (cdata == null) {
                    cb = ls.getLegendBreaks().get(0);
                } else {
                    v = cIter.getDoubleNext();
                    aWB.setValue(v);
                    cb = ls.findLegendBreak(v);
                }
                Graphic graphic = new Graphic(aWB, cb);
                gc.add(graphic);
            } else {
                xIter.next();
                yIter.next();
                if (cIter != null)
                    cIter.next();
            }
        }

        gc.setLegendScheme(ls);
        if (cdata != null) {
            gc.setSingleLegend(false);
        }

        return gc;
    }

    /**
     * Create arrow polygon
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param dx The length of arrow along x direction
     * @param dy The length of arrow along y direction
     * @param ab The arrow polygon break
     * @return Arrow polygon graphic
     */
    public static Graphic createArrow(double x, double y, double dx, double dy, ArrowPolygonBreak ab) {
        double[] r = MeteoMath.uv2ds(dx, dy);
        double length = r[1];
        if (ab.isLengthIncludesHead()) {
            length = length - ab.getHeadLength();
        }

        AffineTransform atf = new AffineTransform();
        atf.translate(x, y);
        atf.rotate(dx, dy);

        float width = ab.getWidth();
        float headLength = ab.getHeadLength();
        float overhang = ab.getOverhang();
        float lenShift = headLength * overhang;
        double[] srcPts = new double[8 * 2];
        srcPts[0] = 0;
        srcPts[1] = -width * 0.5;
        srcPts[2] = 0;
        srcPts[3] = width * 0.5;
        srcPts[4] = length + lenShift;
        srcPts[5] = width * 0.5;
        srcPts[6] = length;
        srcPts[7] = ab.getHeadWidth() * 0.5;
        srcPts[8] = length + ab.getHeadLength();
        srcPts[9] = 0;
        srcPts[10] = length;
        srcPts[11] = -ab.getHeadWidth() * 0.5;
        srcPts[12] = length + lenShift;
        srcPts[13] = -width * 0.5;
        srcPts[14] = 0;
        srcPts[15] = -width * 0.5;
        atf.transform(srcPts, 0, srcPts, 0, 8);
        List<Coordinate> points = new ArrayList<>();
        for (int i = 0; i < srcPts.length; i += 2) {
            points.add(new Coordinate(srcPts[i], srcPts[i + 1]));
        }
        MultiPolygon pgs = new MultiPolygon();
        pgs.setCoordinates(points);

        return new Graphic(pgs, ab);
    }

    /**
     * Create arrow line
     *
     * @param x X coordinate
     * @param y Y coordinate
     * @param dx The length of arrow along x direction
     * @param dy The length of arrow along y direction
     * @param ab The arrow line break
     * @return Arrow line graphic
     */
    public static Graphic createArrowLine(double x, double y, double dx, double dy, ArrowLineBreak ab) {
        List<Coordinate> points = new ArrayList<>();
        points.add(new Coordinate(x, y));
        points.add(new Coordinate(x + dx, y + dy));
        MultiLineString pls = new MultiLineString();
        pls.setCoordinates(points);

        return new Graphic(pls, ab);
    }

    /**
     * Create arrow line
     *
     * @param x X coordinates
     * @param y Y coordinates
     * @param ab The arrow line break
     * @param iscurve Is curve or not
     * @return Arrow line graphic
     */
    public static Graphic createArrowLine(Array x, Array y, ArrowLineBreak ab, boolean iscurve) {
        List<Coordinate> points = new ArrayList<>();
        IndexIterator xIter = x.getIndexIterator();
        IndexIterator yIter = y.getIndexIterator();
        while (xIter.hasNext()){
            points.add(new Coordinate(xIter.getDoubleNext(), yIter.getDoubleNext()));
        }
        MultiLineString pls;
        if (iscurve) {
            pls = new CurveLineString();
        } else {
            pls = new MultiLineString();
        }
        pls.setCoordinates(points);

        return new Graphic(pls, ab);
    }

    /**
     * Create wind arrows
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param udata U/WindDirection data array
     * @param vdata V/WindSpeed data array
     * @param cdata Colored data array
     * @param ls Legend scheme
     * @param isUV Is U/V or not
     * @return GraphicCollection
     */
    public static GraphicCollection createArrows(Array xdata, Array ydata, Array udata, Array vdata,
            Array cdata, LegendScheme ls, boolean isUV) {
        GraphicCollection gc = new GraphicCollection();
        Array windDirData;
        Array windSpeedData;
        if (isUV) {
            Array[] wwData = MeteoMath.uv2ds(udata, vdata);
            windDirData = wwData[0];
            windSpeedData = wwData[1];
        } else {
            windDirData = udata;
            windSpeedData = vdata;
        }

        GeometryType sts = ls.getShapeType();
        ls = ls.convertTo(GeometryType.POINT);
        if (sts != GeometryType.POINT) {
            for (int i = 0; i < ls.getBreakNum(); i++) {
                ((PointBreak) ls.getLegendBreaks().get(i)).setSize(10);
            }
        }

        int i;
        WindArrow wa;
        double windDir, windSpeed;
        Coordinate aPoint;
        ColorBreak cb;
        double x, y, v = 0;
        float size = 6;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator wdIter = windDirData.getIndexIterator();
        IndexIterator wsIter = windSpeedData.getIndexIterator();
        IndexIterator cIter = cdata == null ? null : cdata.getIndexIterator();
        while (xIter.hasNext()){
            windDir = wdIter.getDoubleNext();
            windSpeed = wsIter.getDoubleNext();
            x = xIter.getDoubleNext();
            y = yIter.getDoubleNext();
            if (cdata != null) {
                v = cIter.getDoubleNext();
                if (Double.isNaN(v)) {
                    continue;
                }
            }
            if (!Double.isNaN(windDir) && !Double.isNaN(windSpeed)) {
                aPoint = new Coordinate();
                aPoint.x = x;
                aPoint.y = y;
                wa = new WindArrow();
                wa.angle = windDir;
                wa.length = (float) windSpeed;
                wa.size = size;
                wa.setCoordinate(aPoint);
                if (cdata == null) {
                    cb = ls.getLegendBreaks().get(0);
                } else {
                    wa.setValue(v);
                    cb = ls.findLegendBreak(v);
                }
                Graphic graphic = new Graphic(wa, cb);
                gc.add(graphic);
            }
        }

        gc.setLegendScheme(ls);
        if (cdata != null) {
            gc.setSingleLegend(false);
        }

        return gc;
    }

    /**
     * Create wind arrows
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param zdata Z data array
     * @param udata U data array
     * @param vdata V data array
     * @param wdata W data array
     * @param scale The length scale of each wind arrow
     * @param headWidth The head width of the arrow
     * @param headLength The head length of the arrow
     * @param cdata Colored data array
     * @param ls Legend scheme
     * @return GraphicCollection
     */
    public static GraphicCollection createArrows3D(Array xdata, Array ydata, Array zdata, Array udata,
            Array vdata, Array wdata, float scale, float headWidth, float headLength, Array cdata, LegendScheme ls) {
        return createArrows3D(xdata, ydata, zdata, udata, vdata, wdata, scale, headWidth,
                headLength, cdata, ls, true);
    }

    /**
     * Create 3D arrows
     *
     * @param xdata X coordinate array
     * @param ydata Y coordinate array
     * @param zdata Z coordinate array
     * @param udata U component array
     * @param vdata V component array
     * @param wdata W component array
     * @param scale Arrow length scale
     * @param headWidth Arrow head width
     * @param headLength Arrow head length
     * @param cdata Colored data array
     * @param ls Legend scheme
     * @param lineHead Use short line segments for the arrow head
     * @return GraphicCollection
     */
    public static GraphicCollection createArrows3D(Array xdata, Array ydata, Array zdata, Array udata,
            Array vdata, Array wdata, float scale, float headWidth, float headLength, Array cdata,
            LegendScheme ls, boolean lineHead) {
        GraphicCollection gc = new GraphicCollection();
        GeometryType sts = ls.getShapeType();
        ls = ls.convertTo(GeometryType.POINT);
        if (sts != GeometryType.POINT) {
            for (int i = 0; i < ls.getBreakNum(); i++) {
                ((PointBreak) ls.getLegendBreaks().get(i)).setSize(10);
            }
        }

        int i;
        WindArrow3D wa;
        double u, v, w;
        Coordinate aPoint;
        ColorBreak cb;
        double value;
        IndexIterator xIter = xdata.getIndexIterator();
        IndexIterator yIter = ydata.getIndexIterator();
        IndexIterator zIter = zdata.getIndexIterator();
        IndexIterator uIter = udata.getIndexIterator();
        IndexIterator vIter = vdata.getIndexIterator();
        IndexIterator wIter = wdata.getIndexIterator();
        IndexIterator cIter = cdata == null ? null : cdata.getIndexIterator();
        while (xIter.hasNext()){
            u = uIter.getDoubleNext();
            v = vIter.getDoubleNext();
            w = wIter.getDoubleNext();
            if (!Double.isNaN(u) && !Double.isNaN(v) && !Double.isNaN(w)) {
                aPoint = new Coordinate();
                aPoint.x = xIter.getDoubleNext();
                aPoint.y = yIter.getDoubleNext();
                aPoint.z = zIter.getDoubleNext();
                wa = new WindArrow3D();
                wa.u = u;
                wa.v = v;
                wa.w = w;
                wa.scale = scale;
                wa.setHeadWidth(headWidth);
                wa.setHeadLength(headLength);
                wa.setLineHead(lineHead);
                wa.setCoordinate(aPoint);
                if (cdata == null) {
                    cb = ls.getLegendBreaks().get(0);
                } else {
                    value = cIter.getDoubleNext();
                    wa.setValue(value);
                    cb = ls.findLegendBreak(value);
                }
                Graphic graphic = new Graphic(wa, cb);
                gc.add(graphic);
            } else {
                xIter.next();
                yIter.next();
                zIter.next();
                if (cdata != null)
                    cIter.next();
            }
        }

        gc.setLegendScheme(ls);
        if (cdata != null) {
            gc.setSingleLegend(false);
        }

        return gc;
    }

    /**
     * Create 3D streamlines
     * @param xdata X coordinate array
     * @param ydata Y coordinate array
     * @param zdata Z coordinate array
     * @param udata U wind component array
     * @param vdata V wind component array
     * @param wdata W wind component array
     * @param cdata Value array
     * @param density Streamline density
     * @param ls The legend scheme
     * @param minPoints Minimum point number of streamline
     * @param loopLimit Limit loop number
     * @return
     */
    public static GraphicCollection createStreamlines3D(Array xdata, Array ydata, Array zdata,
                                                          Array udata, Array vdata, Array wdata,
                                                          Array cdata, int density, LegendScheme ls,
                                                          int minPoints, int loopLimit) {
        GraphicCollection graphics = new GraphicCollection();
        double[][][] u = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(udata);
        double[][][] v = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(vdata);
        double[][][] w = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(wdata);
        if (xdata.getRank() == 1) {
            double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xdata);
            double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ydata);
            double[] z = (double[]) ArrayUtil.copyToNDJavaArray_Double(zdata);

            if (cdata == null) {
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, null, x, y, z, density, loopLimit);
                ColorBreak cb = ls.getLegendBreak(0);
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z));
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cb));
                }
            } else {
                double[][][] m = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(cdata);
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, m, x, y, z, density, loopLimit);
                ColorBreak cb;
                double mm;
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    ColorBreakCollection cbs = new ColorBreakCollection();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z, point.M));
                        cb = ls.findLegendBreak(point.M);
                        cbs.add(cb);
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cbs));
                }
            }
        } else {
            double[][][] x = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(xdata);
            double[][][] y = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(ydata);
            double[][][] z = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(zdata);

            if (cdata == null) {
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, null, x, y, z, density, loopLimit);
                ColorBreak cb = ls.getLegendBreak(0);
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z));
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cb));
                }
            } else {
                double[][][] m = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(cdata);
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, m, x, y, z, density, loopLimit);
                ColorBreak cb;
                double mm;
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    ColorBreakCollection cbs = new ColorBreakCollection();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z, point.M));
                        cb = ls.findLegendBreak(point.M);
                        cbs.add(cb);
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cbs));
                }
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create 3D streamlines
     * @param xdata X coordinate array
     * @param ydata Y coordinate array
     * @param zdata Z coordinate array
     * @param udata U wind component array
     * @param vdata V wind component array
     * @param wdata W wind component array
     * @param cdata Value array
     * @param density Streamline density
     * @param ls The legend scheme
     * @param minPoints Minimum point number of streamline
     * @param loopLimit Limit loop number
     * @param startX Start x coordinates
     * @param startY Start y coordinates
     * @param startZ Start z coordinates
     * @return
     */
    public static GraphicCollection createStreamlines3D(Array xdata, Array ydata, Array zdata,
                                                          Array udata, Array vdata, Array wdata,
                                                          Array cdata, int density, LegendScheme ls,
                                                          int minPoints, int loopLimit, Array startX,
                                                          Array startY, Array startZ) {
        GraphicCollection graphics = new GraphicCollection();
        double[][][] u = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(udata);
        double[][][] v = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(vdata);
        double[][][] w = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(wdata);
        double[] sX = (double[]) ArrayUtil.copyToNDJavaArray_Double(startX);
        double[] sY = (double[]) ArrayUtil.copyToNDJavaArray_Double(startY);
        double[] sZ = (double[]) ArrayUtil.copyToNDJavaArray_Double(startZ);
        if (xdata.getRank() == 1) {
            double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xdata);
            double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ydata);
            double[] z = (double[]) ArrayUtil.copyToNDJavaArray_Double(zdata);

            if (cdata == null) {
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, null, x, y, z, density,
                        sX, sY, sZ, loopLimit);
                ColorBreak cb = ls.getLegendBreak(0);
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z));
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cb));
                }
            } else {
                double[][][] m = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(cdata);
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, m, x, y, z, density,
                        sX, sY, sZ, loopLimit);
                ColorBreak cb;
                double mm;
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    ColorBreakCollection cbs = new ColorBreakCollection();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z, point.M));
                        cb = ls.findLegendBreak(point.M);
                        cbs.add(cb);
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cbs));
                }
            }
        } else {
            double[][][] x = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(xdata);
            double[][][] y = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(ydata);
            double[][][] z = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(zdata);

            if (cdata == null) {
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, null, x, y, z, density,
                        sX, sY, sZ, loopLimit);
                ColorBreak cb = ls.getLegendBreak(0);
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z));
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cb));
                }
            } else {
                double[][][] m = (double[][][]) ArrayUtil.copyToNDJavaArray_Double(cdata);
                List<PolyLine3D> streamLines = Contour.tracingStreamline3D(u, v, w, m, x, y, z, density,
                        sX, sY, sZ, loopLimit);
                ColorBreak cb;
                double mm;
                for (PolyLine3D line : streamLines) {
                    if (line.PointList.size() < minPoints)
                        continue;

                    MultiLineString shape = new MultiLineString();
                    List<Coordinate> points = new ArrayList<>();
                    ColorBreakCollection cbs = new ColorBreakCollection();
                    for (Point3D point : line.PointList) {
                        points.add(new Coordinate(point.X, point.Y, point.Z, point.M));
                        cb = ls.findLegendBreak(point.M);
                        cbs.add(cb);
                    }
                    shape.setCoordinates(points);
                    graphics.add(new Graphic(shape, cbs));
                }
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create streamline
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param udata U/WindDirection data array
     * @param vdata V/WindSpeed data array
     * @param cdata Color value data array
     * @param density Streamline density
     * @param ls Legend scheme
     * @param isUV Is U/V or not
     * @param offset Offset in z direction
     * @param zdir Z direction - x, y or z
     * @return GraphicCollection
     */
    public static GraphicCollection createStreamlines(Array xdata, Array ydata, Array udata, Array vdata,
            Array cdata, int density, LegendScheme ls, boolean isUV, double offset, String zdir) {
        GraphicCollection graphics = new GraphicCollection();
        if (!isUV) {            
            Array[] uvData = MeteoMath.ds2uv(udata, vdata);
            udata = uvData[0];
            vdata = uvData[1];
        }

        double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xdata);
        double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ydata);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            udata = udata.flip(1);
            vdata = vdata.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            udata = udata.flip(0);
            vdata = vdata.flip(0);
        }
        double[][] u = (double[][])ArrayUtil.copyToNDJavaArray_Double(udata);
        double[][] v = (double[][])ArrayUtil.copyToNDJavaArray_Double(vdata);

        List<PolyLine> streamlines = Contour.tracingStreamline(u, v, x, y, density);

        int ny = u.length;
        int nx = u[0].length;
        ColorBreak cb = ls.getLegendBreak(0);
        if (cdata == null) {
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                if (zdir.equals("x")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.y = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.x = offset;
                        points.add(p);
                    }
                } else if (zdir.equals("y")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.y = offset;
                        points.add(p);
                    }
                } else {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.y = (line.PointList.get(j)).Y;
                        p.z = offset;
                        points.add(p);
                    }
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cb));
            }
        } else {
            cdata = cdata.copyIfView();
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                ColorBreakCollection cbs = new ColorBreakCollection();
                if (zdir.equals("x")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.y = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.x = offset;
                        int[] idx = ArrayUtil.gridIndex(xdata, ydata, p.y, p.z);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = cdata.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                } else if (zdir.equals("y")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.y = offset;
                        int[] idx = ArrayUtil.gridIndex(xdata, ydata, p.x, p.z);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = cdata.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                } else {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.y = (line.PointList.get(j)).Y;
                        p.z = offset;
                        int[] idx = ArrayUtil.gridIndex(xdata, ydata, p.x, p.y);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = cdata.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cbs));
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create streamline
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param udata U/WindDirection data array
     * @param vdata V/WindSpeed data array
     * @param density Streamline density
     * @param slb Streamline break
     * @param isUV Is U/V or not
     * @return GraphicCollection
     */
    public static GraphicCollection createStreamlines(Array xdata, Array ydata, Array udata, Array vdata,
                                                      int density, StreamlineBreak slb, boolean isUV) {
        GraphicCollection gc = new GraphicCollection();
        if (!isUV) {
            Array[] uvData = MeteoMath.ds2uv(udata, vdata);
            udata = uvData[0];
            vdata = uvData[1];
        }

        double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xdata);
        double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ydata);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            udata = udata.flip(1);
            vdata = vdata.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            udata = udata.flip(0);
            vdata = vdata.flip(0);
        }
        double[][] u = (double[][])ArrayUtil.copyToNDJavaArray_Double(udata);
        double[][] v = (double[][])ArrayUtil.copyToNDJavaArray_Double(vdata);

        List<PolyLine> streamlines = Contour.tracingStreamline(u, v, x, y, density);
        PolyLine line;
        for (int i = 0; i < streamlines.size(); i++) {
            line = streamlines.get(i);
            MultiLineString aPolyline = new MultiLineString();
            Coordinate aPoint;
            List<Coordinate> pList = new ArrayList<>();
            for (int j = 0; j < line.PointList.size(); j++) {
                aPoint = new Coordinate();
                aPoint.x = (line.PointList.get(j)).X;
                aPoint.y = (line.PointList.get(j)).Y;
                pList.add(aPoint);
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(density);
            gc.add(new Graphic(aPolyline, slb));
        }

        return gc;
    }

    /**
     * Create streamline
     *
     * @param xdata X data array
     * @param ydata Y data array
     * @param udata U/WindDirection data array
     * @param vdata V/WindSpeed data array
     * @param cdata Color data array
     * @param density Streamline density
     * @param ls Legend scheme
     * @param isUV Is U/V or not
     * @return GraphicCollection
     */
    public static GraphicCollection createStreamlines(Array xdata, Array ydata, Array udata, Array vdata,
                                                      Array cdata, int density, LegendScheme ls, boolean isUV) {
        GraphicCollection gc = new GraphicCollection();
        if (!isUV) {
            Array[] uvData = MeteoMath.ds2uv(udata, vdata);
            udata = uvData[0];
            vdata = uvData[1];
        }

        double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xdata);
        double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ydata);
        if (x[1] - x[0] < 0) {
            ArrayUtils.reverse(x);
            udata = udata.flip(1);
            vdata = vdata.flip(1);
        }
        if (y[1] - y[0] < 0) {
            ArrayUtils.reverse(y);
            udata = udata.flip(0);
            vdata = vdata.flip(0);
        }
        double[][] u = (double[][])ArrayUtil.copyToNDJavaArray_Double(udata);
        double[][] v = (double[][])ArrayUtil.copyToNDJavaArray_Double(vdata);

        List<PolyLine> streamlines = Contour.tracingStreamline(u, v, x, y, density);
        PolyLine line;
        ColorBreakCollection cbc;
        int ny = u.length;
        int nx = u[0].length;
        double c = 0;
        ColorBreak cb;
        for (int i = 0; i < streamlines.size(); i++) {
            line = streamlines.get(i);
            MultiLineString aPolyline = new MultiLineString();
            Coordinate p;
            List<Coordinate> pList = new ArrayList<>();
            cbc = new ColorBreakCollection();
            for (int j = 0; j < line.PointList.size(); j++) {
                p = new Coordinate();
                p.x = (line.PointList.get(j)).X;
                p.y = (line.PointList.get(j)).Y;
                int[] idx = ArrayUtil.gridIndex(xdata, ydata, p.x, p.y);
                if (idx != null) {
                    int yi = idx[0];
                    int xi = idx[1];
                    c = cdata.getDouble(yi * nx + xi);
                }
                cb = ls.findLegendBreak(c);
                cbc.add(cb);
                pList.add(p);
            }
            aPolyline.setCoordinates(pList);
            aPolyline.setValue(density);
            gc.add(new Graphic(aPolyline, cbc));
        }
        gc.setSingleLegend(false);
        gc.setLegendScheme(ls);

        return gc;
    }

    /**
     * Trace 3D streamlines
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param z Z value
     * @param ua U component
     * @param va V component
     * @param data Data array
     * @param density Streamline density
     * @param zDir Z direction: "x", "y" or "z"
     * @param ls Legend scheme
     * @return Streamlines
     */
    public static GraphicCollection streamLines(Array xa, Array ya, double z, Array ua,
                                                  Array va, Array data, int density,
                                                  String zDir, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        double[][] u = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ua);
        double[][] v = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va);
        List<PolyLine> streamlines;
        if (xa.getRank() == 1) {
            double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        } else {
            xa = xa.copyIfView();
            ya = ya.copyIfView();
            double[][] x = (double[][]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[][] y = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        }

        int ny = u.length;
        int nx = u[0].length;
        ColorBreak cb = ls.getLegendBreak(0);
        if (data == null) {
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                if (zDir.equals("x")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.y = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.x = z;
                        points.add(p);
                    }
                } else if (zDir.equals("y")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.y = z;
                        points.add(p);
                    }
                } else {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.y = (line.PointList.get(j)).Y;
                        p.z = z;
                        points.add(p);
                    }
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cb));
            }
        } else {
            data = data.copyIfView();
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                ColorBreakCollection cbs = new ColorBreakCollection();
                if (zDir.equals("x")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.y = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.x = z;
                        int[] idx = ArrayUtil.gridIndex(xa, ya, p.y, p.z);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = data.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                } else if (zDir.equals("y")) {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.z = (line.PointList.get(j)).Y;
                        p.y = z;
                        int[] idx = ArrayUtil.gridIndex(xa, ya, p.x, p.z);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = data.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                } else {
                    for (int j = 0; j < line.PointList.size(); j++) {
                        p = new Coordinate();
                        p.x = (line.PointList.get(j)).X;
                        p.y = (line.PointList.get(j)).Y;
                        p.z = z;
                        int[] idx = ArrayUtil.gridIndex(xa, ya, p.x, p.y);
                        if (idx != null) {
                            int yi = idx[0];
                            int xi = idx[1];
                            p.m = data.getDouble(yi * nx + xi);
                        }
                        cb = ls.findLegendBreak(p.m);
                        cbs.add(cb);
                        points.add(p);
                    }
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cbs));
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Trace 3D streamlines
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param xySlice XY slice value - [x1,y1,x2,y2]
     * @param ua U component
     * @param va V component
     * @param data Data array
     * @param density Streamline density
     * @param ls Legend scheme
     * @return Streamlines
     */
    public static GraphicCollection streamLinesXY(Array xa, Array ya, List<Number> xySlice, Array ua,
                                                  Array va, Array data, int density, LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        double[][] u = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ua);
        double[][] v = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va);
        List<PolyLine> streamlines;
        if (xa.getRank() == 1) {
            double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        } else {
            xa = xa.copyIfView();
            ya = ya.copyIfView();
            double[][] x = (double[][]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[][] y = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        }

        int ny = u.length;
        int nx = u[0].length;
        ColorBreak cb = ls.getLegendBreak(0);
        double x1 = xySlice.get(0).doubleValue();
        double y1 = xySlice.get(1).doubleValue();
        double x2 = xySlice.get(2).doubleValue();
        double y2 = xySlice.get(3).doubleValue();
        if (data == null) {
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                for (int j = 0; j < line.PointList.size(); j++) {
                    p = new Coordinate();
                    p.x = (line.PointList.get(j)).X;
                    p.z = (line.PointList.get(j)).Y;
                    p.y = y1 + (y2 - y1) * (p.x - x1) / (x2 - x1);
                    points.add(p);
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cb));
            }
        } else {
            data = data.copyIfView();
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                ColorBreakCollection cbs = new ColorBreakCollection();
                for (int j = 0; j < line.PointList.size(); j++) {
                    p = new Coordinate();
                    p.x = (line.PointList.get(j)).X;
                    p.z = (line.PointList.get(j)).Y;
                    p.y = y1 + (y2 - y1) * (p.x - x1) / (x2 - x1);
                    int[] idx = ArrayUtil.gridIndex(xa, ya, p.x, p.z);
                    if (idx != null) {
                        int yi = idx[0];
                        int xi = idx[1];
                        p.m = data.getDouble(yi * nx + xi);
                    }
                    cb = ls.findLegendBreak(p.m);
                    cbs.add(cb);
                    points.add(p);
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cbs));
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Trace streamlines
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate value
     * @param ua U component
     * @param va V component
     * @param data Data array
     * @param density Streamline density
     * @param ls Legend scheme
     * @return Streamlines
     */
    public static GraphicCollection streamLines(Array xa, Array ya, Array za, Array ua,
                                                  Array va, Array data, int density,
                                                  LegendScheme ls) {
        GraphicCollection graphics = new GraphicCollection();
        double[][] u = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ua);
        double[][] v = (double[][]) ArrayUtil.copyToNDJavaArray_Double(va);
        List<PolyLine> streamlines;
        if (xa.getRank() == 1) {
            double[] x = (double[]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[] y = (double[]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        } else {
            xa = xa.copyIfView();
            ya = ya.copyIfView();
            double[][] x = (double[][]) ArrayUtil.copyToNDJavaArray_Double(xa);
            double[][] y = (double[][]) ArrayUtil.copyToNDJavaArray_Double(ya);
            streamlines = Contour.tracingStreamline(u, v,
                    x, y, density);
        }

        int ny = u.length;
        int nx = u[0].length;
        ColorBreak cb = ls.getLegendBreak(0);
        if (data == null) {
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                for (int j = 0; j < line.PointList.size(); j++) {
                    p = new Coordinate();
                    p.x = (line.PointList.get(j)).X;
                    p.y = (line.PointList.get(j)).Y;
                    int[] idx = ArrayUtil.gridIndex(xa, ya, p.y, p.z);
                    if (idx != null) {
                        int yi = idx[0];
                        int xi = idx[1];
                        p.z = za.getDouble(yi * nx + xi);
                    }
                    points.add(p);
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cb));
            }
        } else {
            data = data.copyIfView();
            for (PolyLine line : streamlines) {
                MultiLineString shape = new MultiLineString();
                List<Coordinate> points = new ArrayList<>();
                Coordinate p;
                ColorBreakCollection cbs = new ColorBreakCollection();
                for (int j = 0; j < line.PointList.size(); j++) {
                    p = new Coordinate();
                    p.x = (line.PointList.get(j)).X;
                    p.y = (line.PointList.get(j)).Y;
                    int[] idx = ArrayUtil.gridIndex(xa, ya, p.x, p.y);
                    if (idx != null) {
                        int yi = idx[0];
                        int xi = idx[1];
                        p.z = za.getDouble(yi * nx + xi);
                        p.m = data.getDouble(yi * nx + xi);
                    }
                    cb = ls.findLegendBreak(p.m);
                    cbs.add(cb);
                    points.add(p);
                }
                shape.setCoordinates(points);
                graphics.add(new Graphic(shape, cbs));
            }
        }
        graphics.setLegendScheme(ls);

        return graphics;
    }

    /**
     * Create streamline slices in 3D axes
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ua U component array
     * @param va V component array
     * @param wa W component array
     * @param data Data array
     * @param xSlice X slices
     * @param ySlice Y slices
     * @param zSlice Z slices
     * @param density Streamline density
     * @param ls Legend scheme
     * @return Streamline slices graphics
     * @throws InvalidRangeException
     */
    public static List<GraphicCollection> streamSlice(Array xa, Array ya, Array za, Array ua,
                                                        Array va, Array wa, Array data, List<Number> xSlice,
                                                        List<Number> ySlice, List<Number> zSlice,
                                                        int density, LegendScheme ls) throws InvalidRangeException {
        List<GraphicCollection> sgs = new ArrayList<>();
        double x, y, z;

        //X slice
        for (int i = 0; i < xSlice.size(); i++) {
            x = xSlice.get(i).doubleValue();
            Array aa = xa;
            if (xa.getRank() == 3) {
                int[] shape = xa.getShape();
                aa = xa.section(new int[]{0,0,0}, new int[]{1,1,shape[2]});
            }
            Array xua = ArrayUtil.slice(va, 2, aa, x);
            Array xva = ArrayUtil.slice(wa, 2, aa, x);
            Array r = data == null ? null : ArrayUtil.slice(data, 2, aa, x);
            Array yya = ya.getRank() == 1 ? ya : ArrayUtil.slice(ya, 2, aa, x);
            Array zza = za.getRank() == 1 ? za : ArrayUtil.slice(za, 2, aa, x);
            zza = zza.copyIfView();
            if ((zza.getDouble(1) - zza.getDouble(0)) != (zza.getDouble(2) - zza.getDouble(1))) {
                Array[] xy = ArrayUtil.meshgrid(yya, zza);
                yya = xy[0];
                zza = xy[1];
            }
            GraphicCollection graphics = streamLines(yya, zza, x, xua, xva, r, density, "x", ls);
            sgs.add(graphics);
        }

        //Y slice
        for (int i = 0; i < ySlice.size(); i++) {
            y = ySlice.get(i).doubleValue();
            Array aa = ya;
            if (ya.getRank() == 3) {
                int[] shape = ya.getShape();
                aa = ya.section(new int[]{0,0,0}, new int[]{1,shape[1],1});
            }
            Array xua = ArrayUtil.slice(ua, 1, aa, y);
            Array xva = ArrayUtil.slice(wa, 1, aa, y);
            Array r = data == null ? null : ArrayUtil.slice(data, 1, aa, y);
            Array xxa = xa.getRank() == 1 ? xa : ArrayUtil.slice(xa, 1, aa, y);
            Array zza = za.getRank() == 1 ? za : ArrayUtil.slice(za, 1, aa, y);
            zza = zza.copyIfView();
            if ((zza.getDouble(1) - zza.getDouble(0)) != (zza.getDouble(2) - zza.getDouble(1))) {
                Array[] xy = ArrayUtil.meshgrid(xxa, zza);
                xxa = xy[0];
                zza = xy[1];
            }
            GraphicCollection graphics = streamLines(xxa, zza, y, xua, xva, r, density, "y", ls);
            sgs.add(graphics);
        }

        //Z slice
        for (int i = 0; i < zSlice.size(); i++) {
            z = zSlice.get(i).doubleValue();
            Array aa = za;
            if (za.getRank() == 3) {
                int[] shape = za.getShape();
                aa = za.section(new int[]{0,0,0}, new int[]{shape[0],1,1});
            }
            Array xua = ArrayUtil.slice(ua, 0, aa, z);
            Array xva = ArrayUtil.slice(va, 0, aa, z);
            Array r = data == null ? null : ArrayUtil.slice(data, 0, aa, z);
            Array xxa = xa.getRank() == 1 ? xa : ArrayUtil.slice(xa, 0, aa, z);
            Array yya = ya.getRank() == 1 ? ya : ArrayUtil.slice(ya, 0, aa, z);
            GraphicCollection graphics = streamLines(xxa, yya, z, xua, xva, r, density, "z", ls);
            sgs.add(graphics);
        }

        return sgs;
    }

    /**
     * Create streamline slices in 3D axes
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ua U component array
     * @param va V component array
     * @param wa W component array
     * @param data Data array
     * @param zSliceIndex Z slice index list
     * @param density Streamline density
     * @param ls Legend scheme
     * @return Streamline slices graphics
     * @throws InvalidRangeException
     */
    public static List<GraphicCollection> streamSlice(Array xa, Array ya, Array za, Array ua,
                                                        Array va, Array wa, Array data, List<Integer> zSliceIndex,
                                                        int density, LegendScheme ls) throws InvalidRangeException {
        List<GraphicCollection> sgs = new ArrayList<>();
        int zIdx;

        //Z slice
        for (int i = 0; i < zSliceIndex.size(); i++) {
            zIdx = zSliceIndex.get(i);
            Array aa = za;
            Array xua = ArrayUtil.slice(ua, 0, zIdx);
            Array xva = ArrayUtil.slice(va, 0, zIdx);
            Array r = data == null ? null : ArrayUtil.slice(data, 0, zIdx);
            Array xxa = xa.getRank() == 1 ? xa : ArrayUtil.slice(xa, 0, zIdx);
            Array yya = ya.getRank() == 1 ? ya : ArrayUtil.slice(ya, 0, zIdx);
            GraphicCollection graphics;
            if (za.getRank() == 1) {
                double z = za.getDouble(zIdx);
                graphics = streamLines(xxa, yya, z, xua, xva, r, density, "z", ls);
            } else {
                Array zza = ArrayUtil.slice(za, 0, zIdx);
                zza = zza.copyIfView();
                graphics = streamLines(xxa, yya, zza, xua, xva, r, density, ls);
            }
            sgs.add(graphics);
        }

        return sgs;
    }

    /**
     * Create streamline slices in 3D axes
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ua U component array
     * @param va V component array
     * @param wa W component array
     * @param data Data array
     * @param xySlice XY slices - [x1,y1,x2,y2]
     * @param method Interpolation method
     * @param density Streamline density
     * @param ls Legend scheme
     * @return Streamline slices graphics
     * @throws InvalidRangeException
     */
    public static GraphicCollection streamSlice(Array xa, Array ya, Array za, Array ua,
                                                        Array va, Array wa, Array data, List<Number> xySlice,
                                                        InterpolationMethod method, int density, LegendScheme ls) throws InvalidRangeException {
        Array[] xyu = InterpUtil.sliceXY(xa, ya, za, ua, xySlice, method);
        Array xua = xyu[0];
        Array[] xyv = InterpUtil.sliceXY(xa, ya, za, va, xySlice, method);
        Array xva = xyv[0];
        Array[] wds = MeteoMath.uv2ds(xua, xva);
        double x1 = xySlice.get(0).doubleValue();
        double y1 = xySlice.get(1).doubleValue();
        double x2 = xySlice.get(2).doubleValue();
        double y2 = xySlice.get(3).doubleValue();
        double angle = Math.atan2(y2 - y1, x2 - x1) * 180 / Math.PI;
        Array wd = ArrayMath.add(wds[0], angle);
        Array[] uv = MeteoMath.ds2uv(wd, wds[1]);
        xua = uv[0];
        Array[] xyw = InterpUtil.sliceXY(xa, ya, za, wa, xySlice, method);
        Array xwa = xyw[0];
        Array r = data == null ? null : InterpUtil.sliceXY(xa, ya, za, data, xySlice, method)[0];
        Array yya = xyu[1];
        Array zza = za.getRank() == 1 ? za : ArrayUtil.slice(za, 2, 0);
        GraphicCollection graphics = streamLinesXY(yya, zza, xySlice, xua, xwa, r, density, ls);

        return graphics;
    }
  
//    /**
//     * Create annotate
//     * @param text The text
//     * @param x X coordinate
//     * @param y Y coordinate
//     * @param xText X coordinate of the text
//     * @param yText Y coordinate of the text
//     * @param ab Arrow line break
//     * @return Arrow line break and text
//     */
//    public static GraphicCollection createAnnotate(ChartText text, float x, float y, 
//            float xText, float yText, ArrowLineBreak ab) {
//        GraphicCollection gc = new GraphicCollection();
//        Graphic gg = createArrowLine(x, y, xText - x, xText - y, ab);
//        gc.add(gg)
//    }
    /**
     * Create pie arc polygons
     *
     * @param xdata X data array
     * @param colors Colors
     * @param labels Labels
     * @param startAngle Start angle
     * @param explode Explode
     * @param labelFont Label font
     * @param labelColor Label color
     * @param labelDis Label distance
     * @param autopct pct format
     * @param pctDis pct distance
     * @param radius Pie radius
     * @param wedgeprops Wedge properties
     * @return GraphicCollection
     */
    public static GraphicCollection[] createPieArcs(Array xdata, List<Color> colors,
            List<String> labels, float startAngle, List<Number> explode, Font labelFont,
            Color labelColor, float labelDis, String autopct, float pctDis, float radius,
            HashMap wedgeprops) {
        GraphicCollection gc = new GraphicCollection();
        GraphicCollection lgc = new GraphicCollection();
        GraphicCollection pgc = new GraphicCollection();
        double sum = ArrayMath.sum(xdata).doubleValue();
        double v;
        float sweepAngle, angle;
        float ex;
        double dx, dy, ldx, ldy;
        String label, pct = null;
        LegendScheme ls = new LegendScheme(GeometryType.POLYGON);
        Boolean drawEdge = wedgeprops.get("drawedge") == null ? null : (Boolean) wedgeprops.get("drawedge");
        Color edgeColor = wedgeprops.get("edgecolor") == null ? null : (Color) wedgeprops.get("edgecolor");
        Float lineWidth = wedgeprops.get("linewidth") == null ? null : Float.parseFloat(String.valueOf(wedgeprops.get("linewidth")));
        Float wedgeWidth = wedgeprops.get("width") == null ? null : Float.parseFloat(String.valueOf(wedgeprops.get("width")));
        IndexIterator xIter = xdata.getIndexIterator();
        int i = 0;
        while (xIter.hasNext()){
            v = xIter.getDoubleNext();
            if (Double.isNaN(v)) {
                continue;
            }

            if (sum > 1) {
                v = v / sum;
            }
            sweepAngle = (float) (360.0 * v);
            Arc aShape = new Arc();
            aShape.setStartAngle(startAngle);
            aShape.setSweepAngle(sweepAngle);
            angle = startAngle + sweepAngle / 2;
            if (explode == null) {
                dx = 0;
                dy = 0;
            } else {
                ex = explode.get(i).floatValue();
                aShape.setExplode(ex);
                dx = radius * ex * Math.cos(angle * Math.PI / 180);
                dy = radius * ex * Math.sin(angle * Math.PI / 180);
            }
            List<Coordinate> points = new ArrayList<>();
            points.add(new Coordinate(-radius + dx, -radius + dy));
            points.add(new Coordinate(-radius + dx, radius + dy));
            points.add(new Coordinate(radius + dx, radius + dy));
            points.add(new Coordinate(radius + dx, -radius + dy));
            points.add(new Coordinate(dx, dy));
            aShape.setCoordinates(points);
            if (wedgeWidth != null) {
                aShape.setWedgeWidth(wedgeWidth);
            }
            PolygonBreak pgb = new PolygonBreak();
            pgb.setColor(colors.get(i));
            pgb.setDrawFill(true);
            if (drawEdge != null) {
                pgb.setDrawOutline(drawEdge);
            }
            if (edgeColor != null) {
                pgb.setOutlineColor(edgeColor);
            }
            if (lineWidth != null) {
                pgb.setOutlineSize(lineWidth);
            }
            if (labels == null) {
                if (autopct == null) {
                    label = "";
                } else {
                    label = String.format(autopct, v * 100);
                }
            } else {
                label = labels.get(i);
                if (autopct != null) {
                    pct = String.format(autopct, v * 100);
                }
            }
            pgb.setCaption(label);
            Graphic graphic = new Graphic(aShape, pgb);
            gc.add(graphic);
            ls.addLegendBreak(pgb);

            //Label text
            if (!label.isEmpty()) {
                ChartText ps = new ChartText();
                ldx = dx + radius * labelDis * Math.cos(angle * Math.PI / 180);
                ldy = dy + radius * labelDis * Math.sin(angle * Math.PI / 180);
                ps.setPoint(ldx, ldy);
                ps.setText(label);
                ps.setFont(labelFont);
                ps.setColor(labelColor);
                if (angle > 90 && angle < 270) {
                    ps.setXAlign(XAlign.RIGHT);
                }
                if (angle > 180 && angle < 360) {
                    ps.setYAlign(YAlign.TOP);
                }
                if (angle == 0 || angle == 180) {
                    ps.setYAlign(YAlign.CENTER);
                } else if (angle == 90 || angle == 270) {
                    ps.setXAlign(XAlign.CENTER);
                }
                lgc.add(new Graphic(ps, new ColorBreak()));
            }

            //pct text
            if (pct != null) {
                ChartText ps = new ChartText();
                ldx = dx + radius * pctDis * Math.cos(angle * Math.PI / 180);
                ldy = dy + radius * pctDis * Math.sin(angle * Math.PI / 180);
                ps.setPoint(ldx, ldy);
                ps.setText(pct);
                ps.setFont(labelFont);
                ps.setColor(labelColor);
                ps.setXAlign(XAlign.CENTER);
                ps.setYAlign(YAlign.CENTER);
                pgc.add(new Graphic(ps, new ColorBreak()));
            }

            startAngle += sweepAngle;
            i++;
        }
        gc.setSingleLegend(false);
        gc.setLegendScheme(ls);
        gc.getLabelSet().setLabelFont(labelFont);
        gc.getLabelSet().setLabelColor(labelColor);
        dx = radius * 0.1;
        if (labels != null || autopct != null) {
            Extent ext = gc.getExtent().extend(dx, dx);
            gc.setExtent(ext);
        }

        if (pct == null) {
            if (lgc.isEmpty()) {
                return new GraphicCollection[]{gc};
            } else {
                return new GraphicCollection[]{gc, lgc};
            }
        } else {
            if (lgc.isEmpty()) {
                return new GraphicCollection[]{gc, pgc};
            } else {
                return new GraphicCollection[]{gc, lgc, pgc};
            }
        }
    }

    /**
     * Create box graphics
     *
     * @param xdata X data array list
     * @param positions Box position list
     * @param widths Box width list
     * @param showcaps Show caps or not
     * @param showfliers Show fliers or not
     * @param showmeans Show means or not
     * @param showmedians Show medians or not
     * @param boxBreak Box polygon break
     * @param medianBreak Meandian line break
     * @param whiskerBreak Whisker line break
     * @param capBreak Whisker cap line break
     * @param meanBreak Mean point break
     * @param flierBreak Flier point break
     * @return GraphicCollection
     */
    public static GraphicCollection createBox(List<Array> xdata, List<Number> positions, List<Number> widths,
            boolean showcaps, boolean showfliers, boolean showmeans, boolean showmedians, PolygonBreak boxBreak,
            ColorBreak medianBreak, PolylineBreak whiskerBreak, PolylineBreak capBreak,
            ColorBreak meanBreak, PointBreak flierBreak) {
        GraphicCollection gc = new GraphicCollection();
        int n = xdata.size();
        if (positions == null) {
            positions = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                positions.add(i + 1);
            }
        }
        if (widths == null) {
            widths = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                widths.add(0.5);
            }
        }
        double v, width;
        if (boxBreak == null) {
            boxBreak = new PolygonBreak();
            boxBreak.setDrawFill(false);
            boxBreak.setOutlineColor(Color.blue);
        }
        if (medianBreak == null) {
            medianBreak = new PolylineBreak();
            medianBreak.setColor(Color.red);
        }
        if (whiskerBreak == null) {
            whiskerBreak = new PolylineBreak();
            whiskerBreak.setColor(Color.black);
            whiskerBreak.setStyle(LineStyles.DASH);
        }
        if (capBreak == null) {
            capBreak = new PolylineBreak();
            capBreak.setColor(Color.black);
        }
        if (flierBreak == null) {
            flierBreak = new PointBreak();
            flierBreak.setStyle(PointStyle.PLUS);
        }
        if (meanBreak == null) {
            meanBreak = new PointBreak();
            ((PointBreak) meanBreak).setStyle(PointStyle.SQUARE);
            ((PointBreak) meanBreak).setColor(Color.red);
            ((PointBreak) meanBreak).setOutlineColor(Color.black);
        }

        for (int i = 0; i < n; i++) {
            Array a = xdata.get(i);
            if (Double.isNaN(ArrayMath.min(a).doubleValue())) {
                continue;
            }

            v = positions.get(i).doubleValue();
            width = widths.get(i).doubleValue();
            //Add box polygon
            double q1 = Statistics.quantile(a, 1);
            double q3 = Statistics.quantile(a, 3);
            double median = Statistics.quantile(a, 2);
            double mind = ArrayMath.getMinimum(a);
            double maxd = ArrayMath.getMaximum(a);
            double mino = q1 - (q3 - q1) * 1.5;
            double maxo = q3 + (q3 - q1) * 1.5;
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(v - width * 0.5, q1));
            pList.add(new Coordinate(v - width * 0.5, q3));
            pList.add(new Coordinate(v + width * 0.5, q3));
            pList.add(new Coordinate(v + width * 0.5, q1));
            pList.add(new Coordinate(v - width * 0.5, q1));
            MultiPolygon pgs = new MultiPolygon();
            pgs.setCoordinates(pList);
            gc.add(new Graphic(pgs, boxBreak));

            //Add meadian line
            if (showmedians) {
                if (medianBreak.getBreakType() == BreakTypes.POLYLINE_BREAK) {
                    pList = new ArrayList<>();
                    pList.add(new Coordinate(v - width * 0.5, median));
                    pList.add(new Coordinate(v + width * 0.5, median));
                    MultiLineString pls = new MultiLineString();
                    pls.setCoordinates(pList);
                    gc.add(new Graphic(pls, medianBreak));
                } else {
                    Point ps = new Point();
                    ps.setCoordinate(new Coordinate(v, median));
                    gc.add(new Graphic(ps, medianBreak));
                }
            }

            //Add low whisker line
            double min = Math.max(mino, mind);
            pList = new ArrayList<>();
            pList.add(new Coordinate(v, q1));
            pList.add(new Coordinate(v, min));
            MultiLineString pls = new MultiLineString();
            pls.setCoordinates(pList);
            gc.add(new Graphic(pls, whiskerBreak));
            //Add cap
            if (showcaps) {
                pList = new ArrayList<>();
                pList.add(new Coordinate(v - width * 0.25, min));
                pList.add(new Coordinate(v + width * 0.25, min));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                gc.add(new Graphic(pls, capBreak));
            }
            //Add low fliers
            if (showfliers) {
                if (mino > mind) {
                    for (int j = 0; j < a.getSize(); j++) {
                        if (a.getDouble(j) < mino) {
                            Point ps = new Point();
                            ps.setCoordinate(new Coordinate(v, a.getDouble(j)));
                            gc.add(new Graphic(ps, flierBreak));
                        }
                    }
                }
            }

            //Add high whisker line
            double max = Math.min(maxo, maxd);
            pList = new ArrayList<>();
            pList.add(new Coordinate(v, q3));
            pList.add(new Coordinate(v, max));
            pls = new MultiLineString();
            pls.setCoordinates(pList);
            gc.add(new Graphic(pls, whiskerBreak));
            //Add cap
            if (showcaps) {
                pList = new ArrayList<>();
                pList.add(new Coordinate(v - width * 0.25, max));
                pList.add(new Coordinate(v + width * 0.25, max));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                gc.add(new Graphic(pls, capBreak));
            }
            //Add high fliers
            if (showfliers) {
                if (maxo < maxd) {
                    for (int j = 0; j < a.getSize(); j++) {
                        if (a.getDouble(j) > maxo) {
                            Point ps = new Point();
                            ps.setCoordinate(new Coordinate(v, a.getDouble(j)));
                            gc.add(new Graphic(ps, flierBreak));
                        }
                    }
                }
            }

            //Add mean line
            if (showmeans) {
                double mean = ArrayMath.mean(a);
                if (meanBreak.getBreakType() == BreakTypes.POINT_BREAK) {
                    Point ps = new Point();
                    ps.setCoordinate(new Coordinate(v, mean));
                    gc.add(new Graphic(ps, meanBreak));
                } else {
                    pList = new ArrayList<>();
                    pList.add(new Coordinate(v - width * 0.5, mean));
                    pList.add(new Coordinate(v + width * 0.5, mean));
                    pls = new MultiLineString();
                    pls.setCoordinates(pList);
                    gc.add(new Graphic(pls, meanBreak));
                }
            }
        }
        gc.setSingleLegend(false);

        return gc;
    }

    /**
     * Create horizontal box graphics
     *
     * @param xdata X data array list
     * @param positions Box position list
     * @param widths Box width list
     * @param showcaps Show caps or not
     * @param showfliers Show fliers or not
     * @param showmeans Show means or not
     * @param showmedians Show medians or not
     * @param boxBreak Box polygon break
     * @param medianBreak Meandian line break
     * @param whiskerBreak Whisker line break
     * @param capBreak Whisker cap line break
     * @param meanBreak Mean point break
     * @param flierBreak Flier point break
     * @return GraphicCollection
     */
    public static GraphicCollection createHBox(List<Array> xdata, List<Number> positions, List<Number> widths,
                                              boolean showcaps, boolean showfliers, boolean showmeans, boolean showmedians, PolygonBreak boxBreak,
                                              ColorBreak medianBreak, PolylineBreak whiskerBreak, PolylineBreak capBreak,
                                              ColorBreak meanBreak, PointBreak flierBreak) {
        GraphicCollection gc = new GraphicCollection();
        int n = xdata.size();
        if (positions == null) {
            positions = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                positions.add(i + 1);
            }
        }
        if (widths == null) {
            widths = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                widths.add(0.5);
            }
        }
        double v, width;
        if (boxBreak == null) {
            boxBreak = new PolygonBreak();
            boxBreak.setDrawFill(false);
            boxBreak.setOutlineColor(Color.blue);
        }
        if (medianBreak == null) {
            medianBreak = new PolylineBreak();
            medianBreak.setColor(Color.red);
        }
        if (whiskerBreak == null) {
            whiskerBreak = new PolylineBreak();
            whiskerBreak.setColor(Color.black);
            whiskerBreak.setStyle(LineStyles.DASH);
        }
        if (capBreak == null) {
            capBreak = new PolylineBreak();
            capBreak.setColor(Color.black);
        }
        if (flierBreak == null) {
            flierBreak = new PointBreak();
            flierBreak.setStyle(PointStyle.PLUS);
        }
        if (meanBreak == null) {
            meanBreak = new PointBreak();
            ((PointBreak) meanBreak).setStyle(PointStyle.SQUARE);
            ((PointBreak) meanBreak).setColor(Color.red);
            ((PointBreak) meanBreak).setOutlineColor(Color.black);
        }

        for (int i = 0; i < n; i++) {
            Array a = xdata.get(i);
            if (Double.isNaN(ArrayMath.min(a).doubleValue())) {
                continue;
            }

            v = positions.get(i).doubleValue();
            width = widths.get(i).doubleValue();
            //Add box polygon
            double q1 = Statistics.quantile(a, 1);
            double q3 = Statistics.quantile(a, 3);
            double median = Statistics.quantile(a, 2);
            double mind = ArrayMath.getMinimum(a);
            double maxd = ArrayMath.getMaximum(a);
            double mino = q1 - (q3 - q1) * 1.5;
            double maxo = q3 + (q3 - q1) * 1.5;
            List<Coordinate> pList = new ArrayList<>();
            pList.add(new Coordinate(q1, v - width * 0.5));
            pList.add(new Coordinate(q3, v - width * 0.5));
            pList.add(new Coordinate(q3, v + width * 0.5));
            pList.add(new Coordinate(q1, v + width * 0.5));
            pList.add(new Coordinate(q1, v - width * 0.5));
            MultiPolygon pgs = new MultiPolygon();
            pgs.setCoordinates(pList);
            gc.add(new Graphic(pgs, boxBreak));

            //Add meadian line
            if (showmedians) {
                if (medianBreak.getBreakType() == BreakTypes.POLYLINE_BREAK) {
                    pList = new ArrayList<>();
                    pList.add(new Coordinate(median, v - width * 0.5));
                    pList.add(new Coordinate(median, v + width * 0.5));
                    MultiLineString pls = new MultiLineString();
                    pls.setCoordinates(pList);
                    gc.add(new Graphic(pls, medianBreak));
                } else {
                    Point ps = new Point();
                    ps.setCoordinate(new Coordinate(median, v));
                    gc.add(new Graphic(ps, medianBreak));
                }
            }

            //Add low whisker line
            double min = Math.max(mino, mind);
            pList = new ArrayList<>();
            pList.add(new Coordinate(q1, v));
            pList.add(new Coordinate(min, v));
            MultiLineString pls = new MultiLineString();
            pls.setCoordinates(pList);
            gc.add(new Graphic(pls, whiskerBreak));
            //Add cap
            if (showcaps) {
                pList = new ArrayList<>();
                pList.add(new Coordinate(min, v - width * 0.25));
                pList.add(new Coordinate(min, v + width * 0.25));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                gc.add(new Graphic(pls, capBreak));
            }
            //Add low fliers
            if (showfliers) {
                if (mino > mind) {
                    for (int j = 0; j < a.getSize(); j++) {
                        if (a.getDouble(j) < mino) {
                            Point ps = new Point();
                            ps.setCoordinate(new Coordinate(a.getDouble(j), v));
                            gc.add(new Graphic(ps, flierBreak));
                        }
                    }
                }
            }

            //Add high whisker line
            double max = Math.min(maxo, maxd);
            pList = new ArrayList<>();
            pList.add(new Coordinate(q3, v));
            pList.add(new Coordinate(max, v));
            pls = new MultiLineString();
            pls.setCoordinates(pList);
            gc.add(new Graphic(pls, whiskerBreak));
            //Add cap
            if (showcaps) {
                pList = new ArrayList<>();
                pList.add(new Coordinate(max, v - width * 0.25));
                pList.add(new Coordinate(max, v + width * 0.25));
                pls = new MultiLineString();
                pls.setCoordinates(pList);
                gc.add(new Graphic(pls, capBreak));
            }
            //Add high fliers
            if (showfliers) {
                if (maxo < maxd) {
                    for (int j = 0; j < a.getSize(); j++) {
                        if (a.getDouble(j) > maxo) {
                            Point ps = new Point();
                            ps.setCoordinate(new Coordinate(a.getDouble(j), v));
                            gc.add(new Graphic(ps, flierBreak));
                        }
                    }
                }
            }

            //Add mean line
            if (showmeans) {
                double mean = ArrayMath.mean(a);
                if (meanBreak.getBreakType() == BreakTypes.POINT_BREAK) {
                    Point ps = new Point();
                    ps.setCoordinate(new Coordinate(mean, v));
                    gc.add(new Graphic(ps, meanBreak));
                } else {
                    pList = new ArrayList<>();
                    pList.add(new Coordinate(mean, v - width * 0.5));
                    pList.add(new Coordinate(mean, v + width * 0.5));
                    pls = new MultiLineString();
                    pls.setCoordinates(pList);
                    gc.add(new Graphic(pls, meanBreak));
                }
            }
        }
        gc.setSingleLegend(false);

        return gc;
    }

    /**
     * Convert graphics from polar to cartesian coordinate
     *
     * @param graphics Graphics
     */
    public static void polarToCartesian(GraphicCollection graphics) {
        for (int m = 0; m < graphics.getNumGraphics(); m++) {
            Graphic graphic = graphics.get(m);
            for (int i = 0; i < graphic.getNumGraphics(); i++) {
                Graphic gg = graphic.getGraphicN(i);
                Geometry shape = gg.getGeometry();
                List<Coordinate> points = new ArrayList<>();
                for (Coordinate p : shape.getCoordinates()) {
                    double[] xy = MIMath.polarToCartesian(p.x, p.y);
                    points.add(new Coordinate(xy[0], xy[1]));
                }
                shape.setCoordinates(points);
            }
        }
        graphics.updateExtent();
    }

    /**
     * Convert graphics from polar to cartesian coordinate
     *
     * @param graphic Graphic
     */
    public static void polarToCartesian(Graphic graphic, double bottom) {
        if (graphic instanceof GraphicCollection) {
            polarToCartesian((GraphicCollection) graphic, bottom);
        } else {
            for (int i = 0; i < graphic.getNumGraphics(); i++) {
                Graphic gg = graphic.getGraphicN(i);
                Geometry shape = gg.getGeometry();
                List<Coordinate> points = new ArrayList<>();
                for (Coordinate p : shape.getCoordinates()) {
                    double[] xy = MIMath.polarToCartesian(p.x, p.y + bottom);
                    points.add(new Coordinate(xy[0], xy[1]));
                }
                shape.setCoordinates(points);
                gg.setGeometry(shape);
            }
        }
    }

    /**
     * Convert graphics from polar to cartesian coordinate
     *
     * @param graphics Graphics
     */
    public static void polarToCartesian(GraphicCollection graphics, double bottom) {
        for (int m = 0; m < graphics.getNumGraphics(); m++) {
            Graphic graphic = graphics.get(m);
            for (int i = 0; i < graphic.getNumGraphics(); i++) {
                Graphic gg = graphic.getGraphicN(i);
                Geometry shape = gg.getGeometry();
                List<Coordinate> points = new ArrayList<>();
                for (Coordinate p : shape.getCoordinates()) {
                    double[] xy = MIMath.polarToCartesian(p.x, p.y + bottom);
                    points.add(new Coordinate(xy[0], xy[1]));
                }
                shape.setCoordinates(points);
            }
        }
        graphics.updateExtent();
    }

    private static int findIndex(double[] values, double v) {
        int idx = -1;
        for (int i = 0; i < values.length; i++) {
            if (i == values.length - 1) {
                if (v == values[i]) {
                    idx = i;
                    break;
                }
            } else {
                if (v == values[i] || v < values[i + 1]) {
                    idx = i;
                    break;
                }
            }
        }

        return idx;
    }

    /**
     * Create surface graphic
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param ls Legend scheme
     * @return Surface graphic
     */
    public static QuadMeshGraphic surface(Array xa, Array ya, Array za, LegendScheme ls) {
        return surface(xa, ya, za, za, ls);
    }

    /**
     * Create surface graphic
     *
     * @param xa X coordinate array
     * @param ya Y coordinate array
     * @param za Z coordinate array
     * @param va Data array
     * @param ls Legend scheme
     * @return Surface graphic
     */
    public static QuadMeshGraphic surface(Array xa, Array ya, Array za, Array va, LegendScheme ls) {
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();
        va = va.copyIfView();

        QuadMeshGraphic surfaceGraphic = new QuadMeshGraphic();
        int[] shape = xa.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        int idx;
        float[] vertexPosition = new float[rowNum * colNum * 3];
        if (va.getRank() == 3) {
            float[] vertexColor = new float[rowNum * colNum * 4];
            Color color;
            Index index = va.getIndex();
            if (va.getDataType() == DataType.INT) {
                for (int i = 0; i < rowNum; i++) {
                    for (int j = 0; j < colNum; j++) {
                        idx = i * colNum + j;
                        vertexPosition[idx * 3] = xa.getFloat(idx);
                        vertexPosition[idx * 3 + 1] = ya.getFloat(idx);
                        vertexPosition[idx * 3 + 2] = za.getFloat(idx);
                        index.set0(i);
                        index.set1(j);
                        color = new Color(va.getInt(index.set2(0)), va.getInt(index.set2(1)), va.getInt(index.set2(2)));
                        System.arraycopy(color.getRGBComponents(null), 0, vertexColor, idx * 4, 4);
                    }
                }
            } else {
                for (int i = 0; i < rowNum; i++) {
                    for (int j = 0; j < colNum; j++) {
                        idx = i * colNum + j;
                        vertexPosition[idx * 3] = xa.getFloat(idx);
                        vertexPosition[idx * 3 + 1] = ya.getFloat(idx);
                        vertexPosition[idx * 3 + 2] = za.getFloat(idx);
                        index.set0(i);
                        index.set1(j);
                        color = new Color(va.getFloat(index.set2(0)), va.getFloat(index.set2(1)), va.getFloat(index.set2(2)));
                        System.arraycopy(color.getRGBComponents(null), 0, vertexColor, idx * 4, 4);
                    }
                }
            }
            surfaceGraphic.setVertexPosition(vertexPosition, rowNum);
            surfaceGraphic.setVertexColor(vertexColor);
            surfaceGraphic.setLegendScheme(ls);
        } else {
            float[] vertexValue = new float[rowNum * colNum];
            for (int i = 0; i < rowNum; i++) {
                for (int j = 0; j < colNum; j++) {
                    idx = i * colNum + j;
                    vertexValue[idx] = va.getFloat(idx);
                    vertexPosition[idx * 3] = xa.getFloat(idx);
                    vertexPosition[idx * 3 + 1] = ya.getFloat(idx);
                    vertexPosition[idx * 3 + 2] = za.getFloat(idx);
                }
            }
            surfaceGraphic.setVertexPosition(vertexPosition, rowNum);
            surfaceGraphic.setVertexValue(vertexValue);
            surfaceGraphic.setLegendScheme(ls);
        }
        return surfaceGraphic;
    }

    /**
     * Create surface graphic
     *
     * @param image         The image
     * @param extent        Then image extent
     * @param offset        Offset of z axis
     * @param xShift        X shift - to shift the graphics in x direction, normally
     *                      for map in 180 - 360 degree east
     * @param nLon Number of longitude
     * @param nLat Number of latitude
     * @return Graphics
     * @throws IOException
     */
    public static QuadMeshGraphic geoSurface(BufferedImage image, Extent extent, double offset, double xShift,
                                             int nLon, int nLat) throws IOException {
        Array lon = ArrayUtil.lineSpace(extent.minX + xShift, extent.maxX + xShift, nLon + 1, true);
        Array lat = ArrayUtil.lineSpace(extent.minY, extent.maxY, nLat + 1, true);
        lat = lat.flip(0).copy();
        Array[] lonlat = ArrayUtil.meshgrid(lon, lat);
        lon = lonlat[0];
        lat = lonlat[1];
        Array alt = ArrayUtil.zeros(lon.getShape(), DataType.FLOAT);
        alt = ArrayMath.add(alt, offset);
        LegendScheme ls = LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, Color.cyan, 1);
        ((PolygonBreak) ls.getLegendBreak(0)).setDrawOutline(false);
        ((PolygonBreak) ls.getLegendBreak(0)).setOutlineColor(Color.white);

        QuadMeshGraphic graphic = GraphicFactory.surface(lon, lat, alt, ls);
        graphic.setImage(image);

        return graphic;
    }

    /**
     * Create surface graphic
     *
     * @param image         The image
     * @param imageExtent   Then image extent
     * @param offset        Offset of z axis
     * @param xShift        X shift - to shift the graphics in x direction, normally
     *                      for map in 180 - 360 degree east
     * @param nLon Number of longitude
     * @param nLat Number of latitude
     * @param toProj Destination projection
     * @return Graphics
     * @throws IOException
     */
    public static QuadMeshGraphic geoSurface(BufferedImage image, Extent imageExtent, double offset, double xShift,
                                             int nLon, int nLat, ProjectionInfo toProj) throws IOException {
        Extent extent = (Extent) imageExtent.clone();
        double width = extent.getWidth();
        double height = extent.getHeight();
        float cutoff = toProj.getCutoff();
        double cLon = toProj.getCenterLon();
        boolean extentChanged = false;
        switch (toProj.getProjectionName()) {
            case Lambert_Conformal_Conic:
                if (extent.minY < cutoff) {
                    extent.minY = cutoff;
                    extentChanged = true;
                }
                break;
            case North_Polar_Stereographic_Azimuthal:
                if (extent.minY < cutoff) {
                    extent.minY = cutoff;
                    extentChanged = true;
                }
                break;
            case South_Polar_Stereographic_Azimuthal:
                if (extent.maxY > cutoff) {
                    extent.maxY = cutoff;
                    extentChanged = true;
                }
                break;
            case Mercator:
                if (extent.maxY > cutoff) {
                    extent.maxY = cutoff;
                    extentChanged = true;
                }
                if (extent.minY < -cutoff) {
                    extent.minY = -cutoff;
                    extentChanged = true;
                }
                break;
        }

        if (cLon != 0) {
            extent.minX = cLon - 180 + 0.1;
            extent.maxX = cLon + 180 - 0.1;
            extentChanged = true;
        }

        if (extentChanged) {
            int x = (int) ((extent.minX - imageExtent.minX) / width * image.getWidth());
            int y = (int) ((imageExtent.maxY - extent.maxY) / height * image.getHeight());
            int w = (int) (extent.getWidth() / imageExtent.getWidth() * image.getWidth());
            int h = (int) (extent.getHeight() / imageExtent.getHeight() * image.getHeight());
            BufferedImage nImage = new BufferedImage(w, h, image.getType());
            if (cLon == 0) {
                int[] rgb = new int[w * h];
                rgb = image.getRGB(x, y, w, h, rgb, 0, w);
                nImage.setRGB(0, 0, w, h, rgb, 0, w);
            }
            else {
                if (cLon > 0) {
                    int w1 = (int) ((imageExtent.maxX - extent.minX) / extent.getWidth() * w);
                    int[] rgb1 = new int[w1 * h];
                    rgb1 = image.getRGB(x, y, w1, h, rgb1, 0, w1);
                    int[] rgb2 = new int[(w - w1) * h];
                    rgb2 = image.getRGB(0, y, w - w1, h, rgb2, 0, w - w1);
                    nImage.setRGB(0, 0, w1, h, rgb1, 0, w1);
                    nImage.setRGB(w1, 0, w - w1, h, rgb2, 0, w - w1);
                } else {
                    int w1 = (int) ((extent.maxX - imageExtent.minX) / extent.getWidth() * w);
                    int[] rgb1 = new int[w1 * h];
                    rgb1 = image.getRGB(x, y, w1, h, rgb1, 0, w1);
                    int[] rgb2 = new int[(w - w1) * h];
                    rgb2 = image.getRGB(x + w1, y, w - w1, h, rgb2, 0, w - w1);
                    nImage.setRGB(w - w1, 0, w1, h, rgb1, 0, w1);
                    nImage.setRGB(0, 0, w - w1, h, rgb2, 0, w - w1);
                }
            }
            image = nImage;
        }

        Array lon = ArrayUtil.lineSpace(extent.minX + xShift, extent.maxX + xShift, nLon + 1, true);
        Array lat = ArrayUtil.lineSpace(extent.minY, extent.maxY, nLat + 1, true);
        lat = lat.flip(0).copy();
        Array[] lonlat = ArrayUtil.meshgrid(lon, lat);
        lon = lonlat[0];
        lat = lonlat[1];
        Array alt = ArrayUtil.zeros(lon.getShape(), DataType.FLOAT);
        alt = ArrayMath.add(alt, offset);
        LegendScheme ls = LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, Color.cyan, 1);
        ((PolygonBreak) ls.getLegendBreak(0)).setDrawOutline(false);
        ((PolygonBreak) ls.getLegendBreak(0)).setOutlineColor(Color.white);

        QuadMeshGraphic graphic = GraphicFactory.surface(lon, lat, alt, ls);
        graphic.setImage(image);

        return graphic;
    }

    /**
     * Create surface graphic
     *
     * @param image         The image
     * @param imageExtent   Then image extent
     * @param offset        Offset of z axis
     * @param xShift        X shift - to shift the graphics in x direction, normally
     *                      for map in 180 - 360 degree east
     * @param nLon Number of longitude
     * @param nLat Number of latitude
     * @param toProj Destination projection
     * @param limits Image extent limitations
     * @return Graphics
     * @throws IOException
     */
    public static QuadMeshGraphic geoSurface(BufferedImage image, Extent imageExtent, double offset, double xShift,
                                             int nLon, int nLat, ProjectionInfo toProj, List<Number> limits) throws IOException {
        Extent extent = new Extent(limits.get(0).doubleValue(), limits.get(1).doubleValue(),
                limits.get(2).doubleValue(), limits.get(3).doubleValue());
        double width = imageExtent.getWidth();
        double height = imageExtent.getHeight();

        int x = (int) ((extent.minX - imageExtent.minX) / width * image.getWidth());
        int y = (int) ((imageExtent.maxY - extent.maxY) / height * image.getHeight());
        int w = (int)(extent.getWidth() / imageExtent.getWidth() * image.getWidth());
        int h = (int)(extent.getHeight() / imageExtent.getHeight() * image.getHeight());
        BufferedImage nImage = new BufferedImage(w, h, image.getType());
        Graphics2D g2 = nImage.createGraphics();
        g2.drawImage(image.getSubimage(x, y, w, h), 0, 0, null);
        image = nImage;

        Array lon = ArrayUtil.lineSpace(extent.minX + xShift, extent.maxX + xShift, nLon + 1, true);
        Array lat = ArrayUtil.lineSpace(extent.minY, extent.maxY, nLat + 1, true);
        lat = lat.flip(0).copy();
        Array[] lonlat = ArrayUtil.meshgrid(lon, lat);
        lon = lonlat[0];
        lat = lonlat[1];
        Array alt = ArrayUtil.zeros(lon.getShape(), DataType.FLOAT);
        alt = ArrayMath.add(alt, offset);
        LegendScheme ls = LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, Color.cyan, 1);
        ((PolygonBreak) ls.getLegendBreak(0)).setDrawOutline(false);
        ((PolygonBreak) ls.getLegendBreak(0)).setOutlineColor(Color.white);

        QuadMeshGraphic graphic = GraphicFactory.surface(lon, lat, alt, ls);
        graphic.setImage(image);

        return graphic;
    }

    /**
     * Create slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice list
     * @param ySlice Y slice list
     * @param zSlice Z slice list
     * @param ls     Legend scheme
     * @return Surface graphics
     */
    public static List<QuadMeshGraphic> slice(Array data, Array xa, Array ya, Array za, List<Number> xSlice,
                                              List<Number> ySlice, List<Number> zSlice, LegendScheme ls) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        List<QuadMeshGraphic> sgs = new ArrayList<>();

        int dim1, dim2;
        float x, y, z;
        int idx;

        //Z slices
        dim1 = (int) ya.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < zSlice.size(); s++) {
            z = zSlice.get(s).floatValue();
            Array r;
            if (za.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 0, za, z);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    y = ya.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        x = xa.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setLegendScheme(ls);
                sgs.add(graphic);
            }
        }

        //X slices
        dim1 = (int) za.getSize();
        dim2 = (int) ya.getSize();
        for (int s = 0; s < xSlice.size(); s++) {
            x = xSlice.get(s).floatValue();
            Array r;
            if (xa.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 2, xa, x);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    z = za.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        y = ya.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setLegendScheme(ls);
                sgs.add(graphic);
            }
        }

        //Y slices
        dim1 = (int) za.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < ySlice.size(); s++) {
            y = ySlice.get(s).floatValue();
            Array r;
            if (ya.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 1, ya, y);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    z = za.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        x = xa.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setLegendScheme(ls);
                sgs.add(graphic);
            }
        }

        return sgs;
    }

    /**
     * Create slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice list
     * @param ySlice Y slice list
     * @param zSlice Z slice list
     * @param transferFunction Transfer function
     * @return Surface graphics
     */
    public static List<QuadMeshGraphic> slice(Array data, Array xa, Array ya, Array za, List<Number> xSlice,
                                              List<Number> ySlice, List<Number> zSlice, TransferFunction transferFunction) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        List<QuadMeshGraphic> sgs = new ArrayList<>();

        int dim1, dim2;
        float x, y, z;
        int idx;

        //Z slices
        dim1 = (int) ya.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < zSlice.size(); s++) {
            z = zSlice.get(s).floatValue();
            Array r;
            if (za.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 0, za, z);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    y = ya.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        x = xa.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setTransferFunction(transferFunction);
                sgs.add(graphic);
            }
        }

        //X slices
        dim1 = (int) za.getSize();
        dim2 = (int) ya.getSize();
        for (int s = 0; s < xSlice.size(); s++) {
            x = xSlice.get(s).floatValue();
            Array r;
            if (xa.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 2, xa, x);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    z = za.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        y = ya.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setTransferFunction(transferFunction);
                sgs.add(graphic);
            }
        }

        //Y slices
        dim1 = (int) za.getSize();
        dim2 = (int) xa.getSize();
        for (int s = 0; s < ySlice.size(); s++) {
            y = ySlice.get(s).floatValue();
            Array r;
            if (ya.getSize() <= 1 && data.getRank() == 2) {
                r = data;
            } else {
                r = ArrayUtil.slice(data, 1, ya, y);
            }
            if (r != null) {
                Index index = r.getIndex();
                QuadMeshGraphic graphic = new QuadMeshGraphic();
                float[] vertexPosition = new float[dim1 * dim2 * 3];
                float[] vertexValue = new float[dim1 * dim2];
                for (int i = 0; i < dim1; i++) {
                    z = za.getFloat(i);
                    for (int j = 0; j < dim2; j++) {
                        x = xa.getFloat(j);
                        idx = i * dim2 +j;
                        vertexValue[idx] = r.getFloat(index.set(i, j));
                        idx = idx * 3;
                        vertexPosition[idx] = x;
                        vertexPosition[idx+1] = y;
                        vertexPosition[idx+2] = z;
                    }
                }
                graphic.setVertexPosition(vertexPosition, dim1);
                graphic.setVertexValue(vertexValue);
                graphic.setTransferFunction(transferFunction);
                sgs.add(graphic);
            }
        }

        return sgs;
    }

    /**
     * Create xy slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xySlice XY slice list - [x1,y1,x2,y2]
     * @param ls     Legend scheme
     * @param method Interpolation method - nearest or linear
     * @return Surface graphics
     */
    public static QuadMeshGraphic slice(Array data, Array xa, Array ya, Array za, List<Number> xySlice,
                                        LegendScheme ls, InterpolationMethod method) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        Array[] rxy = InterpUtil.sliceXY(xa, ya, za, data, xySlice, method);
        Array r = rxy[0];
        Array x2d = rxy[4];
        Array y2d = rxy[5];
        Array z2d = rxy[6];
        QuadMeshGraphic graphic = new QuadMeshGraphic();
        int[] shape = r.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        int idx;
        float[] vertexPosition = new float[rowNum * colNum * 3];
        float[] vertexValue = new float[rowNum * colNum];
        for (int i = 0; i < vertexValue.length; i++) {
            idx = i * 3;
            vertexPosition[idx] = x2d.getFloat(i);
            vertexPosition[idx+1] = y2d.getFloat(i);
            vertexPosition[idx+2] = z2d.getFloat(i);
            vertexValue[i] = r.getFloat(i);
        }

        graphic.setVertexPosition(vertexPosition, rowNum);
        graphic.setVertexValue(vertexValue);
        graphic.setLegendScheme(ls);

        return graphic;
    }

    /**
     * Create slice graphics
     *
     * @param data   Data array - 3D
     * @param xa     X coordinate array - 1D
     * @param ya     Y coordinate array - 1D
     * @param za     Z coordinate array - 1D
     * @param xSlice X slice list
     * @param ySlice Y slice list
     * @param zSlice Z slice list
     * @param ls     Legend scheme
     * @return Surface graphics
     */
    public static List<QuadMeshGraphic> slice(Array data, Array xa, Array ya, Array za, Array xSlice,
                                              Array ySlice, Array zSlice, LegendScheme ls) throws InvalidRangeException {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();
        xSlice = xSlice.copyIfView();
        ySlice = ySlice.copyIfView();
        zSlice = zSlice.copyIfView();

        List<QuadMeshGraphic> sgs = new ArrayList<>();

        RectNearestInterpolator3D interpolator3D = new RectNearestInterpolator3D(xa, ya, za, data);
        Array r = interpolator3D.interpolate(xSlice, ySlice, zSlice);
        QuadMeshGraphic graphic = new QuadMeshGraphic();
        int[] shape = r.getShape();
        int colNum = shape[1];
        int rowNum = shape[0];
        int idx;
        float[] vertexPosition = new float[rowNum * colNum * 3];
        float[] vertexValue = new float[rowNum * colNum];
        for (int i = 0; i < vertexValue.length; i++) {
            idx = i * 3;
            vertexPosition[idx] = xSlice.getFloat(i);
            vertexPosition[idx+1] = ySlice.getFloat(i);
            vertexPosition[idx+2] = zSlice.getFloat(i);
            vertexValue[i] = r.getFloat(i);
        }

        graphic.setVertexPosition(vertexPosition, rowNum);
        graphic.setVertexValue(vertexValue);
        graphic.setLegendScheme(ls);
        sgs.add(graphic);

        return sgs;
    }

    /**
     * Create isosurface graphics
     *
     * @param data     3d data array
     * @param x        X coordinates
     * @param y        Y coordinates
     * @param z        Z coordinates
     * @param isoLevel iso level
     * @param ls       Legend scheme
     * @return Graphics
     */
    public static TriMeshGraphic isosurface(Array data, Array x, Array y, Array z,
                                            float isoLevel, LegendScheme ls) {
        x = x.copyIfView();
        y = y.copyIfView();
        z = z.copyIfView();
        data = data.copyIfView();

        List<float[]> vertices = MarchingCubes.marchingCubes(data, x, y, z, isoLevel);

        int nVertex = vertices.size();
        float[] vertexData = new float[nVertex * 3];
        int pos = 0;
        for (int i = 0; i < vertices.size(); i++) {
            System.arraycopy(vertices.get(i), 0, vertexData, pos, 3);
            pos += 3;
        }

        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(vertexData);
        meshGraphic.setLegendScheme(ls);

        return meshGraphic;
    }

    /**
     * Create isosurface graphics
     *
     * @param data     3d data array
     * @param x        X coordinates
     * @param y        Y coordinates
     * @param z        Z coordinates
     * @param isoLevel iso level
     * @param ls       Legend scheme
     * @param nThreads Thread number
     * @return Graphics
     */
    public static TriMeshGraphic isosurface(final Array data, final Array x, final Array y, final Array z,
                                            final float isoLevel, LegendScheme ls, int nThreads) {
        // TIMER
        ArrayList<Thread> threads = new ArrayList<>();
        final ArrayList<ArrayList<float[]>> results = new ArrayList<>();

        // Thread work distribution
        int nz = (int) z.getSize();
        int remainder = nz % nThreads;
        int segment = nz / nThreads;

        // Z axis offset for vertice position calculation
        int zAxisOffset = 0;

        for (int i = 0; i < nThreads; i++) {
            // Distribute remainder among first (remainder) threads
            int segmentSize = (remainder-- > 0) ? segment + 1 : segment;

            // Padding needs to be added to correctly close the gaps between segments
            final int paddedSegmentSize = (i != nThreads - 1) ? segmentSize + 1 : segmentSize;

            // Finished callback
            final CallbackMC callback = new CallbackMC() {
                @Override
                public void run() {
                    results.add(getVertices());
                }
            };

            // Java...
            final int finalZAxisOffset = zAxisOffset;

            // Start the thread
            Thread t = new Thread() {
                public void run() {
                    MarchingCubes.marchingCubes(data, x, y, z, isoLevel, paddedSegmentSize, finalZAxisOffset, callback);
                }
            };

            threads.add(t);
            t.start();

            // Correct offsets for next iteration
            zAxisOffset += segmentSize;
        }

        // Join the threads
        for (int i = 0; i < threads.size(); i++) {
            try {
                threads.get(i).join();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }

        int nVertex = 0;
        for (List<float[]> vertices : results) {
            nVertex += vertices.size();
        }
        float[] vertexData = new float[nVertex * 3];
        int pos = 0;
        for (List<float[]> vertices : results) {
            for (int i = 0; i < vertices.size(); i++) {
                System.arraycopy(vertices.get(i), 0, vertexData, pos, 3);
                pos += 3;
            }
        }

        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(vertexData);
        meshGraphic.setLegendScheme(ls);

        return meshGraphic;
    }

    /**
     * Create isosurface graphics
     *
     * @param data     3d data array
     * @param x        X coordinates
     * @param y        Y coordinates
     * @param z        Z coordinates
     * @param isoLevel iso level
     * @param cData    Color data array
     * @param ls       Legend scheme
     * @param nThreads Thread number
     * @return Graphics
     */
    public static TriMeshGraphic isosurface(final Array data, final Array x, final Array y, final Array z,
                                            final float isoLevel, final Array cData, LegendScheme ls, int nThreads) {
        // TIMER
        ArrayList<Thread> threads = new ArrayList<>();
        final ArrayList<ArrayList<float[]>> results = new ArrayList<>();

        // Thread work distribution
        int nz = (int) z.getSize();
        int remainder = nz % nThreads;
        int segment = nz / nThreads;

        // Z axis offset for vertice position calculation
        int zAxisOffset = 0;

        for (int i = 0; i < nThreads; i++) {
            // Distribute remainder among first (remainder) threads
            int segmentSize = (remainder-- > 0) ? segment + 1 : segment;

            // Padding needs to be added to correctly close the gaps between segments
            final int paddedSegmentSize = (i != nThreads - 1) ? segmentSize + 1 : segmentSize;

            // Finished callback
            final CallbackMC callback = new CallbackMC() {
                @Override
                public void run() {
                    results.add(getVertices());
                }
            };

            // Java...
            final int finalZAxisOffset = zAxisOffset;

            // Start the thread
            Thread t = new Thread() {
                public void run() {
                    MarchingCubes.marchingCubes(data, x, y, z, isoLevel, paddedSegmentSize, finalZAxisOffset, callback);
                }
            };

            threads.add(t);
            t.start();

            // Correct offsets for next iteration
            zAxisOffset += segmentSize;
        }

        // Join the threads
        for (int i = 0; i < threads.size(); i++) {
            try {
                threads.get(i).join();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }

        int nVertex = 0;
        for (List<float[]> vertices : results) {
            nVertex += vertices.size();
        }
        float[] vertexData = new float[nVertex * 3];
        int pos = 0;
        for (List<float[]> vertices : results) {
            for (int i = 0; i < vertices.size(); i++) {
                System.arraycopy(vertices.get(i), 0, vertexData, pos, 3);
                pos += 3;
            }
        }

        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(vertexData, cData, x, y, z);
        meshGraphic.setLegendScheme(ls);

        return meshGraphic;
    }

    /**
     * Create isosurface graphics
     *
     * @param data     3d data array
     * @param x        X coordinates
     * @param y        Y coordinates
     * @param z        Z coordinates
     * @param isoLevel iso level
     * @param cData    Color data array
     * @param ls       Legend scheme
     * @param nThreads Thread number
     * @return Graphics
     */
    public static TriMeshGraphic isosurface(final Array data, final Array x, final Array y, final Array z,
                                            final float isoLevel, final Array cData,
                                            TransferFunction transferFunction, int nThreads) {
        // TIMER
        ArrayList<Thread> threads = new ArrayList<>();
        final ArrayList<ArrayList<float[]>> results = new ArrayList<>();

        // Thread work distribution
        int nz = (int) z.getSize();
        int remainder = nz % nThreads;
        int segment = nz / nThreads;

        // Z axis offset for vertices position calculation
        int zAxisOffset = 0;

        for (int i = 0; i < nThreads; i++) {
            // Distribute remainder among first (remainder) threads
            int segmentSize = (remainder-- > 0) ? segment + 1 : segment;

            // Padding needs to be added to correctly close the gaps between segments
            final int paddedSegmentSize = (i != nThreads - 1) ? segmentSize + 1 : segmentSize;

            // Finished callback
            final CallbackMC callback = new CallbackMC() {
                @Override
                public void run() {
                    results.add(getVertices());
                }
            };

            // Java...
            final int finalZAxisOffset = zAxisOffset;

            // Start the thread
            Thread t = new Thread() {
                public void run() {
                    MarchingCubes.marchingCubes(data, x, y, z, isoLevel, paddedSegmentSize, finalZAxisOffset, callback);
                }
            };

            threads.add(t);
            t.start();

            // Correct offsets for next iteration
            zAxisOffset += segmentSize;
        }

        // Join the threads
        for (int i = 0; i < threads.size(); i++) {
            try {
                threads.get(i).join();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }

        int nVertex = 0;
        for (List<float[]> vertices : results) {
            nVertex += vertices.size();
        }
        float[] vertexData = new float[nVertex * 3];
        int pos = 0;
        for (List<float[]> vertices : results) {
            for (int i = 0; i < vertices.size(); i++) {
                System.arraycopy(vertices.get(i), 0, vertexData, pos, 3);
                pos += 3;
            }
        }

        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(vertexData, cData, x, y, z);
        meshGraphic.setTransferFunction(transferFunction);

        return meshGraphic;
    }

    /**
     * Create triangle mesh graphic
     *
     * @param faceIndices Vertex indices array
     * @param x X coordinates array
     * @param y Y coordinates array
     * @param z Z coordinates array
     * @param ls Legend scheme
     * @return
     */
    public static TriMeshGraphic triSurface(Array faceIndices, Array x, Array y,
                                            Array z, LegendScheme ls) {
        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(faceIndices, x, y, z);
        meshGraphic.setLegendScheme(ls);

        return meshGraphic;
    }

    /**
     * Create triangle mesh graphic
     *
     * @param faceIndices Vertex indices array
     * @param x X coordinates array
     * @param y Y coordinates array
     * @param z Z coordinates array
     * @param normal Normal array
     * @param ls Legend scheme
     * @return
     */
    public static TriMeshGraphic triSurface(Array faceIndices, Array x, Array y,
                                            Array z, Array normal, LegendScheme ls) {
        if (normal == null) {
            return triSurface(faceIndices, x, y, z, ls);
        }

        TriMeshGraphic meshGraphic = new TriMeshGraphic();
        meshGraphic.setTriangles(faceIndices, x, y, z, normal);
        meshGraphic.setLegendScheme(ls);

        return meshGraphic;
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param colorMap ColorMap
     * @param vMin Min value
     * @param vMax Max value
     * @param alphaMin Min alpha
     * @param alphaMax Max alpha
     * @return Particles
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za, ColorMap colorMap,
                                           double vMin, double vMax, float alphaMin, float alphaMax) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        VolumeGraphic graphics = new VolumeGraphic(data, colorMap, vMin, vMax);
        graphics.setAlphaMin(alphaMin);
        graphics.setAlphaMax(alphaMax);
        graphics.updateColors();

        Extent extent3D = new Extent();
        extent3D.minX = xa.getDouble(0);
        extent3D.maxX = xa.getDouble((int) xa.getSize() - 1);
        extent3D.minY = ya.getDouble(0);
        extent3D.maxY = ya.getDouble((int) ya.getSize() - 1);
        extent3D.minZ = za.getDouble(0);
        extent3D.maxZ = za.getDouble((int) za.getSize() - 1);
        graphics.setExtent(extent3D);

        return graphics;
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param colorMap ColorMap
     * @param alphaMin Min alpha
     * @param alphaMax Max alpha
     * @return Particles
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za, ColorMap colorMap,
                                           Normalize norm, float alphaMin, float alphaMax) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        VolumeGraphic graphics = new VolumeGraphic(data, colorMap, norm);
        graphics.setAlphaMin(alphaMin);
        graphics.setAlphaMax(alphaMax);
        graphics.updateColors();

        Extent extent3D = new Extent();
        extent3D.minX = xa.getDouble(0);
        extent3D.maxX = xa.getDouble((int) xa.getSize() - 1);
        extent3D.minY = ya.getDouble(0);
        extent3D.maxY = ya.getDouble((int) ya.getSize() - 1);
        extent3D.minZ = za.getDouble(0);
        extent3D.maxZ = za.getDouble((int) za.getSize() - 1);
        graphics.setExtent(extent3D);

        return graphics;
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param colorMap ColorMap
     * @param norm Normalize
     * @param opacityNodes Opacity nodes
     * @param opacityLevels Opacity levels
     * @return Volume graphics
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za, ColorMap colorMap,
                                           Normalize norm, List<Number> opacityNodes, List<Number> opacityLevels) {
        OpacityTransferFunction opacityTransferFunction = new OpacityTransferFunction(opacityNodes, opacityLevels, norm);
        return volume(data, xa, ya, za, colorMap, norm, opacityTransferFunction);
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param transferFunction Transfer function
     * @return Volume graphics
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za,
                                           TransferFunction transferFunction) {
        return volume(data, xa, ya, za, transferFunction.getColorMap(), transferFunction.getNormalize(),
                transferFunction.getOpacityTransferFunction());
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param colorMap ColorMap
     * @param norm Normalize
     * @param opacityTransferFunction Opacity transfer function
     * @return Volume graphics
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za, ColorMap colorMap,
                                           Normalize norm, OpacityTransferFunction opacityTransferFunction) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        VolumeGraphic graphics = new VolumeGraphic(data, colorMap, norm);
        graphics.setOpacityTransferFunction(opacityTransferFunction);
        graphics.updateColors();

        Extent extent3D = new Extent();
        extent3D.minX = xa.getDouble(0);
        extent3D.maxX = xa.getDouble((int) xa.getSize() - 1);
        extent3D.minY = ya.getDouble(0);
        extent3D.maxY = ya.getDouble((int) ya.getSize() - 1);
        extent3D.minZ = za.getDouble(0);
        extent3D.maxZ = za.getDouble((int) za.getSize() - 1);
        graphics.setExtent(extent3D);

        return graphics;
    }

    /**
     * Create volume graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param ls       LegendScheme
     * @param alphaMin Min alpha
     * @param alphaMax Max alpha
     * @return Particles
     */
    public static GraphicCollection volume(Array data, Array xa, Array ya, Array za, LegendScheme ls,
                                           float alphaMin, float alphaMax) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        VolumeGraphic graphics = new VolumeGraphic(data, ls);
        graphics.setAlphaMin(alphaMin);
        graphics.setAlphaMax(alphaMax);
        graphics.updateColors();

        Extent extent3D = new Extent();
        extent3D.minX = xa.getDouble(0);
        extent3D.maxX = xa.getDouble((int) xa.getSize() - 1);
        extent3D.minY = ya.getDouble(0);
        extent3D.maxY = ya.getDouble((int) ya.getSize() - 1);
        extent3D.minZ = za.getDouble(0);
        extent3D.maxZ = za.getDouble((int) za.getSize() - 1);
        graphics.setExtent(extent3D);

        return graphics;
    }

    /**
     * Create particle graphics
     *
     * @param data     3d data array
     * @param xa       X coordinates
     * @param ya       Y coordinates
     * @param za       Z coordinates
     * @param ls       LegendScheme
     * @param alphaMin Min alpha
     * @param alphaMax Max alpha
     * @param density  Point density
     * @return Particles
     */
    public static GraphicCollection particles(Array data, Array xa, Array ya, Array za, LegendScheme ls,
                                              float alphaMin, float alphaMax, int density) {
        data = data.copyIfView();
        xa = xa.copyIfView();
        ya = ya.copyIfView();
        za = za.copyIfView();

        ParticleGraphics graphics = new ParticleGraphics();
        ParticleGraphics.Particle particle;
        Random random = new Random();
        float dx = xa.getFloat(1) - xa.getFloat(0);
        float dy = ya.getFloat(1) - ya.getFloat(0);
        float dz = za.getFloat(1) - za.getFloat(0);
        int n = ls.getBreakNum();
        float[] alphas = new float[n];
        float dd = (alphaMax - alphaMin) / (n - 1);
        for (int i = 0; i < n; i++) {
            alphas[i] = alphaMin + i * dd;
        }
        double v;
        ColorBreak cb;
        float[] rgba;
        int level;
        double vMin = ls.getMinValue();
        double vMax = ls.getMaxValue();
        Index index = data.getIndex();
        if (za.getRank() == 1) {
            for (int i = 0; i < za.getSize(); i++) {
                for (int j = 0; j < ya.getSize(); j++) {
                    for (int k = 0; k < xa.getSize(); k++) {
                        index.set(i, j, k);
                        v = data.getDouble(index);
                        if (Double.isNaN(v)) {
                            continue;
                        }
                        if (v < vMin || v > vMax) {
                            continue;
                        }
                        level = ls.legendBreakIndex(v);
                        if (level >= 0) {
                            cb = ls.getLegendBreak(level);
                            rgba = cb.getColor().getRGBComponents(null);
                            rgba[3] = alphas[level];
                            for (int l = 0; l <= level * density; l++) {
                                particle = new ParticleGraphics.Particle();
                                particle.x = xa.getFloat(k) + (random.nextFloat() - 0.5f) * dx * 2;
                                particle.y = ya.getFloat(j) + (random.nextFloat() - 0.5f) * dy * 2;
                                particle.z = za.getFloat(i) + (random.nextFloat() - 0.5f) * dz * 2;
                                particle.rgba = rgba;
                                graphics.addParticle(level, particle);
                            }
                        }
                    }
                }
            }
        } else {
            int zn = za.getShape()[0];
            Index zIndex = za.getIndex();
            float z;
            for (int i = 0; i < zn; i++) {
                for (int j = 0; j < ya.getSize(); j++) {
                    for (int k = 0; k < xa.getSize(); k++) {
                        index.set(i, j, k);
                        v = data.getDouble(index);
                        if (Double.isNaN(v)) {
                            continue;
                        }
                        if (v < vMin || v > vMax) {
                            continue;
                        }
                        level = ls.legendBreakIndex(v);
                        zIndex.set(i, j, k);
                        z = za.getFloat(zIndex);
                        if (i == 0)
                            zIndex.set(1, j, k);
                        else
                            zIndex.set(i - 1, j, k);
                        dz = Math.abs(z - za.getFloat(zIndex));
                        if (level >= 0) {
                            cb = ls.getLegendBreak(level);
                            rgba = cb.getColor().getRGBComponents(null);
                            rgba[3] = alphas[level];
                            for (int l = 0; l <= level * density; l++) {
                                particle = new ParticleGraphics.Particle();
                                particle.x = xa.getFloat(k) + (random.nextFloat() - 0.5f) * dx * 2;
                                particle.y = ya.getFloat(j) + (random.nextFloat() - 0.5f) * dy * 2;
                                particle.z = z + (random.nextFloat() - 0.5f) * dz * 2;
                                particle.rgba = rgba;
                                graphics.addParticle(level, particle);
                            }
                        }
                    }
                }
            }
        }

        Extent extent3D = new Extent();
        extent3D.minX = xa.getDouble(0);
        extent3D.maxX = xa.getDouble((int) xa.getSize() - 1);
        extent3D.minY = ya.getDouble(0);
        extent3D.maxY = ya.getDouble((int) ya.getSize() - 1);
        extent3D.minZ = za.getDouble(0);
        extent3D.maxZ = za.getDouble((int) za.getSize() - 1);
        graphics.setExtent(extent3D);
        graphics.setLegendScheme(ls);

        return graphics;
    }


    /**
     * Get a polygon break for a value. Values outside the legend scheme range
     * use the under/over break when the scheme is extended.
     *
     * @param ls Legend scheme
     * @param v Value
     * @return Polygon break or null
     */
    private static PolygonBreak getPolygonBreak(LegendScheme ls, double v) {
        if (ls.getLegendType() == LegendType.UNIQUE_VALUE) {
            //Unique value breaks have start == end (e.g. levels 1 and 2 built
            //from a color list), so the interval lookup fails - match the
            //level value exactly, else use the nearest lower break.
            ColorBreak nearest = null;
            for (ColorBreak cb : ls.getLegendBreaks()) {
                double start = Double.parseDouble(cb.getStartValue().toString());
                if (MIMath.doubleEquals(v, start)) {
                    return (PolygonBreak) cb;
                }
                if (start <= v) {
                    nearest = cb;
                }
            }
            return nearest == null ? null : (PolygonBreak) nearest;
        }
        ColorBreak cb = ls.findLegendBreak(v);
        if (cb != null) {
            return (PolygonBreak) cb;
        }
        java.util.List<ColorBreak> breaks = ls.getLegendBreaks();
        if (breaks.isEmpty()) {
            return null;
        }
        double first = Double.parseDouble(breaks.get(0).getStartValue().toString());
        double last = Double.parseDouble(breaks.get(breaks.size() - 1).getEndValue().toString());
        ExtendType et = ls.getExtendType();
        if (v < first && (et == ExtendType.MIN || et == ExtendType.BOTH)) {
            return (PolygonBreak) breaks.get(0);
        }
        if (v > last && (et == ExtendType.MAX || et == ExtendType.BOTH)) {
            return (PolygonBreak) breaks.get(breaks.size() - 1);
        }
        return null;
    }

}
