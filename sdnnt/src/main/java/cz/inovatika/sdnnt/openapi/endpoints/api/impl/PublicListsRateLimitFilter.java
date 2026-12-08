package cz.inovatika.sdnnt.openapi.endpoints.api.impl;

import cz.inovatika.sdnnt.Options;
import cz.inovatika.sdnnt.openapi.endpoints.api.ListsApi;
import org.json.JSONObject;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.ResourceInfo;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.Provider;

@Provider
public final class PublicListsRateLimitFilter implements ContainerRequestFilter {
    private final ClientRequestRateLimiter changes = limiter("changes", 120, 20);
    private final ClientRequestRateLimiter info = limiter("info", 300, 30);

    @Context
    private ResourceInfo resourceInfo;

    @Context
    private HttpServletRequest request;

    @Override
    public void filter(ContainerRequestContext context) {
        if (resourceInfo.getResourceClass() != ListsApi.class) {
            return;
        }

        ClientRequestRateLimiter limiter = switch (resourceInfo.getResourceMethod().getName()) {
            case "changes" -> changes;
            case "info" -> info;
            default -> null;
        };
        if (limiter == null) {
            return;
        }

        long retryAfter = limiter.retryAfterSeconds(request.getRemoteAddr());
        if (retryAfter > 0) {
            context.abortWith(Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, retryAfter)
                    .header("Access-Control-Expose-Headers", HttpHeaders.RETRY_AFTER)
                    .type(MediaType.APPLICATION_JSON_TYPE)
                    .entity(new JSONObject().put("error", "Too many requests from this client; Please wait and retry").toString())
                    .build());
        }
    }

    private static ClientRequestRateLimiter limiter(String endpoint, int defaultRate, int defaultBurst) {
        Options options = Options.getInstance();
        String prefix = "openapi.rateLimit." + endpoint;
        int rate = Math.max(1, options.intKey(prefix + ".requestsPerMinute", defaultRate));
        int burst = Math.max(1, options.intKey(prefix + ".burst", defaultBurst));
        return new ClientRequestRateLimiter(rate, burst, System::nanoTime);
    }
}
