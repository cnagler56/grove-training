package com.grove.Service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Encrypts SSN, passport, and license numbers (AES-256-GCM) before they reach the
 * database. The key is EMPLOYEE_INFO_KEY, kept apart from the database, so a copy of
 * the database alone can't be read. Each value is tied to its employee, so it can't be
 * moved to another row. Without a key, the site doesn't collect these numbers at all.
 */
@Service
public class IdVault {

	private static final Logger log = LoggerFactory.getLogger(IdVault.class);
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	public IdVault(@Value("${app.employee-info-key:}") String base64Key) {
		this.key = parse(base64Key.trim());
	}

	public boolean isReady() { return key != null; }

	public String encrypt(Long userId, String text) {
		requireReady();
		try {
			byte[] iv = new byte[IV_BYTES];
			random.nextBytes(iv);
			byte[] out = cipher(Cipher.ENCRYPT_MODE, userId, iv).doFinal(text.getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + out.length).put(iv).put(out).array());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Couldn't encrypt", e);
		}
	}

	public String decrypt(Long userId, String stored) {
		requireReady();
		try {
			byte[] all = Base64.getDecoder().decode(stored);
			byte[] iv = java.util.Arrays.copyOf(all, IV_BYTES);
			return new String(cipher(Cipher.DECRYPT_MODE, userId, iv).doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException | IllegalArgumentException e) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
				"The saved ID numbers can't be read. EMPLOYEE_INFO_KEY on the server is different from when they were saved.");
		}
	}

	private Cipher cipher(int mode, Long userId, byte[] iv) throws GeneralSecurityException {
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
		c.updateAAD(("employee:" + userId).getBytes(StandardCharsets.UTF_8));
		return c;
	}

	private void requireReady() {
		if (key == null) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "ID numbers aren't set up on the server yet (EMPLOYEE_INFO_KEY)");
		}
	}

	private static SecretKeySpec parse(String base64) {
		if (base64.isEmpty()) return null;
		try {
			byte[] bytes = Base64.getDecoder().decode(base64);
			if (bytes.length == 32) return new SecretKeySpec(bytes, "AES");
		} catch (IllegalArgumentException e) {
			// Fall through: not usable.
		}
		log.warn("EMPLOYEE_INFO_KEY isn't a 32-byte base64 key, so ID numbers are turned off");
		return null;
	}
}
