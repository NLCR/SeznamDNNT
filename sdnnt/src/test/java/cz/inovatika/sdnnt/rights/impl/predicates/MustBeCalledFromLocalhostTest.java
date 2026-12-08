package cz.inovatika.sdnnt.rights.impl.predicates;

import org.easymock.EasyMock;
import org.junit.Test;

import javax.servlet.http.HttpServletRequest;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MustBeCalledFromLocalhostTest {

    private static final int MAINTENANCE_PORT = 8081;

    @Test
    public void permitsDirectLoopbackOnMaintenancePort() {
        MustBeCalledFromLocalhost predicate = new MustBeCalledFromLocalhost(MAINTENANCE_PORT);

        assertTrue(predicate.permit(mockRequest(MAINTENANCE_PORT, "127.0.0.1")));
        assertTrue(predicate.permit(mockRequest(MAINTENANCE_PORT, "::1")));
    }

    @Test
    public void deniesNonLoopbackOnMaintenancePort() {
        MustBeCalledFromLocalhost predicate = new MustBeCalledFromLocalhost(MAINTENANCE_PORT);

        assertFalse(predicate.permit(mockRequest(MAINTENANCE_PORT, "192.0.2.1")));
    }

    @Test
    public void deniesLoopbackOnPublicPort() {
        MustBeCalledFromLocalhost predicate = new MustBeCalledFromLocalhost(MAINTENANCE_PORT);

        assertFalse(predicate.permit(mockRequest(8080, "127.0.0.1")));
    }

    @Test
    public void deniesRequestsWhenMaintenancePortIsDisabled() {
        MustBeCalledFromLocalhost predicate = new MustBeCalledFromLocalhost(0);

        assertFalse(predicate.permit(mockRequest(MAINTENANCE_PORT, "127.0.0.1")));
    }

    private HttpServletRequest mockRequest(int localPort, String address) {
        HttpServletRequest request = EasyMock.createMock(HttpServletRequest.class);
        EasyMock.expect(request.getLocalPort()).andStubReturn(localPort);
        EasyMock.expect(request.getRemoteAddr()).andStubReturn(address);
        EasyMock.replay(request);
        return request;
    }
}
