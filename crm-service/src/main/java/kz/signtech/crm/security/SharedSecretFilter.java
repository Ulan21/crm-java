package kz.signtech.crm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Аутентификация по общему секрету в заголовке. Используется для вебхуков сайта (X-Webhook-Secret)
 * и для вызовов между сервисами (X-Internal-Token).
 */
class SharedSecretFilter extends OncePerRequestFilter {

    static final String WEBHOOK_HEADER = "X-Webhook-Secret";
    static final String INTERNAL_HEADER = "X-Internal-Token";
    static final String INTEGRATION = "INTEGRATION";
    static final String INTERNAL = "INTERNAL";

    private final String header;
    private final byte[] secret;
    private final String authority;

    SharedSecretFilter(String header, String secret, String authority) {
        this.header = header;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.authority = authority;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(header);
        // Сравнение за постоянное время — чтобы секрет нельзя было подобрать по задержке ответа
        if (provided != null && MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8))) {
            var auth = new UsernamePasswordAuthenticationToken(
                    authority.toLowerCase(), null, List.of(new SimpleGrantedAuthority(authority)));
            SecurityContextHolder.getContext().setAuthentication(auth);
        }
        chain.doFilter(request, response);
    }
}
