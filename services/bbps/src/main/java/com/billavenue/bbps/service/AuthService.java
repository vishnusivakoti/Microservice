package com.billavenue.bbps.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.billavenue.bbps.dto.LoginRequest;
import com.billavenue.bbps.dto.LoginResponse;
import com.billavenue.bbps.dto.RegisterRequest;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.UserRepository;

/**
 * Registration and login — legacy-identical flow and message texts
 * (byte-compat: {@code "Email already registered"}, {@code "Phone number
 * already registered"}, {@code "Invalid email or password"}, {@code "Account
 * is inactive"} surface verbatim in 400 bodies).
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final FieldEncryptionService encryptionService;
    private final JwtService jwtService;

    /**
     * @param userRepository    user store
     * @param passwordEncoder   BCrypt encoder
     * @param encryptionService PAN/Aadhaar field encryption
     * @param jwtService        token issuer
     */
    public AuthService(final UserRepository userRepository,
                       final PasswordEncoder passwordEncoder,
                       final FieldEncryptionService encryptionService,
                       final JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.encryptionService = encryptionService;
        this.jwtService = jwtService;
    }

    /**
     * Registers a new user and returns a JWT.
     *
     * @param request registration payload
     * @return token + user identity
     * @throws BillAvenueException when email or phone is already taken
     */
    @Transactional
    public LoginResponse register(final RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BillAvenueException("Email already registered");
        }

        if (userRepository.existsByPhoneNumber(request.getPhoneNumber())) {
            throw new BillAvenueException("Phone number already registered");
        }

        User user = new User();
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPhoneNumber(request.getPhoneNumber());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setEncryptedAadhaar(encryptionService.encrypt(request.getAadhaar()));
        user.setEncryptedPan(encryptionService.encrypt(request.getPan()));

        user = userRepository.save(user);

        String token = jwtService.generateToken(user.getEmail(), user.getId());

        log.info("User registered successfully: {}", user.getEmail());

        return new LoginResponse(token, user.getId(), user.getName(), user.getEmail());
    }

    /**
     * Authenticates a user and returns a JWT.
     *
     * @param request login payload
     * @return token + user identity
     * @throws BillAvenueException on unknown email, inactive account or bad password
     */
    public LoginResponse login(final LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BillAvenueException("Invalid email or password"));

        if (!user.getActive()) {
            throw new BillAvenueException("Account is inactive");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BillAvenueException("Invalid email or password");
        }

        String token = jwtService.generateToken(user.getEmail(), user.getId());

        log.info("User logged in successfully: {}", user.getEmail());

        return new LoginResponse(token, user.getId(), user.getName(), user.getEmail());
    }
}
