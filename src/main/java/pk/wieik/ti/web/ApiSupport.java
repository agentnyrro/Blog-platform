package pk.wieik.ti.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.image.ImageProcessor;
import pk.wieik.ti.repository.ImageRepository.StoredImage;
import pk.wieik.ti.repository.Page;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ApiSupport {
    public static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    public static final int MAX_BODY = 32_768;

    private static final UserRepository USERS = new UserRepository();

    private ApiSupport() {}

    /** Błąd, który ApiServlet zamienia na odpowiedź JSON {"blad": ...} z podanym kodem. */
    public static class ApiException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public final int status;
        public final transient Map<String, Object> body;

        public ApiException(int status, String message) {
            this(status, message, Map.of());
        }

        public ApiException(int status, String message, Map<String, Object> extra) {
            super(message);
            this.status = status;
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("blad", message);
            map.putAll(extra);
            this.body = map;
        }
    }

    public static ApiException badRequest(String message) { return new ApiException(400, message); }
    public static ApiException notFound(String message) { return new ApiException(404, message); }
    public static ApiException forbidden(String message) { return new ApiException(403, message); }
    public static ApiException conflict(String message) { return new ApiException(409, message); }

    // ---------- odpowiedzi ----------

    public static void json(HttpServletResponse response, int code, Object value)
            throws IOException {
        response.setStatus(code);
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write(GSON.toJson(value));
    }

    public static void error(HttpServletResponse response, int code, String message)
            throws IOException {
        json(response, code, Map.of("blad", message));
    }

    public static void noContent(HttpServletResponse response) {
        response.setStatus(204);
    }

    public static void page(HttpServletResponse response, Page<?> page) throws IOException {
        response.setHeader("X-Total-Count", String.valueOf(page.lacznie()));
        json(response, 200, page.dane());
    }

    // ---------- adres ----------

    public static List<String> path(HttpServletRequest request) {
        List<String> parts = new ArrayList<>();
        String path = request.getPathInfo();
        if (path == null) return parts;
        for (String part : path.split("/")) {
            if (!part.isEmpty()) parts.add(part);
        }
        return parts;
    }

    public static int id(String segment) {
        if (!segment.matches("[1-9][0-9]*")) {
            throw new IllegalArgumentException("Identyfikator w adresie musi być liczbą dodatnią");
        }
        try {
            return Integer.parseInt(segment);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Identyfikator jest za duży");
        }
    }

    // ---------- sesja i uprawnienia ----------

    /** Zalogowany użytkownik (stan z bazy) albo pusty, jeśli nikt nie jest zalogowany. */
    public static Optional<Account> currentUser(HttpServletRequest request) throws SQLException {
        if (!Auth.isLoggedIn(request)) return Optional.empty();
        Optional<Account> account = USERS.findAccount(Auth.userId(request));
        if (account.isEmpty()) Auth.endSession(request); // konto zostało usunięte
        return account;
    }

    /**
     * Wymaga zalogowania i poziomu co najmniej minLevel. Uprawnienia i blokada są czytane
     * z bazy przy każdym żądaniu, więc decyzje administratora działają od razu.
     * Zablokowane konto zostaje wylogowane (403 z datą i powodem blokady).
     */
    public static Account requireUser(HttpServletRequest request, int minLevel) throws SQLException {
        Account account = currentUser(request)
            .orElseThrow(() -> new ApiException(401, "Najpierw zaloguj się"));
        if (account.zablokowany()) {
            Auth.endSession(request);
            throw banned(account);
        }
        if (account.uprawnienia() < minLevel) {
            throw forbidden(minLevel >= UserRepository.ADMIN
                ? "Operacja wymaga uprawnień administratora"
                : "Operacja wymaga uprawnień do pisania");
        }
        return account;
    }

    public static ApiException banned(Account account) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("blokadaDo", account.blokadaDo());
        extra.put("powodBlokady", account.powodBlokady());
        return new ApiException(403, Auth.banMessage(account), extra);
    }

    // ---------- obrazki ----------

    /**
     * Czyta obrazek wysłany jako cała treść żądania PUT (Content-Type: image/...).
     * Format i tak sprawdza ImageProcessor po zawartości pliku.
     */
    public static byte[] readImage(HttpServletRequest request) throws IOException {
        String type = request.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new ApiException(415, "Wyślij obrazek z nagłówkiem Content-Type: image/jpeg, image/png albo image/gif");
        }
        if (request.getContentLengthLong() > ImageProcessor.MAX_BYTES) {
            throw new ApiException(413, "Obrazek może mieć najwyżej 5 MB");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        try (InputStream in = request.getInputStream()) {
            int n;
            while ((n = in.read(chunk)) != -1) {
                if (out.size() + n > ImageProcessor.MAX_BYTES) {
                    throw new ApiException(413, "Obrazek może mieć najwyżej 5 MB");
                }
                out.write(chunk, 0, n);
            }
        }
        return out.toByteArray();
    }

    /**
     * Wysyła zapisany obrazek. Adres z ?v=wersja nigdy nie zmienia treści (nowy obrazek = nowa wersja),
     * więc przeglądarka może go trzymać rok; bez v przeglądarka pyta serwer (ETag → 304).
     */
    public static void image(HttpServletRequest request, HttpServletResponse response, StoredImage image)
            throws IOException {
        String etag = "\"" + image.wersja() + "\"";
        response.setHeader("ETag", etag);
        response.setHeader("X-Content-Type-Options", "nosniff");
        boolean versioned = String.valueOf(image.wersja()).equals(request.getParameter("v"));
        response.setHeader("Cache-Control", versioned ? "public, max-age=31536000, immutable" : "no-cache");
        if (etag.equals(request.getHeader("If-None-Match"))) {
            response.setStatus(304);
            return;
        }
        response.setStatus(200);
        response.setContentType(image.typ());
        response.setContentLength(image.dane().length);
        response.getOutputStream().write(image.dane());
    }

    // ---------- treść żądania (JSON) ----------

    /** Czyta obiekt JSON (415 bez application/json, 413 powyżej 32 KiB, 400 przy błędnej składni). */
    public static JsonObject readJson(HttpServletRequest request) throws IOException {
        String type = request.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).split(";", 2)[0]
                .trim().equals("application/json")) {
            throw new ApiException(415, "Użyj Content-Type: application/json");
        }
        request.setCharacterEncoding("UTF-8");
        StringBuilder text = new StringBuilder();
        char[] chunk = new char[2048];
        try (Reader reader = request.getReader()) {
            int n;
            while ((n = reader.read(chunk)) != -1) {
                if (text.length() + n > MAX_BODY) {
                    throw new ApiException(413, "Za duży JSON (maksymalnie 32 KiB)");
                }
                text.append(chunk, 0, n);
            }
        } catch (CharacterCodingException ex) {
            throw badRequest("Treść żądania musi być zakodowana w UTF-8");
        }
        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(text.toString());
        } catch (JsonParseException ex) {
            throw badRequest("Treść żądania nie jest poprawnym JSON");
        }
        if (!parsed.isJsonObject()) {
            throw badRequest("Treść musi być obiektem JSON");
        }
        return parsed.getAsJsonObject();
    }

    /** Obiekt musi mieć wszystkie pola required i żadnych spoza required + optional. */
    public static void fields(JsonObject obj, Set<String> required, Set<String> optional) {
        boolean ok = obj.keySet().containsAll(required) && obj.keySet().stream()
            .allMatch(key -> required.contains(key) || optional.contains(key));
        if (!ok) {
            List<String> names = new ArrayList<>(required);
            optional.forEach(name -> names.add(name + " (opcjonalne)"));
            names.sort(null);
            throw badRequest("Wymagane pola: " + String.join(", ", names));
        }
    }

    public static String text(JsonObject obj, String name, int min, int max) {
        JsonElement element = obj.get(name);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            throw badRequest("Pole '" + name + "' musi być tekstem");
        }
        String value = element.getAsString().trim();
        if (value.length() < min || value.length() > max) {
            throw badRequest("Pole '" + name + "' musi mieć " + min + "–" + max + " znaków");
        }
        return value;
    }

    /** Tekst albo null, gdy pola nie ma, jest null albo jest pustym napisem. */
    public static String optionalText(JsonObject obj, String name, int max) {
        JsonElement element = obj.get(name);
        if (element == null || element.isJsonNull()) return null;
        String value = text(obj, name, 0, max);
        return value.isEmpty() ? null : value;
    }

    public static int integer(JsonObject obj, String name) {
        JsonElement element = obj.get(name);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw badRequest("Pole '" + name + "' musi być liczbą całkowitą");
        }
        try {
            return Integer.parseInt(element.getAsString());
        } catch (NumberFormatException ex) {
            throw badRequest("Pole '" + name + "' musi być liczbą całkowitą");
        }
    }

    /** Liczba albo null, gdy pola nie ma lub jest null. */
    public static Integer optionalInteger(JsonObject obj, String name) {
        JsonElement element = obj.get(name);
        if (element == null || element.isJsonNull()) return null;
        return integer(obj, name);
    }
}
