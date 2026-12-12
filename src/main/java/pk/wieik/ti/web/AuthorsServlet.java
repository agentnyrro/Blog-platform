package pk.wieik.ti.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.AuthorRepository.Author;
import pk.wieik.ti.repository.AuthorRepository.AuthorFilter;
import pk.wieik.ti.repository.Page;

import java.io.IOException;
import java.sql.SQLException;

import static pk.wieik.ti.web.Html.escape;
import static pk.wieik.ti.web.Html.param;
import static pk.wieik.ti.web.Html.selected;

@WebServlet("/autorzy")
public class AuthorsServlet extends HttpServlet {
    private final AuthorRepository authors = new AuthorRepository();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = escape(request.getContextPath());
        StringBuilder html = new StringBuilder(Html.nav(request)).append("<h1>Autorzy</h1>");
        html.append("""
            <form class="filters" method="get" action="%1$s/autorzy">
              <label>Nazwa<input name="nazwa" value="%2$s" placeholder="nazwa lub login"></label>
              <label>Sortuj<select name="sortuj">
                <option value="nazwa">nazwa</option>
                <option value="liczbaBlogow"%3$s>liczba blogów</option>
                <option value="liczbaObserwujacych"%4$s>liczba obserwujących</option>
              </select></label>
              <button type="submit">Szukaj</button>
              <a href="%1$s/autorzy">Wyczyść</a>
            </form>
            """.formatted(path, param(request, "nazwa"),
                selected(request, "sortuj", "liczbaBlogow"), selected(request, "sortuj", "liczbaObserwujacych")));
        try {
            AuthorFilter filter = Filters.authors(request);
            Page<Author> page = authors.find(filter);
            html.append("<p>Znaleziono autorów: ").append(page.lacznie()).append("</p>")
                .append("<table><thead><tr><th>Autor</th><th>Login</th><th>Opis</th><th>Blogi</th>")
                .append("<th>Obserwujący</th><th>Dołączył</th></tr></thead><tbody>");
            for (Author author : page.dane()) {
                html.append("<tr><td><a href='").append(path).append("/blogi?autor=").append(author.id())
                    .append("'>").append(escape(author.nazwaWyswietlana())).append("</a></td><td>")
                    .append(escape(author.login())).append("</td><td>")
                    .append(escape(author.opis())).append("</td><td>")
                    .append(author.liczbaBlogow()).append("</td><td>")
                    .append(author.liczbaObserwujacych()).append("</td><td>")
                    .append(BlogsServlet.date(author.dataRejestracji())).append("</td></tr>");
            }
            html.append("</tbody></table>")
                .append(Html.pager(request, filter.strona(), filter.liczba(), page.lacznie()));
        } catch (IllegalArgumentException ex) {
            html.append("<p class='error'>").append(escape(ex.getMessage())).append("</p>");
        } catch (SQLException ex) {
            throw new ServletException("Błąd odczytu autorów", ex);
        }
        Html.send(response, "Autorzy", html.toString());
    }
}
