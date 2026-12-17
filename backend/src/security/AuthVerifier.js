import crypto from "node:crypto";
import { AuthenticationError } from "../errors/LufashErrors.js";

const GOOGLE_CERTS_URL =
  "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com";

export class FirebaseAuthVerifier {
  constructor({ projectId, fetchImpl = globalThis.fetch, customTokenVerifier = null }) {
    this.projectId = projectId;
    this.fetchImpl = fetchImpl;
    this.customTokenVerifier = customTokenVerifier;
    this.cachedCerts = null;
    this.certsExpiresAtMs = 0;
  }

  async verifyAuthorizationHeader(authHeader) {
    if (typeof authHeader !== "string" || !authHeader.startsWith("Bearer ")) {
      throw new AuthenticationError("Missing Bearer authorization token.");
    }
    const token = authHeader.slice("Bearer ".length).trim();
    if (!token) {
      throw new AuthenticationError("Empty authorization token.");
    }

    const identity = this.customTokenVerifier
      ? await this.customTokenVerifier(token)
      : await this.verifyFirebaseIdToken(token);

    if (!identity || typeof identity.uid !== "string" || !identity.uid.trim()) {
      throw new AuthenticationError("Invalid user identity in token.");
    }
    if (identity.provider === "anonymous") {
      throw new AuthenticationError("Guest / anonymous tokens are not permitted.");
    }
    return identity;
  }

  async verifyFirebaseIdToken(token) {
    const parts = token.split(".");
    if (parts.length !== 3) {
      throw new AuthenticationError("Malformed Firebase ID token.");
    }

    const [encodedHeader, encodedPayload, encodedSignature] = parts;
    let header;
    let payload;
    try {
      header = JSON.parse(decodeBase64Url(encodedHeader).toString("utf8"));
      payload = JSON.parse(decodeBase64Url(encodedPayload).toString("utf8"));
    } catch {
      throw new AuthenticationError("Unable to parse Firebase ID token.");
    }

    if (header.alg !== "RS256" || typeof header.kid !== "string" || !header.kid) {
      throw new AuthenticationError("Unsupported Firebase token signing algorithm or key ID.");
    }

    const nowSec = Math.floor(Date.now() / 1000);
    if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
      throw new AuthenticationError("Firebase ID token has expired.");
    }
    if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) {
      throw new AuthenticationError("Firebase ID token issued-at timestamp is invalid.");
    }
    if (payload.aud !== this.projectId) {
      throw new AuthenticationError("Firebase ID token audience mismatch.");
    }
    if (payload.iss !== `https://securetoken.google.com/${this.projectId}`) {
      throw new AuthenticationError("Firebase ID token issuer mismatch.");
    }
    if (typeof payload.sub !== "string" || !payload.sub.trim() || payload.sub.length > 128) {
      throw new AuthenticationError("Firebase ID token subject is invalid.");
    }

    const certs = await this.getGooglePublicCerts();
    const pem = certs[header.kid];
    if (!pem) {
      throw new AuthenticationError("Signing certificate for Firebase ID token was not found.");
    }

    const verifier = crypto.createVerify("RSA-SHA256");
    verifier.update(`${encodedHeader}.${encodedPayload}`);
    verifier.end();

    const sigBytes = decodeBase64Url(encodedSignature);
    if (!verifier.verify(pem, sigBytes)) {
      throw new AuthenticationError("Firebase ID token signature verification failed.");
    }

    const provider = payload?.firebase?.sign_in_provider || "google.com";
    return {
      uid: payload.sub,
      email: typeof payload.email === "string" ? payload.email : null,
      emailVerified: Boolean(payload.email_verified),
      provider,
    };
  }

  async getGooglePublicCerts() {
    if (this.cachedCerts && Date.now() < this.certsExpiresAtMs) {
      return this.cachedCerts;
    }

    let response;
    try {
      response = await this.fetchImpl(GOOGLE_CERTS_URL, {
        signal: AbortSignal.timeout(10_000),
      });
    } catch {
      throw new AuthenticationError("Unable to fetch Firebase verification keys.");
    }

    if (!response.ok) {
      throw new AuthenticationError("Failed to retrieve Firebase verification keys.");
    }

    const cacheControl = response.headers.get("cache-control") || "";
    const maxAgeMatch = /max-age=(\d+)/i.exec(cacheControl);
    const maxAgeSec = maxAgeMatch ? Number.parseInt(maxAgeMatch[1], 10) : 3600;

    this.cachedCerts = await response.json();
    this.certsExpiresAtMs = Date.now() + Math.max(60, maxAgeSec) * 1000;
    return this.cachedCerts;
  }
}

function decodeBase64Url(segment) {
  const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
  const padLen = (4 - (normalized.length % 4)) % 4;
  return Buffer.from(normalized + "=".repeat(padLen), "base64");
}
