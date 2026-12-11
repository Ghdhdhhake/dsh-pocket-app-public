package local.pocket.webapp;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Only origin URLs emitted by Pocket (optionally a one-time token query). */
public final class ConnectionAddress {
    public final String origin;
    public final String launchUrl;
    private ConnectionAddress(String origin, String launchUrl) { this.origin = origin; this.launchUrl = launchUrl; }
    public static ConnectionAddress parse(String raw, boolean scanned) throws URISyntaxException {
        String text = raw.trim();
        if (text.isEmpty() || text.length() > 4096) throw new IllegalArgumentException("Invalid address");
        boolean shorthand = !text.contains("://");
        if (shorthand) {
            if (scanned) throw new IllegalArgumentException("QR is not a web URL");
            text = "http://" + text;
        }
        URI uri = new URI(text);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if ((!scheme.equals("http") && !scheme.equals("https")) || host == null || uri.getUserInfo() != null || uri.getFragment() != null || uri.getPort() == 0 || uri.getPort() < -1 || uri.getPort() > 65535 || (uri.getPath() != null && !uri.getPath().isEmpty() && !uri.getPath().equals("/"))) throw new IllegalArgumentException("Invalid Pocket address");
        String query = uri.getRawQuery();
        if (query != null && (!scanned || !query.matches("token=[A-Za-z0-9%._~+\\-]{1,512}"))) throw new IllegalArgumentException("Unsupported query");
        int port = uri.getPort();
        if (shorthand && port == -1 && scheme.equals("http")) port = 3081;
        String base = new URI(scheme, null, host, port, "/", null, null).toASCIIString();
        return new ConnectionAddress(base, query == null ? base : base + "?" + query);
    }
}
