package pk.wieik.ti.web;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.TagRepository;
import pk.wieik.ti.repository.TagRepository.Tag;
import pk.wieik.ti.repository.UserRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.conflict;
import static pk.wieik.ti.web.ApiSupport.json;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * GET /api/tagi, GET /api/tagi/{id}, GET /api/tagi/{id}/blogi,
 * POST /api/tagi, PUT /api/tagi/{id}, DELETE /api/tagi/{id} (administrator).
 */
@WebServlet("/api/tagi/*")
public class TagsApiServlet extends ApiServlet {
    public static final int MAX_NAME = 30;
    private final TagRepository tags = new TagRepository();
    private final BlogApiRepository blogs = new BlogApiRepository();

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.isEmpty()) {
            json(response, 200, tags.findAll());
            return;
        }
        if (path.size() > 2 || (path.size() == 2 && !path.get(1).equals("blogi"))) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        Tag tag = tags.findById(id).orElseThrow(() -> notFound("Nie znaleziono tagu"));
        if (path.size() == 1) json(response, 200, tag);
        else ApiSupport.page(response, blogs.findPublished(Filters.blogs(request, id, null)));
    }

    /** Nazwa tagu trafia do adresów (/api/ja/tagi/{nazwa}), więc nie może zawierać ukośników. */
    private static String readName(HttpServletRequest request) throws IOException {
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("nazwa"), Set.of());
        String name = ApiSupport.text(body, "nazwa", 1, MAX_NAME);
        if (!name.matches("[^/\\\\\\p{Cntrl}]+")) {
            throw badRequest("Nazwa tagu nie może zawierać ukośników ani znaków sterujących");
        }
        return name;
    }

    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (!path.isEmpty()) throw noSuchPath();
        String name = readName(request);
        if (tags.findByName(name).isPresent()) throw conflict("Taki tag już istnieje");
        int id = tags.create(name);
        response.setHeader("Location", request.getContextPath() + "/api/tagi/" + id);
        json(response, 201, tags.findById(id).orElseThrow());
    }

    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        String name = readName(request);
        if (tags.findById(id).isEmpty()) throw notFound("Nie znaleziono tagu");
        Optional<Tag> sameName = tags.findByName(name);
        if (sameName.isPresent() && sameName.get().id() != id) throw conflict("Taki tag już istnieje");
        tags.rename(id, name);
        json(response, 200, tags.findById(id).orElseThrow());
    }

    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        if (!tags.delete(id)) throw notFound("Nie znaleziono tagu");
        ApiSupport.noContent(response);
    }
}
