import dotenv from 'dotenv';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import express from 'express';
import cors from 'cors';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import bcrypt from 'bcryptjs';
import jwt from 'jsonwebtoken';
import nodemailer from 'nodemailer';
import { createClient } from '@libsql/client';
import { createHash, randomBytes, randomUUID } from 'node:crypto';

const backendDir = dirname(fileURLToPath(import.meta.url));
dotenv.config({ path: resolve(backendDir, '.env') });
dotenv.config({ path: resolve(backendDir, '../.env') });

const {
  TURSO_DATABASE_URL,
  TURSO_AUTH_TOKEN,
  JWT_SECRET,
  PORT = 8080,
  SMTP_HOST,
  SMTP_PORT = '587',
  SMTP_USER,
  SMTP_PASS,
  SMTP_FROM,
  FRONTEND_URL,
  CORS_ORIGINS = 'http://localhost:5173,http://localhost:4173,capacitor://localhost,http://localhost,null,https://inventorymanagement-seven-smoky.vercel.app'
} = process.env;

if (!process.env.VERCEL && (!TURSO_DATABASE_URL || !TURSO_AUTH_TOKEN)) {
  console.error('Missing TURSO_DATABASE_URL or TURSO_AUTH_TOKEN. Copy backend/.env.example to backend/.env and fill them in.');
  process.exit(1);
}
if (!process.env.VERCEL && (!JWT_SECRET || JWT_SECRET.length < 32)) {
  console.error('JWT_SECRET is required and must contain at least 32 characters.');
  process.exit(1);
}

const db = TURSO_DATABASE_URL && TURSO_AUTH_TOKEN
  ? createClient({ url: TURSO_DATABASE_URL, authToken: TURSO_AUTH_TOKEN })
  : null;

let databaseInitialization;
export async function initializeDatabase() {
  if (!db) throw new Error('Missing TURSO_DATABASE_URL or TURSO_AUTH_TOKEN.');
  if (!JWT_SECRET || JWT_SECRET.length < 32) {
    throw new Error('JWT_SECRET is required and must contain at least 32 characters.');
  }
  if (!databaseInitialization) {
    databaseInitialization = db.batch([
    `CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      email TEXT NOT NULL UNIQUE,
      password_hash TEXT NOT NULL,
      created_at TEXT NOT NULL
    )`,
    `CREATE TABLE IF NOT EXISTS password_reset_tokens (
      token_hash TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      expires_at TEXT NOT NULL,
      created_at TEXT NOT NULL
    )`,
    `CREATE INDEX IF NOT EXISTS idx_password_reset_user ON password_reset_tokens(user_id)`,
    `CREATE TABLE IF NOT EXISTS sync_documents (
      account_id TEXT NOT NULL,
      collection TEXT NOT NULL CHECK(collection IN ('items','movements')),
      record_id TEXT NOT NULL,
      payload TEXT NOT NULL,
      updated_at TEXT NOT NULL,
      PRIMARY KEY (account_id, collection, record_id)
    )`,
    `CREATE INDEX IF NOT EXISTS idx_sync_account ON sync_documents(account_id)`
    ], 'write');
  }
  await databaseInitialization;
}

const app = express();
app.use(helmet({ crossOriginResourcePolicy: { policy: 'cross-origin' } }));
const allowedOrigins = CORS_ORIGINS.split(',').map(x => x.trim()).filter(Boolean);
app.use(cors({
  origin(origin, callback) {
    // Native Capacitor and desktop shells may not send an Origin header.
    if (!origin || allowedOrigins.includes(origin) || (origin === 'null' && allowedOrigins.includes('null'))) {
      return callback(null, true);
    }
    return callback(new Error('Origin is not allowed by CORS.'));
  },
  credentials: false
}));
app.use(express.json({ limit: '1mb' }));
if (process.env.VERCEL) {
  app.use(async (_req, res, next) => {
    try {
      await initializeDatabase();
      next();
    } catch (error) {
      console.error(error);
      res.status(503).json({
        error: 'The API is not fully configured. Check the backend environment variables.'
      });
    }
  });
}
app.use('/api/auth', rateLimit({ windowMs: 15 * 60 * 1000, limit: 30, standardHeaders: true, legacyHeaders: false }));

function issueToken(user) {
  return jwt.sign({ sub: user.id, email: user.email }, JWT_SECRET, { expiresIn: '30d' });
}
function requireAuth(req, res, next) {
  const value = req.headers.authorization || '';
  const token = value.startsWith('Bearer ') ? value.slice(7) : '';
  try {
    if (!token) throw new Error('Missing token');
    req.user = jwt.verify(token, JWT_SECRET);
    next();
  } catch {
    res.status(401).json({ error: 'Your session is invalid or expired. Please sign in again.' });
  }
}
function safeEmail(value) {
  return typeof value === 'string' ? value.trim().toLowerCase() : '';
}
function validCredentials(email, password) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) &&
    typeof password === 'string' && password.length >= 8 && password.length <= 100;
}

function getPasswordResetConfig() {
  const port = Number(SMTP_PORT);
  if (!SMTP_HOST || !SMTP_USER || !SMTP_PASS || !SMTP_FROM || !FRONTEND_URL ||
      !Number.isInteger(port) || port < 1 || port > 65535) return null;

  let frontendUrl;
  try {
    frontendUrl = new URL(FRONTEND_URL);
  } catch {
    return null;
  }
  const isLocalHttp = frontendUrl.protocol === 'http:' &&
    ['localhost', '127.0.0.1', '::1'].includes(frontendUrl.hostname);
  if (frontendUrl.protocol !== 'https:' && !isLocalHttp) return null;
  frontendUrl.search = '';
  frontendUrl.hash = '';

  return {
    frontendUrl,
    transporter: nodemailer.createTransport({
      host: SMTP_HOST,
      port,
      secure: port === 465,
      auth: { user: SMTP_USER, pass: SMTP_PASS }
    })
  };
}

const resetRequestMessage = 'If an account matches that email, a password reset link will be sent.';
const resetRequestLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 5,
  standardHeaders: true,
  legacyHeaders: false
});
const resetSubmitLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 10,
  standardHeaders: true,
  legacyHeaders: false
});

app.get('/api/health', (_req, res) => res.json({ status: 'ok', database: 'turso' }));

app.post('/api/auth/register', async (req, res, next) => {
  try {
    const email = safeEmail(req.body?.email);
    const password = req.body?.password;
    if (!validCredentials(email, password)) {
      return res.status(400).json({ error: 'Enter a valid email and a password between 8 and 100 characters.' });
    }
    const id = randomUUID();
    const passwordHash = await bcrypt.hash(password, 12);
    try {
      await db.execute({
        sql: 'INSERT INTO users (id, email, password_hash, created_at) VALUES (?, ?, ?, ?)',
        args: [id, email, passwordHash, new Date().toISOString()]
      });
    } catch (err) {
      if (String(err?.message || '').toLowerCase().includes('unique')) {
        return res.status(409).json({ error: 'This email is already registered.' });
      }
      throw err;
    }
    res.status(201).json({ token: issueToken({ id, email }), email, accountId: id });
  } catch (err) { next(err); }
});

app.post('/api/auth/login', async (req, res, next) => {
  try {
    const email = safeEmail(req.body?.email);
    const password = req.body?.password;
    if (!email || typeof password !== 'string') return res.status(400).json({ error: 'Email and password are required.' });
    const result = await db.execute({ sql: 'SELECT id, email, password_hash FROM users WHERE email = ?', args: [email] });
    const user = result.rows[0];
    if (!user || !(await bcrypt.compare(password, user.password_hash))) {
      return res.status(401).json({ error: 'Invalid email or password.' });
    }
    res.json({ token: issueToken({ id: user.id, email: user.email }), email: user.email, accountId: user.id });
  } catch (err) { next(err); }
});

app.post('/api/auth/forgot-password', resetRequestLimiter, async (req, res, next) => {
  try {
    const config = getPasswordResetConfig();
    if (!config) {
      return res.status(503).json({ error: 'Password recovery is not configured on this server.' });
    }

    const email = safeEmail(req.body?.email);
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      return res.json({ message: resetRequestMessage });
    }

    const result = await db.execute({
      sql: 'SELECT id, email FROM users WHERE email = ?',
      args: [email]
    });
    const user = result.rows[0];
    if (!user) return res.json({ message: resetRequestMessage });

    const rawToken = randomBytes(32).toString('base64url');
    const tokenHash = createHash('sha256').update(rawToken).digest('hex');
    const createdAt = new Date();
    const expiresAt = new Date(createdAt.getTime() + 30 * 60 * 1000).toISOString();
    await db.batch([
      { sql: 'DELETE FROM password_reset_tokens WHERE user_id = ?', args: [user.id] },
      {
        sql: 'INSERT INTO password_reset_tokens (token_hash, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)',
        args: [tokenHash, user.id, expiresAt, createdAt.toISOString()]
      }
    ], 'write');

    const resetUrl = new URL(config.frontendUrl);
    resetUrl.searchParams.set('resetToken', rawToken);
    try {
      await config.transporter.sendMail({
        from: SMTP_FROM,
        to: user.email,
        subject: 'Reset your Stockroom password',
        text: `Use this link to reset your Stockroom password. It expires in 30 minutes:\n\n${resetUrl}\n\nIf you did not request this, you can ignore this email.`,
        html: `<p>Use this link to reset your Stockroom password. It expires in 30 minutes:</p><p><a href="${resetUrl}">Reset password</a></p><p>If you did not request this, you can ignore this email.</p>`
      });
    } catch (err) {
      console.error('Password reset email delivery failed:', err);
      await db.execute({
        sql: 'DELETE FROM password_reset_tokens WHERE token_hash = ?',
        args: [tokenHash]
      });
    }

    res.json({ message: resetRequestMessage });
  } catch (err) { next(err); }
});

app.post('/api/auth/reset-password', resetSubmitLimiter, async (req, res, next) => {
  try {
    const token = req.body?.token;
    const password = req.body?.password;
    if (typeof token !== 'string' || token.length > 200 ||
        typeof password !== 'string' || password.length < 8 || password.length > 100) {
      return res.status(400).json({ error: 'Use a valid reset link and a password between 8 and 100 characters.' });
    }

    const tokenHash = createHash('sha256').update(token).digest('hex');
    const passwordHash = await bcrypt.hash(password, 12);
    const tx = await db.transaction('write');
    try {
      const result = await tx.execute({
        sql: 'SELECT user_id FROM password_reset_tokens WHERE token_hash = ? AND expires_at > ?',
        args: [tokenHash, new Date().toISOString()]
      });
      const userId = result.rows[0]?.user_id;
      if (!userId) {
        await tx.rollback();
        return res.status(400).json({ error: 'This reset link is invalid or expired. Request a new one.' });
      }

      await tx.execute({
        sql: 'UPDATE users SET password_hash = ? WHERE id = ?',
        args: [passwordHash, userId]
      });
      await tx.execute({
        sql: 'DELETE FROM password_reset_tokens WHERE user_id = ?',
        args: [userId]
      });
      await tx.commit();
    } catch (err) {
      await tx.rollback();
      throw err;
    }

    res.json({ message: 'Password updated. Sign in with your new password.' });
  } catch (err) { next(err); }
});

app.post('/api/sync/push', requireAuth, async (req, res, next) => {
  try {
    const records = Array.isArray(req.body?.records) ? req.body.records : [];
    if (records.length > 500) return res.status(413).json({ error: 'A sync batch may contain at most 500 records.' });
    let saved = 0;
    for (const record of records) {
      const { id, collection, payload, updatedAt } = record || {};
      if (typeof id !== 'string' || !id || !['items', 'movements'].includes(collection) ||
          !payload || typeof payload !== 'object' || Array.isArray(payload)) continue;
      const timestamp = typeof updatedAt === 'string' && !Number.isNaN(Date.parse(updatedAt))
        ? new Date(updatedAt).toISOString() : new Date().toISOString();
      await db.execute({
        sql: `INSERT INTO sync_documents (account_id, collection, record_id, payload, updated_at)
              VALUES (?, ?, ?, ?, ?)
              ON CONFLICT(account_id, collection, record_id) DO UPDATE SET
                payload = excluded.payload,
                updated_at = excluded.updated_at
              WHERE excluded.updated_at >= sync_documents.updated_at`,
        args: [req.user.sub, collection, id, JSON.stringify(payload), timestamp]
      });
      saved++;
    }
    res.json({ saved });
  } catch (err) { next(err); }
});

app.get('/api/sync/pull', requireAuth, async (req, res, next) => {
  try {
    const result = await db.execute({
      sql: 'SELECT record_id, collection, payload FROM sync_documents WHERE account_id = ?',
      args: [req.user.sub]
    });
    const records = result.rows.map(row => ({
      id: row.record_id,
      collection: row.collection,
      payload: JSON.parse(row.payload)
    }));
    res.json({ records });
  } catch (err) { next(err); }
});

app.use((err, _req, res, _next) => {
  console.error(err);
  const message = err?.message === 'Origin is not allowed by CORS.'
    ? err.message
    : 'The server could not complete the request. Check the backend logs.';
  res.status(500).json({ error: message });
});

export { app };
export default app;

if (!process.env.VERCEL) {
  await initializeDatabase();
  app.listen(Number(PORT), '0.0.0.0', () => {
    console.log(`Stockroom API listening on http://localhost:${PORT}`);
    console.log('Cloud database: Turso (libSQL)');
  });
}
