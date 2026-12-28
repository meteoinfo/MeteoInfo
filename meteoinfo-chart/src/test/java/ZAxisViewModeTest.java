import org.meteoinfo.chart.jogl.Axes;
import org.meteoinfo.geometry.Extent;

/**
 * Regression test: explicit Z limits set while a new axes is in its automatic
 * 2-D view must survive the switch to the 3-D camera.
 */
public class ZAxisViewModeTest {

    public static void main(String[] args) {
        Axes plot = new Axes();
        check(plot.is2D(), "a new axes should start in its automatic 2-D view");

        plot.setZMinMax(0, 100);
        checkZRange(plot, 0, 100, "zlim() called before rotating the camera");

        // The Python view(3) sets the rotation (angle Y) before the elevation
        // (angle X); both are set while is2D() is still true for the first call.
        plot.setAngleY(45);
        plot.setAngleX(-45);
        check(!plot.is2D(), "rotating away from the top view should enable 3-D");
        checkZRange(plot, 0, 100, "zlim() called before view(3)");
        check(plot.getZAxis().getMinValue() == 0.0
                && plot.getZAxis().getMaxValue() == 100.0,
                "the Z tick range should cover the requested limits");

        // Returning to the 2-D view must not erase the limits either.
        plot.set2D(true);
        check(plot.is2D(), "set2D(true) should select the automatic 2-D view");
        checkZRange(plot, 0, 100, "returning to view(2)");

        // An explicit range that does not include zero must be kept as well;
        // the unit fallback would also place planar data outside the 2-D axes.
        Axes offset = new Axes();
        offset.setZMinMax(10, 60);
        checkZRange(offset, 10, 60, "an explicit Z range above zero");
        offset.setAngleY(45);
        offset.setAngleX(-45);
        checkZRange(offset, 10, 60, "an explicit Z range above zero in 3-D");

        // A genuinely planar extent (no Z span) still gets the unit fallback
        // range needed by the transform matrix.
        Axes planar = new Axes();
        planar.setDrawExtent(new Extent(0, 10, 0, 10));
        check(planar.is2D(), "a planar extent should be displayed in 2-D");
        checkZRange(planar, 0, 1, "a planar extent without a Z span");

        System.out.println("OK: Z limits survive 2-D/3-D view changes");
    }

    private static void checkZRange(Axes plot, double min, double max, String context) {
        Extent axes = plot.getAxesExtent();
        check(axes.minZ == min && axes.maxZ == max,
                context + ": expected axes Z " + min + ".." + max
                        + " but was " + axes.minZ + ".." + axes.maxZ);
        Extent draw = plot.getDrawExtent();
        check(draw.minZ == min && draw.maxZ == max,
                context + ": expected draw Z " + min + ".." + max
                        + " but was " + draw.minZ + ".." + draw.maxZ);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
