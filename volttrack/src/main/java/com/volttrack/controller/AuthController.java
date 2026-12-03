package com.volttrack.controller;

import com.volttrack.entity.User;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController @RequestMapping("/api/auth") @RequiredArgsConstructor
public class AuthController {
    private final UserRepository users;

    @GetMapping("/me")
    public Map<String, Object> me(Authentication auth) {
        User u = users.findByUsername(auth.getName()).orElseThrow(() -> ApiException.notFound("User"));
        return Map.of("username", u.getUsername(), "fullName", u.getFullName(), "role", u.getRole().name());
    }
}
