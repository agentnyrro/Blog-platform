package pk.wieik.ti.repository;

import pk.wieik.ti.auth.PasswordUtil;
import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

/** SQL i obsługa kont użytkowników są odseparowane od Servletu. */
public class UserRepository {
    /** Poziomy uprawnień zapisane w kolumnie uzytkownicy.uprawnienia. */
    public static final int READER = 0;
    public static final int AUTHOR = 1;
    public static final int ADMIN = 2;

    /** Nowe konto może od razu pisać blogi i komentarze (frontend pozwala na to każdemu zalogowanemu). */
    public static final int NEW_ACCOUNT_LEVEL = AUTHOR;

    /**
     * Konto BEZ hasła. Pola blokadaDo i powodBlokady są wypełnione tylko wtedy,
     * gdy blokada jeszcze trwa (blokada_do jest późniejsza niż bieżący czas UTC).
     */
    public record Account(int id, String login, String nazwaWyswietlana, int uprawnienia,
                          String blokadaDo, String powodBlokady) {
        public boolean zablokowany() {
            return blokadaDo != null;
        }

        public boolean admin() {
            return uprawnienia >= ADMIN;
        }
    }

    private static final String SELECT_ACCOUNT = """
        SELECT id, login, haslo, COALESCE(nazwa_wyswietlana, login) AS nazwa_wyswietlana, uprawnienia,
               CASE WHEN blokada_do > datetime('now') THEN blokada_do END AS blokada_do,
               CASE WHEN blokada_do > datetime('now') THEN powod_blokady END AS powod_blokady
        FROM uzytkownicy
        """;

    private static Account map(ResultSet rs) throws SQLException {
        return new Account(
            rs.getInt("id"), rs.getString("login"), rs.getString("nazwa_wyswietlana"),
            rs.getInt("uprawnienia"), rs.getString("blokada_do"), rs.getString("powod_blokady")
        );
    }

    public int countUsers() throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement("SELECT COUNT(*) FROM uzytkownicy");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public int createUser(String login, String password, int uprawnienia) throws SQLException {
        return createUser(login, password, uprawnienia, null);
    }

    /** Zwraca identyfikator nowego konta. Zajęty login kończy się SQLException z "UNIQUE". */
    public int createUser(String login, String password, int uprawnienia, String nazwaWyswietlana)
            throws SQLException {
        if (login == null || !login.trim().matches("[A-Za-z0-9_.-]{3,30}")) {
            throw new IllegalArgumentException(
                "Login: 3–30 znaków, tylko litery bez polskich znaków, cyfry oraz _ . -");
        }
        if (password == null || password.length() < 12) {
            throw new IllegalArgumentException("Hasło musi mieć co najmniej 12 znaków");
        }
        if (password.length() > 200) {
            throw new IllegalArgumentException("Hasło może mieć najwyżej 200 znaków");
        }
        if (uprawnienia < READER || uprawnienia > ADMIN) {
            throw new IllegalArgumentException("Nieznany poziom uprawnień");
        }
        String name = nazwaWyswietlana == null || nazwaWyswietlana.isBlank() ? null : nazwaWyswietlana.trim();
        if (name != null && name.length() > 100) {
            throw new IllegalArgumentException("Nazwa wyświetlana może mieć najwyżej 100 znaków");
        }

        String sql = "INSERT INTO uzytkownicy (login, haslo, uprawnienia, nazwa_wyswietlana) VALUES (?, ?, ?, ?)";
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, login.trim());
                ps.setString(2, PasswordUtil.hashPassword(password));
                ps.setInt(3, uprawnienia);
                ps.setString(4, name);
                ps.executeUpdate();
            }
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /**
     * Zwraca konto tylko przy poprawnym loginie i haśle. O tym, czy zablokowane konto
     * może się zalogować, decyduje wywołujący (blokada jest w {@link Account#zablokowany()}).
     */
    public Optional<Account> authenticate(String login, String password) throws SQLException {
        if (login == null || login.isBlank() || login.length() > 64 || password == null) {
            return Optional.empty();
        }
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_ACCOUNT + " WHERE login = ?")) {
            ps.setString(1, login.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                if (!PasswordUtil.verifyPassword(password, rs.getString("haslo"))) {
                    return Optional.empty();
                }
                return Optional.of(map(rs));
            }
        }
    }

    /** Aktualny stan konta z bazy: uprawnienia i blokada mogły się zmienić po zalogowaniu. */
    public Optional<Account> findAccount(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_ACCOUNT + " WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Blokada trwa do podanej chwili UTC (format "RRRR-MM-DD GG:MM:SS"). */
    public boolean ban(int id, String until, String reason) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "UPDATE uzytkownicy SET blokada_do = ?, powod_blokady = ? WHERE id = ?")) {
            ps.setString(1, until);
            ps.setString(2, reason);
            ps.setInt(3, id);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean unban(int id) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return unban(connection, id);
        }
    }

    /** Wersja do użycia wewnątrz transakcji (np. przy przyjęciu wniosku). */
    static boolean unban(Connection connection, int id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                 "UPDATE uzytkownicy SET blokada_do = NULL, powod_blokady = NULL WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }
}
