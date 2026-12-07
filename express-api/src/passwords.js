// Format zgodny z Java PasswordUtil.java (PBKDF2-HMAC-SHA256).
const { randomBytes, pbkdf2, timingSafeEqual } = require('node:crypto');
const { promisify } = require('node:util');
const derive = promisify(pbkdf2);
const ITERATIONS = 600_000;

async function hashPassword(password) {
  if (typeof password !== 'string' || !password.trim()) {
    throw new Error('Hasło nie może być puste');
  }
  const salt = randomBytes(16);
  const hash = await derive(password, salt, ITERATIONS, 32, 'sha256');
  return `pbkdf2_sha256$${ITERATIONS}$${salt.toString('base64')}`
       + `$${hash.toString('base64')}`;
}

function decodeBase64(value) {
  if (typeof value !== 'string') return null;
  const bytes = Buffer.from(value, 'base64');
  return bytes.toString('base64') === value ? bytes : null;
}

async function verifyPassword(password, stored) {
  if (typeof password !== 'string' || typeof stored !== 'string') {
    return false;
  }
  try {
    const parts = stored.split('$');
    if (parts.length !== 4 || parts[0] !== 'pbkdf2_sha256') return false;
    if (!/^[1-9][0-9]*$/.test(parts[1])) return false;
    const count = Number(parts[1]);
    if (!Number.isInteger(count) || count > 2_000_000) return false;
    const salt = decodeBase64(parts[2]);
    const expected = decodeBase64(parts[3]);
    if (!salt || !expected || salt.length !== 16 || expected.length !== 32) {
      return false;
    }
    const actual = await derive(password, salt, count, 32, 'sha256');
    return timingSafeEqual(expected, actual);
  } catch {
    return false;
  }
}

module.exports = { hashPassword, verifyPassword };
