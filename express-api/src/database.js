// Ten moduł jest odpowiednikiem Java Database.java.
const fs = require('node:fs');
const path = require('node:path');
const { DatabaseSync } = require('node:sqlite');

const explicit = process.env.BLOG_DB?.trim();
const DB_FILE = explicit
  ? path.resolve(explicit)
  : path.join(__dirname, '..', '..', 'data', 'platforma-blogowa.db');

// Błędna ścieżka do współdzielonej bazy nie może utworzyć pustej kopii.
if (explicit && !fs.existsSync(DB_FILE)) {
  throw new Error(`Nie istnieje wskazana wspólna baza: ${DB_FILE}`);
}
fs.mkdirSync(path.dirname(DB_FILE), { recursive: true });

const db = new DatabaseSync(DB_FILE, { timeout: 5000 });
db.exec('PRAGMA foreign_keys = ON');
db.exec('PRAGMA busy_timeout = 5000');

function initializeDatabase() {
  // Schemat jest IDENTYCZNY jak poprzednio: brak migracji, brak DROP TABLE.
  db.exec(`
    CREATE TABLE IF NOT EXISTS uzytkownicy (
      id INTEGER PRIMARY KEY,
      login TEXT NOT NULL UNIQUE COLLATE NOCASE,
      haslo TEXT NOT NULL,
      uprawnienia INTEGER NOT NULL DEFAULT 0
        CHECK (uprawnienia IN (0, 1, 2))
    );
    CREATE TABLE IF NOT EXISTS blogi (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      autor_id INTEGER NOT NULL,
      tytul TEXT NOT NULL,
      tresc TEXT NOT NULL,
      data_utworzenia TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
      data_aktualizacji TEXT,
      status INTEGER NOT NULL DEFAULT 0
        CHECK (status IN (0, 1, 2)),
      FOREIGN KEY (autor_id) REFERENCES uzytkownicy(id)
        ON DELETE CASCADE
    );
    CREATE TABLE IF NOT EXISTS komentarze (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      blog_id INTEGER NOT NULL,
      autor_id INTEGER NOT NULL,
      komentarz_nadrzedny_id INTEGER,
      tresc TEXT NOT NULL,
      data_utworzenia TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
      status INTEGER NOT NULL DEFAULT 1
        CHECK (status IN (0, 1)),
      FOREIGN KEY (blog_id) REFERENCES blogi(id)
        ON DELETE CASCADE,
      FOREIGN KEY (autor_id) REFERENCES uzytkownicy(id)
        ON DELETE CASCADE,
      FOREIGN KEY (komentarz_nadrzedny_id) REFERENCES komentarze(id)
        ON DELETE CASCADE
    );
    CREATE TABLE IF NOT EXISTS tagi (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      nazwa TEXT NOT NULL UNIQUE COLLATE NOCASE
    );
    CREATE TABLE IF NOT EXISTS blogi_tagi (
      blog_id INTEGER NOT NULL,
      tag_id INTEGER NOT NULL,
      PRIMARY KEY (blog_id, tag_id),
      FOREIGN KEY (blog_id) REFERENCES blogi(id)
        ON DELETE CASCADE,
      FOREIGN KEY (tag_id) REFERENCES tagi(id)
        ON DELETE CASCADE
    );
    CREATE TABLE IF NOT EXISTS zgloszenia (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      zglaszajacy_id INTEGER NOT NULL,
      blog_id INTEGER,
      komentarz_id INTEGER,
      powod TEXT NOT NULL,
      opis TEXT,
      data_utworzenia TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
      status INTEGER NOT NULL DEFAULT 0
        CHECK (status IN (0, 1, 2)),
      CHECK (
        (blog_id IS NOT NULL AND komentarz_id IS NULL)
        OR
        (blog_id IS NULL AND komentarz_id IS NOT NULL)
      ),
      FOREIGN KEY (zglaszajacy_id) REFERENCES uzytkownicy(id)
        ON DELETE CASCADE,
      FOREIGN KEY (blog_id) REFERENCES blogi(id)
        ON DELETE CASCADE,
      FOREIGN KEY (komentarz_id) REFERENCES komentarze(id)
        ON DELETE CASCADE
    );
    CREATE INDEX IF NOT EXISTS idx_blogi_autor ON blogi(autor_id);
    CREATE INDEX IF NOT EXISTS idx_blogi_status ON blogi(status);
    CREATE INDEX IF NOT EXISTS idx_komentarze_blog ON komentarze(blog_id);
    CREATE INDEX IF NOT EXISTS idx_komentarze_autor ON komentarze(autor_id);
    CREATE INDEX IF NOT EXISTS idx_komentarze_nadrzedny ON komentarze(komentarz_nadrzedny_id);
    CREATE INDEX IF NOT EXISTS idx_zgloszenia_status ON zgloszenia(status);
    CREATE INDEX IF NOT EXISTS idx_zgloszenia_blog ON zgloszenia(blog_id);
    CREATE INDEX IF NOT EXISTS idx_zgloszenia_komentarz ON zgloszenia(komentarz_id);
    CREATE INDEX IF NOT EXISTS idx_zgloszenia_zglaszajacy ON zgloszenia(zglaszajacy_id);
  `);
}

module.exports = { db, DB_FILE, initializeDatabase };
