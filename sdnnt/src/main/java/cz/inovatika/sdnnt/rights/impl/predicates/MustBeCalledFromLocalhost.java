package cz.inovatika.sdnnt.rights.impl.predicates;

import cz.inovatika.sdnnt.rights.Predicate;
import cz.inovatika.sdnnt.utils.IPAddressUtils;

import javax.servlet.http.HttpServletRequest;

/**
 * Allows direct loopback requests to the dedicated maintenance connector.
 */
public class MustBeCalledFromLocalhost implements Predicate {
    private static final String MAINTENANCE_PORT_PROPERTY = "sdnnt.maintenance.port";

    private final int maintenancePort;

    public MustBeCalledFromLocalhost() {
        this(Integer.getInteger(MAINTENANCE_PORT_PROPERTY, 0));
    }

    MustBeCalledFromLocalhost(int maintenancePort) {
        this.maintenancePort = maintenancePort;
    }

    @Override
    public boolean permit(HttpServletRequest req) {
        return maintenancePort > 0 && maintenancePort <= 65535
                && req.getLocalPort() == maintenancePort
                && IPAddressUtils.isLocalAddress(req);
    }
}
