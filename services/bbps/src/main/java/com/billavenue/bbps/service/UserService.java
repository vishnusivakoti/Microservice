package com.billavenue.bbps.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.billavenue.bbps.dto.UpdateUserRequest;
import com.billavenue.bbps.entity.User;
import com.billavenue.bbps.exception.BillAvenueException;
import com.billavenue.bbps.repository.UserRepository;

/**
 * User read/update — legacy-identical behavior: PAN/Aadhaar are decrypted
 * before returning (best-effort; a decrypt failure yields {@code ""}), and the
 * full entity (incl. {@code password}) is serialized — byte-compat pins.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final FieldEncryptionService encryptionService;

    /**
     * @param userRepository    user store
     * @param encryptionService PAN/Aadhaar field encryption
     */
    public UserService(final UserRepository userRepository,
                       final FieldEncryptionService encryptionService) {
        this.userRepository = userRepository;
        this.encryptionService = encryptionService;
    }

    /**
     * Fetches a user by id with PAN/Aadhaar decrypted for the response.
     *
     * @param userId user id
     * @return the user entity
     * @throws BillAvenueException when not found
     */
    public User getUserById(final Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BillAvenueException("User not found with ID: " + userId));

        decryptInPlace(user);
        return user;
    }

    /**
     * Updates a user's PAN/Aadhaar (re-encrypted) and returns the decrypted view.
     *
     * @param userId  user id
     * @param request new PAN/Aadhaar values
     * @return the updated user entity
     * @throws BillAvenueException when not found
     */
    @Transactional
    public User updateUser(final Long userId, final UpdateUserRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BillAvenueException("User not found with ID: " + userId));

        user.setEncryptedAadhaar(encryptionService.encrypt(request.getAadhaar()));
        user.setEncryptedPan(encryptionService.encrypt(request.getPan()));

        user = userRepository.save(user);
        log.info("User updated successfully: {}", user.getEmail());

        decryptInPlace(user);
        return user;
    }

    /**
     * Best-effort in-place decrypt of PAN/Aadhaar; a failure sets the field to
     * {@code ""} — exactly the legacy behavior.
     *
     * @param user entity to decrypt
     */
    private void decryptInPlace(final User user) {
        if (user.getEncryptedPan() != null && !user.getEncryptedPan().isEmpty()) {
            try {
                user.setEncryptedPan(encryptionService.decrypt(user.getEncryptedPan()));
            } catch (Exception e) {
                user.setEncryptedPan("");
            }
        }
        if (user.getEncryptedAadhaar() != null && !user.getEncryptedAadhaar().isEmpty()) {
            try {
                user.setEncryptedAadhaar(encryptionService.decrypt(user.getEncryptedAadhaar()));
            } catch (Exception e) {
                user.setEncryptedAadhaar("");
            }
        }
    }
}
