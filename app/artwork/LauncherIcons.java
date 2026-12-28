// From the repo root: java -Djava.awt.headless=true app/artwork/LauncherIcons.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

class LauncherIcons {
    // Android exposes the central 72 dp of a 108 dp adaptive layer.
    private static final int VIEW = 512, LAYER = 768;

    public static void main(String[] args) throws IOException {
        var bleed = ImageIO.read(new File("app/artwork/heart.png"));
        var original = ImageIO.read(new File("app/artwork/heart-phone.png"));
        if (bleed.getWidth() != LAYER || bleed.getHeight() != LAYER ||
            original.getWidth() != 556 || original.getHeight() != 574)
            throw new IllegalArgumentException("Unexpected artwork dimensions");

        // Use the selected woven strap photo. Keep the presentation sheet's white
        // corners outside the artwork and let the launcher supply the outer mask.
        var phone = new BufferedImage(LAYER, LAYER, BufferedImage.TYPE_INT_RGB);
        var g = phone.createGraphics();
        g.drawImage(bleed, 0, 0, null);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        // Feather the fabric into the extra launcher bleed outside the strap.
        for (int i = 0; i < 24; i++) {
            g.setClip(new java.awt.geom.RoundRectangle2D.Double(159+i, 160+i, 450-2*i, 458-2*i, 252-2*i, 252-2*i));
            g.setComposite(AlphaComposite.SrcOver.derive(1f / (24-i)));
            g.drawImage(original, 153, 150, 466, 481, null);
        }
        g.dispose();

        int inset = (LAYER - VIEW) / 2;
        ImageIO.write(phone.getSubimage(inset, inset, VIEW, VIEW), "png",
            new File("app/src/main/ic_launcher-playstore.png"));
        export("app", phone);
        export("wear", bleed);
    }

    private static void export(String module, BufferedImage artwork) throws IOException {
        String[] names = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        int[] sizes = {108, 162, 216, 324, 432};
        for (int i = 0; i < sizes.length; i++) {
            int side = sizes[i];
            var front = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            var back = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            var g = back.createGraphics();
            g.setColor(new Color(0xF1E3D2));
            g.fillRect(0, 0, side, side);
            g.dispose();
            g = front.createGraphics();
            g.drawImage(artwork.getScaledInstance(side, side, Image.SCALE_AREA_AVERAGING), 0, 0, null);
            g.dispose();
            var dir = new File(module + "/src/main/res/mipmap-" + names[i]);
            ImageIO.write(front, "png", new File(dir, "ic_launcher_foreground.png"));
            ImageIO.write(back, "png", new File(dir, "ic_launcher_background.png"));
        }
    }
}
