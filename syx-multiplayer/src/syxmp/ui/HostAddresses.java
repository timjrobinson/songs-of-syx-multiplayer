package syxmp.ui;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/** This PC's IPv4 addresses, for the host's panel (LAN and VPN-style adapters such as Tailscale). */
public final class HostAddresses {

    private static String cached;
    private static long cachedAt;

    private HostAddresses() {
    }

    public static String text() {
        long now = System.currentTimeMillis();
        if (cached != null && now - cachedAt < 30_000)
            return cached;
        StringBuilder sb = new StringBuilder();
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback())
                    continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (!(a instanceof Inet4Address) || a.isLinkLocalAddress())
                        continue;
                    sb.append(sb.length() > 0 ? ",  " : "").append(a.getHostAddress());
                }
            }
        } catch (Exception e) {
            // no addresses to show
        }
        cached = sb.length() == 0 ? "?" : sb.toString();
        cachedAt = now;
        return cached;
    }
}
