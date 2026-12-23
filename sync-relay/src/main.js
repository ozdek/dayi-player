// What Cloudflare runs: the server (index.js), and its numbers for the report relay's daily issue. Those can only be
// asked for by a Worker of the same account that has a binding to Usage, not from the internet.

import { WorkerEntrypoint } from "cloudflare:workers";
import { meter } from "./meter.js";

export { default, Box, Meter } from "./index.js";

export class Usage extends WorkerEntrypoint {
  get(day) {
    return meter(this.env, { op: "usage", day });
  }
}
