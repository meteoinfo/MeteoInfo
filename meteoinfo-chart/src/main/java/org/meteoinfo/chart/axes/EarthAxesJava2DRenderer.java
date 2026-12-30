package org.meteoinfo.chart.axes;

/**
 * Java2D renderer for {@link EarthAxes}.  Earth axes use GPU shaders for the
 * globe surface, volume and image textures, so a faithful 2-D Java2D
 * reimplementation is not possible.  The base 3-D fallback embeds the last
 * JOGL frame (when one is available); vector export of figures containing
 * Earth/3-D axes falls back to JOGL rasterization.
 */
public class EarthAxesJava2DRenderer extends AxesJava2DRenderer {

    public EarthAxesJava2DRenderer(EarthAxes plot) {
        super(plot);
    }
}
