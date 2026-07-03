package com.scheduler.auth.dto;

public record AuthResponse(String token, String email, String role) {}
