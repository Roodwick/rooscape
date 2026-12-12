import java.awt.*;
import java.awt.font.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Rooscape's icon (client/src/main/resources/rooscape.png, the Linux zip's rooscape.png): a gold serif R on the interface's dark
 *  stone. Made once with FreeSerif Bold: java RooIcon.java /usr/share/fonts/truetype/freefont/FreeSerifBold.ttf rooscape.png 256 */
public final class RooIcon {
	public static void main(String[] a) throws Exception {
		int s = a.length > 2 ? Integer.parseInt(a[2]) : 256;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		RoundRectangle2D tile = new RoundRectangle2D.Double(s * 0.03, s * 0.03, s * 0.94, s * 0.94, s * 0.22, s * 0.22);
		g.setPaint(new RadialGradientPaint(s / 2f, s * 0.42f, s * 0.7f, new float[] {0f, 0.6f, 1f},
			new Color[] {new Color(0x5a4c38), new Color(0x33291d), new Color(0x17130d)}));
		g.fill(tile);
		g.setStroke(new BasicStroke(s * 0.03f));
		g.setColor(new Color(0x8a6d2f));
		g.draw(tile);
		Font f = Font.createFont(Font.TRUETYPE_FONT, new File(a[0])).deriveFont(Font.PLAIN, s * 0.82f);
		GlyphVector gv = f.createGlyphVector(g.getFontRenderContext(), "R");
		Rectangle2D b = gv.getVisualBounds();
		double scale = (s * 0.62) / b.getHeight();
		AffineTransform at = new AffineTransform();
		at.translate(s / 2.0 - b.getCenterX() * scale, s / 2.0 - b.getCenterY() * scale);
		at.scale(scale, scale);
		Shape r = at.createTransformedShape(gv.getOutline());
		g.translate(s * 0.025, s * 0.03);
		g.setColor(new Color(0, 0, 0, 200));
		g.fill(r);
		g.translate(-s * 0.025, -s * 0.03);
		g.setPaint(new GradientPaint(0, (float) r.getBounds2D().getMinY(), new Color(0xffe27a), 0, (float) r.getBounds2D().getMaxY(), new Color(0xc8902a)));
		g.fill(r);
		g.setStroke(new BasicStroke(s * 0.012f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x3a2a10));
		g.draw(r);
		g.dispose();
		ImageIO.write(img, "png", new File(a[1]));
	}
}
