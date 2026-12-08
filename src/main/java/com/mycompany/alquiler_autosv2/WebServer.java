package com.mycompany.alquiler_autosv2;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WebServer {

    private static final int DEFAULT_PORT = 8080;
    private static final Path STATIC_DIR = resolveStaticDir();
    private static final Path CATALOG_PATH = STATIC_DIR.resolve("catalogo.html");
    private static final Path PANEL_PATH = STATIC_DIR.resolve("index.html");
    private static final Path IMG_DIR = STATIC_DIR.resolve("img");
    private static final double DAILY_PENALTY_COP = 50000.0;
    private static final int MAX_LOGIN_ATTEMPTS = 5;
    private static final int MAX_PUBLIC_RESERVATIONS = 5;
    private static final long LOGIN_WINDOW_MS = 60_000L;

    private record SessionUser(int id, String username, String name, String role) {
        String toJson() {
            return String.format(
                "{\"id\":%d,\"username\":%s,\"name\":%s,\"role\":%s}",
                id, q(username), q(name), q(role)
            );
        }
    }

    private static final class LoginAttempt {
        int count;
        long windowStart;
        LoginAttempt(int count, long windowStart) {
            this.count = count;
            this.windowStart = windowStart;
        }
    }

    private static final Map<String, SessionUser> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<String, LoginAttempt> LOGIN_ATTEMPTS = new ConcurrentHashMap<>();
    private static final Map<String, LoginAttempt> RESERVATION_ATTEMPTS = new ConcurrentHashMap<>();

    private static Path resolveStaticDir() {
        String customDir = Database.env("FRONTEND_DIR");
        if (customDir != null) {
            Path p = Paths.get(customDir);
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        Path local = Paths.get("Fase 6-Programa Funcional");
        if (Files.isDirectory(local)) {
            return local;
        }
        Path parent = Paths.get("..", "Fase 6-Programa Funcional");
        if (Files.isDirectory(parent)) {
            return parent;
        }
        return local;
    }

    public static void main(String[] args) throws Exception {
        int port = DEFAULT_PORT;
        String envPort = Database.env("PORT");
        if (envPort != null && !envPort.isBlank()) {
            port = Integer.parseInt(envPort.trim());
        }

        try (Connection conn = Database.getConnection()) {
            System.out.println("[OK] Conexión verificada con MySQL (vehicle_rental).");
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", WebServer::handleRoot);
        server.createContext("/img/", WebServer::handleImage);
        server.createContext("/api/public/vehicles", WebServer::handlePublicVehicles);
        server.createContext("/api/public/reservations", WebServer::handlePublicReservations);
        server.createContext("/api/reservations", WebServer::handleReservations);
        server.createContext("/api/reservations/status", WebServer::handleReservationStatus);
        server.createContext("/api/login", WebServer::handleLogin);
        server.createContext("/api/me", WebServer::handleMe);
        server.createContext("/api/logout", WebServer::handleLogout);
        server.createContext("/api/state", WebServer::handleState);
        server.createContext("/api/vehicles", WebServer::handleVehicles);
        server.createContext("/api/vehicles/status", WebServer::handleVehicleStatus);
        server.createContext("/api/customers", WebServer::handleCustomers);
        server.createContext("/api/rentals", WebServer::handleRentals);
        server.createContext("/api/rentals/extend", WebServer::handleExtendRental);
        server.createContext("/api/rentals/return", WebServer::handleReturnRental);

        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("=============================================================");
        System.out.println("  Alquiler de autos - Vitrina y Panel (Java 17 + MySQL)");
        System.out.println("  Catálogo público: http://localhost:" + port + "/");
        System.out.println("  Panel empleados:  http://localhost:" + port + "/panel");
        System.out.println("=============================================================");
    }

    private static void handleRoot(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        String path = ex.getRequestURI().getPath();
        Path target;
        if ("/".equals(path) || "/catalogo".equals(path) || "/catalogo.html".equals(path)) {
            target = CATALOG_PATH;
        } else if ("/panel".equals(path) || "/index.html".equals(path)) {
            target = PANEL_PATH;
        } else {
            sendJson(ex, 404, "{\"error\":\"Ruta no encontrada\"}");
            return;
        }
        if (!Files.exists(target)) {
            sendText(ex, 404, "No se encontró " + target);
            return;
        }
        byte[] html = Files.readAllBytes(target);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/html; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, html.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(html);
        }
    }

    private static void handleImage(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendText(ex, 405, "Método no permitido");
            return;
        }
        String path = ex.getRequestURI().getPath();
        String fileName = path.substring("/img/".length());
        if (!fileName.matches("^[a-zA-Z0-9._-]+$")) {
            sendText(ex, 400, "Nombre de archivo inválido");
            return;
        }
        Path imgPath = IMG_DIR.resolve(fileName).normalize();
        if (!imgPath.startsWith(IMG_DIR) || !Files.exists(imgPath)) {
            sendText(ex, 404, "Imagen no encontrada");
            return;
        }
        String lower = fileName.toLowerCase();
        String contentType = lower.endsWith(".png") ? "image/png" : lower.endsWith(".webp") ? "image/webp" : "image/jpeg";
        byte[] bytes = Files.readAllBytes(imgPath);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", contentType);
        h.set("Cache-Control", "public, max-age=3600");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void handleLogin(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        String clientIp = getClientIp(ex);
        if (isRateLimited(clientIp)) {
            sendJson(ex, 429, "{\"ok\":false,\"error\":\"Demasiados intentos fallidos. Espere 60 segundos antes de reintentar.\"}");
            return;
        }

        Map<String, String> body = parseFlatJson(readBody(ex));
        String username = body.getOrDefault("username", "").trim();
        String password = body.getOrDefault("password", "").trim();

        if (username.isEmpty() || password.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"Usuario y contraseña obligatorios\"}");
            return;
        }

        String sql = "SELECT id, full_name, username, role, password_hash FROM users WHERE LOWER(username) = LOWER(?)";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && Database.verifyPassword(password, rs.getString("password_hash"))) {
                    int userId = rs.getInt("id");
                    String storedHash = rs.getString("password_hash");
                    if (Database.needsRehash(storedHash)) {
                        try (PreparedStatement up = conn.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
                            up.setString(1, Database.hashPassword(password));
                            up.setInt(2, userId);
                            up.executeUpdate();
                        }
                    }
                    clearLoginAttempts(clientIp);
                    SessionUser user = new SessionUser(
                        userId,
                        rs.getString("username"),
                        rs.getString("full_name"),
                        rs.getString("role")
                    );
                    String sid = UUID.randomUUID().toString();
                    SESSIONS.put(sid, user);
                    ex.getResponseHeaders().add("Set-Cookie", "SID=" + sid + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=86400");
                    sendJson(ex, 200, "{\"ok\":true,\"user\":" + user.toJson() + "}");
                } else {
                    recordFailedLogin(clientIp);
                    sendJson(ex, 401, "{\"ok\":false,\"error\":\"Error de autenticación: Usuario o contraseña incorrectos.\"}");
                }
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q("Error en base de datos: " + e.getMessage()) + "}");
        }
    }

    private static void handleMe(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        String sid = extractCookie(ex, "SID");
        SessionUser user = sid != null ? SESSIONS.get(sid) : null;
        if (user == null) {
            sendJson(ex, 401, "{\"ok\":false,\"error\":\"Sesión no activa\"}");
            return;
        }
        sendJson(ex, 200, "{\"ok\":true,\"user\":" + user.toJson() + "}");
    }

    private static SessionUser requireRole(HttpExchange ex, String... allowedRoles) throws IOException {
        String sid = extractCookie(ex, "SID");
        SessionUser user = sid != null ? SESSIONS.get(sid) : null;
        if (user == null) {
            sendJson(ex, 401, "{\"error\":\"Sesión requerida. Inicie sesión primero.\"}");
            return null;
        }
        if (allowedRoles.length > 0) {
            boolean permitted = false;
            for (String r : allowedRoles) {
                if (r.equalsIgnoreCase(user.role())) {
                    permitted = true;
                    break;
                }
            }
            if (!permitted) {
                sendJson(ex, 403, "{\"error\":\"Acceso denegado: su rol (" + user.role() + ") no tiene permiso para esta acción.\"}");
                return null;
            }
        }
        return user;
    }

    private static String getClientIp(HttpExchange ex) {
        if (ex.getRemoteAddress() != null && ex.getRemoteAddress().getAddress() != null) {
            return ex.getRemoteAddress().getAddress().getHostAddress();
        }
        return "unknown";
    }

    private static boolean isRateLimited(String ip) {
        LoginAttempt attempt = LOGIN_ATTEMPTS.get(ip);
        if (attempt == null) return false;
        long now = System.currentTimeMillis();
        if (now - attempt.windowStart > LOGIN_WINDOW_MS) {
            LOGIN_ATTEMPTS.remove(ip);
            return false;
        }
        return attempt.count >= MAX_LOGIN_ATTEMPTS;
    }

    private static void recordFailedLogin(String ip) {
        long now = System.currentTimeMillis();
        LOGIN_ATTEMPTS.compute(ip, (k, existing) -> {
            if (existing == null || now - existing.windowStart > LOGIN_WINDOW_MS) {
                return new LoginAttempt(1, now);
            }
            existing.count++;
            return existing;
        });
    }

    private static void clearLoginAttempts(String ip) {
        LOGIN_ATTEMPTS.remove(ip);
    }

    private static void handleLogout(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        String sid = extractCookie(ex, "SID");
        if (sid != null) {
            SESSIONS.remove(sid);
        }
        ex.getResponseHeaders().add("Set-Cookie", "SID=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
        sendJson(ex, 200, "{\"ok\":true}");
    }

    private static String extractCookie(HttpExchange ex, String name) {
        String header = ex.getRequestHeaders().getFirst("Cookie");
        if (header == null || header.isBlank()) return null;
        for (String part : header.split(";")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2 && name.equals(kv[0].trim())) {
                return kv[1].trim();
            }
        }
        return null;
    }

    private static void handlePublicVehicles(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        try (Connection conn = Database.getConnection()) {
            sendJson(ex, 200, fetchPublicVehiclesJson(conn));
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q("Error consultando catálogo: " + e.getMessage()) + "}");
        }
    }

    private static void handlePublicReservations(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        String clientIp = getClientIp(ex);
        if (isAttemptLimited(RESERVATION_ATTEMPTS, clientIp, MAX_PUBLIC_RESERVATIONS)) {
            sendJson(ex, 429, "{\"error\":\"Demasiadas solicitudes seguidas. Intente en un minuto.\"}");
            return;
        }

        Map<String, String> body = parseFlatJson(readBody(ex));
        String plate = body.getOrDefault("plate", "").trim().toUpperCase();
        String name = body.getOrDefault("name", "").trim();
        String docType = body.getOrDefault("docType", "CC").trim().toUpperCase();
        String docNum = body.getOrDefault("document", "").trim();
        String phone = body.getOrDefault("phone", "").trim();
        String startStr = body.getOrDefault("startDate", "").trim();
        String dueStr = body.getOrDefault("dueDate", "").trim();

        if (plate.isEmpty() || name.isEmpty() || docNum.length() < 5 || phone.isEmpty() || startStr.isEmpty() || dueStr.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"Complete todos los datos obligatorios para solicitar la reserva.\"}");
            return;
        }
        if (!isValidPhone(phone)) {
            sendJson(ex, 400, "{\"error\":\"Ingrese un número de teléfono real (7 a 12 dígitos, sin secuencias repetidas).\"}");
            return;
        }

        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.parse(startStr);
        LocalDate due = LocalDate.parse(dueStr);
        long days = ChronoUnit.DAYS.between(start, due);
        if (start.isBefore(today) || start.isAfter(today.plusDays(30)) || days < 1 || days > 180) {
            sendJson(ex, 400, "{\"error\":\"Rango de fechas inválido (recogida entre hoy y 30 días, duración de 1 a 180 días).\"}");
            return;
        }

        recordAttempt(RESERVATION_ATTEMPTS, clientIp);

        try (Connection conn = Database.getConnection()) {
            try (PreparedStatement psV = conn.prepareStatement("SELECT status FROM vehicles WHERE plate = ?")) {
                psV.setString(1, plate);
                try (ResultSet rsV = psV.executeQuery()) {
                    if (!rsV.next() || !"AVAILABLE".equals(rsV.getString("status"))) {
                        sendJson(ex, 409, "{\"error\":\"Este vehículo no está disponible para reserva web en este momento.\"}");
                        return;
                    }
                }
            }

            String overlapSql = "SELECT id FROM reservations WHERE vehicle_plate = ? AND status IN ('PENDING', 'CONFIRMED') AND NOT (due_date <= ? OR start_date >= ?)";
            try (PreparedStatement psO = conn.prepareStatement(overlapSql)) {
                psO.setString(1, plate);
                psO.setDate(2, Date.valueOf(start));
                psO.setDate(3, Date.valueOf(due));
                try (ResultSet rsO = psO.executeQuery()) {
                    if (rsO.next()) {
                        sendJson(ex, 409, "{\"error\":\"Ya existe una reserva activa para ese vehículo en las fechas elegidas.\"}");
                        return;
                    }
                }
            }

            String insSql = "INSERT INTO reservations (vehicle_plate, customer_name, doc_type, customer_document, customer_phone, start_date, due_date, status) VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')";
            int newId;
            try (PreparedStatement psI = conn.prepareStatement(insSql, Statement.RETURN_GENERATED_KEYS)) {
                psI.setString(1, plate);
                psI.setString(2, name);
                psI.setString(3, docType);
                psI.setString(4, docNum);
                psI.setString(5, phone);
                psI.setDate(6, Date.valueOf(start));
                psI.setDate(7, Date.valueOf(due));
                psI.executeUpdate();
                try (ResultSet keys = psI.getGeneratedKeys()) {
                    keys.next();
                    newId = keys.getInt(1);
                }
            }

            String code = String.format("RES-%04d", newId);
            sendJson(ex, 201, "{\"ok\":true,\"id\":" + newId + ",\"code\":" + q(code) + "}");
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static void handleReservations(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN", "EMPLOYEE") == null) return;
        try (Connection conn = Database.getConnection()) {
            sendJson(ex, 200, fetchReservationsJson(conn));
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static void handleReservationStatus(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN", "EMPLOYEE") == null) return;
        Map<String, String> body = parseFlatJson(readBody(ex));
        int id = (int) parseDouble(body.get("id"), 0);
        String status = body.getOrDefault("status", "").trim().toUpperCase();
        if (id <= 0 || (!"CONFIRMED".equals(status) && !"CANCELLED".equals(status))) {
            sendJson(ex, 400, "{\"error\":\"ID o estado inválido\"}");
            return;
        }
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE reservations SET status = ? WHERE id = ?")) {
            ps.setString(1, status);
            ps.setInt(2, id);
            if (ps.executeUpdate() == 0) {
                sendJson(ex, 404, "{\"error\":\"Reserva no encontrada\"}");
            } else {
                sendJson(ex, 200, "{\"ok\":true}");
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static boolean isAttemptLimited(Map<String, LoginAttempt> map, String ip, int max) {
        LoginAttempt attempt = map.get(ip);
        if (attempt == null) return false;
        long now = System.currentTimeMillis();
        if (now - attempt.windowStart > LOGIN_WINDOW_MS) {
            map.remove(ip);
            return false;
        }
        return attempt.count >= max;
    }

    private static void recordAttempt(Map<String, LoginAttempt> map, String ip) {
        long now = System.currentTimeMillis();
        map.compute(ip, (k, existing) -> {
            if (existing == null || now - existing.windowStart > LOGIN_WINDOW_MS) {
                return new LoginAttempt(1, now);
            }
            existing.count++;
            return existing;
        });
    }

    private static void handleState(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        SessionUser user = requireRole(ex);
        if (user == null) return;
        boolean canSeeReservations = "ADMIN".equalsIgnoreCase(user.role()) || "EMPLOYEE".equalsIgnoreCase(user.role());
        try (Connection conn = Database.getConnection()) {
            StringBuilder sb = new StringBuilder();
            sb.append("{\"vehicles\":").append(fetchVehiclesJson(conn));
            sb.append(",\"customers\":").append(fetchCustomersJson(conn));
            sb.append(",\"rentals\":").append(fetchRentalsJson(conn));
            sb.append(",\"reservations\":").append(canSeeReservations ? fetchReservationsJson(conn) : "[]");
            sb.append("}");
            sendJson(ex, 200, sb.toString());
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q("Error consultando estado: " + e.getMessage()) + "}");
        }
    }

    private static void handleVehicles(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod().toUpperCase();
        if ("GET".equals(method)) {
            if (requireRole(ex) == null) return;
            try (Connection conn = Database.getConnection()) {
                sendJson(ex, 200, fetchVehiclesJson(conn));
            } catch (SQLException e) {
                sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
            }
            return;
        }
        if (!"POST".equals(method)) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN") == null) return;

        Map<String, String> body = parseFlatJson(readBody(ex));
        String plate = body.getOrDefault("plate", "").trim().toUpperCase();
        String brand = body.getOrDefault("brand", "").trim();
        String model = body.getOrDefault("model", "").trim();
        String typeName = body.getOrDefault("type", "Económico").trim();
        double rate = parseDouble(body.get("rate"), 0);
        double surcharge = parseDouble(body.get("surcharge"), 0);

        if (plate.isEmpty() || brand.isEmpty() || model.isEmpty() || rate <= 0) {
            sendJson(ex, 400, "{\"error\":\"Datos del vehículo inválidos\"}");
            return;
        }

        try (Connection conn = Database.getConnection()) {
            int typeId = resolveVehicleTypeId(conn, typeName);
            String sql = "INSERT INTO vehicles (plate, company_id, brand, model, vehicle_type_id, daily_rate, luxury_surcharge, status) VALUES (?, 1, ?, ?, ?, ?, ?, 'AVAILABLE')";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, plate);
                ps.setString(2, brand);
                ps.setString(3, model);
                ps.setInt(4, typeId);
                ps.setDouble(5, rate);
                ps.setDouble(6, surcharge);
                ps.executeUpdate();
            }
            sendJson(ex, 201, "{\"ok\":true,\"plate\":" + q(plate) + "}");
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                sendJson(ex, 409, "{\"error\":" + q("Ya existe un vehículo registrado con la placa " + plate) + "}");
            } else {
                sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
            }
        }
    }

    private static void handleVehicleStatus(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN") == null) return;
        Map<String, String> body = parseFlatJson(readBody(ex));
        String plate = body.getOrDefault("plate", "").trim().toUpperCase();
        String status = body.getOrDefault("status", "").trim().toUpperCase();

        if (plate.isEmpty() || (!"AVAILABLE".equals(status) && !"INACTIVE".equals(status))) {
            sendJson(ex, 400, "{\"error\":\"Placa o estado inválido\"}");
            return;
        }

        String sql = "UPDATE vehicles SET status = ? WHERE plate = ? AND status <> 'RENTED'";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, plate);
            int updated = ps.executeUpdate();
            if (updated == 0) {
                sendJson(ex, 409, "{\"error\":\"No se pudo cambiar el estado (el vehículo no existe o está alquilado)\"}");
            } else {
                sendJson(ex, 200, "{\"ok\":true}");
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static void handleCustomers(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod().toUpperCase();
        if ("GET".equals(method)) {
            if (requireRole(ex) == null) return;
            try (Connection conn = Database.getConnection()) {
                sendJson(ex, 200, fetchCustomersJson(conn));
            } catch (SQLException e) {
                sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
            }
            return;
        }
        if (!"POST".equals(method)) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN", "EMPLOYEE") == null) return;

        Map<String, String> body = parseFlatJson(readBody(ex));
        String docType = body.getOrDefault("docType", "CC").trim().toUpperCase();
        String id = body.getOrDefault("id", "").trim();
        String name = body.getOrDefault("name", "").trim();
        String country = body.getOrDefault("country", "Colombia").trim();
        String phone = body.getOrDefault("phone", "").trim();
        String license = body.getOrDefault("license", "").trim();
        String licenseExpiry = body.getOrDefault("licenseExpiry", "").trim();
        String address = body.getOrDefault("address", "").trim();

        if (id.length() < 5 || name.isEmpty() || phone.isEmpty() || license.isEmpty() || licenseExpiry.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"Complete todos los campos obligatorios del cliente\"}");
            return;
        }
        if (!isValidPhone(phone)) {
            sendJson(ex, 400, "{\"error\":\"Ingrese un número de teléfono real (7 a 12 dígitos, sin secuencias repetidas).\"}");
            return;
        }
        if (LocalDate.parse(licenseExpiry).isBefore(LocalDate.now())) {
            sendJson(ex, 400, "{\"error\":\"La licencia de conducción ingresada ya está vencida.\"}");
            return;
        }

        String sql = "INSERT INTO customers (document_number, doc_type, full_name, country, phone, license_number, license_expiry, address) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, docType);
            ps.setString(3, name);
            ps.setString(4, country);
            ps.setString(5, phone);
            ps.setString(6, license);
            ps.setDate(7, Date.valueOf(licenseExpiry));
            ps.setString(8, address);
            ps.executeUpdate();
            sendJson(ex, 201, "{\"ok\":true,\"id\":" + q(id) + "}");
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                sendJson(ex, 409, "{\"error\":\"Ya existe un cliente registrado con ese número de documento.\"}");
            } else {
                sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
            }
        }
    }

    private static Vehicle buildVehicle(String plate, String brand, String model, double dailyRate, double surcharge, String status) {
        Vehicle v = surcharge > 0
            ? new LuxuryVehicle(plate, brand, model, dailyRate, surcharge)
            : new Vehicle(plate, brand, model, dailyRate);
        v.setStatus(status);
        return v;
    }

    private static void handleRentals(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod().toUpperCase();
        if ("GET".equals(method)) {
            if (requireRole(ex) == null) return;
            try (Connection conn = Database.getConnection()) {
                sendJson(ex, 200, fetchRentalsJson(conn));
            } catch (SQLException e) {
                sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
            }
            return;
        }
        if (!"POST".equals(method)) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        SessionUser operator = requireRole(ex, "ADMIN", "EMPLOYEE");
        if (operator == null) return;

        Map<String, String> body = parseFlatJson(readBody(ex));
        String plate = body.getOrDefault("plate", "").trim().toUpperCase();
        String customerId = body.getOrDefault("customerId", "").trim();
        String startStr = body.getOrDefault("startDate", "").trim();
        String dueStr = body.getOrDefault("dueDate", "").trim();
        int userId = operator.id();

        if (plate.isEmpty() || customerId.isEmpty() || startStr.isEmpty() || dueStr.isEmpty()) {
            sendJson(ex, 400, "{\"error\":\"Datos incompletos para emitir contrato\"}");
            return;
        }

        LocalDate start = LocalDate.parse(startStr);
        LocalDate due = LocalDate.parse(dueStr);
        long days = ChronoUnit.DAYS.between(start, due);
        if (days < 1 || days > 180) {
            sendJson(ex, 400, "{\"error\":\"La duración del contrato debe estar entre 1 y 180 días.\"}");
            return;
        }

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement psC = conn.prepareStatement("SELECT license_expiry FROM customers WHERE document_number = ?")) {
                    psC.setString(1, customerId);
                    try (ResultSet rsC = psC.executeQuery()) {
                        if (!rsC.next()) {
                            conn.rollback();
                            sendJson(ex, 404, "{\"error\":\"Cliente no encontrado\"}");
                            return;
                        }
                        LocalDate exp = rsC.getDate("license_expiry").toLocalDate();
                        if (exp.isBefore(due)) {
                            conn.rollback();
                            sendJson(ex, 400, "{\"error\":" + q("La licencia del cliente vence el " + exp + ", antes de la fecha pactada (" + due + ").") + "}");
                            return;
                        }
                    }
                }

                Vehicle vehicle;
                try (PreparedStatement psV = conn.prepareStatement("SELECT brand, model, daily_rate, luxury_surcharge, status FROM vehicles WHERE plate = ? FOR UPDATE")) {
                    psV.setString(1, plate);
                    try (ResultSet rsV = psV.executeQuery()) {
                        if (!rsV.next()) {
                            conn.rollback();
                            sendJson(ex, 404, "{\"error\":\"Vehículo no encontrado\"}");
                            return;
                        }
                        vehicle = buildVehicle(
                            plate,
                            rsV.getString("brand"),
                            rsV.getString("model"),
                            rsV.getDouble("daily_rate"),
                            rsV.getDouble("luxury_surcharge"),
                            rsV.getString("status")
                        );
                        if (!vehicle.isAvailable()) {
                            conn.rollback();
                            sendJson(ex, 409, "{\"error\":\"El vehículo no está disponible\"}");
                            return;
                        }
                    }
                }

                Rental rental = new Rental(0, vehicle, new Customer(customerId, customerId, "", ""), start, due, operator.name());
                int newId;
                String insertSql = "INSERT INTO rentals (start_date, due_date, return_date, daily_rate, user_id, vehicle_plate, customer_document) VALUES (?, ?, NULL, ?, ?, ?, ?)";
                try (PreparedStatement psR = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    psR.setDate(1, Date.valueOf(start));
                    psR.setDate(2, Date.valueOf(due));
                    psR.setDouble(3, rental.getDailyRate());
                    psR.setInt(4, userId);
                    psR.setString(5, plate);
                    psR.setString(6, customerId);
                    psR.executeUpdate();
                    try (ResultSet keys = psR.getGeneratedKeys()) {
                        keys.next();
                        newId = keys.getInt(1);
                    }
                }

                try (PreparedStatement psU = conn.prepareStatement("UPDATE vehicles SET status = 'RENTED' WHERE plate = ?")) {
                    psU.setString(1, plate);
                    psU.executeUpdate();
                }

                conn.commit();
                sendJson(ex, 201, "{\"ok\":true,\"id\":" + newId + "}");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static void handleExtendRental(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN", "EMPLOYEE") == null) return;
        Map<String, String> body = parseFlatJson(readBody(ex));
        int rentalId = (int) parseDouble(body.get("rentalId"), 0);
        int extraDays = (int) parseDouble(body.get("days"), 0);
        if (rentalId <= 0 || extraDays <= 0) {
            sendJson(ex, 400, "{\"error\":\"Parámetros inválidos\"}");
            return;
        }

        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT start_date, due_date, return_date FROM rentals WHERE id = ?")) {
            ps.setInt(1, rentalId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    sendJson(ex, 404, "{\"error\":\"Contrato no encontrado\"}");
                    return;
                }
                if (rs.getDate("return_date") != null) {
                    sendJson(ex, 409, "{\"error\":\"El contrato ya fue finalizado\"}");
                    return;
                }
                LocalDate start = rs.getDate("start_date").toLocalDate();
                LocalDate newDue = rs.getDate("due_date").toLocalDate().plusDays(extraDays);
                long totalDays = ChronoUnit.DAYS.between(start, newDue);
                if (totalDays > 180) {
                    sendJson(ex, 400, "{\"error\":" + q("No se puede extender: la duración total (" + totalDays + " días) supera el tope de 180 días.") + "}");
                    return;
                }
                try (PreparedStatement upd = conn.prepareStatement("UPDATE rentals SET due_date = ? WHERE id = ?")) {
                    upd.setDate(1, Date.valueOf(newDue));
                    upd.setInt(2, rentalId);
                    upd.executeUpdate();
                }
                sendJson(ex, 200, "{\"ok\":true,\"dueDate\":" + q(newDue.toString()) + "}");
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static void handleReturnRental(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Método no permitido\"}");
            return;
        }
        if (requireRole(ex, "ADMIN", "EMPLOYEE", "CASHIER") == null) return;
        Map<String, String> body = parseFlatJson(readBody(ex));
        int rentalId = (int) parseDouble(body.get("rentalId"), 0);
        String returnStr = body.getOrDefault("returnDate", LocalDate.now().toString()).trim();
        LocalDate returnDate = LocalDate.parse(returnStr);

        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String plate;
                LocalDate startDate;
                LocalDate dueDate;
                Rental rental;

                String qSql = "SELECT r.vehicle_plate, v.brand, v.model, r.daily_rate, v.luxury_surcharge, v.status, "
                            + "r.start_date, r.due_date, r.return_date, r.customer_document "
                            + "FROM rentals r JOIN vehicles v ON v.plate = r.vehicle_plate WHERE r.id = ? FOR UPDATE";
                try (PreparedStatement ps = conn.prepareStatement(qSql)) {
                    ps.setInt(1, rentalId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            sendJson(ex, 404, "{\"error\":\"Contrato no encontrado\"}");
                            return;
                        }
                        if (rs.getDate("return_date") != null) {
                            conn.rollback();
                            sendJson(ex, 409, "{\"error\":\"Este contrato ya fue devuelto\"}");
                            return;
                        }
                        plate = rs.getString("vehicle_plate");
                        startDate = rs.getDate("start_date").toLocalDate();
                        dueDate = rs.getDate("due_date").toLocalDate();
                        Vehicle vehicle = buildVehicle(
                            plate,
                            rs.getString("brand"),
                            rs.getString("model"),
                            rs.getDouble("daily_rate"),
                            rs.getDouble("luxury_surcharge"),
                            rs.getString("status")
                        );
                        String customerDoc = rs.getString("customer_document");
                        rental = new Rental(rentalId, vehicle, new Customer(customerDoc, customerDoc, "", ""), startDate, dueDate, "");
                    }
                }

                if (returnDate.isBefore(startDate)) {
                    conn.rollback();
                    sendJson(ex, 400, "{\"error\":\"La fecha de devolución no puede ser anterior al inicio.\"}");
                    return;
                }

                long overdueDays = rental.calculateOverdueDays(returnDate);
                rental.registerReturn(returnDate);

                try (PreparedStatement updR = conn.prepareStatement("UPDATE rentals SET return_date = ? WHERE id = ?")) {
                    updR.setDate(1, Date.valueOf(returnDate));
                    updR.setInt(2, rentalId);
                    updR.executeUpdate();
                }

                try (PreparedStatement updV = conn.prepareStatement("UPDATE vehicles SET status = ? WHERE plate = ?")) {
                    updV.setString(1, rental.getVehicle().getStatus());
                    updV.setString(2, plate);
                    updV.executeUpdate();
                }

                if (overdueDays > 0) {
                    try (PreparedStatement insP = conn.prepareStatement(
                        "INSERT INTO penalties (rental_id, daily_penalty_rate) VALUES (?, ?) ON DUPLICATE KEY UPDATE daily_penalty_rate = VALUES(daily_penalty_rate)"
                    )) {
                        insP.setInt(1, rentalId);
                        insP.setDouble(2, DAILY_PENALTY_COP);
                        insP.executeUpdate();
                    }
                }

                try (PreparedStatement insI = conn.prepareStatement(
                    "INSERT INTO invoices (rental_id, issue_date, luxury_surcharge) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE issue_date = VALUES(issue_date)"
                )) {
                    insI.setInt(1, rentalId);
                    insI.setDate(2, Date.valueOf(returnDate));
                    insI.setDouble(3, rental.getLuxurySurcharge());
                    insI.executeUpdate();
                }

                conn.commit();
                sendJson(ex, 200, "{\"ok\":true,\"plate\":" + q(plate) + "}");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            sendJson(ex, 500, "{\"error\":" + q(e.getMessage()) + "}");
        }
    }

    private static String fetchVehiclesJson(Connection conn) throws SQLException {
        String sql = "SELECT v.plate, v.brand, v.model, vt.name AS type_name, v.daily_rate, v.luxury_surcharge, v.image_url, v.status "
                   + "FROM vehicles v JOIN vehicle_types vt ON v.vehicle_type_id = vt.id ORDER BY v.plate";
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("{")
                  .append("\"plate\":").append(q(rs.getString("plate"))).append(",")
                  .append("\"brand\":").append(q(rs.getString("brand"))).append(",")
                  .append("\"model\":").append(q(rs.getString("model"))).append(",")
                  .append("\"type\":").append(q(rs.getString("type_name"))).append(",")
                  .append("\"rate\":").append(rs.getLong("daily_rate")).append(",")
                  .append("\"surcharge\":").append(rs.getLong("luxury_surcharge")).append(",")
                  .append("\"imageUrl\":").append(q(rs.getString("image_url"))).append(",")
                  .append("\"status\":").append(q(rs.getString("status")))
                  .append("}");
            }
        }
        return sb.append("]").toString();
    }

    private static String fetchPublicVehiclesJson(Connection conn) throws SQLException {
        String sql = "SELECT v.plate, v.brand, v.model, vt.name AS type_name, v.daily_rate, v.luxury_surcharge, v.image_url "
                   + "FROM vehicles v JOIN vehicle_types vt ON v.vehicle_type_id = vt.id WHERE v.status = 'AVAILABLE' ORDER BY v.daily_rate ASC";
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("{")
                  .append("\"plate\":").append(q(rs.getString("plate"))).append(",")
                  .append("\"brand\":").append(q(rs.getString("brand"))).append(",")
                  .append("\"model\":").append(q(rs.getString("model"))).append(",")
                  .append("\"type\":").append(q(rs.getString("type_name"))).append(",")
                  .append("\"rate\":").append(rs.getLong("daily_rate")).append(",")
                  .append("\"surcharge\":").append(rs.getLong("luxury_surcharge")).append(",")
                  .append("\"imageUrl\":").append(q(rs.getString("image_url")))
                  .append("}");
            }
        }
        return sb.append("]").toString();
    }

    private static String fetchReservationsJson(Connection conn) throws SQLException {
        String sql = "SELECT res.id, res.vehicle_plate, v.brand, v.model, res.customer_name, res.doc_type, res.customer_document, res.customer_phone, "
                   + "res.start_date, res.due_date, res.status "
                   + "FROM reservations res JOIN vehicles v ON v.plate = res.vehicle_plate ORDER BY res.id DESC";
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("{")
                  .append("\"id\":").append(rs.getInt("id")).append(",")
                  .append("\"plate\":").append(q(rs.getString("vehicle_plate"))).append(",")
                  .append("\"vehicle\":").append(q(rs.getString("brand") + " " + rs.getString("model"))).append(",")
                  .append("\"customerName\":").append(q(rs.getString("customer_name"))).append(",")
                  .append("\"docType\":").append(q(rs.getString("doc_type"))).append(",")
                  .append("\"document\":").append(q(rs.getString("customer_document"))).append(",")
                  .append("\"phone\":").append(q(rs.getString("customer_phone"))).append(",")
                  .append("\"startDate\":").append(q(rs.getDate("start_date").toString())).append(",")
                  .append("\"dueDate\":").append(q(rs.getDate("due_date").toString())).append(",")
                  .append("\"status\":").append(q(rs.getString("status")))
                  .append("}");
            }
        }
        return sb.append("]").toString();
    }

    private static String fetchCustomersJson(Connection conn) throws SQLException {
        String sql = "SELECT document_number, doc_type, full_name, country, phone, license_number, license_expiry, address "
                   + "FROM customers ORDER BY full_name";
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("{")
                  .append("\"docType\":").append(q(rs.getString("doc_type"))).append(",")
                  .append("\"id\":").append(q(rs.getString("document_number"))).append(",")
                  .append("\"name\":").append(q(rs.getString("full_name"))).append(",")
                  .append("\"country\":").append(q(rs.getString("country"))).append(",")
                  .append("\"phone\":").append(q(rs.getString("phone"))).append(",")
                  .append("\"license\":").append(q(rs.getString("license_number"))).append(",")
                  .append("\"licenseExpiry\":").append(q(rs.getDate("license_expiry").toString())).append(",")
                  .append("\"address\":").append(q(rs.getString("address")))
                  .append("}");
            }
        }
        return sb.append("]").toString();
    }

    private static String fetchRentalsJson(Connection conn) throws SQLException {
        String sql = "SELECT r.id, r.vehicle_plate, r.customer_document, r.start_date, r.due_date, r.return_date, "
                   + "r.daily_rate, COALESCE(i.luxury_surcharge, v.luxury_surcharge, 0) AS surcharge, u.full_name AS operator_name "
                   + "FROM rentals r "
                   + "JOIN users u ON u.id = r.user_id "
                   + "JOIN vehicles v ON v.plate = r.vehicle_plate "
                   + "LEFT JOIN invoices i ON i.rental_id = r.id "
                   + "ORDER BY r.id ASC";
        StringBuilder sb = new StringBuilder("[");
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean first = true;
            while (rs.next()) {
                if (!first) sb.append(",");
                first = false;
                Date retDate = rs.getDate("return_date");
                sb.append("{")
                  .append("\"id\":").append(rs.getInt("id")).append(",")
                  .append("\"plate\":").append(q(rs.getString("vehicle_plate"))).append(",")
                  .append("\"customerId\":").append(q(rs.getString("customer_document"))).append(",")
                  .append("\"startDate\":").append(q(rs.getDate("start_date").toString())).append(",")
                  .append("\"dueDate\":").append(q(rs.getDate("due_date").toString())).append(",")
                  .append("\"returnDate\":").append(retDate == null ? "null" : q(retDate.toString())).append(",")
                  .append("\"dailyRate\":").append(rs.getLong("daily_rate")).append(",")
                  .append("\"surcharge\":").append(rs.getLong("surcharge")).append(",")
                  .append("\"operator\":").append(q(rs.getString("operator_name"))).append(",")
                  .append("\"returned\":").append(retDate != null)
                  .append("}");
            }
        }
        return sb.append("]").toString();
    }

    private static int resolveVehicleTypeId(Connection conn, String typeName) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM vehicle_types WHERE name = ?")) {
            ps.setString(1, typeName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        try (PreparedStatement ins = conn.prepareStatement("INSERT INTO vehicle_types (name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ins.setString(1, typeName);
            ins.executeUpdate();
            try (ResultSet keys = ins.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendText(HttpExchange ex, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    /**
     * Validates a phone number: optional '+' country prefix, 7-15 total digits
     * (7-12 subscriber digits), and rejects repeated-digit or sequential dummies.
     */
    private static boolean isValidPhone(String raw) {
        if (raw == null) return false;
        String trimmed = raw.trim();
        if (!trimmed.matches("^\\+?[0-9][0-9\\s\\-]{5,18}[0-9]$")) return false;

        String allDigits = trimmed.replaceAll("[^0-9]", "");
        if (allDigits.length() < 7 || allDigits.length() > 15) return false;

        String subscriber = allDigits;
        if (trimmed.startsWith("+") && trimmed.contains(" ")) {
            subscriber = trimmed.substring(trimmed.indexOf(' ') + 1).replaceAll("[^0-9]", "");
        }
        if (subscriber.length() < 7 || subscriber.length() > 12) return false;
        if (subscriber.matches("^(\\d)\\1+$") || allDigits.matches("^(\\d)\\1+$")) return false;

        String seqAsc = "0123456789012345";
        String seqDesc = "9876543210987654";
        return !seqAsc.contains(subscriber) && !seqDesc.contains(subscriber);
    }

    private static String q(String s) {
        if (s == null) return "null";
        return "\"" + s.replace("\\", "\\\\")
                       .replace("\"", "\\\"")
                       .replace("\n", "\\n")
                       .replace("\r", "\\r") + "\"";
    }

    private static double parseDouble(String raw, double fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Map<String, String> parseFlatJson(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null) return map;
        Pattern p = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|(-?\\d+(?:\\.\\d+)?|true|false|null))");
        Matcher m = p.matcher(json);
        while (m.find()) {
            String key = m.group(1);
            String strVal = m.group(2);
            String rawVal = m.group(3);
            if (strVal != null) {
                map.put(key, strVal.replace("\\\"", "\"").replace("\\\\", "\\"));
            } else if (rawVal != null && !"null".equals(rawVal)) {
                map.put(key, rawVal);
            }
        }
        return map;
    }
}
