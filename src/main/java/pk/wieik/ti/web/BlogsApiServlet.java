package pk.wieik.ti.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.image.ImageProcessor;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.Blog;
import pk.wieik.ti.repository.BlogApiRepository.BlogInput;
import pk.wieik.ti.repository.CommentRepository;
import pk.wieik.ti.repository.CommentRepository.CommentInfo;
import pk.wieik.ti.repository.ImageRepository;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.forbidden;
import static pk.wieik.ti.web.ApiSupport.json;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * GET /api/blogi, GET /api/blogi/{id}, GET /api/blogi/{id}/komentarze,
 * POST /api/blogi, PUT /api/blogi/{id}, POST /api/blogi/{id}/komentarze,
 * DELETE /api/blogi/{id} (administrator: ukrycie bloga).
 */
@WebServlet("/api/blogi/*")
public class BlogsApiServlet extends ApiServlet {
    private static final int MAX_TAGS = 10;
    private static final Set<String> FIELDS = Set.of("tytul", "wstep", "tresc", "status", "tagi");
    private final BlogApiRepository repository = new BlogApiRepository();
    private final CommentRepository comments = new CommentRepository();
    private final ImageRepository images = new ImageRepository();

    private static List<String> tags(JsonObject obj) {
        JsonElement element = obj.get("tagi");
        if (element == null || !element.isJsonArray()) {
            throw badRequest("Pole 'tagi' musi być tablicą nazw tagów");
        }
        List<String> result = new ArrayList<>();
        for (JsonElement item : element.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()
                    || item.getAsString().isBlank()) {
                throw badRequest("Pole 'tagi' musi zawierać niepuste nazwy tagów");
            }
            String name = item.getAsString().trim();
            if (result.stream().noneMatch(name::equalsIgnoreCase)) result.add(name);
        }
        if (result.size() > MAX_TAGS) {
            throw badRequest("Blog może mieć najwyżej " + MAX_TAGS + " tagów");
        }
        return result;
    }

    private static BlogInput readBlog(HttpServletRequest request) throws IOException {
        JsonObject obj = ApiSupport.readJson(request);
        if (!obj.keySet().equals(FIELDS)) {
            throw badRequest("Wymagane pola: tytul, wstep, tresc, status, tagi");
        }
        int status = ApiSupport.integer(obj, "status");
        if (status != 0 && status != 1) {
            throw badRequest("Pole 'status' musi mieć wartość 0 (szkic) albo 1 (opublikowany)");
        }
        return new BlogInput(
            ApiSupport.text(obj, "tytul", 1, 200), ApiSupport.text(obj, "wstep", 0, 500),
            ApiSupport.text(obj, "tresc", 1, 10_000), status, tags(obj)
        );
    }

    /** Blog widoczny publicznie (status 1) albo 404. */
    private Blog published(int id) throws SQLException {
        return repository.findById(id).filter(b -> b.status() == 1)
            .orElseThrow(() -> notFound("Nie znaleziono bloga"));
    }

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.isEmpty()) {
            ApiSupport.page(response, repository.findPublished(Filters.blogs(request)));
            return;
        }
        if (path.size() > 2 || (path.size() == 2 && !Set.of("komentarze", "okladka").contains(path.get(1)))) {
            throw noSuchPath();
        }
        int id = ApiSupport.id(path.get(0));
        Blog blog = published(id);
        if (path.size() == 1) json(response, 200, blog);
        else if (path.get(1).equals("komentarze")) json(response, 200, comments.findByBlog(id));
        else ApiSupport.image(request, response,
                    images.cover(id).orElseThrow(() -> notFound("Ten blog nie ma okładki")));
    }

    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.size() == 2 && path.get(1).equals("komentarze")) {
            addComment(request, response, ApiSupport.id(path.get(0)));
            return;
        }
        Account user = ApiSupport.requireUser(request, UserRepository.AUTHOR);
        if (!path.isEmpty()) throw badRequest("POST wykonujemy na /api/blogi (bez ID)");
        BlogInput input = readBlog(request);
        int id = repository.create(user.id(), input);
        response.setHeader("Location", request.getRequestURL().toString().replaceAll("/+$", "") + "/" + id);
        json(response, 201, repository.findById(id).orElseThrow());
    }

    /** {"tresc": "...", "komentarzNadrzednyId": null | id} — komentować może każdy zalogowany. */
    private void addComment(HttpServletRequest request, HttpServletResponse response, int blogId)
            throws IOException, SQLException {
        Account user = ApiSupport.requireUser(request, UserRepository.READER);
        published(blogId);
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("tresc"), Set.of("komentarzNadrzednyId"));
        String text = ApiSupport.text(body, "tresc", 1, 2000);
        Integer parentId = ApiSupport.optionalInteger(body, "komentarzNadrzednyId");
        if (parentId != null) {
            boolean valid = comments.findInfo(parentId)
                .filter(c -> c.blogId() == blogId && c.status() == 1)
                .isPresent();
            if (!valid) throw badRequest("Komentarz nadrzędny nie istnieje pod tym blogiem");
        }
        int id = comments.create(blogId, user.id(), parentId, text);
        response.setHeader("Location", request.getContextPath() + "/api/komentarze/" + id);
        json(response, 201, comments.findVisible(id).orElseThrow());
    }

    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        Account user = ApiSupport.requireUser(request, UserRepository.AUTHOR);
        if (path.size() == 2 && path.get(1).equals("okladka")) {
            setCover(request, response, user, ApiSupport.id(path.get(0)));
            return;
        }
        if (path.size() != 1) throw badRequest("PUT wymaga ID w adresie /api/blogi/ID");
        int id = ApiSupport.id(path.get(0));
        BlogInput input = readBlog(request);
        Blog existing = repository.findById(id).orElseThrow(() -> notFound("Nie znaleziono bloga"));
        if (existing.autorId() != user.id()) throw forbidden("Możesz edytować tylko własne blogi");
        if (existing.status() == 2) throw forbidden("Blog został ukryty przez administratora");
        if (!repository.update(id, input)) throw notFound("Nie znaleziono bloga");
        json(response, 200, repository.findById(id).orElseThrow());
    }

    /** Okładka: obrazek w treści żądania (Content-Type: image/...), najwyżej 5 MB → 200 i blog. */
    private void setCover(HttpServletRequest request, HttpServletResponse response, Account user, int id)
            throws IOException, SQLException {
        Blog blog = repository.findById(id).orElseThrow(() -> notFound("Nie znaleziono bloga"));
        if (blog.autorId() != user.id()) throw forbidden("Okładkę może zmienić tylko autor bloga");
        if (blog.status() == 2) throw forbidden("Blog został ukryty przez administratora");
        images.saveCover(id, ImageProcessor.cover(ApiSupport.readImage(request)));
        json(response, 200, repository.findById(id).orElseThrow());
    }

    /** Moderacja: administrator ukrywa blog (status 2); zgłoszenia bloga zostają zamknięte. */
    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.size() == 2 && path.get(1).equals("okladka")) {
            Account user = ApiSupport.requireUser(request, UserRepository.READER);
            int id = ApiSupport.id(path.get(0));
            Blog blog = repository.findById(id).orElseThrow(() -> notFound("Nie znaleziono bloga"));
            if (blog.autorId() != user.id() && !user.admin()) {
                throw forbidden("Okładkę może usunąć autor bloga albo administrator");
            }
            images.deleteCover(id);
            ApiSupport.noContent(response);
            return;
        }
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        Blog blog = repository.findById(id).orElseThrow(() -> notFound("Nie znaleziono bloga"));
        if (blog.status() != 2) repository.hide(id);
        ApiSupport.noContent(response);
    }

    static boolean canDelete(Account user, CommentInfo comment) {
        return user.admin() || user.id() == comment.autorId();
    }
}
