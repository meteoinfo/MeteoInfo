package org.meteoinfo.chart.jogl;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.meteoinfo.chart.AspectType;
import org.meteoinfo.geometry.Extent;
import org.meteoinfo.geometry.Coordinate;

public class Transform {
    protected AspectType aspectType = AspectType.AUTO;
    //Whether the caller sizes the plot box to the data aspect ratio (2-D).
    //In that case the extent must not be padded to make the ranges equal.
    protected boolean aspect2D = false;
    protected double xmin, xmax = 1.0, ymin;
    protected double ymax = 1.0, zmin, zmax = 1.0;
    protected Matrix4f transformMatrix = new Matrix4f();
    protected float zScale = 1.0f;
    /** Logarithmic axis flags. */
    protected boolean xLog, yLog, zLog;

    /**
     * Constructor
     */
    public Transform() {

    }

    /**
     * Constructor
     * @param xmin Minimum x
     * @param xmax Maximum x
     * @param ymin Minimum y
     * @param ymax Maximum y
     * @param zmin Minimum z
     * @param zmax Maximum z
     */
    public Transform(float xmin, float xmax, float ymin, float ymax, float zmin, float zmax) {
        this.setExtent(xmin, xmax, ymin, ymax, zmin, zmax);
    }

    /**
     * Constructor
     * @param extent Extent
     */
    public Transform(Extent extent) {
        this.setExtent(extent);
    }

    public void setExtent(Extent extent3D) {
        setExtent(extent3D.minX, extent3D.maxX, extent3D.minY,
                extent3D.maxY, extent3D.minZ, extent3D.maxZ);
    }

    /**
     * Set extent
     * @param xmin X minimum
     * @param xmax X Maximum
     * @param ymin Y minimum
     * @param ymax Y maximum
     * @param zmin Z minimum
     * @param zmax Z maximum
     */
    public void setExtent(float xmin, float xmax, float ymin, float ymax, float zmin, float zmax) {
        this.setExtent((double) xmin, (double) xmax, (double) ymin, (double) ymax,
                (double) zmin, (double) zmax);
    }

    /**
     * Set extent with double precision values (needed by log axes with large
     * dynamic ranges).
     *
     * @param xmin X minimum
     * @param xmax X Maximum
     * @param ymin Y minimum
     * @param ymax Y maximum
     * @param zmin Z minimum
     * @param zmax Z maximum
     */
    public void setExtent(double xmin, double xmax, double ymin, double ymax,
                          double zmin, double zmax) {
        this.xmin = xmin;
        this.xmax = xmax;
        this.ymin = ymin;
        this.ymax = ymax;
        this.zmin = zmin;
        this.zmax = zmax;

        if (this.aspectType != AspectType.AUTO && !this.aspect2D) {
            double xRange = xmax - xmin;
            double yRange = ymax - ymin;
            double maxXYRange = xRange > yRange ? xRange : yRange;
            double xRatio = xRange / maxXYRange;
            double yRatio = yRange / maxXYRange;
            if (this.aspectType == AspectType.EQUAL) {
                double zRange = zmax - zmin;
                double maxRange = zRange > maxXYRange ? zRange : maxXYRange;
                xRatio = xRange / maxRange;
                yRatio = yRange / maxRange;
                double zRatio = zRange / maxRange;
                if (zRatio != 1) {
                    double zCenter = (this.zmax + this.zmin) / 2;
                    this.zmin = zCenter - zRange * 0.5 / zRatio;
                    this.zmax = zCenter + zRange * 0.5 / zRatio;
                }
            }
            if (xRatio != 1) {
                double xCenter = (this.xmax + this.xmin) / 2;
                this.xmin = xCenter - xRange * 0.5 / xRatio;
                this.xmax = xCenter + xRange * 0.5 / xRatio;
            }
            if (yRatio != 1) {
                double yCenter = (this.ymax + this.ymin) / 2;
                this.ymin = yCenter - yRange * 0.5 / yRatio;
                this.ymax = yCenter + yRange * 0.5 / yRatio;
            }
        }

        if (this.zScale != 1) {
            double zCenter = (this.zmax + this.zmin) / 2;
            double zRange = zmax - zmin;
            this.zmin = zCenter - zRange * 0.5 / zScale;
            this.zmax = zCenter + zRange * 0.5 / zScale;
        }

        // Work in log space for logarithmic axes so that very large ranges
        // (e.g. 1e-100 .. 1e100) do not overflow float
        double xCenter = this.xLog ? (Math.log10(xmax) + Math.log10(xmin)) / 2
                : (this.xmax + this.xmin) / 2;
        double yCenter = this.yLog ? (Math.log10(ymax) + Math.log10(ymin)) / 2
                : (this.ymax + this.ymin) / 2;
        double zCenter = this.zLog ? (Math.log10(zmax) + Math.log10(zmin)) / 2
                : (this.zmax + this.zmin) / 2;
        double xScale = this.xLog ? 2 / (Math.log10(xmax) - Math.log10(xmin))
                : 2 / (this.xmax - this.xmin);
        double yScale = this.yLog ? 2 / (Math.log10(ymax) - Math.log10(ymin))
                : 2 / (this.ymax - this.ymin);
        double zScale = this.zLog ? 2 / (Math.log10(zmax) - Math.log10(zmin))
                : 2 / (this.zmax - this.zmin);
        this.transformMatrix = new Matrix4f()
                .translate((float) xCenter, (float) yCenter, (float) -zCenter)
                .scale((float) xScale, (float) yScale, (float) zScale);
    }

    /**
     * Get transform center
     * @return The center
     */
    public Vector3f getCenter() {
        return new Vector3f(
                (float) (this.xLog ? (Math.log10(xmax) + Math.log10(xmin)) / 2 : (xmax + xmin) / 2),
                (float) (this.yLog ? (Math.log10(ymax) + Math.log10(ymin)) / 2 : (ymax + ymin) / 2),
                (float) (this.zLog ? (Math.log10(zmax) + Math.log10(zmin)) / 2 : (zmax + zmin) / 2));
    }

    /**
     * Get transform scale
     * @return The scale
     */
    public Vector3f getScale() {
        return new Vector3f(
                (float) (this.xLog ? 2 / (Math.log10(xmax) - Math.log10(xmin)) : 2 / (this.xmax - this.xmin)),
                (float) (this.yLog ? 2 / (Math.log10(ymax) - Math.log10(ymin)) : 2 / (this.ymax - this.ymin)),
                (float) (this.zLog ? 2 / (Math.log10(zmax) - Math.log10(zmin)) : 2 / (this.zmax - this.zmin)));
    }

    /**
     * Get transform extent
     * @return The extent
     */
    public Extent getExtent() {
        return new Extent(xmin, xmax, ymin, ymax, zmin, zmax);
    }

    /**
     * Get x length
     * @return X length
     */
    public float getXLength() {
        return (float) (this.xLog ? Math.log10(xmax) - Math.log10(xmin) : xmax - xmin);
    }

    /**
     * Get y length
     * @return Y length
     */
    public float getYLength() {
        return (float) (this.yLog ? Math.log10(ymax) - Math.log10(ymin) : ymax - ymin);
    }

    /**
     * Get z length
     * @return Z length
     */
    public float getZLength() {
        return (float) (this.zLog ? Math.log10(zmax) - Math.log10(zmin) : zmax - zmin);
    }

    /**
     * Get aspect type
     * @return Aspect type
     */
    public AspectType getAspectType() {
        return this.aspectType;
    }

    /**
     * Set aspect type
     * @param value Aspect type
     */
    public void setAspectType(AspectType value) {
        this.aspectType = value;
    }

    /**
     * Get whether the plot box is sized to the data aspect ratio by the caller
     * (2-D equal aspect) instead of padding the extent.
     *
     * @return True when the caller handles the aspect
     */
    public boolean isAspect2D() {
        return this.aspect2D;
    }

    /**
     * Set whether the plot box is sized to the data aspect ratio by the caller.
     *
     * @param value True when the caller handles the aspect
     */
    public void setAspect2D(boolean value) {
        this.aspect2D = value;
    }

    /**
     * Get z scale
     * @return Z scale
     */
    public float getZScale() {
        return this.zScale;
    }

    /**
     * Set z scale
     * @param value Z scale
     */
    public void setZScale(float value) {
        this.zScale = value;
    }

    /**
     * Get transform matrix
     * @return Transform matrix
     */
    public Matrix4f getTransformMatrix() {
        return this.transformMatrix;
    }

    /**
     * Check whether this transform equals to another one
     * @param other Other transform
     * @return Equals or not
     */
    public boolean equals(Transform other) {
        if (this.aspectType != other.aspectType)
            return false;
        if (this.zScale != other.zScale)
            return false;
        if (this.xmin != other.xmin)
            return false;
        if (this.xmax != other.xmax)
            return false;
        if (this.ymin != other.ymin)
            return false;
        if (this.ymax != other.ymax)
            return false;
        if (this.zmin != other.zmin)
            return false;
        if (this.zmax != other.zmax)
            return false;

        return true;
    }

    public float transform_x(float v) {
        if (this.xLog) {
            return (float) ((Math.log10(v) - Math.log10(xmin)) / (Math.log10(xmax) - Math.log10(xmin)) * 2.0 - 1.0);
        }
        return (float) ((v - xmin) / (xmax - xmin) * 2.0 - 1.0);
    }

    public double transform_x(double v) {
        if (this.xLog) {
            return (Math.log10(v) - Math.log10(xmin)) / (Math.log10(xmax) - Math.log10(xmin)) * 2. - 1.0;
        }
        return (v - xmin) / (xmax - xmin) * 2. - 1.0;
    }

    public float transform_y(float v) {
        if (this.yLog) {
            return (float) ((Math.log10(v) - Math.log10(ymin)) / (Math.log10(ymax) - Math.log10(ymin)) * 2.0 - 1.0);
        }
        return (float) ((v - ymin) / (ymax - ymin) * 2.0 - 1.0);
    }

    public double transform_y(double v) {
        if (this.yLog) {
            return (Math.log10(v) - Math.log10(ymin)) / (Math.log10(ymax) - Math.log10(ymin)) * 2. - 1.0;
        }
        return (v - ymin) / (ymax - ymin) * 2. - 1.0;
    }

    public float transform_z(float v) {
        if (this.zLog) {
            return (float) ((Math.log10(v) - Math.log10(zmin)) / (Math.log10(zmax) - Math.log10(zmin)) * 2.0 - 1.0);
        }
        return (float) ((v - zmin) / (zmax - zmin) * 2.0 - 1.0);
    }

    public double transform_z(double v) {
        if (this.zLog) {
            return (Math.log10(v) - Math.log10(zmin)) / (Math.log10(zmax) - Math.log10(zmin)) * 2. - 1.0;
        }
        return (v - zmin) / (zmax - zmin) * 2. - 1.0;
    }

    private static float log10(float v) {
        return (float) Math.log10(v);
    }

    public boolean isXLog() {
        return this.xLog;
    }

    public void setXLog(boolean value) {
        this.xLog = value;
    }

    public boolean isYLog() {
        return this.yLog;
    }

    public void setYLog(boolean value) {
        this.yLog = value;
    }

    public boolean isZLog() {
        return this.zLog;
    }

    public void setZLog(boolean value) {
        this.zLog = value;
    }

    /** Convert a data coordinate to the rendering (logarithmic) space. */
    public float xRender(float v) {
        return this.xLog ? (float) Math.log10(v) : v;
    }

    public float xRender(double v) {
        return this.xLog ? (float) Math.log10(v) : (float) v;
    }

    public float yRender(float v) {
        return this.yLog ? (float) Math.log10(v) : v;
    }

    public float yRender(double v) {
        return this.yLog ? (float) Math.log10(v) : (float) v;
    }

    public float zRender(float v) {
        return this.zLog ? (float) Math.log10(v) : v;
    }

    public float zRender(double v) {
        return this.zLog ? (float) Math.log10(v) : (float) v;
    }

    public float transformXDis(float len) {
        return transform_x(len) - transform_x(0.0f);
    }

    public float transformYDis(float len) {
        return transform_y(len) - transform_y(0);
    }

    public float[] transformArray(float x, float y, float z) {
        return new float[]{transform_x(x), transform_y(y), transform_z(z)};
    }

    public Vector3f transform(float x, float y, float z) {
        return new Vector3f(transform_x(x), transform_y(y), transform_z(z));
    }

    public float[] transformf(Coordinate p) {
        return new float[]{transform_x((float) p.x), transform_y((float) p.y), transform_z((float) p.z)};
    }

    public double[] transform(Coordinate p) {
        return new double[]{transform_x(p.x), transform_y(p.y), transform_z(p.z)};
    }

    public Vector3f transform(Vector3f p) {
        return transform(p.x, p.y, p.z);
    }

    public static float[] toArray(Vector3f vec) {
        return new float[] {vec.x, vec.y, vec.z};
    }

    /**
     * Clone
     * @return Cloned transform
     */
    public Object clone() {
        Transform transform = new Transform(new Extent(xmin, xmax, ymin, ymax, zmin, zmax));
        transform.aspectType = this.aspectType;
        transform.zScale = this.zScale;
        transform.xLog = this.xLog;
        transform.yLog = this.yLog;
        transform.zLog = this.zLog;

        return transform;
    }
}
