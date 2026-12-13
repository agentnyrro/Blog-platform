package pk.wieik.ti.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.CommentRepository;
import pk.wieik.ti.repository.CommentRepository.CommentInfo;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import static pk.wieik.ti.web.ApiSupport.forbidden;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * GET /api/komentarze/{id} — pojedynczy widoczny komentarz.
 * DELETE /api/komentarze/{id} — usunięcie (ukrycie) przez autora komentarza albo administratora.
 * Nowe komentarze dodaje się przez POST /api/blogi/{id}/komentarze.
 */
@WebServlet("/api/komentarze/*")
public class CommentsApiServlet extends ApiServlet {
    private final CommentRepository comments = new CommentRepository();

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        CommentInfo info = comments.findInfo(id).filter(c -> c.status() == 1 && c.statusBloga() == 1)
            .orElseThrow(() -> notFound("Nie znaleziono komentarza"));
        ApiSupport.json(response, 200, comments.findVisible(info.id()).orElseThrow());
    }

    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        Account user = ApiSupport.requireUser(request, UserRepository.READER);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        CommentInfo info = comments.findInfo(id).filter(c -> c.status() == 1)
            .orElseThrow(() -> notFound("Nie znaleziono komentarza"));
        if (!BlogsApiServlet.canDelete(user, info)) {
            throw forbidden("Możesz usuwać tylko własne komentarze");
        }
        comments.hide(id);
        ApiSupport.noContent(response);
    }
}
