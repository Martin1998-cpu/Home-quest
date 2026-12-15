import { createClient } from "npm:@supabase/supabase-js@2";
import { importPKCS8, SignJWT } from "npm:jose@5.9.6";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405, headers: { ...corsHeaders, "Content-Type": "application/json" },
    });
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    const serviceAccountRaw = Deno.env.get("FCM_SERVICE_ACCOUNT_JSON");
    if (!supabaseUrl || !anonKey || !serviceRoleKey || !serviceAccountRaw) {
      throw new Error("Missing server configuration for push notifications.");
    }

    const authorization = req.headers.get("Authorization");
    if (!authorization) {
      return new Response(JSON.stringify({ error: "Unauthorized" }), {
        status: 401, headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const userClient = createClient(supabaseUrl, anonKey, {
      global: { headers: { Authorization: authorization } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: userData, error: userError } = await userClient.auth.getUser();
    if (userError || !userData.user) {
      return new Response(JSON.stringify({ error: "Unauthorized" }), {
        status: 401, headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const input = await req.json();
    const householdId = String(input.household_id ?? "");
    const title = String(input.title ?? "Home Quest").slice(0, 100);
    const body = String(input.body ?? "V domácnosti nastala změna.").slice(0, 300);
    if (!householdId || !title || !body) {
      return new Response(JSON.stringify({ error: "Invalid request" }), {
        status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const admin = createClient(supabaseUrl, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: membership, error: membershipError } = await admin
      .from("household_members")
      .select("household_id")
      .eq("household_id", householdId)
      .eq("user_id", userData.user.id)
      .maybeSingle();
    if (membershipError) throw membershipError;
    if (!membership) {
      return new Response(JSON.stringify({ error: "Not a member of this household" }), {
        status: 403, headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const { data: devices, error: devicesError } = await admin
      .from("device_tokens")
      .select("token")
      .eq("household_id", householdId);
    if (devicesError) throw devicesError;
    if (!devices?.length) {
      return new Response(JSON.stringify({ sent: 0, message: "No registered devices yet." }), {
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }

    const account = JSON.parse(serviceAccountRaw);
    const privateKey = await importPKCS8(String(account.private_key).replace(/\\n/g, "\n"), "RS256");
    const assertion = await new SignJWT({
      scope: "https://www.googleapis.com/auth/firebase.messaging",
    })
      .setProtectedHeader({ alg: "RS256", typ: "JWT" })
      .setIssuer(account.client_email)
      .setSubject(account.client_email)
      .setAudience("https://oauth2.googleapis.com/token")
      .setIssuedAt()
      .setExpirationTime("1h")
      .sign(privateKey);

    const oauthResponse = await fetch("https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion,
      }),
    });
    const oauth = await oauthResponse.json();
    if (!oauthResponse.ok || !oauth.access_token) {
      throw new Error("Google OAuth failed: " + JSON.stringify(oauth).slice(0, 300));
    }

    const results = await Promise.all(devices.map(async ({ token }: { token: string }) => {
      const response = await fetch(
        `https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`,
        {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${oauth.access_token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            message: {
              token,
              notification: { title, body },
              android: { priority: "HIGH" },
            },
          }),
        },
      );
      return { ok: response.ok, status: response.status };
    }));

    const sent = results.filter((result) => result.ok).length;
    return new Response(JSON.stringify({
      sent,
      failed: results.length - sent,
    }), {
      headers: { ...corsHeaders, "Content-Type": "application/json" },
    });
  } catch (error) {
    console.error("send-quest-notification:", error);
    return new Response(JSON.stringify({
      error: error instanceof Error ? error.message : "Unexpected error",
    }), {
      status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" },
    });
  }
});
