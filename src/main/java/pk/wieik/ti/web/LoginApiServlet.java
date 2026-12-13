package pk.wieik.ti.web;

import com.google.gson.JsonObject;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.repository.FollowRepository;
import pk.wieik.ti.repository.UserRepository;
import pk.wieik.ti.repository.UserRepository.Account;
import pk.wieik.ti.web.ApiSupport.ApiException;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

/**
 * POST /api/sesja {"login","haslo"} — logowanie (200 + dane jak w /api/ja, 401, 403 przy blokadzie).
 * DELETE /api/sesja — wylogowanie (204).
 */
@WebServlet("/api/sesja")
public class LoginApiServlet extends ApiServlet {
    private final UserRepository users = new UserRepository();
    private final FollowRepository follows = new FollowRepository();

    @Override
    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        JsonObject body = ApiSupport.readJson(request);
        ApiSupport.fields(body, Set.of("login", "haslo"), Set.of());
        String login = ApiSupport.text(body, "login", 1, 64);
        String password = body.get("haslo").isJsonPrimitive() ? body.get("haslo").getAsString() : null;

        Account account = users.authenticate(login, password)
            .orElseThrow(() -> new ApiException(401, "Nieprawidłowy login lub hasło"));
        if (account.zablokowany()) {
            Auth.endSession(request);
            throw ApiSupport.banned(account);
        }
        Auth.startSession(request, account);
        ApiSupport.json(response, 200, SessionApiServlet.me(account, follows));
    }

    @Override
    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path) {
        Auth.endSession(request);
        ApiSupport.noContent(response);
    }
}
