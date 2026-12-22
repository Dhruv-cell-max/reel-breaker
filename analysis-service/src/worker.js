// Cloudflare Workers entry point.
import { handle } from './handler.js';

export default { fetch: handle };
