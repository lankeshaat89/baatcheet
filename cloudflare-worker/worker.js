/**
 * BaatCheet Free FCM Push Relay (Cloudflare Worker)
 * -------------------------------------------------
 * 100% Free tier (100,000 requests/day, no credit card required).
 * Uses ONLY Web Crypto API (crypto.subtle) — zero npm packages needed.
 *
 * Required Cloudflare Worker Secret (Settings -> Variables and Secrets -> Secret):
 *   - FIREBASE_SERVICE_ACCOUNT : Full JSON content of your Firebase Service Account key
 *                                (Firebase Console -> Project settings -> Service accounts -> Generate new private key)
 *
 * Optional Environment Variable (plain text):
 *   - FIRESTORE_DATABASE_ID    : Defaults to "ai-studio-android-baatchee-3b25b569-f201-4778-a8a5-cba0842afd3e"
 *
 * Routes:
 *   GET  /health  -> Quick check that the worker is live
 *   POST /push    -> Authenticated push sender (requires Authorization: Bearer <Firebase ID token>)
 */

const DEFAULT_DATABASE_ID = "ai-studio-android-baatchee-3b25b569-f201-4778-a8a5-cba0842afd3e";
const GOOGLE_JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
const MAX_RECIPIENTS = 20;

let cachedAccessToken = null;
let cachedAccessTokenExp = 0;
let cachedJwks = null;
let cachedJwksExp = 0;
let cachedCryptoKey = null;
let cachedServiceAccountEmail = null;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/health")) {
      let configured = false;
      try {
        configured = Boolean(env.FIREBASE_SERVICE_ACCOUNT && JSON.parse(env.FIREBASE_SERVICE_ACCOUNT).client_email);
      } catch (_) {
        configured = false;
      }
      return json({ ok: true, service: "baatcheet-fcm-relay", configured });
    }

    if (request.method !== "POST" || url.pathname !== "/push") {
      return json({ error: "Not found" }, 404);
    }

    if (!env.FIREBASE_SERVICE_ACCOUNT) {
      return json({ error: "Missing FIREBASE_SERVICE_ACCOUNT secret" }, 500);
    }

    let sa;
    try {
      sa = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
    } catch (_) {
      return json({ error: "Invalid FIREBASE_SERVICE_ACCOUNT JSON" }, 500);
    }

    const projectId = sa.project_id;
    const databaseId = (env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();

    // 1. Verify caller's Firebase Auth ID token
    const authHeader = request.headers.get("Authorization") || "";
    const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!idToken) {
      return json({ error: "Missing Authorization Bearer token" }, 401);
    }

    let callerUid;
    try {
      const claims = await verifyFirebaseIdToken(idToken, projectId);
      callerUid = claims.user_id || claims.sub;
      if (!callerUid) throw new Error("Missing uid claim");
    } catch (err) {
      return json({ error: "Invalid Firebase ID token", detail: String(err.message || err) }, 401);
    }

    // 2. Parse & validate request body
    let body;
    try {
      body = await request.json();
    } catch (_) {
      return json({ error: "Invalid JSON body" }, 400);
    }

    const type = String(body.type || "").toLowerCase();
    const chatId = safeId(body.chatId);
    if (type !== "message" && type !== "call") {
      return json({ error: "Invalid type (expected 'message' or 'call')" }, 400);
    }
    if (!chatId) {
      return json({ error: "Invalid chatId" }, 400);
    }

    const rawRecipients = Array.isArray(body.recipientUids) ? body.recipientUids : [];
    let recipients = [...new Set(rawRecipients.map(safeId).filter(Boolean))]
      .filter((uid) => uid !== callerUid)
      .slice(0, MAX_RECIPIENTS);

    if (recipients.length === 0) {
      return json({ ok: true, sent: 0, skipped: 0 });
    }

    // 3. Get Google OAuth2 access token from Service Account
    let accessToken;
    try {
      accessToken = await getGoogleAccessToken(sa);
    } catch (err) {
      return json({ error: "Failed to mint Google access token", detail: String(err.message || err) }, 500);
    }

    const firestoreBase = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/${encodeURIComponent(databaseId)}/documents`;

    // 4. Authorize caller against Firestore (prevents spoofed pushes!)
    if (type === "message") {
      const memberDoc = await firestoreGet(`${firestoreBase}/chats/${chatId}/members/${callerUid}`, accessToken);
      if (!memberDoc) {
        return json({ error: "Caller is not a member of this chat" }, 403);
      }
    } else {
      const callId = safeId(body.callId);
      if (!callId) {
        return json({ error: "Invalid callId" }, 400);
      }
      const callDoc = await firestoreGet(`${firestoreBase}/calls/${callId}`, accessToken);
      if (!callDoc) {
        return json({ error: "Call document not found" }, 404);
      }
      const participants = extractStringArray(callDoc.fields && callDoc.fields.participantUids);
      if (!participants.includes(callerUid)) {
        return json({ error: "Caller is not a participant of this call" }, 403);
      }
      recipients = recipients.filter((uid) => participants.includes(uid));
      if (recipients.length === 0) {
        return json({ ok: true, sent: 0, skipped: 0 });
      }
    }

    // 5. Fetch each recipient's FCM token (and skip muted chats for messages)
    const fcmUrl = `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`;
    const title = truncate(body.title || "BaatCheet", 100);
    const preview = truncate(body.body || "New encrypted message", 180);
    const callId = safeId(body.callId);
    const callerName = truncate(body.callerName || "Incoming caller", 80);
    const callType = String(body.callType || "VOICE").toUpperCase() === "VIDEO" ? "VIDEO" : "VOICE";

    let sent = 0;
    let skipped = 0;
    let failed = 0;

    await Promise.all(
      recipients.map(async (recipientUid) => {
        try {
          if (type === "message") {
            const refDoc = await firestoreGet(
              `${firestoreBase}/users/${recipientUid}/chatRefs/${chatId}`,
              accessToken
            );
            const muted = refDoc && refDoc.fields && refDoc.fields.muted && refDoc.fields.muted.booleanValue === true;
            if (muted) {
              skipped++;
              return;
            }
          }

          const tokenDoc = await firestoreGet(
            `${firestoreBase}/users/${recipientUid}/private/fcm`,
            accessToken
          );
          const fcmToken = tokenDoc && tokenDoc.fields && tokenDoc.fields.token
            ? tokenDoc.fields.token.stringValue
            : "";

          if (!fcmToken) {
            skipped++;
            return;
          }

          const dataPayload =
            type === "call"
              ? {
                  type: "call",
                  callId: callId || "",
                  chatId,
                  callerName,
                  callType,
                }
              : {
                  type: "message",
                  chatId,
                  title,
                  body: preview,
                };

          const fcmPayload = {
            message: {
              token: fcmToken,
              data: dataPayload,
              android: {
                priority: "HIGH",
                ttl: type === "call" ? "35s" : "86400s",
                direct_boot_ok: true,
              },
            },
          };

          const resp = await fetch(fcmUrl, {
            method: "POST",
            headers: {
              Authorization: `Bearer ${accessToken}`,
              "Content-Type": "application/json",
            },
            body: JSON.stringify(fcmPayload),
          });

          if (resp.ok) {
            sent++;
          } else {
            failed++;
          }
        } catch (_) {
          failed++;
        }
      })
    );

    return json({ ok: true, sent, skipped, failed });
  },
};

function safeId(value) {
  const s = String(value || "").trim();
  return /^[a-zA-Z0-9_-]{1,128}$/.test(s) ? s : "";
}

function truncate(value, maxLen) {
  const s = String(value || "").trim();
  return s.length > maxLen ? s.slice(0, maxLen) : s;
}

function extractStringArray(field) {
  if (!field || !field.arrayValue || !Array.isArray(field.arrayValue.values)) return [];
  return field.arrayValue.values.map((v) => v.stringValue).filter(Boolean);
}

async function firestoreGet(url, accessToken) {
  const res = await fetch(url, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Firestore GET ${res.status}`);
  return await res.json();
}

async function getGoogleAccessToken(sa) {
  const nowSec = Math.floor(Date.now() / 1000);
  if (cachedAccessToken && cachedAccessTokenExp - 60 > nowSec && cachedServiceAccountEmail === sa.client_email) {
    return cachedAccessToken;
  }

  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const payload = base64UrlEncode(
    JSON.stringify({
      iss: sa.client_email,
      sub: sa.client_email,
      aud: GOOGLE_TOKEN_URL,
      scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
      iat: nowSec,
      exp: nowSec + 3600,
    })
  );

  const signingInput = `${header}.${payload}`;
  const privateKey = await importPrivateKey(sa.private_key, sa.client_email);
  const sig = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(signingInput)
  );
  const jwt = `${signingInput}.${base64UrlEncodeBytes(new Uint8Array(sig))}`;

  const tokenRes = await fetch(GOOGLE_TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  if (!tokenRes.ok) {
    throw new Error(`OAuth token exchange failed: ${tokenRes.status}`);
  }
  const tokenJson = await tokenRes.json();
  cachedAccessToken = tokenJson.access_token;
  cachedAccessTokenExp = nowSec + (tokenJson.expires_in || 3600);
  cachedServiceAccountEmail = sa.client_email;
  return cachedAccessToken;
}

async function importPrivateKey(pem, clientEmail) {
  if (cachedCryptoKey && cachedServiceAccountEmail === clientEmail) {
    return cachedCryptoKey;
  }
  const cleaned = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const der = base64DecodeToBytes(cleaned);
  const key = await crypto.subtle.importKey(
    "pkcs8",
    der,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  cachedCryptoKey = key;
  return key;
}

async function verifyFirebaseIdToken(token, projectId) {
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Malformed JWT");
  const header = JSON.parse(new TextDecoder().decode(base64UrlDecodeToBytes(parts[0])));
  const claims = JSON.parse(new TextDecoder().decode(base64UrlDecodeToBytes(parts[1])));

  const nowSec = Math.floor(Date.now() / 1000);
  if (header.alg !== "RS256") throw new Error("Unsupported alg");
  if (claims.aud !== projectId) throw new Error("Invalid audience");
  if (claims.iss !== `https://securetoken.google.com/${projectId}`) throw new Error("Invalid issuer");
  if (!claims.exp || claims.exp <= nowSec) throw new Error("Token expired");
  if (!claims.iat || claims.iat > nowSec + 60) throw new Error("Invalid iat");

  const jwks = await getGoogleJwks();
  const jwk = jwks.find((k) => k.kid === header.kid);
  if (!jwk) throw new Error("Unknown signing key");

  const pubKey = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const sigBytes = base64UrlDecodeToBytes(parts[2]);
  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    pubKey,
    sigBytes,
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!valid) throw new Error("Bad JWT signature");
  return claims;
}

async function getGoogleJwks() {
  const now = Date.now();
  if (cachedJwks && cachedJwksExp > now) return cachedJwks;
  const res = await fetch(GOOGLE_JWKS_URL);
  if (!res.ok) throw new Error(`JWKS fetch ${res.status}`);
  const data = await res.json();
  cachedJwks = data.keys || [];
  cachedJwksExp = now + 60 * 60 * 1000;
  return cachedJwks;
}

function base64UrlEncode(str) {
  return base64UrlEncodeBytes(new TextEncoder().encode(str));
}

function base64UrlEncodeBytes(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64DecodeToBytes(b64) {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function base64UrlDecodeToBytes(b64url) {
  let b64 = b64url.replace(/-/g, "+").replace(/_/g, "/");
  while (b64.length % 4) b64 += "=";
  return base64DecodeToBytes(b64);
}

function corsHeaders() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
  };
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json", ...corsHeaders() },
  });
}
