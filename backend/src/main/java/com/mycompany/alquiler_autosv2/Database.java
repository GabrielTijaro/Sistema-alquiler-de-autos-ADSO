package com.mycompany.alquiler_autosv2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Database {

    private static final int PBKDF2_ITERATIONS = 100_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, String> DOTENV = loadDotEnv();

    private Database() {}

    /**
     * Opens a JDBC connection using centralized environment configuration (.env).
     * Never falls back to hardcoded credentials.
     */
    public static Connection getConnection() throws SQLException {
        String url = resolveDbUrl();
        String user = env("DB_USER");
        String pass = env("DB_PASS");
        if (url == null || user == null || pass == null) {
            throw new SQLException(
                "Missing DB_URL, DB_USER, or DB_PASS. Configure them in the root .env file (see .env.example)."
            );
        }
        return DriverManager.getConnection(url, user, pass);
    }

    private static String resolveDbUrl() {
        String explicitUrl = env("DB_URL");
        if (explicitUrl != null) {
            return explicitUrl;
        }
        String host = env("DB_HOST");
        String port = env("DB_PORT");
        String dbName = env("MYSQL_DATABASE");
        if (host == null || port == null || dbName == null) {
            return null;
        }
        return "jdbc:mysql://" + host + ":" + port + "/" + dbName
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Bogota&characterEncoding=UTF-8";
    }

    public static String hashPassword(String raw) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(raw.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS);
        Base64.Encoder enc = Base64.getEncoder();
        return "pbkdf2$" + PBKDF2_ITERATIONS + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(derived);
    }

    public static boolean verifyPassword(String raw, String storedHash) {
        if (raw == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        if (storedHash.startsWith("pbkdf2$")) {
            String[] parts = storedHash.split("\\$");
            if (parts.length != 4) {
                return false;
            }
            try {
                int iterations = Integer.parseInt(parts[1]);
                byte[] salt = Base64.getDecoder().decode(parts[2]);
                byte[] expected = Base64.getDecoder().decode(parts[3]);
                byte[] actual = pbkdf2(raw.toCharArray(), salt, iterations, expected.length * 8);
                return MessageDigest.isEqual(expected, actual);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        byte[] legacyActual = sha256(raw).getBytes(StandardCharsets.UTF_8);
        byte[] legacyExpected = storedHash.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(legacyExpected, legacyActual);
    }

    public static boolean needsRehash(String storedHash) {
        return storedHash == null || !storedHash.startsWith("pbkdf2$");
    }

    public static String env(String key) {
        String val = System.getenv(key);
        if (val != null && !val.isBlank()) {
            return val;
        }
        String fromFile = DOTENV.get(key);
        return (fromFile != null && !fromFile.isBlank()) ? fromFile : null;
    }

    public static String envOrDefault(String key, String fallback) {
        String val = env(key);
        return val != null ? val : fallback;
    }

    private static byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error ejecutando PBKDF2WithHmacSHA256", e);
        }
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible en la JVM", e);
        }
    }

    private static Map<String, String> loadDotEnv() {
        Map<String, String> map = new HashMap<>();
        Path[] candidates = { Paths.get(".env"), Paths.get("..", ".env"), Paths.get("..", "..", ".env") };
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                try {
                    List<String> lines = Files.readAllLines(candidate, StandardCharsets.UTF_8);
                    for (String line : lines) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        int eq = trimmed.indexOf('=');
                        if (eq <= 0) {
                            continue;
                        }
                        String k = trimmed.substring(0, eq).trim();
                        String v = trimmed.substring(eq + 1).trim();
                        if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                            v = v.substring(1, v.length() - 1);
                        }
                        map.putIfAbsent(k, v);
                    }
                    break;
                } catch (IOException ignored) {
                }
            }
        }
        return map;
    }
}
