package kz.signtech.crm.audit;

import org.hibernate.envers.RevisionListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Заполняет автора ревизии. Envers создаёт listener сам (не Spring), поэтому берём данные
 * из thread-local контекстов: SecurityContext и текущего HTTP-запроса.
 * Вебхук сайта и фоновые задачи — автора нет (null).
 */
public class RevisionAuthorListener implements RevisionListener {

    @Override
    public void newRevision(Object revisionEntity) {
        Revision revision = (Revision) revisionEntity;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            revision.setManagerId(Long.valueOf(jwt.getToken().getSubject()));
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String requestId = attrs.getRequest().getHeader("X-Request-Id");
            if (requestId != null && requestId.length() <= 64) {
                revision.setRequestId(requestId);
            }
        }
    }
}
