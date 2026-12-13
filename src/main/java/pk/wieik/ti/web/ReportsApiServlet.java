package pk.wieik.ti.web;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.BlogApiRepository;
import pk.wieik.ti.repository.BlogApiRepository.Blog;
import pk.wieik.ti.repository.CommentRepository;
import pk.wieik.ti.repository.CommentRepository.CommentInfo;
import pk.wieik.ti.repository.ReportRepository;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.conflict;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * POST /api/zgloszenia — zgłoszenie bloga lub komentarza (każdy zalogowany).
 * GET /api/zgloszenia[?status=0|1|2], GET /api/zgloszenia/{id} — lista dla administratora.
 * PUT /api/zgloszenia/{id} {"status":1} — odrzucenie zgłoszenia przez administratora.
 * Status 2 (treść usunięta) ustawia się sam po DELETE bloga albo komentarza.
 */
@WebServlet("/api/zgloszenia/*")
public class ReportsApiServlet extends ApiServlet {
    private final ReportRepository reports = new ReportRepository();
    private final BlogApiRepository blogs = new BlogApiRepository();
    private final CommentRepository comments = new CommentRepository();

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.isEmpty()) {
            ApiSupport.json(response, 200, reports.findAll(statusFilter(request)));
            return;
        }
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        ApiSupport.json(response, 200,
            reports.findById(id).orElseThrow(() -> notFound("Nie znaleziono zgłoszenia")));
    }

    static Integer statusFilter(HttpServletRequest request) {
        String value = request.getParameter("status");
        if (value == null || value.isBlank()) return null;
        if (!value.matches("[012]")) throw badRequest("Parametr status: 0, 1 albo 2");
        return Integer.parseInt(value);
    }

    /** {"blogId": 3, "komentarzId": null | id, "powod": "Spam", "opis": "..."} */
    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (!path.isEmpty()) throw noSuchPath();
        Account user = ApiSupport.requireUser(request, UserRepository.READER);
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("blogId", "powod"), Set.of("komentarzId", "opis"));
        int blogId = ApiSupport.integer(body, "blogId");
        Integer commentId = ApiSupport.optionalInteger(body, "komentarzId");
        String reason = ApiSupport.text(body, "powod", 1, 100);
        String description = ApiSupport.optionalText(body, "opis", 1000);

        Blog blog = blogs.findById(blogId).filter(b -> b.status() == 1)
            .orElseThrow(() -> notFound("Nie znaleziono bloga"));
        int authorId = blog.autorId();
        if (commentId != null) {
            CommentInfo comment = comments.findInfo(commentId)
                .filter(c -> c.blogId() == blogId && c.status() == 1)
                .orElseThrow(() -> notFound("Nie znaleziono komentarza pod tym blogiem"));
            authorId = comment.autorId();
        }
        if (authorId == user.id()) throw badRequest("Nie możesz zgłosić własnej treści");
        if (reports.hasOpen(user.id(), blogId, commentId)) {
            throw conflict("Ta treść czeka już na rozpatrzenie Twojego zgłoszenia");
        }
        int id = reports.create(user.id(), blogId, commentId, reason, description);
        response.setHeader("Location", request.getContextPath() + "/api/zgloszenia/" + id);
        ApiSupport.json(response, 201, Map.of("id", id, "status", ReportRepository.NEW));
    }

    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("status"), Set.of());
        if (ApiSupport.integer(body, "status") != ReportRepository.REJECTED) {
            throw badRequest("Zgłoszenie można tylko odrzucić (status 1); status 2 ustawia usunięcie treści");
        }
        ReportRepository.Report report = reports.findById(id)
            .orElseThrow(() -> notFound("Nie znaleziono zgłoszenia"));
        if (report.status() != ReportRepository.NEW || !reports.close(id, ReportRepository.REJECTED)) {
            throw conflict("Zgłoszenie zostało już rozpatrzone");
        }
        ApiSupport.json(response, 200, reports.findById(id).orElseThrow());
    }
}
