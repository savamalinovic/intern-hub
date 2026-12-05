package com.internhub.auth;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {
    @GetMapping("/api/student/dashboard")
    public Map<String, String> student() {
        return Map.of("message", "Studentski nalog");
    }

    @GetMapping("/api/faculty/dashboard")
    public Map<String, String> faculty() {
        return Map.of("message", "Fakultetski nalog");
    }

    @GetMapping("/api/company/dashboard")
    public Map<String, String> company() {
        return Map.of("message", "Nalog kompanije");
    }
}
