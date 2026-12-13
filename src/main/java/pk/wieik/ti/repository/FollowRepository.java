package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Obserwowani autorzy (tabela obserwowani) i obserwowane tagi (tabela obserwowane_tagi). */
public class FollowRepository {

    public List<Integer> followedUsers(int userId) throws SQLException {
        List<Integer> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                 "SELECT obserwowany_id FROM obserwowani WHERE obserwujacy_id = ? ORDER BY obserwowany_id")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(rs.getInt(1));
            }
        }
        return result;
    }

    public List<String> followedTags(int userId) throws SQLException {
        List<String> result = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement("""
                 SELECT t.nazwa FROM obserwowane_tagi ot JOIN tagi t ON t.id = ot.tag_id
                 WHERE ot.uzytkownik_id = ? ORDER BY t.nazwa
                 """)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(rs.getString(1));
            }
        }
        return result;
    }

    /** Ponowne obserwowanie tej samej osoby nic nie zmienia (operacja idempotentna). */
    public void follow(int userId, int targetId) throws SQLException {
        update("INSERT OR IGNORE INTO obserwowani (obserwujacy_id, obserwowany_id) VALUES (?, ?)",
            userId, targetId);
    }

    public void unfollow(int userId, int targetId) throws SQLException {
        update("DELETE FROM obserwowani WHERE obserwujacy_id = ? AND obserwowany_id = ?", userId, targetId);
    }

    public void followTag(int userId, int tagId) throws SQLException {
        update("INSERT OR IGNORE INTO obserwowane_tagi (uzytkownik_id, tag_id) VALUES (?, ?)", userId, tagId);
    }

    public void unfollowTag(int userId, int tagId) throws SQLException {
        update("DELETE FROM obserwowane_tagi WHERE uzytkownik_id = ? AND tag_id = ?", userId, tagId);
    }

    private static void update(String sql, int a, int b) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, a);
            ps.setInt(2, b);
            ps.executeUpdate();
        }
    }
}
