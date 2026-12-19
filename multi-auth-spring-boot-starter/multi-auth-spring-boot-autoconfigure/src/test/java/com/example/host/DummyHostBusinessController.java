package com.example.host;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Out-of-package host controller used to verify MultiAuthExceptionHandler and
 * ReplayProtectionInterceptor never bleed into host business routes.
 */
@RestController
@RequestMapping("/host")
public class DummyHostBusinessController {

    @GetMapping("/boom")
    public String boom() {
        throw new IllegalStateException("host-boom");
    }

    @PostMapping("/echo")
    public String echo() {
        return "host-ok";
    }
}
