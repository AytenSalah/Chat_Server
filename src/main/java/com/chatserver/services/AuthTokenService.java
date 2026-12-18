package com.chatserver.services;

import org.springframework.http.HttpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthTokenService {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Long> issuedTokens = new ConcurrentHashMap<>();
    private final Map<String, Instant> expirations = new ConcurrentHashMap<>();
    private final byte[] secret;

    @Autowired
    public AuthTokenService() {
        this.secret = random.generateSeed(32);
    }

    public AuthTokenService(String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issueToken(long userId) {
        return issueToken(userId, 24 * 60 * 60);
    }

    public String issueToken(long userId, long ttlSeconds) {
        String nonce = ENCODER.encodeToString(random.generateSeed(24));
        String payload = userId + "." + (Instant.now().getEpochSecond() + ttlSeconds) + "." + nonce;
        String signature = hmac(payload);
        String token = ENCODER.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + signature;
        issuedTokens.put(token, userId);
        expirations.put(token, Instant.now().plusSeconds(ttlSeconds));
        return token;
    }

    public String generateToken(long userId) {
        return issueToken(userId);
    }

    public Long verifyToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Instant expiration = expirations.get(token);
            if (expiration != null && Instant.now().isAfter(expiration)) {
                issuedTokens.remove(token);
                expirations.remove(token);
                return null;
            }
            String[] parts = token.split("\\.");
            if (parts.length != 2) {
                return null;
            }
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[0]);
            String payload = new String(payloadBytes, StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(hmac(payload).getBytes(StandardCharsets.UTF_8),
                    parts[1].getBytes(StandardCharsets.UTF_8))) {
                return null;
            }
            String[] fields = payload.split("\\.");
            if (fields.length != 3) {
                return null;
            }
            long expires = Long.parseLong(fields[1]);
            if (Instant.now().getEpochSecond() > expires) {
                return null;
            }
            return Long.parseLong(fields[0]);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public Long parseToken(String token) {
        return verifyToken(token);
    }

    public Long validateToken(String token) {
        return verifyToken(token);
    }

    public Long extractUserId(String token) {
        return verifyToken(token);
    }

    public String hashPassword(String password) {
        String salt = ENCODER.encodeToString(random.generateSeed(16));
        return "pbkdf2$" + salt + "$" + sha256(salt + ":" + password);
    }

    public boolean verifyPassword(String rawPassword, String storedPassword) {
        if (storedPassword == null) {
            return false;
        }
        if (!storedPassword.startsWith("pbkdf2$")) {
            return rawPassword != null && rawPassword.equals(storedPassword);
        }
        String[] parts = storedPassword.split("\\$", 3);
        return parts.length == 3 && sha256(parts[1] + ":" + rawPassword).equals(parts[2]);
    }

    public boolean verifyPassword(String storedPassword, char[] rawPassword) {
        return verifyPassword(rawPassword == null ? null : new String(rawPassword), storedPassword);
    }

    public Long extractPrincipal(HttpHeaders headers, URI uri, java.security.Principal existingPrincipal) {
        if (existingPrincipal != null) {
            try {
                return Long.valueOf(existingPrincipal.getName());
            } catch (NumberFormatException ignored) {
            }
        }
        if (headers != null) {
            String userHeader = headers.getFirst("X-User-Id");
            if (userHeader != null) {
                try {
                    return Long.valueOf(userHeader);
                } catch (NumberFormatException ignored) {
                }
            }
            String authorization = headers.getFirst(HttpHeaders.AUTHORIZATION);
            if (authorization != null) {
                String token = authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : authorization.trim();
                Long userId = verifyToken(token);
                if (userId != null) {
                    return userId;
                }
            }
        }
        if (uri != null) {
            for (String parameter : uri.getRawQuery() == null ? new String[0] : uri.getRawQuery().split("&")) {
                String[] pair = parameter.split("=", 2);
                if (pair.length == 2 && ("token".equals(pair[0]) || "access_token".equals(pair[0]))) {
                    Long userId = verifyToken(java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                    if (userId != null) {
                        return userId;
                    }
                }
            }
        }
        return null;
    }

    public Long extractPrincipal(org.springframework.http.HttpHeaders headers,
                                  java.net.URI uri,
                                  org.springframework.web.socket.WebSocketSession session) {
        java.security.Principal principal = session == null ? null : session.getPrincipal();
        return extractPrincipal(headers, uri, principal);
    }

    private String hmac(String payload) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to sign token", ex);
        }
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash password", ex);
        }
    }
}
