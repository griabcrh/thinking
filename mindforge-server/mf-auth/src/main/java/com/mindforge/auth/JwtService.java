package com.mindforge.auth;

import com.mindforge.common.config.MindForgeProperties;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * 本地 JWT 签发/校验（HS256，§15/§18）。不依赖外部，密钥与 TTL 取自 §5 配置。
 * 替换原"不可验证的 base64 占位 token"，使登录态可被服务端验签校验。
 */
@Slf4j
@Service
public class JwtService {

    private final SecretKey key;
    private final long ttlSeconds;

    public JwtService(MindForgeProperties props) {
        MindForgeProperties.Auth.Jwt cfg = props.getAuth().getJwt();
        this.key = Keys.hmacShaKeyFor(cfg.getSecret().getBytes(StandardCharsets.UTF_8));
        this.ttlSeconds = cfg.getTtlSeconds();
    }

    /** 签发 access token：sub=userId，含 iat/exp。 */
    public String sign(String userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key)
                .compact();
    }

    /**
     * 校验并解析：返回 token 主体（userId）；签名无效/过期/格式错一律返回 null（不抛）。
     */
    public String verify(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            return Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload().getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("JWT 校验失败: {}", e.getMessage());
            return null;
        }
    }
}
