# DesiFit health check

The scheduled Worker calls `https://desifit-86xs.onrender.com/health` once every
four minutes from 07:00 through 22:56 IST (240 requests per day).
At 23:00 IST automatic pings stop until the next morning. It has no public
HTTP handler and sends no user data. It uses the hosting account's quota.
The phone uploads steps independently of this schedule.

From the project root, run `node --test keepalive/worker.test.mjs`.
After confirming the destination with `npx wrangler whoami`, run
`npx wrangler deploy --config keepalive/wrangler.json` and verify the cron
trigger in the Cloudflare dashboard. To stop scheduled requests, remove the
trigger there or deploy with an empty `triggers.crons` array.

## Step sync rollout

Deploy the backend first. A GET to
`/api/v1/steps/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa` without credentials should
return HTTP 401. HTTP 404 means this route is unavailable. The Android app
retains pending days until it receives a successful response with matching
counters. It does not need Cloudflare credentials.

For a device check, enable tracking, then walk in airplane mode and note the
count. Reconnect and check the stored day in MongoDB's dailysteps collection.
The amount for that installation should match its latest local counter,
including after repeated retries. Check that crossing local midnight leaves
the previous day in history and starts a fresh total on Home.

