package com.billavenue.bbps.service;

import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

/**
 * JWT issue/verify service — byte-compatible with the legacy
 * {@code com.OneIndiaPay.Service.JwtService}:
 * HS256, signing key = {@code jwt.secret.getBytes()} (raw, no base64),
 * claims {@code userId} + subject = email, expiry = {@code jwt.expiration} ms.
 * Existing frontend tokens therefore keep validating after the rewrite.
 */
@Service
public class JwtService {

    private final String secret;
    private final Long expiration;

    /**
     * @param secret     JWT signing secret (env: JWT_SECRET)
     * @param expiration token lifetime in milliseconds (env: JWT_EXPIRATION)
     */
    public JwtService(@Value("${jwt.secret}") final String secret,
                      @Value("${jwt.expiration}") final Long expiration) {
        this.secret = secret;
        this.expiration = expiration;
    }

    private Key getSigningKey() {
        byte[] keyBytes = secret.getBytes();
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * Generates a token for the given subject (email) with the userId claim.
     *
     * @param email  subject claim
     * @param userId user id claim
     * @return the signed JWT
     */
    public String generateToken(final String email, final Long userId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", userId);
        return createToken(claims, email);
    }

    private String createToken(final Map<String, Object> claims, final String subject) {
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * Extracts the subject (email) from a token.
     *
     * @param token the JWT
     * @return the subject claim, or null when parsing fails
     */
    public String extractUsername(final String token) {
        try {
            return extractAllClaims(token).getSubject();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Extracts a named claim from a token.
     *
     * @param token the JWT
     * @param name  claim name
     * @return the claim value, or null when absent or parsing fails
     */
    public Object extractClaim(final String token, final String name) {
        try {
            return extractAllClaims(token).get(name);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Validates a token against the expected user: subject must match and the
     * token must not be expired.
     *
     * @param token       the JWT
     * @param userDetails expected owner
     * @return true when the token is valid for this user
     */
    public boolean isTokenValid(final String token,
                                final org.springframework.security.core.userdetails.UserDetails userDetails) {
        final String username = extractUsername(token);
        return username != null && username.equals(userDetails.getUsername()) && !isTokenExpired(token);
    }

    private boolean isTokenExpired(final String token) {
        try {
            return extractAllClaims(token).getExpiration().before(new Date());
        } catch (Exception e) {
            return true;
        }
    }

    private Claims extractAllClaims(final String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }
}
