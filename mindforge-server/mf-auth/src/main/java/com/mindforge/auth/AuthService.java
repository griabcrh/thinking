package com.mindforge.auth;

import com.mindforge.user.UserService;
import com.mindforge.user.model.User;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 认证服务（§18）。微信 code2session（桩：用 code 当 openid）/ Web 登录映射到真实 MySQL 用户，
 * 颁发<b>本地 HS256 真 JWT</b>（{@link JwtService}，可服务端验签）。微信换 openid 仍需联网，
 * 本地不可达故沿用 code 占位；JWT 签发/校验已是真实实现。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserService userService;
    private final JwtService jwtService;

    /** 微信 code2session 静默登录（桩：用 code 当 openid key）。 */
    public LoginResult wxLogin(String code) {
        User u = userService.findOrCreate("wx:" + code, "wechat_mp");
        return toResult(u);
    }

    /** Web 账号 / 手机号登录（桩）。 */
    public LoginResult webLogin(String account) {
        User u = userService.findOrCreate("web:" + account, "web");
        return toResult(u);
    }

    private LoginResult toResult(User u) {
        String token = jwtService.sign(u.getId());
        return new LoginResult(token, u.getId(), u.getNickname(), u.getExperimentGroup());
    }

    @Data
    @AllArgsConstructor
    public static class LoginResult {
        private String token;
        private String userId;
        private String nickname;
        private String experimentGroup;
    }
}
