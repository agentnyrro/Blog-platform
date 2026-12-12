package pk.wieik.ti.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.Blog;
import pk.wieik.ti.repository.CommentRepository;
import pk.wieik.ti.repository.CommentRepository.Comment;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static pk.wieik.ti.web.Html.escape;

@WebServlet("/blog")
public class BlogServlet extends HttpServlet {
    private final BlogApiRepository blogs = new BlogApiRepository();
    private final CommentRepository comments = new CommentRepository();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        try {
            Optional<Blog> blog = Optional.empty();
            String id = request.getParameter("id");
            if (id != null && id.matches("[1-9][0-9]{0,8}")) {
                blog = blogs.findById(Integer.parseInt(id)).filter(b -> b.status() == 1);
            }
            if (blog.isEmpty()) {
                response.setStatus(404);
                Html.send(response, "Nie znaleziono", Html.nav(request)
                    + "<h1>Nie znaleziono bloga</h1><p><a href='" + escape(request.getContextPath())
                    + "/blogi'>Wróć do listy blogów</a></p>");
                return;
            }
            Html.send(response, blog.get().tytul(),
                Html.nav(request) + article(request, blog.get())
                + commentSection(comments.findByBlog(blog.get().id())));
        } catch (SQLException ex) {
            throw new ServletException("Błąd odczytu bloga", ex);
        }
    }

    private static String article(HttpServletRequest request, Blog blog) {
        return """
            <article>
              <h1>%s</h1>
              <p class="meta">%s · %s</p>
              <p>%s</p>
              <p><strong>%s</strong></p>
              <p class="tresc">%s</p>
            </article>
            """.formatted(escape(blog.tytul()), BlogsServlet.authorLink(request, blog),
                BlogsServlet.date(blog.dataPublikacji()), BlogsServlet.tagLinks(request, blog),
                escape(blog.wstep()), escape(blog.tresc()));
    }

    private static String commentSection(List<Comment> list) {
        StringBuilder html = new StringBuilder("<h2>Komentarze (").append(list.size()).append(")</h2>");
        for (Comment comment : list) {
            html.append("<div class='comment'><p class='meta'><strong>")
                .append(escape(comment.autorNazwa())).append("</strong> · ")
                .append(escape(comment.dataUtworzenia()))
                .append(comment.komentarzNadrzednyId() == null ? "" : " · odpowiedź")
                .append("</p><p>").append(escape(comment.tresc())).append("</p></div>");
        }
        return html.toString();
    }
}
