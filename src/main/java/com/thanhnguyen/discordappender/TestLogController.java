package com.thanhnguyen.discordappender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TestLogController {

    private static final Logger log = LoggerFactory.getLogger(TestLogController.class);

    @GetMapping("/test/error")
    public String triggerError() {
        log.error("Lỗi DB", new RuntimeException("Simulated DB connection failure"));
        return "Sent ERROR log";
    }
}