/* Copyright 2012 Yaqiang Wang,
 * yaqiang.wang@gmail.com
 * 
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation; either version 2.1 of the License, or (at
 * your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU Lesser
 * General Public License for more details.
 */
package org.meteoinfo.projection;

import org.meteoinfo.geometry.*;
import org.meteoinfo.geometry.geoprocess.GeoComputation;
import org.meteoinfo.geometry.special.*;
import org.meteoinfo.ndarray.Array;
import org.meteoinfo.ndarray.math.ArrayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 *
 * @author Yaqiang Wang
 */
public class ProjectionUtil {

    /**
     * Get global extent of a projection
     *
     * @param toProj To projection
     * @return Extent
     */
    public static Extent getProjectionGlobalExtent(ProjectionInfo toProj) {
        ProjectionInfo fromProj = KnownCoordinateSystems.geographic.world.WGS1984;
        double x, y, minX = Double.NaN, minY = Double.NaN, maxX = Double.NaN, maxY = Double.NaN;
        int si = -90;
        int ei = 90;
        switch (toProj.getProjectionName()) {
            case Lambert_Conformal_Conic:
                si = -80;
                break;
            case North_Polar_Stereographic_Azimuthal:
                si = 0;
                break;
            case South_Polar_Stereographic_Azimuthal:
                ei = 0;
                break;
        }
        for (int i = si; i <= ei; i++) {
            y = i;
            for (int j = -180; j <= 180; j++) {
                x = i;
                double[][] points = new double[1][];
                points[0] = new double[]{x, y};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, 1);
                    x = points[0][0];
                    y = points[0][1];
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }
                    if (Double.isNaN(minX)) {
                        minX = x;
                        minY = y;
                    } else {
                        if (x < minX) {
                            minX = x;
                        }
                        if (y < minY) {
                            minY = y;
                        }
                    }
                    if (Double.isNaN(maxX)) {
                        maxX = x;
                        maxY = y;
                    } else {
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (y > maxY) {
                            maxY = y;
                        }
                    }
                } catch (Exception e) {
                }
            }
        }

        Extent aExtent = new Extent();
        aExtent.minX = minX;
        aExtent.maxX = maxX;
        aExtent.minY = minY;
        aExtent.maxY = maxY;
        return aExtent;
    }

    /**
     * Get projected extent
     *
     * @param fromProj From projection
     * @param toProj To projection
     * @param fromExtent From extent
     * @return To extent
     */
    public static Extent getProjectionExtent(ProjectionInfo fromProj, ProjectionInfo toProj, Extent fromExtent) {
        Coordinate pll = Reproject.reprojectPoint(fromExtent.minX, fromExtent.minY, fromProj, toProj);
        Coordinate pur = Reproject.reprojectPoint(fromExtent.maxX, fromExtent.maxY, fromProj, toProj);

        return new Extent(pll.x, pur.x, pll.y, pur.y);
    }

    /**
     * Get projected extent
     *
     * @param fromProj From projection
     * @param toProj To projection
     * @param x X coordinate
     * @param y Y coordinate
     * @return Extent
     */
    public static Extent getProjectionExtent(ProjectionInfo fromProj, ProjectionInfo toProj, List<Number> x, List<Number> y) {
        double[] X = new double[x.size()];
        double[] Y = new double[y.size()];
        for (int i = 0; i < X.length; i++) {
            X[i] = x.get(i).doubleValue();
        }
        for (int i = 0; i < Y.length; i++) {
            Y[i] = y.get(i).doubleValue();
        }
        return getProjectionExtent(fromProj, toProj, X, Y);
    }

    /**
     * Get projected extent
     *
     * @param fromProj From projection
     * @param toProj To projection
     * @param x X coordinate
     * @param y Y coordinate
     * @return Extent
     */
    public static Extent getProjectionExtent(ProjectionInfo fromProj, ProjectionInfo toProj,
                                             Array x, Array y) {
        x = x.copyIfView();
        y = y.copyIfView();
        double[] X = (double[])ArrayUtil.copyToNDJavaArray_Double(x);
        double[] Y = (double[])ArrayUtil.copyToNDJavaArray_Double(y);
        return getProjectionExtent(fromProj, toProj, X, Y);
    }

    /**
     * Get projected extent
     *
     * @param fromProj From projection
     * @param toProj To projection
     * @param extent Origin extent
     * @param n X/Y number
     * @return Extent
     */
    public static Extent getProjectionExtent(ProjectionInfo fromProj, ProjectionInfo toProj,
                                             Extent extent, int n) {
        double[] X = new double[n];
        double[] Y = new double[n];
        double dx = extent.getWidth() / (n - 1);
        double dy = extent.getHeight() / (n - 1);
        for (int i = 0; i < n; i++) {
            X[i] = extent.minX + i * dx;
            Y[i] = extent.minY + i * dy;
        }

        if (toProj.isLonLat()) {
            return getLonLatExtent(fromProj, toProj, X, Y);
        } else {
            return getProjectionExtent(fromProj, toProj, X, Y);
        }
    }

    public static Extent getLonLatExtent(ProjectionInfo fromProj, ProjectionInfo toProj, double[] X, double[] Y) {
        double x, y, minX = 180, minY = 90, maxX = -180, maxY = -90;
        Coordinate p;
        for (int i = 0; i < Y.length; i++) {
            for (int j = 0; j < X.length; j++) {
                try {
                    p = Reproject.reprojectPoint(X[j], Y[i], fromProj, toProj);
                } catch (Exception e) {
                    continue;
                }

                if (Double.isNaN(p.x) || Double.isNaN(p.y)) {
                    continue;
                }

                if (p.x < minX) {
                    minX = p.x;
                }
                if (p.y < minY) {
                    minY = p.y;
                }
                if (p.x > maxX) {
                    maxX = p.x;
                }
                if (p.y > maxY) {
                    maxY = p.y;
                }
            }
        }
        if (minY < -90) {
            minY = -90;
        }
        if (maxY > 90) {
            maxY = 90;
        }

        Extent aExtent = new Extent();
        aExtent.minX = minX;
        aExtent.maxX = maxX;
        aExtent.minY = minY;
        aExtent.maxY = maxY;

        return aExtent;
    }

    /**
     * Get projected extent
     *
     * @param fromProj From projection
     * @param toProj To projection
     * @param X X coordinate
     * @param Y Y coordinate
     * @return Extent
     */
    public static Extent getProjectionExtent(ProjectionInfo fromProj, ProjectionInfo toProj, double[] X, double[] Y) {
        double x, y, minX = Double.NaN, minY = Double.NaN, maxX = Double.NaN, maxY = Double.NaN;
        int i, j;
        int minXI = X.length, minYI = Y.length, maxXI = -1, maxYI = -1;
        loop1:for (i = 0; i < Y.length; i++) {
            for (j = 0; j < X.length; j++) {
                double[][] points = new double[1][];
                points[0] = new double[]{X[j], Y[i]};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, 1);
                    x = points[0][0];
                    y = points[0][1];
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }

                    if (Double.isNaN(minY)) {
                        minY = y;
                        minYI = i;
                    }
                    if (Double.isNaN(minX)) {
                        minX = x;
                    }
                    if (Double.isNaN(maxX)) {
                        maxX = x;
                    }
                    if (Double.isNaN(maxY)) {
                        maxY = y;
                    }
                    if (i == minYI) {
                        if (y < minY) {
                            minY = y;
                        }
                        if (x < minX) {
                            minX = x;
                        }
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (y > maxY) {
                            maxY = y;
                        }
                    } else if (i > minYI) {
                        break loop1;
                    }
                } catch (Exception e) {
                }
            }
        }

        loop2:for (i = Y.length - 1; i >= 0; i--) {
            for (j = 0; j < X.length; j++) {
                double[][] points = new double[1][];
                points[0] = new double[]{X[j], Y[i]};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, 1);
                    x = points[0][0];
                    y = points[0][1];
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }

                    if (Double.isNaN(maxY) | y > maxY) {
                        maxY = y;
                        maxYI = i;
                    }
                    if (Double.isNaN(maxX)) {
                        maxX = x;
                    }
                    if (Double.isNaN(minX)) {
                        minX = x;
                    }
                    if (Double.isNaN(minY)) {
                        minY = y;
                    }
                    if (i == maxYI) {
                        if (y > maxY) {
                            maxY = y;
                        }
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (x < minX) {
                            minX = x;
                        }
                        if (y < minY) {
                            minY = y;
                        }
                    } else if (i < maxYI) {
                        break loop2;
                    }
                } catch (Exception e) {
                }
            }
        }

        loop3:for (j = 0; j < X.length; j++) {
            for (i = 0; i < Y.length; i++) {
                double[][] points = new double[1][];
                points[0] = new double[]{X[j], Y[i]};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, 1);
                    x = points[0][0];
                    y = points[0][1];
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }

                    if (Double.isNaN(minX) | x < minX) {
                        minX = x;
                        minXI = j;
                    }
                    if (Double.isNaN(minY)) {
                        minY = y;
                    }
                    if (Double.isNaN(maxX)) {
                        maxX = x;
                    }
                    if (Double.isNaN(maxY)) {
                        maxY = y;
                    }
                    if (j == minXI) {
                        if (x < minX) {
                            minX = x;
                        }
                        if (y < minY) {
                            minY = y;
                        }
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (y > maxY) {
                            maxY = y;
                        }
                    } else if (j > minXI) {
                        break loop3;
                    }
                } catch (Exception e) {
                }
            }
        }

        loop4:for (j = X.length - 1; j >= 0; j--) {
            for (i = 0; i < Y.length; i++) {
                double[][] points = new double[1][];
                points[0] = new double[]{X[j], Y[i]};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, 1);
                    x = points[0][0];
                    y = points[0][1];
                    if (Double.isNaN(x) || Double.isNaN(y)) {
                        continue;
                    }

                    if (Double.isNaN(maxX) | x > maxX) {
                        maxX = x;
                        maxXI = j;
                    }
                    if (Double.isNaN(maxY)) {
                        maxY = y;
                    }
                    if (j == maxXI) {
                        if (x > maxX) {
                            maxX = x;
                        }
                        if (y > maxY) {
                            maxY = y;
                        }
                    } else if (j < maxXI) {
                        break loop4;
                    }
                } catch (Exception e) {
                }
            }
        }

        if (Double.isNaN(minX)) {
            return null;
        }
        if (Double.isNaN(minY)) {
            return null;
        }
        if (Double.isNaN(maxX)) {
            return null;
        }
        if (Double.isNaN(maxY)) {
            return null;
        }

        if (toProj.isLonLat()) {
            if (maxX < minX && maxX < 0) {
                maxX += 360;
            }
        }
        Extent aExtent = new Extent();
        aExtent.minX = minX;
        aExtent.maxX = maxX;
        aExtent.minY = minY;
        aExtent.maxY = maxY;

        return aExtent;
    }

    public static Point projectPointShape(Point aPS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        Point newPS = (Point) aPS.clone();
        double[][] points = new double[1][];
        Coordinate oP = newPS.getCoordinate();
        points[0] = new double[]{oP.x, oP.y};
        double[] fromP = new double[]{oP.x, oP.y};
        try {
            Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
            if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                double[] toP = points[0];
                Coordinate rp = (Coordinate) oP.clone();
                rp.x = points[0][0];
                rp.y = points[0][1];
                newPS.setCoordinate(rp);
                switch (aPS.getGeometryType()) {
                    case WIND_BARB:
                        ((WindBarb) newPS).angle = projectAngle(((WindBarb) newPS).angle, fromP, toP, fromProj, toProj);
                        break;
                    case WIND_ARROW:
                        ((WindArrow) newPS).angle = projectAngle(((WindArrow) newPS).angle, fromP, toP, fromProj, toProj);
                        break;
                    case STATION_MODEL:
                        ((StationModel) newPS).windBarb.angle = projectAngle(((StationModel) newPS).windBarb.angle, fromP, toP, fromProj, toProj);
                        break;
                }
                return newPS;
            } else {
                return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    public static MultiLineString projectPolylineShape(MultiLineString aPLS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        List<LineString> polyLines = new ArrayList<>();
        for (int i = 0; i < aPLS.getPolylines().size(); i++) {
            List<Coordinate> newPoints = new ArrayList<>();
            LineString aPL = aPLS.getPolylines().get(i);
            LineString bPL;
            double x;
            for (int j = 0; j < aPL.getCoordinates().size(); j++) {
                double[][] points = new double[1][];
                Coordinate wPoint = aPL.getCoordinates().get(j);
                x = wPoint.x;
                if (fromProj.isLonLat()) {
                    if (x > 180) {
                        x -= 360;
                    } else if (x < -180) {
                        x += 360;
                    }
                }
                points[0] = new double[]{x, wPoint.y};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                    if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                        wPoint.x = points[0][0];
                        wPoint.y = points[0][1];
                        newPoints.add(wPoint);
                    }
                } catch (Exception e) {
                    break;
                }
            }

            if (newPoints.size() > 1) {
                bPL = new LineString();
                bPL.setCoordinates(newPoints);
                polyLines.add(bPL);
            }
        }

        if (polyLines.size() > 0) {
            aPLS.setPolylines(polyLines);

            return aPLS;
        } else {
            return null;
        }
    }

    /**
     * Project angle
     *
     * @param oAngle The angle
     * @param fromP1 From point
     * @param toP1 To point
     * @param fromProj From projection
     * @param toProj To projection
     * @return Projected angle
     */
    public static double projectAngle(double oAngle, double[] fromP1, double[] toP1, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double pAngle = oAngle;
        double[] fromP2;
        double[] toP2;
        double[][] points = new double[1][];

        if (fromP1[1] == 90) {
            fromP2 = new double[]{fromP1[0], fromP1[1] - 10};
            points[0] = (double[]) fromP2.clone();
            try {
                Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                toP2 = points[0];
                double x, y;
                x = toP2[0] - toP1[0];
                y = toP2[1] - toP1[1];
                double aLen = Math.sqrt(x * x + y * y);
                double angle = Math.asin(x / aLen) * 180 / Math.PI;
                if (x < 0 && y < 0) {
                    angle = 180.0 - angle;
                } else if (x > 0 && y < 0) {
                    angle = 180.0 - angle;
                } else if (x < 0 && y > 0) {
                    angle = 360.0 + angle;
                }
                if (aLen == 0) {
                    System.out.print("Error");
                }
                pAngle = oAngle + (angle - 180);
                if (pAngle > 360) {
                    pAngle = pAngle - 360;
                } else if (pAngle < 0) {
                    pAngle = pAngle + 360;
                }
            } catch (Exception e) {
            }
        } else {
            fromP2 = new double[]{fromP1[0] + 10, fromP1[1]};
            points[0] = (double[]) fromP2.clone();
            try {
                Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                toP2 = points[0];

                double x, y;
                x = toP2[0] - toP1[0];
                y = toP2[1] - toP1[1];
                double aLen = Math.sqrt(x * x + y * y);
                if (aLen == 0) {
                    return pAngle;
                }

                double angle = Math.asin(x / aLen) * 180 / Math.PI;
                if (Double.isNaN(angle)) {
                    return pAngle;
                }

                if (x < 0 && y < 0) {
                    angle = 180.0 - angle;
                } else if (x > 0 && y < 0) {
                    angle = 180.0 - angle;
                } else if (x < 0 && y > 0) {
                    angle = 360.0 + angle;
                }

                pAngle = oAngle + (angle - 90);
                if (pAngle > 360) {
                    pAngle = pAngle - 360;
                } else if (pAngle < 0) {
                    pAngle = pAngle + 360;
                }
            } catch (Exception e) {
            }
        }

        return pAngle;
    }

    /**
     * Project polygon shape
     *
     * @param aPGS A polygon shape
     * @param fromProj From projection
     * @param toProj To projection
     * @return Projected polygon shape
     */
    public static MultiPolygon projectPolygonShape(MultiPolygon aPGS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        List<Polygon> polygons = new ArrayList<>();
        for (int i = 0; i < aPGS.getPolygons().size(); i++) {
            Polygon aPG = aPGS.getPolygons().get(i);
            Polygon bPG = null;
            for (int r = 0; r < aPG.getRingNumber(); r++) {
                List<Coordinate> pList = (List<Coordinate>) aPG.getRings().get(r);
                List<Coordinate> newPoints = new ArrayList<>();
                for (int j = 0; j < pList.size(); j++) {
                    double[][] points = new double[1][];
                    Coordinate wPoint = pList.get(j);
                    points[0] = new double[]{wPoint.x, wPoint.y};
                    try {
                        Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                        if (!Double.isNaN(points[0][0]) || !Double.isInfinite(points[0][0]) ||
                                !Double.isNaN(points[0][1]) || !Double.isInfinite(points[0][1])) {
                            Coordinate nPoint = new Coordinate();
                            nPoint.x = points[0][0];
                            nPoint.y = points[0][1];
                            nPoint.m = wPoint.m;
                            nPoint.z = wPoint.z;
                            newPoints.add(nPoint);
                        }
                    } catch (Exception e) {
                        break;
                    }
                }

                if (r == 0) {
                    if (newPoints.size() > 2) {
                        bPG = new Polygon();
                        bPG.setOutLine(newPoints);
                    } else {
                        break;
                    }
                } else {
                    if (newPoints.size() > 2) {
                        bPG.addHole(newPoints);
                    }
                }
            }

            if (bPG != null) {
                polygons.add(bPG);
            }
        }

        if (polygons.size() > 0) {
            aPGS.setPolygons(polygons);

            return aPGS.getExtent() == null ? null : aPGS;
        } else {
            return null;
        }
    }

    /**
     * Project point shape - clip the point shape when necessary
     *
     * @param pointShape A point shape
     * @param fromProj From projection
     * @param toProj To projection
     * @return Projected point shape
     */
    public static Point projectClipPointShape(Point pointShape, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double refLon = toProj.getCoordinateReferenceSystem().getProjection().getProjectionLongitudeDegrees();
        refLon += 180;
        if (refLon > 180) {
            refLon = refLon - 360;
        } else if (refLon < -180) {
            refLon = refLon + 360;
        }
        float cutoff = toProj.getCutoff();

        if (fromProj.getProjectionName() == ProjectionNames.LongLat) {
            switch (toProj.getProjectionName()) {
                case Lambert_Conformal_Conic:
                    if (pointShape.getCoordinate().y < cutoff) {
                        return null;
                    }
                    break;
                case North_Polar_Stereographic_Azimuthal:
                    if (pointShape.getCoordinate().y < cutoff) {
                        return null;
                    }
                    break;
                case South_Polar_Stereographic_Azimuthal:
                    if (pointShape.getCoordinate().y > cutoff) {
                        return null;
                    }
                    break;
                case Mercator:
                case Transverse_Mercator:
                case UTM:
                    if (pointShape.getCoordinate().y > cutoff || pointShape.getCoordinate().y < -cutoff) {
                        return null;
                    }
                    break;
            }
        }
        pointShape = ProjectionUtil.projectPointShape(pointShape, fromProj, toProj);

        return pointShape;
    }

    /**
     * Project polyline shape - clip the polyline shape when necessary
     *
     * @param lineShape A polyline shape
     * @param fromProj From projection
     * @param toProj To projection
     * @return Projected polyline shape
     */
    public static List<MultiLineString> projectClipPolylineShape(MultiLineString lineShape, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double refLon = toProj.getCoordinateReferenceSystem().getProjection().getProjectionLongitudeDegrees();
        refLon += 180;
        if (refLon > 180) {
            refLon = refLon - 360;
        } else if (refLon < -180) {
            refLon = refLon + 360;
        }
        float cutoff = toProj.getCutoff();

        List<MultiLineString> lineShapes = new ArrayList<>();
        if (fromProj.getProjectionName() == ProjectionNames.LongLat) {
            switch (toProj.getProjectionName()) {
                case Lambert_Conformal_Conic:
                    if (lineShape.getExtent().minY < cutoff) {
                        lineShape = GeoComputation.clipPolylineShape_Lat(lineShape, cutoff, true);
                    }
                    break;
                case North_Polar_Stereographic_Azimuthal:
                    if (lineShape.getExtent().minY < cutoff) {
                        lineShape = GeoComputation.clipPolylineShape_Lat(lineShape, cutoff, true);
                    }
                    break;
                case South_Polar_Stereographic_Azimuthal:
                    if (lineShape.getExtent().maxY > cutoff) {
                        lineShape = GeoComputation.clipPolylineShape_Lat(lineShape, cutoff, false);
                    }
                    break;
                case Mercator:
                case Transverse_Mercator:
                case UTM:
                    if (lineShape.getExtent().maxY > cutoff) {
                        lineShape = GeoComputation.clipPolylineShape_Lat(lineShape, cutoff, false);
                    }
                    if (lineShape.getExtent().minY < -cutoff) {
                        lineShape = GeoComputation.clipPolylineShape_Lat(lineShape, -cutoff, true);
                    }
                    break;
            }
            if (lineShape == null) {
                return null;
            }

            if (lineShape.getExtent().minX <= refLon && lineShape.getExtent().maxX >= refLon) {
                switch (toProj.getProjectionName()) {
                    case North_Polar_Stereographic_Azimuthal:
                    case South_Polar_Stereographic_Azimuthal:
                        lineShapes.add(lineShape);
                        break;
                    default:
                        lineShapes.add(GeoComputation.clipPolylineShape_Lon(lineShape, refLon));
                        break;
                }
            } else {
                lineShapes.add(lineShape);
            }
        } else {
            lineShapes.add(lineShape);
        }

        List<MultiLineString> newPolylines = new ArrayList<>();
        for (int i = 0; i < lineShapes.size(); i++) {
            lineShape = lineShapes.get(i);
            lineShape = ProjectionUtil.projectPolylineShape(lineShape, fromProj, toProj);
            if (lineShape != null) {
                newPolylines.add(lineShape);
            }
        }

        return newPolylines;
    }

    /**
     * Project polygon shape - clip the polygon shape when necessary
     *
     * @param aPGS A polygon shape
     * @param fromProj From projection
     * @param toProj To projection
     * @return Projected polygon shape
     */
    public static List<MultiPolygon> projectClipPolygonShape(MultiPolygon aPGS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double refLon = toProj.getCoordinateReferenceSystem().getProjection().getProjectionLongitudeDegrees();
        refLon += 180;
        if (refLon > 180) {
            refLon = refLon - 360;
        } else if (refLon < -180) {
            refLon = refLon + 360;
        }
        float cutoff = toProj.getCutoff();

        List<MultiPolygon> pgsList = new ArrayList<>();
        if (fromProj.getProjectionName() == ProjectionNames.LongLat) {
            switch (toProj.getProjectionName()) {
                case Lambert_Conformal_Conic:
                    if (aPGS.getExtent().minY < cutoff) {
                        aPGS = GeoComputation.clipPolygonShape_Lat(aPGS, cutoff, true);
                    }
                    break;
                case North_Polar_Stereographic_Azimuthal:
                    if (aPGS.getExtent().minY < cutoff) {
                        //continue;
                        aPGS = GeoComputation.clipPolygonShape_Lat(aPGS, cutoff, true);
                    }
                    break;
                case South_Polar_Stereographic_Azimuthal:
                    if (aPGS.getExtent().maxY > cutoff) {
                        //continue;
                        aPGS = GeoComputation.clipPolygonShape_Lat(aPGS, cutoff, false);
                    }
                    break;
                case Mercator:
                case Transverse_Mercator:
                case UTM:
                    if (aPGS.getExtent().maxY > cutoff) {
                        aPGS = GeoComputation.clipPolygonShape_Lat(aPGS, cutoff, false);
                    }
                    if (aPGS.getExtent().minY < -cutoff) {
                        aPGS = GeoComputation.clipPolygonShape_Lat(aPGS, -cutoff, true);
                    }
                    break;
            }
            if (aPGS == null || aPGS.isEmpty()) {
                return null;
            }

            if (aPGS.getExtent().minX <= refLon && aPGS.getExtent().maxX >= refLon) {
                switch (toProj.getProjectionName()) {
                    case North_Polar_Stereographic_Azimuthal:
                    case South_Polar_Stereographic_Azimuthal:
                        pgsList.add(aPGS);
                        break;
                    default:
                        pgsList.add(GeoComputation.clipPolygonShape_Lon(aPGS, refLon));
                        break;
                }
            } else {
                pgsList.add(aPGS);
            }
        } else {
            pgsList.add(aPGS);
        }

        List<MultiPolygon> newPolygons = new ArrayList<>();
        for (int i = 0; i < pgsList.size(); i++) {
            aPGS = pgsList.get(i);
            aPGS = projectPolygonShape(aPGS, fromProj, toProj);
            if (aPGS != null) {
                newPolygons.add(aPGS);
            }
        }

        return newPolygons;
    }

    public static Geometry projectShape(Geometry aShape, ProjectionInfo fromProj, ProjectionInfo toProj) {
        Geometry newShape;
        switch (aShape.getGeometryType()) {
            case POINT:
            case MULTI_POINT:
                newShape = projectPointShape((Point) aShape, fromProj, toProj);
                break;
            case LINESTRING:
            case MULTI_LINESTRING:
                newShape = projectPolylineShape((MultiLineString) aShape, fromProj, toProj);
                break;
            case CURVE_LINE:
                newShape = projectCurvelineShape((CurveLineString) aShape, fromProj, toProj);
                break;
            case POLYGON:
            case MULTI_POLYGON:
            case RECTANGLE:
                newShape = projectPolygonShape((MultiPolygon) aShape, fromProj, toProj);
                break;
            case CURVE_POLYGON:
                newShape = projectCurvePolygonShape((CurvePolygon) aShape, fromProj, toProj);
                break;
            case CIRCLE:
                newShape = projectCircleShape((Circle) aShape, fromProj, toProj);
                break;
            case ELLIPSE:
                newShape = projectEllipseShape((Ellipse) aShape, fromProj, toProj);
                break;
            default:
                newShape = null;
                break;
        }

        return newShape;
    }

    public static List<? extends Geometry> projectClipShape(Geometry shape, ProjectionInfo fromProj, ProjectionInfo toProj) {
        List<? extends Geometry> shapes = null;
        switch (shape.getGeometryType()) {
            case POINT:
            case MULTI_POINT:
            case WIND_ARROW:
            case WIND_BARB:
            case STATION_MODEL:
                Point pointShape = projectClipPointShape((Point) shape, fromProj, toProj);
                if (pointShape != null) {
                    List<Point> pointShapes = new ArrayList<Point>();
                    pointShapes.add(pointShape);
                    shapes = pointShapes;
                }
                break;
            case LINESTRING:
                if (shape instanceof MultiLineString) {
                    shapes = projectClipPolylineShape((MultiLineString) shape, fromProj, toProj);
                } else {
                    //A single part line (e.g. the contour lines of the chart
                    //module): clip it as a one-part multi line
                    shapes = projectClipPolylineShape(
                            new MultiLineString(new LineString[]{(LineString) shape}),
                            fromProj, toProj);
                }
                break;
            case MULTI_LINESTRING:
                shapes = projectClipPolylineShape((MultiLineString) shape, fromProj, toProj);
                break;
            case CURVE_LINE:
                //shapes = projectCurvelineShape((CurveLineShape) shape, fromProj, toProj);
                break;
            case POLYGON:
                if (shape instanceof MultiPolygon) {
                    shapes = projectClipPolygonShape((MultiPolygon) shape, fromProj, toProj);
                } else {
                    //A single part polygon (e.g. the contour polygons of the
                    //chart module): clip it as a one-part multi polygon
                    shapes = projectClipPolygonShape(
                            new MultiPolygon(new Polygon[]{(Polygon) shape}),
                            fromProj, toProj);
                }
                break;
            case MULTI_POLYGON:
            case RECTANGLE:
                shapes = projectClipPolygonShape((MultiPolygon) shape, fromProj, toProj);
                break;
            case CURVE_POLYGON:
                //shapes = projectCurvePolygonShape((CurvePolygonShape) shape, fromProj, toProj);
                break;
            case CIRCLE:
                //shapes = projectCircleShape((CircleShape) shape, fromProj, toProj);
                break;
            case ELLIPSE:
                //shapes = projectEllipseShape((EllipseShape) shape, fromProj, toProj);
                break;
        }

        return shapes;
    }

    private static CurveLineString projectCurvelineShape(CurveLineString aPLS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        List<LineString> polyLines = new ArrayList<>();
        for (int i = 0; i < aPLS.getPolylines().size(); i++) {
            List<Coordinate> newPoints = new ArrayList<>();
            LineString aPL = aPLS.getPolylines().get(i);
            LineString bPL;
            for (int j = 0; j < aPL.getCoordinates().size(); j++) {
                double[][] points = new double[1][];
                Coordinate wPoint = aPL.getCoordinates().get(j);
                points[0] = new double[]{wPoint.x, wPoint.y};
                try {
                    Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                    if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                        wPoint = new Coordinate();
                        wPoint.x = points[0][0];
                        wPoint.y = points[0][1];
                        newPoints.add(wPoint);
                    }
                } catch (Exception e) {
                    break;
                }
            }

            if (newPoints.size() > 1) {
                bPL = new LineString();
                bPL.setCoordinates(newPoints);
                polyLines.add(bPL);
            }
        }

        if (polyLines.size() > 0) {
            aPLS.setPolylines(polyLines);

            return aPLS;
        } else {
            return null;
        }
    }

    private static CurvePolygon projectCurvePolygonShape(CurvePolygon aPGS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        List<Polygon> polygons = new ArrayList<>();
        for (int i = 0; i < aPGS.getPolygons().size(); i++) {
            Polygon aPG = aPGS.getPolygons().get(i);
            Polygon bPG = null;
            for (int r = 0; r < aPG.getRingNumber(); r++) {
                List<Coordinate> pList = aPG.getRings().get(r);
                List<Coordinate> newPoints = new ArrayList<>();
                for (int j = 0; j < pList.size(); j++) {
                    double[][] points = new double[1][];
                    Coordinate wPoint = pList.get(j);
                    points[0] = new double[]{wPoint.x, wPoint.y};
                    try {
                        Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
                        if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                            wPoint = new Coordinate();
                            wPoint.x = points[0][0];
                            wPoint.y = points[0][1];
                            newPoints.add(wPoint);
                        }
                    } catch (Exception e) {
                        break;
                    }
                }

                if (r == 0) {
                    if (newPoints.size() > 2) {
                        bPG = new Polygon();
                        bPG.setOutLine(newPoints);
                    } else {
                        break;
                    }
                } else {
                    if (newPoints.size() > 2) {
                        bPG.addHole(newPoints);
                    }
                }
            }

            if (bPG != null) {
                polygons.add(bPG);
            }
        }

        if (polygons.size() > 0) {
            aPGS.setPolygons(polygons);

            return aPGS;
        } else {
            return null;
        }
    }

    private static Circle projectCircleShape(Circle aCS, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double radius = Math.abs(aCS.getCoordinates().get(1).x - aCS.getCoordinates().get(0).x);
        double[][] points = new double[1][];
        Coordinate centerPoint = new Coordinate(aCS.getCoordinates().get(0).x + radius, aCS.getCoordinates().get(0).y);
        points[0] = new double[]{centerPoint.x, centerPoint.y};
        try {
            Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
            if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                centerPoint.x = points[0][0];
                centerPoint.y = points[0][1];
            } else {
                return null;
            }
        } catch (Exception e) {
            return null;
        }

        points = new double[1][];
        Coordinate leftPoint = aCS.getCoordinates().get(0);
        points[0] = new double[]{leftPoint.x, leftPoint.y};
        try {
            Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
            if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                leftPoint.x = points[0][0];
                leftPoint.y = points[0][1];
            } else {
                return null;
            }
        } catch (Exception e) {
            return null;
        }

        radius = Math.abs(centerPoint.x - leftPoint.x);
        List<Coordinate> newPoints = new ArrayList<>();
        newPoints.add(new Coordinate(centerPoint.x - radius, centerPoint.y));
        newPoints.add(new Coordinate(centerPoint.x, centerPoint.y - radius));
        newPoints.add(new Coordinate(centerPoint.x + radius, centerPoint.y));
        newPoints.add(new Coordinate(centerPoint.x, centerPoint.y + radius));
        Circle newCS = new Circle();
        newCS.setCoordinates(newPoints);

        return newCS;
    }

    private static Ellipse projectEllipseShape(Ellipse aES, ProjectionInfo fromProj, ProjectionInfo toProj) {
        double xRadius = Math.abs(aES.getCoordinates().get(2).x - aES.getCoordinates().get(0).x) / 2;
        double yRadius = Math.abs(aES.getCoordinates().get(2).y - aES.getCoordinates().get(0).y) / 2;
        double[][] points = new double[1][];
        Coordinate centerPoint = new Coordinate(aES.getExtent().minX + xRadius, aES.getExtent().minY + yRadius);
        points[0] = new double[]{centerPoint.x, centerPoint.y};
        try {
            Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
            if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                centerPoint.x = points[0][0];
                centerPoint.y = points[0][1];
            } else {
                return null;
            }
        } catch (Exception e) {
            return null;
        }

        points = new double[1][];
        Coordinate lbPoint = new Coordinate(aES.getExtent().minX, aES.getExtent().minY);
        points[0] = new double[]{lbPoint.x, lbPoint.y};
        try {
            Reproject.reprojectPoints(points, fromProj, toProj, 0, points.length);
            if (!Double.isNaN(points[0][0]) && !Double.isNaN(points[0][1])) {
                lbPoint.x = points[0][0];
                lbPoint.y = points[0][1];
            } else {
                return null;
            }
        } catch (Exception e) {
            return null;
        }

        xRadius = Math.abs(centerPoint.x - lbPoint.x);
        yRadius = Math.abs(centerPoint.y - lbPoint.y);
        List<Coordinate> newPoints = new ArrayList<>();
        newPoints.add(new Coordinate(centerPoint.x - xRadius, centerPoint.y - yRadius));
        newPoints.add(new Coordinate(centerPoint.x - xRadius, centerPoint.y + yRadius));
        newPoints.add(new Coordinate(centerPoint.x + xRadius, centerPoint.y + yRadius));
        newPoints.add(new Coordinate(centerPoint.x + xRadius, centerPoint.y - yRadius));
        Ellipse newES = new Ellipse();
        newES.setCoordinates(newPoints);

        return newES;
    }

}
