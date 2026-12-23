// Plain Node.js server for any host that runs Node 20+. Put it behind HTTPS.
import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { handle, MAX_BODY_BYTES } from './handler.js';

export function createAnalysisServer() {
  return createServer(async (req, res) => {
    const chunks = [];
    let size = 0;
    for await (const chunk of req) {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        res.writeHead(413, { 'content-type': 'application/json' }).end('{"error":"Body too large"}');
        return;
      }
      chunks.push(chunk);
    }
    const request = new Request(new URL(req.url ?? '/', 'http://localhost'), {
      method: req.method,
      headers: { 'content-type': req.headers['content-type'] ?? 'application/json' },
      body: req.method === 'POST' || req.method === 'PUT' ? Buffer.concat(chunks) : undefined,
    });
    const response = await handle(request);
    res.writeHead(response.status, Object.fromEntries(response.headers));
    res.end(await response.text());
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT ?? 8787);
  createAnalysisServer().listen(port, '0.0.0.0', () => console.log(`ReelGuard analysis on :${port}`));
}
