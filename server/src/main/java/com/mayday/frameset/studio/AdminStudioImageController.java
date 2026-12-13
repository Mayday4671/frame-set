package com.mayday.frameset.studio;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台 AI 合成台生图中继入口控制器，将前端二进制请求转发至服务端托管密钥的上游生图服务商。
 */
@RestController
class AdminStudioImageController {
    private final AdminStudioImageRelay relay;

    AdminStudioImageController(AdminStudioImageRelay relay) {
        this.relay = relay;
    }

    /** 使用后台配置的凭据转发生图请求。 */
    @PostMapping(value = "/api/admin/studio/provider", consumes = "application/octet-stream")
    ResponseEntity<JsonNode> relay(@RequestParam @Size(max = 16) String provider, @RequestParam @Size(max = 2600) String target,
                                   @RequestParam @Size(max = 4) String method,
                                   @RequestHeader(value = "X-Studio-Content-Type", required = false) String contentType,
                                   HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(relay.relay(provider, target, method, contentType, request));
    }
}
