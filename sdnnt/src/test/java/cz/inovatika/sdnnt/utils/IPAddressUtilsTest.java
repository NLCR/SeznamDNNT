package cz.inovatika.sdnnt.utils;

import org.easymock.EasyMock;
import org.junit.Test;

import javax.servlet.http.HttpServletRequest;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IPAddressUtilsTest {

    @Test
    public void acceptsIpv4AndIpv6Loopback() {
        assertTrue(isLocalAddress("127.0.0.1"));
        assertTrue(isLocalAddress("::1"));
        assertTrue(isLocalAddress("0:0:0:0:0:0:0:1"));
    }

    @Test
    public void rejectsHostnamesAndNonLoopbackAddresses() {
        assertFalse(isLocalAddress("localhost"));
        assertFalse(isLocalAddress("192.0.2.1"));
        assertFalse(isLocalAddress("2001:db8::1"));
        assertFalse(isLocalAddress(null));
    }

    private boolean isLocalAddress(String address) {
        HttpServletRequest request = EasyMock.createMock(HttpServletRequest.class);
        EasyMock.expect(request.getRemoteAddr()).andReturn(address);
        EasyMock.replay(request);
        return IPAddressUtils.isLocalAddress(request);
    }
}
