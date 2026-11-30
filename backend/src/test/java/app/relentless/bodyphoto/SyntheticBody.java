package app.relentless.bodyphoto;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;

/**
 * A made-up body for tests: flat red shapes on blue, in fixed proportions of its height. No real person.
 * {@link FakeLandmarker} finds it the way the pose model finds a person.
 */
final class SyntheticBody {

    private SyntheticBody() {}

    /**
     * @param height the body's height in pixels, head top to soles
     * @param waistHalf half the waist's width, as a share of the height
     */
    static BufferedImage draw(int width, int imageHeight, double cx, double top, double height, double waistHalf) {
        BufferedImage image = new BufferedImage(width, imageHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(10, 20, 140));
        g.fillRect(0, 0, width, imageHeight);
        g.setColor(new Color(230, 20, 20));
        double h = height;
        g.fill(new Ellipse2D.Double(cx - 0.05 * h, top, 0.10 * h, 0.13 * h));
        g.fill(new java.awt.geom.Rectangle2D.Double(cx - 0.025 * h, top + 0.11 * h, 0.05 * h, 0.09 * h));
        g.fill(polygon(cx, top, h, new double[][] {
            {-0.13, 0.19},
            {0.13, 0.19},
            {0.12, 0.28},
            {waistHalf, 0.40},
            {0.11, 0.52},
            {0.10, 0.56},
            {-0.10, 0.56},
            {-0.11, 0.52},
            {-waistHalf, 0.40},
            {-0.12, 0.28}
        }));
        for (int side : new int[] {-1, 1}) {
            g.fill(polygon(cx, top, h, new double[][] {
                {side * 0.11, 0.52}, {side * 0.01, 0.56}, {side * 0.05, 0.95}, {side * 0.11, 0.95}
            }));
            g.fill(polygon(cx, top, h, new double[][] {
                {side * 0.05, 0.94}, {side * 0.11, 0.94}, {side * 0.12, 1.0}, {side * 0.04, 1.0}
            }));
            g.setStroke(new BasicStroke((float) (0.045 * h), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(cx + side * 0.12 * h, top + 0.21 * h, cx + side * 0.27 * h, top + 0.46 * h));
        }
        g.dispose();
        return image;
    }

    private static Polygon polygon(double cx, double top, double h, double[][] points) {
        Polygon p = new Polygon();
        for (double[] pt : points) {
            p.addPoint((int) Math.round(cx + pt[0] * h), (int) Math.round(top + pt[1] * h));
        }
        return p;
    }

    static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }
}
