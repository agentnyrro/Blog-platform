package pk.wieik.ti.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.BlogApiRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static pk.wieik.ti.web.ApiSupport.error;
import static pk.wieik.ti.web.ApiSupport.json;

/** GET /api/uzytkownicy, GET /api/uzytkownicy/{id}, GET /api/uzytkownicy/{id}/blogi. */
@WebServlet("/api/uzytkownicy/*")
public class UsersApiServlet extends HttpServlet {
    private final AuthorRepository authors = new AuthorRepository();
    private final BlogApiRepository blogs = new BlogApiRepository();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            List<String> path = ApiSupport.path(request);
            if (path.isEmpty()) {
                ApiSupport.page(response, authors.find(Filters.authors(request)));
                return;
            }
            if (path.size() > 2 || (path.size() == 2 && !path.get(1).equals("blogi"))) {
                error(response, 404, "Nie ma takiego adresu");
                return;
            }
            int id = ApiSupport.id(path.get(0));
            Optional<AuthorRepository.Author> author = authors.findById(id);
            if (author.isEmpty()) error(response, 404, "Nie znaleziono użytkownika");
            else if (path.size() == 1) json(response, 200, author.get());
            else ApiSupport.page(response, blogs.findPublished(Filters.blogs(request, null, id)));
        } catch (IllegalArgumentException ex) {
            error(response, 400, ex.getMessage());
        } catch (SQLException ex) {
            getServletContext().log("Błąd GET /api/uzytkownicy", ex);
            error(response, 500, "Błąd bazy danych");
        }
    }
}
