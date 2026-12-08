package cz.inovatika.sdnnt.utils;

import javax.servlet.http.HttpServletRequest;
import java.net.InetAddress;

public class IPAddressUtils {

    private IPAddressUtils() {}

    public static boolean isLocalAddress(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();
        if (remoteAddress == null) {
            return false;
        }
        try {
            return InetAddress.ofLiteral(remoteAddress).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
