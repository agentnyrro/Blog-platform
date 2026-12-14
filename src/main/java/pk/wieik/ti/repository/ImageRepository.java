package pk.wieik.ti.repository;

import pk.wieik.ti.db.Database;
import pk.wieik.ti.image.ImageProcessor.Processed;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** Okładki wpisów (tabela okladki) i awatary użytkowników (tabela awatary). */
public class ImageRepository {
    /** Obrazek gotowy do wysłania; wersja = czas ostatniej zmiany w ms. */
    public record StoredImage(String typ, byte[] dane, long wersja) {}

    // Nazwy tabel i kolumn są stałymi w kodzie, nigdy nie pochodzą z żądania.
    private enum Kind {
        COVER("okladki", "blog_id"),
        AVATAR("awatary", "uzytkownik_id");

        final String table;
        final String key;

        Kind(String table, String key) {
            this.table = table;
            this.key = key;
        }
    }

    /** Czas w milisekundach liczony przez SQLite; każda zmiana obrazka daje nowy adres. */
    private static final String NOW_MS = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)";

    public Optional<StoredImage> cover(int blogId) throws SQLException {
        return find(Kind.COVER, blogId);
    }

    public Optional<StoredImage> avatar(int userId) throws SQLException {
        return find(Kind.AVATAR, userId);
    }

    public void saveCover(int blogId, Processed image) throws SQLException {
        save(Kind.COVER, blogId, image);
    }

    public void saveAvatar(int userId, Processed image) throws SQLException {
        save(Kind.AVATAR, userId, image);
    }

    public boolean deleteCover(int blogId) throws SQLException {
        return delete(Kind.COVER, blogId);
    }

    public boolean deleteAvatar(int userId) throws SQLException {
        return delete(Kind.AVATAR, userId);
    }

    /** Wersja awatara albo null, gdy użytkownik go nie ma (do pola wersjaAwatara w /api/ja). */
    public Long avatarVersion(int userId) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT wersja FROM awatary WHERE uzytkownik_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private static Optional<StoredImage> find(Kind kind, int id) throws SQLException {
        String sql = "SELECT typ, dane, wersja FROM " + kind.table + " WHERE " + kind.key + " = ?";
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new StoredImage(rs.getString("typ"), rs.getBytes("dane"), rs.getLong("wersja")));
            }
        }
    }

    /** Wstawia albo zastępuje obrazek (jeden na wpis / użytkownika). */
    private static void save(Kind kind, int id, Processed image) throws SQLException {
        String sql = "INSERT INTO " + kind.table + " (" + kind.key + ", typ, dane, szerokosc, wysokosc, wersja)"
                + " VALUES (?, ?, ?, ?, ?, " + NOW_MS + ")"
                + " ON CONFLICT(" + kind.key + ") DO UPDATE SET typ = excluded.typ, dane = excluded.dane,"
                + " szerokosc = excluded.szerokosc, wysokosc = excluded.wysokosc, wersja = excluded.wersja";
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.setString(2, image.typ());
            ps.setBytes(3, image.dane());
            ps.setInt(4, image.szerokosc());
            ps.setInt(5, image.wysokosc());
            ps.executeUpdate();
        }
    }

    private static boolean delete(Kind kind, int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement ps = connection.prepareStatement(
                     "DELETE FROM " + kind.table + " WHERE " + kind.key + " = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }
}