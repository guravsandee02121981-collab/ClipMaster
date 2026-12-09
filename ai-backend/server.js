import express from "express";
import cors from "cors";
import multer from "multer";

const app = express();
const port = Number(process.env.PORT || 8080);
const apiKey = process.env.OPENROUTER_API_KEY;
const model = process.env.OPENROUTER_MODEL;

app.use(cors({ origin: process.env.ALLOWED_ORIGIN || "*" }));
app.get("/health", (_req, res) => res.json({ ok: true, service: "ClipMaster AI" }));

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 25 * 1024 * 1024, files: 1 },
  fileFilter: (_req, file, cb) => {
    if (file.mimetype === "video/mp4" || file.mimetype === "video/quicktime" || file.mimetype === "video/webm" || file.mimetype === "video/mpeg") {
      cb(null, true);
    } else {
      cb(new Error("Unsupported video format. Use MP4, MOV, WEBM, or MPEG."));
    }
  }
});

app.post("/analyze", upload.single("video"), async (req, res) => {
  if (!apiKey || !model) {
    return res.status(503).json({ error: "Backend is not configured. Set OPENROUTER_API_KEY and OPENROUTER_MODEL on the server." });
  }
  if (!req.file) return res.status(400).json({ error: "Attach a video using the 'video' field." });

  try {
    const mime = req.file.mimetype;
    const base64 = req.file.buffer.toString("base64");
    const videoDataUrl = `data:${mime};base64,${base64}`;
    const prompt = [
      "You are ClipMaster's short-form video editor.",
      "Find up to 5 genuinely engaging moments suitable for short social clips.",
      "Prioritize clear reactions, surprising or useful moments, strong statements, funny exchanges, skillful actions, emotional peaks, and self-contained stories.",
      "Avoid choosing moments solely because the camera changes scenes.",
      "Return ONLY valid JSON, with this exact shape:",
      '{"highlights":[{"start":12.5,"end":38.0,"score":0.92,"reason":"Short explanation","title":"Short clip title"}]}',
      "Use timestamps in seconds from the beginning of the video. Each clip should be 15 to 60 seconds when possible, must stay within the video duration, and clips must not overlap. If no meaningful highlights exist, return { \"highlights\": [] }."
    ].join("\n");

    const upstream = await fetch("https://openrouter.ai/api/v1/responses", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${apiKey}`,
        "Content-Type": "application/json",
        "HTTP-Referer": process.env.APP_URL || "https://github.com/guravsandee02121981-collab/ClipMaster",
        "X-Title": "ClipMaster"
      },
      body: JSON.stringify({
        model,
        input: [{
          role: "user",
          content: [
            { type: "input_text", text: prompt },
            { type: "input_video", video_url: videoDataUrl, processing: "static" }
          ]
        }],
        stream: false
      }),
      signal: AbortSignal.timeout(180000)
    });

    const payload = await upstream.json();
    if (!upstream.ok) {
      return res.status(upstream.status).json({
        error: payload?.error?.message || payload?.message || "OpenRouter request failed."
      });
    }

    const textOutput = (payload.output || [])
      .filter(item => item.type === "message")
      .flatMap(item => item.content || [])
      .filter(item => item.type === "output_text" || item.type === "text")
      .map(item => item.text || "")
      .join("\n");

    const jsonText = textOutput.replace(/^\s*```(?:json)?\s*/i, "").replace(/\s*```\s*$/, "").trim();
    let parsed;
    try {
      parsed = JSON.parse(jsonText);
    } catch {
      return res.status(502).json({ error: "The selected model did not return valid highlight JSON.", raw: textOutput.slice(0, 3000) });
    }

    const highlights = Array.isArray(parsed.highlights) ? parsed.highlights
      .filter(h => Number.isFinite(h.start) && Number.isFinite(h.end) && h.start >= 0 && h.end > h.start)
      .slice(0, 5)
      .map(h => ({
        start: h.start,
        end: h.end,
        score: Number.isFinite(h.score) ? Math.max(0, Math.min(1, h.score)) : null,
        reason: String(h.reason || "").slice(0, 240),
        title: String(h.title || "Highlight").slice(0, 80)
      })) : [];

    res.json({ model, highlights, usage: payload.usage || null });
  } catch (error) {
    const message = error?.name === "TimeoutError" ? "AI analysis timed out. Try a shorter or smaller video." : "AI analysis failed. Please try again.";
    res.status(500).json({ error: message });
  }
});

app.use((error, _req, res, _next) => {
  if (error instanceof multer.MulterError && error.code === "LIMIT_FILE_SIZE") {
    return res.status(413).json({ error: "Video is too large. The current upload limit is 25 MB." });
  }
  res.status(400).json({ error: error.message || "Invalid request." });
});

app.listen(port, () => {
  console.log(`ClipMaster AI backend listening on ${port}`);
});
