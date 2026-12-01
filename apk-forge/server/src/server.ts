import { config as loadDotEnv } from "dotenv";
import { serve } from "@hono/node-server";
import { Hono } from "hono";
import { cors } from "hono/cors";
import { createReadStream, existsSync } from "node:fs";
import path from "node:path";
import { Readable } from "node:stream";
import { stat } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { handleApkForgeRequest } from "../../shared/handler.js";
import {
  parseProjectTarget,
  validateAppProperties,
  validateBody,
  type ProjectTarget,
} from "../../shared/validation.js";
import {
  readAppGradleProperties,
  writeAppGradleProperties,
} from "./gradleConfig.js";
import { getQueueSnapshot, runSerializedBuild } from "./buildQueue.js";
import { isSafeArtifactFilename, runLocalBuild } from "./localBuild.js";
import {
  applySigningToProcessEnv,
  readSigningEnvFile,
  type SigningEnvKey,
  validateSigningConfigBody,
  writeSigningEnvKeys,
} from "./signingEnv.js";
import {
  deleteSigningProfile,
  getSigningProfileById,
  listSigningProfiles,
  summarizeProfiles,
  upsertSigningProfile,
  validateSigningProfileBody,
} from "./signingProfiles.js";
import {
  isSigningEditorConfigured,
  issueSigningSaveToken,
  parseBearerToken,
  verifySigningEditorLogin,
  verifySigningSaveToken,
} from "./signingAuth.js";
import { readReleaseMeta } from "../../shared/releaseMeta.js";
import { storeBuildIcon } from "./buildIcon.js";

const serverDir = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
const envPath = path.join(serverDir, ".env");
const signingDefaultsPath = path.join(serverDir, "signing.defaults.env");
const signingProfilesPath = path.join(serverDir, "signing.profiles.json");
loadDotEnv({ path: envPath, quiet: true });

const bootSigningCfg = await readSigningEnvFile(envPath, signingDefaultsPath);
applySigningToProcessEnv(bootSigningCfg);

function resolveAndroidProjectRoot(): string {
  const fromEnv = process.env.ANDROID_PROJECT_ROOT?.trim();
  if (fromEnv) {
    return path.resolve(fromEnv);
  }

  const inferred = path.resolve(process.cwd(), "..", "..");
  const gradleName =
    process.platform === "win32" ? "gradlew.bat" : "gradlew";
  if (existsSync(path.join(inferred, gradleName))) {
    console.warn(
      `ANDROID_PROJECT_ROOT not set; using inferred repo root: ${inferred}`,
    );
    return inferred;
  }

  throw new Error(
    `Set ANDROID_PROJECT_ROOT in apk-forge/server/.env to the directory that contains ${gradleName} (copy env.example to .env).`,
  );
}

/**
 * AMAPI DelegatedScope tester project.
 * Prefer DELEGATION_PROJECT_ROOT; otherwise use `<ANDROID_PROJECT_ROOT>/delegation`
 * (in-repo copy under APK_Forge/delegation).
 */
function resolveDelegationProjectRoot(qaRoot: string): string | null {
  const fromEnv = process.env.DELEGATION_PROJECT_ROOT?.trim();
  const gradleName =
    process.platform === "win32" ? "gradlew.bat" : "gradlew";
  if (fromEnv) {
    const resolved = path.resolve(fromEnv);
    return existsSync(path.join(resolved, gradleName)) ? resolved : null;
  }
  const inferred = path.join(qaRoot, "delegation");
  if (existsSync(path.join(inferred, gradleName))) {
    return inferred;
  }
  return null;
}

function loadEnv(): {
  ANDROID_PROJECT_ROOT: string;
  DELEGATION_PROJECT_ROOT: string | null;
} {
  const qa = resolveAndroidProjectRoot();
  return {
    ANDROID_PROJECT_ROOT: qa,
    DELEGATION_PROJECT_ROOT: resolveDelegationProjectRoot(qa),
  };
}

function projectRootForTarget(target: ProjectTarget): string {
  if (target === "delegation") {
    if (!env.DELEGATION_PROJECT_ROOT) {
      throw new Error(
        "Delegation project not found. Expected APK_Forge/delegation (with gradlew), or set DELEGATION_PROJECT_ROOT in apk-forge/server/.env.",
      );
    }
    return env.DELEGATION_PROJECT_ROOT;
  }
  return env.ANDROID_PROJECT_ROOT;
}

/** Comma-separated list from APK_FORGE_CORS_ORIGINS (for static UI on another origin). */
function parseCorsOrigins(): string[] {
  const raw = process.env.APK_FORGE_CORS_ORIGINS?.trim();
  if (!raw) return [];
  return raw.split(",").map((s) => s.trim()).filter(Boolean);
}

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
    },
  });
}

const env = loadEnv();
const artifactsDir = path.join(process.cwd(), ".artifacts");

const app = new Hono();

const apkForgeCorsOrigins = parseCorsOrigins();
if (apkForgeCorsOrigins.length > 0) {
  app.use(
    "*",
    cors({
      origin: (origin) => {
        if (!origin) return undefined;
        return apkForgeCorsOrigins.includes(origin) ? origin : undefined;
      },
      allowMethods: ["GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS"],
      allowHeaders: ["Authorization", "Content-Type"],
      maxAge: 86400,
    }),
  );
}

app.use("*", async (c, next) => {
  const t = Date.now();
  await next();
  const ms = Date.now() - t;
  const status = c.res.status;
  console.log(`${c.req.method} ${c.req.path} ${status} ${ms}ms`);
});

app.get("/api/version", async () => {
  const meta = await readReleaseMeta();
  return json({
    ok: true,
    version: meta.version,
    latest_changes: meta.latestChanges,
    changelog: meta.changelog,
  });
});

app.get("/api/project-targets", (c) => {
  const gradleName =
    process.platform === "win32" ? "gradlew.bat" : "gradlew";
  const qaRoot = env.ANDROID_PROJECT_ROOT;
  const delRoot = env.DELEGATION_PROJECT_ROOT;
  return json({
    ok: true,
    targets: [
      {
        id: "qa",
        label: "Google Hosted Private App (Managed Play)",
        root: qaRoot,
        available: existsSync(path.join(qaRoot, gradleName)),
      },
      {
        id: "delegation",
        label: "Delegation (AMAPI DelegatedScope)",
        root: delRoot,
        available: Boolean(
          delRoot && existsSync(path.join(delRoot, gradleName)),
        ),
      },
    ],
  });
});

app.get("/api/config", async (c) => {
  const target =
    parseProjectTarget(c.req.query("project_target") ?? "qa") ?? "qa";
  let root: string;
  try {
    root = projectRootForTarget(target);
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: msg }, 400);
  }
  const cfg = await readAppGradleProperties(root);
  const publicUrl = (process.env.APK_FORGE_PUBLIC_URL || "").trim();
  if (target === "qa" && !cfg.apk_forge_endpoint && publicUrl) {
    cfg.apk_forge_endpoint = publicUrl;
  }
  return json({ ...cfg, project_target: target, project_root: root });
});

app.get("/api/signing-config", async () => {
  const cfg = await readSigningEnvFile(envPath, signingDefaultsPath);
  applySigningToProcessEnv(cfg);
  return json(cfg);
});

app.get("/api/signing-profiles", async () => {
  const store = await listSigningProfiles(
    signingProfilesPath,
    envPath,
    signingDefaultsPath,
    env.ANDROID_PROJECT_ROOT,
  );
  return json({ ok: true, ...summarizeProfiles(store) });
});

app.get("/api/signing-profiles/:id", async (c) => {
  const id = (c.req.param("id") ?? "").trim();
  if (!id) {
    return json({ error: "Profile id is required" }, 400);
  }
  const store = await listSigningProfiles(
    signingProfilesPath,
    envPath,
    signingDefaultsPath,
    env.ANDROID_PROJECT_ROOT,
  );
  const profile = getSigningProfileById(store, id);
  if (!profile) {
    return json({ error: "Signing profile not found" }, 404);
  }
  return json({ ok: true, profile });
});

app.put("/api/signing-profiles", async (c) => {
  if (isSigningEditorConfigured()) {
    const token = parseBearerToken(c.req.header("authorization"));
    if (!verifySigningSaveToken(token)) {
      return json(
        {
          error:
            "Unauthorized. Use Save again and sign in through the dialog (editor email and password).",
        },
        401,
      );
    }
  }
  let body: unknown;
  try {
    body = await c.req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  const validated = await validateSigningProfileBody(
    body,
    env.ANDROID_PROJECT_ROOT,
  );
  if (!validated.ok) {
    return json({ error: validated.error }, 400);
  }
  try {
    await upsertSigningProfile(
      signingProfilesPath,
      envPath,
      signingDefaultsPath,
      env.ANDROID_PROJECT_ROOT,
      validated.profile,
      validated.setDefault,
    );
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: `Could not write signing profiles: ${msg}` }, 500);
  }
  return json({
    ok: true,
    message: "Signing profile saved.",
    profile_id: validated.profile.id,
  });
});

app.delete("/api/signing-profiles/:id", async (c) => {
  if (isSigningEditorConfigured()) {
    const token = parseBearerToken(c.req.header("authorization"));
    if (!verifySigningSaveToken(token)) {
      return json(
        {
          error:
            "Unauthorized. Sign in from the Save dialog (same editor account as signing .env).",
        },
        401,
      );
    }
  }
  const id = (c.req.param("id") ?? "").trim();
  if (!id) {
    return json({ error: "Profile id is required" }, 400);
  }
  const result = await deleteSigningProfile(
    signingProfilesPath,
    envPath,
    signingDefaultsPath,
    env.ANDROID_PROJECT_ROOT,
    id,
  );
  if ("error" in result) {
    return json({ error: result.error }, 400);
  }
  return json({
    ok: true,
    message: "Signing profile deleted.",
    ...summarizeProfiles(result),
  });
});

app.get("/api/signing-auth/status", (c) => {
  if (!isSigningEditorConfigured()) {
    return json(
      {
        ok: true,
        signing_save_enabled: false,
        signed_in: false,
        note: "Signing editor not configured (set SIGNING_EDITOR_EMAIL and SIGNING_EDITOR_PASSWORD in server .env).",
      },
      200,
    );
  }
  const token = parseBearerToken(c.req.header("authorization"));
  const email = verifySigningSaveToken(token);
  return json({
    ok: true,
    signing_save_enabled: true,
    signed_in: Boolean(email),
    email: email || undefined,
  });
});

app.post("/api/signing-auth", async (c) => {
  if (!isSigningEditorConfigured()) {
    return json(
      {
        error:
          "Signing save is not configured. Set SIGNING_EDITOR_EMAIL and SIGNING_EDITOR_PASSWORD in apk-forge/server/.env.",
      },
      503,
    );
  }
  let body: unknown;
  try {
    body = await c.req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  if (typeof body !== "object" || body === null) {
    return json({ error: "Expected JSON object" }, 400);
  }
  const o = body as Record<string, unknown>;
  const email = typeof o.email === "string" ? o.email.trim() : "";
  const password = typeof o.password === "string" ? o.password : "";
  if (!email || !password) {
    return json({ error: "email and password are required" }, 400);
  }
  if (!verifySigningEditorLogin(email, password)) {
    return json({ error: "Invalid email or password" }, 401);
  }
  const token = issueSigningSaveToken(email);
  return json({
    ok: true,
    token,
    expires_in_hours: 8,
    message:
      "Signed in. Locked saves (gradle.properties and signing .env) are enabled for this browser session.",
  });
});

app.put("/api/signing-config", async (c) => {
  if (!isSigningEditorConfigured()) {
    return json(
      {
        error:
          "Signing save is disabled (configure SIGNING_EDITOR_EMAIL and SIGNING_EDITOR_PASSWORD in server .env).",
      },
      503,
    );
  }
  const token = parseBearerToken(c.req.header("authorization"));
  const authedEmail = verifySigningSaveToken(token);
  if (!authedEmail) {
    return json(
      {
        error:
          "Unauthorized. Use Save again and sign in through the dialog (editor email and password).",
      },
      401,
    );
  }
  let body: unknown;
  try {
    body = await c.req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  const validated = validateSigningConfigBody(body);
  if (!validated.ok) {
    return json({ error: validated.error }, 400);
  }
  const normalized: Partial<Record<SigningEnvKey, string>> = {};
  for (const [k, val] of Object.entries(validated.updates)) {
    const key = k as SigningEnvKey;
    normalized[key] = key.includes("BASE64")
      ? val.replace(/\s+/g, "")
      : val;
  }
  try {
    await writeSigningEnvKeys(envPath, normalized);
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: `Could not write .env: ${msg}` }, 500);
  }
  const merged = await readSigningEnvFile(envPath, signingDefaultsPath);
  applySigningToProcessEnv(merged);
  return json({
    ok: true,
    message:
      "Signing saved to apk-forge/server/.env and applied to this server process (no restart needed).",
  });
});

app.put("/api/config", async (c) => {
  if (isSigningEditorConfigured()) {
    const token = parseBearerToken(c.req.header("authorization"));
    if (!verifySigningSaveToken(token)) {
      return json(
        {
          error:
            "Unauthorized. Sign in from the Save dialog (same editor account as signing .env).",
        },
        401,
      );
    }
  }
  let body: unknown;
  try {
    body = await c.req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  const validated = validateAppProperties(body);
  if (!validated.ok) {
    return json({ error: validated.error }, 400);
  }
  const bodyObj =
    typeof body === "object" && body !== null
      ? (body as Record<string, unknown>)
      : {};
  const target =
    parseProjectTarget(bodyObj.project_target) ??
    parseProjectTarget(c.req.query("project_target")) ??
    "qa";
  let root: string;
  try {
    root = projectRootForTarget(target);
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: msg }, 400);
  }
  try {
    await writeAppGradleProperties(root, {
      application_id: validated.application_id,
      display_name: validated.display_name,
      version_code: validated.version_code,
      version_name: validated.version_name,
      apk_forge_endpoint:
        target === "qa" ? validated.apk_forge_endpoint : "",
    });
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: `Could not write gradle.properties: ${msg}` }, 500);
  }
  return json({
    ok: true,
    project_target: target,
    message: `Saved app.* values to gradle.properties (${target}).`,
  });
});

app.get("/api/build-queue", (c) => {
  const clientId = c.req.query("client_build_id") ?? undefined;
  return json(getQueueSnapshot(clientId));
});

app.post("/api/build-icon", async (c) => {
  let body: ArrayBuffer;
  try {
    body = await c.req.arrayBuffer();
  } catch {
    return json({ error: "Could not read upload body" }, 400);
  }
  const contentType = (c.req.header("content-type") || "").toLowerCase();
  if (
    contentType &&
    !contentType.includes("octet-stream") &&
    !contentType.includes("png") &&
    !contentType.includes("webp") &&
    !contentType.includes("image/")
  ) {
    return json(
      { error: "Send raw PNG/WebP bytes (Content-Type: image/png or image/webp)" },
      400,
    );
  }
  const stored = await storeBuildIcon(Buffer.from(body));
  if (!stored.ok) {
    return json({ error: stored.error }, 400);
  }
  return json({
    ok: true,
    icon_token: stored.icon_token,
    message: "Icon stored; pass icon_token on POST /api/build (expires in 1 hour).",
  });
});

app.post("/api/build", async (c) => {
  let body: unknown;
  try {
    body = await c.req.json();
  } catch {
    return json({ error: "Invalid JSON" }, 400);
  }
  const validated = validateBody(body);
  if (!validated.ok) {
    return json({ error: validated.error }, 400);
  }

  const target =
    parseProjectTarget(validated.inputs.project_target) ?? "qa";
  let projectRoot: string;
  try {
    projectRoot = projectRootForTarget(target);
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    return json({ error: msg }, 400);
  }

  const { result, waitedBehind } = await runSerializedBuild(
    validated.client_build_id,
    () =>
      runLocalBuild({
        projectRoot,
        keystoreRoot: env.ANDROID_PROJECT_ROOT,
        artifactsDir,
        inputs: validated.inputs,
        signingEnvPath: envPath,
        signingDefaultsPath,
        signingProfilesPath,
      }),
  );
  if (waitedBehind > 0) {
    console.log(
      `Build finished (was ${waitedBehind} deep in queue when this job was enqueued).`,
    );
  }

  if (!result.ok) {
    return json(
      {
        error: result.error,
        client_build_id: validated.client_build_id,
        queue: { waited_behind: waitedBehind, mode: "serialized" },
      },
      500,
    );
  }

  return json({
    ok: true,
    message:
      "Build finished. Download the artifact from the link below (same host).",
    download_path: result.relativeDownloadPath,
    artifact: result.artifactName,
    ...(result.signingProfileId
      ? { signing_profile_id: result.signingProfileId }
      : {}),
    ...(result.signingProfileLabel
      ? { signing_profile: result.signingProfileLabel }
      : {}),
    ...(result.signingCertificate
      ? { signing_certificate: result.signingCertificate }
      : {}),
    ...(result.signingCopyText
      ? { signing_copy_text: result.signingCopyText }
      : {}),
    project_target: target,
    client_build_id: validated.client_build_id,
    queue: {
      waited_behind: waitedBehind,
      mode: "serialized",
    },
  });
});

app.get("/api/artifacts/:name", async (c) => {
  const name = c.req.param("name") ?? "";
  if (!isSafeArtifactFilename(name)) {
    return c.text("Not found", 404);
  }
  const filePath = path.join(artifactsDir, name);
  const resolved = path.resolve(filePath);
  const base = path.resolve(artifactsDir);
  if (!resolved.startsWith(base + path.sep) && resolved !== base) {
    return c.text("Not found", 404);
  }
  try {
    const st = await stat(resolved);
    if (!st.isFile()) {
      return c.text("Not found", 404);
    }
  } catch {
    return c.text("Not found", 404);
  }
  const nodeStream = createReadStream(resolved);
  const webStream = Readable.toWeb(nodeStream);
  const mime = "application/octet-stream";
  return new Response(webStream, {
    headers: {
      "content-type": mime,
      "content-disposition": `attachment; filename="${name}"; filename*=UTF-8''${encodeURIComponent(name)}`,
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });
});

app.all("*", (c) => handleApkForgeRequest(c.req.raw));

const port = Number(process.env.PORT) || 3000;
const hostname = process.env.HOST ?? "0.0.0.0";

serve(
  {
    fetch: app.fetch,
    port,
    hostname,
  },
  (info) => {
    console.log(
      `APK Forge server listening on http://${info.address}:${info.port}`,
    );
    console.log(`ANDROID_PROJECT_ROOT=${env.ANDROID_PROJECT_ROOT}`);
    console.log(
      `DELEGATION_PROJECT_ROOT=${env.DELEGATION_PROJECT_ROOT ?? "(not found)"}`,
    );
  },
);
