package vn.garage.identity.infrastructure;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionValidityFilterTest {
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void returns503WhenTransactionCannotBeOpenedForValidityCheck() throws Exception {
        var service = mock(SessionValidityService.class);
        when(service.valid(any())).thenThrow(new CannotCreateTransactionException("DB down"));
        authenticateStaff();

        var request = new MockHttpServletRequest("GET", "/api/staff/repair-orders");
        request.setServletPath("/api/staff/repair-orders");
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);

        new SessionValidityFilter(service, true).doFilter(request, response, chain);

        assertEquals(503, response.getStatus());
        assertTrue(response.getContentType().contains("charset=UTF-8"));
        assertTrue(response.getContentAsString().contains("IDENTITY_UNAVAILABLE"));
        verifyNoInteractions(chain);
    }

    @Test
    void doesNotSwallowDataAccessExceptionThrownByDownstreamController() throws Exception {
        var service = mock(SessionValidityService.class);
        when(service.valid(any())).thenReturn(true);
        authenticateStaff();

        var request = new MockHttpServletRequest("GET", "/api/staff/repair-orders");
        request.setServletPath("/api/staff/repair-orders");
        var response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> { throw new DataAccessResourceFailureException("downstream db error"); };

        assertThrows(DataAccessResourceFailureException.class,
                () -> new SessionValidityFilter(service, false).doFilter(request, response, chain));
    }

    @Test
    void clearsCookieAndReturns401Utf8WhenSessionIsRevoked() throws Exception {
        var service = mock(SessionValidityService.class);
        when(service.valid(any())).thenReturn(false);
        authenticateStaff();

        var request = new MockHttpServletRequest("GET", "/api/auth/me");
        request.setServletPath("/api/auth/me");
        request.getSession(true);
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);

        new SessionValidityFilter(service, true).doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().contains("charset=UTF-8"));
        assertTrue(response.getContentAsString().contains("SESSION_REVOKED"));
        String setCookie = response.getHeader("Set-Cookie");
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("JSESSIONID="));
        assertTrue(setCookie.contains("Max-Age=0"));
        assertTrue(setCookie.contains("Secure"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(chain);
    }

    private static void authenticateStaff() {
        var principal = new GaragePrincipal(10L, "staff", "Staff", "STAFF", 1L, "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }
}
