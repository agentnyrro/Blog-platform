package pk.wieik.ti.web;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.AppealRepository;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;
import pk.wieik.ti.web.ApiSupport.ApiException;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static pk.wieik.ti.web.ApiSupport.badRequest;
import static pk.wieik.ti.web.ApiSupport.conflict;
import static pk.wieik.ti.web.ApiSupport.notFound;

/**
 * POST /api/wnioski {"login","haslo","tresc"} — wniosek o zdjęcie blokady. Zablokowany użytkownik
 * nie może się zalogować, więc potwierdza konto loginem i hasłem.
 * GET /api/wnioski[?status=0|1|2], GET /api/wnioski/{id} — lista dla administratora.
 * PUT /api/wnioski/{id} {"status":1|2} — przyjęcie (zdejmuje blokadę) albo odrzucenie.
 */
@WebServlet("/api/wnioski/*")
public class AppealsApiServlet extends ApiServlet {
    public static final int MIN_TEXT = 20;
    private final AppealRepository appeals = new AppealRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.isEmpty()) {
            ApiSupport.json(response, 200, appeals.findAll(ReportsApiServlet.statusFilter(request)));
            return;
        }
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        ApiSupport.json(response, 200, appeals.findById(id).orElseThrow(() -> notFound("Nie znaleziono wniosku")));
    }

    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        if (!path.isEmpty()) throw noSuchPath();
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("login", "haslo", "tresc"), Set.of());
        String login = ApiSupport.text(body, "login", 1, 64);
        String password = body.get("haslo").isJsonPrimitive() ? body.get("haslo").getAsString() : null;
        String text = ApiSupport.text(body, "tresc", MIN_TEXT, 2000);

        Account account = users.authenticate(login, password)
            .orElseThrow(() -> new ApiException(401, "Nieprawidłowy login lub hasło"));
        if (!account.zablokowany()) throw badRequest("To konto nie jest zablokowane");
        if (appeals.hasPending(account.id())) throw conflict("Wniosek tego konta czeka już na rozpatrzenie");
        int id = appeals.create(account.id(), text);
        response.setHeader("Location", request.getContextPath() + "/api/wnioski/" + id);
        ApiSupport.json(response, 201, Map.of("id", id, "status", AppealRepository.NEW));
    }

    @Override
    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        ApiSupport.requireUser(request, UserRepository.ADMIN);
        if (path.size() != 1) throw noSuchPath();
        int id = ApiSupport.id(path.get(0));
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("status"), Set.of());
        int status = ApiSupport.integer(body, "status");
        if (status != AppealRepository.ACCEPTED && status != AppealRepository.REJECTED) {
            throw badRequest("Pole 'status': 1 (przyjęty) albo 2 (odrzucony)");
        }
        switch (appeals.resolve(id, status)) {
            case NOT_FOUND -> throw notFound("Nie znaleziono wniosku");
            case ALREADY_RESOLVED -> throw conflict("Wniosek został już rozpatrzony");
            case OK -> ApiSupport.json(response, 200, appeals.findById(id).orElseThrow());
        }
    }
}
