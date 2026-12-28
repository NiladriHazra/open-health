import { bindings, defineConfig, triggers } from "cf/config";
import * as entrypoint from "./worker.js" with { type: "cf-worker" };

export default defineConfig({
  worker: {
    name: "openwatch-api",
    entrypoint,
    compatibilityDate: "2026-09-01",
    compatibilityFlags: ["nodejs_compat"],
    triggers: [triggers.scheduled({ schedule: "17 * * * *" })],
    env: {
      DB: bindings.d1({ name: "openwatch-data" }),
      CHAT_LIMITER: bindings.rateLimit({ namespace: "61013", simple: { limit: 12, period: 60 } }),
      LOGIN_LIMITER: bindings.rateLimit({ namespace: "61014", simple: { limit: 10, period: 60 } }),
      CONNECTOR_LIMITER: bindings.rateLimit({ namespace: "61015", simple: { limit: 30, period: 60 } }),
      REPORT_LIMITER: bindings.rateLimit({ namespace: "61016", simple: { limit: 6, period: 60 } }),
      COMPOSIO_API_KEY: bindings.secret(),
      GOOGLE_WEB_CLIENT_ID: bindings.secret(),
      AI_GATEWAY_API_KEY: bindings.secret(),
      SOCIAL_CONTACT_SALT: bindings.secret(),
      // Set false to suspend authenticated requests during maintenance.
      OPENWATCH_ENABLED: bindings.text("true"),
      // Set false to suspend opt-in forecasts independently of sign-in.
      WEATHER_ENABLED: bindings.text("true"),
      WEATHER_LIMITER: bindings.rateLimit({ namespace: "61017", simple: { limit: 6, period: 60 } }),
    },
  },
});
