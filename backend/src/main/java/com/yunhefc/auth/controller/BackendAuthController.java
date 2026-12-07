package com.yunhefc.auth.controller;

import com.yunhefc.auth.application.AdminHandoffService;
import com.yunhefc.auth.application.AuthService;
import com.yunhefc.auth.dto.AuthDtos.AdminTicketExchangeRequest;
import com.yunhefc.auth.dto.AuthDtos.AuthResult;
import com.yunhefc.auth.dto.AuthDtos.BLoginResponse;
import com.yunhefc.auth.dto.AuthDtos.BMeView;
import com.yunhefc.auth.dto.AuthDtos.LoginRequest;
import com.yunhefc.common.api.ApiResponse;
import com.yunhefc.common.config.LoginRateLimitProperties;
import com.yunhefc.common.ratelimit.RedisRateLimiter;
import com.yunhefc.common.security.AuthSessionService;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.security.Hashing;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.security.SessionKeys;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/b")
@RequiredArgsConstructor
public class BackendAuthController {

    private final AuthService authService;
    private final AdminHandoffService adminHandoffService;
    private final AuthSessionService authSessionService;
    private final RedisRateLimiter rateLimiter;
    private final LoginRateLimitProperties loginRateLimit;

    @GetMapping("/auth/csrf")
    public ApiResponse<Map<String, String>> csrf(CsrfToken token) {
        return ApiResponse.ok(Map.of("token", token.getToken(), "headerName", token.getHeaderName()));
    }

    @PostMapping("/auth/login")
    public ApiResponse<BLoginResponse> login(@Valid @RequestBody LoginRequest request,
                                             HttpServletRequest servletRequest,
                                             HttpServletResponse response) {
        rateLimiter.check("login:" + Hashing.sha256(request.phone()) + ":" + servletRequest.getRemoteAddr(),
                loginRateLimit.maxAttempts(), loginRateLimit.window());
        AuthResult result = authService.login(request, true);
        String csrfToken = authSessionService.establish(
                servletRequest, response, SessionKeys.B_USER_ID, result.user().id());
        return ApiResponse.ok(new BLoginResponse(result.user(), result.permissions(), csrfToken));
    }

    /** C→B 免登录交接：票据即凭证，兑换后建立独立 B 会话。 */
    @PostMapping("/auth/admin-ticket/exchange")
    public ApiResponse<BLoginResponse> exchangeTicket(
            @Valid @RequestBody AdminTicketExchangeRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse response) {
        AuthResult result = adminHandoffService.consume(request.ticket());
        String csrfToken = authSessionService.establish(
                servletRequest, response, SessionKeys.B_USER_ID, result.user().id());
        return ApiResponse.ok(new BLoginResponse(result.user(), result.permissions(), csrfToken));
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        authSessionService.logout(request);
        return ApiResponse.ok();
    }

    @GetMapping("/me")
    @PreAuthorize("@backendPermissionGuard.hasBackendPermission(authentication)")
    public ApiResponse<BMeView> me() {
        AuthPrincipal principal = CurrentUser.principal();
        AuthResult result = authService.meResult(principal.userId());
        return ApiResponse.ok(new BMeView(result.user(), result.permissions(),
                authService.sections(result.user().roles(), result.permissions())));
    }
}
