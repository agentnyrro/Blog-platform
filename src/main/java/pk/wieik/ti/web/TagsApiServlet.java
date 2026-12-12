package pk.wieik.ti.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.TagRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static pk.wieik.ti.web.ApiSupport.error;
import static pk.wieik.ti.web.ApiSupport.json;

/** GET /api/tagi, GET /api/tagi/{id}, GET /api/tagi/{id}/blogi. */
@WebServlet("/api/tagi/*")
public class TagsApiServlet extends HttpServlet {
    private final TagRepository tags = new TagRepository();
    private final BlogApiRepository blogs = new BlogApiRepository();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            List<String> path = ApiSupport.path(request);
            if (path.isEmpty()) {
                json(response, 200, tags.findAll());
                return;
            }
            if (path.size() > 2 || (path.size() == 2 && !path.get(1).equals("blogi"))) {
                error(response, 404, "Nie ma takiego adresu");
                return;
            }
            int id = ApiSupport.id(path.get(0));
            Optional<TagRepository.Tag> tag = tags.findById(id);
            if (tag.isEmpty()) error(response, 404, "Nie znaleziono tagu");
            else if (path.size() == 1) json(response, 200, tag.get());
            else ApiSupport.page(response, blogs.findPublished(Filters.blogs(request, id, null)));
        } catch (IllegalArgumentException ex) {
            error(response, 400, ex.getMessage());
        } catch (SQLException ex) {
            getServletContext().log("Błąd GET /api/tagi", ex);
            error(response, 500, "Błąd bazy danych");
        }
    }
}
