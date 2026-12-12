package pk.wieik.ti.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/** GET /api/ja — zalogowany użytkownik albo 401. */
@WebServlet("/api/ja")
public class SessionApiServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!Auth.isLoggedIn(request)) {
            ApiSupport.error(response, 401, "Nie jesteś zalogowany");
            return;
        }
        ApiSupport.json(response, 200,
            new Me(Auth.userId(request), Auth.login(request), Auth.level(request)));
    }

    public record Me(int id, String login, int uprawnienia) {}
}
