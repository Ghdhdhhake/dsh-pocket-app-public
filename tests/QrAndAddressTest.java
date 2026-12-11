import local.pocket.webapp.ConnectionAddress;
import local.pocket.webapp.QrDecoder;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class QrAndAddressTest {
    private static int passed;
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        passed++; System.out.println("PASS " + name);
    }
    private static void rejects(String text, boolean qr) {
        try { ConnectionAddress.parse(text, qr); } catch (Exception expected) { passed++; return; }
        throw new AssertionError("Unexpected accepted URL: " + text);
    }
    public static void main(String[] args) throws Exception {
        int w, h;
        byte[] gray;
        if (args.length > 0) {
            BufferedImage image = ImageIO.read(new File(args[0]));
            w=image.getWidth(); h=image.getHeight(); gray=new byte[w*h];
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int rgb=image.getRGB(x,y);
                gray[y*w+x]=(byte)((306*((rgb>>16)&255)+601*((rgb>>8)&255)+117*(rgb&255))>>10);
            }
        } else {
            w=320; h=320; gray=new byte[w*h];
            com.google.zxing.common.BitMatrix matrix = new com.google.zxing.qrcode.QRCodeWriter().encode("http://192.0.2.10:3081", com.google.zxing.BarcodeFormat.QR_CODE,w,h);
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) gray[y*w+x]=(byte)(matrix.get(x,y)?0:255);
        }
        String text = QrDecoder.decode(gray, w, h);
        check("http://192.0.2.10:3081".equals(text), "QR decoded by shipping decoder");
        for (int rotation = 1; rotation <= 3; rotation++) {
            byte[] rotated = new byte[gray.length];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) rotated[x * h + h - 1 - y] = gray[y * w + x];
            int oldW = w; w = h; h = oldW; gray = rotated;
            check(text.equals(QrDecoder.decode(gray, w, h)), "QR rotation " + rotation * 90);
        }
        check(QrDecoder.decode(new byte[640 * 480], 640, 480) == null, "blank preview keeps scanning");
        check(QrDecoder.decode(new byte[1], 640, 480) == null, "truncated preview rejected");
        ConnectionAddress scanned = ConnectionAddress.parse(text, true);
        check(scanned.origin.equals("http://192.0.2.10:3081/"), "plugin URL saved as origin");
        check(ConnectionAddress.parse("192.0.2.25", false).origin.equals("http://192.0.2.25:3081/"), "manual entry keeps 3081 default");
        check(ConnectionAddress.parse("http://192.0.2.25", true).origin.equals("http://192.0.2.25/"), "QR preserves standard HTTP port");
        check(ConnectionAddress.parse("http://192.0.2.25/", false).origin.equals("http://192.0.2.25/"), "complete manual HTTP URL keeps port 80");
        check(ConnectionAddress.parse("https://example.com", true).origin.equals("https://example.com/"), "HTTPS QR accepted");
        check(ConnectionAddress.parse("http://[2001:db8::1]:3081/", true).origin.equals("http://[2001:db8::1]:3081/"), "IPv6 accepted");
        ConnectionAddress token = ConnectionAddress.parse("http://192.0.2.10:3081/?token=123456", true);
        check(!token.origin.contains("token") && token.launchUrl.endsWith("?token=123456"), "optional CLI token only in launch URL");
        rejects("javascript:alert(1)", true); rejects("file:///etc/passwd", true); rejects("intent://host", true);
        rejects("192.0.2.10:3081", true); rejects("https://user:pass@example.com/", true);
        rejects("http://192.0.2.10:0", true); rejects("http://192.0.2.10:65536", true);
        rejects("http://example.com/other", true); rejects("http://example.com/#secret", true);
        rejects("http://example.com/?unexpected=1", true); rejects("http://example.com/?token=1&other=2", true);
        rejects("http://example.com/?token=123", false); rejects("", false); rejects("not a url", false);
        System.out.println("All " + passed + " checks passed.");
    }
}
