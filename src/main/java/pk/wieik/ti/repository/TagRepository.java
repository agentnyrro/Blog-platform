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

public class TagRepository {
    public record Tag(int id, String nazwa, int liczbaBlogow) {}

    private static final String SELECT_TAGS = """
        SELECT t.id, t.nazwa,
               (SELECT COUNT(*) FROM blogi_tagi bt JOIN blogi b ON b.id = bt.blog_id
                 WHERE bt.tag_id = t.id AND b.status = 1) AS liczba_blogow
        FROM tagi t
        """;

    private static Tag map(ResultSet rs) throws SQLException {
        return new Tag(rs.getInt("id"), rs.getString("nazwa"), rs.getInt("liczba_blogow"));
    }

    public List<Tag> findAll() throws SQLException {
        List<Tag> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_TAGS + " ORDER BY t.nazwa");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) result.add(map(rs));
        }
        return result;
    }

    public Optional<Tag> findById(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_TAGS + " WHERE t.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Nazwa tagu jest porównywana bez rozróżniania wielkości liter (COLLATE NOCASE w tabeli). */
    public Optional<Tag> findByName(String name) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(SELECT_TAGS + " WHERE t.nazwa = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    /** Zajęta nazwa kończy się SQLException z kodem 19 (UNIQUE). */
    public int create(String name) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            try (PreparedStatement ps = connection.prepareStatement("INSERT INTO tagi (nazwa) VALUES (?)")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                if (!rs.next()) throw new SQLException("Brak identyfikatora nowego tagu");
                return rs.getInt(1);
            }
        }
    }

    public boolean rename(int id, String name) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement("UPDATE tagi SET nazwa = ? WHERE id = ?")) {
            ps.setString(1, name);
            ps.setInt(2, id);
            return ps.executeUpdate() > 0;
        }
    }

    /** Usunięcie tagu usuwa też jego przypisania do blogów i obserwacje (ON DELETE CASCADE). */
    public boolean delete(int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement("DELETE FROM tagi WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }
}
