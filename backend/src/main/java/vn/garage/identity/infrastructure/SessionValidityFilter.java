package vn.garage.identity.infrastructure;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

public class SessionValidityFilter extends OncePerRequestFilter {
    private final SessionValidityService service;
    private final boolean secureCookie;

    public SessionValidityFilter(SessionValidityService service) {
        this(service, false);
    }

    public SessionValidityFilter(SessionValidityService service, boolean secureCookie) {
        this.service = service;
        this.secureCookie = secureCookie;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String path = request.getServletPath();
        boolean protectedEndpoint = path.startsWith("/api/staff/")
                || path.startsWith("/api/admin/")
                || path.equals("/api/auth/me");
        if (protectedEndpoint && auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof GaragePrincipal principal) {
            boolean valid;
            try {
                valid = service.valid(principal);
            } catch (DataAccessException | TransactionException ex) {
                response.setStatus(503);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":\"IDENTITY_UNAVAILABLE\",\"message\":\"Dịch vụ xác thực tạm thời không khả dụng.\"}");
                return;
            }
            if (!valid) {
                SecurityContextHolder.clearContext();
                if (request.getSession(false) != null) request.getSession(false).invalidate();
                response.addHeader("Set-Cookie", expiredSessionCookie(secureCookie));
                response.setStatus(401);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":\"SESSION_REVOKED\",\"message\":\"Phiên đăng nhập đã hết hiệu lực.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    static String expiredSessionCookie(boolean secure) {
        return "JSESSIONID=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax" + (secure ? "; Secure" : "");
    }
}
