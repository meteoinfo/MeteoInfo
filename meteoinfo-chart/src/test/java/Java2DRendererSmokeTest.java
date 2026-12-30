import org.meteoinfo.chart.Figure;
import org.meteoinfo.chart.graphic.Graphic;
import org.meteoinfo.chart.graphic.GraphicCollection;
import org.meteoinfo.chart.axes.Axes;
import org.meteoinfo.chart.axes.AxesJava2DRenderer;
import org.meteoinfo.chart.axes.EarthAxes;
import org.meteoinfo.chart.axes.EarthAxesJava2DRenderer;
import org.meteoinfo.chart.axes.MapAxes;
import org.meteoinfo.chart.axes.MapAxesJava2DRenderer;
import org.meteoinfo.chart.axes.PieAxes;
import org.meteoinfo.chart.axes.PieAxesJava2DRenderer;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.LineString;
import org.meteoinfo.geometry.legend.PolylineBreak;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Smoke test for the parallel Java2D renderer hierarchy.  JOGL must remain the
 * default; selecting Java2D must draw a 2-D axes and provide coordinate
 * mapping, and specialized axes must select their matching renderer.
 */
public class Java2DRendererSmokeTest {

    public static void main(String[] args) throws Exception {
        Figure figure = new Figure();
        check(!figure.isJava2D(), "JOGL must be the default renderer");
        figure.setBackground(Color.WHITE);
        figure.setAntialias(true);

        Axes axes = new Axes();
        axes.setBackground(Color.WHITE);
        axes.getXAxis().setLabel("X");
        axes.getXAxis().setDrawLabel(true);
        axes.getYAxis().setLabel("Y");
        axes.getYAxis().setDrawLabel(true);
        List<Coordinate> coordinates = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            coordinates.add(new Coordinate(i, i * i / 10.0));
        }
        PolylineBreak lb = new PolylineBreak();
        lb.setColor(Color.BLUE);
        lb.setWidth(2.0f);
        GraphicCollection lines = new GraphicCollection();
        lines.add(new Graphic(new LineString(coordinates), lb));
        axes.addGraphic(lines);
        figure.addPlot(axes);

        check(figure.isJava2DCapable(), "a 2-D axes must be Java2D capable");
        check(axes.getJava2DRenderer() instanceof AxesJava2DRenderer,
                "axes must use AxesJava2DRenderer");
        check(axes.getJava2DRenderer() == axes.getJava2DRenderer(),
                "Java2D renderer must be cached");

        figure.useJava2DRenderer();
        check(figure.isJava2D(), "figure must remember the selected renderer");
        int width = 700;
        int height = 500;
        BufferedImage image = new BufferedImage(width, height,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            figure.draw(g, new Rectangle2D.Double(0, 0, width, height));
        } finally {
            g.dispose();
        }
        int nonWhite = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = image.getRGB(x, y);
                if ((rgb & 0x00FFFFFF) != 0x00FFFFFF && (rgb >>> 24) != 0) {
                    nonWhite++;
                }
            }
        }
        check(nonWhite > 1000, "Java2D drawing produced too few pixels: " + nonWhite);

        Point2D screen = axes.getJava2DRenderer().dataToScreen(2.0, 3.0);
        Point2D data = axes.getJava2DRenderer().screenToData(screen.getX(),
                height - screen.getY());
        check(Math.abs(data.getX() - 2.0) < 1.0e-6
                        && Math.abs(data.getY() - 3.0) < 1.0e-6,
                "Java2D coordinate round trip failed: " + data);

        check(new MapAxes().getJava2DRenderer() instanceof MapAxesJava2DRenderer,
                "map axes must use MapAxesJava2DRenderer");
        check(new PieAxes().getJava2DRenderer() instanceof PieAxesJava2DRenderer,
                "pie axes must use PieAxesJava2DRenderer");
        check(new EarthAxes().getJava2DRenderer() instanceof EarthAxesJava2DRenderer,
                "earth axes must use EarthAxesJava2DRenderer");

        Axes threeD = new Axes();
        threeD.set2D(false);
        Figure threeDFigure = new Figure();
        threeDFigure.addPlot(threeD);
        check(!threeDFigure.isJava2DCapable(),
                "3-D axes must keep the JOGL rendering path");
        System.out.println("OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
