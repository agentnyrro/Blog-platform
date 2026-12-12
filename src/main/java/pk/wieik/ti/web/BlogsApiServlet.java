package pk.wieik.ti.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.BlogInput;
import pk.wieik.ti.repository.CommentRepository;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.error;
import static pk.wieik.ti.web.ApiSupport.json;

/** GET /api/blogi, GET /api/blogi/{id}, GET /api/blogi/{id}/komentarze, POST, PUT. */
@WebServlet("/api/blogi/*")
public class BlogsApiServlet extends HttpServlet {
    private static final int MAX_BODY = 32_768;
    private static final int MAX_TAGS = 10;
    private static final Set<String> FIELDS = Set.of("tytul", "wstep", "tresc", "status", "tagi");
    private final BlogApiRepository repository = new BlogApiRepository();
    private final CommentRepository comments = new CommentRepository();

    /** Operacje zapisujące mogą wykonywać tylko użytkownicy z poziomem >= 1. */
    private static boolean allowWrite(HttpServletRequest request,
                                      HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            error(response, 401, "Najpierw zaloguj się w /logowanie");
            return false;
        }
        Object level = session.getAttribute("uprawnienia");
        if (!(level instanceof Integer) || ((Integer) level) < 1) {
            error(response, 403, "Operacja wymaga uprawnień do pisania blogów");
            return false;
        }
        return true;
    }

    private static int integer(JsonObject obj, String name) {
        JsonElement element = obj.get(name);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Pole '" + name + "' musi być liczbą całkowitą");
        }
        try {
            return Integer.parseInt(element.getAsString());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Pole '" + name + "' musi być liczbą całkowitą");
        }
    }

    private static String text(JsonObject obj, String name, int min, int max) {
        JsonElement element = obj.get(name);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Pole '" + name + "' musi być tekstem");
        }
        String value = element.getAsString().trim();
        if (value.length() < min || value.length() > max) {
            throw new IllegalArgumentException("Pole '" + name + "' musi mieć " + min + "–" + max + " znaków");
        }
        return value;
    }

    private static List<String> tags(JsonObject obj) {
        JsonElement element = obj.get("tagi");
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("Pole 'tagi' musi być tablicą nazw tagów");
        }
        List<String> result = new ArrayList<>();
        for (JsonElement item : element.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()
                    || item.getAsString().isBlank()) {
                throw new IllegalArgumentException("Pole 'tagi' musi zawierać niepuste nazwy tagów");
            }
            String name = item.getAsString().trim();
            if (result.stream().noneMatch(name::equalsIgnoreCase)) result.add(name);
        }
        if (result.size() > MAX_TAGS) {
            throw new IllegalArgumentException("Blog może mieć najwyżej " + MAX_TAGS + " tagów");
        }
        return result;
    }

    private static BlogInput readInput(HttpServletRequest request) throws IOException {
        String type = request.getContentType();
        if (type == null || !type.toLowerCase(Locale.ROOT).split(";", 2)[0]
                .trim().equals("application/json")) {
            throw new UnsupportedMediaTypeException();
        }
        request.setCharacterEncoding("UTF-8");
        StringBuilder text = new StringBuilder();
        char[] chunk = new char[2048];
        try (Reader reader = request.getReader()) {
            int n;
            while ((n = reader.read(chunk)) != -1) {
                if (text.length() + n > MAX_BODY) throw new TooLargeException();
                text.append(chunk, 0, n);
            }
        } catch (CharacterCodingException ex) {
            throw new IllegalArgumentException("Treść żądania musi być zakodowana w UTF-8");
        }
        String body = text.toString();

        JsonElement parsed;
        try {
            parsed = JsonParser.parseString(body);
        } catch (JsonParseException ex) {
            throw new IllegalArgumentException("Treść żądania nie jest poprawnym JSON");
        }
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("Treść musi być obiektem JSON");
        }
        JsonObject obj = parsed.getAsJsonObject();
        if (!obj.keySet().equals(FIELDS)) {
            throw new IllegalArgumentException("Wymagane pola: tytul, wstep, tresc, status, tagi");
        }
        int status = integer(obj, "status");
        if (status != 0 && status != 1) {
            throw new IllegalArgumentException("Pole 'status' musi mieć wartość 0 (szkic) albo 1 (opublikowany)");
        }
        return new BlogInput(
            text(obj, "tytul", 1, 200), text(obj, "wstep", 0, 500),
            text(obj, "tresc", 1, 10_000), status, tags(obj)
        );
    }

    private static class UnsupportedMediaTypeException extends RuntimeException {}
    private static class TooLargeException extends RuntimeException {}

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            List<String> path = ApiSupport.path(request);
            if (path.isEmpty()) {
                ApiSupport.page(response, repository.findPublished(Filters.blogs(request)));
                return;
            }
            if (path.size() > 2 || (path.size() == 2 && !path.get(1).equals("komentarze"))) {
                error(response, 404, "Nie ma takiego adresu");
                return;
            }
            int id = ApiSupport.id(path.get(0));
            Optional<BlogApiRepository.Blog> blog = repository.findById(id).filter(b -> b.status() == 1);
            if (blog.isEmpty()) error(response, 404, "Nie znaleziono bloga");
            else if (path.size() == 1) json(response, 200, blog.get());
            else json(response, 200, comments.findByBlog(id));
        } catch (IllegalArgumentException ex) {
            error(response, 400, ex.getMessage());
        } catch (SQLException ex) {
            getServletContext().log("Błąd GET /api/blogi", ex);
            error(response, 500, "Błąd bazy danych");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!allowWrite(request, response)) return;
        try {
            if (!ApiSupport.path(request).isEmpty()) {
                error(response, 400, "POST wykonujemy na /api/blogi (bez ID)");
                return;
            }
            BlogInput input = readInput(request);
            int userId = (Integer) request.getSession(false).getAttribute("userId");
            int id = repository.create(userId, input);
            response.setHeader("Location", request.getRequestURL().toString().replaceAll("/+$", "") + "/" + id);
            json(response, 201, repository.findById(id).orElseThrow());
        } catch (UnsupportedMediaTypeException ex) {
            error(response, 415, "Użyj Content-Type: application/json");
        } catch (TooLargeException ex) {
            error(response, 413, "Za duży JSON (maksymalnie 32 KiB)");
        } catch (IllegalArgumentException | JsonParseException ex) {
            error(response, 400, ex.getMessage());
        } catch (SQLException ex) {
            databaseError(response, ex);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!allowWrite(request, response)) return;
        try {
            List<String> path = ApiSupport.path(request);
            if (path.size() != 1) {
                error(response, 400, "PUT wymaga ID w adresie /api/blogi/ID");
                return;
            }
            int id = ApiSupport.id(path.get(0));
            BlogInput input = readInput(request);
            Optional<BlogApiRepository.Blog> existing = repository.findById(id);
            if (existing.isEmpty()) {
                error(response, 404, "Nie znaleziono bloga");
                return;
            }
            int userId = (Integer) request.getSession(false).getAttribute("userId");
            if (existing.get().autorId() != userId) {
                error(response, 403, "Możesz edytować tylko własne blogi");
                return;
            }
            if (existing.get().status() == 2) {
                error(response, 403, "Blog został ukryty przez administratora");
                return;
            }
            if (!repository.update(id, input)) {
                error(response, 404, "Nie znaleziono bloga");
                return;
            }
            json(response, 200, repository.findById(id).orElseThrow());
        } catch (UnsupportedMediaTypeException ex) {
            error(response, 415, "Użyj Content-Type: application/json");
        } catch (TooLargeException ex) {
            error(response, 413, "Za duży JSON (maksymalnie 32 KiB)");
        } catch (IllegalArgumentException | JsonParseException ex) {
            error(response, 400, ex.getMessage());
        } catch (SQLException ex) {
            databaseError(response, ex);
        }
    }

    private void databaseError(HttpServletResponse response, SQLException ex)
            throws IOException {
        if (ex.getErrorCode() == 19) { // SQLite: naruszenie ograniczeń/klucza obcego
            error(response, 400, "Dane naruszają ograniczenia bazy danych");
        } else {
            getServletContext().log("Błąd zapisu REST API", ex);
            error(response, 500, "Błąd bazy danych");
        }
    }
}
