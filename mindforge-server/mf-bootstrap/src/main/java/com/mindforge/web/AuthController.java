package com.mindforge.web;

import com.mindforge.auth.AuthService;
import com.mindforge.common.api.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 登录（§18）。颁发本地 HS256 真 JWT，首登分配 Holdout 组。 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    public record WxLoginReq(String code) {
    }

    public record WebLoginReq(String account) {
    }

    @PostMapping("/wx-login")
    public R<AuthService.LoginResult> wxLogin(@RequestBody WxLoginReq req) {
        return R.ok(authService.wxLogin(req.code()));
    }

    @PostMapping("/login")
    public R<AuthService.LoginResult> login(@RequestBody WebLoginReq req) {
        return R.ok(authService.webLogin(req.account()));
    }
}
