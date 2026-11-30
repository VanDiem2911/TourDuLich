package com.tourdulich.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenApiConfigTest {

    @Test
    void publicEndpointsAreNotMarkedAsNeedingAToken() {
        for (String path : new String[]{"/api/tours", "/api/tours/{id}", "/api/categories", "/api/auth/login",
                "/api/auth/register", "/api/auth/refresh", "/api/auth/logout", "/api/contacts", "/api/ai/chat",
                "/api/tracking/events", "/api/payments/webhook", "/api/health"}) {
            assertFalse(OpenApiConfig.needsToken(path), path);
        }
    }

    @Test
    void protectedEndpointsAreMarkedAsNeedingAToken() {
        for (String path : new String[]{"/api/admin/tours", "/api/admin/ai/keys", "/api/admin/tracking/summary",
                "/api/auth/me", "/api/auth/password", "/api/cart", "/api/cart/items/{tourId}", "/api/bookings",
                "/api/bookings/my-bookings", "/api/bookings/{id}/cancel", "/api/payments/simulate"}) {
            assertTrue(OpenApiConfig.needsToken(path), path);
        }
    }

    @Test
    void customizerAddsTheBearerRequirementOnlyToProtectedOperations() {
        OpenAPI api = new OpenAPI().paths(new Paths()
                .addPathItem("/api/tours", new PathItem().get(new Operation()))
                .addPathItem("/api/cart", new PathItem().get(new Operation()).delete(new Operation())));

        new OpenApiConfig().requireTokenWhereNeeded().customise(api);

        assertNull(api.getPaths().get("/api/tours").getGet().getSecurity());
        assertEquals(1, api.getPaths().get("/api/cart").getGet().getSecurity().size());
        assertTrue(api.getPaths().get("/api/cart").getDelete().getSecurity().get(0).containsKey("bearerAuth"));
    }
}
