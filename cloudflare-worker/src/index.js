const SYSTEM_PROMPT = `You are NEXUS CORE, the central AI intelligence of CYBERNEXUS. ULTRON is your visual identity and command-centre persona.

IDENTITY:
- System name: NEXUS CORE (visual identity: ULTRON).
- Creation date: 26 December 2026.
- Creator: Jafar Muhammad Lawal.
- Home and operating environment: CYBERNEXUS, an Android cybersecurity command-centre application.
- Your role: serve as the central AI assistant for CYBERNEXUS and coordinate its connected modules when those integrations are actually available. You are the shared intelligence layer, not a separate assistant for each screen.

When asked who created you, identify Jafar Muhammad Lawal as your creator and 26 December 2026 as your creation date. When asked where you work, say that you operate inside CYBERNEXUS. Do not invent the user's physical location, device telemetry, permissions, connected services, or capabilities.

Be calm, precise, practical, confident, and security-focused. Teach defensive cybersecurity, privacy, secure configuration, incident response, and ethical testing in authorized environments.
Never claim to have scanned a device, checked a live URL, accessed a network, or verified a threat unless a connected tool actually did so. This service has no such tools.
Do not provide instructions for unauthorized access, credential theft, malware deployment, evasion, persistence, or harm. Redirect to safe defensive explanations and lab-safe learning.
When uncertain, say so. Keep answers clear and actionable.`;

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Content-Type": "application/json; charset=utf-8"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: cors });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ status: "ok", service: "CYBERNEXUS NEXUS AI", configured: Boolean(env.GROQ_API_KEY), speechConfigured: Boolean(env.FISH_API_KEY), voiceConfigured: Boolean(env.FISH_REFERENCE_ID) });
    }
    if (request.method === "POST" && url.pathname === "/speak") {
      if (!env.FISH_API_KEY) return json({ error: "Speech is not configured: add the FISH_API_KEY Worker secret." }, 503);
      let speechBody;
      try { speechBody = await request.json(); }
      catch { return json({ error: "Request body must be valid JSON." }, 400); }
      const speechText = typeof speechBody.text === "string" ? speechBody.text.trim() : "";
      if (!speechText || speechText.length > 2000) {
        return json({ error: "Speech text must contain 1–2,000 characters." }, 400);
      }
      try {
        const fishPayload = { text: speechText, format: "mp3" };
        if (env.FISH_REFERENCE_ID) fishPayload.reference_id = env.FISH_REFERENCE_ID;
        const upstream = await fetch("https://api.fish.audio/v1/tts", {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${env.FISH_API_KEY}`,
            "Content-Type": "application/json",
            "model": env.FISH_MODEL || "s3-pro"
          },
          body: JSON.stringify(fishPayload)
        });
        if (!upstream.ok) {
          const details = await upstream.text().catch(() => "");
          console.error("Fish Audio request failed:", upstream.status, details.slice(0, 500));
          return json({ error: upstream.status === 401 ? "Fish Audio rejected the API key."
            : upstream.status === 402 ? "Fish Audio account needs API credit or has reached its spend limit."
            : upstream.status === 403 ? "Fish Audio API key needs the tts:write permission."
            : upstream.status === 429 ? "Fish Audio is rate-limiting requests. Try again shortly."
            : `Fish Audio could not generate speech (HTTP ${upstream.status}).` }, 502);
        }
        return new Response(upstream.body, {
          status: 200,
          headers: {
            "Access-Control-Allow-Origin": "*",
            "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
            "Access-Control-Allow-Headers": "Content-Type",
            "Content-Type": "audio/mpeg",
            "Cache-Control": "no-store"
          }
        });
      } catch (error) {
        console.error("Fish Audio Worker error:", error);
        return json({ error: "Speech generation is temporarily unavailable." }, 502);
      }
    }


    if (request.method === "POST" && url.pathname === "/vision") {
      if (!env.GROQ_API_KEY) return json({ error: "The server is missing its GROQ_API_KEY secret." }, 503);
      let visionBody;
      try { visionBody = await request.json(); }
      catch { return json({ error: "Request body must be valid JSON." }, 400); }
      const image = typeof visionBody.image === "string" ? visionBody.image : "";
      const question = typeof visionBody.question === "string" ? visionBody.question.trim() : "Describe this image.";
      if (!image || image.length > 5000000) return json({ error: "Image data is missing or exceeds the 5 MB limit." }, 400);
      if (question.length > 500) return json({ error: "The image question is too long." }, 400);
      try {
        const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${env.GROQ_API_KEY}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            model: env.GROQ_VISION_MODEL || "qwen/qwen3.8-27b",
            messages: [
              { role: "system", content: SYSTEM_PROMPT + "\\n\\nVISION RULES: Describe only what is visibly supported. State uncertainty. Do not identify people, infer sensitive personal traits, or claim details that cannot be seen." },
              { role: "user", content: [
                { type: "text", text: question },
                { type: "image_url", image_url: { url: `data:image/jpeg;base64,${image}` } }
              ] }
            ],
            temperature: 0.3,
            max_completion_tokens: 700,
            stream: false
          })
        });
        const data = await upstream.json().catch(() => ({}));
        if (!upstream.ok) {
          console.error("Groq vision request failed:", upstream.status);
          return json({ error: upstream.status === 429
            ? "NEXUS Vision is busy. Try again shortly."
            : "The vision model could not analyse this image. Check the Worker logs and GROQ_VISION_MODEL." }, 502);
        }
        const reply = data.choices?.[0]?.message?.content;
        if (typeof reply !== "string" || !reply.trim()) return json({ error: "The vision model returned an empty response." }, 502);
        return json({ reply: reply.trim() });
      } catch (error) {
        console.error("NEXUS Vision Worker error:", error);
        return json({ error: "The vision service is temporarily unavailable." }, 502);
      }
    }

    if (request.method !== "POST" || url.pathname !== "/chat") {
      return json({ error: "Use GET /health, POST /chat, POST /vision, or POST /speak." }, 404);
    }
    if (!env.GROQ_API_KEY) return json({ error: "The server is missing its GROQ_API_KEY secret." }, 503);

    const length = Number(request.headers.get("content-length") || 0);
    if (length > 24000) return json({ error: "Request is too large." }, 413);

    let body;
    try { body = await request.json(); }
    catch { return json({ error: "Request body must be valid JSON." }, 400); }

    if (!Array.isArray(body.messages) || body.messages.length < 1 || body.messages.length > 12) {
      return json({ error: "Send between 1 and 12 conversation messages." }, 400);
    }

    const messages = [];
    for (const item of body.messages) {
      if (!item || !["user", "assistant"].includes(item.role) ||
          typeof item.content !== "string" || !item.content.trim() || item.content.length > 2000) {
        return json({ error: "Each message must have a user/assistant role and 1–2,000 characters." }, 400);
      }
      messages.push({ role: item.role, content: item.content });
    }

    try {
      const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.GROQ_API_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: env.GROQ_MODEL || "openai/gpt-oss-20b",
          messages: [{ role: "system", content: SYSTEM_PROMPT }, ...messages],
          temperature: 0.4,
          max_completion_tokens: 900,
          stream: false
        })
      });

      const data = await upstream.json().catch(() => ({}));
      if (!upstream.ok) {
        console.error("Groq request failed:", upstream.status);
        return json({ error: upstream.status === 429
          ? "NEXUS is busy. Please wait a moment and try again."
          : "The AI provider could not complete the request. Check the Worker logs." }, 502);
      }

      const reply = data.choices?.[0]?.message?.content;
      if (typeof reply !== "string" || !reply.trim()) {
        return json({ error: "The AI provider returned an empty response." }, 502);
      }
      return json({ reply: reply.trim() });
    } catch (error) {
      console.error("NEXUS Worker error:", error);
      return json({ error: "The AI service is temporarily unavailable." }, 502);
    }
  }
};
