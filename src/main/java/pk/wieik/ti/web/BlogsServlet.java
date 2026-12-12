package pk.wieik.ti.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.AuthorRepository;
import pk.wieik.ti.repository.AuthorRepository.AuthorFilter;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.Blog;
import pk.wieik.ti.repository.BlogApiRepository.BlogFilter;
import pk.wieik.ti.repository.Page;
import pk.wieik.ti.repository.TagRepository;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import static pk.wieik.ti.web.Html.escape;
import static pk.wieik.ti.web.Html.param;
import static pk.wieik.ti.web.Html.selected;

@WebServlet("/blogi")
public class BlogsServlet extends HttpServlet {
    private final BlogApiRepository blogs = new BlogApiRepository();
    private final TagRepository tags = new TagRepository();
    private final AuthorRepository authors = new AuthorRepository();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        try {
            StringBuilder html = new StringBuilder(Html.nav(request)).append("<h1>Blogi</h1>");
            html.append(filterForm(request));
            try {
                BlogFilter filter = Filters.blogs(request);
                Page<Blog> page = blogs.findPublished(filter);
                html.append("<p>Znaleziono blogów: ").append(page.lacznie()).append("</p>");
                for (Blog blog : page.dane()) html.append(card(request, blog));
                if (page.dane().isEmpty()) html.append("<p>Brak blogów spełniających kryteria.</p>");
                html.append(Html.pager(request, filter.strona(), filter.liczba(), page.lacznie()));
            } catch (IllegalArgumentException ex) {
                html.append("<p class='error'>").append(escape(ex.getMessage())).append("</p>");
            }
            Html.send(response, "Blogi", html.toString());
        } catch (SQLException ex) {
            throw new ServletException("Błąd odczytu blogów", ex);
        }
    }

    private String filterForm(HttpServletRequest request) throws SQLException {
        String path = escape(request.getContextPath());
        StringBuilder tagOptions = new StringBuilder("<option value=''>wszystkie</option>");
        for (TagRepository.Tag tag : tags.findAll()) {
            tagOptions.append("<option").append(selected(request, "tag", tag.nazwa())).append(">")
                      .append(escape(tag.nazwa())).append("</option>");
        }
        StringBuilder authorOptions = new StringBuilder("<option value=''>wszyscy</option>");
        AuthorFilter withBlogs = new AuthorFilter(null, 1, "nazwa", false, 1, Filters.MAX_PAGE_SIZE);
        for (AuthorRepository.Author author : authors.find(withBlogs).dane()) {
            String id = String.valueOf(author.id());
            authorOptions.append("<option value='").append(id).append("'")
                         .append(selected(request, "autor", id)).append(">")
                         .append(escape(author.nazwaWyswietlana())).append("</option>");
        }
        return """
            <form class="filters" method="get" action="%1$s/blogi">
              <label>Szukaj<input name="fraza" value="%2$s" placeholder="tytuł, wstęp lub treść"></label>
              <label>Tag<select name="tag">%3$s</select></label>
              <label>Autor<select name="autor">%4$s</select></label>
              <label>Sortuj<select name="sortuj">
                <option value="dataPublikacji">od najnowszych</option>
                <option value="tytul"%5$s>tytuł</option>
                <option value="liczbaKomentarzy"%6$s>liczba komentarzy</option>
              </select></label>
              <button type="submit">Szukaj</button>
              <a href="%1$s/blogi">Wyczyść</a>
            </form>
            """.formatted(path, param(request, "fraza"), tagOptions, authorOptions,
                selected(request, "sortuj", "tytul"), selected(request, "sortuj", "liczbaKomentarzy"));
    }

    static String tagLinks(HttpServletRequest request, Blog blog) {
        StringBuilder html = new StringBuilder();
        for (String tag : blog.tagi()) {
            html.append("<a class='tag' href='").append(escape(request.getContextPath()))
                .append("/blogi?tag=").append(escape(URLEncoder.encode(tag, StandardCharsets.UTF_8)))
                .append("'>").append(escape(tag)).append("</a>");
        }
        return html.toString();
    }

    static String authorLink(HttpServletRequest request, Blog blog) {
        return "<a href='" + escape(request.getContextPath()) + "/blogi?autor=" + blog.autorId() + "'>"
            + escape(blog.autorNazwa()) + "</a>";
    }

    static String date(String value) {
        return value == null ? "" : escape(value.length() > 10 ? value.substring(0, 10) : value);
    }

    private static String card(HttpServletRequest request, Blog blog) {
        return """
            <article class="blog">
              <h2><a href="%1$s/blog?id=%2$d">%3$s</a></h2>
              <p class="meta">%4$s · %5$s · komentarze: %6$d</p>
              <p>%7$s</p>
              <p>%8$s</p>
            </article>
            """.formatted(escape(request.getContextPath()), blog.id(), escape(blog.tytul()),
                authorLink(request, blog), date(blog.dataPublikacji()), blog.liczbaKomentarzy(),
                escape(blog.wstep()), tagLinks(request, blog));
    }
}
