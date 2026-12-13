import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const PREAUTHORIZED_ADMIN_EMAILS = new Set([
  "dhiyanesh.earth@gmail.com",
  "pasupathiraja2019@gmail.com",
  "hsaravanan.mks2409@gmail.com",
  "yashmahesh1804@gmail.com",
]);

const ALLOWED_ONBOARDING_ROLES = new Set([
  "FARMER",
  "CUSTOMER",
  "DELIVERY_PARTNER",
]);

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

function base64UrlEncode(data: Uint8Array | string): string {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : data;
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToPkcs8(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function importPrivateKey(pem: string): Promise<CryptoKey> {
  const keyData = pemToPkcs8(pem);
  return await crypto.subtle.importKey(
    "pkcs8",
    keyData,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
}

async function signJwt(
  payload: Record<string, unknown>,
  privateKey: CryptoKey,
): Promise<string> {
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const body = base64UrlEncode(JSON.stringify(payload));
  const signingInput = `${header}.${body}`;
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(signingInput),
  );
  return `${signingInput}.${base64UrlEncode(new Uint8Array(signature))}`;
}

async function getGoogleAccessToken(sa: ServiceAccount, key: CryptoKey): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const assertion = await signJwt(
    {
      iss: sa.client_email,
      scope: "https://www.googleapis.com/auth/identitytoolkit",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    },
    key,
  );
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!res.ok) {
    throw new Error(`Google OAuth token exchange failed (${res.status})`);
  }
  const json = await res.json();
  return json.access_token as string;
}

async function lookupExistingFirebaseUidByEmail(
  sa: ServiceAccount,
  accessToken: string,
  email: string,
): Promise<string | null> {
  const res = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${sa.project_id}/accounts:lookup`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ email: [email] }),
    },
  );
  if (!res.ok) return null;
  const data = await res.json();
  const users = data?.users as Array<{ localId?: string }> | undefined;
  return users?.[0]?.localId ?? null;
}

async function createFirebaseCustomToken(
  sa: ServiceAccount,
  key: CryptoKey,
  uid: string,
  claims: Record<string, unknown>,
): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  return await signJwt(
    {
      iss: sa.client_email,
      sub: sa.client_email,
      aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
      iat: now,
      exp: now + 3600,
      uid,
      claims,
    },
    key,
  );
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", {
      headers: {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
      },
    });
  }

  try {
    const authHeader = req.headers.get("Authorization") ?? "";
    const accessToken = authHeader.replace(/^Bearer\s+/i, "").trim();
    if (!accessToken) {
      return Response.json({ error: "Missing Supabase bearer token" }, { status: 401 });
    }

    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    const saRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON") ?? "";

    if (!supabaseUrl || !serviceRoleKey) {
      return Response.json({ error: "Supabase server configuration missing" }, { status: 500 });
    }
    if (!saRaw) {
      return Response.json(
        { error: "FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured in Supabase Edge Function secrets." },
        { status: 500 },
      );
    }

    const sa: ServiceAccount = JSON.parse(saRaw);
    const privateKey = await importPrivateKey(sa.private_key);

    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const { data: userData, error: userErr } = await supabaseAdmin.auth.getUser(accessToken);
    if (userErr || !userData?.user) {
      return Response.json({ error: "Invalid or expired Supabase session" }, { status: 401 });
    }

    const supabaseUser = userData.user;
    const email = (supabaseUser.email ?? "").trim().toLowerCase();
    if (!email) {
      return Response.json({ error: "Verified email address is required" }, { status: 400 });
    }

    let requestedRole: string | undefined;
    try {
      const body = await req.json();
      if (typeof body?.requestedRole === "string") {
        requestedRole = body.requestedRole.trim().toUpperCase();
      }
    } catch {
      // Optional JSON body
    }

    // 1. Check existing mapping in Postgres
    const { data: existingMapping } = await supabaseAdmin
      .from("firebase_identity_mappings")
      .select("firebase_uid, role, role_locked")
      .eq("supabase_user_id", supabaseUser.id)
      .maybeSingle();

    let firebaseUid = existingMapping?.firebase_uid as string | undefined;
    if (!firebaseUid) {
      // Preserve existing Firebase Auth UID if user already exists in Firebase by email
      try {
        const googleAccessToken = await getGoogleAccessToken(sa, privateKey);
        const lookedUpUid = await lookupExistingFirebaseUidByEmail(sa, googleAccessToken, email);
        if (lookedUpUid) {
          firebaseUid = lookedUpUid;
        }
      } catch {
        // Fallback to deterministic VAYALX UID if lookup fails
      }
    }
    if (!firebaseUid) {
      firebaseUid = `vayalx_${supabaseUser.id.replaceAll("-", "")}`;
    }

    // 2. Trusted server-side role assignment (prevent client-side ADMIN self-promotion)
    const isPreAuthAdmin = PREAUTHORIZED_ADMIN_EMAILS.has(email);
    let finalRole: string;
    let roleLocked: boolean;

    if (isPreAuthAdmin) {
      finalRole = "ADMIN";
      roleLocked = true;
    } else if (existingMapping?.role_locked) {
      finalRole = existingMapping.role;
      roleLocked = true;
    } else if (requestedRole && ALLOWED_ONBOARDING_ROLES.has(requestedRole)) {
      finalRole = requestedRole;
      roleLocked = true;
    } else {
      finalRole = existingMapping?.role ?? "CUSTOMER";
      roleLocked = existingMapping?.role_locked ?? false;
    }

    // 3. Upsert mapping in Postgres
    const { error: upsertErr } = await supabaseAdmin
      .from("firebase_identity_mappings")
      .upsert(
        {
          supabase_user_id: supabaseUser.id,
          email,
          firebase_uid: firebaseUid,
          role: finalRole,
          role_locked: roleLocked,
          updated_at: new Date().toISOString(),
        },
        { onConflict: "supabase_user_id" },
      );

    if (upsertErr) {
      return Response.json({ error: `Mapping persistence failed: ${upsertErr.message}` }, { status: 500 });
    }

    // 4. Mint Firebase Custom Token with trusted role claims
    const firebaseCustomToken = await createFirebaseCustomToken(sa, privateKey, firebaseUid, {
      role: finalRole,
      role_locked: roleLocked,
      supabase_user_id: supabaseUser.id,
      email,
      email_verified: true,
    });

    return Response.json({
      firebaseCustomToken,
      firebaseUid,
      role: finalRole,
      roleLocked,
      email,
      supabaseUserId: supabaseUser.id,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Unexpected bridge error";
    return Response.json({ error: message }, { status: 500 });
  }
});
