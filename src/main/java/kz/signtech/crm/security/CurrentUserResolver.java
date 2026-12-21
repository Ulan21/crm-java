package kz.signtech.crm.security;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Подставляет {@link CurrentUser} в параметры методов контроллеров. */
public class CurrentUserResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return CurrentUser.class.equals(parameter.getParameterType());
    }

    @Override
    public CurrentUser resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)) {
            throw new IllegalStateException("Запрос без JWT-аутентификации");
        }
        return fromJwt(token.getToken());
    }

    static CurrentUser fromJwt(Jwt jwt) {
        Set<Section> sections = EnumSet.noneOf(Section.class);
        List<String> authorities = jwt.getClaimAsStringList(JwtClaims.AUTHORITIES);
        if (authorities != null) {
            for (Section s : Section.values()) {
                if (authorities.contains(s.authority())) {
                    sections.add(s);
                }
            }
        }
        Object branch = jwt.getClaim(JwtClaims.BRANCH);
        return new CurrentUser(
                Long.valueOf(jwt.getSubject()),
                jwt.getClaimAsString(JwtClaims.LOGIN),
                jwt.getClaimAsString(JwtClaims.NAME),
                branch == null ? null : ((Number) branch).longValue(),
                Boolean.TRUE.equals(jwt.getClaimAsBoolean(JwtClaims.ALL_BRANCHES)),
                sections);
    }
}
