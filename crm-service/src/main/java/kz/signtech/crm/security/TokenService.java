package kz.signtech.crm.security;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import kz.signtech.crm.manager.Manager;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

    private final JwtEncoder encoder;
    private final CrmSecurityProperties props;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, CrmSecurityProperties props, Clock clock) {
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    public IssuedToken issue(Manager m) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(props.accessTokenTtl());
        List<String> authorities = new ArrayList<>();
        m.getRole().getSections().forEach(s -> authorities.add(s.authority()));
        authorities.add("ROLE_" + m.getRole().getCode());

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("crm")
                .subject(String.valueOf(m.getId()))
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(JwtClaims.LOGIN, m.getLogin())
                .claim(JwtClaims.NAME, m.getFullName())
                .claim(JwtClaims.ALL_BRANCHES, m.getRole().isAllBranches())
                .claim(JwtClaims.AUTHORITIES, authorities);
        if (m.getBranch() != null) {
            claims.claim(JwtClaims.BRANCH, m.getBranch().getId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(token, expiresAt);
    }

    public record IssuedToken(String value, Instant expiresAt) {
    }
}
