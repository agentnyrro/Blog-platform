const { db } = require('./database');
const { hashPassword } = require('./passwords');

function findUser(login) {
  return db.prepare(`
    SELECT id, login, haslo, uprawnienia,
           CASE WHEN blokada_do > datetime('now') THEN blokada_do END AS blokadaDo,
           CASE WHEN blokada_do > datetime('now') THEN powod_blokady END AS powodBlokady
    FROM uzytkownicy WHERE login = ?
  `).get(login);
}

async function createInitialAdmin() {
  const login = process.env.LAB_ADMIN_LOGIN?.trim();
  const password = process.env.LAB_ADMIN_PASSWORD;
  if (!login && !password) return;
  if (!login || !password) {
    throw new Error('Podaj jednocześnie LAB_ADMIN_LOGIN i LAB_ADMIN_PASSWORD');
  }
  const { n } = db.prepare('SELECT COUNT(*) AS n FROM uzytkownicy').get();
  if (n > 0) return; // Wspólna baza ma już konta; nic nie nadpisujemy.
  const hash = await hashPassword(password);
  db.prepare(`
    INSERT INTO uzytkownicy (login, haslo, uprawnienia)
    VALUES (?, ?, 2)
  `).run(login, hash);
  console.log('Utworzono pierwszego administratora:', login);
}

module.exports = { findUser, createInitialAdmin };
