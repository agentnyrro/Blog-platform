package pk.wieik.ti.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import pk.wieik.ti.repository.UserRepository.Account;

import java.io.IOException;

public final class Auth {
    /** Sesja wygasa po 20 minutach bezczynności. */
    public static final int SESSION_SECONDS = 20 * 60;

    private Auth() {}

    public static boolean isLoggedIn(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute("userId") != null;
    }

    public static int userId(HttpServletRequest request) {
        return isLoggedIn(request) ? (Integer) request.getSession(false).getAttribute("userId") : 0;
    }

    /** Poziom zapisany przy logowaniu. Do decyzji o zapisie API czyta aktualny poziom z bazy. */
    public static int level(HttpServletRequest request) {
        return isLoggedIn(request) ? (Integer) request.getSession(false).getAttribute("uprawnienia") : -1;
    }

    public static String login(HttpServletRequest request) {
        return isLoggedIn(request) ? (String) request.getSession(false).getAttribute("login") : "";
    }

    /** Nowa sesja po zalogowaniu; usunięcie poprzedniej zapobiega utrwaleniu jej identyfikatora. */
    public static void startSession(HttpServletRequest request, Account account) {
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        HttpSession session = request.getSession(true);
        session.setAttribute("userId", account.id());
        session.setAttribute("login", account.login());
        session.setAttribute("uprawnienia", account.uprawnienia());
        session.setMaxInactiveInterval(SESSION_SECONDS);
    }

    public static void endSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
    }

    /** Komunikat dla zablokowanego konta, wspólny dla formularza HTML i API. */
    public static String banMessage(Account account) {
        String until = account.blokadaDo();
        return "Konto jest zablokowane do " + (until.length() > 10 ? until.substring(0, 10) : until)
            + ". Powód: " + account.powodBlokady();
    }

    /**
     * Strony HTML: true, jeśli użytkownik jest zalogowany i ma co najmniej minLevel;
     * w przeciwnym razie przekierowanie do logowania albo 403.
     */
    public static boolean require(HttpServletRequest request, HttpServletResponse response,
                                  int minLevel) throws IOException {
        if (!isLoggedIn(request)) {
            response.sendRedirect(request.getContextPath() + "/logowanie");
            return false;
        }
        if (level(request) < minLevel) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }
}
