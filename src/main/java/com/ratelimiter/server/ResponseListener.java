package com.ratelimiter.server;

/**
 * Gets told about every request the server answers (accepted or rejected).
 * The metrics collector implements this.
 *
 * <p>Called on the client threads, so implementations must be thread-safe and fast.
 */
@FunctionalInterface
public interface ResponseListener {

    void onResponse(ApiRequest request, ApiResponse response);
}
