package pk.wieik.ti.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pk.wieik.ti.web.ApiSupport.ApiException;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

/**
 * Wspólna baza servletów REST API. Podklasy nadpisują get/post/put/delete i rzucają
 * ApiException (albo IllegalArgumentException = 400); tutaj błędy zamieniane są na JSON.
 */
public abstract class ApiServlet extends HttpServlet {

    protected void get(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        throw notAllowed();
    }

    protected void post(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        throw notAllowed();
    }

    protected void put(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        throw notAllowed();
    }

    protected void delete(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException {
        throw notAllowed();
    }

    protected static ApiException notAllowed() {
        return new ApiException(405, "Ta metoda nie jest obsługiwana pod tym adresem");
    }

    protected static ApiException noSuchPath() {
        return ApiSupport.notFound("Nie ma takiego adresu");
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpServletRequest request, HttpServletResponse response, List<String> path)
            throws IOException, SQLException;
    }

    private void run(HttpServletRequest request, HttpServletResponse response, Handler handler)
            throws IOException {
        try {
            handler.handle(request, response, ApiSupport.path(request));
        } catch (ApiException ex) {
            ApiSupport.json(response, ex.status, ex.body);
        } catch (IllegalArgumentException ex) {
            ApiSupport.error(response, 400, ex.getMessage());
        } catch (IllegalStateException ex) {
            getServletContext().log("Błąd w " + request.getMethod() + " " + request.getRequestURI(), ex);
            ApiSupport.error(response, 500, "Wewnętrzny błąd serwera");
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 19) { // SQLite: naruszenie ograniczeń (UNIQUE, CHECK, klucz obcy)
                ApiSupport.error(response, 400, "Dane naruszają ograniczenia bazy danych");
            } else {
                getServletContext().log("Błąd bazy w " + request.getMethod() + " " + request.getRequestURI(), ex);
                ApiSupport.error(response, 500, "Błąd bazy danych");
            }
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        run(request, response, this::get);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        run(request, response, this::post);
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException {
        run(request, response, this::put);
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        run(request, response, this::delete);
    }
}
