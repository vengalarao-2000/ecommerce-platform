package com.vengalarao.enterprise_order_platform.service;

import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.vengalarao.enterprise_order_platform.entity.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {
    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration}")
    private long jwtExpiration;

    // Helper for signing the key.
    private SecretKey getSigningKey() {
        // Convert Base64 back into raw bytes.
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        // Creates cryptographic keys used to sign JWTs.
        return Keys.hmacShaKeyFor(keyBytes);
    }

    // Token generation
    public String generateToken(User user) {
        Date now = new Date();
        Date expirationDate = new Date(now.getTime() + jwtExpiration);

        return Jwts.builder()
                .subject(user.getEmail())
                .claim("userId", user.getId())
                .claim("role", user.getRole().name())
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(getSigningKey())
                .compact();
    }

    public String extractEmail(String token) {
        return extractAllClaims(token).getSubject();
    }

    public boolean isValidToken(String token) {
        try {
            extractAllClaims(token);
            return true;
        } catch (Exception ex) {
            // Return false if expired, malformed or signature is invalid
            return false;
        }
    }

    // Method to read and validate the token
    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                // Verify the token signature using the same secret used to generate it.
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
