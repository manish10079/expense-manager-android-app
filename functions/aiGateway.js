/**
 * aiGateway.js — hybrid AI gatekeeper.
 *
 * The backend is only the gatekeeper. In "direct" mode the user's device calls the free
 * provider itself (each user IP gets its own daily quota). The backend verifies auth and
 * App Check, blocks banned accounts, enforces the atomic daily quota on
 * `ai_usage/{uid}/days/{dayUtc}`, and supplies mode, endpoint, model and the parser
 * system instruction. In "proxy" mode the device calls `POST /api/ai/proxy-chat` instead
 * (stub until a paid key is added).
 *
 * REST endpoints (Firebase Hosting rewrites in firebase.json):
 *   POST /api/ai/authorize
 *   POST /api/ai/refund
 *   POST /api/ai/proxy-chat
 *
 * Voice fallback transcription is a callable (`aiTranscribe`) because audio is too large
 * for the 100 KB JSON body limit of an HTTP function. It uses GROQ_API_KEY from Secret
 * Manager and never reaches the client. It does not touch the quota: the quota counts
 * only a parse that returns a transaction array (or an empty array).
 */
const { onRequest, onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");

const { revenueCatSecretKey, getActiveSubscription } = require("./revenuecat");

const groqApiKey = defineSecret("GROQ_API_KEY");

const GROQ_TRANSCRIBE_URL = "https://api.groq.com/openai/v1/audio/transcriptions";
const TRANSCRIBE_TIMEOUT_MS = 45000;
const MAX_AUDIO_BASE64_CHARS = 10 * 1024 * 1024;

const DEFAULT_GATEWAY_CONFIG = {
  globalKillSwitch: false,
  freeMode: "direct",
  proMode: "direct",
  directEndpoint: "https://api.apisfreellm.com/v1/chat/completions",
  directModel: "free-ai",
  proxyEndpoint: "",
  freeDailyLimit: 4,
  proDailyLimit: 10,
  transcribeModel: "whisper-large-v3",
  requireAppCheck: true,
};

const DEFAULT_EXPENSE = [
  "Food", "Travel", "Shopping", "Bills", "Health", "Entertainment", "Rent",
  "Groceries", "Education", "Subscriptions", "Insurance", "Gifts", "Personal Care",
  "Fuel", "Maintenance", "Taxes", "Pets", "Childcare", "Donations", "Miscellaneous",
  "Transport", "Other",
];
const DEFAULT_INCOME = ["Salary", "Business", "Investment", "Freelance", "Other"];
const DEFAULT_PAYMENT = ["UPI", "Cash", "Bank", "Card", "Other", "Unknown"];

function db() {
  return admin.firestore();
}

function utcDayKey() {
  return new Date().toISOString().slice(0, 10);
}

function secretOrEmpty(secretParam) {
  try {
    const value = secretParam.value();
    return typeof value === "string" && value.trim() ? value.trim() : "";
  } catch {
    return "";
  }
}

function asStringList(value, fallback) {
  if (!Array.isArray(value) || value.length === 0) return fallback.slice();
  return value.map((v) => String(v).trim()).filter(Boolean);
}

function setCors(res) {
  res.set("Access-Control-Allow-Origin", "*");
  res.set("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Firebase-AppCheck");
  res.set("Access-Control-Allow-Methods", "POST, OPTIONS");
}

function sendJson(res, status, body) {
  res.status(status).set("Content-Type", "application/json").send(JSON.stringify(body));
}

async function loadGatewayConfig() {
  const snap = await db().collection("ai_config").doc("gateway").get();
  const data = snap.exists && snap.data() && typeof snap.data() === "object" ? snap.data() : {};
  return { ...DEFAULT_GATEWAY_CONFIG, ...data };
}

/**
 * Pro if RevenueCat reports a live subscription, or the profile carries a running Pro
 * Pass. Same rule as parseExpenseText.js.
 */
function isProFromUserAndSubscription(userData, subscription) {
  const now = Date.now();
  if (subscription) return true;
  if (!userData || typeof userData !== "object") return false;
  const tier = userData.accountTier;
  if (tier === "Paid_Subscription") return true;
  if (tier === "Pro_Pass" || tier === "PREMIUM") {
    const expiry = Number(userData.proExpiryTimestamp ?? 0);
    return expiry === 0 || expiry > now;
  }
  return false;
}

/** Verifies the Firebase ID token and the optional/required App Check token. */
async function verifyRequest(req) {
  const authHeader = req.get("authorization") || "";
  const match = /^Bearer\s+(.+)$/i.exec(authHeader);
  if (!match) return { error: "unauthorized" };

  let decoded;
  try {
    decoded = await admin.auth().verifyIdToken(match[1]);
  } catch {
    return { error: "unauthorized" };
  }
  if (!decoded.uid || decoded.firebase?.sign_in_provider === "anonymous") {
    return { error: "unauthorized" };
  }

  const config = await loadGatewayConfig();
  if (config.requireAppCheck !== false) {
    const appCheckToken = req.get("x-firebase-appcheck") || "";
    if (!appCheckToken) return { error: "unauthorized" };
    try {
      await admin.appCheck().verifyToken(appCheckToken);
    } catch {
      return { error: "unauthorized" };
    }
  }
  return { uid: decoded.uid, config };
}

function gatewaySecretErrors(config) {
  return Boolean(config) && config.globalKillSwitch === true;
}

/**
 * Atomic increment. Returns { allowed, count } where count is the count AFTER increment.
 * Throws HttpsError("resource-exhausted") only if the transaction itself fails, not on a
 * normal limit hit (a limit hit is returned so the caller can answer 429).
 */
async function incrementQuota(uid, limit) {
  const day = utcDayKey();
  const ref = db().collection("ai_usage").doc(uid).collection("days").doc(day);
  const result = await db().runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const count = snap.exists ? Number(snap.data().count) || 0 : 0;
    if (count >= limit) return { allowed: false, count, day };
    const next = count + 1;
    tx.set(
      ref,
      {
        count: next,
        limit,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return { allowed: true, count: next, day };
  });
  return result;
}

async function refundQuota(uid) {
  const day = utcDayKey();
  const ref = db().collection("ai_usage").doc(uid).collection("days").doc(day);
  return db().runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) return { ok: true, remaining: 0 };
    const data = snap.data() || {};
    const count = Number(data.count) || 0;
    const limit = Number(data.limit) || 0;
    const next = Math.max(0, count - 1);
    tx.set(
      ref,
      { count: next, updatedAt: admin.firestore.FieldValue.serverTimestamp() },
      { merge: true }
    );
    return { ok: true, remaining: Math.max(0, limit - next) };
  });
}

async function loadSystemInstruction(lists) {
  const snap = await db().collection("ai_config").doc("parser").get();
  const instruction = snap.exists ? snap.data().systemInstruction : "";
  if (typeof instruction !== "string" || !instruction.trim()) return "";
  return instruction
    .trim()
    .replaceAll("{{EXPENSE_CATEGORIES}}", lists.expenseCategories.join(", "))
    .replaceAll("{{INCOME_CATEGORIES}}", lists.incomeCategories.join(", "))
    .replaceAll("{{PAYMENT_METHODS}}", lists.paymentMethods.join(", "));
}

exports.aiAuthorize = onRequest(
  {
    region: "us-central1",
    timeoutSeconds: 30,
    memory: "256MB",
    secrets: [revenueCatSecretKey],
  },
  async (req, res) => {
    setCors(res);
    if (req.method === "OPTIONS") {
      res.status(204).send("");
      return;
    }
    if (req.method !== "POST") {
      sendJson(res, 405, { allowed: false, reason: "method_not_allowed" });
      return;
    }

    const auth = await verifyRequest(req);
    if (auth.error) {
      sendJson(res, 401, { allowed: false, reason: "unauthorized" });
      return;
    }
    const uid = auth.uid;
    const config = auth.config;
    if (gatewaySecretErrors(config)) {
      sendJson(res, 503, { allowed: false, reason: "service_maintenance" });
      return;
    }

    const body = req.body && typeof req.body === "object" ? req.body : {};
    const lists = {
      expenseCategories: asStringList(body.expenseCategories, DEFAULT_EXPENSE),
      incomeCategories: asStringList(body.incomeCategories, DEFAULT_INCOME),
      paymentMethods: asStringList(body.paymentMethods, DEFAULT_PAYMENT),
    };

    const [userSnap, subscription] = await Promise.all([
      db().collection("users").doc(uid).get(),
      getActiveSubscription(uid),
    ]);
    const userData = userSnap.exists ? userSnap.data() : null;

    if (userData && userData.isBlocked === true) {
      sendJson(res, 403, {
        allowed: false,
        reason: "account_blocked",
        message: "Access restricted.",
      });
      return;
    }

    const isPro = isProFromUserAndSubscription(userData, subscription);
    const limit = Math.max(
      0,
      Number(isPro ? config.proDailyLimit : config.freeDailyLimit) || 0
    );
    const quota = await incrementQuota(uid, limit);
    if (!quota.allowed) {
      sendJson(res, 429, {
        allowed: false,
        reason: "limit_reached",
        remaining: 0,
        limit,
      });
      return;
    }

    const mode =
      isPro
        ? config.proMode === "proxy" ? "proxy" : "direct"
        : config.freeMode === "proxy" ? "proxy" : "direct";

    const systemInstruction = await loadSystemInstruction(lists);
    if (!systemInstruction) {
      await refundQuota(uid).catch(() => {});
      sendJson(res, 503, { allowed: false, reason: "service_maintenance" });
      return;
    }

    const host = req.get("x-forwarded-host") || req.get("host") || "";
    const proto = req.get("x-forwarded-proto") || "https";
    const proxyEndpoint =
      config.proxyEndpoint || (host ? `${proto}://${host}/api/ai/proxy-chat` : "");
    const endpoint = mode === "direct" ? String(config.directEndpoint || "") : proxyEndpoint;
    const model = mode === "direct" ? String(config.directModel || "") : "default";

    if (!endpoint || !model) {
      await refundQuota(uid).catch(() => {});
      sendJson(res, 503, { allowed: false, reason: "service_maintenance" });
      return;
    }

    sendJson(res, 200, {
      allowed: true,
      mode,
      endpoint,
      model,
      remaining: Math.max(0, limit - quota.count),
      limit,
      isPro,
      systemInstruction,
    });
  }
);

exports.aiRefund = onRequest(
  { region: "us-central1", timeoutSeconds: 20, memory: "256MB" },
  async (req, res) => {
    setCors(res);
    if (req.method === "OPTIONS") {
      res.status(204).send("");
      return;
    }
    if (req.method !== "POST") {
      sendJson(res, 405, { ok: false, reason: "method_not_allowed" });
      return;
    }
    const auth = await verifyRequest(req);
    if (auth.error) {
      sendJson(res, 401, { ok: false, reason: "unauthorized" });
      return;
    }
    try {
      const result = await refundQuota(auth.uid);
      sendJson(res, 200, result);
    } catch (error) {
      console.error("aiRefund failed", error && error.message);
      sendJson(res, 500, { ok: false, reason: "refund_failed" });
    }
  }
);

/** Stub for the future proxy mode. Wired when a keyed provider key is added. */
exports.aiProxyChat = onRequest(
  { region: "us-central1", timeoutSeconds: 30, memory: "256MB" },
  async (req, res) => {
    setCors(res);
    if (req.method === "OPTIONS") {
      res.status(204).send("");
      return;
    }
    if (req.method !== "POST") {
      sendJson(res, 405, { allowed: false, reason: "method_not_allowed" });
      return;
    }
    const auth = await verifyRequest(req);
    if (auth.error) {
      sendJson(res, 401, { allowed: false, reason: "unauthorized" });
      return;
    }
    sendJson(res, 501, { allowed: false, reason: "proxy_not_configured" });
  }
);

/**
 * Voice fallback: audio (base64) -> Groq Whisper -> text. The GROQ_API_KEY stays on the
 * server. Does not touch the parse quota; the following authorize + parse counts it.
 */
exports.aiTranscribe = onCall(
  {
    region: "us-central1",
    timeoutSeconds: 60,
    memory: "256MB",
    enforceAppCheck: true,
    secrets: [groqApiKey],
  },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "unauthenticated");
    }
    const signInProvider = request.auth.token?.firebase?.sign_in_provider;
    if (signInProvider === "anonymous") {
      throw new HttpsError("unauthenticated", "unauthenticated");
    }

    const audioBase64 = request.data?.audioBase64;
    if (typeof audioBase64 !== "string" || !audioBase64.trim()) {
      throw new HttpsError("invalid-argument", "Audio cannot be empty");
    }
    if (audioBase64.length > MAX_AUDIO_BASE64_CHARS) {
      throw new HttpsError("invalid-argument", "Audio is too large");
    }
    const mimeType =
      typeof request.data?.mimeType === "string" && request.data.mimeType.trim()
        ? request.data.mimeType.trim()
        : "audio/mp4";

    const key = secretOrEmpty(groqApiKey);
    if (!key) {
      console.error("aiTranscribe: GROQ_API_KEY is not set");
      throw new HttpsError("unavailable", "unavailable");
    }

    const config = await loadGatewayConfig();
    const model =
      typeof config.transcribeModel === "string" && config.transcribeModel.trim()
        ? config.transcribeModel.trim()
        : DEFAULT_GATEWAY_CONFIG.transcribeModel;

    let response;
    try {
      const bytes = Buffer.from(audioBase64, "base64");
      const form = new FormData();
      form.append("model", model);
      form.append("response_format", "json");
      form.append("file", new Blob([bytes], { type: mimeType }), "voice.m4a");
      response = await fetch(GROQ_TRANSCRIBE_URL, {
        method: "POST",
        headers: { Authorization: `Bearer ${key}` },
        body: form,
        signal: AbortSignal.timeout(TRANSCRIBE_TIMEOUT_MS),
      });
    } catch (error) {
      console.error("aiTranscribe fetch failed", error && error.message);
      throw new HttpsError("unavailable", "unavailable");
    }

    const payload = await response.json().catch(() => ({}));
    if (!response.ok) {
      console.error("aiTranscribe HTTP", response.status);
      throw new HttpsError("unavailable", "unavailable");
    }
    const text = typeof payload.text === "string" ? payload.text.trim() : "";
    return { text };
  }
);
