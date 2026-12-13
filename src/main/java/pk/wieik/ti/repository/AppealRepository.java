package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Wnioski o zdjęcie blokady. Status: 0 = nowy, 1 = przyjęty (blokada zdjęta), 2 = odrzucony. */
public class AppealRepository {
    public static final int NEW = 0;
    public static final int ACCEPTED = 1;
    public static final int REJECTED = 2;

    public enum Result { OK, NOT_FOUND, ALREADY_RESOLVED }

    /** Wniosek razem z blokadą i historią konta, potrzebnymi do jego oceny. */
    public record Appeal(int id, int uzytkownikId, String login, String uzytkownik,
                         String tresc, String dataUtworzenia, int status,
                         String blokadaDo, String powodBlokady, String dataRejestracji,
                         int liczbaBlogow, int liczbaKomentarzy,
                         int liczbaZgloszenTresci, int liczbaWnioskow) {}

    private static final String SELECT_APPEALS = """
        SELECT w.id, w.uzytkownik_id, u.login, COALESCE(u.nazwa_wyswietlana, u.login) AS uzytkownik,
               w.tresc, w.data_utworzenia, w.status,
               CASE WHEN u.blokada_do > datetime('now') THEN u.blokada_do END AS blokada_do,
               CASE WHEN u.blokada_do > datetime('now') THEN u.powod_blokady END AS powod_blokady,
               u.data_rejestracji,
               (SELECT COUNT(*) FROM blogi b WHERE b.autor_id = u.id) AS liczba_blogow,
               (SELECT COUNT(*) FROM komentarze k WHERE k.autor_id = u.id) AS liczba_komentarzy,
               (SELECT COUNT(*) FROM zgloszenia z
                  LEFT JOIN komentarze k ON k.id = z.komentarz_id
                  LEFT JOIN blogi b ON b.id = z.blog_id
                 WHERE COALESCE(k.autor_id, b.autor_id) = u.id) AS liczba_zgloszen_tresci,
               (SELECT COUNT(*) FROM wnioski x WHERE x.uzytkownik_id = u.id) AS liczba_wnioskow
        FROM wnioski w
        JOIN uzytkownicy u ON u.id = w.uzytkownik_id
        """;

    private static Appeal map(ResultSet rs) throws SQLException {
        return new Appeal(
            rs.getInt("id"), rs.getInt("uzytkownik_id"), rs.getString("login"), rs.getString("uzytkownik"),
            rs.getString("tresc"), rs.getString("data_utworzenia"), rs.getInt("status"),
            rs.getString("blokada_do"), rs.getString("powod_blokady"), rs.getString("data_rejestracji"),
            rs.getInt("liczba_blogow"), rs.getInt("liczba_komentarzy"),
            rs.getInt("liczba_zgloszen_tresci"), rs.getInt("liczba_wnioskow")
        );
    }

    /** Najpierw nowe, w każdej grupie od najnowszych. */
    public List<Appeal> findAll(Integer status) throws SQLException {
        String sql = SELECT_APPEALS + (status == null ? "" : " WHERE w.status = ?")
            + " ORDER BY w.status <> 0, w.data_utworzenia DESC, w.id DESC";
        List<Appeal> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            if (status != null) ps.setInt(1, status);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(map(rs));
            }
        }
        return result;
    }

    public Optional<Appeal> findById(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_APPEALS + " WHERE w.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public boolean hasPending(int userId) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT 1 FROM wnioski WHERE uzytkownik_id = ? AND status = 0")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public int create(int userId, String tresc) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO wnioski (uzytkownik_id, tresc) VALUES (?, ?)")) {
                ps.setInt(1, userId);
                ps.setString(2, tresc);
                ps.executeUpdate();
            }
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (!rs.next()) throw new SQLException("Brak identyfikatora nowego wniosku");
                return rs.getInt(1);
            }
        }
    }

    /** Rozpatruje nowy wniosek; przyjęcie w tej samej transakcji zdejmuje blokadę konta. */
    public Result resolve(int id, int status) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int userId;
                try (PreparedStatement ps = connection.prepareStatement(
                        "SELECT uzytkownik_id, status FROM wnioski WHERE id = ?")) {
                    ps.setInt(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            connection.rollback();
                            return Result.NOT_FOUND;
                        }
                        if (rs.getInt("status") != NEW) {
                            connection.rollback();
                            return Result.ALREADY_RESOLVED;
                        }
                        userId = rs.getInt("uzytkownik_id");
                    }
                }
                try (PreparedStatement ps = connection.prepareStatement(
                        "UPDATE wnioski SET status = ? WHERE id = ?")) {
                    ps.setInt(1, status);
                    ps.setInt(2, id);
                    ps.executeUpdate();
                }
                if (status == ACCEPTED) UserRepository.unban(connection, userId);
                connection.commit();
                return Result.OK;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }
}
