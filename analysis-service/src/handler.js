// Web-standard request handler shared by the Cloudflare Worker and the Node server.
// Request bodies are processed in memory and never logged or stored.
import { analyze, ValidationError } from './analyze.js';

export const MAX_BODY_BYTES = 64 * 1024;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });

export async function handle(request) {
  const { pathname } = new URL(request.url);
  if (pathname === '/health') return json(200, { ok: true });
  if (pathname !== '/v1/analyze') return json(404, { error: 'Not found' });
  if (request.method !== 'POST') return json(405, { error: 'Use POST' });

  const declared = Number(request.headers.get('content-length') ?? 0);
  if (declared > MAX_BODY_BYTES) return json(413, { error: 'Body too large' });
  const text = await request.text();
  if (new TextEncoder().encode(text).length > MAX_BODY_BYTES) return json(413, { error: 'Body too large' });

  try {
    return json(200, analyze(JSON.parse(text)));
  } catch (error) {
    if (error instanceof ValidationError || error instanceof SyntaxError) {
      return json(400, { error: error.message });
    }
    return json(500, { error: 'Analysis failed' });
  }
}
