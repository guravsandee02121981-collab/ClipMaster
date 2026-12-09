const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json; charset=utf-8" }
  });
}

function toBase64(bytes) {
  let binary = "";
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }
    if (url.pathname === "/health" && request.method === "GET") {
      return json({
        ok: true,
        service: "ClipMaster AI",
        configured: Boolean(env.OPENROUTER_API_KEY && env.OPENROUTER_MODEL)
      });
    }
    if (url.pathname !== "/analyze" || request.method !== "POST") {
      return json({ error: "Not found" }, 404);
    }
    if (!env.OPENROUTER_API_KEY || !env.OPENROUTER_MODEL) {
      return json({ error: "Backend is not configured. Add OPENROUTER_API_KEY and OPENROUTER_MODEL as Worker secrets/variables." }, 503);
    }

    try {
      const form = await request.formData();
      const file = form.get("video");
      if (!(file instanceof File)) {
        return json({ error: "Attach a video using the 'video' field." }, 400);
      }
      const allowed = ["video/mp4", "video/quicktime", "video/webm", "video/mpeg"];
      const mime = allowed.includes(file.type) ? file.type : "";
      if (!mime) return json({ error: "Unsupported video format. Use MP4, MOV, WEBM, or MPEG." }, 400);
      if (file.size > 25 * 1024 * 1024) {
        return json({ error: "Video is too large. The current upload limit is 25 MB." }, 413);
      }

      const videoDataUrl = `data:${mime};base64,${toBase64(new Uint8Array(await file.arrayBuffer()))}`;
      const prompt = [
        "You are ClipMaster's short-form video editor.",
        "Find up to 5 genuinely engaging moments suitable for short social clips.",
        "Prioritize clear reactions, surprising or useful moments, strong statements, funny exchanges, skillful actions, emotional peaks, and self-contained stories.",
        "Avoid choosing moments solely because the camera changes scenes.",
        "Return ONLY valid JSON with this exact shape:",
        '{"highlights":[{"start":12.5,"end":38.0,"score":0.92,"reason":"Short explanation","title":"Short clip title"}]}',
        "Use timestamps in seconds from the beginning of the video. Each clip should be 15 to 60 seconds when possible, stay within the video duration, and not overlap. If no meaningful highlights exist, return {\"highlights\":[]}."
      ].join("\n");

      const upstream = await fetch("https://openrouter.ai/api/v1/responses", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.OPENROUTER_API_KEY}`,
          "Content-Type": "application/json",
          "HTTP-Referer": "https://github.com/guravsandee02121981-collab/ClipMaster",
          "X-Title": "ClipMaster"
        },
        body: JSON.stringify({
          model: env.OPENROUTER_MODEL,
          input: [{
            role: "user",
            content: [
              { type: "input_text", text: prompt },
              { type: "input_video", video_url: videoDataUrl, processing: "static" }
            ]
          }],
          stream: false
        })
      });

      const payload = await upstream.json();
      if (!upstream.ok) {
        return json({ error: payload?.error?.message || payload?.message || "OpenRouter request failed." }, upstream.status);
      }

      const outputText = (payload.output || [])
        .filter(item => item.type === "message")
        .flatMap(item => item.content || [])
        .filter(item => item.type === "output_text" || item.type === "text")
        .map(item => item.text || "")
        .join("\n");
      const cleaned = outputText.replace(/^\\s*```(?:json)?\\s*/i, "").replace(/\\s*```\\s*$/, "").trim();
      let parsed;
      try {
        parsed = JSON.parse(cleaned);
      } catch {
        return json({ error: "The selected model did not return valid highlight JSON." }, 502);
      }

      const highlights = Array.isArray(parsed.highlights)
        ? parsed.highlights
            .filter(h => Number.isFinite(h.start) && Number.isFinite(h.end) && h.start >= 0 && h.end > h.start)
            .slice(0, 5)
            .map(h => ({
              start: h.start,
              end: h.end,
              score: Number.isFinite(h.score) ? Math.max(0, Math.min(1, h.score)) : null,
              reason: String(h.reason || "").slice(0, 240),
              title: String(h.title || "Highlight").slice(0, 80)
            }))
        : [];
      return json({ model: env.OPENROUTER_MODEL, highlights, usage: payload.usage || null });
    } catch {
      return json({ error: "AI analysis failed. Check the video and try again." }, 500);
    }
  }
};
