package com.mayday.frameset.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 滑块人机验证码接口（公开匿名可访问，用于登录与注册前置人机校验）。
 */
@RestController
@RequestMapping("/api/v1/captcha/slider")
class SliderCaptchaController {

    private final SliderCaptchaService captcha;

    SliderCaptchaController(SliderCaptchaService captcha) {
        this.captcha = captcha;
    }

    /**
     * 获取一次新的拼图滑块挑战（强制 no-store 防止缓存复用）。
     */
    @GetMapping
    ResponseEntity<SliderCaptchaService.Challenge> challenge() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(captcha.createChallenge());
    }

    /**
     * 提交用户拖动的拼图偏移量与拖动耗时，校验通过后返回一次性验证凭证。
     */
    @PostMapping("/verify")
    ResponseEntity<VerifyResponse> verify(@Valid @RequestBody VerifyRequest request) {
        String ticket = captcha.verify(request.token(), request.offsetX(), request.durationMs());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new VerifyResponse(ticket));
    }

    /** 滑块验证请求体 */
    record VerifyRequest(
            @NotBlank @Size(max = 64) String token,
            @Min(0) @Max(400) int offsetX,
            @Min(0) @Max(120_000) long durationMs) {}

    /** 滑块验证通过后返回的一次性凭证 */
    record VerifyResponse(String ticket) {}
}
