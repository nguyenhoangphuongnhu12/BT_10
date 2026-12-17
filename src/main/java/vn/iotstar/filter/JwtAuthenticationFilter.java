package vn.iotstar.filter;

import java.io.IOException;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.nimbusds.jwt.JWTClaimsSet;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import vn.iotstar.exceptions.InvalidJwtException;
import vn.iotstar.exceptions.InvalidJwtException.Reason;
import vn.iotstar.services.JwtService;
import vn.iotstar.services.TokenService;

/**
 * Buoc 6 (bai giang): doc header "Authorization: Bearer &lt;token&gt;", xac thuc JWT
 * va dat Authentication vao SecurityContext.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    /** Endpoint cong khai khong doc token. /auth/logout-all KHONG nam trong danh sach nay. */
    private static final Set<String> PUBLIC_AUTH_PATHS =
            Set.of("/auth/signup", "/auth/login", "/auth/refresh", "/auth/logout");

    private final HandlerExceptionResolver handlerExceptionResolver;

    private final JwtService jwtService;
    private final TokenService tokenService;
    private final UserDetailsService userDetailsService;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            TokenService tokenService,
            UserDetailsService userDetailsService,
            // Sua loi slide: Spring Boot co 2 bean HandlerExceptionResolver -> can @Qualifier
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver) {
        this.jwtService = jwtService;
        this.tokenService = tokenService;
        this.userDetailsService = userDetailsService;
        this.handlerExceptionResolver = handlerExceptionResolver;
    }

    /** Token cu bi loi khong duoc lam hong viec dang nhap, lam moi hay dang xuat. */
    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return PUBLIC_AUTH_PATHS.contains(
                request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            // Khong co token -> de AuthorizationFilter quyet dinh (endpoint bao ve tra 403)
            filterChain.doFilter(request, response);
            return;
        }
        try {
            final String jwt = authHeader.substring(7);
            // Verify 1 lan: parse -> alg -> chu ky -> exp -> iss (loi -> InvalidJwtException)
            final JWTClaimsSet claims = jwtService.verifyToken(jwt);
            if (tokenService.isRevoked(claims.getJWTID())) {
                throw new InvalidJwtException(Reason.REVOKED, "JWT has been revoked");
            }
            final String userEmail = claims.getSubject();

            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            if (authentication == null) {
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(userEmail);

                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        } catch (Exception exception) {
            // Token loi / het han / da thu hoi -> GlobalExceptionHandler tra 401
            handlerExceptionResolver.resolveException(request, response, null, exception);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
