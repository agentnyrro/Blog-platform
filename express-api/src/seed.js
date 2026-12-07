// Uruchamiaj WYŁĄCZNIE, gdy chcesz dodać rekordy przykładowe.
const fs = require('node:fs');
const path = require('node:path');
const { db, DB_FILE, initializeDatabase } = require('./database');

initializeDatabase();
db.exec(fs.readFileSync(path.join(__dirname, '..', '..', 'sql', 'dane-testowe.sql'), 'utf8'));
console.log('Dane przykładowe gotowe:', DB_FILE);
